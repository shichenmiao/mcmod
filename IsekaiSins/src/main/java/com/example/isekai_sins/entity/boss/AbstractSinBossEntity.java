package com.example.isekai_sins.entity.boss;

import com.example.isekai_sins.IsekaiSins;
import com.example.isekai_sins.SinConfig;
import com.example.isekai_sins.compat.BossCombatModeBridge;
import com.example.isekai_sins.entity.boss.ai.BossActionStateMachine;
import com.example.isekai_sins.entity.boss.ai.BossCombatHookRegistry;
import com.example.isekai_sins.entity.boss.ai.BossPhaseController;
import com.example.isekai_sins.network.SinNetworkHandler;
import com.example.isekai_sins.network.boss.BossTelegraphZonePacket;
import com.example.isekai_sins.network.boss.SyncBossStateMachinePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;

/**
 * 大罪 Boss 服务端底座：血条、阶段控制、动作状态机、架势条、防秒杀伤害钳制与地形保护。
 *
 * <h2>架势条（Posture）</h2>
 * {@link #DATA_POSTURE} 以 Float 同步到客户端，初始 {@link #MAX_POSTURE} (100)。{@link #damagePosture(float)}
 * 归零后进入 {@link BossActionStateMachine.BossState#STAGGERED}，持续 {@link #STAGGER_TICKS} (90 tick)；
 * 期间承伤 ×{@link #STAGGER_DAMAGE_MULTIPLIER}，结束后架势回满 100。
 *
 * <h2>防秒杀伤害钳制</h2>
 * {@link #hurt(DamageSource, float)} 对单次超过最大生命 12% 的伤害按
 * {@code cap + (amount - cap) * 0.25} 平滑衰减，避免高额单次爆发直接跳过阶段。
 *
 * <h2>子类扩展点</h2>
 * <ul>
 *   <li>构造时传入自定义阶段阈值：{@code super(type, level, new float[]{0.7f, 0.35f})}</li>
 *   <li>{@link #onPhaseChanged(int, int)}：转阶段演出</li>
 *   <li>{@link #onParriedByPlayer(ServerPlayer, BossCombatHookRegistry.ParryType)}：自定义招架反馈</li>
 *   <li>{@link #getSpecialProgress()} / {@link #getVisualVariant()}：同步包里的扩展字段</li>
 * </ul>
 */
public abstract class AbstractSinBossEntity extends Monster implements GeoEntity {

    /** 架势条上限。 */
    public static final float MAX_POSTURE = 100.0F;

    /** 失衡硬直时长：4.5 秒。 */
    public static final int STAGGER_TICKS = 90;

    /** 失衡期间承伤倍率：+35%。 */
    public static final float STAGGER_DAMAGE_MULTIPLIER = 1.35F;

    /** 单次伤害上限占最大生命的比例。 */
    public static final float SINGLE_HIT_DAMAGE_CAP_RATIO = 0.12F;

    /** 超出上限部分的衰减系数。 */
    public static final float SINGLE_HIT_OVERFLOW_DECAY = 0.25F;

    /** 完美格挡默认削掉的架势比例。 */
    public static final float PERFECT_PARRY_POSTURE_DAMAGE_RATIO = 0.12F;

    /** 状态下发的距离半径（格）。 */
    private static final double STATE_SYNC_RANGE = 128.0D;

    /** 非玩家伤害诊断日志（限频），用于快速定位整合包环境/第三方 Mod 意外扣血。 */
    private static final org.slf4j.Logger BOSS_HURT_LOGGER =
            org.slf4j.LoggerFactory.getLogger("isekai_sins/sin_boss_hurt");

    /** 脱战重置阈值：连续 300 tick（15 秒）没有存活目标。 */
    private static final int OUT_OF_COMBAT_RESET_TICKS = 300;

    /** 架势条：0.0F ~ 100.0F，初始 100。 */
    public static final EntityDataAccessor<Float> DATA_POSTURE =
            SynchedEntityData.defineId(AbstractSinBossEntity.class, EntityDataSerializers.FLOAT);

    /** 客户端动画状态名："idle" / "walk" / "stagger" 或当前 actionId。 */
    public static final EntityDataAccessor<String> DATA_ANIM_STATE =
            SynchedEntityData.defineId(AbstractSinBossEntity.class, EntityDataSerializers.STRING);

