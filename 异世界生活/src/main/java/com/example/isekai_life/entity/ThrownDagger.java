package com.example.isekai_life.entity;

import com.example.isekai_life.registry.ModEntities;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

import java.util.UUID;

/**
 * 「灾兆群袭」投出去的飞刀。
 *
 * <h2>它是什么，不是什么</h2>
 * <ul>
 *   <li><b>是</b>一段带飞行过程的伤害结算：从玩家眼睛位置出发，每 tick 朝目标推进
 *       {@value #SPEED_PER_TICK} 格，抵达（距离 ≤ {@value #HIT_DISTANCE}）时对目标结算一次
 *       {@code attack × 2} 的伤害，然后消失；</li>
 *   <li><b>不是</b>可被拾取/可被拦截的投射物：没有重力、没有碰撞盒推进（{@code noPhysics}）、
 *       不参与 PvP 伤害计算之外的任何系统。</li>
 * </ul>
 *
 * <h2>为什么伤害由飞刀结算，而不是投掷那一刻直接打</h2>
 * 用户口径是「每把飞刀造成伤害」——伤害跟着飞刀走，观感与数值一致（刀到 → 见血）。
 * 代价是有 1–4 tick 的延迟；5 格内按 1.35 格/tick 算，最远约 4 tick，肉眼几乎看不出来。
 *
 * <h2>外观</h2>
 * 渲染的是 {@link #getItem()}：投掷时把玩家主手的匕首 ItemStack 复制一份带上，
 * 客户端用物品模型画出来。所以「不同匕首 → 不同飞刀外观」是自动成立的，<b>不需要映射表</b>；
 * 匕首是别的模组的自定义模型时也一样跟着变。
 */
public class ThrownDagger extends Entity {

    /** 同步给客户端的「外观」：投掷时手里那把匕首。 */
    private static final EntityDataAccessor<ItemStack> DATA_ITEM =
            SynchedEntityData.defineId(ThrownDagger.class, EntityDataSerializers.ITEM_STACK);

    /**
     * 每 tick 推进的距离（格）。
     *
     * <p>0.5.17：1.35 → 0.55。原来的速度让 5 格内的刀 2–4 tick 就命中，服务端实体追踪器
     * 往往来不及把 spawn 包发出去就已经 destroy，客户端几乎看不到刀（真机反馈「没有动画」）。
     * 0.55 格/tick ≈ 11 格/秒：5 格约 9 tick（0.45 秒），近距离（瞬影杀 1.2 格）也有 3 tick，
     * 配合每 tick 的刀光尾迹能看清。</p>
     *
     * <p>⚠ public 是为了让 selfCheck 钉住「必须慢到看得见」——这个数如果被改回 1 以上，
     * 5 格内的刀会在 4 tick 内消失，客户端可能连 spawn 包都收不到。</p>
     */
    public static final double SPEED_PER_TICK = 0.55D;

    /** 距离目标多近算命中（格）。给一点余量，避免「贴着目标绕圈」。 */
    private static final double HIT_DISTANCE = 0.9D;

    /** 最长存活（tick）：目标消失/被别的伤害打死时飞刀会提前 discard，这是兜底（断言也读它）。 */
    public static final int MAX_LIFE_TICKS = 20;

    /** 投掷者（取伤害来源用；存档里存 UUID，重进世界后仍能算成玩家伤害）。 */
    private UUID ownerUuid;

    /** 目标实体 id（同维度内有效；跨维度时直接判失效）。 */
    private int targetEntityId = -1;

    /** 命中伤害（投掷瞬间按玩家攻击力算好，之后不再变化）。 */
    private float damage;

    public ThrownDagger(EntityType<? extends ThrownDagger> type, Level level) {
        super(type, level);
        // 飞刀不做方块碰撞：否则它会卡在墙角/栅栏上，玩家看到的伤害就「凭空没了」
        this.noPhysics = true;
    }

    public ThrownDagger(Level level) {
        this(ModEntities.THROWN_DAGGER.get(), level);
    }

