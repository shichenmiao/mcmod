package com.example.isekai_life.berserker;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.WeaponGate;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.network.CastSkillPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.AssassinComboHandler;
import com.example.isekai_life.skill.AssassinHandler;
import com.example.isekai_life.skill.KeySlotRouter;
import com.example.isekai_life.skill.SkillNode;
import com.example.isekai_life.skill.SkillTreeData;
import com.example.isekai_life.skill.SkillTreeRules;
import com.example.isekai_life.skill.WeaponRules.WeaponProfile;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 狂战士 P1 三条线的服务端结算：
 * <ul>
 *   <li><b>承伤流</b>（痛觉壁垒 / 爆血 / 暴食之血 / 浴血狂骨）；</li>
 *   <li><b>血魔流 B2</b>（猩红共鸣 / 猩红震荡）；</li>
 *   <li><b>通用树</b> 5 节点（嗜血 / 痛觉狂乱 / 背水一战 / 困兽之怒 / 血债血偿）。</li>
 * </ul>
 *
 * <h2>与 {@link BerserkerHandler} 的分工</h2>
 * 那边是「护甲换血 / 血魔之怒」的既有主链（{@code LivingDamageEvent} 扣池、回填、吸血）；
 * 这边只加 P1 新增的主动技与被动。两边共享同一个事件总线，所以本类<b>不重复实现</b>
 * 扣池 / 吸血，只负责「打出去的伤害」与「加在玩家身上的状态」。
 *
 * <h2>⚠ 三条硬约束（会直接导致玩家感到「技能坏了」）</h2>
 * <ol>
 *   <li><b>范围伤害必须先过滤友军</b>：走 兽栏 的统一口径，
 *       自己、同队、自己的宠物都不打。漏掉宠物这条，玩家的狗会被自己的痛苦壁垒炸死；</li>
 *   <li><b>结算前必须清零 {@code invulnerableTime}</b>：MC 的 {@code hurt()} 在无敌帧内只补差额，
 *       不清零会让 AOE 打出 0.2 / 1.0 这类碎数字，日志里看不出原因；</li>
 *   <li><b>必须用 {@code indirectMagic(player, player)}</b> 而不是 {@code magic()}：
 *       后者 {@code getEntity()} 为 null，{@code BerserkerHandler.grantRecovery} 认不到施法者，
 *       血魔流吸血与猩红残影全都不会触发（0.5.30 已踩过一次）。</li>
 * </ol>
 *
 * <h2>状态为什么放内存</h2>
 * 冷却、层数、假血债都只是「当前在线会话」的状态。写进玩家 NBT 会在切换存档时读到
 * 别的时间戳（{@code level().getGameTime()} 每个存档独立），表现是「冷却几小时」。
 * 所以登出 / 停服 / 卸载世界三处都清表。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BerserkerP1Handler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/berserker_p1");

    // ------------------------------------------------------------------
    // 属性修饰器 UUID（每一条都独立，摘的时候互不影响）
    // ------------------------------------------------------------------

    /** 猩红共鸣：有盾时的霸体（击退抗性 +1.0）。 */
    private static final UUID CRIMSON_KB_ID = UUID.fromString("4a1b2c3d-0002-4000-8000-00000000beef");
    /** 浴血狂骨：按已损生命挂的击退抗性。 */
    private static final UUID BLOOD_BONE_KB_ID = UUID.fromString("4a1b2c3d-0003-4000-8000-00000000beef");
    /** 嗜血：每层 5% 移速。 */
    private static final UUID BLOOD_THIRST_SPEED_ID = UUID.fromString("4a1b2c3d-0004-4000-8000-00000000beef");
    /** 痛觉狂乱：每层 3% 攻击力。 */
    private static final UUID PAIN_FRENZY_ATTACK_ID = UUID.fromString("4a1b2c3d-0005-4000-8000-00000000beef");
    /** 困兽之怒：+25% 移速。 */
    private static final UUID DESPERATE_FURY_SPEED_ID = UUID.fromString("4a1b2c3d-0006-4000-8000-00000000beef");
    /** 困兽之怒：+25% 攻速。 */
    private static final UUID DESPERATE_FURY_ATTACK_SPEED_ID = UUID.fromString("4a1b2c3d-0007-4000-8000-00000000beef");

    private static final String NAME_CRIMSON_KB = "isekai_berserker_crimson_kb";
    private static final String NAME_BLOOD_BONE_KB = "isekai_berserker_blood_bone_kb";
    private static final String NAME_THIRST_SPEED = "isekai_berserker_thirst_speed";
    private static final String NAME_FRENZY_ATTACK = "isekai_berserker_frenzy_attack";
    private static final String NAME_FURY_SPEED = "isekai_berserker_fury_speed";
    private static final String NAME_FURY_ATTACK_SPEED = "isekai_berserker_fury_attack_speed";

    // ------------------------------------------------------------------
    // 提示文案 key（只引用语言层已经存在的 key；冷却/未学走通用 key，
    // 技能名走 SkillNode.nameKey()，避免任何原始 key 漏到界面上）
    // ------------------------------------------------------------------

    private static final String MSG_WEAPON_MISMATCH = "isekai.message.berserker_weapon_mismatch";
    private static final String MSG_SKILL_COOLDOWN = "isekai.message.skill_cooldown";
    private static final String MSG_SKILL_MISSING = "isekai.message.skill_missing";
    private static final String MSG_PAIN_BARRIER_STARTED = "isekai.message.pain_barrier_started";
    private static final String MSG_BLOOD_BURST_POOL_LOW = "isekai.message.blood_burst_no_pool";
    private static final String MSG_BLOOD_FOR_BLOOD = "isekai.message.blood_for_blood_triggered";
    private static final String MSG_BLOOD_FOR_BLOOD_FAILED = "isekai.message.blood_for_blood_failed";
    private static final String MSG_BLOOD_FOR_BLOOD_REPAID = "isekai.message.blood_for_blood_survived";
    private static final String MSG_SHOCKWAVE_NO_SHIELD = "isekai.message.crimson_shockwave_no_shield";
    private static final String MSG_GLUTTONOUS_STARTED = "isekai.message.gluttonous_blood_started";

    /** 痛苦壁垒反震的最小间隔：10 tick = 0.5 秒。 */
    private static final int PAIN_BARRIER_PULSE_INTERVAL = 10;

    // ------------------------------------------------------------------
    // 冷却表
    // ------------------------------------------------------------------

    private static final Map<UUID, Long> PAIN_BARRIER_READY = new HashMap<>();
    private static final Map<UUID, Long> BLOOD_BURST_READY = new HashMap<>();
    private static final Map<UUID, Long> GLUTTONOUS_READY = new HashMap<>();
    private static final Map<UUID, Long> SHOCKWAVE_READY = new HashMap<>();
    private static final Map<UUID, Long> LAST_STAND_READY = new HashMap<>();
    private static final Map<UUID, Long> DESPERATE_FURY_READY = new HashMap<>();
    private static final Map<UUID, Long> BLOOD_FOR_BLOOD_READY = new HashMap<>();

    // ------------------------------------------------------------------
    // 运行时状态
    // ------------------------------------------------------------------

    private static final Map<UUID, Long> LAST_BARRIER_PULSE = new HashMap<>();
    private static final Map<UUID, StackState> BLOOD_THIRST_STACKS = new HashMap<>();
    private static final Map<UUID, StackState> PAIN_FRENZY_STACKS = new HashMap<>();
    private static final Map<UUID, Long> LAST_STAND_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> DESPERATE_FURY_UNTIL = new HashMap<>();
    private static final Map<UUID, DebtState> BLOOD_FOR_BLOOD_DEBT = new HashMap<>();
    private static final Map<UUID, OverflowState> BLOOD_FOR_BLOOD_OVERFLOW = new HashMap<>();

    static {
        // 4 个主动技的「意图 → 处理器」注册。注册只发生在初始化期，
        // CastSkillPacket 只读这份表，所以运行时不需要加锁。
        CastSkillPacket.registerHandler(KeySlotRouter.Action.PAIN_BARRIER,
                (p, sneak) -> castPainBarrier(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.BLOOD_BURST,
                (p, sneak) -> castBloodBurstOrBarrier(p, sneak));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.GLUTTONOUS_BLOOD,
                (p, sneak) -> castGluttonousBlood(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.CRIMSON_SHOCKWAVE,
                (p, sneak) -> castCrimsonShockwave(p));
    }

    private BerserkerP1Handler() {
    }

    // ==================================================================
    // 主动技：痛苦壁垒
    // ==================================================================

    /**
     * 痛苦壁垒：消耗当前生命 20% 换 200% 消耗量的血盾，持续 6 秒。
     *
     * <p>消耗量由 {@link BerserkerP1Rules#painBarrierHealthCost} 钳到「至少留 1 点生命」：
     * 残血按技能不会把自己按死。</p>
     */
    public static void castPainBarrier(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!learned.contains(SkillNode.PAIN_BARRIER.id())) {
            notifyMissing(player, SkillNode.PAIN_BARRIER);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.BERSERKER_TANK)) {
            return;
        }
        if (!ready(PAIN_BARRIER_READY, player)) {
            notifyCooldown(player, PAIN_BARRIER_READY);
            return;
        }
        double cost = BerserkerP1Rules.painBarrierHealthCost(player.getHealth());
        if (cost <= 0.0D) {
            // 生命 ≤ 1 时换盾会直接把自己按死；这条提示没有独立 lang key，直接用字面量
            player.displayClientMessage(Component.literal("生命过低，无法展开痛苦壁垒"), true);
            return;
        }
        player.setHealth((float) Math.max(0.0D, (double) player.getHealth() - cost));
        double shield = BerserkerP1Rules.painBarrierShield(cost);
        player.setAbsorptionAmount((float) (player.getAbsorptionAmount() + shield));
        player.addEffect(new MobEffectInstance(ModEffects.PAIN_BARRIER.get(),
                BerserkerP1Rules.PAIN_BARRIER_DURATION_TICKS, 0, false, false, true));
        startCooldown(PAIN_BARRIER_READY, player, BerserkerP1Rules.PAIN_BARRIER_COOLDOWN_TICKS);

        player.displayClientMessage(Component.translatable(MSG_PAIN_BARRIER_STARTED), true);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 0.8F, 1F);
        player.serverLevel().sendParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY(0.5D), player.getZ(),
                24, 0.5, 0.6, 0.5, 0.02);
        LOGGER.info("[p1/pain-barrier] cast player={} cost={} shield={} absorption={}",
                player.getGameProfile().getName(), cost, shield, player.getAbsorptionAmount());
    }

    // ==================================================================
    // 主动技：血爆（与痛苦壁垒共用 V 键）
    // ==================================================================

    /**
     * V 键的分流：
     * <ol>
     *   <li>潜行 → 强制痛苦壁垒（给「只想开盾」的玩家一条确定路径）；</li>
     *   <li>血爆就绪且血池 ≥ 5 → 血爆；</li>
     *   <li>否则痛苦壁垒就绪 → 回退痛苦壁垒；</li>
     *   <li>都不行 → 按「池不足 / 冷却中」给对应提示。</li>
     * </ol>
     */
    public static void castBloodBurstOrBarrier(ServerPlayer player, boolean sneak) {
        if (!usable(player)) {
            return;
        }
        if (sneak) {
            castPainBarrier(player);
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        boolean burstKnown = learned.contains(SkillNode.BLOOD_BURST.id());
        boolean barrierKnown = learned.contains(SkillNode.PAIN_BARRIER.id());
        if (!burstKnown && !barrierKnown) {
            notifyMissing(player, SkillNode.BLOOD_BURST);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.BERSERKER_TANK)) {
            return;
        }

        if (burstKnown && !ready(BLOOD_BURST_READY, player)) {
            notifyCooldown(player, BLOOD_BURST_READY);
            return;
        }
        double pool = PlayerData.getPool(player);
        if (burstKnown && pool < BerserkerP1Rules.BLOOD_BURST_MIN_POOL) {
            if (barrierKnown && ready(PAIN_BARRIER_READY, player)) {
                castPainBarrier(player);
                return;
            }
            player.displayClientMessage(Component.translatable(MSG_BLOOD_BURST_POOL_LOW), true);
            return;
        }
        if (burstKnown) {
            castBloodBurst(player);
            return;
        }
        if (barrierKnown) {
            if (ready(PAIN_BARRIER_READY, player)) {
                castPainBarrier(player);
            } else {
                notifyCooldown(player, PAIN_BARRIER_READY);
            }
        }
    }

    /**
     * 血爆：把额外血池整个引爆，6 格内造成「池量」真伤，并获得 5 秒无敌。
     *
     * <p>真伤走 {@code setHealth} 而不是 {@code hurt}：爆血的设计是「用攒下的血换一发真伤」，
     * 走 hurt 会被护甲/抗性削一遍，还要再进一次 {@code LivingDamageEvent} 被血魔流吸血反向利用。
     * 对 Boss 仍然过 {@code BossDamageRules} 的封顶（见 {@link BerserkerP1Rules#bloodBurstTrueDamage}）。</p>
     */
    private static void castBloodBurst(ServerPlayer player) {
        double pool = PlayerData.getPool(player);
        if (pool < BerserkerP1Rules.BLOOD_BURST_MIN_POOL) {
            return;
        }
        PlayerData.setPool(player, 0.0D);
        player.addEffect(new MobEffectInstance(ModEffects.BLOOD_BURST_INVULN.get(),
                BerserkerP1Rules.BLOOD_BURST_INVULN_TICKS, 0, false, false, true));
        startCooldown(BLOOD_BURST_READY, player, BerserkerP1Rules.BLOOD_BURST_COOLDOWN_TICKS);

        double multiplier = Config.GLOBAL_SKILL_DAMAGE_MULTIPLIER.get();
        double raw = pool * multiplier;
        double attack = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        double maxAttackMult = Config.BOSS_PERCENT_DAMAGE_MAX_ATTACK_MULT.get();
        double radius = BerserkerP1Rules.BLOOD_BURST_RADIUS;

        AABB box = player.getBoundingBox().inflate(radius);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !isFriendly(player, e)
                        && e.distanceTo(player) <= radius);
        int hit = 0;
        for (LivingEntity target : targets) {
            // ⚠ 先清无敌帧再结算：真伤用 setHealth 虽不吃 invulnerableTime，
            //   但下一 tick 目标若还带着无敌帧会吞掉队友的后续伤害，这里统一清零。
            target.invulnerableTime = 0;
            double damage = BerserkerP1Rules.bloodBurstTrueDamage(
                    raw, attack, AssassinHandler.isBoss(target), maxAttackMult);
            if (damage <= 0.0D) {
                continue;
            }
            float before = target.getHealth();
            target.setHealth((float) Math.max(0.0D, (double) before - damage));
            target.hurtTime = 10; // 红闪只是视觉，不参与伤害计算
            hit++;
            if (Config.DEBUG_LOG.get()) {
                LOGGER.info("[p1/blood-burst] player={} target={} pool={} damage={} health={}->{}",
                        player.getGameProfile().getName(), target.getType().toString(),
                        pool, damage, before, target.getHealth());
            }
        }

        player.displayClientMessage(Component.translatable(SkillNode.BLOOD_BURST.nameKey()), true);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.GENERIC_EXPLODE, SoundSource.PLAYERS, 0.75F, 0.9F);
        player.serverLevel().sendParticles(ParticleTypes.EXPLOSION, player.getX(), player.getY(0.5D), player.getZ(),
                3, 0.8, 0.4, 0.8, 0.02);
        player.serverLevel().sendParticles(ParticleTypes.DAMAGE_INDICATOR, player.getX(), player.getY(0.5D), player.getZ(),
                18, 1, 0.5, 1, 0.15);
        LOGGER.info("[p1/blood-burst] cast player={} pool={} hit={} invuln={}t",
                player.getGameProfile().getName(), pool, hit,
                BerserkerP1Rules.BLOOD_BURST_INVULN_TICKS);
    }

    // ==================================================================
    // 主动技：暴食之血
    // ==================================================================

    /** 暴食之血：5 秒内受到的伤害全部取消并等额转治疗，冷却 120 秒。 */
    public static void castGluttonousBlood(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!learned.contains(SkillNode.GLUTTONOUS_BLOOD.id())) {
            notifyMissing(player, SkillNode.GLUTTONOUS_BLOOD);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.BERSERKER_TANK)) {
            return;
        }
        if (!ready(GLUTTONOUS_READY, player)) {
            notifyCooldown(player, GLUTTONOUS_READY);
            return;
        }
        player.addEffect(new MobEffectInstance(ModEffects.GLUTTONOUS_BLOOD.get(),
                BerserkerP1Rules.GLUTTONOUS_BLOOD_DURATION_TICKS, 0, false, false, true));
        startCooldown(GLUTTONOUS_READY, player, BerserkerP1Rules.GLUTTONOUS_BLOOD_COOLDOWN_TICKS);
        player.displayClientMessage(Component.translatable(MSG_GLUTTONOUS_STARTED), true);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.WITHER_SPAWN, SoundSource.PLAYERS, 0.35F, 1.4F);
        player.serverLevel().sendParticles(ParticleTypes.HEART, player.getX(), player.getY(0.5D), player.getZ(),
                6, 0.4, 0.5, 0.4, 0.02);
        player.serverLevel().sendParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY(0.5D), player.getZ(),
                24, 0.6, 0.6, 0.6, 0.02);
        LOGGER.info("[p1/gluttonous] cast player={} duration={}t",
                player.getGameProfile().getName(), BerserkerP1Rules.GLUTTONOUS_BLOOD_DURATION_TICKS);
    }

    // ==================================================================
    // 主动技：猩红震荡（血魔流 B2）
    // ==================================================================

    /**
     * 猩红震荡：消耗当前<b>全部血盾</b>，对 5 格内非友军造成「盾 × 2」伤害，并挂 5 秒虚弱。
     *
     * <p>伤害走 {@code indirectMagic}：它会自然经过 {@code BerserkerHandler.onLivingDamage}，
     * 于是血魔之怒的 50% 吸血 / 鲜血代偿 / 猩红残影全部照常生效——这是设计上的联动，
     * 不是重复结算（Handler 只负责把「打出的伤害」转成治疗，这里只负责打）。</p>
     */
    public static void castCrimsonShockwave(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!learned.contains(SkillNode.CRIMSON_SHOCKWAVE.id())) {
            notifyMissing(player, SkillNode.CRIMSON_SHOCKWAVE);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.BERSERKER_BLOOD)) {
            return;
        }
        if (!ready(SHOCKWAVE_READY, player)) {
            notifyCooldown(player, SHOCKWAVE_READY);
            return;
        }
        double shield = player.getAbsorptionAmount();
        if (shield <= 0.0D) {
            player.displayClientMessage(Component.translatable(MSG_SHOCKWAVE_NO_SHIELD), true);
            return;
        }
        player.setAbsorptionAmount(0.0F);
        startCooldown(SHOCKWAVE_READY, player, BerserkerP1Rules.CRIMSON_SHOCKWAVE_COOLDOWN_TICKS);

        int hit = damageArea(player, BerserkerP1Rules.CRIMSON_SHOCKWAVE_RADIUS,
                BerserkerP1Rules.crimsonShockwaveDamage(shield),
                BerserkerP1Rules.CRIMSON_SHOCKWAVE_WEAKNESS_TICKS);
        player.displayClientMessage(Component.translatable(SkillNode.CRIMSON_SHOCKWAVE.nameKey()), true);
        player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.65F, 0.9F);
        player.serverLevel().sendParticles(ParticleTypes.SWEEP_ATTACK, player.getX(), player.getY(0.5D), player.getZ(),
                6, 1, 0.2, 1, 0);
        player.serverLevel().sendParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY(0.5D), player.getZ(),
                36, 1.4, 0.3, 1.4, 0.04);
        LOGGER.info("[p1/crimson-shockwave] cast player={} shield={} hit={}",
                player.getGameProfile().getName(), shield, hit);
    }

    // ==================================================================
    // 事件：伤害拦截（治疗吸收 / 无敌 / 减伤）
    // ==================================================================

    /**
     * 暴食之血：取消本次伤害并等额转治疗。
     *
     * <p>放在 {@link EventPriority#HIGH}：必须在其它减伤/池子结算之前把伤害整段吃掉，
     * 否则「受伤转治疗」会先被护甲削一遍、再被池子扣一遍，最后回的血比吃的伤害少。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onGluttonousBlood(LivingHurtEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        if (!player.hasEffect(ModEffects.GLUTTONOUS_BLOOD.get())) {
            return;
        }
        float amount = event.getAmount();
        event.setCanceled(true);
        if (amount > 0.0F) {
            healWithFakeDebtCheck(player, amount);
        }
        if (Config.DEBUG_LOG.get()) {
            LOGGER.info("[p1/gluttonous] absorb player={} damage={} health={}",
                    player.getGameProfile().getName(), amount, player.getHealth());
        }
    }

    /** 血爆无敌帧：5 秒内取消一切伤害（与暴食之血分开，语义不同、可同时存在）。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBloodBurstInvuln(LivingHurtEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        if (player.hasEffect(ModEffects.BLOOD_BURST_INVULN.get())) {
            event.setCanceled(true);
        }
    }

    /**
     * 猩红震荡的虚弱：<b>带该效果的攻击者</b>伤害 ×0.75。
     *
     * <p>效果挂在被打的目标身上，所以这里判「谁在出手」——中了猩红震荡的怪再打人时，
     * 它的伤害被削 25%。用 {@code getEntity()} 而不是 {@code getDirectEntity()}：
     * 箭矢 / 法术的伤害归属也应该是那个被削弱的施法者。</p>
     */
    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onCrimsonWeaknessAttacker(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F) {
            return;
        }
        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof LivingEntity living)) {
            return;
        }
        if (!living.hasEffect(ModEffects.CRIMSON_WEAKNESS.get())) {
            return;
        }
        event.setAmount(event.getAmount()
                * (float) (1.0D - BerserkerP1Rules.CRIMSON_SHOCKWAVE_WEAKNESS_REDUCE));
    }

    /**
     * 玩家受击：猩红共鸣减伤、背水一战减伤、痛觉狂乱叠层、痛苦壁垒反震、血债血偿免死。
     *
     * <p>放在 {@link EventPriority#LOWEST}：此时其它模组的增伤/减伤都已经改完，
     * 减伤按最终值算才不会被后面的监听者放大回去；免死判定也必须看到最终伤害。</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBerserkerHurt(LivingHurtEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (learned.isEmpty()) {
            return;
        }
        long now = player.level().getGameTime();
        float amount = event.getAmount();
        if (amount <= 0.0F) {
            return;
        }

        // ---- 猩红共鸣：有盾时 15% 减伤 ----
        if (learned.contains(SkillNode.CRIMSON_RESONANCE.id()) && player.getAbsorptionAmount() > 0.0F) {
            amount = (float) (amount * BerserkerP1Rules.crimsonResonanceDamageMultiplier());
        }

        // ---- 背水一战：30 秒窗口内 20% 减伤 ----
        Long lastStandUntil = LAST_STAND_UNTIL.get(player.getUUID());
        if (lastStandUntil != null && now < lastStandUntil) {
            amount = (float) BerserkerP1Rules.lastStandDamageAfterDR(amount);
        }
        event.setAmount(amount);

        // ---- 痛觉狂乱：每次受击叠 1 层（最高 5 层 / 15 秒） ----
        if (learned.contains(SkillNode.PAIN_FRENZY.id()) && amount > 0.0F) {
            StackState previous = PAIN_FRENZY_STACKS.get(player.getUUID());
            int stacks = BerserkerP1Rules.painFrenzyStacksAfterHit(
                    previous == null ? 0 : previous.count());
            PAIN_FRENZY_STACKS.put(player.getUUID(),
                    new StackState(stacks, now + BerserkerP1Rules.PAIN_FRENZY_DURATION_TICKS));
            applyModifier(player, Attributes.ATTACK_DAMAGE, PAIN_FRENZY_ATTACK_ID,
                    NAME_FRENZY_ATTACK, BerserkerP1Rules.painFrenzyAttackBonus(stacks),
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
        }

        // ---- 痛苦壁垒：受击反震（0.5 秒最多一次） ----
        if (player.hasEffect(ModEffects.PAIN_BARRIER.get()) && player.getAbsorptionAmount() > 0.0F) {
            Long last = LAST_BARRIER_PULSE.get(player.getUUID());
            if (last == null || now - last >= PAIN_BARRIER_PULSE_INTERVAL) {
                LAST_BARRIER_PULSE.put(player.getUUID(), now);
                double explosion = BerserkerP1Rules.painBarrierExplodeDamage(
                        player.getAttributeValue(Attributes.ATTACK_DAMAGE));
                damageArea(player, BerserkerP1Rules.PAIN_BARRIER_EXPLODE_RADIUS, explosion);
            }
        }

        // ---- 血债血偿：致死伤害 → 保 1 点血 + 记假血债 ----
        if (learned.contains(SkillNode.BLOOD_FOR_BLOOD.id())
                && !player.hasEffect(ModEffects.BLOOD_FOR_BLOOD.get())
                && !BLOOD_FOR_BLOOD_DEBT.containsKey(player.getUUID())
                && ready(BLOOD_FOR_BLOOD_READY, player)) {
            float health = player.getHealth();
            if (health > 0.0F && amount >= health) {
                double debt = BerserkerP1Rules.bloodForBloodDebt(
                        player.getMaxHealth(), amount, health);
                BLOOD_FOR_BLOOD_DEBT.put(player.getUUID(),
                        new DebtState(debt, now + BerserkerP1Rules.BLOOD_FOR_BLOOD_DURATION_TICKS));
                BLOOD_FOR_BLOOD_READY.put(player.getUUID(),
                        now + BerserkerP1Rules.BLOOD_FOR_BLOOD_COOLDOWN_TICKS);
                event.setCanceled(true);
                player.setHealth(Math.min(1.0F, player.getMaxHealth()));
                player.addEffect(new MobEffectInstance(ModEffects.BLOOD_FOR_BLOOD.get(),
                        BerserkerP1Rules.BLOOD_FOR_BLOOD_DURATION_TICKS, 0, false, true, true));
                player.displayClientMessage(Component.translatable(MSG_BLOOD_FOR_BLOOD), true);
                player.serverLevel().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.TOTEM_USE, SoundSource.PLAYERS, 0.55F, 0.8F);
                player.serverLevel().sendParticles(ParticleTypes.CRIMSON_SPORE, player.getX(), player.getY(0.5D), player.getZ(),
                        36, 0.5, 0.8, 0.5, 0.03);
                LOGGER.info("[p1/blood-for-blood] trigger player={} incoming={} health={} debt={}",
                        player.getGameProfile().getName(), amount, health, debt);
            }
        }
    }

    // ==================================================================
    // 事件：浴血狂骨真伤 + 困兽之怒暴伤
    // ==================================================================

    /**
     * 近战命中附加浴血狂骨真伤，并在困兽之怒窗口内放大暴击伤害。
     *
     * <p>为什么挂在 {@code LivingDamageEvent}：这里的 {@code getAmount()} 已经过护甲/附魔减免，
     * 直接往上加的量等价于真伤（不会再被第二遍减免）；而 {@code LivingHurtEvent} 加的量还会被护甲削。</p>
     *
     * <p>只认 {@code msgId == "player"}：{@code indirectMagic(player, player)} 的 msgId 是
     * {@code indirect_magic}，如果不排除，血之狂宴 / 猩红震荡的每一跳都会额外附带一次浴血真伤，
     * 数值会瞬间翻倍。</p>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMeleeDamage(LivingDamageEvent event) {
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
        Set<String> learned = effectiveLearned(player);
        if (!learned.contains(SkillNode.BLOOD_BONE.id())) {
            return;
        }

        long now = player.level().getGameTime();
        float amount = event.getAmount();

        // ---- 困兽之怒：暴击伤害 +30%（用原版暴击条件近似判定） ----
        Long furyUntil = DESPERATE_FURY_UNTIL.get(player.getUUID());
        if (furyUntil != null && now < furyUntil && isVanillaCrit(player)) {
            amount = (float) (amount * BerserkerP1Rules.desperateFuryCritMultiplier());
        }

        // ---- 浴血狂骨：已损生命 5% 真伤（Boss 过封顶） ----
        double trueDamage = BerserkerP1Rules.bloodBoneTrueDamage(
                player.getHealth(), player.getMaxHealth(),
                player.getAttributeValue(Attributes.ATTACK_DAMAGE),
                AssassinHandler.isBoss(event.getEntity()),
                Config.BOSS_PERCENT_DAMAGE_MAX_ATTACK_MULT.get());
        event.setAmount((float) (amount + trueDamage));

        if (Config.DEBUG_LOG.get() && trueDamage > 0.0D) {
            LOGGER.info("[p1/blood-bone] player={} target={} extraTrue={} total={}",
                    player.getGameProfile().getName(), event.getEntity().getType().toString(),
                    trueDamage, event.getAmount());
        }
    }

    // ==================================================================
    // 事件：治疗优先抵扣假血债
    // ==================================================================

    /**
     * 血债血偿的 10 秒窗口内，<b>所有回血先还债</b>。
     *
     * <p>实现要点：把事件治疗量改成「溢出部分」——债务吃掉的量不会进血条，
     * 但累计到 {@link DebtState#overflowHeal()}，窗口结束时若债务清零就转成 30 秒吸收生命。</p>
     */
    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        DebtState debt = BLOOD_FOR_BLOOD_DEBT.get(player.getUUID());
        if (debt == null || debt.debt() <= 0.0D) {
            return;
        }
        BerserkerP1Rules.DebtResult result = BerserkerP1Rules.applyHealToFakeDebt(
                debt.debt(), event.getAmount());
        debt.setDebt(result.remainingDebt());
        debt.addOverflow(result.overflowHeal());
        // 改为只回溢出部分：0 时等价于「这次治疗全部用于还债」
        event.setAmount((float) result.overflowHeal());
        if (Config.DEBUG_LOG.get()) {
            LOGGER.info("[p1/blood-for-blood] heal player={} heal={} debtRemaining={} overflow={}",
                    player.getGameProfile().getName(), event.getAmount(), debt.debt(), debt.overflowHeal());
        }
    }

    /** 暴食之血的「等额转治疗」统一入口：走 heal，于是自动经过上面的假血债抵扣。 */
    public static void healWithFakeDebtCheck(ServerPlayer player, float amount) {
        if (player == null || amount <= 0.0F || player.level().isClientSide) {
            return;
        }
        player.heal(amount);
    }

    // ==================================================================
    // 事件：击杀 → 嗜血
    // ==================================================================

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)) {
            return;
        }
        if (killer.level().isClientSide || event.getEntity() == killer) {
            return;
        }
        Set<String> learned = effectiveLearned(killer);
        if (!learned.contains(SkillNode.BLOOD_THIRST.id())) {
            return;
        }
        double heal = BerserkerP1Rules.bloodThirstHeal(killer.getMaxHealth());
        if (heal > 0.0D) {
            killer.heal((float) heal);
        }
        long now = killer.level().getGameTime();
        StackState previous = BLOOD_THIRST_STACKS.get(killer.getUUID());
        int stacks = BerserkerP1Rules.bloodThirstStacksAfterKill(
                previous == null ? 0 : previous.count());
        BLOOD_THIRST_STACKS.put(killer.getUUID(),
                new StackState(stacks, now + BerserkerP1Rules.BLOOD_THIRST_DURATION_TICKS));
        applyModifier(killer, Attributes.MOVEMENT_SPEED, BLOOD_THIRST_SPEED_ID,
                NAME_THIRST_SPEED, BerserkerP1Rules.bloodThirstSpeedBonus(stacks),
                AttributeModifier.Operation.MULTIPLY_TOTAL);

        if (Config.DEBUG_LOG.get()) {
            LOGGER.info("[p1/blood-thirst] kill player={} heal={} stacks={}",
                    killer.getGameProfile().getName(), heal, stacks);
        }
    }

    /**
     * 玩家死亡时清掉「只对活人成立」的运行时状态。
     *
     * <p>⚠ 不清理假血债会出人命级 bug：玩家在 10 秒窗口内被别的伤害打死，重生的新实体
     * 仍然共用同一个 UUID，{@code updateFakeDebt} 会在窗口结束时按旧债务再杀他一次
     * （看起来像「复活后凭空猝死」）。同理，层数与窗口也不该跨死亡保留。</p>
     */
    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        UUID id = player.getUUID();
        BLOOD_FOR_BLOOD_DEBT.remove(id);
        BLOOD_FOR_BLOOD_OVERFLOW.remove(id);
        BLOOD_THIRST_STACKS.remove(id);
        PAIN_FRENZY_STACKS.remove(id);
        LAST_STAND_UNTIL.remove(id);
        DESPERATE_FURY_UNTIL.remove(id);
        LAST_BARRIER_PULSE.remove(id);
        // 属性修饰器跟着实体走，但重生会换实体实例；这里顺手摘掉，避免尸体上残留
        removeModifier(player, Attributes.MOVEMENT_SPEED, BLOOD_THIRST_SPEED_ID);
        removeModifier(player, Attributes.ATTACK_DAMAGE, PAIN_FRENZY_ATTACK_ID);
        removeModifier(player, Attributes.MOVEMENT_SPEED, DESPERATE_FURY_SPEED_ID);
        removeModifier(player, Attributes.ATTACK_SPEED, DESPERATE_FURY_ATTACK_SPEED_ID);
        removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, CRIMSON_KB_ID);
        removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, BLOOD_BONE_KB_ID);
    }

    // ==================================================================
    // 每 tick：状态维护
    // ==================================================================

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
        long now = player.level().getGameTime();
        Set<String> learned = effectiveLearned(player);

        updateCrimsonResonance(player, learned);
        updateBloodBone(player, learned);
        updateBloodThirst(player, now, learned);
        updatePainFrenzy(player, now, learned);
        updateLowHealthTriggers(player, now, learned);
        updateDesperateFuryModifiers(player, now);
        updateFakeDebt(player, now);
        updateOverflowAbsorption(player, now);
    }

    /** 猩红共鸣：有盾 → 霸体（击退抗性 +100%）；没盾立刻摘掉，不做「盾碎了还霸体」的残留。 */
    private static void updateCrimsonResonance(ServerPlayer player, Set<String> learned) {
        boolean active = learned.contains(SkillNode.CRIMSON_RESONANCE.id())
                && player.getAbsorptionAmount() > 0.0F;
        if (active) {
            applyModifier(player, Attributes.KNOCKBACK_RESISTANCE, CRIMSON_KB_ID,
                    NAME_CRIMSON_KB, 1.0D, AttributeModifier.Operation.ADDITION);
        } else {
            removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, CRIMSON_KB_ID);
        }
    }

    /** 浴血狂骨：按已损生命比例挂击退抗性，满血时摘掉（避免常驻一条无意义修饰器）。 */
    private static void updateBloodBone(ServerPlayer player, Set<String> learned) {
        double resistance = learned.contains(SkillNode.BLOOD_BONE.id())
                ? BerserkerP1Rules.bloodBoneKnockbackResistance(player.getHealth(), player.getMaxHealth())
                : 0.0D;
        if (resistance > 0.0D) {
            applyModifier(player, Attributes.KNOCKBACK_RESISTANCE, BLOOD_BONE_KB_ID,
                    NAME_BLOOD_BONE_KB, resistance, AttributeModifier.Operation.ADDITION);
        } else {
            removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, BLOOD_BONE_KB_ID);
        }
    }

    /** 嗜血：层数到期就摘移速并清层；没学也走这里，保证换职业后不留残留。 */
    private static void updateBloodThirst(ServerPlayer player, long now, Set<String> learned) {
        UUID id = player.getUUID();
        StackState stack = BLOOD_THIRST_STACKS.get(id);
        if (!learned.contains(SkillNode.BLOOD_THIRST.id()) || stack == null || now >= stack.expireAt()) {
            BLOOD_THIRST_STACKS.remove(id);
            removeModifier(player, Attributes.MOVEMENT_SPEED, BLOOD_THIRST_SPEED_ID);
            return;
        }
        applyModifier(player, Attributes.MOVEMENT_SPEED, BLOOD_THIRST_SPEED_ID,
                NAME_THIRST_SPEED, BerserkerP1Rules.bloodThirstSpeedBonus(stack.count()),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    /** 痛觉狂乱：层数到期清攻击力加成。 */
    private static void updatePainFrenzy(ServerPlayer player, long now, Set<String> learned) {
        UUID id = player.getUUID();
        StackState stack = PAIN_FRENZY_STACKS.get(id);
        if (!learned.contains(SkillNode.PAIN_FRENZY.id()) || stack == null || now >= stack.expireAt()) {
            PAIN_FRENZY_STACKS.remove(id);
            removeModifier(player, Attributes.ATTACK_DAMAGE, PAIN_FRENZY_ATTACK_ID);
            return;
        }
        applyModifier(player, Attributes.ATTACK_DAMAGE, PAIN_FRENZY_ATTACK_ID,
                NAME_FRENZY_ATTACK, BerserkerP1Rules.painFrenzyAttackBonus(stack.count()),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    /** 背水一战 / 困兽之怒：血量 < 30% 时按各自冷却自动触发。 */
    private static void updateLowHealthTriggers(ServerPlayer player, long now, Set<String> learned) {
        // 到期清理：Last Stand 只影响减伤判定，没有属性修饰器
        Long lastStandUntil = LAST_STAND_UNTIL.get(player.getUUID());
        if (lastStandUntil != null && now >= lastStandUntil) {
            LAST_STAND_UNTIL.remove(player.getUUID());
        }
        if (!BerserkerP1Rules.isLowHealth(player.getHealth(), player.getMaxHealth())) {
            return;
        }
        if (learned.contains(SkillNode.LAST_STAND.id())
                && ready(LAST_STAND_READY, player)) {
            LAST_STAND_READY.put(player.getUUID(),
                    now + BerserkerP1Rules.LAST_STAND_COOLDOWN_TICKS);
            LAST_STAND_UNTIL.put(player.getUUID(),
                    now + BerserkerP1Rules.LAST_STAND_DURATION_TICKS);
            player.displayClientMessage(
                    Component.translatable(SkillNode.LAST_STAND.nameKey()), true);
            LOGGER.info("[p1/last-stand] trigger player={} health={}/{}",
                    player.getGameProfile().getName(), player.getHealth(), player.getMaxHealth());
        }
        if (learned.contains(SkillNode.DESPERATE_FURY.id())
                && ready(DESPERATE_FURY_READY, player)) {
            DESPERATE_FURY_READY.put(player.getUUID(),
                    now + BerserkerP1Rules.DESPERATE_FURY_COOLDOWN_TICKS);
            DESPERATE_FURY_UNTIL.put(player.getUUID(),
                    now + BerserkerP1Rules.DESPERATE_FURY_DURATION_TICKS);
            player.displayClientMessage(
                    Component.translatable(SkillNode.DESPERATE_FURY.nameKey()), true);
            LOGGER.info("[p1/desperate-fury] trigger player={} health={}/{}",
                    player.getGameProfile().getName(), player.getHealth(), player.getMaxHealth());
        }
    }

    /** 困兽之怒：窗口内挂 +25% 攻速/移速，窗口结束摘掉。 */
    private static void updateDesperateFuryModifiers(ServerPlayer player, long now) {
        UUID id = player.getUUID();
        Long until = DESPERATE_FURY_UNTIL.get(id);
        boolean active = until != null && now < until;
        if (active) {
            applyModifier(player, Attributes.MOVEMENT_SPEED, DESPERATE_FURY_SPEED_ID,
                    NAME_FURY_SPEED, BerserkerP1Rules.DESPERATE_FURY_SPEED_BONUS,
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
            applyModifier(player, Attributes.ATTACK_SPEED, DESPERATE_FURY_ATTACK_SPEED_ID,
                    NAME_FURY_ATTACK_SPEED, BerserkerP1Rules.DESPERATE_FURY_SPEED_BONUS,
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
        } else {
            if (until != null) {
                DESPERATE_FURY_UNTIL.remove(id);
            }
            removeModifier(player, Attributes.MOVEMENT_SPEED, DESPERATE_FURY_SPEED_ID);
            removeModifier(player, Attributes.ATTACK_SPEED, DESPERATE_FURY_ATTACK_SPEED_ID);
        }
    }

    /**
     * 血债血偿：10 秒窗口结束时结算。
     *
     * <ul>
     *   <li>债务 &gt; 0 → 立刻击杀（保 1 点血只是「延迟死亡」，不是免死）；</li>
     *   <li>债务 = 0 → 存活，并把窗口内累计的溢出治疗转成 30 秒额外吸收生命。</li>
     * </ul>
     */
    private static void updateFakeDebt(ServerPlayer player, long now) {
        UUID id = player.getUUID();
        DebtState debt = BLOOD_FOR_BLOOD_DEBT.get(id);
        if (debt == null || now < debt.endsAt()) {
            return;
        }
        BLOOD_FOR_BLOOD_DEBT.remove(id);
        player.removeEffect(ModEffects.BLOOD_FOR_BLOOD.get());

        if (debt.debt() > 1.0E-6D) {
            LOGGER.info("[p1/blood-for-blood] 债务未清，击杀 player={} debt={} overflow={}",
                    player.getGameProfile().getName(), debt.debt(), debt.overflowHeal());
            player.displayClientMessage(Component.translatable(MSG_BLOOD_FOR_BLOOD_FAILED), true);
            player.setHealth(0.0F);
            player.die(player.damageSources().magic());
            return;
        }
        double overflow = debt.overflowHeal();
        if (overflow > 0.0D) {
            player.setAbsorptionAmount((float) (player.getAbsorptionAmount() + overflow));
            BLOOD_FOR_BLOOD_OVERFLOW.put(id,
                    new OverflowState(overflow, now + BerserkerP1Rules.BLOOD_FOR_BLOOD_OVERFLOW_TICKS));
            player.displayClientMessage(Component.translatable(MSG_BLOOD_FOR_BLOOD_REPAID), true);
            LOGGER.info("[p1/blood-for-blood] 债务已清，转吸收生命 player={} overflow={}",
                    player.getGameProfile().getName(), overflow);
        }
    }

    /** 血债血偿的 30 秒吸收生命到期：只扣我们自己发的那一份，不动别的护盾。 */
    private static void updateOverflowAbsorption(ServerPlayer player, long now) {
        UUID id = player.getUUID();
        OverflowState overflow = BLOOD_FOR_BLOOD_OVERFLOW.get(id);
        if (overflow == null || now < overflow.expiresAt()) {
            return;
        }
        BLOOD_FOR_BLOOD_OVERFLOW.remove(id);
        float remain = (float) Math.max(0.0D,
                (double) player.getAbsorptionAmount() - overflow.amount());
        player.setAbsorptionAmount(remain);
    }

    // ==================================================================
    // 工具：伤害 / 友军 / 属性 / 冷却
    // ==================================================================

    /**
     * 范围魔法伤害：友军过滤 → 清无敌帧 → {@code indirectMagic}，并统一乘全局技能伤害倍率。
     *
     * @return 实际打到的目标数
     */
    private static int damageArea(ServerPlayer player, double radius, double damage) {
        return damageArea(player, radius, damage, 0);
    }

    /**
     * 范围魔法伤害（可顺带挂虚弱）。
     *
     * @param weaknessTicks &gt; 0 时给每个被命中的目标挂「猩红虚弱」，0 = 不挂
     * @return 实际打到的目标数
     */
    private static int damageArea(ServerPlayer player, double radius, double damage,
                                  int weaknessTicks) {
        if (damage <= 0.0D) {
            return 0;
        }
        float finalDamage = (float) (damage * Config.GLOBAL_SKILL_DAMAGE_MULTIPLIER.get());
        AABB box = player.getBoundingBox().inflate(radius);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && !isFriendly(player, e)
                        && e.distanceTo(player) <= radius);
        int hit = 0;
        for (LivingEntity target : targets) {
            // ⚠ 清无敌帧：MC 在无敌帧内只补差额，AOE 会打出 1.0 / 2.1 这类碎数字
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().indirectMagic(player, player), finalDamage);
            if (weaknessTicks > 0) {
                // 虚弱挂在被命中的目标身上：它接下来 5 秒打出的伤害 ×0.75
                target.addEffect(new MobEffectInstance(ModEffects.CRIMSON_WEAKNESS.get(),
                        weaknessTicks, 0, false, false, true));
            }
            hit++;
        }
        return hit;
    }

    private static boolean isFriendly(ServerPlayer player, LivingEntity target) {
        return AssassinComboHandler.isStableFriendly(player, target);
    }

    /** 当前职业为狂战士时，按互斥组归一后的有效节点集合；否则空集。 */
    private static Set<String> effectiveLearned(ServerPlayer player) {
        if (PlayerData.getOath(player) != BloodOath.BERSERKER) {
            return Set.of();
        }
        return SkillTreeRules.normalise(SkillTreeData.learned(player));
    }

    /** 服务端可施放的最基本条件：非客户端、非旁观。 */
    private static boolean usable(ServerPlayer player) {
        return player != null && !player.level().isClientSide
                && !player.isSpectator() && PlayerData.getOath(player) == BloodOath.BERSERKER;
    }

    /** 武器门禁：未适配时给统一提示（语言 key 由语言层维护）。 */
    private static boolean checkWeapon(ServerPlayer player, WeaponProfile profile) {
        if (WeaponGate.allows(player, profile, true)) {
            return true;
        }
        player.displayClientMessage(Component.translatable(MSG_WEAPON_MISMATCH), true);
        LOGGER.debug("[p1/weapon] blocked player={} profile={}",
                player.getGameProfile().getName(), profile);
        return false;
    }

    /** 困兽之怒暴伤的近似暴击判定：与 {@code Player#attack} 的原版暴击条件同一组布尔。 */
    private static boolean isVanillaCrit(ServerPlayer player) {
        return player.fallDistance > 0.0F
                && !player.onGround()
                && !player.onClimbable()
                && !player.isInWater()
                && !player.hasEffect(MobEffects.BLINDNESS)
                && !player.isPassenger();
    }

    private static boolean ready(Map<UUID, Long> table, ServerPlayer player) {
        return ready(table, player.getUUID(), player.level().getGameTime());
    }

    private static boolean ready(Map<UUID, Long> table, UUID id, long now) {
        Long at = table.get(id);
        return at == null || now >= at;
    }

    private static void startCooldown(Map<UUID, Long> table, ServerPlayer player, int ticks) {
        long duration = BerserkerP1Rules.scaledCooldown(ticks, Config.GLOBAL_SKILL_COOLDOWN_MULTIPLIER.get());
        table.put(player.getUUID(), player.level().getGameTime() + duration);
    }

    private static void notifyCooldown(ServerPlayer player, Map<UUID, Long> table) {
        Long at = table.get(player.getUUID());
        long now = player.level().getGameTime();
        long seconds = at == null ? 0L : Math.max(0L, (at - now + 19L) / 20L);
        // 通用冷却文案：所有 P1 主动技共用同一句，语言层只维护一个 key
        player.displayClientMessage(Component.translatable(MSG_SKILL_COOLDOWN, seconds), true);
    }

    /** 未学会节点：复用通用「需要先学『X』」文案，X 用节点自己的 lang key。 */
    private static void notifyMissing(ServerPlayer player, SkillNode node) {
        player.displayClientMessage(Component.translatable(MSG_SKILL_MISSING,
                Component.translatable(node.nameKey())), true);
    }

    /**
     * 幂等挂属性修饰器：先比数值，只有变了才摘-挂。
     *
     * <p>每 tick 无脑摘挂会让其它模组每 tick 收到一次属性脏标记（护甲重算），
     * 在整合包里表现为持续的卡顿尖峰。</p>
     */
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

    // ==================================================================
    // 对外入口：给 BerserkerHandler 的 reconcile / 池子结算用
    // ==================================================================

    /**
     * 摘掉本类挂上的全部属性修饰器，并清掉「层数 / 窗口 / 反震节流」这类瞬时状态。
     *
     * <p>由 {@code BerserkerHandler.reconcile} / {@code clearOath} 调用：换职业、重生、
     * 换维度、学完技能重算时，不能让上一份状态留在实体上。冷却与假血债<b>不在这里清</b>——
     * 那是跨事件的状态，登出时才由 {@link #clearPlayer(UUID)} 统一处理。</p>
     */
    public static void clearAttributes(ServerPlayer player) {
        if (player == null) {
            return;
        }
        removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, CRIMSON_KB_ID);
        removeModifier(player, Attributes.KNOCKBACK_RESISTANCE, BLOOD_BONE_KB_ID);
        removeModifier(player, Attributes.MOVEMENT_SPEED, BLOOD_THIRST_SPEED_ID);
        removeModifier(player, Attributes.ATTACK_DAMAGE, PAIN_FRENZY_ATTACK_ID);
        removeModifier(player, Attributes.MOVEMENT_SPEED, DESPERATE_FURY_SPEED_ID);
        removeModifier(player, Attributes.ATTACK_SPEED, DESPERATE_FURY_ATTACK_SPEED_ID);

        UUID id = player.getUUID();
        BLOOD_THIRST_STACKS.remove(id);
        PAIN_FRENZY_STACKS.remove(id);
        LAST_STAND_UNTIL.remove(id);
        DESPERATE_FURY_UNTIL.remove(id);
        LAST_BARRIER_PULSE.remove(id);
    }

    /**
     * 这名玩家此刻是否处于「伤害不该再扣额外血池」的状态。
     *
     * <p>用于 {@code BerserkerHandler.absorbIntoPool}：暴食之血已经取消伤害、
     * 血爆无敌帧也不该再吃伤害。不跳过的话，玩家会在「明明无敌」的 5 秒里
     * 看到额外血池被白扣——数字对不上，但日志里看不出是哪一步扣的。</p>
     */
    public static boolean isInvulnerableOrGluttonous(LivingEntity entity) {
        if (entity == null) {
            return false;
        }
        return entity.hasEffect(ModEffects.GLUTTONOUS_BLOOD.get())
                || entity.hasEffect(ModEffects.BLOOD_BURST_INVULN.get());
    }

    // ==================================================================
    // 生命周期：清表
    // ==================================================================

    /** 清掉某名玩家的全部会话级状态（登出时用，别人的表不动）。 */
    public static void clearPlayer(UUID id) {
        if (id == null) {
            return;
        }
        PAIN_BARRIER_READY.remove(id);
        BLOOD_BURST_READY.remove(id);
        GLUTTONOUS_READY.remove(id);
        SHOCKWAVE_READY.remove(id);
        LAST_STAND_READY.remove(id);
        DESPERATE_FURY_READY.remove(id);
        BLOOD_FOR_BLOOD_READY.remove(id);
        LAST_BARRIER_PULSE.remove(id);
        BLOOD_THIRST_STACKS.remove(id);
        PAIN_FRENZY_STACKS.remove(id);
        LAST_STAND_UNTIL.remove(id);
        DESPERATE_FURY_UNTIL.remove(id);
        BLOOD_FOR_BLOOD_DEBT.remove(id);
        BLOOD_FOR_BLOOD_OVERFLOW.remove(id);
    }

    /** 清空全部静态表（停服 / 卸载世界时用）。 */
    public static void reset() {
        PAIN_BARRIER_READY.clear();
        BLOOD_BURST_READY.clear();
        GLUTTONOUS_READY.clear();
        SHOCKWAVE_READY.clear();
        LAST_STAND_READY.clear();
        DESPERATE_FURY_READY.clear();
        BLOOD_FOR_BLOOD_READY.clear();
        LAST_BARRIER_PULSE.clear();
        BLOOD_THIRST_STACKS.clear();
        PAIN_FRENZY_STACKS.clear();
        LAST_STAND_UNTIL.clear();
        DESPERATE_FURY_UNTIL.clear();
        BLOOD_FOR_BLOOD_DEBT.clear();
        BLOOD_FOR_BLOOD_OVERFLOW.clear();
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            clearPlayer(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        reset();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        // 客户端也会收到 Unload，清错地方没有副作用，但只认服务端更干净
        if (!event.getLevel().isClientSide()) {
            reset();
        }
    }

    // ==================================================================
    // 小状态记录
    // ==================================================================

    /** 层数 + 到期刻（{@code level().getGameTime()}）。 */
    private record StackState(int count, long expireAt) {
    }

    /** 假血债：可变，因为治疗会在窗口内不断抵扣。 */
    private static final class DebtState {
        private double debt;
        private double overflowHeal;
        private final long endsAt;

        private DebtState(double debt, long endsAt) {
            this.debt = debt;
            this.endsAt = endsAt;
        }

        private double debt() {
            return this.debt;
        }

        private void setDebt(double debt) {
            this.debt = Math.max(0.0D, debt);
        }

        private double overflowHeal() {
            return this.overflowHeal;
        }

        private void addOverflow(double amount) {
            if (amount > 0.0D) {
                this.overflowHeal += amount;
            }
        }

        private long endsAt() {
            return this.endsAt;
        }
    }

    /** 血债血偿还清后转出的吸收生命：记录我们自己发的那一份，到期只扣这一份。 */
    private record OverflowState(double amount, long expiresAt) {
    }
}