    /** 不可破坏方块标签：#isekai_life:boss_indestructible。 */
    public static final TagKey<Block> BOSS_INDESTRUCTIBLE =
            TagKey.create(Registries.BLOCK, new ResourceLocation(IsekaiSins.MOD_ID, "boss_indestructible"));

    protected final ServerBossEvent bossEvent;
    protected final BossPhaseController phaseController;
    protected final BossActionStateMachine stateMachine;

    /** GeckoLib 动画实例缓存（大罪 Boss 通用渲染底座）。 */
    private final software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache geoCache =
            software.bernie.geckolib.util.GeckoLibUtil.createInstanceCache(this);

    /** 开场运镜只触发一次。 */
    private boolean introTriggered;

    /** 连续无存活目标的 tick 数（脱战计时，无需持久化）。 */
    private int outOfCombatTicks = 0;

    /** 上次打印非玩家伤害诊断日志的 gameTime。 */
    private long lastNonPlayerHurtLogTick = -100L;

    protected AbstractSinBossEntity(EntityType<? extends AbstractSinBossEntity> type, Level level) {
        this(type, level, new float[]{0.5F});
    }

    /**
     * @param phaseThresholds 自定义血量阈值（0.0~1.0），例如 {@code new float[]{0.7F, 0.35F}}
     */
    protected AbstractSinBossEntity(EntityType<? extends AbstractSinBossEntity> type, Level level,
                                    float... phaseThresholds) {
        super(type, level);
        this.phaseController = new BossPhaseController(phaseThresholds);
        this.stateMachine = new BossActionStateMachine();
        this.bossEvent = new ServerBossEvent(this.getDisplayName(),
                BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.PROGRESS);
        this.bossEvent.setDarkenScreen(false);
        this.bossEvent.setPlayBossMusic(false);
        this.setPersistenceRequired();
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        this.entityData.define(DATA_POSTURE, MAX_POSTURE);
        this.entityData.define(DATA_ANIM_STATE, "idle");
    }

    // ==================================================================
    // 查询
    // ==================================================================

    public float getPosture() {
        return this.entityData.get(DATA_POSTURE);
    }

    /** 当前同步到客户端的 GeckoLib 动画状态名。 */
    public String getAnimState() {
        return this.entityData.get(DATA_ANIM_STATE);
    }

    /**
     * 根据服务端动作状态机计算并同步动画状态名；仅在与当前值不同时写入，
     * 让客户端 GeckoLib 通过 SynchedEntityData 及时拿到最新状态。
     */
    protected void updateSyncedAnimState() {
        BossActionStateMachine.BossState state = this.stateMachine.getState();
        String actionId = this.stateMachine.getActionId();
        String next;
        if (state == BossActionStateMachine.BossState.STAGGERED) {
            next = "stagger";
        } else if ((state == BossActionStateMachine.BossState.TELEGRAPH_WINDUP
                || state == BossActionStateMachine.BossState.ACTIVE_STRIKE
                || state == BossActionStateMachine.BossState.RECOVERY)
                && actionId != null && !actionId.isEmpty()) {
            next = actionId;
        } else {
            next = "idle";
        }
        if (!next.equals(this.getAnimState())) {
            this.entityData.set(DATA_ANIM_STATE, next);
        }
    }

    public int getPhase() {
        return this.phaseController.getPhase();
    }

    public BossPhaseController.HyperArmorLevel getHyperArmorLevel() {
        return this.phaseController.getHyperArmorLevel();
    }

    public BossPhaseController getPhaseController() {
        return this.phaseController;
    }

    public BossActionStateMachine getStateMachine() {
        return this.stateMachine;
    }

    public ServerBossEvent getBossEvent() {
        return this.bossEvent;
    }

    /** 同步包里的扩展进度字段，子类按需覆写。 */
    public float getSpecialProgress() {
        return 0.0F;
    }

    /** 同步包里的视觉变体字段，子类按需覆写。 */
    public int getVisualVariant() {
        return 0;
    }

