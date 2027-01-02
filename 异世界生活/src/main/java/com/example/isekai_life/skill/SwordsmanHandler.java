package com.example.isekai_life.skill;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.WeaponGate;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.network.CastSkillPacket;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.SyncSwordsmanPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.WeaponRules.WeaponKind;
import com.example.isekai_life.skill.WeaponRules.WeaponProfile;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 剑士「盾卫流派」与「盾牌反击」的运行时逻辑。
 *
 * <h2>挑衅（盾卫流派）</h2>
 * 每 {@link SwordsmanEffects#TAUNT_REFRESH_TICKS} tick 扫一次周围的 {@link Enemy}，
 * 把「目标不是你」的改成你。只改 {@code Mob#setTarget}，不碰阵营、不碰 AI 其它字段。
 *
 * <p>为什么不每 tick 扫：16 格内的实体查询是 O(实体数)，每 tick 对每个剑士都做一次没必要；
 * 0.5 秒一次足够让怪在接近过程中就锁定你。</p>
 *
 * <h2>盾牌反击</h2>
 * 判定链是三步，缺一不可：
 * <ol>
 *   <li><b>受伤</b>：{@link LivingDamageEvent}（护甲/吸收之后的最终伤害）里记下
 *       「受伤前血量 + 最终伤害 + 来源」；只记<b>防御形态</b>（举盾或用 EF 招架）下的伤害；</li>
 *   <li><b>按攻击</b>：{@link AttackEntityEvent}（原版路径）与「剑士造成伤害」
 *       （{@link LivingHurtEvent}，覆盖 EF 的攻击通道）任一触发都算；</li>
 *   <li><b>窗口内</b>：超出 {@link SwordsmanEffects#counterWindowTicks} 就作废
 *       （重盾蓄能把它从 0.5 秒放宽到 0.7 秒）。</li>
 * </ol>
 *
 * <p>⚠ 为什么「使该伤害无效」用<b>回血</b>而不是取消事件：受伤时还不知道玩家会不会按攻击，
 * 事件早就过去了。回血到受伤前的那一刻，等价于这一下没打中；比「先取消再补算」稳，
 * 也不会让伤害数字/击退/音效消失（玩家看得见自己挨了一下、然后弹回去）。</p>
 *
 * <h2>P2-1：两条互斥流派 + 通用树</h2>
 * <ul>
 *   <li><b>盾卫流</b>（<b>剑 + 盾</b>，{@link WeaponProfile#SWORDSMAN_SHIELD}）：护甲效率 130%、
 *       盾势 5 层、分担痛楚、荆棘盾击、壁垒誓约（V）、不动要塞（V）；</li>
 *   <li><b>剑势 / 决斗流</b>（<b>纯刃，禁盾</b>，{@link WeaponProfile#SWORDSMAN_BLADE}）：护甲效率 80%、
 *       剑势 5/6 层、精准拆招、断钢决斗、压迫优势、破势突刺（V）、剑意余波（V）；</li>
 *   <li><b>通用树</b>（{@link WeaponProfile#NONE}，两条流派都能点）：招架精通、稳固架势、迅捷突进。</li>
 * </ul>
 *
 * <h2>⚠ 三条会直接造成事故的硬约束</h2>
 * <ol>
 *   <li><b>分担痛楚必须防递归</b>：A 与 B 互相在 8 格内时，「A 受伤 → B 承接 → B 受伤 → A 承接」
 *       会无限递归直到 {@code StackOverflowError}（真机上表现为服务端主线程崩溃）。
 *       所以承接前把承接者 UUID 放进 {@link #IN_SHARE_PAIN_TRANSFER}，在 {@code finally} 移除；
 *       事件入口第一件事就是检查受伤者是否已在集合里。</li>
 *   <li><b>剑意余波同样要防递归</b>：额外斩击是在 {@link LivingHurtEvent} 里再发起一次
 *       {@code hurt()}，不拦就会自己触发自己。{@link #IN_AFTERSHOCK} 的用法与上面一致。</li>
 *   <li><b>扫怪必须先过滤友军</b>：荆棘盾击 / 盾反扇形 / 破盾都走 {@link BeastStableHandler#friendly}
 *       的统一口径——漏掉宠物这一条，玩家的狗会被自己的盾反打死。</li>
 * </ol>
 *
 * <h2>状态为什么放内存</h2>
 * 冷却、层数、反击窗口都只是「当前在线会话」的状态。写进玩家 NBT 会在切换存档时读到
 * 别的时间戳（{@code level().getGameTime()} 每个存档独立），表现是「冷却几小时」。
 * 所以登出 / 停服两处都清表。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SwordsmanHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/swordsman");

    // ==================================================================
    // 属性修饰器 UUID：剑士独立固定 UUID，绝不与狂战士（4a1b2c3d-…）/ 刺客冲突
    // ==================================================================

    /** 护甲效率：盾卫 +30% / 剑势 −20%（{@code MULTIPLY_TOTAL}）。 */
    private static final UUID ARMOR_EFFICIENCY_ID = UUID.fromString("7f3a9c21-1010-4b00-9a00-00000000bb01");
    /** 不动要塞：护甲额外 +50%。 */
    private static final UUID FORTRESS_ARMOR_ID = UUID.fromString("7f3a9c21-1010-4b00-9a00-00000000bb02");
    /** 不动要塞：霸体（击退抗性 +1.0）。 */
    private static final UUID FORTRESS_KB_ID = UUID.fromString("7f3a9c21-1010-4b00-9a00-00000000bb03");
    /** 剑势：每层 +4% 攻击力。 */
    private static final UUID BLADE_ATTACK_ID = UUID.fromString("7f3a9c21-1010-4b00-9a00-00000000bb04");
    /** 剑势：每层 +3% 移速。 */
    private static final UUID BLADE_SPEED_ID = UUID.fromString("7f3a9c21-1010-4b00-9a00-00000000bb05");
    /** 压迫优势：满层剑势 +20% 攻速。 */
    private static final UUID PRESS_ATTACK_SPEED_ID = UUID.fromString("7f3a9c21-1010-4b00-9a00-00000000bb06");
    /** 稳固架势：+30% 击退抗性。 */
    private static final UUID STEADFAST_KB_ID = UUID.fromString("7f3a9c21-1010-4b00-9a00-00000000bb07");
    /** 迅捷突进：命中后 3 秒 +15% 移速。 */
    private static final UUID SWIFT_LUNGE_SPEED_ID = UUID.fromString("7f3a9c21-1010-4b00-9a00-00000000bb08");

    private static final String NAME_ARMOR_EFFICIENCY = "isekai_swordsman_armor_efficiency";
    private static final String NAME_FORTRESS_ARMOR = "isekai_swordsman_fortress_armor";
    private static final String NAME_FORTRESS_KB = "isekai_swordsman_fortress_kb";
    private static final String NAME_BLADE_ATTACK = "isekai_swordsman_blade_attack";
    private static final String NAME_BLADE_SPEED = "isekai_swordsman_blade_speed";
    private static final String NAME_PRESS_ATTACK_SPEED = "isekai_swordsman_press_attack_speed";
    private static final String NAME_STEADFAST_KB = "isekai_swordsman_steadfast_kb";
    private static final String NAME_SWIFT_LUNGE_SPEED = "isekai_swordsman_swift_lunge_speed";

    // ==================================================================
    // 提示文案 key（语言层由 Wave 1 维护；缺失时只显示 key，不会崩）
    // ==================================================================

    private static final String MSG_SHIELD_WEAPON = "isekai.message.swordsman_shield_weapon";
    private static final String MSG_BLADE_WEAPON = "isekai.message.swordsman_blade_weapon";
    private static final String MSG_COOLDOWN = "isekai.message.skill_cooldown";
    private static final String MSG_SKILL_MISSING = "isekai.message.skill_missing";
    private static final String MSG_SHIELD_COUNTER = "isekai.message.shield_counter";

    // ==================================================================
    // 运行时状态表（全部由 clearPlayer / reset 统一清理）
    // ==================================================================

    /** 待反击的伤害：玩家 UUID → 记录。 */
    private static final Map<UUID, PendingCounter> PENDING = new HashMap<>();

    /** 上一次挑衅扫描的刻。 */
    private static final Map<UUID, Long> LAST_TAUNT = new HashMap<>();

    /** 盾势层数 + 到期刻。 */
    private static final Map<UUID, StackState> SHIELD_STACKS = new HashMap<>();

    /** 剑势层数 + 到期刻。 */
    private static final Map<UUID, StackState> BLADE_STACKS = new HashMap<>();

    /** 举盾叠盾势的节流刻。 */
    private static final Map<UUID, Long> LAST_GUARD_STACK = new HashMap<>();

    /** 荆棘盾击的 0.5 秒防刷刻。 */
    private static final Map<UUID, Long> LAST_THORN = new HashMap<>();

    /** 精准拆招窗口截止刻。 */
    private static final Map<UUID, Long> PRECISE_PARRY_UNTIL = new HashMap<>();

    /** 破势突刺窗口截止刻。 */
    private static final Map<UUID, Long> STANCE_THRUST_UNTIL = new HashMap<>();

    /** 剑意余波窗口截止刻。 */
    private static final Map<UUID, Long> AFTERSHOCK_UNTIL = new HashMap<>();

    /** 断钢决斗：最后交互目标 + 记忆截止刻。 */
    private static final Map<UUID, UUID> DUEL_TARGET = new HashMap<>();
    private static final Map<UUID, Long> DUEL_TARGET_UNTIL = new HashMap<>();

    /** 稳固架势：受击后 2 秒减伤窗口。 */
    private static final Map<UUID, Long> STEADFAST_UNTIL = new HashMap<>();

    /** 迅捷突进：命中后 3 秒移速窗口 + 本轮窗口的增伤是否已消费。 */
    private static final Map<UUID, Long> SWIFT_SPEED_UNTIL = new HashMap<>();
    private static final Set<UUID> SWIFT_SPENT = new HashSet<>();

    /** 任意生物最后一次出手的刻（破势突刺判「刚攻击过」用）。 */
    private static final Map<UUID, Long> LAST_ATTACK_TICK = new HashMap<>();

    /** 4 个 V 键大招的冷却截止刻。 */
    private static final Map<UUID, Long> BULWARK_READY = new HashMap<>();
    private static final Map<UUID, Long> FORTRESS_READY = new HashMap<>();
    private static final Map<UUID, Long> THRUST_READY = new HashMap<>();
    private static final Map<UUID, Long> AFTERSHOCK_READY = new HashMap<>();

    /** 上次同步给客户端的六元组（脏标记：没变就不发包）。 */
    private static final Map<UUID, SyncState> LAST_SYNC = new HashMap<>();

    /** 正在承接「分担痛楚」的剑士（防 A ↔ B 无限递归）。 */
    private static final Set<UUID> IN_SHARE_PAIN_TRANSFER = new HashSet<>();

    /** 正在结算「剑意余波」额外斩击的剑士（防自触发递归）。 */
    private static final Set<UUID> IN_AFTERSHOCK = new HashSet<>();

    /** 上一 tick 是剑士的玩家：用于「切换职业时摘掉全部修饰器」只做一次。 */
    private static final Set<UUID> LAST_KNOWN_SWORDSMAN = new HashSet<>();

    /**
     * 一次待反击的伤害。
     *
     * <p>⚠ 只存攻击者的<b>实体 id</b>，不存 {@link Entity} 引用：这张表会一直留到反击窗口过期
     * 或玩家登出，存强引用等于把「已经离开世界的目标」钉在内存里（目标换维度 / 被卸载后
     * 也不会被回收）。结算时按 id 从玩家所在世界重取，取不到就当作源已消失，只回血不反弹。</p>
     */
    private record PendingCounter(long hurtTick, float healthBefore, float amount, int sourceEntityId) {
    }

    /** 层数 + 到期刻（{@code level().getGameTime()}）。 */
    private record StackState(int count, long expireAt) {
    }

    /** 同步脏标记：字段与 {@link SyncSwordsmanPacket} 一一对应。 */
    private record SyncState(int shieldStacks, int bladeStacks, int bladeMaxStacks,
                             int aftershockTicks, int bulwarkTicks, int fortressTicks) {
    }

    private SwordsmanHandler() {
    }

    static {
        // P2-1 的 4 个 V 键大招。注册只发生在初始化期，CastSkillPacket 只读这份表。
        // 顺序与 KeySlotRouter 的优先级无关：路由层已经决定发哪个 Action，这里只做分派。
        CastSkillPacket.registerHandler(KeySlotRouter.Action.BULWARK_VOW,
                (p, sneak) -> castBulwarkVow(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.IMMOVABLE_FORTRESS,
                (p, sneak) -> castImmovableFortress(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.STANCE_BREAKER_THRUST,
                (p, sneak) -> castStanceBreakerThrust(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.BLADE_AFTERSHOCK,
                (p, sneak) -> castBladeAftershock(p));
    }

    // ==================================================================
    // 基础读取
    // ==================================================================

    private static boolean isSwordsman(ServerPlayer player) {
        return PlayerData.getOath(player) == BloodOath.SWORDSMAN;
    }

    private static Set<String> learned(ServerPlayer player) {
        return SkillTreeData.learned(player);
    }

    /** 按互斥组归一后的有效节点集合（脏存档里同组两个都学过时只留先学的那个）。 */
    private static Set<String> effectiveLearned(ServerPlayer player) {
        return SkillTreeRules.normalise(SkillTreeData.learned(player));
    }

    /** 服务端可结算的最基本条件：非客户端、非旁观、职业是剑士。 */
    private static boolean usable(ServerPlayer player) {
        return player != null && !player.level().isClientSide
                && !player.isSpectator() && isSwordsman(player);
    }

    private static long now(ServerPlayer player) {
        return player.level().getGameTime();
    }

    // ==================================================================
    // 每 tick：挑衅 / 盾势 / 状态维护 / 同步
    // ==================================================================

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        UUID id = player.getUUID();

        // 换职业 / 旁观：摘掉全部修饰器并清运行时状态（只做一次，靠 LAST_KNOWN_SWORDSMAN 判断）
        if (!isSwordsman(player) || player.isSpectator()) {
            if (LAST_KNOWN_SWORDSMAN.remove(id)) {
                removeAllModifiers(player);
                clearRuntimeState(id);
            }
            return;
        }
        LAST_KNOWN_SWORDSMAN.add(id);
        if (!player.isAlive()) {
            return;
        }

        long now = now(player);
        Set<String> learned = effectiveLearned(player);

        updateExpiry(player, learned, now);
        passives(player, learned);
        guardStackTick(player, learned, now);
        tauntTick(player, learned, now);
        sendSync(player, learned);
    }

    /** 挑衅：只对盾卫流、且武器配置符合「剑 + 盾」时生效。 */
    private static void tauntTick(ServerPlayer player, Set<String> learned, long now) {
        if (!SwordsmanEffects.hasShieldGuard(learned) || !SwordsmanEffects.isShieldSchool(learned)) {
            LAST_TAUNT.remove(player.getUUID());
            return;
        }
        Long last = LAST_TAUNT.get(player.getUUID());
        // now < last = 换了存档（getGameTime 每个存档独立，新存档从 0 起）。
        // 那种情况下差值恒为负，「等够 TAUNT_REFRESH_TICKS」永远不成立 → 挑衅长期失效，
        // 所以时间戳「比现在还晚」也要当作过期，直接覆盖。
        if (last != null && now >= last && now - last < SwordsmanEffects.TAUNT_REFRESH_TICKS) {
            return;
        }
        // ⚠ 武器判定必须放在节流<b>之后</b>：WeaponGate 每次都要读两条手的物品 + 反射问 EpicFight
        //   武器类别，放节流之前等于每 tick 对每个盾卫做一次（0.5 秒一次已经足够及时）。
        if (!WeaponGate.allows(player, WeaponProfile.SWORDSMAN_SHIELD, true)) {
            LAST_TAUNT.remove(player.getUUID());
            return;
        }
        LAST_TAUNT.put(player.getUUID(), now);
        tauntNearby(player);
    }

    private static void tauntNearby(ServerPlayer player) {
        List<Mob> mobs = player.level().getEntitiesOfClass(Mob.class,
                player.getBoundingBox().inflate(SwordsmanEffects.TAUNT_RADIUS));
        int pulled = 0;
        for (Mob mob : mobs) {
            if (!(mob instanceof Enemy) || !mob.isAlive() || mob.isRemoved()) {
                continue;
            }
            if (SwordsmanEffects.shouldTaunt(true, mob.getTarget() == player)) {
                mob.setTarget(player);
                pulled++;
            }
        }
        if (pulled > 0) {
            LOGGER.info("[swordsman] 挑衅 player={} pulled={}",
                    player.getGameProfile().getName(), pulled);
        }
    }

    /**
     * 举盾维持叠盾势：每 {@value SwordsmanEffects#SHIELD_STANCE_GUARD_INTERVAL_TICKS} tick 一层。
     *
     * <p>这里只读原版 {@code isBlocking()}、<b>不</b>调 {@code EpicFightBridge.isGuarding}：
     * 后者每次都要 {@code Class.forName} + {@code getMethod}，放每 tick 会变成 60 次/秒/人的反射。
     * EF 的招架姿态只在「受伤」这一低频路径上判定（见 {@link #onDamaged}），够用。</p>
     */
    private static void guardStackTick(ServerPlayer player, Set<String> learned, long now) {
        boolean shieldSchool = SwordsmanEffects.isShieldSchool(learned);
        if (!shieldSchool || !player.isBlocking()) {
            LAST_GUARD_STACK.remove(player.getUUID());
            return;
        }
        Long last = LAST_GUARD_STACK.get(player.getUUID());
        if (last != null && now >= last
                && now - last < SwordsmanEffects.SHIELD_STANCE_GUARD_INTERVAL_TICKS) {
            return;
        }
        LAST_GUARD_STACK.put(player.getUUID(), now);
        addShieldStack(player, 1);
    }

    // ==================================================================
    // 盾牌反击
    // ==================================================================

    /**
     * 记录一次「防御形态下挨的伤害」。
     *
     * <p>用 {@code LivingDamageEvent}：{@code amount} 已经过护甲与吸收盾，是玩家血条上真正掉的那一截；
     * {@code entity.getHealth()} 在这一刻还是受伤前的值，正好一起存下来当还原目标。</p>
     *
     * <p>同时承担两个被动：<b>荆棘盾击</b>（格挡时对 4 格内非友军震荡）与
     * <b>稳固架势</b>（受击后 2 秒减伤窗口）的触发。</p>
     */
    @SubscribeEvent
    public static void onDamaged(LivingDamageEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || !isSwordsman(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        boolean shieldSchool = SwordsmanEffects.isShieldSchool(learned);
        boolean guarding = isGuarding(player);

        // ---- 盾卫流：记录待反击 ----
        if (shieldSchool && SwordsmanEffects.hasShieldCounter(learned)
                && guarding && event.getAmount() > 0.0F) {
            Entity source = event.getSource().getEntity();
            PENDING.put(player.getUUID(), new PendingCounter(
                    now(player), player.getHealth(), event.getAmount(),
                    source == null ? -1 : source.getId()));
        }

        // ---- 荆棘盾击：格挡时震荡（0.5 秒防刷） ----
        if (shieldSchool && SwordsmanEffects.hasThornShieldBash(learned) && guarding) {
            thornShieldBash(player);
        }
    }

    /** 原版攻击通道：按攻击键命中实体。 */
    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            tryCounter(player);
        }
    }

    /** EF 的攻击通道不一定走 {@link AttackEntityEvent}，所以「造成伤害」也算按了攻击。 */
    @SubscribeEvent
    public static void onDealDamage(LivingHurtEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer player
                && player != event.getEntity()
                && !player.level().isClientSide) {
            tryCounter(player);
        }
    }

    /**
     * 结算一次盾牌反击。
     *
     * <p>结算顺序有语义，不能调换：</p>
     * <ol>
     *   <li>按<b>出手前</b>的盾势算荆棘倍率（层数是这一击的加成，不是下一击的）；</li>
     *   <li>回血抵消伤害；</li>
     *   <li>对来源（壁垒誓约期间升级为 3 格扇形）结算反弹；</li>
     *   <li>不动要塞：追加破甲额外伤害 + 眩晕；</li>
     *   <li>最后消费盾势并叠 1 层（盾反本身也叠盾势）。</li>
     * </ol>
     */
    private static void tryCounter(ServerPlayer player) {
        UUID id = player.getUUID();
        PendingCounter pending = PENDING.get(id);
        if (pending == null) {
            return;
        }
        long now = now(player);
        Set<String> learned = effectiveLearned(player);
        if (!SwordsmanEffects.isShieldSchool(learned)
                || !SwordsmanEffects.withinCounterWindow(learned, pending.hurtTick(), now)) {
            PENDING.remove(id);
            return;
        }
        PENDING.remove(id);
        if (!player.isAlive()) {
            return;
        }

        player.setHealth(Math.min(player.getMaxHealth(), pending.healthBefore()));

        int stacks = shieldStacks(player);
        double multiplier = SwordsmanEffects.counterDamageMultiplier(learned, stacks);
        double reflected = SwordsmanEffects.reflectedDamage(pending.amount()) * multiplier;

        Entity source = pending.sourceEntityId() < 0
                ? null : player.level().getEntity(pending.sourceEntityId());

        if (source instanceof LivingEntity living && isFriendly(player, living)) {
            source = null;
        }
        boolean bulwark = player.hasEffect(ModEffects.BULWARK_VOW.get());
        int hit;
        if (bulwark) {
            // 壁垒誓约：升级为 3 格扇形范围反击，友军过滤、清无敌帧
            hit = counterFan(player, reflected);
        } else {
            hit = 0;
            if (source instanceof LivingEntity living && living != player && living.isAlive()) {
                living.invulnerableTime = 0;
                living.hurt(player.damageSources().playerAttack(player), (float) reflected);
                hit = 1;
            }
        }

        boolean fortress = player.hasEffect(ModEffects.IMMOVABLE_FORTRESS.get());
        if (fortress) {
            fortifyCounter(player, source, reflected);
        }

        // 荆棘盾击：消费盾势；盾反本身再叠 1 层
        if (SwordsmanEffects.hasThornShieldBash(learned)) {
            thornShieldBash(player);
            SHIELD_STACKS.remove(id);
        }
        feedback(player, SoundEvents.SHIELD_BLOCK, 0.8F, 1.1F, ParticleTypes.CRIT, 12);
        addShieldStack(player, 1);

        player.displayClientMessage(Component.translatable(
                MSG_SHIELD_COUNTER, (int) Math.ceil(reflected)), true);
        LOGGER.info("[swordsman] 盾牌反击 player={} negated={} reflected={} mult={} fan={} hit={} fortress={}",
                player.getGameProfile().getName(), pending.amount(), reflected, multiplier, bulwark, hit, fortress);
    }

    /**
     * 壁垒誓约的扇形反击：前方 ±60°、{@value SwordsmanEffects#BULWARK_VOW_FAN_RADIUS} 格内的非友军。
     *
     * <p>用点积而不是包围盒判扇形：包围盒会把背后的怪也打进去，玩家会觉得「盾反穿模」。</p>
     *
     * @return 实际命中的目标数
     */
    private static int counterFan(ServerPlayer player, double damage) {
        if (damage <= 0.0D) {
            return 0;
        }
        double radius = SwordsmanEffects.BULWARK_VOW_FAN_RADIUS;
        Vec3 look = player.getLookAngle();
        AABB box = player.getBoundingBox().inflate(radius);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !isFriendly(player, e)
                        && e.distanceTo(player) <= radius);
        int hit = 0;
        for (LivingEntity target : targets) {
            Vec3 to = target.position().subtract(player.position());
            if (to.lengthSqr() > 1.0E-4D && look.dot(to.normalize()) < 0.5D) {
                continue;
            }
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().playerAttack(player), (float) damage);
            hit++;
        }
        return hit;
    }

    /**
     * 不动要塞的盾反追加：50% 破甲额外伤害 + 1.5 秒眩晕。
     *
     * <p>破甲伤害按目标护甲被无视的那一截折算（{@link SwordsmanEffects#fortressArmorPierce}），
     * 所以对轻甲目标收益小、对重甲 Boss 收益大——这正是「不动如山」该有的手感。</p>
     */
    private static void fortifyCounter(ServerPlayer player, Entity source, double reflected) {
        int stunned = 0;
        if (source instanceof LivingEntity living && living.isAlive() && living != player) {
            double pierce = SwordsmanEffects.fortressArmorPierce(reflected, living.getArmorValue());
            if (pierce > 0.0D) {
                living.invulnerableTime = 0;
                living.hurt(player.damageSources().indirectMagic(player, player), (float) pierce);
            }
            applyFortressStun(living);
            stunned = 1;
        }
        // 壁垒誓约的扇形目标同样吃破甲 + 眩晕（不动要塞与壁垒誓约可以同时开着）
        if (player.hasEffect(ModEffects.BULWARK_VOW.get())) {
            double radius = SwordsmanEffects.BULWARK_VOW_FAN_RADIUS;
            Vec3 look = player.getLookAngle();
            List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class,
                    player.getBoundingBox().inflate(radius),
                    e -> e != player && e.isAlive() && !isFriendly(player, e)
                            && e.distanceTo(player) <= radius);
            for (LivingEntity target : targets) {
                Vec3 to = target.position().subtract(player.position());
                if (to.lengthSqr() > 1.0E-4D && look.dot(to.normalize()) < 0.5D) {
                    continue;
                }
                applyFortressStun(target);
                stunned++;
            }
        }
        if (stunned > 0) {
            LOGGER.info("[swordsman] 不动要塞盾反 player={} stunTargets={}",
                    player.getGameProfile().getName(), stunned);
        }
    }

    /** 眩晕：缓慢 V + 虚弱 IV + 挖掘疲劳 IV，1.5 秒。 */
    private static void applyFortressStun(LivingEntity target) {
        target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                SwordsmanEffects.FORTRESS_STUN_TICKS, 4, false, true, true));
        target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,
                SwordsmanEffects.FORTRESS_STUN_TICKS, 3, false, true, true));
        target.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN,
                SwordsmanEffects.FORTRESS_STUN_TICKS, 3, false, true, true));
    }

    /** 防御形态：原版举盾，或 EF 的招架/防御姿态。 */
    private static boolean isGuarding(ServerPlayer player) {
        return player.isBlocking() || EpicFightBridge.isGuarding(player);
    }

    // ==================================================================
    // 荆棘盾击
    // ==================================================================

    /**
     * 荆棘盾击：格挡 / 盾反时对 {@value SwordsmanEffects#THORN_BASH_RADIUS} 格内非友军造成
     * 「攻击力 × 0.8 + 护甲 × 0.4」震荡伤害并击退。
     *
     * <p>0.5 秒防刷（{@value SwordsmanEffects#THORN_BASH_INTERVAL_TICKS} tick）：
     * 多段攻击 / 群体伤害会在一 tick 内反复触发受伤事件，不节流会把周围的怪瞬间清空。</p>
     */
    private static void thornShieldBash(ServerPlayer player) {
        UUID id = player.getUUID();
        long now = now(player);
        Long last = LAST_THORN.get(id);
        if (last != null && now >= last && now - last < SwordsmanEffects.THORN_BASH_INTERVAL_TICKS) {
            return;
        }
        LAST_THORN.put(id, now);

        double damage = SwordsmanEffects.thornBashDamage(
                player.getAttributeValue(Attributes.ATTACK_DAMAGE), player.getArmorValue());
        if (damage <= 0.0D) {
            return;
        }
        double radius = SwordsmanEffects.THORN_BASH_RADIUS;
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(radius),
                e -> e != player && e.isAlive() && !isFriendly(player, e)
                        && e.distanceTo(player) <= radius);
        int hit = 0;
        for (LivingEntity target : targets) {
            // ⚠ 清无敌帧：MC 在无敌帧内只补差额，AOE 会打出 0.2 / 1.0 这类碎数字
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().indirectMagic(player, player), (float) damage);
            Vec3 dir = target.position().subtract(player.position());
            if (dir.lengthSqr() > 1.0E-4D) {
                Vec3 flat = new Vec3(dir.x, 0.0D, dir.z).normalize().scale(0.6D);
                target.push(flat.x, 0.25D, flat.z);
            }
            hit++;
        }
        if (hit > 0) {
            LOGGER.info("[swordsman] 荆棘盾击 player={} damage={} hit={}",
                    player.getGameProfile().getName(), damage, hit);
        }
    }

    // ==================================================================
    // 分担痛楚（HIGH：必须在其它减伤之前把伤害切开）
    // ==================================================================

    /**
     * 分担痛楚：8 格内友军（玩家 / 宠物）受伤时，剑士承接 40%。
     *
     * <p>⚠ <b>防无限递归是这个方法的第一职责</b>：A 与 B 互相在 8 格内时，
     * 「A 受伤 → B 承接 → B 受伤 → A 承接」会一直递归到栈溢出。守卫分两层：</p>
     * <ol>
     *   <li>入口处：受伤者 UUID 已在 {@link #IN_SHARE_PAIN_TRANSFER} 中 → 直接返回
     *       （这一条是本方法的递归刹车）；</li>
     *   <li>承接时：把<b>承接者</b> UUID 加入集合，在 {@code finally} 移除——
     *       保证异常路径也不会把标记留成「永久免疫分伤」。</li>
     * </ol>
     *
     * <p>承接后还要<b>同步</b>开一次盾牌反击窗口（来源=原攻击者）并叠 1 层盾势：
     * 否则「替队友挨打」这件事对盾卫流没有任何收益，玩家会关掉这个被动。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onSharePain(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || victim.isRemoved()) {
            return;
        }
        UUID victimId = victim.getUUID();
        // ⚠ 递归刹车：正在承接别人的剑士又挨打 → 不再转嫁
        if (IN_SHARE_PAIN_TRANSFER.contains(victimId)) {
            return;
        }
        if (victim.getServer() == null) {
            return;
        }
        List<ServerPlayer> players = victim.getServer().getPlayerList().getPlayers();
        long now = victim.level().getGameTime();
        for (ServerPlayer swordsman : players) {
            if (swordsman.level() != victim.level() || swordsman == victim
                    || !isSwordsman(swordsman) || !swordsman.isAlive()) {
                continue;
            }
            Set<String> learned = effectiveLearned(swordsman);
            if (!SwordsmanEffects.isShieldSchool(learned)
                    || !SwordsmanEffects.hasSharePain(learned)) {
                continue;
            }
            if (!WeaponGate.allows(swordsman, WeaponProfile.SWORDSMAN_SHIELD, true)) {
                continue;
            }
            if (swordsman.distanceToSqr(victim)
                    > SwordsmanEffects.SHARE_PAIN_RADIUS * SwordsmanEffects.SHARE_PAIN_RADIUS) {
                continue;
            }
            if (!isFriendly(swordsman, victim)) {
                continue;
            }
            // 只由第一名符合条件的剑士承接，避免多个盾卫把伤害反复转嫁
            double shared = SwordsmanEffects.sharePainDamage(event.getAmount());
            if (shared <= 0.0D) {
                return;
            }
            float healthBefore = swordsman.getHealth();
            Entity source = event.getSource().getEntity();
            UUID swordsmanId = swordsman.getUUID();
            event.setAmount((float) (event.getAmount() - shared));

            IN_SHARE_PAIN_TRANSFER.add(swordsmanId);
            try {
                swordsman.hurt(swordsman.damageSources().magic(), (float) shared);
            } finally {
                IN_SHARE_PAIN_TRANSFER.remove(swordsmanId);
            }

            // 承接 = 挨了一记「防御形态下的伤害」：刷新反击窗口，并叠 1 层盾势
            PENDING.put(swordsmanId, new PendingCounter(now, healthBefore, (float) shared,
                    source == null ? -1 : source.getId()));
            addShieldStack(swordsman, 1);
            LOGGER.info("[swordsman] 分担痛楚 swordsman={} victim={} shared={}",
                    swordsman.getGameProfile().getName(), victim.getType(), shared);
            return;
        }
    }

    // ==================================================================
    // 受击减伤：重盾蓄能 / 壁垒誓约光环 / 稳固架势
    // ==================================================================

    /**
     * 剑士侧的受击减伤，一次事件里按顺序结算。
     *
     * <ol>
     *   <li><b>稳固架势</b>：窗口内的伤害 −15%，然后刷新窗口（2 秒）。先算后刷——
     *       「受击后 2 秒减伤」不该保护触发它的那一击；</li>
     *   <li><b>重盾蓄能</b>：举盾状态下受魔法 / 弹射物伤害 −20%；</li>
     *   <li><b>壁垒誓约光环</b>：8 格内有带 {@code BULWARK_VOW} 的友军剑士时 −30%
     *       （队友的宠物也算，所以这一条对所有 {@link LivingEntity} 生效）。</li>
     * </ol>
     */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onSwordsmanHurt(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) {
            return;
        }
        float amount = event.getAmount();

        // ---- 壁垒誓约光环：对任意友军（含宠物）生效 ----
        if (inBulwarkAura(victim)) {
            amount = (float) SwordsmanEffects.afterBulwarkReduction(true, amount);
        }

        // ---- 剑士本人：稳固架势 / 重盾蓄能 ----
        if (victim instanceof ServerPlayer player && isSwordsman(player)) {
            Set<String> learned = effectiveLearned(player);
            UUID id = player.getUUID();
            long now = now(player);

            boolean steadfast = isWindowActive(STEADFAST_UNTIL, id, now);
            if (steadfast && SwordsmanEffects.hasSteadfastStance(learned)) {
                amount = (float) SwordsmanEffects.afterSteadfastReduction(true, amount);
            }
            if (SwordsmanEffects.hasSteadfastStance(learned)) {
                STEADFAST_UNTIL.put(id, now + SwordsmanEffects.STEADFAST_DR_TICKS);
            }

            if (SwordsmanEffects.hasHeavyShieldCharge(learned)
                    && SwordsmanEffects.isShieldSchool(learned)
                    && isGuarding(player)
                    && isMagicOrRanged(event.getSource())) {
                amount = (float) (amount * (1.0D - SwordsmanEffects.HEAVY_SHIELD_MAGIC_RANGED_DR));
            }
        }

        event.setAmount(amount);
    }

    /** 伤害来源是否魔法 / 弹射物（重盾蓄能的减伤范围）。 */
    private static boolean isMagicOrRanged(net.minecraft.world.damagesource.DamageSource source) {
        // 1.20.1 的 DamageSource 没有 isProjectile()：要用标签判定。
        // 标签走 DamageTypeTags.IS_PROJECTILE，与箭矢/投掷物的注册口径一致，
        // 自定义模组的弹射物只要挂在同一 damage type 标签上就能被识别。
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) {
            return true;
        }
        String id = source.getMsgId();
        return id != null && id.contains("magic");
    }

    /**
     * 目标是否处在某个「壁垒誓约」剑士的光环里。
     *
     * <p>光环挂在剑士自己身上（{@code ModEffects.BULWARK_VOW}），效果覆盖半径内的友军，
     * 所以这里遍历在线玩家找「带效果 + 距离够 + 是友军」。在线玩家数量个位数，
     * 每次受伤遍历一遍比维护一张「谁在谁的光环里」的缓存更不容易出错。</p>
     */
    private static boolean inBulwarkAura(LivingEntity victim) {
        if (victim.getServer() == null) {
            return false;
        }
        double radius = SwordsmanEffects.BULWARK_VOW_RADIUS;
        for (ServerPlayer swordsman : victim.getServer().getPlayerList().getPlayers()) {
            if (swordsman.level() != victim.level() || !swordsman.hasEffect(ModEffects.BULWARK_VOW.get())) {
                continue;
            }
            if (swordsman.distanceToSqr(victim) > radius * radius) {
                continue;
            }
            if (isFriendly(swordsman, victim)) {
                return true;
            }
        }
        return false;
    }

    // ==================================================================
    // 剑势 / 决斗流：近战命中
    // ==================================================================

    /**
     * 记录任意生物的出手时刻（破势突刺判「目标最近 20t 内刚攻击过」）。
     *
     * <p>⚠ 表按实体 UUID 存、停服清空：战斗里涉及的实体是几十个量级，
     * 不清理会在长会话里慢慢涨（但不会引用实体对象，不会阻止 GC）。</p>
     */
    @SubscribeEvent
    public static void onAnyAttack(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (attacker instanceof LivingEntity living && !living.level().isClientSide) {
            long now = living.level().getGameTime();
            LAST_ATTACK_TICK.put(living.getUUID(), now);
            if (LAST_ATTACK_TICK.size() > 256) {
                LAST_ATTACK_TICK.values().removeIf(tick -> SwordsmanEffects.attackRecordExpired(tick, now));
            }
        }
    }

    /**
     * 剑势流近战命中：叠剑势、精准拆招、破势突刺、断钢决斗、剑意余波、通用树倍率。
     *
     * <p>放在 {@link EventPriority#LOWEST}：其它模组的增伤/减伤都已经改完，
     * 这里按最终值乘倍率与补穿透伤，不会被后面的监听者放大回去。只认
     * {@code msgId == "player"} 的直伤——{@code indirectMagic(player, player)} 的 msgId 是
     * {@code indirect_magic}，不排除的话荆棘盾击/余波斩击会互相触发。</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMeleeHit(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || event.getEntity() == player) {
            return;
        }
        if (!"player".equals(event.getSource().getMsgId())) {
            return;
        }
        if (IN_AFTERSHOCK.contains(player.getUUID())) {
            return;
        }
        if (!isSwordsman(player)) {
            return;
        }
        LivingEntity target = event.getEntity();
        Set<String> learned = effectiveLearned(player);
        UUID id = player.getUUID();
        long now = now(player);
        float amount = event.getAmount();

        // ---- 剑势 / 决斗流 ----
        if (SwordsmanEffects.isBladeSchool(learned)) {
            if (!WeaponGate.allows(player, WeaponProfile.SWORDSMAN_BLADE, true)) {
                // 武器不适配：不叠剑势、不吃窗口，但本次伤害照常结算（不惩罚玩家）。
                // ⚠ 通用树的倍率仍然要写回事件——这里漏 setAmount 会让「拿盾时招架精通失效」，
                //   而玩家的体感是「学了技能没效果」，极难定位。
                event.setAmount((float) applyCommonTreeBonuses(
                        player, learned, id, now, amount, target));
                return;
            }
            amount = (float) applyBladeFlow(player, learned, id, now, amount, target);
        }

        amount = (float) applyCommonTreeBonuses(player, learned, id, now, amount, target);
        event.setAmount(amount);
    }

    /**
     * 剑势流的一次命中结算（返回处理后的伤害）。
     *
     * <p>顺序：叠剑势 → 精准拆招 → 破势突刺 → 断钢决斗 → 剑意余波（余波在最后，
     * 因为它会再发起一次 {@code hurt()}，必须在本事件的伤害定稿之后）。</p>
     */
    private static double applyBladeFlow(ServerPlayer player, Set<String> learned, UUID id,
                                         long now, double amount, LivingEntity target) {
        addBladeStack(player, 1);

        // ---- 精准拆招：消耗窗口，×1.5 暴击 + 按目标护甲补穿透 ----
        if (isWindowActive(PRECISE_PARRY_UNTIL, id, now)) {
            PRECISE_PARRY_UNTIL.remove(id);
            double crit = SwordsmanEffects.preciseParryCritDamage(amount);
            double pierce = SwordsmanEffects.preciseParryArmorPierce(amount, target.getArmorValue());
            amount = crit + pierce;
            LOGGER.info("[swordsman] 精准拆招 player={} target={} crit={} pierce={}",
                    player.getGameProfile().getName(), target.getType(), crit, pierce);
        }

        // ---- 破势突刺：+50% 伤害、强制破盾、命中「刚出手过」的目标视作完美招架 ----
        if (isWindowActive(STANCE_THRUST_UNTIL, id, now)) {
            STANCE_THRUST_UNTIL.remove(id);
            amount = SwordsmanEffects.thrustDamage(amount);
            breakShield(target);
            if (attackedRecently(target, now)) {
                onPerfectParry(player, true);
            }
        }

        // ---- 断钢决斗：对同一目标连续输出 +20% ----
        if (SwordsmanEffects.hasSteelBreakerDuel(learned)) {
            UUID lastTarget = DUEL_TARGET.get(id);
            boolean same = lastTarget != null && lastTarget.equals(target.getUUID())
                    && isWindowActive(DUEL_TARGET_UNTIL, id, now);
            amount = SwordsmanEffects.duelTargetDamage(amount, same);
            DUEL_TARGET.put(id, target.getUUID());
            DUEL_TARGET_UNTIL.put(id, now + SwordsmanEffects.DUEL_TARGET_MEMORY_TICKS);
        }

        // ---- 剑意余波：额外引爆攻击力 × 30% 物理斩击 ----
        if (isWindowActive(AFTERSHOCK_UNTIL, id, now)
                && SwordsmanEffects.hasBladeAftershock(learned)) {
            aftershockStrike(player, target);
        }
        return amount;
    }

    /**
     * 剑意余波的额外斩击。
     *
     * <p>⚠ 递归守卫用 {@link #IN_AFTERSHOCK}：这次 {@code hurt()} 会再次进入
     * {@link #onMeleeHit}（攻击者仍是玩家），不拦就会每斩一次再斩一次。</p>
     */
    private static void aftershockStrike(ServerPlayer player, LivingEntity target) {
        if (!target.isAlive()) {
            return;
        }
        double bonus = SwordsmanEffects.aftershockBonusDamage(
                player.getAttributeValue(Attributes.ATTACK_DAMAGE));
        if (bonus <= 0.0D) {
            return;
        }
        UUID id = player.getUUID();
        IN_AFTERSHOCK.add(id);
        try {
            target.invulnerableTime = 0;
            if (target.hurt(player.damageSources().indirectMagic(player, player), (float) bonus)) {
                feedback(target, SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 1.15F, ParticleTypes.SWEEP_ATTACK, 1);
            }
        } finally {
            IN_AFTERSHOCK.remove(id);
        }
        LOGGER.debug("[swordsman] 剑意余波 player={} target={} bonus={}",
                player.getGameProfile().getName(), target.getType(), bonus);
    }

    /**
     * 通用树倍率：招架精通（剑类 +10%）、迅捷突进（窗口内 +20% 一次性、命中后 3 秒 +15% 移速）。
     *
     * <p>通用树不绑流派武器，所以这里只判「主手是不是刃类」，不整档拒武器。</p>
     */
    private static double applyCommonTreeBonuses(ServerPlayer player, Set<String> learned, UUID id,
                                                 long now, double amount, LivingEntity target) {
        double result = amount;

        if (SwordsmanEffects.hasParryMastery(learned) && mainHandBlade(player)) {
            result = SwordsmanEffects.parryMasteryDamage(true, result);
        }

        if (SwordsmanEffects.hasSwiftLunge(learned)) {
            boolean wasActive = isWindowActive(SWIFT_SPEED_UNTIL, id, now);
            boolean spent = SWIFT_SPENT.contains(id);
            if (wasActive && !spent) {
                result = SwordsmanEffects.swiftLungeDamage(true, result);
                SWIFT_SPENT.add(id);
            } else if (!wasActive) {
                // 新窗口开始 → 允许一次增伤
                SWIFT_SPENT.remove(id);
            }
            SWIFT_SPEED_UNTIL.put(id, now + SwordsmanEffects.SWIFT_LUNGE_SPD_TICKS);
        }
        return result;
    }

    /** 主手是不是刃类（招架精通用；通用树不整档拒武器）。 */
    private static boolean mainHandBlade(ServerPlayer player) {
        WeaponKind kind = WeaponGate.readKind(player, net.minecraft.world.InteractionHand.MAIN_HAND);
        return kind == WeaponKind.SWORD || kind == WeaponKind.LONGSWORD
                || kind == WeaponKind.TACHI || kind == WeaponKind.UCHIGATANA
                || kind == WeaponKind.RAPIER || kind == WeaponKind.GREATSWORD;
    }

    /**
     * 目标最近是否刚出过手（{@link SwordsmanEffects#THRUST_PARRY_RECENT_TICKS} 内）。
     *
     * <p>「正在挥击」这个原版布尔（{@code LivingEntity#swinging}）是纯客户端动画状态，
     * 服务端读不可靠，所以这里用两个服务端可信的近似：刚出手过（{@link #LAST_ATTACK_TICK}）
     * 或近战 AI 正把它锁定为你（{@code Mob#getTarget() == player}）。</p>
     */
    private static boolean attackedRecently(LivingEntity target, long now) {
        Long at = LAST_ATTACK_TICK.get(target.getUUID());
        if (at != null && now >= at && now - at <= SwordsmanEffects.THRUST_PARRY_RECENT_TICKS) {
            return true;
        }
        return target instanceof Mob mob && mob.getTarget() != null;
    }

    /**
     * 强制破盾：对玩家目标给盾牌 100t 冷却并中断举盾。
     *
     * <p>只处理 {@code Player}：怪物的盾牌走 {@code hurt} 的自然结算，
     * 硬给它们塞冷却没有意义（它们不读 {@code ItemCooldowns}）。</p>
     */
    private static void breakShield(LivingEntity target) {
        if (!(target instanceof Player victim)) {
            return;
        }
        ItemStack using = victim.getUseItem();
        if (!using.isEmpty() && victim.isBlocking()) {
            victim.getCooldowns().addCooldown(using.getItem(), SwordsmanEffects.THRUST_SHIELD_BREAK_TICKS);
            victim.stopUsingItem();
            // 提示用「破势突刺」自己的技能名，而不是盾反文案（那句是「返还 N 点伤害」）
            victim.displayClientMessage(
                    Component.translatable(SkillNode.STANCE_BREAKER_THRUST.nameKey()), true);
        }
        // 被动持盾（没在举）也给一刀冷却：破势突刺的语义是「破盾」，不是「破举盾」
        for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
            ItemStack stack = victim.getItemInHand(hand);
            if (stack.getItem() instanceof net.minecraft.world.item.ShieldItem) {
                victim.getCooldowns().addCooldown(stack.getItem(),
                        SwordsmanEffects.THRUST_SHIELD_BREAK_TICKS);
            }
        }
    }

    // ==================================================================
    // 完美招架（PerfectBlockListener 调用）
    // ==================================================================

    /**
     * 完美格挡 / 完美动作的统一入口。
     *
     * <p>只对<b>剑势流</b>生效（盾卫流的完美格挡走它自己的盾反链路）。四件事：</p>
     * <ol>
     *   <li>叠 1 层剑势；</li>
     *   <li>开启 {@value SwordsmanEffects#PRECISE_PARRY_WINDOW_TICKS}t（3 秒）精准拆招窗口——
     *       只对「格挡」开启，完美闪避不给拆招窗口（闪避没挡任何东西）；</li>
     *   <li>剑心通明：缩减 4 个 V 键技能 20% 剩余冷却 + 回复 5% 最大生命；</li>
     *   <li>压迫优势：刷新剑势 + 回复 5% 生命。</li>
     * </ol>
     *
     * @param isBlock {@code true} = 完美格挡，{@code false} = 完美闪避
     */
    public static void onPerfectParry(ServerPlayer player, boolean isBlock) {
        if (player == null || player.level().isClientSide || player.isSpectator()) {
            return;
        }
        if (!isSwordsman(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!SwordsmanEffects.isBladeSchool(learned)) {
            return;
        }
        long now = now(player);
        addBladeStack(player, 1);

        if (isBlock && SwordsmanEffects.hasPreciseParry(learned)) {
            PRECISE_PARRY_UNTIL.put(player.getUUID(),
                    now + SwordsmanEffects.PRECISE_PARRY_WINDOW_TICKS);
        }
        if (SwordsmanEffects.hasSwordHeartClarity(learned)) {
            reduceVSkillCooldowns(player, now);
            player.heal((float) SwordsmanEffects.clarityHeal(player.getMaxHealth()));
        }
        if (SwordsmanEffects.hasPressAdvantage(learned)) {
            refreshBladeStacks(player, now);
            player.heal((float) SwordsmanEffects.pressAdvantageHeal(player.getMaxHealth()));
        }
        sendSync(player, learned);
        LOGGER.info("[swordsman] 完美招架 player={} block={} bladeStacks={}",
                player.getGameProfile().getName(), isBlock, bladeStacks(player));
    }

    /** 剑心澄明：4 个 V 键冷却各缩减 20% 剩余。 */
    private static void reduceVSkillCooldowns(ServerPlayer player, long now) {
        UUID id = player.getUUID();
        for (Map<UUID, Long> table : List.of(BULWARK_READY, FORTRESS_READY,
                THRUST_READY, AFTERSHOCK_READY)) {
            Long at = table.get(id);
            if (at == null) {
                continue;
            }
            long remaining = at - now;
            if (remaining <= 0L) {
                continue;
            }
            table.put(id, now + SwordsmanEffects.afterClarityCooldown(remaining));
        }
    }

    // ==================================================================
    // 主动技：壁垒誓约 / 不动要塞 / 破势突刺 / 剑意余波
    // ==================================================================

    /**
     * 壁垒誓约（V 键，盾卫流，45 秒 CD）。
     *
     * <p>消耗当前盾势，为自己与 8 格内友军加「层数 × 4」吸收盾，持续 6 秒：
     * 期间 8 格友军受伤 −30%，剑士的盾牌反击升级为 3 格扇形。
     * 消耗盾势是<b>有意</b>的——它把「先举盾攒 5 层再开大」变成一套操作，而不是无脑按。</p>
     */
    public static void castBulwarkVow(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!SwordsmanEffects.hasBulwarkVow(learned)) {
            notifyMissing(player, SkillNode.BULWARK_VOW);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.SWORDSMAN_SHIELD, MSG_SHIELD_WEAPON)) {
            return;
        }
        if (!ready(BULWARK_READY, player)) {
            notifyCooldown(player, BULWARK_READY);
            return;
        }
        int stacks = shieldStacks(player);
        double shield = SwordsmanEffects.bulwarkShieldPerStack(stacks);

        player.addEffect(new MobEffectInstance(ModEffects.BULWARK_VOW.get(),
                SwordsmanEffects.BULWARK_VOW_DURATION_TICKS, 0, false, false, true));
        grantBulwarkShield(player, shield);
        SHIELD_STACKS.remove(player.getUUID());
        startCooldown(BULWARK_READY, player, SwordsmanEffects.BULWARK_VOW_COOLDOWN_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.bulwark_vow_started"), true);
        feedback(player, SoundEvents.SHIELD_BLOCK, 0.8F, 1.0F, ParticleTypes.TOTEM_OF_UNDYING, 14);
        player.serverLevel().sendParticles(ParticleTypes.SOUL_FIRE_FLAME, player.getX(), player.getY(0.5D),
                player.getZ(), 10, 0.55D, 0.45D, 0.55D, 0.02D);
        sendSync(player, learned);
        LOGGER.info("[swordsman] 壁垒誓约 player={} stacks={} shield={}",
                player.getGameProfile().getName(), stacks, shield);
    }

    /** 壁垒誓约的吸收盾：自己 + 8 格内友军各一份（层数为 0 时也给 0 盾，但仍开光环）。 */
    private static void grantBulwarkShield(ServerPlayer player, double shield) {
        if (shield <= 0.0D) {
            return;
        }
        player.setAbsorptionAmount((float) (player.getAbsorptionAmount() + shield));
        double radius = SwordsmanEffects.BULWARK_VOW_RADIUS;
        for (LivingEntity ally : player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(radius))) {
            if (ally == player || !ally.isAlive() || ally.level() != player.level()
                    || ally.distanceToSqr(player) > radius * radius) {
                continue;
            }
            if (!isFriendly(player, ally)) {
                continue;
            }
            ally.setAbsorptionAmount((float) (ally.getAbsorptionAmount() + shield));
        }
    }

    /** 不动要塞（V 键，盾卫流，40 秒 CD）：8 秒护甲 +50%、霸体、盾反附带破甲与眩晕。 */
    public static void castImmovableFortress(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!SwordsmanEffects.hasImmovableFortress(learned)) {
            notifyMissing(player, SkillNode.IMMOVABLE_FORTRESS);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.SWORDSMAN_SHIELD, MSG_SHIELD_WEAPON)) {
            return;
        }
        if (!ready(FORTRESS_READY, player)) {
            notifyCooldown(player, FORTRESS_READY);
            return;
        }
        player.addEffect(new MobEffectInstance(ModEffects.IMMOVABLE_FORTRESS.get(),
                SwordsmanEffects.FORTRESS_DURATION_TICKS, 0, false, false, true));
        startCooldown(FORTRESS_READY, player, SwordsmanEffects.FORTRESS_COOLDOWN_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.immovable_fortress_started"), true);
        feedback(player, SoundEvents.ANVIL_LAND, 0.6F, 1.0F, ParticleTypes.ELECTRIC_SPARK, 18);
        updateModifiers(player, learned);
        sendSync(player, learned);
        LOGGER.info("[swordsman] 不动要塞 player={} duration={}t",
                player.getGameProfile().getName(), SwordsmanEffects.FORTRESS_DURATION_TICKS);
    }

    /**
     * 破势突刺（V 键，剑势流，30 秒 CD）：挂 4 秒窗口，下一次攻击 +50% 且强制破盾。
     *
     * <p>若命中时目标刚出过手（{@link #attackedRecently}），视作一次完美招架——
     * 这是「拆招」玩法的闭环：看见对面出手就按突刺，等于用主动技换一次完美格挡收益。</p>
     */
    public static void castStanceBreakerThrust(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!SwordsmanEffects.hasStanceBreakerThrust(learned)) {
            notifyMissing(player, SkillNode.STANCE_BREAKER_THRUST);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.SWORDSMAN_BLADE, MSG_BLADE_WEAPON)) {
            return;
        }
        if (!ready(THRUST_READY, player)) {
            notifyCooldown(player, THRUST_READY);
            return;
        }
        long now = now(player);
        STANCE_THRUST_UNTIL.put(player.getUUID(), now + SwordsmanEffects.THRUST_WINDOW_TICKS);
        player.addEffect(new MobEffectInstance(ModEffects.STANCE_BREAKER_THRUST.get(),
                SwordsmanEffects.THRUST_WINDOW_TICKS, 0, false, false, true));
        startCooldown(THRUST_READY, player, SwordsmanEffects.THRUST_COOLDOWN_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.stance_breaker_ready"), true);
        feedback(player, SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.0F, ParticleTypes.CRIT, 10);
        sendSync(player, learned);
        LOGGER.info("[swordsman] 破势突刺 player={} window={}t",
                player.getGameProfile().getName(), SwordsmanEffects.THRUST_WINDOW_TICKS);
    }

    /**
     * 剑意余波（V 键，剑势流，40 秒 CD）：需要至少 1 层剑势，消耗<b>全部</b>剑势换 8 秒余波。
     *
     * <p>「消耗全部」是这套资源的核心张力：攒满 6 层再开，收益最大；
     * 但剑势同时提供攻击力与移速，开大之后会有一段明显的强度回落——这是设计，不是 bug。</p>
     */
    public static void castBladeAftershock(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!SwordsmanEffects.hasBladeAftershock(learned)) {
            notifyMissing(player, SkillNode.BLADE_AFTERSHOCK);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.SWORDSMAN_BLADE, MSG_BLADE_WEAPON)) {
            return;
        }
        if (!ready(AFTERSHOCK_READY, player)) {
            notifyCooldown(player, AFTERSHOCK_READY);
            return;
        }
        int stacks = bladeStacks(player);
        if (stacks < 1) {
            // 没有剑势就打不出余波：给「需要先学 / 先叠层」之外的一句明确提示
            player.displayClientMessage(Component.translatable(
                    "isekai.message.blade_aftershock_no_stacks"), true);
            return;
        }
        BLADE_STACKS.remove(player.getUUID());
        long now = now(player);
        AFTERSHOCK_UNTIL.put(player.getUUID(), now + SwordsmanEffects.AFTERSHOCK_DURATION_TICKS);
        player.addEffect(new MobEffectInstance(ModEffects.BLADE_AFTERSHOCK.get(),
                SwordsmanEffects.AFTERSHOCK_DURATION_TICKS, 0, false, false, true));
        startCooldown(AFTERSHOCK_READY, player, SwordsmanEffects.AFTERSHOCK_COOLDOWN_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.blade_aftershock_started"), true);
        feedback(player, SoundEvents.TRIDENT_THUNDER, 0.5F, 1.0F, ParticleTypes.SWEEP_ATTACK, 4);
        updateModifiers(player, learned);
        sendSync(player, learned);
        LOGGER.info("[swordsman] 剑意余波 player={} consumedStacks={}",
                player.getGameProfile().getName(), stacks);
    }

    // ==================================================================
    // 剑势 / 盾势的读写
    // ==================================================================

    private static int shieldStacks(ServerPlayer player) {
        UUID id = player.getUUID();
        StackState state = SHIELD_STACKS.get(id);
        if (state == null) {
            return 0;
        }
        if (now(player) >= state.expireAt()) {
            SHIELD_STACKS.remove(id);
            return 0;
        }
        return state.count();
    }

    private static void addShieldStack(ServerPlayer player, int gained) {
        if (!SwordsmanEffects.isShieldSchool(effectiveLearned(player))) {
            return;
        }
        long now = now(player);
        UUID id = player.getUUID();
        StackState previous = SHIELD_STACKS.get(id);
        int current = (previous == null || now >= previous.expireAt()) ? 0 : previous.count();
        int next = SwordsmanEffects.shieldStacksAfterGain(current, gained);
        SHIELD_STACKS.put(id, new StackState(next,
                now + SwordsmanEffects.SHIELD_STANCE_DURATION_TICKS));
        sendSync(player, effectiveLearned(player));
    }

    private static int bladeStacks(ServerPlayer player) {
        UUID id = player.getUUID();
        StackState state = BLADE_STACKS.get(id);
        if (state == null) {
            return 0;
        }
        if (now(player) >= state.expireAt()) {
            BLADE_STACKS.remove(id);
            return 0;
        }
        return state.count();
    }

    private static void addBladeStack(ServerPlayer player, int gained) {
        Set<String> learned = effectiveLearned(player);
        if (!SwordsmanEffects.isBladeSchool(learned)) {
            return;
        }
        long now = now(player);
        UUID id = player.getUUID();
        StackState previous = BLADE_STACKS.get(id);
        int current = (previous == null || now >= previous.expireAt()) ? 0 : previous.count();
        int next = SwordsmanEffects.bladeStacksAfterGain(learned, current, gained);
        BLADE_STACKS.put(id, new StackState(next,
                now + SwordsmanEffects.bladeIntentDecayTicks(learned)));
        sendSync(player, learned);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKill(LivingDeathEvent event) {
        if (event.getEntity().level().isClientSide
                || !(event.getSource().getEntity() instanceof ServerPlayer player)
                || player == event.getEntity() || !usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!SwordsmanEffects.isBladeSchool(learned) || !SwordsmanEffects.hasPressAdvantage(learned)
                || !WeaponGate.allows(player, WeaponProfile.SWORDSMAN_BLADE, true)) {
            return;
        }
        refreshBladeStacks(player, now(player));
        player.heal((float) SwordsmanEffects.pressAdvantageHeal(player.getMaxHealth()));
        feedback(player, SoundEvents.EXPERIENCE_ORB_PICKUP, 0.35F, 1.4F, ParticleTypes.HEART, 3);
        sendSync(player, learned);
    }

    /** 压迫优势：刷新剑势的衰减时间（层数不变）。 */
    private static void refreshBladeStacks(ServerPlayer player, long now) {
        Set<String> learned = effectiveLearned(player);
        UUID id = player.getUUID();
        StackState state = BLADE_STACKS.get(id);
        if (state == null || now >= state.expireAt()) {
            return;
        }
        BLADE_STACKS.put(id, new StackState(state.count(),
                now + SwordsmanEffects.bladeIntentDecayTicks(learned)));
    }

    /** 过期清理：层数、窗口、断钢目标、迅捷突进、稳固架势。 */
    private static void updateExpiry(ServerPlayer player, Set<String> learned, long now) {
        UUID id = player.getUUID();
        expireState(SHIELD_STACKS, id, now);
        expireState(BLADE_STACKS, id, now);
        expireLong(PRECISE_PARRY_UNTIL, id, now);
        expireLong(STANCE_THRUST_UNTIL, id, now);
        expireLong(AFTERSHOCK_UNTIL, id, now);
        expireLong(DUEL_TARGET_UNTIL, id, now);
        expireLong(STEADFAST_UNTIL, id, now);
        expireLong(SWIFT_SPEED_UNTIL, id, now);
        if (!isWindowActive(SWIFT_SPEED_UNTIL, id, now)) {
            SWIFT_SPENT.remove(id);
        }
        if (DUEL_TARGET_UNTIL.get(id) == null) {
            DUEL_TARGET.remove(id);
        }
        // 同步不放在这里：onPlayerTick 末尾统一发一次，脏检查会挡住重复包
    }

    private static void expireState(Map<UUID, StackState> table, UUID id, long now) {
        StackState state = table.get(id);
        if (state != null && now >= state.expireAt()) {
            table.remove(id);
        }
    }

    private static void expireLong(Map<UUID, Long> table, UUID id, long now) {
        Long until = table.get(id);
        if (until != null && now >= until) {
            table.remove(id);
        }
    }

    private static boolean isWindowActive(Map<UUID, Long> table, UUID id, long now) {
        Long until = table.get(id);
        return until != null && now < until;
    }

    // ==================================================================
    // 属性修饰器与被动维护
    // ==================================================================

    /** 每 tick 维护全部属性修饰器（幂等：数值没变就不摘挂，避免每 tick 一次护甲重算）。 */
    private static void passives(ServerPlayer player, Set<String> learned) {
        updateModifiers(player, learned);
    }

    private static void updateModifiers(ServerPlayer player, Set<String> learned) {
        long now = now(player);

        // ---- 护甲效率：盾卫 +30% / 剑势 −20% ----
        double efficiency = SwordsmanEffects.armorEfficiencyModifier(learned);
        if (Math.abs(efficiency) > 1.0E-9D) {
            applyModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID, NAME_ARMOR_EFFICIENCY,
                    efficiency, AttributeModifier.Operation.MULTIPLY_TOTAL);
        } else {
            removeModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID);
        }

        // ---- 不动要塞：护甲 +50% + 霸体 ----
        if (player.hasEffect(ModEffects.IMMOVABLE_FORTRESS.get())) {
            applyModifier(player, Attributes.ARMOR, FORTRESS_ARMOR_ID, NAME_FORTRESS_ARMOR,
                    SwordsmanEffects.FORTRESS_ARMOR_BONUS, AttributeModifier.Operation.MULTIPLY_TOTAL);
            applyModifier(player, Attributes.KNOCKBACK_RESISTANCE, FORTRESS_KB_ID, NAME_FORTRESS_KB,
                    1.0D, AttributeModifier.Operation.ADDITION);
        } else {
            removeModifier(player, Attributes.ARMOR, FORTRESS_ARMOR_ID);
            removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, FORTRESS_KB_ID);
        }

        // ---- 剑势：每层 +4% 攻击力 / +3% 移速 ----
        int stacks = bladeStacks(player);
        if (stacks > 0) {
            applyModifier(player, Attributes.ATTACK_DAMAGE, BLADE_ATTACK_ID, NAME_BLADE_ATTACK,
                    SwordsmanEffects.bladeIntentAttackBonus(stacks),
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
            applyModifier(player, Attributes.MOVEMENT_SPEED, BLADE_SPEED_ID, NAME_BLADE_SPEED,
                    SwordsmanEffects.bladeIntentSpeedBonus(stacks),
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
        } else {
            removeModifier(player, Attributes.ATTACK_DAMAGE, BLADE_ATTACK_ID);
            removeModifier(player, Attributes.MOVEMENT_SPEED, BLADE_SPEED_ID);
        }

        // ---- 压迫优势：满层剑势 +20% 攻速 ----
        boolean pressFull = SwordsmanEffects.hasPressAdvantage(learned) && stacks > 0
                && stacks >= SwordsmanEffects.bladeIntentMaxStacks(learned);
        if (pressFull) {
            applyModifier(player, Attributes.ATTACK_SPEED, PRESS_ATTACK_SPEED_ID,
                    NAME_PRESS_ATTACK_SPEED, SwordsmanEffects.PRESS_ADVANTAGE_FULL_ASPD,
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
        } else {
            removeModifier(player, Attributes.ATTACK_SPEED, PRESS_ATTACK_SPEED_ID);
        }

        // ---- 稳固架势：击退抗性 +30% ----
        if (SwordsmanEffects.hasSteadfastStance(learned)) {
            applyModifier(player, Attributes.KNOCKBACK_RESISTANCE, STEADFAST_KB_ID,
                    NAME_STEADFAST_KB, SwordsmanEffects.STEADFAST_KB_RESIST,
                    AttributeModifier.Operation.ADDITION);
        } else {
            removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, STEADFAST_KB_ID);
        }

        // ---- 迅捷突进：命中后 3 秒 +15% 移速 ----
        if (isWindowActive(SWIFT_SPEED_UNTIL, player.getUUID(), now)) {
            applyModifier(player, Attributes.MOVEMENT_SPEED, SWIFT_LUNGE_SPEED_ID,
                    NAME_SWIFT_LUNGE_SPEED, SwordsmanEffects.SWIFT_LUNGE_SPD_BONUS,
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
        } else {
            removeModifier(player, Attributes.MOVEMENT_SPEED, SWIFT_LUNGE_SPEED_ID);
        }
    }

    /** 幂等挂修饰器：先比数值，只有变了才摘-挂（理由见 BerserkerP1Handler 同名方法）。 */
    private static void applyModifier(LivingEntity entity, Attribute attribute, UUID id,
                                      String name, double amount,
                                      AttributeModifier.Operation operation) {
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
        if (instance != null && instance.getModifier(id) != null) {
            instance.removeModifier(id);
        }
    }

    /** 摘掉剑士的全部 8 条修饰器（切换职业 / 遗忘技能 / 登出 / 重生）。 */
    private static void removeAllModifiers(ServerPlayer player) {
        removeModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID);
        removeModifier(player, Attributes.ARMOR, FORTRESS_ARMOR_ID);
        removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, FORTRESS_KB_ID);
        removeModifier(player, Attributes.ATTACK_DAMAGE, BLADE_ATTACK_ID);
        removeModifier(player, Attributes.MOVEMENT_SPEED, BLADE_SPEED_ID);
        removeModifier(player, Attributes.ATTACK_SPEED, PRESS_ATTACK_SPEED_ID);
        removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, STEADFAST_KB_ID);
        removeModifier(player, Attributes.MOVEMENT_SPEED, SWIFT_LUNGE_SPEED_ID);
    }

    // ==================================================================
    // 状态同步
    // ==================================================================

    /** 六元组变化时才发包（层数变化 / 效果起止都会走到这里，一 tick 最多一个包）。 */
    private static void sendSync(ServerPlayer player, Set<String> learned) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        long now = now(player);
        int shield = shieldStacks(player);
        int blade = bladeStacks(player);
        SyncState state = new SyncState(
                shield,
                blade,
                SwordsmanEffects.bladeIntentMaxStacks(learned),
                (int) Math.max(0L, (AFTERSHOCK_UNTIL.getOrDefault(player.getUUID(), 0L) - now)),
                remainingEffectTicks(player, ModEffects.BULWARK_VOW.get()),
                remainingEffectTicks(player, ModEffects.IMMOVABLE_FORTRESS.get()));
        if (state.equals(LAST_SYNC.get(player.getUUID()))) {
            return;
        }
        LAST_SYNC.put(player.getUUID(), state);
        NetworkHandler.sendToPlayer(player, new SyncSwordsmanPacket(
                state.shieldStacks(), state.bladeStacks(), state.bladeMaxStacks(),
                state.aftershockTicks(), state.bulwarkTicks(), state.fortressTicks()));
    }

    private static int remainingEffectTicks(LivingEntity entity, net.minecraft.world.effect.MobEffect effect) {
        MobEffectInstance instance = entity.getEffect(effect);
        return instance == null ? 0 : Math.max(0, instance.getDuration());
    }

    // ==================================================================
    // 工具：友军 / 冷却 / 提示
    // ==================================================================

    private static boolean isFriendly(ServerPlayer player, LivingEntity target) {
        return BeastStableHandler.friendly(player, target);
    }

    private static void feedback(LivingEntity center, SoundEvent sound, float volume, float pitch,
                                 SimpleParticleType particles, int count) {
        if (center.level() instanceof ServerLevel level) {
            level.playSound(null, center.getX(), center.getY(), center.getZ(),
                    sound, SoundSource.PLAYERS, volume, pitch);
            level.sendParticles(particles, center.getX(), center.getY(0.55D), center.getZ(),
                    count, 0.35D, 0.45D, 0.35D, 0.05D);
        }
    }

    /** 武器门禁：不适配时给该流派的 ActionBar 提示（语言 key 由语言层维护）。 */
    private static boolean checkWeapon(ServerPlayer player, WeaponProfile profile, String messageKey) {
        if (WeaponGate.allows(player, profile, true)) {
            return true;
        }
        player.displayClientMessage(Component.translatable(messageKey), true);
        LOGGER.debug("[swordsman/weapon] blocked player={} profile={}",
                player.getGameProfile().getName(), profile);
        return false;
    }

    private static boolean ready(Map<UUID, Long> table, ServerPlayer player) {
        Long at = table.get(player.getUUID());
        return at == null || now(player) >= at;
    }

    private static void startCooldown(Map<UUID, Long> table, ServerPlayer player, int ticks) {
        long duration = SwordsmanEffects.cooldownTicks(ticks, Config.GLOBAL_SKILL_COOLDOWN_MULTIPLIER.get());
        table.put(player.getUUID(), now(player) + duration);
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

    // ==================================================================
    // 生命周期
    // ==================================================================

    /**
     * 技能树变化后重算（由 {@code SkillTreeHandler} 在学习 / 遗忘后调用）。
     *
     * <p>换职业、遗忘成「没有任何流派」时要把修饰器与运行时状态全部摘干净；
     * 否则玩家会带着上一套剑势/盾势继续打架。</p>
     */
    public static void reapplySkills(ServerPlayer player) {
        if (player == null) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        boolean hasSchool = SwordsmanEffects.isShieldSchool(learned)
                || SwordsmanEffects.isBladeSchool(learned);
        if (!isSwordsman(player) || (!hasSchool && !SwordsmanEffects.hasParryMastery(learned))) {
            removeAllModifiers(player);
            clearRuntimeState(player.getUUID());
            sendSync(player, learned);
            return;
        }
        updateModifiers(player, learned);
        sendSync(player, learned);
    }

    /** 清掉这名玩家在剑士侧留下的全部运行时状态（登出 / 换职业时调用）。 */
    public static void clearPlayer(UUID id) {
        clearRuntimeState(id);
    }

    private static void clearRuntimeState(UUID id) {
        PENDING.remove(id);
        LAST_TAUNT.remove(id);
        SHIELD_STACKS.remove(id);
        BLADE_STACKS.remove(id);
        LAST_GUARD_STACK.remove(id);
        LAST_THORN.remove(id);
        PRECISE_PARRY_UNTIL.remove(id);
        STANCE_THRUST_UNTIL.remove(id);
        AFTERSHOCK_UNTIL.remove(id);
        DUEL_TARGET.remove(id);
        DUEL_TARGET_UNTIL.remove(id);
        STEADFAST_UNTIL.remove(id);
        SWIFT_SPEED_UNTIL.remove(id);
        SWIFT_SPENT.remove(id);
        BULWARK_READY.remove(id);
        FORTRESS_READY.remove(id);
        THRUST_READY.remove(id);
        AFTERSHOCK_READY.remove(id);
        LAST_SYNC.remove(id);
        IN_SHARE_PAIN_TRANSFER.remove(id);
        IN_AFTERSHOCK.remove(id);
        LAST_KNOWN_SWORDSMAN.remove(id);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            removeAllModifiers(player);
            clearPlayer(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        // gameTime 按存档独立：留到下一个存档里就是「还剩几小时的冷却 / 很久没扫过的表」
        PENDING.clear();
        LAST_TAUNT.clear();
        SHIELD_STACKS.clear();
        BLADE_STACKS.clear();
        LAST_GUARD_STACK.clear();
        LAST_THORN.clear();
        PRECISE_PARRY_UNTIL.clear();
        STANCE_THRUST_UNTIL.clear();
        AFTERSHOCK_UNTIL.clear();
        DUEL_TARGET.clear();
        DUEL_TARGET_UNTIL.clear();
        STEADFAST_UNTIL.clear();
        SWIFT_SPEED_UNTIL.clear();
        SWIFT_SPENT.clear();
        LAST_ATTACK_TICK.clear();
        BULWARK_READY.clear();
        FORTRESS_READY.clear();
        THRUST_READY.clear();
        AFTERSHOCK_READY.clear();
        LAST_SYNC.clear();
        IN_SHARE_PAIN_TRANSFER.clear();
        IN_AFTERSHOCK.clear();
        LAST_KNOWN_SWORDSMAN.clear();
    }

    /** 诊断行（命令 / 日志用）。 */
    public static String statusLine(ServerPlayer player) {
        Set<String> learned = effectiveLearned(player);
        PendingCounter pending = PENDING.get(player.getUUID());
        long now = now(player);
        return String.format(
                "school=%s guard=%s counter=%s stacks=%d/%d blade=%d/%d pending=%s",
                SwordsmanEffects.school(learned),
                SwordsmanEffects.hasShieldGuard(learned),
                SwordsmanEffects.hasShieldCounter(learned),
                shieldStacks(player), SwordsmanEffects.SHIELD_STANCE_MAX_STACKS,
                bladeStacks(player), SwordsmanEffects.bladeIntentMaxStacks(learned),
                pending == null ? "-" : (now - pending.hurtTick()) + "t/" + pending.amount());
    }
}
