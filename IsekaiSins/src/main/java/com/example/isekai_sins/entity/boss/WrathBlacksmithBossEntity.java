package com.example.isekai_sins.entity.boss;

import com.example.isekai_life.curios.sins.CuriosLookup;
import com.example.isekai_sins.entity.boss.ai.BossActionStateMachine;
import com.example.isekai_sins.entity.boss.ai.BossActionStateMachine.BossState;
import com.example.isekai_sins.entity.boss.ai.BossCombatHookRegistry;
import com.example.isekai_sins.entity.boss.ai.BossCombatHookRegistry.ParryType;
import com.example.isekai_sins.entity.boss.ai.FurnaceHeatTracker;
import com.example.isekai_sins.network.boss.BossTelegraphZonePacket;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_sins.registry.SinItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 暴怒 · 焚炉魔匠（Wrath · Furnace Blacksmith）。
 *
 * <h2>定位</h2>
 * 七宗罪 Boss 之一。不戴面具的魁梧牛兽人铁匠，默认主手装配下界合金大剑外观。
 * 动作缓慢、大开大合，专为新手质检设计——三招都有足够长的前摇与明确的预警：
 * <ol>
 *   <li>{@link #STATE_HEAVY_SWEEP} 重铁横扫：24 tick 前摇，前方 140° 扇形 4.2 格；</li>
 *   <li>{@link #STATE_SWORD_PLANT_MAGMA} 插剑引熔 · 地脉喷涌：30 tick 前摇，目标附近 3~4 个
 *       半径 2.4 格的岩浆圈（kind=0，颜色 0xCCFF4500），蓄满后伤害 + 击飞 + 3 秒着火，
 *       接 22 tick 拔剑硬直窗口；</li>
 *   <li>{@link #STATE_OVERHEAD_CLEAVE} 擎剑纵劈 · 断界直斩：38 tick 前摇，锁定朝向，宽 2.2 格、
 *       长 9.0 格的直线红带（kind=1，颜色 0xCCFF1E1E）；劈下瞬间高伤 + 打穿普通举盾并给盾牌
 *       60 tick 冷却；二阶段（血量 ≤ 50%）在直线地面额外留下 3 秒灼烧余烬带。</li>
 * </ol>
 *
 * <h2>被动【不闻】</h2>
 * 免疫眩晕（缓慢 + 虚弱 + 挖掘疲劳）、反胃、失明、缓慢等控制效果；免疫嘲讽转移（已有存活
 * 目标时拒绝被其他玩家拉走仇恨）。
 *
 * <h2>炉心升温</h2>
 * 由 {@link FurnaceHeatTracker} 维护：玩家 4 秒内普通格挡/闪避 ≥ 2 次或连续举盾 &gt; 50 tick
 * 叠 1 层（上限 3）；每层下一次攻击 +25%，命中或挥空后清零。玩家完美格挡 / 居合招架时
 * 震散 1 层并削 15% 架势；若玩家副职业为锻造师，额外迸发金红火花并多削 5% 架势。
 */
public class WrathBlacksmithBossEntity extends AbstractSinBossEntity {

    // ------------------------------------------------------------------
    // 招式 ID 与时长（供状态机 actionId 同步给客户端）
    // ------------------------------------------------------------------

    public static final String STATE_HEAVY_SWEEP = "heavy_sweep";
    public static final String STATE_SWORD_PLANT_MAGMA = "sword_plant_magma";
    public static final String STATE_OVERHEAD_CLEAVE = "overhead_cleave";
    public static final String STATE_BASIC_SLASH_RIGHT = "basic_slash_right";
    public static final String STATE_BASIC_SLASH_COMBO = "basic_slash_combo";

    /** 普通攻击·右斩：前摇 14 tick（0.7s），靠动作与音效提示弹反，无地面预警。 */
    public static final int BASIC_SLASH_1_WINDUP = 14;
    /** 普通攻击·右斩：收招 14 tick。 */
    public static final int BASIC_SLASH_1_RECOVERY = 14;
    /** 普通攻击·反手连斩：前摇 12 tick（0.6s）。 */
    public static final int BASIC_SLASH_2_WINDUP = 12;
    /** 普通攻击·反手连斩：收招 18 tick。 */
    public static final int BASIC_SLASH_2_RECOVERY = 18;
    /** 普通攻击：前方 110° 扇形。 */
    public static final float BASIC_SLASH_ARC_DEG = 110.0F;
    /** 普通攻击：扇形半径 4.0 格。 */
    public static final float BASIC_SLASH_RADIUS = 4.0F;

    /** 重铁横扫：前摇 24 tick（1.2s）。 */
    public static final int HEAVY_SWEEP_WINDUP = 24;
    /** 重铁横扫：收招硬直 18 tick。 */
    public static final int HEAVY_SWEEP_RECOVERY = 18;
    /** 重铁横扫：前方 140° 扇形。 */
    public static final float HEAVY_SWEEP_ARC_DEG = 140.0F;
    /** 重铁横扫：扇形半径 4.2 格。 */
    public static final float HEAVY_SWEEP_RADIUS = 4.2F;

    /** 插剑引熔：前摇 30 tick（1.5s）。 */
    public static final int MAGMA_WINDUP = 30;
    /** 插剑引熔：拔剑硬直窗口 22 tick（1.1s）。 */
    public static final int MAGMA_RECOVERY = 22;
    /** 熔岩圆形预警圈半径 2.4 格。 */
    public static final float MAGMA_RADIUS = 2.4F;
    /** 熔岩预警圈颜色：0xCCFF4500。 */
    public static final int MAGMA_COLOR = 0xCCFF4500;

    /** 擎剑纵劈：前摇 38 tick（1.9s）。 */
    public static final int OVERHEAD_CLEAVE_WINDUP = 38;
    /** 擎剑纵劈：收招硬直 26 tick。 */
    public static final int OVERHEAD_CLEAVE_RECOVERY = 26;
    /** 纵劈警示带宽度 2.2 格。 */
    public static final float CLEAVE_WIDTH = 2.2F;
    /** 纵劈警示带长度 9.0 格。 */
    public static final float CLEAVE_LENGTH = 9.0F;
    /** 纵劈警示带颜色：0xCCFF1E1E。 */
    public static final int CLEAVE_COLOR = 0xCCFF1E1E;
    /** 二阶段灼烧余烬带持续 3 秒（60 tick）。 */
    public static final int EMBER_DURATION_TICKS = 60;
    /** 灼烧余烬带每 10 tick 结算一次。 */
    public static final int EMBER_INTERVAL_TICKS = 10;

    /** 释放后的 ACTIVE_STRIKE 状态保持 0 tick（下一 tick 进入 RECOVERY）。 */
    private static final int ACTIVE_STRIKE_TICKS = 0;
    /** 两次招式之间的额外空档，保证「动作频率缓慢」。 */
    private static final int ATTACK_GAP_TICKS = 18;
    /** 初始攻击冷却，给玩家接近的时间。 */
    private static final int INITIAL_COOLDOWN_TICKS = 30;
    /** 索敌半径。 */
    private static final double TARGET_RANGE = 32.0D;
    /** 状态同步 / 预警发包半径。 */
    private static final double TELEGRAPH_RANGE = 96.0D;

    /** 炉心升温层数（0~3），自动同步给客户端用于渲染红光粒子。 */
    public static final EntityDataAccessor<Integer> DATA_HEAT_STACKS =
            SynchedEntityData.defineId(WrathBlacksmithBossEntity.class, EntityDataSerializers.INT);

    /** 首次发现九命猫尾玩家的台词（只发一次）。 */
    private static final String CAT_TAIL_QUOTE = "§c[焚炉魔匠] 九条命？正好拿来给我的新剑试锋！";

    // ------------------------------------------------------------------
    // 实例状态
    // ------------------------------------------------------------------

    private final FurnaceHeatTracker heatTracker = new FurnaceHeatTracker();

    /** 已经说过九命猫尾台词的玩家。 */
    private final Set<UUID> catTailTaunted = new HashSet<>();

    /** 玩家完美格挡 / 居合招架发生时的 gameTime；用于避免把招架误记为闪避。 */
    private final Map<UUID, Long> lastPerfectParryTick = new HashMap<>();

    /** 待结算的熔岩圆形预警圈。 */
    private final List<MagmaCircle> pendingMagmaCircles = new ArrayList<>();

    /** 二阶段纵劈留下的灼烧余烬带。 */
    private final List<EmberZone> emberZones = new ArrayList<>();

    private int attackCooldown = INITIAL_COOLDOWN_TICKS;
    private int pendingRecoveryTicks = 0;
    /** 三大技能共享的独立冷却：普攻期间照常流转，避免开局直接放技能和技能连发。 */
    private int skillCooldown = 80;
    /** 普攻一段结束后是否无缝衔接反手连斩。 */
    private boolean comboFollowupPending;
    private boolean wasStaggered;

    /** 纵劈前摇开始时锁定的朝向与起点。 */
    private float lockedYaw;
    private double lockedOriginX;
    private double lockedOriginY;
    private double lockedOriginZ;

    public WrathBlacksmithBossEntity(EntityType<? extends WrathBlacksmithBossEntity> type, Level level) {
        super(type, level, new float[]{0.5F});
        this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
    }

    // ------------------------------------------------------------------
    // 属性与数据同步
    // ------------------------------------------------------------------

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 320.0D)
                .add(Attributes.ATTACK_DAMAGE, 14.0D)
                .add(Attributes.ARMOR, 12.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.9D)
                .add(Attributes.MOVEMENT_SPEED, 0.23D)
                .add(Attributes.FOLLOW_RANGE, 40.0D)
                .add(Attributes.ATTACK_KNOCKBACK, 1.2D);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_HEAT_STACKS, 0);
    }

    /** 当前炉心升温层数（客户端与服务器一致，来自同步数据）。 */
    public int getHeatStacks() {
        return this.entityData.get(DATA_HEAT_STACKS);
    }

    /** 同步包扩展进度 = 炉心升温归一化进度（0~1），方便客户端 HUD 统一显示。 */
    @Override
    public float getSpecialProgress() {
        return Math.min(1.0F, this.getHeatStacks() / 3.0F);
    }

    private void syncHeatStacksToClient() {
        int stacks = this.heatTracker.getHeatStacks();
        if (this.entityData.get(DATA_HEAT_STACKS) != stacks) {
            this.entityData.set(DATA_HEAT_STACKS, stacks);
        }
    }

    // ------------------------------------------------------------------
    // 被动【不闻】：免疫控制与嘲讽转移
    // ------------------------------------------------------------------

    private static boolean isCrowdControl(MobEffectInstance effect) {
        if (effect == null || effect.getEffect() == null) {
            return false;
        }
        MobEffect type = effect.getEffect();
        return type == MobEffects.MOVEMENT_SLOWDOWN
                || type == MobEffects.CONFUSION
                || type == MobEffects.BLINDNESS
                || type == MobEffects.DARKNESS
                || type == MobEffects.WEAKNESS
                || type == MobEffects.DIG_SLOWDOWN;
    }

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        if (isCrowdControl(effect)) {
            return false;
        }
        return super.canBeAffected(effect);
    }

    // 注意：LivingEntity#addEffect(MobEffectInstance) 在 1.20.1 是 final，不能覆写；
    // 会经它转发到下面这个可覆写的双参版本，所以只覆写 addEffect(MobEffectInstance, Entity)。
    @Override
    public boolean addEffect(MobEffectInstance effect, Entity source) {
        if (isCrowdControl(effect)) {
            return false;
        }
        return super.addEffect(effect, source);
    }

    /**
     * 免疫嘲讽转移：已有存活目标时，拒绝被其他来源（例如剑士嘲讽 / 另一名玩家）
     * 强制改换目标；目标死亡或为空时才允许正常索敌。
     */
    @Override
    public void setTarget(LivingEntity target) {
        LivingEntity current = this.getTarget();
        if (current != null && current.isAlive() && target != null && target != current) {
            return;
        }
        super.setTarget(target);
    }

    @Override
    public boolean fireImmune() {
        return true;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        // 焚炉魔匠天生免疫火焰与岩浆伤害：直接拒绝一切火焰标签伤害，避免火焰/岩浆/余烬带持续烧血。
        if (source == null || source.is(DamageTypeTags.IS_FIRE)) {
            return false;
        }
        boolean result = super.hurt(source, amount);
        if (result && !this.level().isClientSide && this.getTarget() == null && source != null) {
            Entity attacker = source.getEntity();
            if (attacker instanceof ServerPlayer player && player.isAlive()) {
                this.setTarget(player);
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 每 tick 主循环
    // ------------------------------------------------------------------

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        if (!this.isAlive()) {
            this.pendingMagmaCircles.clear();
            this.emberZones.clear();
            this.syncHeatStacksToClient();
            return;
        }

        if (this.getMainHandItem().isEmpty()) {
            this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.NETHERITE_SWORD));
        }
        if (this.attackCooldown > 0) {
            this.attackCooldown--;
        }
        if (this.skillCooldown > 0) {
            this.skillCooldown--;
        }

        this.updateTargetAndQuote();

        LivingEntity target = this.getTarget();
        if (target instanceof ServerPlayer serverTarget) {
            this.heatTracker.tick(serverTarget);
        }
        this.updateNavigation(target);
        this.tickCombatState();
        this.tickEmberZones();
        this.syncHeatStacksToClient();
    }

    private void updateTargetAndQuote() {
        LivingEntity target = this.getTarget();
        if (target != null && (!target.isAlive() || target.level() != this.level()
                || (target instanceof Player player && (player.isCreative() || player.isSpectator())))) {
            this.setTarget(null);
            target = null;
        }
        if (target == null && this.tickCount % 10 == 0) {
            ServerPlayer nearest = this.findNearestPlayer(TARGET_RANGE);
            if (nearest != null) {
                this.setTarget(nearest);
                target = nearest;
            }
        }
        if (target instanceof ServerPlayer serverTarget) {
            this.checkCatTailQuote(serverTarget);
        }
    }

    private void checkCatTailQuote(ServerPlayer player) {
        if (this.catTailTaunted.contains(player.getUUID())) {
            return;
        }
        if (CuriosLookup.isWearing(player, SinItems.NINE_LIVES_CAT_TAIL.get())) {
            this.catTailTaunted.add(player.getUUID());
            player.displayClientMessage(Component.literal(CAT_TAIL_QUOTE), false);
        }
    }

    private void updateNavigation(LivingEntity target) {
        if (this.tickCount % 10 != 0) {
            return;
        }
        if (target == null || !target.isAlive()) {
            this.getNavigation().stop();
            return;
        }
        BossState state = this.stateMachine.getState();
        if (state == BossState.TELEGRAPH_WINDUP || state == BossState.ACTIVE_STRIKE
                || state == BossState.RECOVERY || state == BossState.STAGGERED) {
            return;
        }
        if (this.distanceToSqr(target) > 6.25D) {
            this.getNavigation().moveTo(target, 1.0D);
        } else {
            this.getNavigation().stop();
        }
    }

    // ------------------------------------------------------------------
    // 三大招式状态机
    // ------------------------------------------------------------------

    private void tickCombatState() {
        BossState state = this.stateMachine.getState();
        String actionId = this.stateMachine.getActionId();

        if (state == BossState.STAGGERED) {
            if (!this.wasStaggered) {
                this.wasStaggered = true;
                this.pendingMagmaCircles.clear();
                this.attackCooldown = Math.max(this.attackCooldown, 20);
            }
            this.getNavigation().stop();
            return;
        }
        this.wasStaggered = false;

        switch (state) {
            case TELEGRAPH_WINDUP: {
                LivingEntity target = this.getTarget();
                if (STATE_OVERHEAD_CLEAVE.equals(actionId)) {
                    // 擎剑纵劈：整个前摇期间锁定朝向，不再追踪玩家。
                    this.setYRot(this.lockedYaw);
                    this.yHeadRot = this.lockedYaw;
                    this.yBodyRot = this.lockedYaw;
                } else if (target != null && target.isAlive()) {
                    // 重铁横扫与插剑引熔：前摇期间缓慢面向目标。
                    this.faceTarget(target);
                }
                if (this.stateMachine.isDone()) {
                    this.releaseAttack(actionId);
                }
                break;
            }
            case ACTIVE_STRIKE: {
                if (this.stateMachine.isDone()) {
                    boolean chainedCombo = false;
                    if (STATE_BASIC_SLASH_RIGHT.equals(actionId)) {
                        boolean followup = this.comboFollowupPending;
                        this.comboFollowupPending = false;
                        LivingEntity target = this.getTarget();
                        if (followup && target != null && target.isAlive()
                                && this.distanceToSqr(target) <= 5.0D * 5.0D) {
                            // 无缝衔接二段反手连斩，跳过一段收招与招间空档。
                            this.startAttack(STATE_BASIC_SLASH_COMBO, target);
                            chainedCombo = true;
                        }
                    }
                    if (!chainedCombo) {
                        this.attackCooldown = this.pendingRecoveryTicks + ATTACK_GAP_TICKS;
                        if (this.stateMachine.transition(BossState.RECOVERY, actionId, this.pendingRecoveryTicks)) {
                            this.syncStateToTracking();
                        }
                    }
                }
                break;
            }
            case RECOVERY: {
                if (this.stateMachine.isDone()) {
                    this.stateMachine.transition(BossState.IDLE, "", 0);
                    this.syncStateToTracking();
                }
                break;
            }
            case IDLE:
            case CHASE: {
                this.tryStartAttack();
                break;
            }
            default:
                break;
        }
    }

    private void tryStartAttack() {
        if (this.attackCooldown > 0) {
            return;
        }
        LivingEntity target = this.getTarget();
        if (target == null || !target.isAlive()) {
            return;
        }
        if (this.stateMachine.isLocked()) {
            return;
        }
        double distance = Math.sqrt(this.distanceToSqr(target));
        if (distance > 24.0D) {
            return;
        }

        String actionId;
        if (distance <= 4.3D) {
            if (this.skillCooldown <= 0 && this.getRandom().nextFloat() < 0.65F) {
                actionId = this.getRandom().nextBoolean() ? STATE_HEAVY_SWEEP : STATE_OVERHEAD_CLEAVE;
                this.resetSkillCooldown();
            } else {
                // 技能冷却中或未命中释放概率：用近身普攻拼刀，不重置技能冷却。
                actionId = STATE_BASIC_SLASH_RIGHT;
            }
        } else if (distance <= 10.5D) {
            if (this.skillCooldown > 0) {
                // 技能冷却中：不放技能，继续贴身追击准备普攻拼刀。
                return;
            }
            actionId = this.getRandom().nextBoolean() ? STATE_SWORD_PLANT_MAGMA : STATE_OVERHEAD_CLEAVE;
            this.resetSkillCooldown();
        } else {
            if (this.skillCooldown > 0) {
                return;
            }
            actionId = STATE_SWORD_PLANT_MAGMA;
            this.resetSkillCooldown();
        }
        this.startAttack(actionId, target);
    }

    /** 重置三大技能的共享冷却：二阶段爆发期略短。 */
    private void resetSkillCooldown() {
        this.skillCooldown = this.isEnraged()
                ? 85 + this.getRandom().nextInt(31)
                : 110 + this.getRandom().nextInt(41);
    }

    private void startAttack(String actionId, LivingEntity target) {
        int windupTicks;
        int recoveryTicks;
        boolean basicSlash;
        if (STATE_HEAVY_SWEEP.equals(actionId)) {
            windupTicks = HEAVY_SWEEP_WINDUP;
            recoveryTicks = HEAVY_SWEEP_RECOVERY;
            basicSlash = false;
        } else if (STATE_SWORD_PLANT_MAGMA.equals(actionId)) {
            windupTicks = MAGMA_WINDUP;
            recoveryTicks = MAGMA_RECOVERY;
            basicSlash = false;
        } else if (STATE_OVERHEAD_CLEAVE.equals(actionId)) {
            windupTicks = OVERHEAD_CLEAVE_WINDUP;
            recoveryTicks = OVERHEAD_CLEAVE_RECOVERY;
            basicSlash = false;
        } else if (STATE_BASIC_SLASH_RIGHT.equals(actionId)) {
            windupTicks = BASIC_SLASH_1_WINDUP;
            recoveryTicks = BASIC_SLASH_1_RECOVERY;
            basicSlash = true;
        } else if (STATE_BASIC_SLASH_COMBO.equals(actionId)) {
            windupTicks = BASIC_SLASH_2_WINDUP;
            recoveryTicks = BASIC_SLASH_2_RECOVERY;
            basicSlash = true;
        } else {
            return;
        }

        this.faceTarget(target);
        if (!this.stateMachine.transition(BossState.TELEGRAPH_WINDUP, actionId, windupTicks)) {
            return;
        }
        this.getNavigation().stop();
        this.pendingRecoveryTicks = recoveryTicks;
        this.pendingMagmaCircles.clear();
        if (basicSlash) {
            // 新一段普攻开始前清掉上一轮痕迹，防止被打断后误衔接二段。
            this.comboFollowupPending = false;
        }

        if (STATE_HEAVY_SWEEP.equals(actionId)) {
            // 重铁横扫：蓄力低吼 + 扇形预警（width = 总张角，length = 半径）。
            this.playSound(SoundEvents.IRON_GOLEM_ATTACK, 1.0F, 0.7F);
            this.broadcastTelegraph(BossTelegraphZonePacket.KIND_SECTOR,
                    this.getX(), this.getY(), this.getZ(),
                    this.getYRot(), HEAVY_SWEEP_ARC_DEG, HEAVY_SWEEP_RADIUS,
                    windupTicks, 0xCCFF7A1A, TELEGRAPH_RANGE);
        } else if (STATE_OVERHEAD_CLEAVE.equals(actionId)) {
            this.playSound(SoundEvents.ANVIL_PLACE, 1.0F, 0.65F);
            this.lockedYaw = this.getYRot();
            this.lockedOriginX = this.getX();
            this.lockedOriginY = this.getY();
            this.lockedOriginZ = this.getZ();
            this.broadcastTelegraph(BossTelegraphZonePacket.KIND_RECTANGLE,
                    this.lockedOriginX, this.lockedOriginY, this.lockedOriginZ,
                    this.lockedYaw, CLEAVE_WIDTH, CLEAVE_LENGTH, windupTicks, CLEAVE_COLOR, TELEGRAPH_RANGE);
        } else if (STATE_SWORD_PLANT_MAGMA.equals(actionId)) {
            this.playSound(SoundEvents.BLAZE_AMBIENT, 1.0F, 0.8F);
            this.playSound(SoundEvents.FIRECHARGE_USE, 0.8F, 0.75F);
            this.spawnMagmaCircles(target, windupTicks);
        } else if (STATE_BASIC_SLASH_RIGHT.equals(actionId)) {
            // 普攻一段：轻蓄力音效提示弹反，无地面红框。
            this.playSound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.9F, 0.75F);
        } else if (STATE_BASIC_SLASH_COMBO.equals(actionId)) {
            // 普攻二段·反手连斩：同样只靠动作与音效提示弹反。
            this.playSound(SoundEvents.PLAYER_ATTACK_NODAMAGE, 0.9F, 0.95F);
        }
        this.syncStateToTracking();
    }

    /** 前摇结束：结算招式并推进到 ACTIVE_STRIKE（0 tick 后进入 RECOVERY）。 */
    private void releaseAttack(String actionId) {
        if (STATE_HEAVY_SWEEP.equals(actionId)) {
            this.releaseHeavySweep();
        } else if (STATE_SWORD_PLANT_MAGMA.equals(actionId)) {
            this.releaseSwordPlantMagma();
        } else if (STATE_OVERHEAD_CLEAVE.equals(actionId)) {
            this.releaseOverheadCleave();
        } else if (STATE_BASIC_SLASH_RIGHT.equals(actionId)) {
            this.releaseBasicSlash(false);
        } else if (STATE_BASIC_SLASH_COMBO.equals(actionId)) {
            this.releaseBasicSlash(true);
        }
        if (this.stateMachine.transition(BossState.ACTIVE_STRIKE, actionId, ACTIVE_STRIKE_TICKS)) {
            this.syncStateToTracking();
        }
    }

    // ------------------------------------------------------------------
    // 普通攻击：一段右斩 + 概率衔接反手连斩
    // ------------------------------------------------------------------

    /**
     * 普攻结算：前方 110°、半径 4.0 格扇形；无地面红框，靠前摇动作与音效提示弹反。
     *
     * @param isSecondHit true 为二段反手连斩（倍率 0.95），false 为一段右斩（倍率 0.85）
     */
    private void releaseBasicSlash(boolean isSecondHit) {
        this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, isSecondHit ? 1.15F : 0.9F);

        float multiplier = this.heatTracker.damageMultiplier();
        float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE)
                * (isSecondHit ? 0.95F : 0.85F) * multiplier;
        Vec3 dir = Vec3.directionFromRotation(0.0F, this.getYRot());
        float halfAngleCos = (float) Math.cos(Math.toRadians(BASIC_SLASH_ARC_DEG * 0.5D));

        AABB area = this.getBoundingBox().inflate(BASIC_SLASH_RADIUS + 1.0D, 3.5D, BASIC_SLASH_RADIUS + 1.0D);
        for (LivingEntity entity : this.level().getEntitiesOfClass(LivingEntity.class, area, e -> this.canHit(e))) {
            double dx = entity.getX() - this.getX();
            double dz = entity.getZ() - this.getZ();
            double distanceSqr = dx * dx + dz * dz;
            if (distanceSqr > BASIC_SLASH_RADIUS * BASIC_SLASH_RADIUS || distanceSqr < 1.0E-4D) {
                continue;
            }
            double dot = (dx * dir.x + dz * dir.z) / Math.sqrt(distanceSqr);
            if (dot < halfAngleCos) {
                continue;
            }
            if (Math.abs(entity.getY() - this.getY()) > 3.5D) {
                continue;
            }
            // 走 meleeHit 统一处理完美格挡、炉心升温与招架回调。
            this.meleeHit(entity, damage);
        }

        // 少量弧形挥砍 / 暴击粒子（纯表现），不广播地面预警。
        if (this.level() instanceof ServerLevel serverLevel) {
            Vec3 center = this.position().add(0.0D, 1.2D, 0.0D);
            int segments = 6;
            for (int i = 0; i <= segments; i++) {
                double angle = this.getYRot() - BASIC_SLASH_ARC_DEG * 0.5D
                        + BASIC_SLASH_ARC_DEG * (i / (double) segments);
                Vec3 offset = Vec3.directionFromRotation(0.0F, (float) angle).scale(BASIC_SLASH_RADIUS * 0.85D);
                Vec3 p = center.add(offset);
                serverLevel.sendParticles(ParticleTypes.SWEEP_ATTACK, p.x, p.y, p.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                serverLevel.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.15D, 0.15D, 0.15D, 0.02D);
            }
        }

        this.heatTracker.consumeOnStrike();
        this.syncHeatStacksToClient();

        // 一段斩后目标仍存活且贴近时，按阶段概率预约二连反手斩。
        if (!isSecondHit) {
            LivingEntity target = this.getTarget();
            if (target != null && target.isAlive()
                    && this.distanceToSqr(target) <= 4.8D * 4.8D
                    && this.getRandom().nextFloat() < (this.isEnraged() ? 0.70F : 0.45F)) {
                this.comboFollowupPending = true;
            }
        }
    }

    // ------------------------------------------------------------------
    // 招式一：重铁横扫
    // ------------------------------------------------------------------

    private void releaseHeavySweep() {
        this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2F, 0.8F);
        this.playSound(SoundEvents.FIRECHARGE_USE, 1.0F, 0.7F);
        float multiplier = this.heatTracker.damageMultiplier();
        float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.9F * multiplier;
        Vec3 dir = Vec3.directionFromRotation(0.0F, this.getYRot());
        float halfAngleCos = (float) Math.cos(Math.toRadians(HEAVY_SWEEP_ARC_DEG * 0.5D));

        AABB area = this.getBoundingBox().inflate(HEAVY_SWEEP_RADIUS + 1.0D, 3.5D, HEAVY_SWEEP_RADIUS + 1.0D);
        for (LivingEntity entity : this.level().getEntitiesOfClass(LivingEntity.class, area, e -> this.canHit(e))) {
            double dx = entity.getX() - this.getX();
            double dz = entity.getZ() - this.getZ();
            double distanceSqr = dx * dx + dz * dz;
            if (distanceSqr > HEAVY_SWEEP_RADIUS * HEAVY_SWEEP_RADIUS || distanceSqr < 1.0E-4D) {
                continue;
            }
            double dot = (dx * dir.x + dz * dir.z) / Math.sqrt(distanceSqr);
            if (dot < halfAngleCos) {
                continue;
            }
            if (Math.abs(entity.getY() - this.getY()) > 3.5D) {
                continue;
            }
            this.meleeHit(entity, damage);
        }

        // 扇形弧光粒子（纯表现）
        if (this.level() instanceof ServerLevel serverLevel) {
            Vec3 center = this.position().add(0.0D, 1.2D, 0.0D);
            for (int i = 0; i <= 10; i++) {
                double angle = this.getYRot() - HEAVY_SWEEP_ARC_DEG * 0.5D + HEAVY_SWEEP_ARC_DEG * (i / 10.0D);
                Vec3 offset = Vec3.directionFromRotation(0.0F, (float) angle).scale(HEAVY_SWEEP_RADIUS * 0.85D);
                Vec3 p = center.add(offset);
                serverLevel.sendParticles(ParticleTypes.SWEEP_ATTACK, p.x, p.y, p.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
                serverLevel.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 2, 0.1D, 0.1D, 0.1D, 0.01D);
            }
        }

        this.heatTracker.consumeOnStrike();
        this.syncHeatStacksToClient();
    }

    // ------------------------------------------------------------------
    // 招式二：插剑引熔 · 地脉喷涌
    // ------------------------------------------------------------------

    private void spawnMagmaCircles(LivingEntity target, int windupTicks) {
        this.pendingMagmaCircles.clear();
        int count = 3 + this.getRandom().nextInt(2); // 3 或 4 个
        double baseX = target.getX();
        double baseY = target.getY() + 0.05D;
        double baseZ = target.getZ();

        // 第一个圈必落在目标脚下，其余围绕目标外围散开。
        this.pendingMagmaCircles.add(new MagmaCircle(baseX, baseY, baseZ));
        for (int i = 1; i < count; i++) {
            double angle = this.getRandom().nextDouble() * Math.PI * 2.0D;
            double offset = 1.6D + this.getRandom().nextDouble() * 2.8D;
            double cx = baseX + Math.cos(angle) * offset;
            double cz = baseZ + Math.sin(angle) * offset;
            this.pendingMagmaCircles.add(new MagmaCircle(cx, baseY, cz));
        }

        for (MagmaCircle circle : this.pendingMagmaCircles) {
            this.broadcastTelegraph(BossTelegraphZonePacket.KIND_CIRCLE,
                    circle.x, circle.y, circle.z,
                    0.0F, MAGMA_RADIUS * 2.0F, MAGMA_RADIUS * 2.0F, windupTicks, MAGMA_COLOR, TELEGRAPH_RANGE);
        }
    }

    private void releaseSwordPlantMagma() {
        this.playSound(SoundEvents.GENERIC_EXPLODE, 1.2F, 0.6F);
        float multiplier = this.heatTracker.damageMultiplier();
        float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.0F * multiplier;
        Set<LivingEntity> alreadyHit = new HashSet<>();

        for (MagmaCircle circle : this.pendingMagmaCircles) {
            this.level().playSound(null, circle.x, circle.y, circle.z,
                    SoundEvents.LAVA_POP, this.getSoundSource(), 1.2F, 0.8F);
            if (this.level() instanceof ServerLevel serverLevel) {
                serverLevel.sendParticles(ParticleTypes.LAVA, circle.x, circle.y + 0.2D, circle.z,
                        40, 0.5D, 0.2D, 0.5D, 0.1D);
                serverLevel.sendParticles(ParticleTypes.FLAME, circle.x, circle.y + 1.0D, circle.z,
                        50, 0.6D, 1.4D, 0.6D, 0.08D);
            }

            AABB area = new AABB(circle.x - MAGMA_RADIUS, circle.y - 4.0D, circle.z - MAGMA_RADIUS,
                    circle.x + MAGMA_RADIUS, circle.y + 4.0D, circle.z + MAGMA_RADIUS);
            for (LivingEntity entity : this.level().getEntitiesOfClass(LivingEntity.class, area, e -> this.canHit(e))) {
                double dx = entity.getX() - circle.x;
                double dz = entity.getZ() - circle.z;
                if (dx * dx + dz * dz > MAGMA_RADIUS * MAGMA_RADIUS) {
                    continue;
                }
                if (!alreadyHit.add(entity)) {
                    continue;
                }
                // 岩浆柱：伤害（走火焰伤害，普通举盾挡不住）
                boolean hurt = entity.hurt(this.damageSources().inFire(), damage);
                if (!hurt && entity instanceof ServerPlayer player && player.isAlive()) {
                    this.heatTracker.recordDodge(player);
                }
                // 击飞 + 3 秒着火
                double kx = entity.getX() - circle.x;
                double kz = entity.getZ() - circle.z;
                if (kx * kx + kz * kz < 1.0E-4D) {
                    kx = this.getRandom().nextDouble() - 0.5D;
                    kz = this.getRandom().nextDouble() - 0.5D;
                }
                entity.knockback(0.9D, kx, kz);
                entity.setDeltaMovement(entity.getDeltaMovement().add(0.0D, 0.55D, 0.0D));
                entity.setSecondsOnFire(3);
            }
        }
        this.pendingMagmaCircles.clear();
        this.heatTracker.consumeOnStrike();
        this.syncHeatStacksToClient();
    }

    // ------------------------------------------------------------------
    // 招式三：擎剑纵劈 · 断界直斩
    // ------------------------------------------------------------------

    private void releaseOverheadCleave() {
        this.playSound(SoundEvents.GENERIC_EXPLODE, 1.4F, 0.7F);
        float multiplier = this.heatTracker.damageMultiplier();
        float damage = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 1.6F * multiplier;
        Vec3 origin = new Vec3(this.lockedOriginX, this.lockedOriginY, this.lockedOriginZ);
        Vec3 dir = Vec3.directionFromRotation(0.0F, this.lockedYaw);

        for (LivingEntity entity : this.lineTargets(origin, dir, CLEAVE_LENGTH, CLEAVE_WIDTH)) {
            // 强制打穿普通举盾：打断举盾并给盾牌 60 tick 冷却。
            if (entity instanceof Player player && player.isBlocking()) {
                ItemStack using = player.getUseItem();
                player.getCooldowns().addCooldown(Items.SHIELD, 60);
                if (!using.isEmpty() && !using.is(Items.SHIELD)) {
                    // 兼容模组盾牌：同样给正在举的那面盾 60 tick 冷却
                    player.getCooldowns().addCooldown(using.getItem(), 60);
                }
                player.stopUsingItem();
                this.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.SHIELD_BREAK, this.getSoundSource(), 1.2F, 0.9F);
            }
            DamageSource source = this.damageSources().mobAttack(this);
            boolean blocking = entity.isDamageSourceBlocked(source);
            boolean hurt = entity.hurt(source, damage);
            if (!hurt && !blocking && entity instanceof ServerPlayer player && player.isAlive()
                    && !this.parriedThisTick(player)) {
                this.heatTracker.recordDodge(player);
            }
        }

        // 二阶段（血量 ≤ 50%）：直线地面留下 3 秒灼烧余烬带。
        if (this.isEnraged()) {
            long now = this.level().getGameTime();
            this.emberZones.add(new EmberZone(this.lockedOriginX, this.lockedOriginY, this.lockedOriginZ,
                    this.lockedYaw, now + EMBER_DURATION_TICKS, now));
        }

        // 直斩粒子
        if (this.level() instanceof ServerLevel serverLevel) {
            Vec3 base = origin.add(0.0D, 0.3D, 0.0D);
            for (int i = 1; i <= 12; i++) {
                Vec3 p = base.add(dir.scale(i * 0.75D));
                serverLevel.sendParticles(ParticleTypes.FLAME, p.x, p.y, p.z, 4, 0.35D, 0.1D, 0.35D, 0.02D);
                serverLevel.sendParticles(ParticleTypes.LAVA, p.x, p.y, p.z, 1, 0.2D, 0.1D, 0.2D, 0.0D);
            }
        }

        this.heatTracker.consumeOnStrike();
        this.syncHeatStacksToClient();
    }

    /** 二阶段灼烧余烬带：每秒（每 10 tick）对踩入者造成灼烧伤害并冒熔岩粒子。 */
    private void tickEmberZones() {
        if (this.emberZones.isEmpty()) {
            return;
        }
        long now = this.level().getGameTime();
        Iterator<EmberZone> iterator = this.emberZones.iterator();
        while (iterator.hasNext()) {
            EmberZone zone = iterator.next();
            if (now > zone.expireTick) {
                iterator.remove();
                continue;
            }
            if (now < zone.nextDamageTick) {
                continue;
            }
            zone.nextDamageTick = now + EMBER_INTERVAL_TICKS;

            Vec3 origin = new Vec3(zone.x, zone.y, zone.z);
            Vec3 dir = Vec3.directionFromRotation(0.0F, zone.yaw);
            float damage = 3.0F + (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * 0.15F;
            for (LivingEntity entity : this.lineTargets(origin, dir, CLEAVE_LENGTH, CLEAVE_WIDTH)) {
                if (entity.hurt(this.damageSources().inFire(), damage)) {
                    entity.setSecondsOnFire(2);
                }
            }

            if (this.level() instanceof ServerLevel serverLevel) {
                Vec3 base = origin.add(0.0D, 0.1D, 0.0D);
                for (double d = 0.8D; d <= CLEAVE_LENGTH; d += 1.1D) {
                    Vec3 p = base.add(dir.scale(d));
                    serverLevel.sendParticles(ParticleTypes.LAVA, p.x, p.y, p.z, 2, 0.6D, 0.05D, 0.6D, 0.02D);
                    serverLevel.sendParticles(ParticleTypes.FLAME, p.x, p.y + 0.1D, p.z, 3, 0.5D, 0.05D, 0.5D, 0.01D);
                }
            }
        }
    }

    private boolean isEnraged() {
        return this.getPhase() >= 2 || this.getHealth() <= this.getMaxHealth() * 0.5F;
    }

    @Override
    protected void onPhaseChanged(int previousPhase, int newPhase) {
        super.onPhaseChanged(previousPhase, newPhase);
        if (newPhase >= 2) {
            // 转二阶段：熔炉轰鸣 + 狂暴咆哮。
            this.playSound(SoundEvents.WITHER_SPAWN, 0.8F, 0.7F);
            this.playSound(SoundEvents.RAVAGER_ROAR, 0.9F, 0.7F);
        }
    }

    // ------------------------------------------------------------------
    // 命中 / 目标筛选
    // ------------------------------------------------------------------

    private void meleeHit(LivingEntity target, float damage) {
        DamageSource source = this.damageSources().mobAttack(this);
        boolean blocking = target.isDamageSourceBlocked(source);
        boolean hurt = target.hurt(source, damage);
        if (!hurt && !blocking && target instanceof ServerPlayer player && player.isAlive()
                && !this.parriedThisTick(player)) {
            this.heatTracker.recordDodge(player);
        }
    }

    private boolean parriedThisTick(ServerPlayer player) {
        Long tick = this.lastPerfectParryTick.get(player.getUUID());
        return tick != null && tick == this.level().getGameTime();
    }

    /** 直线判定：以 origin 为起点、dir 为单位方向、length 长、width 宽的矩形。 */
    private List<LivingEntity> lineTargets(Vec3 origin, Vec3 dir, float length, float width) {
        List<LivingEntity> result = new ArrayList<>();
        double halfWidth = width * 0.5D;
        AABB box = new AABB(
                origin.x - length - 1.0D, origin.y - 3.5D, origin.z - length - 1.0D,
                origin.x + length + 1.0D, origin.y + 4.5D, origin.z + length + 1.0D);
        for (LivingEntity entity : this.level().getEntitiesOfClass(LivingEntity.class, box, e -> this.canHit(e))) {
            double dx = entity.getX() - origin.x;
            double dz = entity.getZ() - origin.z;
            double along = dx * dir.x + dz * dir.z;
            double perpendicular = Math.abs(dx * dir.z - dz * dir.x);
            if (along < -0.25D || along > length || perpendicular > halfWidth) {
                continue;
            }
            if (Math.abs(entity.getY() - origin.y) > 3.5D) {
                continue;
            }
            result.add(entity);
        }
        return result;
    }

    private boolean canHit(LivingEntity entity) {
        if (entity == null || entity == this || !entity.isAlive()) {
            return false;
        }
        if (entity instanceof AbstractSinBossEntity) {
            return false;
        }
        if (entity instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 招架回调
    // ------------------------------------------------------------------

    @Override
    protected void onCombatReset() {
        this.pendingMagmaCircles.clear();
        this.emberZones.clear();
        this.heatTracker.clear();
        this.lastPerfectParryTick.clear();
        this.attackCooldown = INITIAL_COOLDOWN_TICKS;
        this.skillCooldown = 80;
        this.comboFollowupPending = false;
        this.pendingRecoveryTicks = 0;
        this.wasStaggered = false;
        this.syncHeatStacksToClient();
    }

    @Override
    public void onParriedByPlayer(ServerPlayer player, ParryType type) {
        if (player == null || type == null || this.level().isClientSide) {
            return;
        }
        if (type == ParryType.NORMAL_BLOCK) {
            // 普通举盾：记入 4 秒窗口，满足条件时叠【炉心升温】。
            this.heatTracker.recordNormalBlock(player);
            this.syncHeatStacksToClient();
            return;
        }

        // 完美格挡 / 居合招架：震散 1 层炉心升温并削 15% 架势。
        this.heatTracker.onPerfectParry();
        this.lastPerfectParryTick.put(player.getUUID(), this.level().getGameTime());
        this.damagePosture(MAX_POSTURE * 0.15F);

        // 锻造师玩家额外迸发金红火花，并多削 5% 架势。
        if (ProfessionData.has(player, Profession.FORGESMITH)) {
            this.damagePosture(MAX_POSTURE * 0.05F);
            this.spawnForgeSparks(player);
        }
        this.syncHeatStacksToClient();
    }

    private void spawnForgeSparks(ServerPlayer player) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        serverLevel.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 1.0D, player.getZ(),
                28, 0.6D, 0.8D, 0.6D, 0.08D);
        serverLevel.sendParticles(ParticleTypes.LAVA, player.getX(), player.getY() + 1.0D, player.getZ(),
                14, 0.5D, 0.6D, 0.5D, 0.05D);
    }

    // ------------------------------------------------------------------
    // 首杀掉落
    // ------------------------------------------------------------------

    @Override
    protected void dropCustomDeathLoot(DamageSource source, int looting, boolean recentlyHit) {
        super.dropCustomDeathLoot(source, looting, recentlyHit);
        this.dropLootItem(new ItemStack(com.example.isekai_life.registry.ModItems.SKILL_POINT_SCROLL.get()));
        this.dropLootItem(new ItemStack(SinItems.WRATH_HEART_EMBER.get()));
    }

    private void dropLootItem(ItemStack stack) {
        if (this.level().isClientSide || stack.isEmpty()) {
            return;
        }
        ItemEntity item = new ItemEntity(this.level(), this.getX(), this.getY() + 0.8D, this.getZ(), stack);
        item.setDefaultPickUpDelay();
        this.level().addFreshEntity(item);
    }

    // ------------------------------------------------------------------
    // 内部数据
    // ------------------------------------------------------------------

    /** 一个熔岩圆形预警圈的中心（y 为地面高度）。 */
    private static final class MagmaCircle {
        final double x;
        final double y;
        final double z;

        MagmaCircle(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    /** 二阶段直线灼烧余烬带。 */
    private static final class EmberZone {
        final double x;
        final double y;
        final double z;
        final float yaw;
        final long expireTick;
        long nextDamageTick;

        EmberZone(double x, double y, double z, float yaw, long expireTick, long nextDamageTick) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.expireTick = expireTick;
            this.nextDamageTick = nextDamageTick;
        }
    }
}
