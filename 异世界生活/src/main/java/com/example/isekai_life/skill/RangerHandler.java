package com.example.isekai_life.skill;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.WeaponGate;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.network.CastSkillPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.WeaponRules.WeaponProfile;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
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
 *
 * <h2>P2-2：两条流派的后端 + 通用树</h2>
 * <ul>
 *   <li><b>极限流</b>（{@code ranger_extreme}）：致命专注（8 秒增伤窗 + 暴击箭 +25%）、
 *       鹰眼穿刺（满蓄力按距离 + 破甲）、致命一箭（V，25s CD，必暴击 + 缺失生命追加）、
 *       抵近射击（8 格内 +30% 并击退）、疾风齐射（V，25s CD，5 支 0.60 倍扇形箭）；</li>
 *   <li><b>迅捷流</b>（{@code ranger_swift}）：迅捷装填、箭矢爆破（7 层引爆）/ 猎杀过载、
 *       伏特箭（5 层引爆 + 麻痹）/ 风暴共鸣（对麻痹目标 30% 暴击）；</li>
 *   <li><b>通用树</b>（{@code quiver_conservation} 根）：箭袋整备、灵巧翻滚、屏息瞄准、后跃撤步射击。</li>
 * </ul>
 *
 * <h2>⚠ 额外箭必须带标记（硬性要求，别删）</h2>
 * 本模组自己生成的每一支箭（闪避额外箭 / 疾风齐射 5 支 / 后跃撤步那一支）都必须由
 * {@link #spawnExtraArrow} 创建，它统一写入 {@link #EXTRA_ARROW_TAG} 并把拾取方式改成
 * {@code CREATIVE_ONLY}。少了这个标记，「命中 → 触发额外箭 → 再命中」就是一条无限分裂链，
 * 真机上表现为按一次键服务端卡死（每 tick 生成成百上千个实体）。
 *
 * <h2>状态为什么放内存</h2>
 * 冷却、层数、屏息计时都只属于「当前在线会话」。写进玩家 NBT 会在切换存档时读到别的时间戳
 * （{@code level().getGameTime()} 每个存档独立），表现是「冷却几小时」。
 * 所以 {@link #clearPlayer} / {@link #reset} 两处把<b>全部</b>新增表一起清掉——
 * 加新表时忘了往这两处补，就是「换个存档后技能永远在冷却」。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class RangerHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/ranger");

    // ==================================================================
    // 额外箭标记
    // ==================================================================

    /**
     * 「这支箭是本模组生成的额外箭」的 NBT 标记。
     *
     * <p>⚠ 这是<b>硬性要求</b>：所有由本模组生成的箭都必须带它，并配合
     * {@code AbstractArrow.Pickup.CREATIVE_ONLY}。没有它，额外箭命中后走同一条结算路径，
     * 又可能再生成额外箭，形成无限分裂（服务端所有实体都卡在同 tick 里生成）。
     * 公开成常量是为了让 {@code RangerBeastHandler} / 客户端渲染都能读同一个 key。</p>
     */
    public static final String EXTRA_ARROW_TAG = "isekai:extra_arrow";

    /** 这一箭射出时的蓄力力度（0~1），鹰眼穿刺判「满蓄力」用。 */
    private static final String TAG_ARROW_POWER = "isekai:ranger_arrow_power";

    /** 这一箭射出时玩家处于屏息就绪状态（+15%）。 */
    private static final String TAG_ARROW_STEADY = "isekai:ranger_arrow_steady";

    /** 这一箭是后跃撤步那一支（命中挂缓慢）。 */
    private static final String TAG_ARROW_BACKSTEP = "isekai:ranger_arrow_backstep";

    /** 这一箭是疾风齐射的一支（命中重置后跃冷却）。 */
    private static final String TAG_ARROW_GALE = "isekai:ranger_arrow_gale";

    /** 这支箭的速度加成已经吃过一次（防止跨区块重载时反复 ×1.20）。 */
    private static final String TAG_SPEED_BUFFED = "isekai:ranger_arrow_speed_buffed";

    /** 武器不适配的提示（语言 key 由语言层维护；缺失时只显示 key，不会崩）。 */
    private static final String MSG_RANGER_WEAPON = "isekai.message.ranger_weapon_mismatch";

    // ==================================================================
    // 运行时状态表（全部由 clearPlayer / reset 统一清理）
    // ==================================================================

    /** 上一 tick 是否在闪避（上升沿检测）。 */
    private static final Map<UUID, Boolean> WAS_DODGING = new HashMap<>();
    /** 本次闪避的起始刻（判断完美信号是否落在窗口内，也用于日志）。 */
    private static final Map<UUID, Long> DODGE_START = new HashMap<>();
    /** 正在进行的射箭位移：起点坐标 + 起始刻。 */
    private static final Map<UUID, DriftState> DRIFT = new HashMap<>();

    /** 致命一箭的冷却截止刻。 */
    private static final Map<UUID, Long> DEADEYE_COOLDOWN = new HashMap<>();
    /** 疾风齐射的冷却截止刻。 */
    private static final Map<UUID, Long> GALE_COOLDOWN = new HashMap<>();
    /** 后跃撤步射击的冷却截止刻（疾风箭命中会把它清掉）。 */
    private static final Map<UUID, Long> BACKSTEP_COOLDOWN = new HashMap<>();

    /** 灵巧翻滚：弹射物免疫窗口的截止刻。 */
    private static final Map<UUID, Long> ACROBATIC_UNTIL = new HashMap<>();

    /** 屏息瞄准：已经保持「潜行或水平静止」多少 tick（夹在 {@code STEADY_AIM_HOLD_TICKS} 以内）。 */
    private static final Map<UUID, Integer> STEADY_AIM_HOLD = new HashMap<>();

    /** 刚刚松开的这一箭的蓄力 / 屏息状态，等 {@link EntityJoinLevelEvent} 认领（同 tick 有效）。 */
    private static final Map<UUID, PendingShot> PENDING_SHOT = new HashMap<>();

    /** 狩猎标记层数（key = <b>目标</b> UUID）。 */
    private static final Map<UUID, Integer> HUNTING_STACKS = new HashMap<>();
    /** 狩猎标记最后一次叠层的刻（脱战超时清零）。 */
    private static final Map<UUID, Long> HUNTING_STACK_AT = new HashMap<>();

    /** 电流标记层数（key = <b>目标</b> UUID）。 */
    private static final Map<UUID, Integer> VOLT_STACKS = new HashMap<>();
    /** 电流标记最后一次叠层的刻。 */
    private static final Map<UUID, Long> VOLT_STACK_AT = new HashMap<>();
    /** 麻痹免疫冷却的截止刻（key = 被麻痹者 UUID）。 */
    private static final Map<UUID, Long> VOLT_IMMUNITY_UNTIL = new HashMap<>();

    /** 上一次回收标记表用的刻（惰性节流，避免每 tick 遍历两张表）。 */
    private static long lastMarkPruneTick = Long.MIN_VALUE;

    /** 一次射箭位移的记录（用于在位移结束时算出走了多远）。 */
    private record DriftState(String animationId, double x, double z, long startTick) {
    }

    /**
     * 一支刚射出的原版箭的「出生笔记」。
     *
     * <p>为什么要多这一层：{@code ArrowLooseEvent} 带得到蓄力与屏息状态，
     * 但拿不到「即将生成的那支箭」；{@code EntityJoinLevelEvent} 拿得到箭却拿不到蓄力。
     * 于是前者写笔记、后者按 tick 认领（见 {@link #onEntityJoin}），
     * 两步之间只隔同一 tick，不会串到下一箭。</p>
     */
    private record PendingShot(float power, boolean steadyAim, long tick) {
    }

    private RangerHandler() {
    }

    static {
        // P2-2 的三个主动技。注册只发生在初始化期，CastSkillPacket 运行期只读这份表。
        // 顺序与 KeySlotRouter 的优先级无关：路由层已经决定发哪个 Action，这里只做分派。
        CastSkillPacket.registerHandler(KeySlotRouter.Action.DEADEYE_SHOT,
                (p, sneak) -> castDeadeyeShot(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.GALE_VOLLEY,
                (p, sneak) -> castGaleVolley(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.BACKSTEP_SHOT,
                (p, sneak) -> castBackstepShot(p));
    }

    // ==================================================================
    // 基础读取
    // ==================================================================

    /** 这名玩家是不是「刻印游侠且学了某条流派」。 */
    public static boolean hasSchool(ServerPlayer player) {
        return PlayerData.getOath(player) == BloodOath.RANGER
                && RangerEffects.school(SkillTreeData.learned(player)) != RangerEffects.School.NONE;
    }

    /** 是不是刻印游侠（通用树只要求这一条，不要求学过流派根）。 */
    private static boolean isRanger(ServerPlayer player) {
        return player != null && PlayerData.getOath(player) == BloodOath.RANGER;
    }

    private static long now(ServerPlayer player) {
        return player.level().getGameTime();
    }

    /** 服务端可结算的最基本条件：非客户端、非旁观、职业是游侠。 */
    private static boolean usable(ServerPlayer player) {
        return player != null && !player.level().isClientSide
                && !player.isSpectator() && isRanger(player);
    }

    /**
     * 是否还留着游侠的运行时残留：新老状态表里有记录，或者护甲效率修饰器还挂着。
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
                || DEADEYE_COOLDOWN.containsKey(id)
                || GALE_COOLDOWN.containsKey(id)
                || BACKSTEP_COOLDOWN.containsKey(id)
                || ACROBATIC_UNTIL.containsKey(id)
                || STEADY_AIM_HOLD.containsKey(id)
                || PENDING_SHOT.containsKey(id)
                || RangerAttributes.armorEfficiency(player) < 1.0D - 1.0E-6D;
    }

    /** 这支箭是不是本模组生成的额外箭（公开给别的 Handler / 渲染层用）。 */
    public static boolean isExtraArrow(Entity e) {
        return e != null && e.getPersistentData().getBoolean(EXTRA_ARROW_TAG);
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
        if (!isRanger(player)) {
            // 只有真的留下残留才做清理：非游侠玩家每 tick 只剩十余次 Map 查找 + 1 次属性遍历
            // （P2-2 把状态表从 3 张扩到 9 张，仍然是 O(1)，比解析一次技能树 NBT 便宜得多）。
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
        UUID id = player.getUUID();

        if (!player.isAlive()) {
            clearPlayer(id);
            return;
        }

        if (school == RangerEffects.School.NONE) {
            RangerAttributes.removeArmor(player);
            RangerState.reset(player);
            // ⚠ 这里**不能**整体 return：P2-2 的通用树根「箭袋整备」是独立根，
            //   玩家完全可以「只点通用树、不点任何流派」（根数上限 3 允许这么点）。
            //   若照旧 return，箭袋整备 / 灵巧翻滚 / 屏息瞄准 / 后跃撤步会全部失效。
            //   所以只清流派专属的闪避状态，后面的闪避轮询与通用树照常走。
            WAS_DODGING.remove(id);
            DODGE_START.remove(id);
            DRIFT.remove(id);
        } else {
            RangerAttributes.applyArmorEfficiency(player, RangerEffects.armorEfficiency(learned));
        }

        // 闪避轮询对「两条流派」与「通用树」同时有效：流派管增伤 / 额外箭，
        // 通用树管灵巧翻滚的弹射物免疫窗口。
        boolean dodging = EpicFightBridge.isDodging(player);
        boolean wasDodging = Boolean.TRUE.equals(WAS_DODGING.put(id, dodging));
        if (dodging && !wasDodging) {
            onDodgeStarted(player, learned, school, false);
        }
        tickShootDrift(player, learned, school);

        // 通用树的两条常驻计时：屏息（潜行 / 静止累计）与标记表回收。
        tickSteadyAim(player, learned);
        tickMarkPrune(now(player));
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
        long now = now(player);
        UUID id = player.getUUID();
        DODGE_START.put(id, now);

        if (school == RangerEffects.School.EXTREME) {
            // P2-2 致命专注：学了它，增伤窗口从 5 秒延长到 8 秒。
            // ⚠ 必须走 dodgeBuffDurationTicks，直接写 LETHAL_FOCUS_BUFF_TICKS 会让没学的人也吃 8 秒。
            RangerState.applyDodgeBuff(player, now,
                    now + RangerEffects.dodgeBuffDurationTicks(learned), false);
        } else if (school == RangerEffects.School.SWIFT) {
            int arrows = RangerEffects.extraArrows(learned, false);
            int merged = RangerEffects.mergeExtraArrows(RangerState.extraArrows(player), arrows);
            RangerState.setExtraArrows(player, merged);
        }

        // 通用树 · 灵巧翻滚：闪避开始后 1.5 秒内免疫弹射物伤害。
        // 放在流派分支之外，所以「两条流派」与「只点通用树」的玩家都能吃。
        if (RangerEffects.hasAcrobaticEvade(learned)) {
            ACROBATIC_UNTIL.put(id, now + RangerEffects.ACROBATIC_PROJ_IMMUNE_TICKS);
        }

        // 只点通用树的玩家没有流派收益，不弹「闪避成功」的流派文案。
        if (school != RangerEffects.School.NONE) {
            player.displayClientMessage(Component.translatable(
                    drift ? "isekai.message.ranger_drift" : "isekai.message.ranger_dodge"), true);
        }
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
        if (player == null || player.level().isClientSide || player.isSpectator()) {
            return;
        }
        if (!isRanger(player)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        RangerEffects.School school = RangerEffects.school(learned);
        long now = now(player);
        Long start = DODGE_START.get(player.getUUID());
        boolean inWindow = start != null
                && RangerEffects.withinPerfectWindow(learned, (int) (now - start));

        if (school == RangerEffects.School.EXTREME) {
            RangerState.applyDodgeBuff(player, now,
                    now + RangerEffects.dodgeBuffDurationTicks(learned), true);
        } else if (school == RangerEffects.School.SWIFT) {
            int arrows = RangerEffects.extraArrows(learned, true);
            RangerState.setExtraArrows(player,
                    RangerEffects.mergeExtraArrows(RangerState.extraArrows(player), arrows));
        }

        // 完美闪避同样是一次闪避：刷新灵巧翻滚的免疫窗口（与 onDodgeStarted 同一口径）。
        if (RangerEffects.hasAcrobaticEvade(learned)) {
            ACROBATIC_UNTIL.put(player.getUUID(), now + RangerEffects.ACROBATIC_PROJ_IMMUNE_TICKS);
        }

        if (school == RangerEffects.School.NONE) {
            // 纯通用树玩家：只要灵巧窗口，不弹流派文案。
            return;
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

    /**
     * 通用树 · 灵巧翻滚：闪避开始后 1.5 秒内免疫所有弹射物伤害。
     *
     * <p>放在 {@link EventPriority#HIGHEST}：要让这一下<b>彻底不发生</b>，
     * 就必须在别的监听者拿 {@code amount} 做运算之前取消掉。用取消而不是
     * {@code setAmount(0)}，是因为 0 伤害仍会走「受击」的分支（击退、音效、部分 mod 的
     * onHurt 回调），玩家会觉得「免疫了但还是在挨打」。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAcrobaticImmune(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide) {
            return;
        }
        if (!event.getSource().is(DamageTypeTags.IS_PROJECTILE)) {
            return;
        }
        if (!isRanger(player)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!RangerEffects.hasAcrobaticEvade(learned)) {
            return;
        }
        Long until = ACROBATIC_UNTIL.get(player.getUUID());
        if (until == null) {
            return;
        }
        long now = now(player);
        // now > until 视为过期：换存档后 gameTime 归零，旧时间戳可能「比现在还晚」，
        // 那种情况一律当过期处理（与 SwordsmanHandler 的时间戳口径一致）。
        if (now > until) {
            ACROBATIC_UNTIL.remove(player.getUUID());
            return;
        }
        event.setCanceled(true);
        player.serverLevel().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY(0.5D),
                player.getZ(), 9, 0.32D, 0.22D, 0.32D, 0.06D);
        player.level().playSound(null, player.blockPosition(), SoundEvents.PHANTOM_FLAP,
                SoundSource.PLAYERS, 0.5F, 1.4F);
        LOGGER.info("[ranger] 灵巧翻滚免疫弹射物 player={} type={}",
                player.getGameProfile().getName(), event.getSource().getMsgId());
    }

    /**
     * 远程命中结算——P2-2 所有「箭打中之后发生什么」都在这里。
     *
     * <p>判定链（顺序有语义，别调换）：</p>
     * <ol>
     *   <li><b>致命一箭</b>：带 {@code DEADEYE_READY} 就消费它，必暴击 + 缺失生命追加；</li>
     *   <li><b>风暴共鸣</b>：目标在麻痹 / 麻痹免疫期时 30% 概率暴击；</li>
     *   <li><b>致命专注</b>：上面两种「暴击箭」再 +25%（先定暴击、再乘加成）；</li>
     *   <li><b>鹰眼穿刺</b>：满蓄力才生效，按距离加伤 + 按护甲补穿透；</li>
     *   <li><b>抵近射击</b>：8 格内 +30% 并击退；</li>
     *   <li><b>屏息瞄准</b>：这一箭射出时已就绪则 +15%；</li>
     *   <li>结算完再处理「后跃减速 / 疾风重置冷却 / 狩猎与电流叠层」这些副作用，
     *       因为它们里面会再发起 {@code hurt()}（AOE 引爆），必须在本次伤害定稿之后。</li>
     * </ol>
     *
     * <p>用 {@code LOWEST}：其它模组的增伤 / 减伤都已经算完，这里按最终值乘，
     * 不会被后面的监听者再放大一次。</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onArrowHit(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        // 只认「箭」这一类弹射物：法杖弹、火球不是本 Handler 的范围。
        if (!(event.getSource().getDirectEntity() instanceof AbstractArrow arrow)) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || event.getEntity() == player) {
            return;
        }
        if (!isRanger(player)) {
            return;
        }

        LivingEntity target = event.getEntity();
        Set<String> learned = SkillTreeData.learned(player);
        UUID id = player.getUUID();
        long now = now(player);
        CompoundTag data = arrow.getPersistentData();
        double amount = event.getAmount();
        double extra = 0.0D;
        boolean crit = false;
        boolean knockback = false;

        // ---- ① 极限流 A 线终端：致命一箭 ----
        if (RangerEffects.hasDeadeyeShot(learned)
                && player.hasEffect(ModEffects.DEADEYE_READY.get())) {
            player.removeEffect(ModEffects.DEADEYE_READY.get());
            player.serverLevel().sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.5D),
                    target.getZ(), 24, 0.32D, 0.22D, 0.32D, 0.06D);
            player.serverLevel().sendParticles(ParticleTypes.FLAME, target.getX(), target.getY(0.5D),
                    target.getZ(), 12, 0.32D, 0.22D, 0.32D, 0.06D);
            player.level().playSound(null, target.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT,
                    SoundSource.PLAYERS, 0.85F, 0.8F);
            amount = RangerEffects.deadeyeCritDamage(amount);
            // 追加伤害：按目标缺失生命折算，Boss 由 BossDamageRules 封顶「远程基准 × 5」。
            double missingHp = Math.max(0.0D, target.getMaxHealth() - target.getHealth());
            extra += RangerEffects.deadeyeBonusDamage(missingHp, RangerEffects.RANGED_BASE_ATTACK,
                    isBossLike(target),
                    BossDamageRules.DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT);
            crit = true;
            player.displayClientMessage(
                    Component.translatable(SkillNode.DEADEYE_SHOT.nameKey()), true);
        }

        // ---- ② 迅捷流 B 线终端：风暴共鸣 ----
        if (!crit && RangerEffects.hasStormResonance(learned) && isVoltLocked(target, now)
                && player.level().random.nextDouble()
                < RangerEffects.STORM_RESONANCE_CRIT_CHANCE) {
            amount *= RangerEffects.STORM_RESONANCE_CRIT_MULT;
            crit = true;
        }

        // ---- ③ 极限流：致命专注（暴击箭再 +25%）----
        if (crit && RangerEffects.hasLethalFocus(learned)) {
            amount = RangerEffects.lethalFocusCritBonus(amount);
        }

        // ---- ④ 极限流 A 线：鹰眼穿刺（满蓄力）----
        double drawPower = data.getDouble(TAG_ARROW_POWER);
        if (RangerEffects.hasHawkeyePierce(learned)
                && drawPower >= RangerEffects.HAWKEYE_FULL_DRAW_POWER) {
            double distance = player.distanceTo(target);
            amount *= (1.0D + RangerEffects.hawkeyeDistanceBonus(distance));
            amount += RangerEffects.hawkeyeArmorPierce(amount, target.getArmorValue());
        }

        // ---- ⑤ 极限流 B 线：抵近射击 ----
        if (RangerEffects.hasPointBlankShot(learned)
                && RangerEffects.withinPointBlank(player.distanceTo(target))) {
            amount = RangerEffects.pointBlankDamage(amount);
            knockback = true;
        }

        // ---- ⑥ 通用树：屏息瞄准 ----
        if (RangerEffects.hasSteadyAim(learned) && data.getBoolean(TAG_ARROW_STEADY)) {
            amount = RangerEffects.steadyAimDamage(amount);
        }

        if (amount + extra > 0.0D) {
            event.setAmount((float) (amount + extra));
        }

        // ---- 以下都是副作用：本次伤害已经定稿，才允许再发起 hurt() ----

        if (data.getBoolean(TAG_ARROW_BACKSTEP)) {
            // 后跃撤步那一箭：命中挂 3 秒缓慢 II（比纯粹的伤害更能体现「拉开距离」）。
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                    RangerEffects.BACKSTEP_SLOW_TICKS, RangerEffects.BACKSTEP_SLOW_AMPLIFIER,
                    false, true, true));
        }

        if (data.getBoolean(TAG_ARROW_GALE)) {
            // 疾风齐射命中 → 立刻重置后跃撤步的冷却（两格技能联动：齐射打中就能再拉开一次）。
            BACKSTEP_COOLDOWN.remove(id);
        }

        if (knockback) {
            applyKnockback(player, target);
        }

        // ---- 迅捷流：狩猎 / 电流标记（含额外箭，每支箭各叠 1 层）----
        if (RangerEffects.hasHuntingLine(learned)) {
            addHuntingStack(player, target, now);
        }
        if (RangerEffects.hasVoltLine(learned)) {
            addVoltStack(player, target, now);
        }

        LOGGER.debug("[ranger] 远程命中 player={} target={} amount={} crit={} extra={}",
                player.getGameProfile().getName(), target.getType(), amount, crit, extra);
    }

    /** 贴脸速射的击退：只推水平方向 + 一点上抬，避免把目标顶进地里。 */
    private static void applyKnockback(ServerPlayer player, LivingEntity target) {
        Vec3 dir = target.position().subtract(player.position());
        if (dir.lengthSqr() < 1.0E-4D) {
            return;
        }
        Vec3 flat = new Vec3(dir.x, 0.0D, dir.z).normalize().scale(0.6D);
        target.push(flat.x, 0.25D, flat.z);
    }

    // ------------------------------------------------------------------
    // 迅捷流：标记叠层与引爆
    // ------------------------------------------------------------------

    /**
     * 叠一层狩猎标记，满 {@value RangerEffects#HUNTING_MARK_TRIGGER} 层引爆。
     *
     * <p>层数存我们自己的 Map（{@code HUNTING_STACKS}），目标身上的
     * {@code ModEffects.HUNTING_MARK} 只负责<b>显示</b>（amplifier = 层数 - 1）。
     * 为什么不用效果等级当唯一真值：Boss 可能免疫效果，而层数不能因此丢失。</p>
     */
    private static void addHuntingStack(ServerPlayer player, LivingEntity target, long now) {
        UUID tid = target.getUUID();
        Long lastAt = HUNTING_STACK_AT.get(tid);
        int current = (lastAt == null || now - lastAt > RangerEffects.HUNTING_MARK_MEMORY_TICKS)
                ? 0 : HUNTING_STACKS.getOrDefault(tid, 0);
        int stacks = current + 1;
        HUNTING_STACK_AT.put(tid, now);

        if (stacks >= RangerEffects.HUNTING_MARK_TRIGGER) {
            HUNTING_STACKS.remove(tid);
            HUNTING_STACK_AT.remove(tid);
            target.removeEffect(ModEffects.HUNTING_MARK.get());
            detonateHunting(player, target);
            return;
        }
        HUNTING_STACKS.put(tid, stacks);
        target.addEffect(new MobEffectInstance(ModEffects.HUNTING_MARK.get(),
                RangerEffects.HUNTING_MARK_MEMORY_TICKS, stacks - 1, false, false, true));
    }

    /**
     * 狩猎标记引爆：以<b>被标记的目标</b>为中心，{@value RangerEffects#HUNTING_DETONATE_RADIUS} 格内
     * 非友军吃「远程基准 × 2」魔法伤害。
     *
     * <p>细节三条，缺一条就会出事故：</p>
     * <ol>
     *   <li>友军过滤走 {@link TeamRules} 的统一口径（见 {@link #isFriendly}）——
     *       漏掉宠物这一条，玩家自己的狗会被自己的引爆打死；</li>
     *   <li>每个目标先 {@code invulnerableTime = 0}：MC 在无敌帧内只补差额，
     *       不清就会打出 0.2 / 1.0 这类碎数字（AOE 的老坑）；</li>
     *   <li>伤害走 {@code indirectMagic(player, player)} 而不是 {@code playerAttack}：
     *       前者不触发近战相关的加成链，避免「引爆又吃一次鹰眼 / 贴脸」的递归放大。</li>
     * </ol>
     */
    private static void detonateHunting(ServerPlayer player, LivingEntity center) {
        double damage = RangerEffects.huntingDetonateDamage(RangerEffects.RANGED_BASE_ATTACK);
        if (damage <= 0.0D) {
            return;
        }
        double radius = RangerEffects.HUNTING_DETONATE_RADIUS;
        player.serverLevel().sendParticles(ParticleTypes.EXPLOSION, center.getX(), center.getY(0.5D),
                center.getZ(), 1, 0.32D, 0.22D, 0.32D, 0.06D);
        player.serverLevel().sendParticles(ParticleTypes.FLAME, center.getX(), center.getY(0.5D),
                center.getZ(), 18, 0.32D, 0.22D, 0.32D, 0.06D);
        player.level().playSound(null, center.blockPosition(), SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 0.65F, 1.0F);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class,
                center.getBoundingBox().inflate(radius),
                e -> e != player && !e.isRemoved() && !isFriendly(player, e)
                        && e.distanceTo(center) <= radius);
        int hit = 0;
        for (LivingEntity victim : targets) {
            victim.invulnerableTime = 0;
            victim.hurt(player.damageSources().indirectMagic(player, player), (float) damage);
            hit++;
        }

        // 猎杀过载：引爆后回 10% 最大生命 + 3 秒速度 II。
        if (RangerEffects.hasHuntingOverload(SkillTreeData.learned(player))) {
            player.heal((float) RangerEffects.huntingOverloadHeal(player.getMaxHealth()));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
                    RangerEffects.HUNTING_OVERLOAD_SPD_TICKS, 1, false, true, true));
        }

        player.displayClientMessage(
                Component.translatable(SkillNode.ARROW_DETONATION.nameKey()), true);
        LOGGER.info("[ranger] 狩猎标记引爆 player={} center={} damage={} hit={}",
                player.getGameProfile().getName(), center.getType(), damage, hit);
    }

    /** 叠一层电流标记，满 {@value RangerEffects#VOLT_MARK_TRIGGER} 层引爆。 */
    private static void addVoltStack(ServerPlayer player, LivingEntity target, long now) {
        UUID tid = target.getUUID();
        Long lastAt = VOLT_STACK_AT.get(tid);
        int current = (lastAt == null || now - lastAt > RangerEffects.HUNTING_MARK_MEMORY_TICKS)
                ? 0 : VOLT_STACKS.getOrDefault(tid, 0);
        int stacks = current + 1;
        VOLT_STACK_AT.put(tid, now);

        if (stacks >= RangerEffects.VOLT_MARK_TRIGGER) {
            VOLT_STACKS.remove(tid);
            VOLT_STACK_AT.remove(tid);
            detonateVolt(player, target, now);
            return;
        }
        VOLT_STACKS.put(tid, stacks);
    }

    /**
     * 电流标记引爆：{@value RangerEffects#VOLT_CHAIN_RADIUS} 格内非友军吃「远程基准 × 1」
     * 并进入 2 秒麻痹，从施加时起 30 秒内免疫重复麻痹（见 {@link #paralyze}）。
     */
    private static void detonateVolt(ServerPlayer player, LivingEntity center, long now) {
        double damage = RangerEffects.voltDetonateDamage(RangerEffects.RANGED_BASE_ATTACK);
        if (damage <= 0.0D) {
            return;
        }
        double radius = RangerEffects.VOLT_CHAIN_RADIUS;
        player.serverLevel().sendParticles(ParticleTypes.ELECTRIC_SPARK, center.getX(), center.getY(0.5D),
                center.getZ(), 32, 0.32D, 0.22D, 0.32D, 0.06D);
        player.level().playSound(null, center.blockPosition(), SoundEvents.LIGHTNING_BOLT_THUNDER,
                SoundSource.PLAYERS, 0.45F, 1.6F);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class,
                center.getBoundingBox().inflate(radius),
                e -> e != player && !e.isRemoved() && !isFriendly(player, e)
                        && e.distanceTo(center) <= radius);
        int hit = 0;
        for (LivingEntity victim : targets) {
            victim.invulnerableTime = 0;
            victim.hurt(player.damageSources().indirectMagic(player, player), (float) damage);
            paralyze(victim, now);
            hit++;
        }
        player.displayClientMessage(
                Component.translatable(SkillNode.VOLT_ARROW.nameKey()), true);
        LOGGER.info("[ranger] 电流标记引爆 player={} center={} damage={} hit={}",
                player.getGameProfile().getName(), center.getType(), damage, hit);
    }

    /**
     * 麻痹：{@code ModEffects.VOLT_PARALYZE} 负责显示 + 缓慢 V 负责实际迟滞，
     * 同时记 30 秒免疫冷却。
     *
     * <p>为什么要有免疫：引爆是 AOE，同一个目标可能被连续几次箭雨反复引爆，
     * 没有免疫它就会被永久锁在缓慢 V 里（对玩家目标尤其恶劣）。</p>
     */
    private static void paralyze(LivingEntity target, long now) {
        Long until = VOLT_IMMUNITY_UNTIL.get(target.getUUID());
        if (until != null && now <= until) return;
        target.addEffect(new MobEffectInstance(ModEffects.VOLT_PARALYZE.get(),
                RangerEffects.VOLT_PARALYZE_TICKS, 0, false, true, true));
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                RangerEffects.VOLT_PARALYZE_TICKS, RangerEffects.VOLT_PARALYZE_SLOW_AMPLIFIER,
                false, true, true));
        VOLT_IMMUNITY_UNTIL.put(target.getUUID(), now + RangerEffects.VOLT_IMMUNITY_TICKS);
    }

    /** 目标是否「处于麻痹中，或还在麻痹免疫冷却里」——风暴共鸣的暴击条件。 */
    private static boolean isVoltLocked(LivingEntity target, long now) {
        if (target.hasEffect(ModEffects.VOLT_PARALYZE.get())) {
            return true;
        }
        Long until = VOLT_IMMUNITY_UNTIL.get(target.getUUID());
        return until != null && now <= until;
    }

    /**
     * 供 {@code RangerBeastHandler} 调用：野兽的一次攻击也算「游侠的一次命中」，叠 1 层标记。
     *
     * <p>选址在「已学哪条线」而不是「目标当前状态」：两条线互斥
     * （{@code ranger_swift_branch}），所以一个玩家最多命中一条；
     * 两条都没学就什么都不叠——没有引爆节点时叠层只会让玩家以为技能坏了。</p>
     *
     * @param owner  游侠本人（服务端）
     * @param target 被野兽命中的目标
     */
    public static void applySwiftMarkFromBeast(ServerPlayer owner, LivingEntity target) {
        if (owner == null || target == null) {
            return;
        }
        if (owner.level().isClientSide || !target.isAlive() || target == owner) {
            return;
        }
        if (!isRanger(owner)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(owner);
        if (!RangerEffects.hasSwift(learned)) {
            return;
        }
        long now = now(owner);
        if (RangerEffects.hasVoltLine(learned)) {
            addVoltStack(owner, target, now);
        } else if (RangerEffects.hasHuntingLine(learned)) {
            addHuntingStack(owner, target, now);
        }
    }

    // ------------------------------------------------------------------
    // P2-2 主动技（V 键 / 侧键4 + 右键）
    // ------------------------------------------------------------------

    /**
     * 致命一箭（V 键，25 秒冷却）：挂 6 秒 {@code DEADEYE_READY}，
     * 下一箭命中时由 {@link #onArrowHit} 消费，必暴击 + 缺失生命追加伤害。
     */
    private static void castDeadeyeShot(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!RangerEffects.hasDeadeyeShot(learned) || !RangerEffects.hasExtreme(learned)) {
            notifyMissing(player, SkillNode.DEADEYE_SHOT);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.RANGER_EXTREME)) {
            return;
        }
        long now = now(player);
        if (!ready(DEADEYE_COOLDOWN, player, now)) {
            notifyCooldown(player, SkillNode.DEADEYE_SHOT, DEADEYE_COOLDOWN.get(player.getUUID()) - now);
            return;
        }
        startCooldown(DEADEYE_COOLDOWN, player, now, RangerEffects.DEADEYE_COOLDOWN_TICKS);
        player.addEffect(new MobEffectInstance(ModEffects.DEADEYE_READY.get(),
                RangerEffects.DEADEYE_WINDOW_TICKS, 0, false, true, true));
        player.serverLevel().sendParticles(ParticleTypes.CRIT, player.getX(), player.getEyeY(),
                player.getZ(), 8, 0.32D, 0.22D, 0.32D, 0.06D);
        player.serverLevel().sendParticles(ParticleTypes.WAX_ON, player.getX(), player.getEyeY(),
                player.getZ(), 10, 0.32D, 0.22D, 0.32D, 0.06D);
        player.level().playSound(null, player.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP,
                SoundSource.PLAYERS, 0.6F, 1.5F);
        player.displayClientMessage(
                Component.translatable(SkillNode.DEADEYE_SHOT.nameKey()), true);
        LOGGER.info("[ranger] 致命一箭就绪 player={} window={}t",
                player.getGameProfile().getName(), RangerEffects.DEADEYE_WINDOW_TICKS);
    }

    /**
     * 疾风齐射（V 键，25 秒冷却）：扇形射出
     * {@value RangerEffects#GALE_VOLLEY_COUNT} 支带 {@link #EXTRA_ARROW_TAG} 的无消耗箭。
     *
     * <p>「无消耗」不是特判出来的：箭是 {@code new Arrow(...)} 直接造出来的，
     * 从来没有从背包扣过物品。这也是为什么必须标 {@code CREATIVE_ONLY}——
     * 否则玩家可以捡回这些免费箭反复刷。</p>
     */
    private static void castGaleVolley(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!RangerEffects.hasGaleVolley(learned) || !RangerEffects.hasExtreme(learned)) {
            notifyMissing(player, SkillNode.GALE_VOLLEY);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.RANGER_EXTREME)) {
            return;
        }
        long now = now(player);
        if (!ready(GALE_COOLDOWN, player, now)) {
            notifyCooldown(player, SkillNode.GALE_VOLLEY, GALE_COOLDOWN.get(player.getUUID()) - now);
            return;
        }
        startCooldown(GALE_COOLDOWN, player, now, RangerEffects.GALE_VOLLEY_COOLDOWN_TICKS);

        // 原版箭的 baseDamage 是 2.0，所以这里传 2.0 再乘 0.60 = 1.2。
        double damage = RangerEffects.galeVolleyDamage(2.0D);
        int count = RangerEffects.GALE_VOLLEY_COUNT;
        double center = (count - 1) / 2.0D;
        for (int i = 0; i < count; i++) {
            float offset = (float) ((i - center) * RangerEffects.GALE_VOLLEY_SPREAD_DEG);
            spawnExtraArrow(player, 1.0F, offset, damage, TAG_ARROW_GALE);
        }
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0F, 0.85F);
        player.displayClientMessage(
                Component.translatable(SkillNode.GALE_VOLLEY.nameKey()), true);
        LOGGER.info("[ranger] 疾风齐射 player={} count={} damage={}",
                player.getGameProfile().getName(), count, damage);
    }

    /**
     * 后跃撤步射击（侧键4 + 右键，12 秒冷却）：向视线反方向后跃 + 前射一支 80% 伤减速箭。
     *
     * <p>后跃为什么直接设 {@code deltaMovement} 而不是 {@code push}：
     * {@code push} 会叠在玩家现有的输入速度上，跑着放技能时会飞出去十几格；
     * 直接设置才是「固定 4 格的撤步」。设完必须把 {@code hurtMarked} 置真，
     * 否则服务端算了速度、客户端不知道，玩家看到的是「原地放箭、人没动」。</p>
     */
    private static void castBackstepShot(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!RangerEffects.hasBackstepShot(learned)) {
            notifyMissing(player, SkillNode.BACKSTEP_SHOT);
            return;
        }
        // 通用树不绑流派武器，但「射箭」这件事仍然要求手里是弓。
        if (!isBowLike(player.getMainHandItem())) {
            player.displayClientMessage(Component.translatable(MSG_RANGER_WEAPON), true);
            return;
        }
        long now = now(player);
        if (!ready(BACKSTEP_COOLDOWN, player, now)) {
            notifyCooldown(player, SkillNode.BACKSTEP_SHOT, BACKSTEP_COOLDOWN.get(player.getUUID()) - now);
            return;
        }
        startCooldown(BACKSTEP_COOLDOWN, player, now, RangerEffects.BACKSTEP_COOLDOWN_TICKS);

        // 水平速度按「4 格约 20 tick 走完」折算：4 / 20 = 0.2 是平均速度，
        // 但初速度会被阻力逐 tick 衰减，所以取 0.45 倍让实际位移落在 3.5~4.5 格。
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(-look.x, 0.0D, -look.z);
        double strength = RangerEffects.BACKSTEP_DIST * 0.45D;
        if (flat.lengthSqr() > 1.0E-4D) {
            flat = flat.normalize().scale(strength);
        } else {
            flat = Vec3.ZERO;
        }
        // 上抬 0.36：既能防「后跃贴着地面卡住」，又不会把玩家抛到半空。
        player.setDeltaMovement(flat.x, 0.36D, flat.z);
        player.serverLevel().sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY(),
                player.getZ(), 14, 0.32D, 0.22D, 0.32D, 0.06D);
        player.hurtMarked = true;

        spawnExtraArrow(player, 1.0F, 0.0F, RangerEffects.backstepArrowDamage(2.0D),
                TAG_ARROW_BACKSTEP);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 1.0F, 1.1F);
        player.displayClientMessage(
                Component.translatable(SkillNode.BACKSTEP_SHOT.nameKey()), true);
        LOGGER.info("[ranger] 后跃撤步射击 player={} strength={}",
                player.getGameProfile().getName(), strength);
    }

    // ------------------------------------------------------------------
    // 额外箭（统一出口：标记 + 拾取方式）
    // ------------------------------------------------------------------

    /**
     * 造一支「本模组的额外箭」——<b>所有</b>额外箭都必须走这里。
     *
     * <p>它替调用点做三件不能忘的事：</p>
     * <ol>
     *   <li>写 {@link #EXTRA_ARROW_TAG}：没有标记的额外箭会被当成原版箭，
     *       命中后可能再触发一轮额外箭生成（无限分裂）；</li>
     *   <li>把拾取方式改成 {@code CREATIVE_ONLY}：免费箭不允许被普通玩家捡回去刷；</li>
     *   <li>按需缩放 baseDamage：齐射 0.60 / 后跃 0.80 都靠这个参数，弹道与原版一致。</li>
     * </ol>
     *
     * @param power       蓄力力度（0~1），决定初速（{@code power × 3}）
     * @param yRotOffset  相对视线的水平偏转角（度），疾风齐射用它铺扇形
     * @param baseDamage  箭的基础伤害；{@code <= 0} 表示保持原版默认（2.0）
     * @param tag         附加标记（可为 {@code null}）
     */
    private static Arrow spawnExtraArrow(ServerPlayer player, float power, float yRotOffset,
                                         double baseDamage, String tag) {
        Arrow arrow = new Arrow(player.level(), player);
        arrow.setPos(player.getX(), player.getEyeY() - 0.1D, player.getZ());
        arrow.shootFromRotation(player, player.getXRot(), player.getYRot() + yRotOffset,
                0.0F, power * 3.0F, 1.0F);

        CompoundTag data = arrow.getPersistentData();
        // ⚠ 硬性要求：这两行任何一个被删掉，都会留下「额外箭无限分裂 / 白刷箭矢」的口子。
        data.putBoolean(EXTRA_ARROW_TAG, true);
        arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        if (tag != null) {
            data.putBoolean(tag, true);
        } else {
            // 迅捷追加箭在入世前继承松弦状态，保留主箭的待处理记录。
            data.putDouble(TAG_ARROW_POWER, power);
            data.putBoolean(TAG_ARROW_STEADY, isSteadyAimReady(player));
        }
        if (baseDamage > 0.0D) {
            arrow.setBaseDamage(baseDamage);
        }
        player.level().addFreshEntity(arrow);
        return arrow;
    }

    // ------------------------------------------------------------------
    // 迅捷流派：下一次射击多射箭
    // ------------------------------------------------------------------

    /**
     * 射击时把存着的额外箭一次性打出去，并顺带处理通用树（箭袋整备 / 屏息瞄准）。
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
        if (player.level().isClientSide) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);

        // ① 先把「这一箭」的蓄力 / 屏息状态记下来，供 EntityJoinLevelEvent 认领。
        //    必须放在任何 return 之前：额外箭只是「多射几支」，原版那一支同样要吃屏息加成。
        if (isRanger(player)) {
            float chargePower = event.getCharge() <= 0
                    ? 1.0F : BowItem.getPowerForTime(event.getCharge());
            PENDING_SHOT.put(player.getUUID(), new PendingShot(chargePower,
                    isSteadyAimReady(player), player.level().getGameTime()));

            // ② 通用树 · 箭袋整备：25% 概率返还 1 支原版箭（创造模式不返，避免白刷）。
            if (RangerEffects.hasQuiverConservation(learned) && !player.isCreative()
                    && player.level().random.nextDouble() < RangerEffects.QUIVER_SAVE_CHANCE) {
                ItemStack refund = new ItemStack(Items.ARROW);
                if (!player.getInventory().add(refund)) {
                    player.drop(refund, false);
                }
            }
        }

        // ③ 迅捷流派：把闪避存下来的额外箭打出去
        int pending = RangerState.extraArrows(player);
        if (pending <= 0) {
            return;
        }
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
            // 额外箭保持原版伤害（不打折），这是「闪避换输出」的既有口径。
            spawnExtraArrow(player, power, 0.0F, 0.0D, null);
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

    /**
     * 箭矢入场：把「游侠射出的原版箭」认领成我们管的箭。
     *
     * <p>做两件事：</p>
     * <ol>
     *   <li><b>箭袋整备</b>：速度 ×{@value RangerEffects#QUIVER_ARROW_SPEED_BONUS}（1.20 倍）；</li>
     *   <li><b>认领出生笔记</b>：把同一 tick 记下的蓄力 / 屏息状态写进箭的 NBT，
     *       命中时 {@link #onArrowHit} 才有得读。</li>
     * </ol>
     *
     * <p>⚠ 两个防重写在这里都不能省：</p>
     * <ul>
     *   <li>额外箭直接跳过——它们的速度由 {@code spawnExtraArrow} 决定，
     *       再乘一次 1.2 会让齐射的扇形弹道变形；</li>
     *   <li>原版箭用 {@code TAG_SPEED_BUFFED} 记「已经吃过一次」：箭跨区块卸载/重载时
     *       {@code EntityJoinLevelEvent} 会再触发，不记标记就会把同一支箭越乘越快。</li>
     * </ul>
     */
    @SubscribeEvent
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof AbstractArrow arrow)) {
            return;
        }
        if (!(arrow.getOwner() instanceof ServerPlayer player)) {
            return;
        }
        if (!isRanger(player)) {
            return;
        }
        CompoundTag data = arrow.getPersistentData();
        if (data.getBoolean(EXTRA_ARROW_TAG)) {
            return;
        }
        if (data.getBoolean(TAG_SPEED_BUFFED)) {
            return;
        }
        data.putBoolean(TAG_SPEED_BUFFED, true);

        Set<String> learned = SkillTreeData.learned(player);
        if (RangerEffects.hasQuiverConservation(learned)) {
            arrow.setDeltaMovement(
                    arrow.getDeltaMovement().scale(RangerEffects.quiverSpeedMultiplier()));
        }

        // 认领同一 tick 的出生笔记：tick 必须严格相等，否则上一箭的状态会串到下一箭上。
        PendingShot pending = PENDING_SHOT.get(player.getUUID());
        if (pending == null || pending.tick() != player.level().getGameTime()) {
            return;
        }
        PENDING_SHOT.remove(player.getUUID());
        data.putDouble(TAG_ARROW_POWER, pending.power());
        if (pending.steadyAim()) {
            data.putBoolean(TAG_ARROW_STEADY, true);
        }
    }

    /**
     * 通用树 · 屏息瞄准：累计「潜行或水平静止」的 tick 数。
     *
     * <p>计数夹在 {@value RangerEffects#STEADY_AIM_HOLD_TICKS} 以内（只用于「是否 ≥ 1 秒」判断），
     * 免得长时间站着把 int 撑大。一旦移动就清零——「保持 1 秒」必须是连续 1 秒。</p>
     */
    private static void tickSteadyAim(ServerPlayer player, Set<String> learned) {
        UUID id = player.getUUID();
        if (!RangerEffects.hasSteadyAim(learned)) {
            STEADY_AIM_HOLD.remove(id);
            return;
        }
        Vec3 motion = player.getDeltaMovement();
        double horizontal = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        boolean still = player.isCrouching()
                || horizontal <= RangerEffects.STEADY_AIM_MOVE_EPSILON;
        if (!still) {
            STEADY_AIM_HOLD.remove(id);
            return;
        }
        int hold = STEADY_AIM_HOLD.getOrDefault(id, 0) + 1;
        STEADY_AIM_HOLD.put(id, Math.min(hold, RangerEffects.STEADY_AIM_HOLD_TICKS));
    }

    /** 这一箭射出时，玩家是否已经保持「潜行或静止」满 1 秒。 */
    private static boolean isSteadyAimReady(ServerPlayer player) {
        Integer hold = STEADY_AIM_HOLD.get(player.getUUID());
        return hold != null && hold >= RangerEffects.STEADY_AIM_HOLD_TICKS;
    }

    /** 每 200 tick 回收一次标记表里脱战过久的项（表的 key 是目标 UUID，必须定期收）。 */
    private static void tickMarkPrune(long now) {
        // ⚠ 哨兵必须先判：用 now - Long.MIN_VALUE 算差值会溢出成大负数，
        //   写成「now - last < 200 就 return」会让首次调用直接走进 return，标记表永远不回收。
        boolean virgin = lastMarkPruneTick == Long.MIN_VALUE;
        if (!virgin && now >= lastMarkPruneTick && now - lastMarkPruneTick < 200L) {
            return;
        }
        lastMarkPruneTick = now;
        pruneMarks(HUNTING_STACKS, HUNTING_STACK_AT, now);
        pruneMarks(VOLT_STACKS, VOLT_STACK_AT, now);
        VOLT_IMMUNITY_UNTIL.values().removeIf(until -> now > until);
    }

    private static void pruneMarks(Map<UUID, Integer> stacks, Map<UUID, Long> touchedAt, long now) {
        if (touchedAt.isEmpty()) {
            stacks.clear();
            return;
        }
        Iterator<Map.Entry<UUID, Long>> it = touchedAt.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> entry = it.next();
            if (now - entry.getValue() > RangerEffects.HUNTING_MARK_MEMORY_TICKS) {
                stacks.remove(entry.getKey());
                it.remove();
            }
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onBowUseTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() instanceof ServerPlayer player && usable(player)) {
            advanceBowDraw(event, SkillTreeData.learned(player));
        }
    }

    public static void advanceBowDraw(LivingEntityUseItemEvent.Tick event, Set<String> learned) {
        ItemStack stack = event.getItem();
        if (!isBowLike(stack) || stack.getItem() instanceof CrossbowItem) return;
        double bonus = RangerEffects.drawSpeedBonus(learned);
        int usedTicks = stack.getUseDuration() - event.getDuration();
        int extra = RangerEffects.drawAdvanceForProgress(usedTicks, bonus);
        if (extra > 0 && event.getDuration() > 1) {
            event.setDuration(Math.max(1, event.getDuration() - extra));
        }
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

    /**
     * 友军判定：把 MC 侧的四个布尔喂给 {@link TeamRules}，口径与其它 AOE 完全一致。
     *
     * <p>「友方 NPC」这一项先传 {@code false}：整合包没有统一的 NPC 标记，硬猜会把
     * 中立商人误判成敌人；同队与宠物两条已经覆盖了玩家实际会带进战斗的单位。</p>
     */
    private static boolean isFriendly(ServerPlayer player, LivingEntity target) {
        return BeastStableHandler.friendly(player, target);
    }

    /** Boss 口径：与 {@code AssassinRules#isBossByHealth} 同一条血量阈值（BossDamageRules 的注释指定）。 */
    private static boolean isBossLike(LivingEntity target) {
        return AssassinRules.isBossByHealth(target.getMaxHealth());
    }

    /** 武器门禁：不适配时给 ActionBar 提示并返回 false。 */
    private static boolean checkWeapon(ServerPlayer player, WeaponProfile profile) {
        if (WeaponGate.allows(player, profile, true)) {
            return true;
        }
        player.displayClientMessage(Component.translatable(MSG_RANGER_WEAPON), true);
        LOGGER.debug("[ranger/weapon] blocked player={} profile={}",
                player.getGameProfile().getName(), profile);
        return false;
    }

    private static boolean ready(Map<UUID, Long> table, ServerPlayer player, long now) {
        Long at = table.get(player.getUUID());
        return at == null || now >= at;
    }

    private static void startCooldown(Map<UUID, Long> table, ServerPlayer player, long now, int ticks) {
        long duration = Math.max(1L, Math.round(ticks * Config.GLOBAL_SKILL_COOLDOWN_MULTIPLIER.get()));
        table.put(player.getUUID(), now + duration);
    }

    private static void notifyMissing(ServerPlayer player, SkillNode node) {
        player.displayClientMessage(Component.translatable(node.nameKey()), true);
    }

    /** 冷却提示：技能名 + 剩余秒数（向上取整），不依赖语言层的占位符格式。 */
    private static void notifyCooldown(ServerPlayer player, SkillNode node, long remainingTicks) {
        long seconds = Math.max(1L, (Math.max(0L, remainingTicks) + 19L) / 20L);
        player.displayClientMessage(
                Component.translatable(node.nameKey()).append(Component.literal(" " + seconds + "s")),
                true);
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
        ACROBATIC_UNTIL.remove(player.getUUID());
        STEADY_AIM_HOLD.remove(player.getUUID());
        PENDING_SHOT.remove(player.getUUID());
    }

    /**
     * 清掉这名玩家在游侠侧留下的全部运行时状态（登出 / 换职业时调用）。
     *
     * <p>不碰 {@link RangerState}：那是玩家存档 NBT，登出时清它没有意义，
     * 重登后仍应按存档里的剩余时间结算。这里只清「服务端内存里按 UUID 绑的那几张表」。</p>
     *
     * <p>⚠ 新增任何「按玩家 UUID 绑的静态表」都必须加进这里，否则换职业 / 重登后
     * 冷却与窗口会跨会话残留（表现为「刚上线技能就在冷却」「一进服就无敌 30 tick」）。</p>
     */
    public static void clearPlayer(UUID id) {
        WAS_DODGING.remove(id);
        DODGE_START.remove(id);
        DRIFT.remove(id);
        DEADEYE_COOLDOWN.remove(id);
        GALE_COOLDOWN.remove(id);
        BACKSTEP_COOLDOWN.remove(id);
        ACROBATIC_UNTIL.remove(id);
        STEADY_AIM_HOLD.remove(id);
        PENDING_SHOT.remove(id);
    }

    /** 停服：所有表整体清空（{@code gameTime} 按存档独立，留着只会让下一个存档读到旧刻）。 */
    public static void reset() {
        WAS_DODGING.clear();
        DODGE_START.clear();
        DRIFT.clear();
        DEADEYE_COOLDOWN.clear();
        GALE_COOLDOWN.clear();
        BACKSTEP_COOLDOWN.clear();
        ACROBATIC_UNTIL.clear();
        STEADY_AIM_HOLD.clear();
        PENDING_SHOT.clear();
        // 标记表的 key 是<b>目标</b> UUID，不属于任何玩家，只能整表清。
        HUNTING_STACKS.clear();
        HUNTING_STACK_AT.clear();
        VOLT_STACKS.clear();
        VOLT_STACK_AT.clear();
        VOLT_IMMUNITY_UNTIL.clear();
        lastMarkPruneTick = Long.MIN_VALUE;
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
