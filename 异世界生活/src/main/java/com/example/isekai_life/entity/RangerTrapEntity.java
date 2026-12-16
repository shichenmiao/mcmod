package com.example.isekai_life.entity;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.NetworkHooks;
import com.example.isekai_life.skill.RangerTrapType;

/** Visual proxy only. The handler remains the sole authority for damage and lifetime. */
public final class RangerTrapEntity extends Entity {
    private static final EntityDataAccessor<Integer> TYPE=SynchedEntityData.defineId(RangerTrapEntity.class,EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> OWNER=SynchedEntityData.defineId(RangerTrapEntity.class,EntityDataSerializers.OPTIONAL_UUID);
    public RangerTrapEntity(EntityType<? extends RangerTrapEntity> type,Level level) { super(type,level); noPhysics=true; }
    protected void defineSynchedData() { entityData.define(TYPE,0); entityData.define(OWNER,Optional.empty()); }
    public void configure(UUID owner,RangerTrapType type) { entityData.set(OWNER,Optional.of(owner)); entityData.set(TYPE,type.ordinal()); }
    public RangerTrapType trapType() { return RangerTrapType.values()[Math.floorMod(entityData.get(TYPE),RangerTrapType.values().length)]; }
    public boolean friendly(net.minecraft.world.entity.player.Player viewer) {
        var id=entityData.get(OWNER).orElse(null);
        if(viewer==null || id==null) return false;
        var owner=level().getPlayerByUUID(id);
        return id.equals(viewer.getUUID()) || owner!=null && owner.isAlliedTo(viewer);
    }
    public boolean isPushable() { return false; }
    public boolean isPickable() { return false; }
    protected void readAdditionalSaveData(CompoundTag t) {}
    protected void addAdditionalSaveData(CompoundTag t) {}
    public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
}
