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

/** Server-authoritative homing hit. The cast packet owns all client visuals. */
public class ThrownDagger extends Entity {

    /** 同步给客户端的「外观」：投掷时手里那把匕首。 */
    private static final EntityDataAccessor<ItemStack> DATA_ITEM =
            SynchedEntityData.defineId(ThrownDagger.class, EntityDataSerializers.ITEM_STACK);

    public static final double SPEED_PER_TICK = 0.55D;

    /** 距离目标多近算命中（格）。给一点余量，避免「贴着目标绕圈」。 */
    public static final double HIT_DISTANCE = 0.9D;

    /** 最长存活（tick）：目标消失/被别的伤害打死时飞刀会提前 discard，这是兜底（断言也读它）。 */
    public static final int MAX_LIFE_TICKS = 20;

    /** 投掷者（取伤害来源用；存档里存 UUID，重进世界后仍能算成玩家伤害）。 */
    private UUID ownerUuid;

    public static final int HOVER_TICKS = 4;
    private int hoverTicks = HOVER_TICKS;
    private int age;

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
        if (++age > MAX_LIFE_TICKS) {
            this.discard();
            return;
        }
        LivingEntity target = this.resolveTarget();
        if (target == null) {
            this.discard();   // 目标没了：这把刀不再有意义（伤害也就不用结算）
            return;
        }
        if (hoverTicks > 0) {
            --hoverTicks;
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
        hoverTicks = tag.getInt("Hover");
        age = tag.getInt("Age");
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
        tag.putInt("Hover", hoverTicks);
        tag.putInt("Age", age);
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
