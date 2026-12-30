package com.example.isekai_sins.entity;

import com.example.isekai_sins.IsekaiSins;

import com.example.isekai_sins.curios.sins.*;
import com.example.isekai_sins.registry.SinEntities;
import java.util.*;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID,bus=Mod.EventBusSubscriber.Bus.MOD)
public class MirageDecoyEntity extends PathfinderMob {
    private static final EntityDataAccessor<Optional<UUID>> OWNER=SynchedEntityData.defineId(MirageDecoyEntity.class,EntityDataSerializers.OPTIONAL_UUID);
    private int execution;
    private float damage;
    public MirageDecoyEntity(EntityType<? extends PathfinderMob> type,Level l) { super(type,l); }
    @Override protected void defineSynchedData() { super.defineSynchedData(); entityData.define(OWNER,Optional.empty()); }
    public UUID owner() { return entityData.get(OWNER).orElse(null); }
    @SubscribeEvent public static void attributes(EntityAttributeCreationEvent e) {
        e.put(SinEntities.MIRAGE.get(),Mob.createMobAttributes().add(Attributes.MAX_HEALTH,12)
                .add(Attributes.MOVEMENT_SPEED,.32).add(Attributes.FOLLOW_RANGE,16).build());
    }
    public static void spawn(ServerPlayer p,int execution) {
        var decoy=new MirageDecoyEntity(SinEntities.MIRAGE.get(),p.level());
        decoy.entityData.set(OWNER,Optional.of(p.getUUID()));
        decoy.execution=execution;
        decoy.damage=(float)p.getAttributeValue(Attributes.ATTACK_DAMAGE);
        decoy.moveTo(p.getX()+(execution==0?0:Math.cos(execution*2)),p.getY(),p.getZ()+(execution==0?0:Math.sin(execution*2)),p.getYRot(),0);
        p.level().addFreshEntity(decoy);
    }
    @Override public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (tickCount>=120 || owner()==null || !(level().getPlayerByUUID(owner()) instanceof ServerPlayer p) || !p.isAlive()) {
            discard(); return;
        }
        if (tickCount%5!=1) return;
        var mobs=level().getEntitiesOfClass(Mob.class,getBoundingBox().inflate(12),m->m.isAlive() && SinCombat.enemy(p,m));
        if (mobs.isEmpty()) return;
        mobs.sort(Comparator.comparingDouble(m->distanceToSqr(m)));
        for (var m:mobs) if (distanceToSqr(m)<64) m.setTarget(this);
        var target=mobs.get(Math.max(0,execution-1)%mobs.size());
        getLookControl().setLookAt(target,60,60);
        getNavigation().moveTo(target,1.25);
        if (tickCount%20==1 && (execution>0 && tickCount==1 || distanceToSqr(target)<=6 && hasLineOfSight(target))) {
            swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            BewitchingVenomHandler.burst(p,target,damage);
        }
    }
}
