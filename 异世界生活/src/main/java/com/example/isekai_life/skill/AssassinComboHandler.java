package com.example.isekai_life.skill;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.network.CastSkillPacket;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.SyncAssassinComboPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 刺客「连击流派」+ 刺客通用技能树的运行时 Handler。
 *
 * <h2>为什么连击流单独一份 Handler</h2>
 * 潜行流（暗杀专家那一条）的运行时在 {@code AssassinHandler}，逻辑围绕「隐身 / 处决 / 死兆」。
 * 连击流没有隐身，资源是<b>影点</b>，行为是「攒点 → 强化普攻 → 爆发窗口」。
 * 两者的 {@code PlayerTickEvent} 关注点、冷却表、状态字段几乎没有交集，
 * 塞进同一个类只会让 2000 行的 {@code AssassinHandler} 再长 600 行——
 * 所以按流派拆开，共享的只有 {@link AssassinRules} / {@link TeamRules} / {@code WeaponGate}。
 *
 * <h2>资源与状态</h2>
 * <ul>
 *   <li><b>影点</b>：0–5，完美动作 / 近战连击 / 击杀获得，脱战超时逐点掉落；</li>
 *   <li><b>虚影</b>：只有影舞期间存在，0–5，替玩家吃 50% 伤害，用完不再补；</li>
 *   <li><b>易伤标记</b>：按<b>目标 UUID</b> 记「倍率 + 到期刻」，弱点割裂与影步处决共用；</li>
 *   <li><b>冷却</b>：三主动技与影步·遁各一张 {@code Map<UUID, Long>}，值为「可再次施放的刻」。</li>
 * </ul>
 *
 * <h2>线程与双端纪律</h2>
 * 所有事件都只在服务端改状态：{@code event.getEntity().level().isClientSide} 早退。
 * 单人游戏里客户端也跑同一条 Forge 事件总线，漏判会变成「客户端也掉影点」，
 * 而两边数字都不报错、只是对不上，属于最难查的一类 bug。
 *
 * <h2>武器门禁</h2>
 * 连击流的全部增益（影点获取、背水影阵、影舞追击、三个主动技）都过
 * {@link com.example.isekai_life.compat.WeaponGate#allows} 的
 * {@link WeaponRules.WeaponProfile#ASSASSIN_COMBO}（双手各一把单手剑）。
 * <b>通用树三个节点（敏锐感知 / 影步·遁 / 伺机而动）不绑武器</b>——
 * 它们是「刺客的中立强化」，换来换去不该被武器姿势卡住。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AssassinComboHandler {

    // ==================================================================
    // 属性修饰器的固定 UUID（与 AssassinAttributes 的 ARMOR_ID / SPEED_ID 不同）
    // ==================================================================

    /** 影点攻击力修饰器。 */
    public static final UUID SHADOW_ATTACK_ID = UUID.fromString("4a1b2c3d-1004-4000-8000-00000000cafe");
    /** 影点攻速修饰器。 */
    public static final UUID SHADOW_SPEED_ID = UUID.fromString("4a1b2c3d-1005-4000-8000-00000000cafe");

    /** 供跨包技能复用包内兽栏判定，不附加刺客的非敌对过滤。 */
    public static boolean isStableFriendly(ServerPlayer player, LivingEntity target) {
        return BeastStableHandler.friendly(player, target);
    }

    private static final String SHADOW_ATTACK_NAME = "isekai_combo_shadow_attack";
    private static final String SHADOW_SPEED_NAME = "isekai_combo_shadow_speed";

    // ==================================================================
    // 状态
    // ==================================================================

    /** 影点。 */
    private static final Map<UUID, Integer> SHADOW_POINTS = new HashMap<>();
    /** 最近一次「算作战斗」的刻（获得影点 / 命中 / 被命中都刷新），用于脱战衰减。 */
    private static final Map<UUID, Long> LAST_COMBAT = new HashMap<>();
    /** 近战连击计数（每 2 / 3 次给 1 点）。 */
    private static final Map<UUID, Integer> COMBO_HITS = new HashMap<>();

    /** 三主动技冷却：值为「可以再次施放的刻」。 */
    private static final Map<UUID, Long> WEAKNESS_READY = new HashMap<>();
    private static final Map<UUID, Long> DANCE_READY = new HashMap<>();
    private static final Map<UUID, Long> STEP_READY = new HashMap<>();
    /** 通用树影步·遁的冷却。 */
    private static final Map<UUID, Long> ESCAPE_READY = new HashMap<>();

    /** 完美主义破甲窗到期刻。 */
    private static final Map<UUID, Long> PERFECTIONISM_WINDOW = new HashMap<>();

    /** 影舞剩余窗口 / 前 1 秒保护期 / 虚影数量。 */
    private static final Map<UUID, Long> DANCE_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> DANCE_PROTECT_UNTIL = new HashMap<>();
    private static final Map<UUID, Integer> MIRAGES = new HashMap<>();

    /** 我们自己给的无敌窗口（影步处决 / 影步·遁）；到期后由 tick 摘掉。 */
    private static final Map<UUID, Long> INVULN_UNTIL = new HashMap<>();

    /** 目标身上的易伤标记：倍率 + 到期刻。 */
    private static final Map<UUID, Vulnerability> VULNERABLE = new HashMap<>();

    /**
     * 影击递归保护。
     *
     * <p>影步处决要「清 invulnerableTime 后主动打一发 indirectMagic」——这一发会重新派发
     * {@link LivingHurtEvent}。若不设标记，这次伤害会被本类的暴击 / 易伤 / 影舞追击
     * 再放大一遍，5 影点影步可能直接秒掉本来只想打 4 倍的目标。
     * 主线程运行，普通 boolean 足够；用 try/finally 保证异常时也能复位。</p>
     */
    private static boolean inShadowStrike;

    static {
        // 三个主动技的入口。注册只发生在类初始化期（Forge 扫描 EventBusSubscriber 时），
        // 之后 CastSkillPacket 只做按键→处理器的分派，不认识本类。
        CastSkillPacket.registerHandler(KeySlotRouter.Action.WEAKNESS_CLEAVE,
                (player, sneak) -> castWeaknessCleave(player));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.SHADOW_DANCE,
                (player, sneak) -> castShadowDance(player));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.SHADOW_STEP_EXECUTION,
                (player, sneak) -> castShadowStepExecution(player));
    }

    private AssassinComboHandler() {
    }

    /** 目标易伤：倍率与到期刻。 */
    private record Vulnerability(double multiplier, long expireTick) {
    }

    // ==================================================================
    // 对外入口：完美格挡组（PerfectBlockListener）回调
    // ==================================================================

    /**
     * 一次完美动作（完美格挡 / 完美闪避）。
     *
     * <p>由 {@code PerfectBlockListener#onPerfectAction} 调用，<b>两种类型都算</b>：
     * 连击流双手持剑，剑可以格挡，也能靠 EpicFight 的闪避判定，所以不能像潜行流那样只认闪避。</p>
     *
     * <p>逐条效果（全部过武器门禁）：</p>
     * <ol>
     *   <li>+1 影点；学了技巧大师额外 +1；</li>
     *   <li>学了完美主义：开 3 秒破甲窗 + 缩减影舞踏 20% 剩余冷却；</li>
     *   <li>影舞激活中且这次是格挡 / 招架：补 1 虚影（上限 5）；</li>
     *   <li>学了影流且当前影点 ≥ 4：回复 5% 最大生命；</li>
     *   <li>学了敏锐感知：给 1 秒速度 I（背后窗口的入口手感）。</li>
     * </ol>
     *
     * @param player 玩家
     * @param isBlock 这次是完美格挡（true）还是完美闪避（false）
     */
    public static void onPerfectAction(ServerPlayer player, boolean isBlock) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (!isComboPlayer(player) || !isComboWeaponAdapted(player)) {
            return;
        }
        long now = player.level().getGameTime();
        UUID id = player.getUUID();
        Set<String> learned = SkillTreeData.learned(player);

        // 1) 影点：技巧大师额外 +1（用户口径「额外 +1」，不是把 1 点拆成两半）
        int gain = has(learned, AssassinComboRules.NODE_TECH_MASTER) ? 2 : 1;
        addPoints(id, gain);
        LAST_COMBAT.put(id, now);

        // 2) 完美主义：破甲窗 + 影舞冷却缩减
        if (has(learned, AssassinComboRules.NODE_PERFECTIONISM)) {
            PERFECTIONISM_WINDOW.put(id, now + AssassinComboRules.PERFECTIONISM_WINDOW_TICKS);
            reduceDanceCooldown(player, now);
        }

        // 3) 影舞期间格挡 / 招架成功 → 补 1 虚影
        if (isBlock && isDanceActive(player, now)) {
            int mirages = mirages(player);
            if (mirages < AssassinComboRules.SHADOW_DANCE_MAX_MIRAGES) {
                MIRAGES.put(id, mirages + 1);
            }
        }

        // 4) 影流：4~5 影点时完美动作回 5% 最大生命（用加点之后的点数判）
        int points = points(player);
        if (AssassinComboRules.shadowFlowHeals(learned, points)) {
            player.heal((float) (player.getMaxHealth() * AssassinComboRules.SHADOW_FLOW_HEAL_RATIO));
        }

        // 5) 敏锐感知：1 秒速度 I
        if (has(learned, AssassinComboRules.NODE_KEEN_SENSES)) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 20, 0, false, false, true));
        }

        sync(player);
    }

    // ==================================================================
    // 三个主动技
    // ==================================================================

    /**
     * 弱点割裂（V 键）：消耗全部影点，给准星 6 格内最近的非友军挂易伤。
     *
     * <p>消耗与效果是「全有或全无」：找不到目标不消耗影点、不进冷却，
     * 避免「按一下打了空气，点也没了」。</p>
     */
    public static void castWeaknessCleave(ServerPlayer player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        long now = player.level().getGameTime();
        if (!canCast(player, AssassinComboRules.NODE_WEAKNESS_CLEAVE, WEAKNESS_READY, now)) {
            return;
        }
        int points = points(player);
        if (points < 1) {
            player.displayClientMessage(Component.translatable("isekai.message.assassin_combo_no_points"), true);
            return;
        }
        LivingEntity target = findNearestInSight(player, AssassinComboRules.WEAKNESS_CLEAVE_RANGE);
        if (target == null) {
            return;
        }
        setPoints(player, 0);
        double multiplier = AssassinComboRules.weaknessCleaveMultiplier(points);
        long expire = now + AssassinComboRules.WEAKNESS_CLEAVE_DURATION_TICKS;
        markVulnerable(target, multiplier, expire);
        target.addEffect(new MobEffectInstance(ModEffects.WEAKNESS_CLEAVE.get(),
                AssassinComboRules.WEAKNESS_CLEAVE_DURATION_TICKS, 0, false, false, true));
        WEAKNESS_READY.put(player.getUUID(), now + scaledCooldown(AssassinComboRules.WEAKNESS_CLEAVE_COOLDOWN_TICKS));
        player.displayClientMessage(Component.translatable(SkillNode.WEAKNESS_CLEAVE.nameKey()), true);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.8F, 1F);
        player.serverLevel().sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.5D), target.getZ(),
                16, 0.35, 0.5, 0.35, 0.15);
        player.serverLevel().sendParticles(ParticleTypes.WITCH, target.getX(), target.getY(0.5D), target.getZ(),
                10, 0.3, 0.4, 0.3, 0.05);
        sync(player);
    }

    /**
     * 影舞（侧键4 + 左键）：消耗全部影点生成等量虚影，期间近战追加影击。
     */
    public static void castShadowDance(ServerPlayer player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        long now = player.level().getGameTime();
        if (!canCast(player, AssassinComboRules.NODE_SHADOW_DANCE, DANCE_READY, now)) {
            return;
        }
        int points = points(player);
        if (points < 1) {
            player.displayClientMessage(Component.translatable("isekai.message.assassin_combo_no_points"), true);
            return;
        }
        int mirages = Math.min(points, AssassinComboRules.SHADOW_DANCE_MAX_MIRAGES);
        setPoints(player, 0);
        DANCE_UNTIL.put(player.getUUID(), now + AssassinComboRules.SHADOW_DANCE_DURATION_TICKS);
        DANCE_PROTECT_UNTIL.put(player.getUUID(), now + AssassinComboRules.SHADOW_DANCE_PROTECT_TICKS);
        MIRAGES.put(player.getUUID(), mirages);
        player.addEffect(new MobEffectInstance(ModEffects.SHADOW_DANCE.get(),
                AssassinComboRules.SHADOW_DANCE_DURATION_TICKS, 0, false, false, true));
        DANCE_READY.put(player.getUUID(), now + scaledCooldown(AssassinComboRules.SHADOW_DANCE_COOLDOWN_TICKS));
        player.displayClientMessage(Component.translatable(SkillNode.SHADOW_DANCE.nameKey()), true);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ILLUSIONER_MIRROR_MOVE, SoundSource.PLAYERS, 0.8F, 1F);
        player.serverLevel().sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY(0.5D), player.getZ(),
                36, 0.6, 0.6, 0.6, 0.4);
        player.serverLevel().sendParticles(ParticleTypes.WITCH, player.getX(), player.getY(0.5D), player.getZ(),
                16, 0.5, 0.6, 0.5, 0.05);
        sync(player);
    }

    /**
     * 影步处决（侧键4 + 左键）：向前最多 8 格安全穿梭，路径上的敌人吃 {@code 1 + 0.6 × points} 倍伤害。
     *
     * <p>位移用「逐格射线 + 碰撞盒」双检，任何一步撞墙就停在上一格——宁可少走两格，
     * 也不能把玩家塞进方块里（原版 {@code teleportTo} 不做脱困）。</p>
     */
    public static void castShadowStepExecution(ServerPlayer player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        long now = player.level().getGameTime();
        if (!canCast(player, AssassinComboRules.NODE_SHADOW_STEP_EXECUTION, STEP_READY, now)) {
            return;
        }
        int points = points(player);
        if (points < 1) {
            player.displayClientMessage(Component.translatable("isekai.message.assassin_combo_no_points"), true);
            return;
        }
        setPoints(player, 0);

        Vec3 start = player.position();
        Vec3 direction = player.getViewVector(1.0F).normalize();
        Vec3 destination = findSafeDestination(player, start, direction, AssassinComboRules.SHADOW_STEP_RANGE);
        // 用仓库其它地方已实证的 6 参重载，顺带保留视角朝向（3 参重载会自己取一次 yaw/pitch，
        // 但 6 参写法与 AssassinHandler 的瞬移保持同一口径，排查时不必再确认重载解析到了哪一个）。
        player.teleportTo(player.serverLevel(), destination.x, destination.y, destination.z,
                player.getYRot(), player.getXRot());

        // 0.6 秒无敌：setInvulnerable 挡原始伤害，invulnerableTime 挡同一 tick 内的重复命中
        player.setInvulnerable(true);
        player.invulnerableTime = Math.max(player.invulnerableTime, AssassinComboRules.SHADOW_STEP_INVULN_TICKS);
        INVULN_UNTIL.put(player.getUUID(), now + AssassinComboRules.SHADOW_STEP_INVULN_TICKS);

        double multiplier = AssassinComboRules.shadowStepDamageMultiplier(points)
                * Config.GLOBAL_SKILL_DAMAGE_MULTIPLIER.get();
        double damage = player.getAttributeValue(Attributes.ATTACK_DAMAGE) * multiplier;
        long vulnExpire = now + AssassinComboRules.SHADOW_STEP_VULN_TICKS;
        for (LivingEntity target : pathTargets(player, start, destination)) {
            strikeSafely(player, target, damage);
            markVulnerable(target, AssassinComboRules.shadowStepVulnerabilityMultiplier(), vulnExpire);
            target.addEffect(new MobEffectInstance(ModEffects.WEAKNESS_CLEAVE.get(),
                    AssassinComboRules.SHADOW_STEP_VULN_TICKS, 0, false, false, true));
        }
        STEP_READY.put(player.getUUID(), now + scaledCooldown(AssassinComboRules.SHADOW_STEP_COOLDOWN_TICKS));
        player.displayClientMessage(Component.translatable(SkillNode.SHADOW_STEP_EXECUTION.nameKey()), true);
        player.serverLevel().playSound(null, start.x, start.y, start.z,
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.8F, 1F);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 1F);
        for (Vec3 point : new Vec3[]{start, destination}) {
            player.serverLevel().sendParticles(ParticleTypes.DRAGON_BREATH, point.x, point.y + 0.9D, point.z,
                    14, 0.35, 0.45, 0.35, 0.06);
            player.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK, point.x, point.y + 0.9D, point.z,
                    1, 0, 0, 0, 0);
        }
        sync(player);
    }

    // ==================================================================
    // 事件：伤害结算
    // ==================================================================

    /**
     * 近战伤害的倍率入口。
     *
     * <h2>为什么全部放在 {@link LivingHurtEvent}</h2>
     * 它发生在护甲减免<b>之前</b>，拿到的 {@code amount} 是「这一刀的基础攻击力」，
     * 所有百分比加成在这里乘进去，口径统一；如果分到 {@code LivingDamageEvent}，
     * 会把护甲/保护附魔的减免也算进倍率，数值就跟着装备漂移了。
     *
     * <p>事件在双端都会派发，这里只处理服务端。</p>
     */
    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        // 影击自己打出的伤害不再被本类放大（见 inShadowStrike 的注释）
        if (inShadowStrike) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) {
            return;
        }
        long now = target.level().getGameTime();
        double amount = event.getAmount();

        // ---- 目标身上的易伤标记（任何来源的伤害都吃，标记者不限职业）----
        Vulnerability mark = VULNERABLE.get(target.getUUID());
        if (mark != null) {
            if (now > mark.expireTick()) {
                VULNERABLE.remove(target.getUUID());
            } else {
                amount *= mark.multiplier();
            }
        }

        // ---- 攻击者是刺客：连击流（过武器门禁）+ 通用树（不过门禁）----
        if (event.getSource().getEntity() instanceof ServerPlayer player && player != target
                && PlayerData.getOath(player) == BloodOath.ASSASSIN) {
            Set<String> learned = SkillTreeData.learned(player);

            if (isComboWeaponAdapted(player)) {
                LAST_COMBAT.put(player.getUUID(), now);

                // 近战连击计数：每 2 / 3 次 +1 影点（技巧大师把阈值压到 2）
                if (has(learned, AssassinComboRules.NODE_SHADOW_MASTER)) {
                    countComboHit(player, learned);
                }

                // 背水影阵：4 点以上必暴击
                if (AssassinComboRules.isBackwaterCrit(learned, points(player))) {
                    amount *= AssassinComboRules.BACKWATER_CRIT_MULT;
                }

                // 影舞追击：mirageCount × 100% 攻击力，乘全局技能伤害倍率
                if (isDanceActive(player, now)) {
                    int mirages = mirages(player);
                    if (mirages > 0) {
                        double extraRatio = AssassinComboRules.shadowDanceTotalMultiplier(mirages) - 1.0D;
                        amount += player.getAttributeValue(Attributes.ATTACK_DAMAGE) * extraRatio
                                * Config.GLOBAL_SKILL_DAMAGE_MULTIPLIER.get();
                    }
                }

                // 完美主义破甲窗：下一次命中折算 +50% 伤害，命中即消耗
                Long window = PERFECTIONISM_WINDOW.get(player.getUUID());
                if (window != null && now <= window) {
                    amount *= 1.0D + AssassinComboRules.PERFECTIONISM_ARMOR_IGNORE;
                    PERFECTIONISM_WINDOW.remove(player.getUUID());
                }
            }

            // 通用树：敏锐感知（背后 +15%）
            if (has(learned, AssassinComboRules.NODE_KEEN_SENSES) && isBehindTarget(player, target)) {
                amount *= 1.0D + AssassinComboRules.KEEN_SENSES_BACK_BONUS;
            }
            // 通用树：伺机而动（负面状态或背对 +20%）
            if (has(learned, AssassinComboRules.NODE_OPPORTUNIST)
                    && (hasHarmfulEffect(target) || isFacingAway(target, player))) {
                amount *= AssassinComboRules.opportunistMultiplier(true);
            }
        }

        // ---- 被攻击者是刺客：影舞减伤 / 背水影阵的承伤代价 ----
        if (target instanceof ServerPlayer victim && PlayerData.getOath(victim) == BloodOath.ASSASSIN) {
            UUID id = victim.getUUID();
            // 影舞保护期外受击：消耗 1 虚影减免 50%
            if (isDanceActive(victim, now) && !isDanceProtected(victim, now)) {
                int mirages = mirages(victim);
                if (mirages > 0) {
                    MIRAGES.put(id, mirages - 1);
                    amount *= 1.0D - AssassinComboRules.SHADOW_DANCE_MIRAGE_DR;
                    sync(victim);
                }
            }
            Set<String> victimLearned = SkillTreeData.learned(victim);
            if (isComboWeaponAdapted(victim)
                    && has(victimLearned, AssassinComboRules.NODE_BACKWATER_SHADOW_ARRAY)) {
                amount *= AssassinComboRules.backwaterTakenMultiplier(victimLearned, points(victim));
            }
        }

        event.setAmount((float) amount);
    }

    /**
     * 击杀：连击流 +1 影点；伺机而动给 4 秒速度。
     *
     * <p>⚠ <b>影舞期间击杀绝不补虚影</b>：虚影只能从「施放时消耗的影点」与
     * 「保护期外的格挡成功」两条路来。如果击杀也能补，玩家只要一直杀，
     * 5 个虚影就永远打不完，影舞会从 10 秒爆发变成常驻免伤。</p>
     */
    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        LivingEntity killed = event.getEntity();
        if (killed.level().isClientSide) {
            return;
        }
        // 死亡目标的易伤记录立刻清掉，不留悬空 UUID（实体 id 会被回收）
        VULNERABLE.remove(killed.getUUID());

        if (killed instanceof ServerPlayer dead) {
            clearPlayer(dead.getUUID());
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)
                || PlayerData.getOath(player) != BloodOath.ASSASSIN) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        long now = player.level().getGameTime();

        if (isComboWeaponAdapted(player) && has(learned, AssassinComboRules.NODE_SHADOW_MASTER)) {
            addPoints(player.getUUID(), 1);
            LAST_COMBAT.put(player.getUUID(), now);
            // 这里刻意不碰 MIRAGES：见方法注释。
            sync(player);
        }
        // 伺机而动是通用树节点，不绑武器
        if (has(learned, AssassinComboRules.NODE_OPPORTUNIST)) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
                    AssassinComboRules.OPPORTUNIST_SPEED_TICKS,
                    AssassinComboRules.OPPORTUNIST_SPEED_AMPLIFIER, false, false, true));
        }
    }

    /**
     * 通用树「影步·遁」：致死伤害取消，向后退最多 5 格，隐身 + 无敌 2 秒，180 秒冷却。
     *
     * <p>必须挂 {@link EventPriority#HIGH}：低优先级时别的模组的减伤 / 护盾还有机会先把伤害
     * 降到致死线以下，我们就不会误触发；同时又要早于原版 {@code setHealth}，
     * 才能在扣血之前把这一次伤害抹掉。</p>
     *
     * <p>判定口径：伤害 ≥ 当前生命（含等号，与 {@code AssassinRules.isLethal} 一致）。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onLethalDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide) {
            return;
        }
        if (PlayerData.getOath(player) != BloodOath.ASSASSIN) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!has(learned, AssassinComboRules.NODE_SHADOW_STEP_ESCAPE)) {
            return;
        }
        long now = player.level().getGameTime();
        UUID id = player.getUUID();
        if (now < ESCAPE_READY.getOrDefault(id, 0L)) {
            return;
        }
        if (event.getAmount() < player.getHealth()) {
            return;
        }

        // 取消这次致死伤，并保证至少留 1 点血
        event.setAmount(0.0F);
        if (player.getHealth() < 1.0F) {
            player.setHealth(1.0F);
        }

        // 沿视线反方向后退（与影步处决同一套安全落点算法）
        Vec3 backward = player.getViewVector(1.0F).normalize().scale(-1.0D);
        Vec3 destination = findSafeDestination(player, player.position(), backward,
                AssassinComboRules.SHADOW_STEP_ESCAPE_BACK_DIST);
        player.teleportTo(player.serverLevel(), destination.x, destination.y, destination.z,
                player.getYRot(), player.getXRot());

        player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,
                AssassinComboRules.SHADOW_STEP_ESCAPE_DURATION_TICKS, 0, false, false, true));
        player.setInvulnerable(true);
        player.invulnerableTime = Math.max(player.invulnerableTime,
                AssassinComboRules.SHADOW_STEP_ESCAPE_DURATION_TICKS);
        INVULN_UNTIL.put(id, now + AssassinComboRules.SHADOW_STEP_ESCAPE_DURATION_TICKS);
        ESCAPE_READY.put(id, now + AssassinComboRules.SHADOW_STEP_ESCAPE_COOLDOWN_TICKS);
    }

    // ==================================================================
    // 事件：tick（衰减 / 到期 / 被动落地 / 同步）
    // ==================================================================

    /**
     * 每 tick 的维护。
     *
     * <p>分工：</p>
     * <ul>
     *   <li>每 tick：无敌窗口回收、影舞到期清理；</li>
     *   <li>每 20 tick：护甲效率 / 影点属性重挂（换维度、重生后属性修饰器会丢）、
     *       周期同步（HUD 剩余时间）、过期易伤清理；</li>
     *   <li>脱战衰减：按 {@link AssassinComboRules#decayDelayTicks} 的延迟掉 1 点。</li>
     * </ul>
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        long now = player.level().getGameTime();
        UUID id = player.getUUID();

        // 我们自己给的无敌：到点立刻摘（不能等自然结束，setInvulnerable 没有持续时间）
        Long invulnUntil = INVULN_UNTIL.get(id);
        if (invulnUntil != null && now >= invulnUntil) {
            player.setInvulnerable(false);
            INVULN_UNTIL.remove(id);
        }

        // 影舞到期：清虚影、摘效果、同步一次
        Long danceUntil = DANCE_UNTIL.get(id);
        if (danceUntil != null && now >= danceUntil) {
            clearDance(player);
        }

        if (now % 20L == 0L) {
            applyPassives(player);
            if (now % 100L == 0L) {
                VULNERABLE.entrySet().removeIf(entry -> now > entry.getValue().expireTick());
            }
            sync(player);
        }

        // 脱战衰减：只在有影点时跑
        int points = points(player);
        if (points <= 0) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        long lastCombat = LAST_COMBAT.getOrDefault(id, now);
        int delay = AssassinComboRules.decayDelayTicks(
                has(learned, AssassinComboRules.NODE_TECH_MASTER),
                has(learned, AssassinComboRules.NODE_SHADOW_FLOW),
                points);
        if (now - lastCombat < delay) {
            return;
        }
        setPoints(player, AssassinComboRules.nextPointsOnDecay(points));
        // 重置计时：下一次掉点再等一整个 delay，而不是每 tick 连掉
        LAST_COMBAT.put(id, now);
        sync(player);
    }

    // ==================================================================
    // 生命周期与清理
    // ==================================================================

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            // Entity#setInvulnerable 写入顶层持久化 NBT（Invulnerable: 1b），与创造模式 abilities.invulnerable 无关；
            // 若玩家曾在无敌窗口内登出或崩溃，登录时必须兜底清回 false，防止生存模式下永久无敌且怪物不锁仇恨。
            if (player.isInvulnerable()) {
                player.setInvulnerable(false);
            }
            applyPassives(player);
            sync(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            // 死亡已经清过一次；重生是新的 ServerPlayer 实例，属性修饰器也随旧实例消失，
            // 这里再清 + 重算一次，保证「死一次影点归零、护甲效率恢复」。
            if (player.isInvulnerable()) {
                player.setInvulnerable(false);
            }
            clearPlayer(player.getUUID());
            applyPassives(player);
            sync(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (INVULN_UNTIL.containsKey(player.getUUID()) && player.isInvulnerable()) {
                player.setInvulnerable(false);
            }
            clearPlayer(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        clearAll();
    }

    /** 清掉单个玩家的全部静态状态（登出 / 死亡 / 重生共用）。 */
    public static void clearPlayer(UUID id) {
        if (id == null) {
            return;
        }
        SHADOW_POINTS.remove(id);
        LAST_COMBAT.remove(id);
        COMBO_HITS.remove(id);
        WEAKNESS_READY.remove(id);
        DANCE_READY.remove(id);
        STEP_READY.remove(id);
        ESCAPE_READY.remove(id);
        PERFECTIONISM_WINDOW.remove(id);
        DANCE_UNTIL.remove(id);
        DANCE_PROTECT_UNTIL.remove(id);
        MIRAGES.remove(id);
        INVULN_UNTIL.remove(id);
    }

    /** 清空全部静态表（关服 / 换存档）。 */
    private static void clearAll() {
        SHADOW_POINTS.clear();
        LAST_COMBAT.clear();
        COMBO_HITS.clear();
        WEAKNESS_READY.clear();
        DANCE_READY.clear();
        STEP_READY.clear();
        ESCAPE_READY.clear();
        PERFECTIONISM_WINDOW.clear();
        DANCE_UNTIL.clear();
        DANCE_PROTECT_UNTIL.clear();
        MIRAGES.clear();
        INVULN_UNTIL.clear();
        VULNERABLE.clear();
        inShadowStrike = false;
    }

    // ==================================================================
    // 被动落地
    // ==================================================================

    /**
     * 把「已学节点 + 当前影点」落到实体属性上。
     *
     * <p>只处理连击流自己的两件事：护甲效率 80%、影点攻/攻速。潜行流的护甲 20%
     * 由 {@code AssassinHandler} 管，这里<b>不碰</b>——两边互斥，不能出现「一个 Handler
     * 摘掉另一个 Handler 的修饰器」。</p>
     */
    private static void applyPassives(ServerPlayer player) {
        if (PlayerData.getOath(player) != BloodOath.ASSASSIN) {
            removeShadowAttributes(player);
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!has(learned, AssassinComboRules.NODE_SHADOW_MASTER)) {
            // 不是连击流：只摘自己的攻/攻速，不动护甲（潜行流的 0.2 归 AssassinHandler）
            removeShadowAttributes(player);
            return;
        }
        // 护甲效率：用户口径「学了影子大师且职业为刺客」就压到 80%，与武器无关
        AssassinAttributes.applyArmorEfficiency(player, AssassinComboRules.COMBO_ARMOR_EFFICIENCY);
        if (!isComboWeaponAdapted(player)) {
            // 武器不适配：流派增益暂停（影点还在，摘掉属性、主动技也会被门禁挡住）
            removeShadowAttributes(player);
            return;
        }
        applyShadowAttributes(player, points(player));
    }

    /** 把影点加成挂到攻击力 / 攻速上（先摘后挂，幂等）。 */
    private static void applyShadowAttributes(ServerPlayer player, int points) {
        applyModifier(player, Attributes.ATTACK_DAMAGE, SHADOW_ATTACK_ID, SHADOW_ATTACK_NAME,
                AssassinComboRules.shadowPointAttackBonus(points));
        applyModifier(player, Attributes.ATTACK_SPEED, SHADOW_SPEED_ID, SHADOW_SPEED_NAME,
                AssassinComboRules.shadowPointSpeedBonus(points));
    }

    private static void removeShadowAttributes(ServerPlayer player) {
        removeModifier(player, Attributes.ATTACK_DAMAGE, SHADOW_ATTACK_ID);
        removeModifier(player, Attributes.ATTACK_SPEED, SHADOW_SPEED_ID);
    }

    /**
     * 挂一条 {@code MULTIPLY_BASE} 修饰器；{@code amount <= 0} 等价于摘掉。
     *
     * <p>用 {@code MULTIPLY_BASE} 而不是 {@code MULTIPLY_TOTAL}：影点的 5% 是「按基础攻击力」
     * 算的，叠在药水 / 附魔之后再乘会把收益放大得不可控。</p>
     */
    private static void applyModifier(ServerPlayer player, Attribute attribute, UUID id,
                                      String name, double amount) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        instance.removeModifier(id);
        if (amount > 0.0D) {
            instance.addTransientModifier(new AttributeModifier(
                    id, name, amount, AttributeModifier.Operation.MULTIPLY_BASE));
        }
    }

    private static void removeModifier(ServerPlayer player, Attribute attribute, UUID id) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance != null) {
            instance.removeModifier(id);
        }
    }

    // ==================================================================
    // 影点 / 影舞的基础操作
    // ==================================================================

    /** 当前影点。 */
    public static int points(ServerPlayer player) {
        return AssassinComboRules.clampPoints(SHADOW_POINTS.getOrDefault(player.getUUID(), 0));
    }

    /** 直接覆盖影点（会夹到 0–5）。 */
    private static void setPoints(ServerPlayer player, int points) {
        SHADOW_POINTS.put(player.getUUID(), AssassinComboRules.clampPoints(points));
    }

    /** 加影点（夹到 0–5）。不在这里同步：调用方通常还要改别的状态，统一在末尾 sync 一次。 */
    private static void addPoints(UUID id, int gain) {
        int current = AssassinComboRules.clampPoints(SHADOW_POINTS.getOrDefault(id, 0));
        SHADOW_POINTS.put(id, AssassinComboRules.clampPoints(current + gain));
    }

    /** 当前虚影数。 */
    private static int mirages(ServerPlayer player) {
        return MIRAGES.getOrDefault(player.getUUID(), 0);
    }

    private static boolean isDanceActive(ServerPlayer player, long now) {
        Long until = DANCE_UNTIL.get(player.getUUID());
        return until != null && now < until;
    }

    private static boolean isDanceProtected(ServerPlayer player, long now) {
        Long protect = DANCE_PROTECT_UNTIL.get(player.getUUID());
        return protect != null && now < protect;
    }

    /** 影舞到期清理：状态表 + 效果一起摘，并同步一次。 */
    private static void clearDance(ServerPlayer player) {
        UUID id = player.getUUID();
        DANCE_UNTIL.remove(id);
        DANCE_PROTECT_UNTIL.remove(id);
        MIRAGES.remove(id);
        player.removeEffect(ModEffects.SHADOW_DANCE.get());
        sync(player);
    }

    /** 完美主义：把影舞剩余冷却砍掉 20%。 */
    private static void reduceDanceCooldown(ServerPlayer player, long now) {
        UUID id = player.getUUID();
        Long ready = DANCE_READY.get(id);
        if (ready == null || ready <= now) {
            return;
        }
        long remaining = ready - now;
        DANCE_READY.put(id, now + AssassinComboRules.perfectionismReducedRemaining(remaining));
    }

    // ==================================================================
    // 通用树判定
    // ==================================================================

    /** 目标是否在玩家背后（与 {@link AssassinRules#isBehind} 同一份水平点积口径）。 */
    private static boolean isBehindTarget(ServerPlayer player, LivingEntity target) {
        double dx = player.getX() - target.getX();
        double dz = player.getZ() - target.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        Vec3 look = target.getLookAngle();
        if (AssassinRules.isBehind(dx, dz, look.x, look.z, distance)) {
            return true;
        }
        // 近战距离常超过 AssassinRules 的处决上限（3 格），补一条纯方向判定：
        // 双方视线同向（点积 > 0）= 玩家在目标背后看向同一侧。用户口径里的「点积 > 0」就是这个。
        return player.getLookAngle().dot(target.getLookAngle()) > 0.0D;
    }

    /** 目标是否背对玩家（视线与「玩家→目标」同向）。 */
    private static boolean isFacingAway(LivingEntity target, ServerPlayer player) {
        Vec3 toTarget = new Vec3(target.getX() - player.getX(), 0.0D, target.getZ() - player.getZ());
        if (toTarget.lengthSqr() < 1.0E-6D) {
            return false;
        }
        return target.getLookAngle().dot(toTarget.normalize()) > 0.0D;
    }

    /** 目标身上是否有任何负面效果（含本模组的两个易伤标记）。 */
    private static boolean hasHarmfulEffect(LivingEntity target) {
        for (MobEffectInstance effect : target.getActiveEffects()) {
            MobEffect type = effect.getEffect();
            if (type.getCategory() == MobEffectCategory.HARMFUL) {
                return true;
            }
        }
        return target.hasEffect(ModEffects.WEAKNESS_CLEAVE.get())
                || target.hasEffect(ModEffects.OMEN_VULNERABILITY.get());
    }

    // ==================================================================
    // 施放辅助
    // ==================================================================

    /**
     * 主动技的统一前置：职业 → 已学 → 武器门禁 → 冷却。
     *
     * <p>没学 / 冷却中静默返回（客户端已经把范围外的按键挡住了）；<b>武器不适配必须给提示</b>，
     * 否则玩家只会觉得「按键坏了」。</p>
     */
    private static boolean canCast(ServerPlayer player, String nodeId, Map<UUID, Long> cooldown, long now) {
        if (PlayerData.getOath(player) != BloodOath.ASSASSIN) {
            return false;
        }
        if (!has(SkillTreeData.learned(player), nodeId)) {
            return false;
        }
        if (!isComboWeaponAdapted(player)) {
            player.displayClientMessage(
                    Component.translatable("isekai.message.assassin_combo_weapon"), true);
            return false;
        }
        return now >= cooldown.getOrDefault(player.getUUID(), 0L);
    }

    /** 全局冷却倍率换算成绝对刻。 */
    private static long scaledCooldown(int ticks) {
        return Math.max(1L, Math.round(ticks * Config.GLOBAL_SKILL_COOLDOWN_MULTIPLIER.get()));
    }

    /** 记一次近战命中，到阈值给 1 影点。 */
    private static void countComboHit(ServerPlayer player, Set<String> learned) {
        UUID id = player.getUUID();
        int hits = COMBO_HITS.getOrDefault(id, 0) + 1;
        int threshold = has(learned, AssassinComboRules.NODE_TECH_MASTER) ? 2 : 3;
        if (hits >= threshold) {
            hits = 0;
            addPoints(id, 1);
            sync(player);
        }
        COMBO_HITS.put(id, hits);
    }

    /** 记一次目标易伤。 */
    private static void markVulnerable(LivingEntity target, double multiplier, long expireTick) {
        VULNERABLE.put(target.getUUID(), new Vulnerability(multiplier, expireTick));
    }

    /** 玩家是不是「连击流刺客」（职业 + 连击流根节点）。 */
    private static boolean isComboPlayer(ServerPlayer player) {
        return PlayerData.getOath(player) == BloodOath.ASSASSIN
                && has(SkillTreeData.learned(player), AssassinComboRules.NODE_SHADOW_MASTER);
    }

    /**
     * 武器是否适配连击流（双手各一把单手剑）。
     *
     * <p>统一走 {@link com.example.isekai_life.compat.WeaponGate}，服务端口径（authoritative=true）：
     * EF 装着却读不到类别时保守判否，避免门禁静默失效。</p>
     */
    private static boolean isComboWeaponAdapted(ServerPlayer player) {
        return com.example.isekai_life.compat.WeaponGate.allows(
                player, WeaponRules.WeaponProfile.ASSASSIN_COMBO, true);
    }

    /** 已学集合里有没有这个 id（同时接受 id 与枚举名，与规则层同口径）。 */
    private static boolean has(Set<String> learned, String id) {
        if (learned == null) {
            return false;
        }
        if (learned.contains(id)) {
            return true;
        }
        for (String value : learned) {
            if (value != null && value.equalsIgnoreCase(id)) {
                return true;
            }
        }
        return false;
    }

    /** 目标是不是「自己人」：自己 / 其他玩家 / 同队 / 玩家宠物 / 村民 / 非敌对生物。 */
    private static boolean isFriendly(LivingEntity candidate, ServerPlayer player) {
        if (candidate == null || candidate == player) {
            return true;
        }
        if (candidate instanceof Player || isStableFriendly(player, candidate)) {
            return true;
        }
        boolean sameTeam = candidate.isAlliedTo(player) || player.isAlliedTo(candidate);
        boolean owned = candidate instanceof OwnableEntity ownable
                && ownable.getOwnerUUID() != null
                && ownable.getOwnerUUID().equals(player.getUUID());
        boolean friendlyNpc = candidate instanceof Villager;
        // 与原 AssassinHandler 同口径：不是敌对生物一律按友善处理（动物、水生、村民）
        if (!isHostile(candidate)) {
            return true;
        }
        return TeamRules.isFriendly(false, sameTeam, owned, friendlyNpc);
    }

    private static boolean isHostile(LivingEntity candidate) {
        return candidate instanceof Enemy
                || candidate.getType().getCategory() == MobCategory.MONSTER;
    }

    /** 准星锥内最近的非友军（60° 锥，与 {@code AssassinRules.BLINK_CONE_DOT} 同口径）。 */
    private static LivingEntity findNearestInSight(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F).normalize();
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(range),
                entity -> entity != player && entity.isAlive() && !isFriendly(entity, player))) {
            Vec3 offset = candidate.getEyePosition().subtract(eye);
            double distance = offset.length();
            if (distance < 1.0E-4D || distance > range) {
                continue;
            }
            if (offset.normalize().dot(look) < 0.5D) {
                continue;
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * 沿方向找最远的「不穿墙」落点。
     *
     * <p>每 1 格做两件事：视线射线（{@link ClipContext}）确认前方没有方块；
     * 再把玩家的碰撞盒平移到候选点，确认不卡墙。任一失败就停在上一格。</p>
     */
    private static Vec3 findSafeDestination(ServerPlayer player, Vec3 start, Vec3 direction, double maxDistance) {
        Vec3 eye = player.getEyePosition();
        Vec3 best = start;
        int steps = (int) Math.floor(maxDistance);
        for (int step = 1; step <= steps; step++) {
            Vec3 candidate = start.add(direction.scale(step));
            Vec3 candidateEye = eye.add(direction.scale(step));
            HitResult hit = player.level().clip(new ClipContext(
                    eye, candidateEye, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.MISS) {
                break;
            }
            // 用 3 个 double 的 move 重载：Vec3 重载同样存在，但 double 版是原版最常用的那个，
            // 少一层重载解析的不确定性。
            if (!player.level().noCollision(player, player.getBoundingBox().move(
                    candidate.x - start.x, candidate.y - start.y, candidate.z - start.z))) {
                break;
            }
            best = candidate;
        }
        return best;
    }

    /** 路径（起点→终点）附近的非友军单位。 */
    private static java.util.List<LivingEntity> pathTargets(ServerPlayer player, Vec3 start, Vec3 end) {
        AABB area = new AABB(start, end).inflate(AssassinComboRules.SHADOW_STEP_HIT_RADIUS + 1.0D);
        java.util.List<LivingEntity> targets = new java.util.ArrayList<>();
        for (LivingEntity candidate : player.level().getEntitiesOfClass(LivingEntity.class, area,
                entity -> entity != player && entity.isAlive() && !isFriendly(entity, player))) {
            if (horizontalDistanceToSegment(candidate.position(), start, end)
                    <= AssassinComboRules.SHADOW_STEP_HIT_RADIUS) {
                targets.add(candidate);
            }
        }
        return targets;
    }

    /** 点到线段（水平面）的距离。 */
    private static double horizontalDistanceToSegment(Vec3 point, Vec3 start, Vec3 end) {
        double dx = end.x - start.x;
        double dz = end.z - start.z;
        double lengthSqr = dx * dx + dz * dz;
        if (lengthSqr < 1.0E-6D) {
            return Math.hypot(point.x - start.x, point.z - start.z);
        }
        double t = ((point.x - start.x) * dx + (point.z - start.z) * dz) / lengthSqr;
        t = Math.max(0.0D, Math.min(1.0D, t));
        double closestX = start.x + t * dx;
        double closestZ = start.z + t * dz;
        return Math.hypot(point.x - closestX, point.z - closestZ);
    }

    /**
     * 打一发「影击」：清掉目标的受击无敌帧再造成伤害。
     *
     * <p>需要清 {@code invulnerableTime}：原版同一 tick 内多次命中只吃第一下，
     * 影步处决的伤害会和玩家自己的普攻互相吞掉。用 {@link #inShadowStrike} 防递归。</p>
     */
    private static void strikeSafely(ServerPlayer player, LivingEntity target, double amount) {
        if (target == null || !target.isAlive()) {
            return;
        }
        inShadowStrike = true;
        try {
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().indirectMagic(player, player), (float) amount);
        } finally {
            inShadowStrike = false;
        }
    }

    /** 同步影点 / 虚影 / 影舞剩余给本人（HUD 用）。 */
    private static void sync(ServerPlayer player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        long now = player.level().getGameTime();
        Long until = DANCE_UNTIL.get(player.getUUID());
        int remaining = until == null ? 0 : (int) Math.max(0L, until - now);
        NetworkHandler.sendToPlayer(player, new SyncAssassinComboPacket(
                points(player),
                AssassinComboRules.MAX_SHADOW_POINTS,
                mirages(player),
                isDanceProtected(player, now),
                remaining));
    }
}
