package com.example.isekai_life.skill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * 「史诗战斗：重生」（cdmoveset）的处决桥（反射调用，保持本模组零第三方编译期依赖）。
 *
 * <h2>先记住这条事实：Epic Fight 本体没有处决系统</h2>
 * EF 本体只有「武器技能」。处决是附属模组 <b>史诗战斗：重生</b> 提供的：
 * <pre>
 * net.corruptdog.cdm.skill.identity.Execute#executeTarget(Player, Entity)     // public static
 * </pre>
 * 它内部把整套流程做完（反编译 0.20.12.2 核对过）：
 * <ol>
 *   <li>{@code playerPatch.setGrapplingTarget(目标)}；</li>
 *   <li>{@code player.teleportTo(目标位置 + 视线方向 × 1.5)} —— 位移是它自己算的；</li>
 *   <li>{@code playAnimationSynchronized(CorruptAnimations.XXX_EXECUTE)} —— 按手里武器类型挑动画；</li>
 *   <li>给目标播 {@code *_EXECUTED}，并在命中帧结算伤害。</li>
 * </ol>
 *
 * <p>所以本模组<b>不再自己播任何处决动画</b>，只负责「判定通过就把它递过去」。
 * 它内部有前置条件（目标挂了 EF patch、玩家 {@code getEntityState().canBasicAttack()}），
 * 不满足时静默不做且返回 void —— 调用方必须自己兜底（见 {@code AssassinHandler} 的延迟补刀）。</p>
 *
 * <h2>⛔ 曾经踩过的坑（不要重犯）</h2>
 * 早先几版拿 EF 本体的 {@code BLADE_RUSH_EXECUTE_BIPED} 当处决动画，还为了压住它的位移写了
 * 「压坐标表 / 位移限幅盒子 / 每 tick 锚点守卫」三大块。那完全是给错的东西打补丁：
 * 那个动画是 Blade Rush 技能的第二段，手播时姿态与位移都失控，真机上表现为「人被扔上天」或
 * 「站在地上做空中动作」，而玩家根本看不到处决动作。相关代码已全部删除。
 */
public final class EpicFightBridge {
    public static boolean spearThrust(LivingEntity entity) {
        probe();
        if(getEntityPatch==null||playAnimationSync==null)return false;
        try {
            Object patch=getEntityPatch.invoke(null,entity,Class.forName(LIVING_PATCH_CLASS));
            if(patch==null)return false;
            Object attack=Class.forName(ANIMATIONS_CLASS).getField("BIPED_MOB_SPEAR_TWOHAND1").get(null);
            playAnimationSync.invoke(patch,attack,0f);
            return true;
        } catch(ReflectiveOperationException | LinkageError | RuntimeException unavailable){return false;}
    }

