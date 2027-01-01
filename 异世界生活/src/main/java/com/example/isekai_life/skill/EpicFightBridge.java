package com.example.isekai_life.skill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/** EF 姿态、战斗模式与动作资源。真处决统一由 CombatEvolutionBridge 调度。 */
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

    /** EpicFight 的玩家 patch 与「进战斗模式」入口：处决动画的前置条件。 */
    private static final String CAPABILITIES_CLASS = "yesman.epicfight.world.capabilities.EpicFightCapabilities";
    private static final String PLAYER_PATCH_CLASS =
            "yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch";
    private static final String LIVING_PATCH_CLASS =
            "yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch";
    private static final String ANIMATIONS_CLASS = "yesman.epicfight.gameasset.Animations";
    private static final String ASSET_ACCESSOR_CLASS = "yesman.epicfight.api.asset.AssetAccessor";
    private static final String CORRUPT_ANIMATIONS_CLASS = "net.corruptdog.cdm.gameasset.CorruptAnimations";

    private static Method getEntityPatch;
    private static Method toEpicFightMode;
    private static Method isEpicFightMode;
    private static Method playAnimationSync;
    private static Object daggerExecute;
    private static Object dualDaggerExecute;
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

    public static String statusLine() {
        probe();
        return daggerExecute != null ? "可用" : ("不可用（" + reason + "）");
    }

    private static synchronized void probe() {
        if (probed) {
            return;
        }
        probed = true;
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

        try {
            Class<?> livingPatch = Class.forName(LIVING_PATCH_CLASS);
            Class<?> assetAccessor = Class.forName(ASSET_ACCESSOR_CLASS);
            playAnimationSync = livingPatch.getMethod("playAnimationSynchronized", assetAccessor, float.class);
        } catch (Throwable error) {
            playAnimationSync = null;
            LOGGER.warn("EF 动画同步不可用", error);
        }

        try {
            Class<?> corruptAnimations = Class.forName(CORRUPT_ANIMATIONS_CLASS);
            daggerExecute = corruptAnimations.getField("DAGGER_EXECUTE").get(null);
            dualDaggerExecute = corruptAnimations.getField("DUAL_DAGGER_EXECUTE").get(null);
            reason = "可用";
        } catch (Throwable error) {
            daggerExecute = null;
            dualDaggerExecute = null;
            reason = error.toString();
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
     * 只给<b>玩家</b>播处决动画（boss 处决用）。
     *
     * <p>为什么 boss 不连着目标一起播：boss 多数不是 EF 的 biped 骨架（末影龙、凋灵、
     * 整合包里大多数 Boss 模组的怪），硬套 {@code *_EXECUTED} 只会穿模；而且 boss
     * 不会被处决打死，「被处决」这个姿态本身也是假的。玩家侧的动作足够给出
     * 「我出了一记处决」的反馈。</p>
     *
     * @return 是否成功播放（重生没装 / 反射失败时为 false，调用方照常结算伤害）
     */
    public static boolean playPlayerExecutionAnimation(ServerPlayer player) {
        return playPlayerExecutionAnimationPhases(player) > 0;
    }

    /**
     * 只给<b>玩家</b>播处决动画（boss 处决用），并返回该动画自带的攻击段数（{@code AttackAnimation#phases.length}）。
     *
     * @return 成功播放时返回 {@code >= 1} 的攻击段数；未装重生 / 反射失败时返回 {@code 0}
     */
    public static int playPlayerExecutionAnimationPhases(ServerPlayer player) {
        probe();
        if (getEntityPatch == null || playAnimationSync == null || daggerExecute == null) {
            return 0;
        }
        try {
            Object playerPatch = getEntityPatch.invoke(null, player, Class.forName(LIVING_PATCH_CLASS));
            if (playerPatch == null) {
                return 0;
            }
            boolean dual = isDualDagger(player);
            Object execute = dual ? dualDaggerExecute : daggerExecute;
            if (execute == null) {
                return 0;
            }
            playAnimationSync.invoke(playerPatch, execute, 0.0F);
            int phases = resolveAttackPhaseCount(execute);
            LOGGER.info("[resurrection] boss 处决：只播玩家侧动画 player={} dual={} phases={}",
                    player.getGameProfile().getName(), dual, phases);
            return phases;
        } catch (Throwable error) {
            LOGGER.info("[resurrection] boss 处决动画播放失败: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return 0;
        }
    }

    private static int resolveAttackPhaseCount(Object animationAccessor) {
        try {
            Object anim = animationAccessor.getClass().getMethod("get").invoke(animationAccessor);
            if (anim != null) {
                Object phases = anim.getClass().getField("phases").get(anim);
                if (phases != null && phases.getClass().isArray()) {
                    int len = java.lang.reflect.Array.getLength(phases);
                    if (len >= 1) {
                        return len;
                    }
                }
            }
        } catch (Throwable ignored) {
            // 降级为单段，保证流程不中断
        }
        return 1;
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
    /** 查询当前 EF 防御姿态。 */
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
    /** 切换 EF 战斗模式。 */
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
}