    // ==================================================================
    // GeckoLib 渲染底座
    // ==================================================================

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 3, this::handleGeoAnimation));
    }

    private PlayState handleGeoAnimation(AnimationState<AbstractSinBossEntity> state) {
        String anim = this.getAnimState();
        if ("stagger".equals(anim)) {
            return state.setAndContinue(RawAnimation.begin().thenPlayAndHold("stagger"));
        }
        if (anim != null && !anim.isEmpty() && !"idle".equals(anim)) {
            return state.setAndContinue(RawAnimation.begin().thenPlay(anim));
        }
        if (state.isMoving()) {
            return state.setAndContinue(RawAnimation.begin().thenLoop("walk"));
        }
        return state.setAndContinue(RawAnimation.begin().thenLoop("idle"));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return this.geoCache;
    }

    // ==================================================================
    // 通用工具（供所有大罪 Boss 复用）
    // ==================================================================

    /** 在指定范围内查找最近的存活玩家，忽略创造 / 旁观 / 死亡玩家；找不到返回 null。 */
    protected ServerPlayer findNearestPlayer(double range) {
        if (!(this.level() instanceof ServerLevel serverLevel) || range < 0.0D) {
            return null;
        }
        ServerPlayer best = null;
        double bestDistanceSqr = range * range;
        for (ServerPlayer player : serverLevel.players()) {
            if (player == null || !player.isAlive() || player.isDeadOrDying()
                    || player.isCreative() || player.isSpectator()) {
                continue;
            }
            double distanceSqr = player.distanceToSqr(this);
            if (distanceSqr <= bestDistanceSqr) {
                bestDistanceSqr = distanceSqr;
                best = player;
            }
        }
        return best;
    }

    /** 将实体朝向（yRot / yHeadRot / yBodyRot）同步到目标的水平方向。 */
    protected void faceTarget(LivingEntity target) {
        if (target == null) {
            return;
        }
        double dx = target.getX() - this.getX();
        double dz = target.getZ() - this.getZ();
        if (dx * dx + dz * dz < 1.0E-4D) {
            return;
        }
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0D);
        this.setYRot(yaw);
        this.yHeadRot = yaw;
        this.yBodyRot = yaw;
    }

    /** 向 syncRange 内的玩家广播一条 Boss 攻击预警区域包；异常时跳过，不打断实体 tick。 */
    protected void broadcastTelegraph(int kind, double x, double y, double z, float yaw,
                                      float width, float length, int durationTicks, int argbColor,
                                      double syncRange) {
        if (!(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        BossTelegraphZonePacket packet = new BossTelegraphZonePacket(
                kind, x, y, z, yaw, width, length, durationTicks, argbColor);
        double range = Math.max(0.0D, syncRange);
        double rangeSquared = range * range;
        for (ServerPlayer player : serverLevel.players()) {
            if (player == null || player.distanceToSqr(x, y, z) > rangeSquared) {
                continue;
            }
            try {
                SinNetworkHandler.sendToPlayer(player, packet);
            } catch (Throwable ignored) {
                // 网络通道尚未就绪（极早初始化 / 关服瞬间）：跳过本次广播，不让发包失败打断实体 tick
            }
        }
    }

    // ==================================================================
    // 脱战重置
    // ==================================================================

    /** 是否处于需要脱战重置的非初始状态。 */
    private boolean needsCombatReset() {
        return this.getHealth() < this.getMaxHealth()
                || this.getPhase() > 1
                || this.getPosture() < MAX_POSTURE
                || this.introTriggered;
    }

    /** 长时间无存活目标后恢复初始战斗状态，并通知子类清理自身缓存。 */
    private void resetCombatState() {
        this.setHealth(this.getMaxHealth());
        this.phaseController.reset();
        this.entityData.set(DATA_POSTURE, MAX_POSTURE);
        this.stateMachine.forceInterrupt(BossActionStateMachine.BossState.IDLE, "", 0);
        this.introTriggered = false;
        this.outOfCombatTicks = 0;
        this.getNavigation().stop();
        this.bossEvent.setProgress(Mth.clamp(
                this.getHealth() / Math.max(1.0F, this.getMaxHealth()), 0.0F, 1.0F));
        this.onCombatReset();
        this.syncStateToTracking();
    }

    /** 子类覆写：脱战重置时清理自身招式缓存 / 冷却等。 */
    protected void onCombatReset() {
    }

    // ==================================================================
    // 架势条 / 失衡
    // ==================================================================

    /**
     * 削减架势。归零后进入 90 tick 的失衡硬直。
     *
     * @return 本次削减是否导致进入失衡
     */
    public boolean damagePosture(float amount) {
        if (this.level().isClientSide || amount <= 0.0F || this.isDeadOrDying()) {
            return false;
        }
        if (this.stateMachine.is(BossActionStateMachine.BossState.STAGGERED)
                || this.stateMachine.is(BossActionStateMachine.BossState.EXECUTION_LOCK)) {
            return false;
        }
        float nextPosture = Math.max(0.0F, this.getPosture() - amount);
        this.entityData.set(DATA_POSTURE, nextPosture);
        if (nextPosture <= 0.0F) {
            this.enterStagger();
            return true;
        }
        this.syncStateToTracking();
        return false;
    }

    protected void enterStagger() {
        this.entityData.set(DATA_POSTURE, 0.0F);
        this.stateMachine.forceInterrupt(
                BossActionStateMachine.BossState.STAGGERED, "posture_break", STAGGER_TICKS);
        this.getNavigation().stop();
        this.setDeltaMovement(Vec3.ZERO);
        if (!this.level().isClientSide) {
            this.playSound(SoundEvents.ANVIL_LAND, 1.2F, 0.75F);
            this.playSound(SoundEvents.SHIELD_BREAK, 1.2F, 0.75F);
        }
        this.syncStateToTracking();
    }

    // ==================================================================
    // 受击：防秒杀钳制 / 转阶段无敌 / 失衡承伤
    // ==================================================================

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source == null || this.isDeadOrDying()) {
            return false;
        }
        // 环境自损过滤：大体型 Boss 免疫窒息/溺水/仙人掌/甜浆果/岩浆块/冰冻/实体挤压/普通摔落，且绝不误伤自身。
        if (source.getEntity() == this
                || source.is(DamageTypes.IN_WALL)
                || source.is(DamageTypes.DROWN)
                || source.is(DamageTypes.CACTUS)
                || source.is(DamageTypes.SWEET_BERRY_BUSH)
                || source.is(DamageTypes.HOT_FLOOR)
                || source.is(DamageTypes.FREEZE)
                || source.is(DamageTypes.CRAMMING)
                || source.is(DamageTypes.FALL)) {
            return false;
        }
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            if (this.phaseController.isTransitionInvulnerable()) {
                return false;
            }
            amount = this.clampSingleHitDamage(amount);
            if (this.stateMachine.is(BossActionStateMachine.BossState.STAGGERED)) {
                amount *= STAGGER_DAMAGE_MULTIPLIER;
            }
        }
        boolean result = super.hurt(source, amount);
        if (result && !this.level().isClientSide) {
            if (!(source.getEntity() instanceof ServerPlayer)) {
                long now = this.level().getGameTime();
                if (now - this.lastNonPlayerHurtLogTick >= 40L) {
                    this.lastNonPlayerHurtLogTick = now;
                    BOSS_HURT_LOGGER.info("[sin-boss-hurt] boss={} type={} amount={} attacker={} direct={} pos=({},{},{})",
                            this.getType().getDescriptionId(),
                            source.getMsgId(),
                            amount,
                            source.getEntity() == null ? "null" : source.getEntity().getType().getDescriptionId(),
                            source.getDirectEntity() == null ? "null" : source.getDirectEntity().getType().getDescriptionId(),
                            Math.round(this.getX()), Math.round(this.getY()), Math.round(this.getZ()));
                }
            }
            this.checkPhaseTransition();
        }
        return result;
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    /** 单次伤害超过最大生命 12% 的部分按 25% 计入。 */
    protected float clampSingleHitDamage(float amount) {
        if (amount <= 0.0F) {
            return amount;
        }
        float cap = this.getMaxHealth() * SINGLE_HIT_DAMAGE_CAP_RATIO;
        if (amount <= cap) {
            return amount;
        }
        return cap + (amount - cap) * SINGLE_HIT_OVERFLOW_DECAY;
    }

    protected void checkPhaseTransition() {
        if (this.level().isClientSide) {
            return;
        }
        float maxHealth = this.getMaxHealth();
        float ratio = maxHealth <= 0.0F ? 0.0F : this.getHealth() / maxHealth;
        int previousPhase = this.phaseController.getPhase();
        int newPhase = this.phaseController.update(ratio);
        if (newPhase > previousPhase) {
            this.onPhaseChanged(previousPhase, newPhase);
            this.syncStateToTracking();
        }
    }

    /** 子类覆写：转阶段时播放演出 / 切换技能池。 */
    protected void onPhaseChanged(int previousPhase, int newPhase) {
    }

    // ==================================================================
    // tick / 血条
    // ==================================================================

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;
        }
        this.phaseController.tick();
        this.bossEvent.setProgress(
                Mth.clamp(this.getHealth() / Math.max(1.0F, this.getMaxHealth()), 0.0F, 1.0F));

        // 脱战计时：连续 15 秒没有存活目标且状态非初始时，恢复满血 / 阶段 / 架势并打断当前动作。
        LivingEntity target = this.getTarget();
        if (target == null || !target.isAlive()) {
            this.outOfCombatTicks++;
            if (this.outOfCombatTicks >= OUT_OF_COMBAT_RESET_TICKS && this.needsCombatReset()) {
                this.resetCombatState();
            }
        } else {
            this.outOfCombatTicks = 0;
        }

        boolean finished = this.stateMachine.tick();
        if (finished && this.stateMachine.is(BossActionStateMachine.BossState.STAGGERED)) {
            this.entityData.set(DATA_POSTURE, MAX_POSTURE);
            this.stateMachine.transition(BossActionStateMachine.BossState.IDLE, "", 0);
            this.syncStateToTracking();
        }
        this.updateSyncedAnimState();
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        this.bossEvent.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        this.bossEvent.removePlayer(player);
    }

    // ==================================================================
    // 目标锁定 → 开场运镜
    // ==================================================================

    @Override
    public void setTarget(LivingEntity target) {
        LivingEntity previous = this.getTarget();
        super.setTarget(target);
        if (target != null && target != previous && !this.introTriggered
                && !this.level().isClientSide && target instanceof ServerPlayer player) {
            this.introTriggered = true;
            BossCombatModeBridge.triggerBossIntro(this, player);
        }
    }

    // ==================================================================
    // 格挡 / 招架回调
    // ==================================================================

    /**
     * 玩家格挡 / 招架了 Boss。默认完美格挡削掉 12% 架势；子类可覆写扩展。
     */
    public void onParriedByPlayer(ServerPlayer player, BossCombatHookRegistry.ParryType type) {
        if (player == null || type == null || this.level().isClientSide) {
            return;
        }
        if (type == BossCombatHookRegistry.ParryType.PERFECT_PARRY) {
            this.damagePosture(MAX_POSTURE * PERFECT_PARRY_POSTURE_DAMAGE_RATIO);
        }
    }

    // ==================================================================
    // 地形防破坏
    // ==================================================================

    /**
     * Boss 能否破坏该位置的方块。总开关关闭时恒为 false；基岩、末地传送门框与
     * {@code #isekai_life:boss_indestructible} 标签方块始终不可破坏。
     */
    protected boolean canBossBreakBlock(BlockPos pos) {
        if (pos == null) {
            return false;
        }
        if (!SinConfig.SPEC.isLoaded() || !SinConfig.ENABLE_BOSS_BLOCK_BREAKING.get()) {
            return false;
        }
        BlockState state = this.level().getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        if (state.is(Blocks.BEDROCK) || state.is(Blocks.END_PORTAL_FRAME)) {
            return false;
        }
        return !state.is(BOSS_INDESTRUCTIBLE);
    }

    // ==================================================================
    // 网络同步
    // ==================================================================

    /** 向附近玩家发送当前阶段 / 状态机 / 架势条状态。 */
    public void syncStateToTracking() {
        this.updateSyncedAnimState();
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        SyncBossStateMachinePacket packet = new SyncBossStateMachinePacket(
                this.getId(),
                this.phaseController.getPhase(),
                this.stateMachine.getState().name(),
                this.stateMachine.getActionId(),
                this.getPosture(),
                this.getSpecialProgress(),
                this.getVisualVariant());
        double rangeSquared = STATE_SYNC_RANGE * STATE_SYNC_RANGE;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(this) > rangeSquared) {
                continue;
            }
            try {
                SinNetworkHandler.sendToPlayer(player, packet);
            } catch (Throwable ignored) {
                // 网络通道尚未就绪（极早初始化 / 关服瞬间）：跳过本次同步，不让发包失败打断实体 tick
            }
        }
    }

    // ==================================================================
    // 存档
    // ==================================================================

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putFloat("BossPosture", this.getPosture());
        tag.putInt("BossPhase", this.phaseController.getPhase());
        tag.putBoolean("BossIntroTriggered", this.introTriggered);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("BossPosture")) {
            this.entityData.set(DATA_POSTURE,
                    Mth.clamp(tag.getFloat("BossPosture"), 0.0F, MAX_POSTURE));
        }
        if (tag.contains("BossPhase")) {
            this.phaseController.restorePhase(tag.getInt("BossPhase"));
        }
        this.introTriggered = tag.getBoolean("BossIntroTriggered");
    }
}