    public static boolean holdsSpear(ServerPlayer player, net.minecraft.world.InteractionHand hand) {
        return com.example.isekai_life.compat.WeaponGate.isSpear(player,hand);
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/resurrection");

    /** 重生里处决入口的类名（modid = cdmoveset，不是 epicfight_resurrection）。 */
    private static final String RESURRECTION_EXECUTE_CLASS = "net.corruptdog.cdm.skill.identity.Execute";

    /** EpicFight 的玩家 patch 与「进战斗模式」入口：处决动画的前置条件。 */
    private static final String CAPABILITIES_CLASS = "yesman.epicfight.world.capabilities.EpicFightCapabilities";
    private static final String PLAYER_PATCH_CLASS =
            "yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch";
    private static final String LIVING_PATCH_CLASS =
            "yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch";
    private static final String ANIMATIONS_CLASS = "yesman.epicfight.gameasset.Animations";
    private static final String ASSET_ACCESSOR_CLASS = "yesman.epicfight.api.asset.AssetAccessor";
    private static final String CORRUPT_ANIMATIONS_CLASS = "net.corruptdog.cdm.gameasset.CorruptAnimations";

    private static Method executeTarget;
    private static Method getEntityPatch;
    private static Method toEpicFightMode;
    private static Method isEpicFightMode;
    private static Method playAnimationSync;
    private static Object kneelAnimation;
    private static Object daggerExecute;
    private static Object daggerExecuted;
    private static Object dualDaggerExecute;
    private static Object dualDaggerExecuted;
    private static boolean probed;
    private static String reason = "尚未探测";

    /**
     * 「投掷」动作的候选字段名（灾兆群袭用），按优先级排列。
     *
     * <p>0.5.21 修正：上一版猜的是 {@code DAGGER_THROW} 这类名字，真机日志直接打出
     * 「没有找到投掷类动画」——重生里根本没有这些字段。实际可用的两处资源是：</p>
     * <ul>
     *   <li>重生 {@code CorruptAnimations.THROW_SKILL} / {@code THROW_SKILL2}
     *       （{@code ThrowSkillAnimation}，就是给投掷技能做的动作，最贴合「扔飞刀」）；</li>
     *   <li>EF 本体 {@code Animations.BIPED_JAVELIN_THROW}（标枪投掷，通用兜底）。</li>
     * </ul>
     *
     * <p>两处都在 {@code probeThrowAnimation} 里分别探测；一个都拿不到才退回原版挥臂。
     * <b>动画只影响观感，不影响伤害。</b></p>
     */
    private static final String[] THROW_ANIMATION_FIELDS = {"THROW_SKILL", "THROW_SKILL2"};
    /** EF 本体的标枪投掷（第二优先，重生没有时用它）。 */
    private static final String EPIC_FIGHT_THROW_FIELD = "BIPED_JAVELIN_THROW";
    private static Object throwAnimation;
    private static boolean throwProbed;

    private EpicFightBridge() {
    }

    /**
     * 调一次重生的处决入口。
     *
     * @return 是否成功发起调用；<b>不代表处决一定生效</b>（它内部还有前置条件）
     */
    public static boolean execute(ServerPlayer player, LivingEntity target) {
        if(TeamRules.isAlliedCompanion(player,target))return false;
        probe();
        if (executeTarget == null) {
            return false;
        }
        try {
            executeTarget.invoke(null, player, target);
            return true;
        } catch (Throwable error) {
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            LOGGER.warn("[resurrection] 处决调用失败: {}", reason);
            return false;
        }
    }

    /** 重生的处决入口是否可用（`/isekai assassin` 用它显示状态）。 */
    public static boolean isAvailable() {
        probe();
        return executeTarget != null;
    }

    /** 最近一次探测/调用失败的原因（可用时返回「可用」）。 */
    public static String failureReason() {
        probe();
        return reason;
    }

    /** 供命令/日志使用的一行状态。 */
    public static String statusLine() {
        probe();
        return executeTarget != null ? "可用" : ("不可用（" + reason + "）");
    }

    /** 探测一次（幂等；没装重生时只记原因，不影响本模组其它功能）。 */
    private static synchronized void probe() {
        if (probed) {
            return;
        }
        probed = true;

        // 1) 重生的处决入口
        try {
            Class<?> execute = Class.forName(RESURRECTION_EXECUTE_CLASS);
            executeTarget = execute.getMethod("executeTarget",
                    net.minecraft.world.entity.player.Player.class, net.minecraft.world.entity.Entity.class);
            reason = "可用";
            LOGGER.info("[resurrection] 处决入口已就绪: {}#executeTarget", RESURRECTION_EXECUTE_CLASS);
        } catch (Throwable error) {
            executeTarget = null;
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            LOGGER.info("[resurrection] 处决入口不可用（将走本模组自己的处决表现）: {}", reason);
        }

        // 2) EF 的「进战斗模式」入口——重生内部会检查 getEntityState().canBasicAttack()，
        //    不在战斗模式时它静默什么都不做（真机：调用 1 秒后目标还活着，只能靠兜底补刀）。
        try {
            Class<?> capabilities = Class.forName(CAPABILITIES_CLASS);
            Class<?> playerPatch = Class.forName(PLAYER_PATCH_CLASS);
            getEntityPatch = capabilities.getMethod("getEntityPatch",
                    net.minecraft.world.entity.Entity.class, Class.class);
            toEpicFightMode = playerPatch.getMethod("toEpicFightMode", boolean.class);
            isEpicFightMode = playerPatch.getMethod("isEpicFightMode");
            LOGGER.info("[resurrection] EF 战斗模式入口已就绪：可保证处决前置条件");
        } catch (Throwable error) {
            toEpicFightMode = null;
            isEpicFightMode = null;
            getEntityPatch = null;
            LOGGER.info("[resurrection] EF 战斗模式入口不可用（处决动画可能不播）: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }

        // 3) 让目标进入「可处决姿态」：重生的 executeTarget 里 isAnimationValid(目标) 必须为真，
        //    它只认 BIPED_KNEEL 这个 StaticAnimation 或若干 LongHitAnimation。
        //    目标站着不动时它直接 return（静默），谁都看不到处决动画。
        try {
            Class<?> livingPatch = Class.forName(LIVING_PATCH_CLASS);
            Class<?> assetAccessor = Class.forName(ASSET_ACCESSOR_CLASS);
            playAnimationSync = livingPatch.getMethod("playAnimationSynchronized", assetAccessor, float.class);
            kneelAnimation = Class.forName(ANIMATIONS_CLASS).getField("BIPED_KNEEL").get(null);
            LOGGER.info("[resurrection] 目标姿态入口已就绪：处决前可让目标跪地");
        } catch (Throwable error) {
            playAnimationSync = null;
            kneelAnimation = null;
            LOGGER.info("[resurrection] 目标姿态入口不可用（处决动画可能不播）: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }

        // 4) 手动处决动画：重生的 executeTarget 有 isAnimationValid（目标必须已在 kneel）这道硬门槛，
        //    真机上目标永远停在 LinkAnimation 过渡里，于是处决永远只走兜底。
        //    这里直接拿它注册好的动画资源自己播：玩家 *_EXECUTE、目标 *_EXECUTED。
        try {
            Class<?> corruptAnimations = Class.forName(CORRUPT_ANIMATIONS_CLASS);
            daggerExecute = corruptAnimations.getField("DAGGER_EXECUTE").get(null);
            daggerExecuted = corruptAnimations.getField("DAGGER_EXECUTED").get(null);
            dualDaggerExecute = corruptAnimations.getField("DUAL_DAGGER_EXECUTE").get(null);
            dualDaggerExecuted = corruptAnimations.getField("DUAL_DAGGER_EXECUTED").get(null);
            LOGGER.info("[resurrection] 手动处决动画已就绪：匕首 / 双匕首的 *_EXECUTE 与 *_EXECUTED");
        } catch (Throwable error) {
            daggerExecute = null;
            daggerExecuted = null;
            dualDaggerExecute = null;
            dualDaggerExecuted = null;
            LOGGER.info("[resurrection] 手动处决动画不可用: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }

        // 5) 闪避判定的方法句柄（游侠的普通闪避每 tick 都要问一次，必须先缓存）
        try {
            Class<?> livingPatch = Class.forName(LIVING_PATCH_CLASS);
            Class<?> animator = Class.forName("yesman.epicfight.api.animation.Animator");
            livingPatchClass = livingPatch;
            getAnimatorMethod = livingPatch.getMethod("getAnimator");
            findForMethod = animator.getMethod("findFor", Class.class);
            staticAnimationClass = Class.forName("yesman.epicfight.api.animation.types.StaticAnimation");
            registryNameMethod = Class.forName("yesman.epicfight.api.asset.AssetAccessor")
                    .getMethod("registryName");
            pairGetSecond = Class.forName("com.mojang.datafixers.util.Pair").getMethod("getSecond");
            LOGGER.info("[resurrection] 闪避轮询句柄已缓存：LivingEntityPatch#getAnimator / Animator#findFor");
        } catch (Throwable error) {
            livingPatchClass = null;
            getAnimatorMethod = null;
            findForMethod = null;
            staticAnimationClass = null;
            registryNameMethod = null;
            pairGetSecond = null;
            LOGGER.info("[resurrection] 闪避轮询句柄不可用: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    /**
     * 手动播重生的处决动画（绕开 {@code executeTarget} 的 {@code isAnimationValid} 硬门槛）。
     *
     * <p>播放内容与重生自己走 {@code executeDagger} / {@code executeDualDagger} 时完全一致：
     * 玩家播 {@code DAGGER_EXECUTE}（或双匕首版），目标播对应的 {@code *_EXECUTED}。
     * 伤害不由这里结算——调用方负责（保持「瞬影杀只造成一次攻击力伤害」的语义）。</p>
     *
     * @return 是否成功播放
     */
    public static boolean playExecutionAnimation(ServerPlayer player, LivingEntity target) {
        if(TeamRules.isAlliedCompanion(player,target))return false;
        probe();
        if (getEntityPatch == null || playAnimationSync == null
                || daggerExecute == null || daggerExecuted == null) {
            return false;
        }
        try {
            Object playerPatch = getEntityPatch.invoke(null, player, Class.forName(LIVING_PATCH_CLASS));
            if (playerPatch == null) {
                return false;
            }
            Object targetPatch = getEntityPatch.invoke(null, target, Class.forName(LIVING_PATCH_CLASS));
            boolean dual = isDualDagger(player);
            Object execute = dual ? dualDaggerExecute : daggerExecute;
            Object executed = dual ? dualDaggerExecuted : daggerExecuted;
            if (execute == null || executed == null) {
                return false;
            }
            playAnimationSync.invoke(playerPatch, execute, 0.0F);
            if (targetPatch != null) {
                playAnimationSync.invoke(targetPatch, executed, 0.25F);
            }
            LOGGER.info("[resurrection] 手动播处决动画 player={} target={} dual={}",
                    player.getGameProfile().getName(), target.getType(), dual);
            return true;
        } catch (Throwable error) {
            LOGGER.info("[resurrection] 手动播处决动画失败: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /**
     * 只给<b>玩家</b>播处决动画（boss 处决用）。
     *
     * <p>为什么 boss 不连着目标一起播：boss 多数不是 EF 的 biped 骨架（末影龙、凋灵、
     * 整合包里大多数 Boss 模组的怪），硬套 {@code *_EXECUTED} 只会穿模；而且 boss
     * 不会被处决打死，「被处决」这个姿态本身也是假的。玩家侧的动作足够给出
     * 「我出了一记处决」的反馈。</p>
     *
     * <p>与 {@link #playExecutionAnimation(ServerPlayer, LivingEntity)} 一样，动作资源来自
     * 重生注册好的 {@code CorruptAnimations}，所以观感与普通处决是同一套。</p>
     *
     * @return 是否成功播放（重生没装 / 反射失败时为 false，调用方照常结算伤害）
     */
    public static boolean playPlayerExecutionAnimation(ServerPlayer player) {
        probe();
        if (getEntityPatch == null || playAnimationSync == null || daggerExecute == null) {
            return false;
        }
        try {
            Object playerPatch = getEntityPatch.invoke(null, player, Class.forName(LIVING_PATCH_CLASS));
            if (playerPatch == null) {
                return false;
            }
            boolean dual = isDualDagger(player);
            Object execute = dual ? dualDaggerExecute : daggerExecute;
            if (execute == null) {
                return false;
            }
            playAnimationSync.invoke(playerPatch, execute, 0.0F);
            LOGGER.info("[resurrection] boss 处决：只播玩家侧动画 player={} dual={}",
                    player.getGameProfile().getName(), dual);
            return true;
        } catch (Throwable error) {
            LOGGER.info("[resurrection] boss 处决动画播放失败: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /**
     * 尝试播「匕首投掷」动作（灾兆群袭用）。
     *
     * <p>字段名按 {@link #THROW_ANIMATION_FIELDS} 依次探测：命中就用重生的投掷动作，
     * 一个都没有就返回 false，调用方退回原版挥臂。**动画失败不影响伤害**——这是硬规矩，
     * 群袭的伤害是必定的，不能因为反射失败就少打一次。</p>
     *
     * @return 是否成功播放
     */
    public static boolean playDaggerThrowAnimation(ServerPlayer player) {
        probe();
        probeThrowAnimation();
        if (throwAnimation == null || getEntityPatch == null || playAnimationSync == null) {
            return false;
        }
        try {
            Object patch = getEntityPatch.invoke(null, player, Class.forName(LIVING_PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            playAnimationSync.invoke(patch, throwAnimation, 0.0F);
            LOGGER.info("[resurrection] 灾兆群袭：播放重生的投掷动作 player={}",
                    player.getGameProfile().getName());
            return true;
        } catch (Throwable error) {
            LOGGER.info("[resurrection] 投掷动作播放失败: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /** 探测一次投掷动画字段（幂等；两处来源都拿不到时只记原因）。 */
    private static synchronized void probeThrowAnimation() {
        if (throwProbed) {
            return;
        }
        throwProbed = true;

        // 1) 重生的投掷技能动画（ThrowSkillAnimation，最贴合「扔飞刀」）
        try {
            Class<?> corruptAnimations = Class.forName(CORRUPT_ANIMATIONS_CLASS);
            for (String name : THROW_ANIMATION_FIELDS) {
                try {
                    throwAnimation = corruptAnimations.getField(name).get(null);
                    LOGGER.info("[resurrection] 投掷动作已就绪: CorruptAnimations#{}", name);
                    return;
                } catch (NoSuchFieldException ignored) {
                    // 这个名字没有，试下一个候选
                }
            }
            LOGGER.info("[resurrection] 重生的投掷技能动画里没有 {}（改试 EF 本体的标枪投掷）",
                    String.join(" / ", THROW_ANIMATION_FIELDS));
        } catch (Throwable error) {
            LOGGER.info("[resurrection] 重生不可用，改试 EF 本体的标枪投掷: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }

        // 2) EF 本体的标枪投掷（ReboundAnimation，通用动作，重生没有时兜底）
        try {
            throwAnimation = Class.forName(ANIMATIONS_CLASS).getField(EPIC_FIGHT_THROW_FIELD).get(null);
            LOGGER.info("[resurrection] 投掷动作已就绪: Animations#{}", EPIC_FIGHT_THROW_FIELD);
            return;
        } catch (Throwable error) {
            throwAnimation = null;
            LOGGER.info("[resurrection] 投掷动作不可用（灾兆群袭将退回原版挥臂）: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    /**
     * 播一个「任意 EF 动画资源」（玩家侧）。
     *
     * <p>给 {@link CombatEvolutionBridge} 用：CombatEvolution 的 {@code ExecutionTypeManager.Type}
     * 暴露的是它自己注册的 {@code AnimationAccessor}，与重生的 {@code CorruptAnimations} 不是同一套，
     * 不能走 {@link #playExecutionAnimation} 那两条写死的字段。</p>
     *
     * @return 是否成功播放（没装 EF / 拿不到 patch 时为 false）
     */
    static boolean playRawAnimation(ServerPlayer player, Object accessor) {
        probe();
        if (getEntityPatch == null || playAnimationSync == null || accessor == null) {
            return false;
        }
        try {
            Object patch = getEntityPatch.invoke(null, player, Class.forName(LIVING_PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            playAnimationSync.invoke(patch, accessor, 0.0F);
            return true;
        } catch (Throwable error) {
            LOGGER.info("[resurrection] 播指定动画失败（玩家侧）: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /** 同一件事的目标侧版本（带过渡时间，避免目标瞬间换姿态）。 */
    static boolean playRawAnimationOn(LivingEntity target, Object accessor, float transition) {
        probe();
        if (getEntityPatch == null || playAnimationSync == null || accessor == null) {
            return false;
        }
        try {
            Object patch = getEntityPatch.invoke(null, target, Class.forName(LIVING_PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            playAnimationSync.invoke(patch, accessor, transition);
            return true;
        } catch (Throwable error) {
            LOGGER.info("[resurrection] 播指定动画失败（目标侧）: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /** 玩家是不是双持匕首（决定用单匕首还是双匕首的处决动画）。 */
    private static boolean isDualDagger(ServerPlayer player) {
        try {
            Object patch = getEntityPatch.invoke(null, player, Class.forName(LIVING_PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            Object capability = Class.forName(LIVING_PATCH_CLASS)
                    .getMethod("getHoldingItemCapability", net.minecraft.world.InteractionHand.class)
                    .invoke(patch, net.minecraft.world.InteractionHand.OFF_HAND);
            Object category = capability.getClass().getMethod("getWeaponCategory").invoke(capability);
            return String.valueOf(category).contains("DAGGER");
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * 玩家此刻是否「能出招」（EF 的 {@code getEntityState().canBasicAttack()}）。
     *
     * <p>重生的 {@code executeTarget} 会检查它；玩家还在挥刀/受击动画里时它是 false，
     * 处决会被静默拒绝——真机表现就是「瞬影杀只砍了一刀」。</p>
     *
     * <p>拿不到 patch / 反射失败时返回 true（不阻塞调用方）。</p>
     */
    public static boolean isReadyToAct(ServerPlayer player) {
        probe();
        if (getEntityPatch == null) {
            return true;
        }
        try {
            Object patch = getEntityPatch.invoke(null, player, Class.forName(LIVING_PATCH_CLASS));
            if (patch == null) {
                return true;
            }
            Object state = Class.forName(LIVING_PATCH_CLASS).getMethod("getEntityState").invoke(patch);
            if (state == null) {
                return true;
            }
            return (Boolean) state.getClass().getMethod("canBasicAttack").invoke(state);
        } catch (Throwable error) {
            return true;
        }
    }

    /**
     * 玩家此刻是否处于<b>招架 / 防御姿态</b>（极限切割的「招架成功」信号）。
     *
     * <h2>为什么用这个探针，而不是自己判朝向 / 体力 / 按键</h2>
     * 「完美格挡组」的 {@code PerfectStance} 就是这么读姿态的：拿一次最普通的
     * {@code mobAttack(player)} 当探针问 {@code getEntityState().attackResult(...)}，
     * 结果是 {@code BLOCKED} 就说明当前动作状态本身具备防御判定（不管它来自 GUARD 槽、
     * 武器被动，还是附属模组的自定义防御动作）。这里只读同一个公开出口，
     * <b>不另写一套「什么时候算招架」</b>，也不消费体力、不改任何 EF 字段。
     *
     * <p>⚠ 反射拿不到 EF（dev 环境）时返回 false：极限切割仍然可用，只是「招架成功」
     * 这一档只能靠「完美格挡组」的公开事件触发——真机验收必须带 EF。</p>
     */
    public static boolean isGuarding(ServerPlayer player) {
        probe();
        if (getEntityPatch == null) {
            return false;
        }
        try {
            Object patch = getEntityPatch.invoke(null, player, Class.forName(LIVING_PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            Object state = Class.forName(LIVING_PATCH_CLASS).getMethod("getEntityState").invoke(patch);
            if (state == null) {
                return false;
            }
            Object result = state.getClass()
                    .getMethod("attackResult", net.minecraft.world.damagesource.DamageSource.class)
                    .invoke(state, player.damageSources().mobAttack(player));
            // AttackResult.ResultType 是 EF 的枚举，反射拿到的是对象；按枚举名比对，
            // 不把这个第三方枚举硬编进我们的编译期依赖。
            return result != null && "BLOCKED".equals(String.valueOf(result));
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * 玩家此刻是否正在播<b>闪避动画</b>（EF 的 {@code DodgeAnimation}）。
     *
     * <h2>为什么用 {@code Animator#findFor(Class)} 而不是抠字段</h2>
     * 反编译 20.14.17 核对过：{@code ServerAnimator.findFor(Class)} 的实现就是
     * 「当前 AnimationPlayer 的动画 {@code isAssignableFrom} 传入类型就返回 Pair，否则返回 null」。
     * 所以 {@code findFor(DodgeAnimation.class) != null} 正好等价于「正在闪避」，
     * 既不用知道动画资源叫什么名字，也不用管它是 roll 还是 step。
     *
     * <p>这条判定是<b>普通闪避</b>的唯一来源：EF 只在「闪避真的躲掉了伤害」时才发
     * {@code DodgeSuccessEvent}，而游侠的增伤要的是「我闪避了」这个动作本身。
     * 弓类武器（P1nero 的墨提斯 / 匠魂长弓）走的也是同一个 DodgeSkill，
     * 所以这段逻辑对它们天然生效，不需要为某个模组单独写分支。</p>
     *
     * <p>反射不可用（dev 环境 / 没装 EF）时返回 false，调用方按「没有闪避」处理。</p>
     */
    public static boolean isDodging(LivingEntity entity) {
        probe();
        if (getEntityPatch == null || getAnimatorMethod == null || findForMethod == null
                || livingPatchClass == null) {
            return false;
        }
        try {
            Object patch = getEntityPatch.invoke(null, entity, livingPatchClass);
            if (patch == null) {
                return false;
            }
            Object animator = getAnimatorMethod.invoke(patch);
            if (animator == null) {
                return false;
            }
            Object pair = findForMethod.invoke(animator, dodgeAnimationClass());
            return pair != null;
        } catch (Throwable error) {
            return false;
        }
    }

    /** EF {@code DodgeAnimation} 的 Class 对象（拿不到时返回 null，只探测一次）。 */
    private static Object dodgeAnimationClass() {
        if (!dodgeClassProbed) {
            dodgeClassProbed = true;
            try {
                dodgeAnimation = Class.forName("yesman.epicfight.api.animation.types.DodgeAnimation");
                LOGGER.info("[resurrection] 闪避判定入口已就绪：DodgeAnimation#findFor");
            } catch (Throwable error) {
                dodgeAnimation = null;
                LOGGER.info("[resurrection] 闪避判定不可用（游侠的普通闪避将无法识别）: {}",
                        error.getClass().getSimpleName() + ": " + error.getMessage());
            }
        }
        return dodgeAnimation;
    }

    /**
     * 当前正在播的动画的注册名（形如 {@code p1nero_bow:biped/bow_auto1}），拿不到返回 {@code null}。
     *
     * <h2>为什么需要它</h2>
     * P1nero 的墨提斯在<b>射箭</b>时有一段根位移（{@code ScanAttackAnimation#getCoordVector} 调
     * {@code AttackAnimation.getCoordVector} 从动画里取每帧位移），玩家按住取消键时它会
     * {@code shouldBlockMoving()} → 位移归零。这段位移既不是 {@code DodgeAnimation}，
     * 也不是 EF 的闪避技能，所以 {@link #isDodging} 判不到——只能靠「当前是哪段动画」来认。
     *
     * <p>取法：{@code Animator#findFor(StaticAnimation.class)} 的返回值是
     * {@code Pair<AnimationPlayer, AssetAccessor>}，第二个元素就是这个动画的访问器，
     * 它的 {@code registryName()} 就是注册名（反编译核对过 {@code ServerAnimator.findFor} 的实现）。
     */
    public static String currentAnimationId(LivingEntity entity) {
        Object pair = findPair(entity, staticAnimationClass);
        if (pair == null || pairGetSecond == null || registryNameMethod == null) {
            return null;
        }
        try {
            Object accessor = pairGetSecond.invoke(pair);
            if (accessor == null) {
                return null;
            }
            Object id = registryNameMethod.invoke(accessor);
            return id == null ? null : id.toString();
        } catch (Throwable error) {
            return null;
        }
    }

    /**
     * 玩家此刻是否处在动画过渡里（{@code LinkAnimation}）。
     *
     * <p>连射时 {@code bow_auto1 → bow_auto2} 之间会插一段 LinkAnimation，它的注册名不是
     * {@code bow_auto*}。不跳过这些帧，「射箭位移」会被误判成「已结束又刚开始」，
     * 一次连射被算成两三次漂移。</p>
     */
    public static boolean isTransitioning(LivingEntity entity) {
        return findPair(entity, linkAnimationClass()) != null;
    }

    /** 取「当前动画是 {@code type} 的子类」时的 {@code Pair<AnimationPlayer, AssetAccessor>}；不是则 null。 */
    private static Object findPair(LivingEntity entity, Class<?> type) {
        probe();
        if (getEntityPatch == null || getAnimatorMethod == null || findForMethod == null
                || livingPatchClass == null || type == null) {
            return null;
        }
        try {
            Object patch = getEntityPatch.invoke(null, entity, livingPatchClass);
            if (patch == null) {
                return null;
            }
            Object animator = getAnimatorMethod.invoke(patch);
            if (animator == null) {
                return null;
            }
            return findForMethod.invoke(animator, type);
        } catch (Throwable error) {
            return null;
        }
    }

    /** EF {@code LinkAnimation} 的 Class（过渡动画，拿不到时返回 null）。 */
    private static Class<?> linkAnimationClass() {
        if (!linkClassProbed) {
            linkClassProbed = true;
            try {
                linkAnimation = Class.forName("yesman.epicfight.api.animation.types.LinkAnimation");
            } catch (Throwable error) {
                linkAnimation = null;
                LOGGER.info("[resurrection] 过渡动画不可探测（连射可能被重复计为漂移）: {}",
                        error.getClass().getSimpleName() + ": " + error.getMessage());
            }
        }
        return linkAnimation;
    }

    private static Class<?> dodgeAnimation;
    private static boolean dodgeClassProbed;
    private static Class<?> linkAnimation;
    private static boolean linkClassProbed;
    /** 闪避轮询每 tick 都会调，方法句柄必须缓存：{@code getMethod} 是线性查找，20 次/秒/人不划算。 */
    private static Method getAnimatorMethod;
    private static Method findForMethod;
    private static Method registryNameMethod;
    private static Method pairGetSecond;
    private static Class<?> livingPatchClass;
    private static Class<?> staticAnimationClass;

    /**
     * 一次性诊断串：把重生 {@code executeTarget} 的每个前置条件都读出来打一行。
     *
     * <p>真机上「处决动画不播」只有两个可能：条件不满足，或者满足了但动画资源/策略没接上。
     * 这一行直接给出 {@code targetPatch}、目标当前动画、是否等于 BIPED_KNEEL、
     * 玩家 {@code canBasicAttack}、主手武器类别——不用再猜。</p>
     */
    public static String diagnose(ServerPlayer player, LivingEntity target) {
        probe();
        try {
            if (getEntityPatch == null) {
                return "getEntityPatch=null（未探测到 EF）";
            }
            Class<?> livingPatch = Class.forName(LIVING_PATCH_CLASS);
            Object targetPatch = getEntityPatch.invoke(null, target, livingPatch);
            Object targetAnimAsset = null;
            if (targetPatch != null) {
                Object animator = livingPatch.getMethod("getAnimator").invoke(targetPatch);
                Object animPlayer = animator.getClass()
                        .getMethod("getPlayerFor", Class.forName(ASSET_ACCESSOR_CLASS))
                        .invoke(animator, new Object[]{null});
                Object accessor = animPlayer.getClass().getMethod("getAnimation").invoke(animPlayer);
                targetAnimAsset = accessor.getClass().getMethod("get").invoke(accessor);
            }
            boolean kneelMatch = targetAnimAsset != null && targetAnimAsset == kneelAsset();

            Object playerPatch = getEntityPatch.invoke(null, player, Class.forName(PLAYER_PATCH_CLASS));
            boolean canAttack = true;
            String weapon = "?";
            if (playerPatch != null) {
                Object state = livingPatch.getMethod("getEntityState").invoke(playerPatch);
                canAttack = (Boolean) state.getClass().getMethod("canBasicAttack").invoke(state);
                Object capability = livingPatch
                        .getMethod("getHoldingItemCapability", net.minecraft.world.InteractionHand.class)
                        .invoke(playerPatch, net.minecraft.world.InteractionHand.MAIN_HAND);
                weapon = String.valueOf(capability.getClass().getMethod("getWeaponCategory").invoke(capability));
            }
            return "targetPatch=" + (targetPatch != null)
                    + " targetAnim=" + (targetAnimAsset == null ? "null" : targetAnimAsset.getClass().getSimpleName())
                    + " kneelMatch=" + kneelMatch
                    + " canBasicAttack=" + canAttack
                    + " weapon=" + weapon;
        } catch (Throwable error) {
            return "诊断失败 " + error.getClass().getSimpleName() + ": " + error.getMessage();
        }
    }

    /** BIPED_KNEEL 的动画对象（用于和目标的当前动画做 == 比较）。 */
    private static Object kneelAsset() throws Exception {
        if (kneelAnimation == null) {
            return null;
        }
        return kneelAnimation.getClass().getMethod("get").invoke(kneelAnimation);
    }

    /**
     * 让目标进入「可处决姿态」（跪地），这是重生播处决动画的硬前置。
     *
     * <p>反编译 0.20.12.2 核对：{@code executeTarget} 的条件是
     * {@code isAnimationValid(目标patch) && 玩家patch.getEntityState().canBasicAttack()}。
     * {@code isAnimationValid} 只认「目标当前动画 == {@code Animations.BIPED_KNEEL}」或
     * 若干 {@code LongHitAnimation}。目标正常站着时它是 false，于是重生静默什么都不做——
     * 表现就是「传送过去砍一刀，没有处决动作」。</p>
     *
     * @return 是否成功给目标播了跪地动画；失败时调用方照常调用处决（走本地兜底）
     */
    public static boolean makeExecutable(LivingEntity target) {
        probe();
        if (target == null || getEntityPatch == null || playAnimationSync == null || kneelAnimation == null) {
            return false;
        }
        try {
            Object patch = getEntityPatch.invoke(null, target, Class.forName(LIVING_PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            // 先停掉 AI：否则僵尸每 tick 的行走/攻击动画会把手脚姿态覆盖掉，
            // 跪地动画一直停在 LinkAnimation 过渡里，重生的 isAnimationValid 就永远 false。
            // 处决会把目标打死，所以不需要恢复 AI。
            if (target instanceof net.minecraft.world.entity.Mob mob) {
                mob.setNoAi(true);
            }
            playAnimationSync.invoke(patch, kneelAnimation, 0.0F);
            return true;
        } catch (Throwable error) {
            LOGGER.info("[resurrection] 让目标进入可处决姿态失败: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /** 目标此刻的当前动画是否已经是 BIPED_KNEEL（不是过渡用的 LinkAnimation）。 */
    public static boolean isKneeling(LivingEntity target) {
        probe();
        if (target == null || getEntityPatch == null || kneelAnimation == null) {
            return false;
        }
        try {
            Object patch = getEntityPatch.invoke(null, target, Class.forName(LIVING_PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            Object animator = Class.forName(LIVING_PATCH_CLASS).getMethod("getAnimator").invoke(patch);
            Object animPlayer = animator.getClass()
                    .getMethod("getPlayerFor", Class.forName(ASSET_ACCESSOR_CLASS))
                    .invoke(animator, new Object[]{null});
            Object accessor = animPlayer.getClass().getMethod("getAnimation").invoke(animPlayer);
            Object asset = accessor.getClass().getMethod("get").invoke(accessor);
            return asset == kneelAsset();
        } catch (Throwable error) {
            return false;
        }
    }

    /**
     * 把玩家切进 EpicFight 战斗模式——这是重生播处决动画的前置条件。
     *
     * <p>真机实测：不切的时候 {@code Execute#executeTarget} 会被调用（我们拿不到失败信号），
     * 但它内部 {@code getEntityState().canBasicAttack()} 为 false，于是静默什么都不做，
     * 1 秒后只能靠 {@code tickPendingFinish} 补刀——表现就是「有击杀、没有处决动画」。</p>
     *
     * @return 是否已处于（或成功切到）战斗模式；反射不可用时返回 false，调用方照常调用处决（走兜底）
     */
    public static boolean ensureBattleMode(ServerPlayer player) {
        probe();
        if (getEntityPatch == null || toEpicFightMode == null || isEpicFightMode == null) {
            return false;
        }
        try {
            Object patch = getEntityPatch.invoke(null, player, Class.forName(PLAYER_PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            if ((Boolean) isEpicFightMode.invoke(patch)) {
                return true;
            }
            toEpicFightMode.invoke(patch, true);
            LOGGER.info("[resurrection] 处决前切进 EF 战斗模式 player={}",
                    player.getGameProfile().getName());
            return true;
        } catch (Throwable error) {
            LOGGER.info("[resurrection] 切战斗模式失败（处决动画可能不播）: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /**
     * 确认「史诗战斗：重生」这个模组在不在。
     *
     * <p>⚠ 它的 modid 是 <b>cdmoveset</b>，不是 {@code epicfight_resurrection}——
     * 早先按后者查会恒为 false，日志里的归属判断是错的。</p>
     */
    public static boolean isResurrectionLoaded() {
        try {
            return net.minecraftforge.fml.ModList.get().isLoaded("cdmoveset");
        } catch (Throwable ignored) {
            return false;
        }
    }
}