    /**
     * 投掷初始化：定起点、定外观、定目标、定伤害。
     *
     * @param owner  投掷者（服务端玩家）
     * @param dagger 玩家主手匕首的副本（决定外观，随包同步给客户端）
     * @param target 这把刀要打谁
     * @param damage 命中时结算的伤害
     */
    public void throwFrom(ServerPlayer owner, ItemStack dagger, LivingEntity target, float damage) {
        this.ownerUuid = owner.getUUID();
        this.setItem(dagger.copy());
        this.targetEntityId = target.getId();
        this.damage = damage;
        // 从眼睛下方一点出手，避免飞刀从头顶开始飞
        this.setPos(owner.getX(), owner.getEyeY() - 0.25D, owner.getZ());
    }

    public void setItem(ItemStack stack) {
        this.entityData.set(DATA_ITEM, stack);
    }

    public ItemStack getItem() {
        return this.entityData.get(DATA_ITEM);
    }

    @Override
    protected void defineSynchedData() {
        this.entityData.define(DATA_ITEM, ItemStack.EMPTY);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide) {
            return;   // 客户端不模拟飞行：位置完全由服务端同步（避免两端各算一套出现抖动）
        }
        // 刀光尾迹：即使客户端因为任何原因没画出实体（渲染器没注册 / 同步晚到），
        // 也能看到「一道刀光划过去」——0.5.17 起飞刀必须看得见（真机反馈过「没有动画」）。
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CRIT,
                    this.getX(), this.getY(), this.getZ(), 2, 0.02D, 0.02D, 0.02D, 0.01D);
        }
        if (this.tickCount > MAX_LIFE_TICKS) {
            this.discard();
            return;
        }
        LivingEntity target = this.resolveTarget();
        if (target == null) {
            this.discard();   // 目标没了：这把刀不再有意义（伤害也就不用结算）
            return;
        }
        Vec3 aim = target.getBoundingBox().getCenter();
        Vec3 delta = aim.subtract(this.position());
        double distance = delta.length();
        if (distance <= HIT_DISTANCE) {
            this.strike(target);
            return;
        }
        Vec3 step = delta.normalize().scale(Math.min(SPEED_PER_TICK, distance));
        this.setPos(this.getX() + step.x, this.getY() + step.y, this.getZ() + step.z);
    }

    /** 命中：结算伤害 + 血粒子 + 一声刀响，然后消失。 */
    private void strike(LivingEntity target) {
        ServerPlayer owner = this.resolveOwner();
        DamageSource source = owner != null
                ? owner.damageSources().playerAttack(owner)
                : this.damageSources().thrown(this, this);
        target.hurt(source, this.damage);
        if (this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.CRIT,
                    this.getX(), this.getY(), this.getZ(), 14, 0.18D, 0.18D, 0.18D, 0.15D);
            serverLevel.playSound(null, this.blockPosition(),
                    net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_CRIT,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.8F, 1.5F);
        }
        this.discard();
    }

    private LivingEntity resolveTarget() {
        if (!(this.level() instanceof ServerLevel serverLevel) || this.targetEntityId < 0) {
            return null;
        }
        Entity entity = serverLevel.getEntity(this.targetEntityId);
        return entity instanceof LivingEntity living && living.isAlive() ? living : null;
    }

    private ServerPlayer resolveOwner() {
        if (this.ownerUuid == null || !(this.level() instanceof ServerLevel serverLevel)) {
            return null;
        }
        return serverLevel.getPlayerByUUID(this.ownerUuid) instanceof ServerPlayer player ? player : null;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("Item")) {
            this.setItem(ItemStack.of(tag.getCompound("Item")));
        }
        this.damage = tag.getFloat("Damage");
        this.targetEntityId = tag.getInt("TargetId");
        if (tag.hasUUID("Owner")) {
            this.ownerUuid = tag.getUUID("Owner");
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (!this.getItem().isEmpty()) {
            tag.put("Item", this.getItem().save(new CompoundTag()));
        }
        tag.putFloat("Damage", this.damage);
        tag.putInt("TargetId", this.targetEntityId);
        if (this.ownerUuid != null) {
            tag.putUUID("Owner", this.ownerUuid);
        }
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }

    /** 飞刀不参与任何「可被推动」的系统。 */
    @Override
    public boolean isPickable() {
        return false;
    }
}
