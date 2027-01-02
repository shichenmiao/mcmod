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
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 牧师两条流派的运行时逻辑。
 *
 * <p>法术侧的入口全部在 {@code compat.ArsNouveauListener}（新生魔艺的事件，没装就不加载）。
 * 这个类只做两件与第三方无关的事：</p>
 * <ol>
 *   <li><b>治疗强化</b>：新生魔艺的治疗部件内部调 {@code LivingEntity#heal(float)}，而 Forge 的
 *       {@link LivingHealEvent} 正好在那一步派发。所以「治愈流派治疗 +50%」的落点是：
 *       监听器在效果结算前把目标<b>标记</b>一下，这里在治疗事件里按倍率放大，然后清掉标记。</li>
 *   <li><b>状态查询</b>：给命令与其它模块一个统一入口，判断「这名玩家是不是某条流派的牧师」。</li>
 * </ol>
 *
 * <p>⚠ 为什么不在标记里传具体倍率：倍率是常量（1.5），传值等于把 {@link PriestEffects}
 * 的口径复制到第二个地方；将来调数值时两处必有一处漏改。</p>
 *
 * <h2>P2-3：两棵后端树 + 通用树，全部落在本类</h2>
 * 数值口径一律下沉到 {@link PriestEffects}（零 MC 依赖、可被 selfCheck 钉住），
 * 这里只负责「什么时候挂、挂给谁、挂多久」。三块状态分开记：
 * <ul>
 *   <li><b>光牧</b>：圣光庇护的吸收盾（{@link #OUR_SHIELD}）、光辉祝福的净化、
 *       圣恩的自身回馈、神圣干预（V）；</li>
 *   <li><b>暗牧</b>：痛楚诅咒 DoT（{@link #CURSES}）、亵渎烙印易伤与死亡传染、
 *       绝望领域（V，{@link #DOMAIN_UNTIL}）、异端审判易伤、狂热献祭（V，{@link #FANATIC_UNTIL}）；</li>
 *   <li><b>通用树</b>：法力虔诚（纯口径，见 {@code PriestEffects#manaCostMultiplier}）、
 *       殉道决心（残血抗性 I + 减耗）、共鸣咏唱（半径/伤害，见 {@code PriestEffects#healRadius}）。</li>
 * </ul>
 *
 * <h2>⚠ 四条会直接造成事故的硬约束</h2>
 * <ol>
 *   <li><b>护甲修饰器必须幂等</b>：每 20 tick 对全部在线玩家维护一次，
 *       数值没变就不摘不挂（{@link Attributes#ARMOR} 每次变更都会触发一次全量属性重算）；</li>
 *   <li><b>DoT 跳伤前必须清 {@code invulnerableTime}</b>：MC 在无敌帧内只补差额，
 *       而诅咒每 0.5 秒一跳——不清的话第二跳会被上一次命中吞掉，表现是「叠了 5 层但不疼」；</li>
 *   <li><b>DoT 走 {@code indirectMagic(player, player)}</b> 而不是 {@code magic()}：
 *       前者带施法者（{@code getEntity()} 是牧师），「击杀归属」与后续吸血/回溯才认得出来；</li>
 *   <li><b>扫怪必须先过滤友军</b>：领域叠诅咒 / 洗礼的致盲击退 / 队友治疗全部走
 *       {@link BeastStableHandler#friendly} 的统一口径——漏掉宠物这一条，玩家的狗会被自己的领域诅咒死。</li>
 * </ol>
 *
 * <h2>状态为什么放内存</h2>
 * 冷却、诅咒、领域、狂热都只是「当前在线会话」的状态。写进玩家 NBT 会在切换存档时读到
 * 别的时间戳（{@code level().getGameTime()} 每个存档独立），表现是「冷却几小时」。
 * 所以登出 / 停服两处都清表。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PriestHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/priest");

    // ==================================================================
    // 属性修饰器 UUID：牧师独立固定 UUID，绝不与狂战士 / 刺客 / 剑士 / 游侠冲突
    // ==================================================================

    /**
     * 护甲效率（{@code MULTIPLY_TOTAL} 上挂 −0.50 = 只发挥 50%）。
     *
     * <p>UUID 由任务卡指定，<b>不要改</b>：确认/调试脚本按这个值反查修饰器。</p>
     */
    private static final UUID ARMOR_EFFICIENCY_ID = UUID.fromString("6c2a1b4e-0001-4000-8000-00000000c1e0");
    private static final String NAME_ARMOR_EFFICIENCY = "isekai_priest_armor_efficiency";

    /** 神圣干预：霸体（击退抗性 +1.0）。 */
    private static final UUID DIVINE_KB_ID = UUID.fromString("6c2a1b4e-0002-4000-8000-00000000c1e0");
    private static final String NAME_DIVINE_KB = "isekai_priest_divine_intervention_kb";

    // ==================================================================
    // 提示文案 key（语言层由 Wave 1 维护；缺失时只显示 key，不会崩）
    // ==================================================================

    private static final String MSG_WEAPON = "isekai.message.priest_weapon_mismatch";
    private static final String MSG_COOLDOWN = "isekai.message.skill_cooldown";
    private static final String MSG_SKILL_MISSING = "isekai.message.skill_missing";

    /** 待放大的治疗：目标 UUID → 标记过期的游戏刻。 */
    private static final Map<UUID, Long> HEAL_BOOST = new HashMap<>();

    /** 标记有效期（tick）：一次效果结算内的治疗都在同一 tick，留 2 tick 余量防止事件顺序抖动。 */
    private static final int BOOST_TTL_TICKS = 2;

    // ==================================================================
    // 运行时状态表（全部由 clearPlayer / reset 统一清理）
    // ==================================================================

    /**
     * 痛楚诅咒：<b>目标</b> UUID → 诅咒状态。
     *
     * <p>键是目标而不是牧师：同一个目标可能被两名暗牧先后叠层，后叠的接管（{@code priestId} 一起换掉），
     * 这样跳伤的治疗回馈永远记在当前那位施法者身上，不会出现「A 叠的层、B 拿的自愈」。</p>
     */
    private static final Map<UUID, CurseState> CURSES = new HashMap<>();

    /** 绝望领域：牧师 UUID → 领域到期刻。 */
    private static final Map<UUID, Long> DOMAIN_UNTIL = new HashMap<>();

    /** 狂热献祭：牧师 UUID → 状态到期刻。 */
    private static final Map<UUID, Long> FANATIC_UNTIL = new HashMap<>();

    /** 异端审判易伤：目标 UUID → 到期刻。 */
    private static final Map<UUID, Long> HERETIC_VULN = new HashMap<>();

    /** 狂热献祭易伤：目标 UUID → 到期刻。 */
    private static final Map<UUID, Long> FANATIC_VULN = new HashMap<>();

    /** 圣光庇护吸收盾：目标 UUID → 我们加的那部分盾量 + 到期刻（到期只扣回自己加的量）。 */
    private static final Map<UUID, ShieldState> OUR_SHIELD = new HashMap<>();

    /** 4 个 V 键大招的冷却截止刻。 */
    private static final Map<UUID, Long> DIVINE_READY = new HashMap<>();
    private static final Map<UUID, Long> BAPTISM_READY = new HashMap<>();
    private static final Map<UUID, Long> DOMAIN_READY = new HashMap<>();
    private static final Map<UUID, Long> FANATIC_READY = new HashMap<>();

    /** 一条诅咒的状态。 */
    private record CurseState(UUID priestId, int stacks, long expireAt, boolean profane, long nextTick) {
    }

    /** 我们加的吸收盾（到期只扣回自己加的那部分，别把金苹果的盾一起抹掉）。 */
    private record ShieldState(double amount, long expireAt) {
    }

    private PriestHandler() {
    }

    static {
        // P2-3 的 4 个 V 键大招。注册只发生在初始化期，CastSkillPacket 只读这份表。
        // 顺序与 KeySlotRouter 的优先级无关：路由层已经决定发哪个 Action，这里只做分派。
        CastSkillPacket.registerHandler(KeySlotRouter.Action.DIVINE_INTERVENTION,
                (p, sneak) -> castDivineIntervention(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.HOLY_BAPTISM,
                (p, sneak) -> castHolyBaptism(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.DOMAIN_OF_DESPAIR,
                (p, sneak) -> castDomainOfDespair(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.FANATIC_SACRIFICE,
                (p, sneak) -> castFanaticSacrifice(p));
    }

    // ==================================================================
    // 基础读取
    // ==================================================================

    public static PriestEffects.School school(ServerPlayer player) {
        if (PlayerData.getOath(player) != BloodOath.PRIEST) {
            return PriestEffects.School.NONE;
        }
        return PriestEffects.school(SkillTreeData.learned(player));
    }

    public static boolean hasSchool(ServerPlayer player) {
        return school(player) != PriestEffects.School.NONE;
    }

    private static boolean isPriest(ServerPlayer player) {
        return player != null && PlayerData.getOath(player) == BloodOath.PRIEST;
    }

    /** 按互斥组归一后的有效节点集合（脏存档里同组两个都学过时只留先学的那个）。 */
    private static Set<String> effectiveLearned(ServerPlayer player) {
        return SkillTreeRules.normalise(SkillTreeData.learned(player));
    }

    /** 服务端可结算的最基本条件：非旁观、非死亡。 */
    private static boolean usable(ServerPlayer player) {
        return player != null && !player.isSpectator() && !player.isDeadOrDying();
    }

    private static long now(ServerPlayer player) {
        return player.level().getGameTime();
    }

    // ==================================================================
    // 治疗侧（既有能力 + P2-3 光牧后端）
    // ==================================================================

    /** 由新生魔艺监听器在治疗部件结算前调用（只有治愈流派会走到这里）。 */
    public static void markHealBoost(LivingEntity target) {
        if (target == null) {
            return;
        }
        HEAL_BOOST.put(target.getUUID(), target.level().getGameTime() + BOOST_TTL_TICKS);
    }

    /**
     * 治疗落地前放大。只放大被标记过的目标、只放大一次。
     *
     * <p>同一次结算里一个目标可能被治多次（AoE + 增幅），每次都放大才是对的口径——
     * 但标记只留 2 tick，所以不会把玩家十秒后喝的治疗药水也一起放大。</p>
     */
    @SubscribeEvent
    public static void onHeal(LivingHealEvent event) {
        LivingEntity entity = event.getEntity();
        // 客户端同样会收到 LivingHealEvent，而 HEAL_BOOST 只在服务端写入；
        // 单人存档里客户端与服务端同进程、共用这份静态表，不早退就会在客户端再放大一次。
        if (entity.level().isClientSide) {
            return;
        }
        Long expire = HEAL_BOOST.get(entity.getUUID());
        if (expire == null) {
            return;
        }
        long now = entity.level().getGameTime();
        if (now > expire) {
            HEAL_BOOST.remove(entity.getUUID());
            return;
        }
        float before = event.getAmount();
        event.setAmount((float) PriestEffects.healedAmountForHealingSchool(before));
        LOGGER.info("[priest] 治疗强化 target={} {} -> {}",
                entity.getName().getString(), before, event.getAmount());
    }

    /**
     * 一次「治愈流派」治疗真正落地之后的后处理（由 {@code ArsNouveauListener} 调用）。
     *
     * <p>为什么是「落地之后」而不是「结算之前」：这一层要做的事（溢出转盾、净化后上增益、
     * 圣恩把治疗等量回馈给牧师自己）都需要知道<b>实际治了多少</b>。放在结算前只能拿到
     * 计划治疗量，溢出量算不准。调用方在 {@code heal()} 之后、用实际回复量调这里。</p>
     *
     * <p>⚠ 三个天赋互不排斥，可以同一次治疗里全部触发（圣盾线 / 光辉线本来就互斥，
     * 圣恩是它们的前置，所以真实组合只会有两种）。</p>
     *
     * @param healedAmount 实际治疗量（治愈流派已经乘过 +50% 之后的数值）
     */
    public static void onHolyHealResolved(ServerPlayer priest, LivingEntity target, double healedAmount) {
        if (priest == null || target == null || healedAmount <= 0.0D) {
            return;
        }
        if (!usable(priest) || !isPriest(priest)) {
            return;
        }
        Set<String> learned = effectiveLearned(priest);
        if (!PriestEffects.hasHealing(learned)) {
            return;
        }
        long now = now(priest);

        // ---- 圣光庇护：溢出治疗转吸收盾（总盾量上限 25% 最大生命，15 秒衰减） ----
        if (learned.contains(SkillNode.HOLY_AEGIS.id())) {
            double gain = PriestEffects.holyAegisShieldGain(learned, healedAmount,
                    target.getHealth(), target.getMaxHealth(), target.getAbsorptionAmount());
            if (gain > 0.0D) {
                target.setAbsorptionAmount(target.getAbsorptionAmount() + (float) gain);
                OUR_SHIELD.merge(target.getUUID(),
                        new ShieldState(gain, now + PriestEffects.HOLY_AEGIS_DURATION_TICKS),
                        (old, added) -> new ShieldState(old.amount() + added.amount(),
                                Math.max(old.expireAt(), added.expireAt())));
            }
        }

        // ---- 光辉祝福：净化最多 2 个负面 + 8 秒力量 II / 抗性 I / 速度 I ----
        if (learned.contains(SkillNode.RADIANT_BLESSING.id())) {
            int cleansed = cleanseHarmful(target, PriestEffects.RADIANT_BLESSING_CLEANSE_MAX);
            int ticks = PriestEffects.RADIANT_BLESSING_BUFF_TICKS;
            target.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST,
                    ticks, 1, false, true, true));
            target.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,
                    ticks, 0, false, true, true));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
                    ticks, 0, false, true, true));
            LOGGER.debug("[priest] 光辉祝福 cleansed={} target={}", cleansed, target.getName().getString());
        }

        // ---- 圣恩：治别人时自己也回等量 + 5 秒急迫 I / 速度 I ----
        if (learned.contains(SkillNode.SACRED_GRACE.id()) && target != priest) {
            priest.heal((float) healedAmount);
            int ticks = PriestEffects.SACRED_GRACE_BUFF_TICKS;
            priest.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED,
                    ticks, 0, false, true, true));
            priest.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
                    ticks, 0, false, true, true));
        }
    }

    /**
     * 一次「伤害流派」法术伤害真正落地之后的后处理（由 {@code ArsNouveauListener} 调用）。
     *
     * <p>做五件事：队友治疗分摊、狂信之血自愈、痛楚诅咒叠层、狂热献祭的凋零/易伤、
     * 异端审判易伤。全部只依赖「实际打出的伤害」，不修改本次伤害本身——
     * 增伤口径在 {@link PriestEffects#darkSpellDamageMultiplier} 里，由施法侧乘。</p>
     */
    public static void onDarkSpellDamage(ServerPlayer priest, LivingEntity target, double actualDamage) {
        if (priest == null || target == null || actualDamage <= 0.0D) {
            return;
        }
        if (!usable(priest) || !isPriest(priest)) {
            return;
        }
        Set<String> learned = effectiveLearned(priest);
        if (!PriestEffects.hasDamage(learned)) {
            return;
        }
        long now = now(priest);

        // ---- 伤害的 50% 治疗半径内友军玩家 / 宠物 ----
        double share = PriestEffects.teammateHeal(learned, actualDamage);
        if (share > 0.0D) {
            healFriendlyAround(priest, PriestEffects.healRadius(learned), share);
        }

        // ---- 狂信之血：25% 自愈 ----
        if (learned.contains(SkillNode.ZEALOUS_BLOOD.id())) {
            priest.heal((float) (actualDamage * PriestEffects.ZEALOUS_SELF_LIFESTEAL));
        }

        // ---- 痛楚诅咒：叠 1 层（上限 5 层、8 秒） ----
        if (learned.contains(SkillNode.CURSE_OF_AGONY.id())) {
            addCurse(priest, target, 1, now);
        }

        // ---- 狂热献祭：4 秒凋零 II + 4 秒 25% 易伤 ----
        if (isFanaticSacrificeActive(priest)) {
            target.addEffect(new MobEffectInstance(MobEffects.WITHER, 80, 1, false, true, true));
            FANATIC_VULN.put(target.getUUID(), now + 80L);
        }

        // ---- 异端审判：8 秒 30% 易伤 ----
        if (learned.contains(SkillNode.HERETIC_INQUISITION.id())) {
            HERETIC_VULN.put(target.getUUID(), now + PriestEffects.HERETIC_VULN_TICKS);
        }
    }

    // ==================================================================
    // 状态查询（供其它 Handler / 命令使用）
    // ==================================================================

    /** 这名牧师的绝望领域此刻是否生效。 */
    public static boolean isDomainOfDespairActive(ServerPlayer priest) {
        if (priest == null) {
            return false;
        }
        Long until = DOMAIN_UNTIL.get(priest.getUUID());
        return until != null && now(priest) < until;
    }

    /** 这名牧师此刻是否处于狂热献祭状态。 */
    public static boolean isFanaticSacrificeActive(ServerPlayer priest) {
        if (priest == null) {
            return false;
        }
        Long until = FANATIC_UNTIL.get(priest.getUUID());
        return until != null && now(priest) < until;
    }

    // ==================================================================
    // 痛楚诅咒：叠层 / 跳伤引擎 / 死亡传染
    // ==================================================================

    /**
     * 给目标叠诅咒。
     *
     * <p>层数到 {@link PriestEffects#CURSE_MAX_STACKS} 封顶，但<b>持续时间会刷新</b>——
     * 这让「持续命中」成为维持高层数的必要条件，而不是每次命中都从 0 重新叠 8 秒。</p>
     */
    private static void addCurse(ServerPlayer priest, LivingEntity target, int gained, long now) {
        UUID targetId = target.getUUID();
        CurseState previous = CURSES.get(targetId);
        int stacks = gained;
        if (previous != null && now < previous.expireAt()) {
            stacks = previous.stacks() + gained;
        }
        stacks = Math.max(1, Math.min(PriestEffects.CURSE_MAX_STACKS, stacks));
        boolean profane = effectiveLearned(priest).contains(SkillNode.PROFANE_BRAND.id());
        CURSES.put(targetId, new CurseState(priest.getUUID(), stacks,
                now + PriestEffects.CURSE_DURATION_TICKS, profane,
                now + PriestEffects.CURSE_BASE_INTERVAL_TICKS));
        // 效果只做显示与层数可视（amplifier = 层数 - 1）；真实跳伤在 tick 引擎里结算
        target.addEffect(new MobEffectInstance(ModEffects.CURSE_OF_AGONY.get(),
                PriestEffects.CURSE_DURATION_TICKS, stacks - 1, false, true, true));
    }

    /**
     * 每 10 tick 的诅咒巡检。
     *
     * <p>⚠ 两个节奏不要合成一个：<b>巡检</b>固定 10 tick（决定最快响应粒度），
     * <b>跳伤</b>由 {@code nextTick} 决定（域外 20 tick / 域内 10 tick）。若把巡检也按域外 20 tick 跑，
     * 领域一开，第一次翻频要等最多 20 tick 才生效，玩家会觉得「领域没生效」。</p>
     */
    private static void tickCurses(MinecraftServer server) {
        if (CURSES.isEmpty()) {
            return;
        }
        // ⚠ 必须用 Iterator：这里既要「跳到下一个」也要「删掉当前项」，
        // 直接在 for-each 里 CURSES.remove(key) 会抛 ConcurrentModificationException
        // （服务端主线程抛出去 = 整个 tick 链断掉）。
        Iterator<Map.Entry<UUID, CurseState>> iterator = CURSES.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, CurseState> entry = iterator.next();
            UUID targetId = entry.getKey();
            CurseState state = entry.getValue();
            ServerPlayer priest = server.getPlayerList().getPlayer(state.priestId());
            if (priest == null) {
                // 施法者离线：诅咒失去归属，直接停跳（保留层数也没有结算者）
                iterator.remove();
                continue;
            }
            long now = now(priest);
            if (now >= state.expireAt()) {
                iterator.remove();
                continue;
            }
            LivingEntity target = findEntity(priest, targetId);
            if (target == null || !target.isAlive()) {
                // 跨维度 / 已卸载 / 已死亡：本维度不再维持这条诅咒
                iterator.remove();
                continue;
            }

            // 亵渎烙印：带诅咒目标持续缓慢 I（40 tick 刷新，比 8 秒的诅咒短，保证断链后自动消失）
            if (state.profane()) {
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                        40, 0, false, false, true));
            }

            if (now < state.nextTick()) {
                continue;
            }
            int interval = isInsideAnyDomain(target, now)
                    ? PriestEffects.CURSE_DOMAIN_INTERVAL_TICKS
                    : PriestEffects.CURSE_BASE_INTERVAL_TICKS;
            double damage = PriestEffects.curseTickDamage(state.stacks());
            target.invulnerableTime = 0;
            target.hurt(priest.damageSources().indirectMagic(priest, priest), (float) damage);

            // DoT 跳伤同样回馈：50% 治疗 8 格友军、25% 治疗牧师自身（与直伤完全一致的口径）
            healFriendlyAround(priest, PriestEffects.healRadius(effectiveLearned(priest)),
                    damage * PriestEffects.DAMAGE_SHARE_TO_TEAMMATES);
            priest.heal((float) (damage * PriestEffects.ZEALOUS_SELF_LIFESTEAL));

            // setValue 只换值、不动结构，迭代中安全
            entry.setValue(new CurseState(state.priestId(), state.stacks(), state.expireAt(),
                    state.profane(), now + interval));
        }
    }

    /**
     * 死亡传染（亵渎烙印）。
     *
     * <p>只传染「剩余层数与剩余时长」，不刷新成满层满时长：否则一次击杀就能让整片怪群直接满层，
     * 亵渎烙印会从「单体维持」变成「无限扩散」。传染目标取最近 2 个非友军。</p>
     */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim == null || victim.level().isClientSide) {
            return;
        }
        CurseState curse = CURSES.remove(victim.getUUID());
        if (curse == null || !curse.profane()) {
            return;
        }
        ServerPlayer priest = findOnline(curse.priestId());
        if (priest == null) {
            return;
        }
        long now = now(priest);
        if (now >= curse.expireAt()) {
            return;
        }
        AABB box = victim.getBoundingBox().inflate(PriestEffects.PROFANE_BRAND_SPREAD_RADIUS);
        List<LivingEntity> candidates = new ArrayList<>(victim.level().getEntitiesOfClass(
                LivingEntity.class, box,
                e -> e != victim && e.isAlive() && !isFriendly(priest, e)));
        candidates.sort(Comparator.comparingDouble((LivingEntity e) -> e.distanceToSqr(victim)));
        int remaining = (int) Math.max(20L, curse.expireAt() - now);
        int spread = 0;
        for (LivingEntity next : candidates) {
            if (spread >= PriestEffects.PROFANE_BRAND_SPREAD_MAX) {
                break;
            }
            CURSES.put(next.getUUID(), new CurseState(curse.priestId(), curse.stacks(),
                    now + remaining, true, now + PriestEffects.CURSE_BASE_INTERVAL_TICKS));
            next.addEffect(new MobEffectInstance(ModEffects.CURSE_OF_AGONY.get(),
                    remaining, curse.stacks() - 1, false, true, true));
            spread++;
        }
        if (spread > 0) {
            LOGGER.debug("[priest] 亵渎烙印传染 from={} spread={} stacks={}",
                    victim.getName().getString(), spread, curse.stacks());
        }
    }

    // ==================================================================
    // 伤害乘区：神圣干预减伤 / 目标侧易伤 / 绝望领域全来源增伤
    // ==================================================================

    /**
     * 伤害落地前的乘区。
     *
     * <p>放在 {@link EventPriority#LOWEST}：其它模组的增伤 / 减伤都已经改完，
     * 这里只做「本模组定义的最后一段倍率」，不会与它们的计算顺序打架。</p>
     *
     * <p>⚠ 三层易伤是<b>加法</b>（亵渎 15% + 异端 30% + 狂热 25%），
     * 再与绝望领域的 +30% 做<b>乘法</b>：易伤属于「目标身上的标记」，
     * 领域属于「场地效果」，两者来源不同，乘法才能体现叠满时的爆发感。</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim == null || victim.level().isClientSide) {
            return;
        }
        float amount = event.getAmount();
        if (amount <= 0.0F) {
            return;
        }
        long now = victim.level().getGameTime();

        // ---- 神圣干预：4 秒内 50% 减伤（效果本身就代表「谁被护佑」，不用反查施法者） ----
        if (victim.hasEffect(ModEffects.DIVINE_INTERVENTION.get())) {
            amount *= (float) (1.0D - PriestEffects.DIVINE_INTERVENTION_DR);
        }

        // ---- 目标侧易伤 ----
        double vulnerability = vulnerabilityAgainst(victim, now);
        // ---- 绝望领域：域内敌人受到的全来源伤害 +30% ----
        double domainBonus = domainDamageBonus(victim, now);
        if (vulnerability > 0.0D || domainBonus > 0.0D) {
            amount *= (float) ((1.0D + vulnerability) * (1.0D + domainBonus));
        }
        event.setAmount(amount);
    }

    private static double vulnerabilityAgainst(LivingEntity victim, long now) {
        double vulnerability = 0.0D;
        CurseState curse = CURSES.get(victim.getUUID());
        if (curse != null && curse.profane() && now < curse.expireAt()) {
            vulnerability += PriestEffects.PROFANE_BRAND_VULN;
        }
        Long heretic = HERETIC_VULN.get(victim.getUUID());
        if (heretic != null) {
            if (now < heretic) {
                vulnerability += PriestEffects.HERETIC_VULN_BONUS;
            } else {
                HERETIC_VULN.remove(victim.getUUID());
            }
        }
        Long fanatic = FANATIC_VULN.get(victim.getUUID());
        if (fanatic != null) {
            if (now < fanatic) {
                vulnerability += PriestEffects.FANATIC_SACRIFICE_VULN;
            } else {
                FANATIC_VULN.remove(victim.getUUID());
            }
        }
        return vulnerability;
    }

    /** 目标是否站在某个生效中的绝望领域里（且不是领域主人的友军）。 */
    private static double domainDamageBonus(LivingEntity victim, long now) {
        if (DOMAIN_UNTIL.isEmpty()) {
            return 0.0D;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return 0.0D;
        }
        double radiusSqr = PriestEffects.DOMAIN_DESPAIR_RADIUS * PriestEffects.DOMAIN_DESPAIR_RADIUS;
        for (Map.Entry<UUID, Long> entry : DOMAIN_UNTIL.entrySet()) {
            if (now >= entry.getValue()) {
                continue;
            }
            ServerPlayer owner = server.getPlayerList().getPlayer(entry.getKey());
            if (owner == null || owner.level() != victim.level()) {
                continue;
            }
            if (owner.distanceToSqr(victim) > radiusSqr) {
                continue;
            }
            if (isFriendly(owner, victim)) {
                continue;
            }
            return PriestEffects.DOMAIN_DESPAIR_ALL_DMG_BONUS;
        }
        return 0.0D;
    }

    private static boolean isInsideAnyDomain(LivingEntity target, long now) {
        return domainDamageBonus(target, now) > 0.0D;
    }

    // ==================================================================
    // 4 个 V 键大招
    // ==================================================================

    /**
     * 神圣干预（V，光牧 A 线终端，60 秒 CD）：自身 4 秒 50% 减伤 + 霸体，
     * 同时把护佑扩散给 {@value PriestEffects#DIVINE_INTERVENTION_RADIUS} 格内友军。
     *
     * <p>减伤不在施放时算，而是在 {@link #onLivingHurt} 里按「身上有没有这个效果」乘——
     * 这样扩散给友军的那份不需要任何额外判定，同一个效果同时是状态显示与减伤判据。</p>
     */
    public static void castDivineIntervention(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!learned.contains(SkillNode.DIVINE_INTERVENTION.id())) {
            notifyMissing(player, SkillNode.DIVINE_INTERVENTION);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.PRIEST_HEALING)) {
            return;
        }
        if (!ready(DIVINE_READY, player)) {
            notifyCooldown(player, DIVINE_READY);
            return;
        }
        int ticks = PriestEffects.DIVINE_INTERVENTION_TICKS;
        applyDivineProtection(player, ticks);
        AABB box = player.getBoundingBox().inflate(PriestEffects.DIVINE_INTERVENTION_RADIUS);
        for (LivingEntity ally : player.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && isFriendly(player, e))) {
            applyDivineProtection(ally, ticks);
        }
        startCooldown(DIVINE_READY, player, PriestEffects.DIVINE_INTERVENTION_CD_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.divine_intervention_cast"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.BEACON_ACTIVATE,
                SoundSource.PLAYERS, 0.7F, 1.2F);
        player.serverLevel().sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);
        LOGGER.info("[priest] 神圣干预 player={} ticks={}", player.getGameProfile().getName(), ticks);
    }

    /**
     * 圣光洗礼（V，光牧 B 线终端，55 秒 CD）：12 格友军回复 40% 已损生命 + 增益，
     * 8 格敌人失明 3 秒并击退。
     *
     * <p>「回已损血的 40%」而不是固定值：洗礼的定位是团战翻盘，必须对残血目标最有效；
     * 固定治疗量会让满血队友白吃一半收益，也会让残血坦克吃不够。</p>
     */
    public static void castHolyBaptism(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!learned.contains(SkillNode.HOLY_BAPTISM.id())) {
            notifyMissing(player, SkillNode.HOLY_BAPTISM);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.PRIEST_HEALING)) {
            return;
        }
        if (!ready(BAPTISM_READY, player)) {
            notifyCooldown(player, BAPTISM_READY);
            return;
        }
        int ticks = PriestEffects.RADIANT_BLESSING_BUFF_TICKS;

        // ---- 友军：回复 40% 已损生命 + 力量 II / 抗性 I / 速度 I ----
        AABB allyBox = player.getBoundingBox().inflate(PriestEffects.HOLY_BAPTISM_RADIUS);
        for (LivingEntity ally : player.serverLevel().getEntitiesOfClass(LivingEntity.class, allyBox,
                e -> e.isAlive() && isFriendly(player, e))) {
            float missing = Math.max(0.0F, ally.getMaxHealth() - ally.getHealth());
            ally.heal((float) (missing * PriestEffects.HOLY_BAPTISM_HEAL_MISSING_RATIO));
            ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, ticks, 1, false, true, true));
            ally.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, ticks, 0, false, true, true));
            ally.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ticks, 0, false, true, true));
        }

        // ---- 敌人：失明 3 秒 + 向外击退 ----
        AABB enemyBox = player.getBoundingBox().inflate(PriestEffects.HOLY_BAPTISM_ENEMY_RADIUS);
        for (LivingEntity enemy : player.serverLevel().getEntitiesOfClass(LivingEntity.class, enemyBox,
                e -> e.isAlive() && !isFriendly(player, e))) {
            enemy.addEffect(new MobEffectInstance(MobEffects.BLINDNESS,
                    PriestEffects.HOLY_BAPTISM_BLIND_TICKS, 0, false, true, true));
            double dx = enemy.getX() - player.getX();
            double dz = enemy.getZ() - player.getZ();
            double length = Math.max(1.0E-4D, Math.sqrt(dx * dx + dz * dz));
            enemy.push(dx / length * 0.6D, 0.35D, dz / length * 0.6D);
            enemy.hurtMarked = true;
        }

        startCooldown(BAPTISM_READY, player, PriestEffects.HOLY_BAPTISM_CD_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.holy_baptism_cast"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP,
                SoundSource.PLAYERS, 0.7F, 1.1F);
        player.serverLevel().sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);
        player.serverLevel().sendParticles(ParticleTypes.HEART, player.getX(), player.getY() + 1, player.getZ(),
                8, 0.85, 0.6, 0.85, 0.1);
        LOGGER.info("[priest] 圣光洗礼 player={}", player.getGameProfile().getName());
    }

    /**
     * 绝望领域（V，暗牧 A 线终端，50 秒 CD）：8 秒领域。
     *
     * <p>三件事同时生效：</p>
     * <ol>
     *   <li>施放瞬间给 8 格内敌人叠 2 层诅咒（不用等下一次法术命中）；</li>
     *   <li>域内敌人受到全来源伤害 +30%（{@link #domainDamageBonus}）；</li>
     *   <li>域内诅咒的跳频翻倍（{@link PriestEffects#CURSE_DOMAIN_INTERVAL_TICKS}）。</li>
     * </ol>
     */
    public static void castDomainOfDespair(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!learned.contains(SkillNode.DOMAIN_OF_DESPAIR.id())) {
            notifyMissing(player, SkillNode.DOMAIN_OF_DESPAIR);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.PRIEST_DAMAGE)) {
            return;
        }
        if (!ready(DOMAIN_READY, player)) {
            notifyCooldown(player, DOMAIN_READY);
            return;
        }
        long now = now(player);
        int ticks = PriestEffects.DOMAIN_DESPAIR_TICKS;
        DOMAIN_UNTIL.put(player.getUUID(), now + ticks);
        player.addEffect(new MobEffectInstance(ModEffects.DOMAIN_OF_DESPAIR.get(),
                ticks, 0, false, true, true));

        AABB box = player.getBoundingBox().inflate(PriestEffects.DOMAIN_DESPAIR_RADIUS);
        int affected = 0;
        for (LivingEntity enemy : player.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive() && !isFriendly(player, e))) {
            addCurse(player, enemy, 2, now);
            affected++;
        }
        startCooldown(DOMAIN_READY, player, PriestEffects.DOMAIN_DESPAIR_CD_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.domain_of_despair_cast"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.WITHER_AMBIENT,
                SoundSource.PLAYERS, 0.6F, 0.7F);
        player.serverLevel().sendParticles(ParticleTypes.SOUL, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);
        player.serverLevel().sendParticles(ParticleTypes.WITCH, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);
        LOGGER.info("[priest] 绝望领域 player={} enemies={}",
                player.getGameProfile().getName(), affected);
    }

    /**
     * 狂热献祭（V，暗牧 B 线终端，45 秒 CD）：支付当前生命的 20%（至少留 1 点），
     * 换 8 秒 +45% 法术伤害，命中目标再吃 25% 易伤。
     *
     * <p>⚠ 代价走 {@code setHealth} 而不是 {@code hurt()}：这是「献祭」不是「挨打」，
     * 走受伤通道会触发无敌帧、盔甲减伤、甚至别的模组的受伤监听（例如狂战士的吸血回溯），
     * 让一次主动技能变成不可控的连锁事件。</p>
     */
    public static void castFanaticSacrifice(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!learned.contains(SkillNode.FANATIC_SACRIFICE.id())) {
            notifyMissing(player, SkillNode.FANATIC_SACRIFICE);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.PRIEST_DAMAGE)) {
            return;
        }
        if (!ready(FANATIC_READY, player)) {
            notifyCooldown(player, FANATIC_READY);
            return;
        }
        long now = now(player);
        int ticks = PriestEffects.FANATIC_SACRIFICE_TICKS;

        float cost = (float) (player.getHealth() * PriestEffects.FANATIC_SACRIFICE_HP_COST);
        player.setHealth(Math.max(1.0F, player.getHealth() - cost));

        FANATIC_UNTIL.put(player.getUUID(), now + ticks);
        player.addEffect(new MobEffectInstance(ModEffects.FANATIC_SACRIFICE.get(),
                ticks, 0, false, true, true));
        startCooldown(FANATIC_READY, player, PriestEffects.FANATIC_SACRIFICE_CD_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.fanatic_sacrifice_cast"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.BLAZE_SHOOT,
                SoundSource.PLAYERS, 0.6F, 0.9F);
        player.serverLevel().sendParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);
        player.serverLevel().sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);
        LOGGER.info("[priest] 狂热献祭 player={} cost={} hp={}",
                player.getGameProfile().getName(), cost, player.getHealth());
    }

    // ==================================================================
    // 周期维护：护甲 50% / 霸体 / 殉道决心 / 圣盾衰减
    // ==================================================================

    /**
     * 每 10 tick 一次的全局巡检：诅咒 DoT + 每 20 tick 的被动维护。
     *
     * <p>为什么用 {@code server.getTickCount()} 而不是自己的计数器：服务器时停 / 单机暂停后
     * 自增计数会与真实刻漂移，而 {@code getTickCount()} 就是引擎自己的时钟。</p>
     */
    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        MinecraftServer server = event.getServer();
        long tick = server.getTickCount();
        if (tick % 10L != 0L) {
            return;
        }
        if (tick % 200L == 0L) {
            long now = server.overworld().getGameTime();
            HEAL_BOOST.values().removeIf(until -> now > until);
            HERETIC_VULN.values().removeIf(until -> now >= until);
            FANATIC_VULN.values().removeIf(until -> now >= until);
            DOMAIN_UNTIL.values().removeIf(until -> now >= until);
            FANATIC_UNTIL.values().removeIf(until -> now >= until);
        }
        tickCurses(server);
        if (tick % 20L == 0L) {
            expireShields(server);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                refreshPassives(player);
            }
        }
    }

    /**
     * 两秒一次的被动维护（幂等：数值没变就不摘挂，避免每 tick 一次护甲重算）。
     *
     * <p>护甲修饰器在这里而不是在治疗/伤害事件里挂：它是「这个玩家是流派牧师」的静态属性，
     * 事件里挂等于每次施法都要查一遍学习表。</p>
     */
    private static void refreshPassives(ServerPlayer player) {
        if (!usable(player)) {
            removeModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID);
            removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, DIVINE_KB_ID);
            return;
        }
        Set<String> learned = effectiveLearned(player);
        boolean priest = isPriest(player);
        boolean hasSchool = PriestEffects.hasHealing(learned) || PriestEffects.hasDamage(learned);

        // ---- 护甲效率：学了任意流派 → −0.50 MULTIPLY_TOTAL；非牧师 / 洗点 → 摘掉 ----
        double efficiency = priest && hasSchool ? PriestEffects.armorEfficiency(learned) : 1.0D;
        if (efficiency < 1.0D) {
            applyModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID, NAME_ARMOR_EFFICIENCY,
                    efficiency - 1.0D, AttributeModifier.Operation.MULTIPLY_TOTAL);
        } else {
            removeModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID);
        }

        // ---- 神圣干预：霸体（击退抗性 +1.0，存在即挂，效果结束自动摘） ----
        if (player.hasEffect(ModEffects.DIVINE_INTERVENTION.get())) {
            applyModifier(player, Attributes.KNOCKBACK_RESISTANCE, DIVINE_KB_ID, NAME_DIVINE_KB,
                    1.0D, AttributeModifier.Operation.ADDITION);
        } else {
            removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, DIVINE_KB_ID);
        }

        // ---- 殉道决心：残血（< 40%）挂抗性 I（60 tick 刷新，条件消失后最多残留 3 秒） ----
        boolean martyr = priest
                && learned.contains(SkillNode.MARTYR_RESOLVE.id())
                && player.getMaxHealth() > 0.0F
                && player.getHealth() / player.getMaxHealth() < PriestEffects.MARTYR_HP_THRESHOLD;
        if (martyr) {
            player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,
                    60, 0, false, true, true));
        }
    }

    /**
     * 圣盾到期衰减 + 冷却表清理（每 20 tick 全局跑一次，不是每个玩家一次）。
     *
     * <p>⚠ 不能直接 {@code setAbsorptionAmount(0)}：金苹果 / 别的模组也会给 absorption，
     * 清零会把它们一起抹掉。所以入表时记下我们加的量与到期刻，过期按差额扣。</p>
     */
    private static void expireShields(MinecraftServer server) {
        if (OUR_SHIELD.isEmpty() && DIVINE_READY.isEmpty() && BAPTISM_READY.isEmpty()
                && DOMAIN_READY.isEmpty() && FANATIC_READY.isEmpty()) {
            return;
        }
        // 冷却清理只需要一个粗略时钟：下面留了 1200 tick 的余量，跨维度的 gameTime 差异吃不掉它
        long now = server.overworld().getGameTime();
        OUR_SHIELD.entrySet().removeIf(entry -> {
            if (now < entry.getValue().expireAt()) {
                return false;
            }
            ServerPlayer target = findOnline(entry.getKey());
            if (target != null) {
                double current = target.getAbsorptionAmount();
                target.setAbsorptionAmount((float) Math.max(0.0D, current - entry.getValue().amount()));
            }
            return true;
        });
        // 冷却表顺手清理过期项，避免长时间在线玩家把 Map 撑大
        DIVINE_READY.entrySet().removeIf(e -> e.getValue() < now - 1200L);
        BAPTISM_READY.entrySet().removeIf(e -> e.getValue() < now - 1200L);
        DOMAIN_READY.entrySet().removeIf(e -> e.getValue() < now - 1200L);
        FANATIC_READY.entrySet().removeIf(e -> e.getValue() < now - 1200L);
    }

    // ==================================================================
    // 工具：友军 / 治疗分摊 / 冷却 / 提示 / 修饰器
    // ==================================================================

    private static boolean isFriendly(ServerPlayer player, LivingEntity target) {
        return BeastStableHandler.friendly(player, target);
    }

    /** 治疗半径内的友军玩家与宠物，每个回复 {@code amount}。 */
    private static void healFriendlyAround(ServerPlayer priest, double radius, double amount) {
        if (amount <= 0.0D || priest == null) {
            return;
        }
        AABB box = priest.getBoundingBox().inflate(Math.max(0.0D, radius));
        List<LivingEntity> allies = priest.serverLevel().getEntitiesOfClass(LivingEntity.class, box,
                e -> e.isAlive()
                        && isFriendly(priest, e));
        for (LivingEntity ally : allies) {
            ally.heal((float) amount);
        }
    }

    /** 净化最多 {@code max} 个 HARMFUL 效果，返回实际清除数量。 */
    private static int cleanseHarmful(LivingEntity target, int max) {
        List<MobEffect> toRemove = new ArrayList<>();
        for (MobEffectInstance instance : target.getActiveEffects()) {
            if (toRemove.size() >= max) {
                break;
            }
            if (instance.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                toRemove.add(instance.getEffect());
            }
        }
        for (MobEffect effect : toRemove) {
            target.removeEffect(effect);
        }
        return toRemove.size();
    }

    private static void applyDivineProtection(LivingEntity target, int ticks) {
        target.addEffect(new MobEffectInstance(ModEffects.DIVINE_INTERVENTION.get(),
                ticks, 0, false, true, true));
        if (target instanceof ServerPlayer player && player.hasEffect(ModEffects.DIVINE_INTERVENTION.get())) {
            applyModifier(player, Attributes.KNOCKBACK_RESISTANCE, DIVINE_KB_ID, NAME_DIVINE_KB,
                    1.0D, AttributeModifier.Operation.ADDITION);
        }
    }

    private static LivingEntity findEntity(ServerPlayer priest, UUID targetId) {
        Entity entity = priest.serverLevel().getEntity(targetId);
        return entity instanceof LivingEntity living ? living : null;
    }

    private static ServerPlayer findOnline(UUID playerId) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.getPlayerList().getPlayer(playerId);
    }

    /** 武器门禁：不适配时给该流派的 ActionBar 提示。 */
    private static boolean checkWeapon(ServerPlayer player, WeaponProfile profile) {
        if (WeaponGate.allows(player, profile, true)) {
            return true;
        }
        player.displayClientMessage(Component.translatable(MSG_WEAPON), true);
        LOGGER.debug("[priest/weapon] blocked player={} profile={}",
                player.getGameProfile().getName(), profile);
        return false;
    }

    private static boolean ready(Map<UUID, Long> table, ServerPlayer player) {
        Long at = table.get(player.getUUID());
        return at == null || now(player) >= at;
    }

    private static void startCooldown(Map<UUID, Long> table, ServerPlayer player, int ticks) {
        table.put(player.getUUID(), now(player) + PriestEffects.cooldownTicks(
                ticks, Config.GLOBAL_SKILL_COOLDOWN_MULTIPLIER.get()));
    }

    private static void notifyCooldown(ServerPlayer player, Map<UUID, Long> table) {
        Long at = table.get(player.getUUID());
        long now = now(player);
        long seconds = at == null ? 0L : Math.max(0L, (at - now + 19L) / 20L);
        player.displayClientMessage(Component.translatable(MSG_COOLDOWN, seconds), true);
    }

    private static void notifyMissing(ServerPlayer player, SkillNode node) {
        player.displayClientMessage(Component.translatable(MSG_SKILL_MISSING,
                Component.translatable(node.nameKey())), true);
    }

    /** 幂等挂修饰器：先比数值，只有变了才摘-挂（理由见 BerserkerP1Handler 同名方法）。 */
    private static void applyModifier(LivingEntity entity, Attribute attribute, UUID id,
                                      String name, double amount,
                                      AttributeModifier.Operation operation) {
        if (entity == null) {
            return;
        }
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(id);
        if (existing != null) {
            if (existing.getOperation() == operation
                    && Math.abs(existing.getAmount() - amount) < 1.0E-9D) {
                return;
            }
            instance.removeModifier(id);
        }
        instance.addTransientModifier(new AttributeModifier(id, name, amount, operation));
    }

    private static void removeModifier(LivingEntity entity, Attribute attribute, UUID id) {
        if (entity == null) {
            return;
        }
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    // ==================================================================
    // 生命周期
    // ==================================================================

    /**
     * 技能树变化后重算（由 {@code SkillTreeHandler} 在学习 / 遗忘后调用）。
     *
     * <p>没流派了就把修饰器与运行时状态全部摘干净；否则玩家会带着上一套领域/诅咒继续打架。
     * ⚠ 不能 {@code clear()} 整张 {@link #HEAL_BOOST}：那张表的键是<b>被治疗目标</b>，
     * 表里可能有别的牧师队友刚在同一个 tick 打上的 2-tick 标记。</p>
     */
    public static void reapplySkills(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (!hasSchool(player)) {
            if (DIVINE_READY.containsKey(player.getUUID())) {
                player.removeEffect(ModEffects.DIVINE_INTERVENTION.get());
            }
            player.removeEffect(ModEffects.DOMAIN_OF_DESPAIR.get());
            player.removeEffect(ModEffects.FANATIC_SACRIFICE.get());
            ShieldState shield = OUR_SHIELD.remove(player.getUUID());
            if (shield != null) {
                player.setAbsorptionAmount((float) Math.max(0, player.getAbsorptionAmount() - shield.amount()));
            }
            removeModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID);
            removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, DIVINE_KB_ID);
            clearPlayer(player.getUUID());
        }
    }

    /** 清掉这个 UUID 在牧师侧留下的全部状态（登出 / 换职业时调用）。 */
    public static void clearPlayer(UUID id) {
        HEAL_BOOST.remove(id);
        CURSES.remove(id);
        // 以该玩家为施法者的诅咒一并清：归属者不再结算，留着只会白占表
        CURSES.entrySet().removeIf(entry -> entry.getValue().priestId().equals(id));
        DOMAIN_UNTIL.remove(id);
        FANATIC_UNTIL.remove(id);
        HERETIC_VULN.remove(id);
        FANATIC_VULN.remove(id);
        OUR_SHIELD.remove(id);
        DIVINE_READY.remove(id);
        BAPTISM_READY.remove(id);
        DOMAIN_READY.remove(id);
        FANATIC_READY.remove(id);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            removeModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID);
            removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, DIVINE_KB_ID);
            clearPlayer(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        // 标记 / 诅咒 / 冷却里的到期刻来自 getGameTime()，跨存档没有意义
        HEAL_BOOST.clear();
        CURSES.clear();
        DOMAIN_UNTIL.clear();
        FANATIC_UNTIL.clear();
        HERETIC_VULN.clear();
        FANATIC_VULN.clear();
        OUR_SHIELD.clear();
        DIVINE_READY.clear();
        BAPTISM_READY.clear();
        DOMAIN_READY.clear();
        FANATIC_READY.clear();
    }

    public static String statusLine(ServerPlayer player) {
        Set<String> learned = effectiveLearned(player);
        return String.format(
                "school=%s learned=%d pendingHealBoosts=%d curses=%d domain=%s fanatic=%s shield=%.1f",
                school(player), learned.size(), HEAL_BOOST.size(), CURSES.size(),
                isDomainOfDespairActive(player), isFanaticSacrificeActive(player),
                player.getAbsorptionAmount());
    }
}
