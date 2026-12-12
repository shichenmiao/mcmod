package com.example.isekai_life.skill;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 游侠两条流派的全部运行时逻辑（服务端权威）。
 *
 * <h2>每 tick 只做三件事</h2>
 * <ol>
 *   <li><b>护甲</b>：跟着流派挂 / 摘效率修饰器（极限 0%、迅捷 60%、无流派 100%）；</li>
 *   <li><b>闪避轮询</b>：问一次 EF「这名玩家现在是不是在播闪避动画」，上升沿就是一次新闪避；</li>
 *   <li><b>失效清理</b>：不是游侠 / 没学流派时把修饰器、增伤、待发射箭全部清掉。</li>
 * </ol>
 *
 * <h2>三类闪避信号</h2>
 * <ul>
 *   <li><b>普通闪避</b>：{@link EpicFightBridge#isDodging} 的上升沿（EF 的 {@code DodgeAnimation}）。
 *       这条对弓类武器同样成立，不需要为某个模组写分支。</li>
 *   <li><b>漂移闪避</b>：射箭动作自带的根位移走完且实际位移 ≥
 *       {@link BowDodge#DRIFT_MIN_DISTANCE}（见 {@link #tickShootDrift}）。P1nero 的墨提斯与匠魂长弓
 *       都播 {@code biped/bow_auto1..3}，位移被取消（按键归零）时不算。</li>
 *   <li><b>完美闪避</b>：{@link #onPerfectDodge}，由「完美格挡组」的公开事件转发。
 *       它只在闪避<b>真的躲掉了伤害</b>时才发，这正是「完美」与「普通」的唯一区别。</li>
 * </ul>
 *
 * <p>⚠ 完美闪避的信号<b>不强制</b>要求先看到上升沿：轮询每 tick 一次，闪避动画只有 0.4～0.6 秒，
 * 掉帧时会漏掉整段动画。漏了上升沿还拒收完美信号，玩家就会遇到「明明完美闪避了却没加成」。
 * 所以完美信号到达时若无起点记录，也直接按完美处理（见 {@link #onPerfectDodge} 的注释）。</p>
 *
 * <h2>为什么伤害走事件而不是属性</h2>
 * 箭矢伤害来自弹射物自身，「攻击伤害 +100%」挂到 {@code generic.attack_damage} 上弓箭吃不到；
 * 「受到伤害翻倍」也不是属性系统的语义。两个都在 {@link #onHurt} 里结算，
 * 顺带把「闪避后的限时增伤」乘在同一个地方，倍率口径只有一处。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RangerHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/ranger");

    /** 上一 tick 是否在闪避（上升沿检测）。 */
    private static final Map<UUID, Boolean> WAS_DODGING = new HashMap<>();
    /** 本次闪避的起始刻（判断完美信号是否落在窗口内，也用于日志）。 */
    private static final Map<UUID, Long> DODGE_START = new HashMap<>();
    /** 正在进行的射箭位移：起点坐标 + 起始刻。 */
    private static final Map<UUID, DriftState> DRIFT = new HashMap<>();

    /** 一次射箭位移的记录（用于在位移结束时算出走了多远）。 */
    private record DriftState(String animationId, double x, double z, long startTick) {
    }

    private RangerHandler() {
    }

    /** 这名玩家是不是「刻印游侠且学了某条流派」。 */
    public static boolean hasSchool(ServerPlayer player) {
        return PlayerData.getOath(player) == BloodOath.RANGER
                && RangerEffects.school(SkillTreeData.learned(player)) != RangerEffects.School.NONE;
    }

    /**
     * 是否还留着游侠的运行时残留：三张表里有记录，或者护甲效率修饰器还挂着。
     *
     * <p>护甲这条复用 {@link RangerAttributes#armorEfficiency}：游侠只在效率 &lt; 1 时才挂修饰器
     * （见 {@code applyArmorEfficiency}），所以「效率 &lt; 1」等价于「游侠修饰器还在」，
     * 不用为此在属性层再开一个查询接口。</p>
     */
    private static boolean hasResidualState(ServerPlayer player) {
        UUID id = player.getUUID();
        return WAS_DODGING.containsKey(id)
                || DODGE_START.containsKey(id)
                || DRIFT.containsKey(id)
                || RangerAttributes.armorEfficiency(player) < 1.0D - 1.0E-6D;
    }

    // ------------------------------------------------------------------
    // 每 tick
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || player.isSpectator()) {
            return;
        }

        // 热路径：先比一次职业（一个 enum 字段），非游侠直接返回，不解析技能树 NBT。
        // SkillTreeData.learned(player) 每次都要把技能树 ListTag 读出来转成 Set，
        // 对全服每个玩家每 tick 做一遍纯属浪费——绝大多数玩家连游侠都不是。
        if (PlayerData.getOath(player) != BloodOath.RANGER) {
            // 只有真的留下残留才做清理：非游侠玩家每 tick 只剩 3 次 Map 查找 + 1 次属性遍历。
            // 换职业 / 洗点的正常路径由 reapplySkills 当场清干净，这里是兜底（例如直接改存档数据）。
            if (hasResidualState(player)) {
                RangerAttributes.removeArmor(player);
                RangerState.reset(player);
                clearPlayer(player.getUUID());
            }
            return;
        }

        Set<String> learned = SkillTreeData.learned(player);
        RangerEffects.School school = RangerEffects.school(learned);

        if (school == RangerEffects.School.NONE) {
            RangerAttributes.removeArmor(player);
            RangerState.reset(player);
            clearPlayer(player.getUUID());
            return;
        }
        if (!player.isAlive()) {
            clearPlayer(player.getUUID());
            return;
        }

        RangerAttributes.applyArmorEfficiency(player, RangerEffects.armorEfficiency(learned));

        boolean dodging = EpicFightBridge.isDodging(player);
        boolean wasDodging = Boolean.TRUE.equals(WAS_DODGING.put(player.getUUID(), dodging));
        if (dodging && !wasDodging) {
            onDodgeStarted(player, learned, school, false);
        }
        tickShootDrift(player, learned, school);
    }

    // ------------------------------------------------------------------
    // 射箭位移（墨提斯 / 匠魂长弓）
    // ------------------------------------------------------------------

    /**
     * 把「射箭时的根位移」也当成一次闪避。
     *
     * <h2>为什么不是 {@link EpicFightBridge#isDodging}</h2>
     * 那段位移是 {@code AttackAnimation} 的根位移（{@code ScanAttackAnimation#getCoordVector}），
     * 动画类型不是 {@code DodgeAnimation}，EF 也不会为它发 {@code DodgeSuccessEvent}。
     * 所以只能「看当前在播哪段动画」+「位移结束时实际走了多远」两条一起判。
     *
     * <p>判定放在<b>位移结束时</b>而不是开始时：玩家按下取消键（{@code shouldBlockMoving}）
     * 会把位移归零，那一刻才知道这次到底有没有漂出去。取消掉的不给闪避，
     * 否则「按取消键」反而变成刷闪避收益的手段。</p>
     */
    private static void tickShootDrift(ServerPlayer player, Set<String> learned,
                                       RangerEffects.School school) {
        String animationId = isHoldingBow(player) ? EpicFightBridge.currentAnimationId(player) : null;
        boolean inDisplacement = BowDodge.isShootDisplacement(animationId);
        DriftState state = DRIFT.get(player.getUUID());

        // 过渡帧不结算：连射的 bow_auto1 → bow_auto2 之间会插 LinkAnimation，
        // 它的注册名不是 bow_auto*，当真会「结束一次、又开始一次」，一次连射被算成多次漂移。
        if (state != null && EpicFightBridge.isTransitioning(player)) {
            return;
        }

        if (inDisplacement) {
            if (state == null) {
                DRIFT.put(player.getUUID(), new DriftState(animationId,
                        player.getX(), player.getZ(), player.level().getGameTime()));
                return;
            }
            // 连射时 bow_auto1 → bow_auto2 是「换了一段动画」而不是「同一次位移」，
            // 每段各自结算一次，否则三连射会被并成一次、距离也混在一起。
            if (state.animationId().equals(animationId)) {
                return;
            }
            DRIFT.put(player.getUUID(), new DriftState(animationId,
                    player.getX(), player.getZ(), player.level().getGameTime()));
            finishDrift(player, state, learned, school);
            return;
        }
        if (state == null) {
            return;
        }
        DRIFT.remove(player.getUUID());
        finishDrift(player, state, learned, school);
    }

    /** 位移结束时结算：走够 {@link BowDodge#DRIFT_MIN_DISTANCE} 才算一次漂移闪避。 */
    private static void finishDrift(ServerPlayer player, DriftState state,
                                    Set<String> learned, RangerEffects.School school) {
        double dx = player.getX() - state.x();
        double dz = player.getZ() - state.z();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (!BowDodge.isDrift(distance)) {
            LOGGER.info("[ranger] 射箭位移被取消或被挡住 player={} anim={} dist={}",
                    player.getGameProfile().getName(), state.animationId(),
                    String.format(java.util.Locale.ROOT, "%.2f", distance));
            return;
        }
        LOGGER.info("[ranger] 射箭位移完成 player={} anim={} dist={}",
                player.getGameProfile().getName(), state.animationId(),
                String.format(java.util.Locale.ROOT, "%.2f", distance));
        onDodgeStarted(player, learned, school, true);
    }

    // ------------------------------------------------------------------
    // 闪避
    // ------------------------------------------------------------------

    private static void onDodgeStarted(ServerPlayer player, Set<String> learned,
                                       RangerEffects.School school, boolean drift) {
        long now = player.level().getGameTime();
        DODGE_START.put(player.getUUID(), now);

        if (school == RangerEffects.School.EXTREME) {
            RangerState.applyDodgeBuff(player, now,
                    now + RangerEffects.DODGE_BUFF_DURATION_TICKS, false);
        } else {
            int arrows = RangerEffects.extraArrows(learned, false);
            int merged = RangerEffects.mergeExtraArrows(RangerState.extraArrows(player), arrows);
            RangerState.setExtraArrows(player, merged);
        }
        player.displayClientMessage(Component.translatable(
                drift ? "isekai.message.ranger_drift" : "isekai.message.ranger_dodge"), true);
        LOGGER.info("[ranger] {} player={} school={} held={}",
                drift ? "漂移闪避" : "普通闪避",
                player.getGameProfile().getName(), school, heldItemId(player));
    }

    /**
     * 完美闪避（由「完美格挡组」的公开事件转发过来）。
     *
     * <p>窗口只用来写日志与筛选「同一次闪避的重复事件」，不拒绝窗口外的信号：
     * 轮询漏掉上升沿时仍需给玩家结算，否则表现就是「完美闪避没有效果」。</p>
     */
    public static void onPerfectDodge(ServerPlayer player) {
        Set<String> learned = SkillTreeData.learned(player);
        if (PlayerData.getOath(player) != BloodOath.RANGER) {
            return;
        }
        RangerEffects.School school = RangerEffects.school(learned);
        if (school == RangerEffects.School.NONE) {
            return;
        }
        long now = player.level().getGameTime();
        Long start = DODGE_START.get(player.getUUID());
        boolean inWindow = start != null
                && RangerEffects.withinPerfectWindow(learned, (int) (now - start));

        if (school == RangerEffects.School.EXTREME) {
            RangerState.applyDodgeBuff(player, now,
                    now + RangerEffects.DODGE_BUFF_DURATION_TICKS, true);
        } else {
            int arrows = RangerEffects.extraArrows(learned, true);
            RangerState.setExtraArrows(player,
                    RangerEffects.mergeExtraArrows(RangerState.extraArrows(player), arrows));
        }
        player.displayClientMessage(Component.translatable("isekai.message.ranger_perfect_dodge"), true);
        LOGGER.info("[ranger] 完美闪避 player={} school={} inWindow={} held={}",
                player.getGameProfile().getName(), school, inWindow, heldItemId(player));
    }

    // ------------------------------------------------------------------
    // 伤害
    // ------------------------------------------------------------------

    /**
     * 两类伤害修正合成一个监听器：同一次受伤可能既是「游侠挨打」又是「游侠打人」
     * （自伤、反伤），合成一处才能保证两条分支互不覆盖，也让倍率只在一个函数里相乘。
     */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        // ① 游侠作为受害者：极限流派受伤翻倍（在护甲减免之前放大，护甲 0 效率再走一道）
        if (event.getEntity() instanceof ServerPlayer victim && hasSchool(victim)) {
            double taken = RangerEffects.damageTakenMultiplier(SkillTreeData.learned(victim));
            if (taken != 1.0D) {
                event.setAmount((float) (event.getAmount() * taken));
            }
        }
        // ② 游侠作为输出方：攻击伤害 +100%，再乘闪避后的限时增伤
        Entity source = event.getSource().getEntity();
        if (source instanceof ServerPlayer attacker && attacker != event.getEntity() && hasSchool(attacker)) {
            Set<String> learned = SkillTreeData.learned(attacker);
            double dealt = RangerEffects.damageDealtMultiplier(learned);
            double buff = RangerEffects.activeBuffMultiplier(learned,
                    RangerState.isBuffPerfect(attacker),
                    attacker.level().getGameTime(),
                    RangerState.buffUntil(attacker));
            double total = dealt * buff;
            if (total != 1.0D) {
                event.setAmount((float) (event.getAmount() * total));
            }
        }
    }

    // ------------------------------------------------------------------
    // 迅捷流派：下一次射击多射箭
    // ------------------------------------------------------------------

    /**
     * 射击时把存着的额外箭一次性打出去。
     *
     * <p>用 {@code ArrowLooseEvent} 而不是 {@code EntityJoinLevelEvent}：前者带得到
     * 「这一箭的蓄力时长」，能复刻原版弹道（{@code 力度 × 3}）；后者只能看到已经飞出去的箭，
     * 拿不到蓄力，补出来的箭会直飞或者掉地。</p>
     *
     * <p>弩也走这个事件（Forge 在 {@code CrossbowItem} 里同样触发），但它的蓄力参数是 0，
     * 这里按「满蓄力」处理，否则补出来的弩箭会几乎不动。</p>
     */
    @SubscribeEvent
    public static void onArrowLoose(ArrowLooseEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        int pending = RangerState.extraArrows(player);
        if (pending <= 0) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!hasSchool(player) || !RangerEffects.hasSwift(learned)) {
            RangerState.clearExtraArrows(player);
            return;
        }
        ItemStack bow = event.getBow();
        if (bow.isEmpty() || !isBowLike(bow)) {
            return;
        }
        float power = event.getCharge() <= 0 ? 1.0F : BowItem.getPowerForTime(event.getCharge());
        if (power < 0.1F) {
            return;
        }
        for (int i = 0; i < pending; i++) {
            Arrow arrow = new Arrow(player.level(), player);
            arrow.setPos(player.getX(), player.getEyeY() - 0.1D, player.getZ());
            arrow.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0F, power * 3.0F, 1.0F);
            player.level().addFreshEntity(arrow);
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0F,
                1.0F / (player.level().random.nextFloat() * 0.4F + 1.2F) + power * 0.5F);
        RangerState.clearExtraArrows(player);
        player.displayClientMessage(
                Component.translatable("isekai.message.ranger_extra_arrows", pending), true);
        LOGGER.info("[ranger] 额外箭 player={} count={} power={}",
                player.getGameProfile().getName(), pending, power);
    }

    private static boolean isBowLike(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return BowDodge.isBowLike(id.getNamespace(), id.getPath());
    }

    private static boolean isHoldingBow(ServerPlayer player) {
        return isBowLike(player.getMainHandItem());
    }

    private static String heldItemId(ServerPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.isEmpty()) {
            return "empty";
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(main.getItem());
        return id + (isBowLike(main) ? " (弓类)" : "");
    }

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    /** 技能树变化后立刻重算：护甲修饰器当场变，增伤与待发射箭在失去流派时清空。 */
    public static void reapplySkills(ServerPlayer player) {
        Set<String> learned = SkillTreeData.learned(player);
        if (PlayerData.getOath(player) == BloodOath.RANGER
                && RangerEffects.school(learned) != RangerEffects.School.NONE) {
            RangerAttributes.applyArmorEfficiency(player, RangerEffects.armorEfficiency(learned));
            return;
        }
        RangerAttributes.removeArmor(player);
        RangerState.reset(player);
        DRIFT.remove(player.getUUID());
        DODGE_START.remove(player.getUUID());
    }

    /**
     * 清掉这名玩家在游侠侧留下的全部运行时状态（登出 / 换职业时调用）。
     *
     * <p>不碰 {@link RangerState}：那是玩家存档 NBT，登出时清它没有意义，
     * 重登后仍应按存档里的剩余时间结算。这里只清「服务端内存里按 UUID 绑的那几张表」。</p>
     */
    public static void clearPlayer(UUID id) {
        WAS_DODGING.remove(id);
        DODGE_START.remove(id);
        DRIFT.remove(id);
    }

    /** 停服：三张表整体清空（{@code gameTime} 按存档独立，留着只会让下一个存档读到旧刻）。 */
    public static void reset() {
        WAS_DODGING.clear();
        DODGE_START.clear();
        DRIFT.clear();
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        reset();
    }

    /** 这名玩家此刻是否处在「射箭位移」里（{@code /isekai ranger} 用它显示）。 */
    public static boolean isInShootDisplacement(ServerPlayer player) {
        return DRIFT.containsKey(player.getUUID());
    }

    /**
     * 闪避增伤的人话描述：没有时是「无」，有时是「2.0×（剩余 80 tick）」。
     *
     * <p>写成 {@link Component} 而不是字符串：命令层直接塞进 {@code translatable} 的占位符，
     * 不用在命令类里再拼一遍中文。</p>
     */
    public static Component buffState(ServerPlayer player) {
        long now = player.level().getGameTime();
        long until = RangerState.buffUntil(player);
        if (until <= 0L || now > until) {
            return Component.translatable("isekai.command.ranger.buff.none");
        }
        return Component.translatable("isekai.command.ranger.buff.active",
                String.format(java.util.Locale.ROOT, "%.1f",
                        RangerEffects.dodgeBuffMultiplier(RangerState.isBuffPerfect(player))),
                until - now);
    }

    /** 给命令用的状态行。 */
    public static String statusLine(ServerPlayer player) {
        Set<String> learned = SkillTreeData.learned(player);
        long now = player.level().getGameTime();
        long until = RangerState.buffUntil(player);
        return String.format(
                "school=%s armorEff=%.2f dodgeMult=%.2f(buff=%s) extraArrows=%d dodging=%s held=%s",
                RangerEffects.school(learned),
                RangerAttributes.armorEfficiency(player),
                RangerEffects.damageDealtMultiplier(learned)
                        * RangerEffects.activeBuffMultiplier(learned,
                        RangerState.isBuffPerfect(player), now, until),
                until <= 0 ? "-" : (now > until ? "expired" : (until - now) + "t"),
                RangerState.extraArrows(player),
                EpicFightBridge.isDodging(player),
                heldItemId(player));
    }
}
