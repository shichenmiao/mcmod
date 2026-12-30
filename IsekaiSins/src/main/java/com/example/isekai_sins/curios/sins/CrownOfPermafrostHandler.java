package com.example.isekai_sins.curios.sins;

import com.example.isekai_life.curios.sins.CuriosLookup;

import com.example.isekai_sins.IsekaiSins;

import com.example.isekai_life.curios.GlobalDamagePipelineHandler;
import com.example.isekai_sins.registry.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID)
public final class CrownOfPermafrostHandler {
    private static final String FIELD="isekai:frost_field", CD="isekai:frost_cd", PARRY="isekai:ice_parry";
    private record Frozen(long until,Vec3 velocity) {}
    private static final Map<Entity,Frozen> frozen=new IdentityHashMap<>();
    public static boolean wearing(ServerPlayer p) { return CuriosLookup.isWearing(p,SinItems.CROWN_OF_PERMAFROST.get()); }
    public static void activate(ServerPlayer p) {
        long now=p.level().getGameTime();
        if (!wearing(p) || p.getPersistentData().getLong(CD)>now) return;
        p.getPersistentData().putLong(CD,now+600);
        begin(p);
    }
    public static void triggerCatFate(ServerPlayer p) {
        NineLivesCatTailHandler.protect(p,100);
        begin(p);
    }
    private static void begin(ServerPlayer p) {
        p.getPersistentData().putLong(FIELD,p.level().getGameTime()+100);
        field(p,100);
    }
    public static void parry(ServerPlayer p) {
        if (wearing(p)) p.getPersistentData().putLong(PARRY,p.level().getGameTime()+40);
    }
    @SubscribeEvent public static void counter(LivingHurtEvent e) {
        if (e.getSource().getDirectEntity() instanceof ServerPlayer p && !e.getSource().is(SinCombat.SPIRIT)
                && p.getPersistentData().getLong(PARRY)>p.level().getGameTime() && wearing(p)) {
            p.getPersistentData().remove(PARRY);
            e.setAmount(e.getAmount()*1.5f);
        }
    }
    private static void field(ServerPlayer p,long left) {
        var l=p.serverLevel();
        long now=l.getGameTime();
        l.sendParticles(ParticleTypes.SNOWFLAKE,p.getX(),p.getY()+1,p.getZ(),24,4,.8,4,.03);
        for (var e:l.getEntities(p,p.getBoundingBox().inflate(8))) {
            if (e.distanceToSqr(p)>64) continue;
            boolean boss=false;
            if (e instanceof Projectile shot) {
                if (shot.getOwner() instanceof LivingEntity owner && SinCombat.ally(p,owner)) continue;
            } else if (e instanceof LivingEntity t && SinCombat.enemy(p,t)) {
                boss=GlobalDamagePipelineHandler.boss(t);
                if (left<=0) {
                    SinCombat.posture(t,Math.max(0,SinCombat.posture(t)*.25f));
                    l.sendParticles(ParticleTypes.CRIT,t.getX(),t.getY()+1,t.getZ(),18,.5,.5,.5,.2);
                    continue;
                }
                if (boss && left<=72) continue;
            } else continue;
            if (left<=0) continue;
            if (e instanceof Projectile && (!frozen.containsKey(e) || left%10==0))
                com.example.isekai_sins.network.SinNetworkHandler.CHANNEL.send(
                    net.minecraftforge.network.PacketDistributor.TRACKING_ENTITY.with(()->e),
                    new com.example.isekai_sins.network.FrozenShotPacket(e.getId(),now+left,e.getX(),e.getY(),e.getZ()));
            if (frozen.containsKey(e)) continue;
            frozen.put(e,new Frozen(now+(boss?left-72:left),e.getDeltaMovement()));
            e.setDeltaMovement(Vec3.ZERO);
            e.hurtMarked=true;
        }
    }
    @SubscribeEvent public static void stop(LivingEvent.LivingTickEvent e) {
        if (!e.getEntity().level().isClientSide && frozen.containsKey(e.getEntity())) { e.getEntity().setDeltaMovement(Vec3.ZERO); e.setCanceled(true); }
    }
    public static boolean held(Entity e) { return e instanceof Projectile && frozen.containsKey(e); }
    private static void thaw(Entity e,Frozen state) {
        e.setDeltaMovement(state.velocity);
        e.hurtMarked=true;
    }
    @SubscribeEvent public static void leave(EntityLeaveLevelEvent e) {
        if (e.getLevel().isClientSide) return;
        var f=frozen.remove(e.getEntity());
        if (f!=null) thaw(e.getEntity(),f);
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if (e.phase!=TickEvent.Phase.START) return;
        frozen.entrySet().removeIf(entry->{
            var t=entry.getKey();
            if (t.isRemoved() || t.level().getGameTime()>=entry.getValue().until) {
                thaw(t,entry.getValue());
                return true;
            }
            t.setDeltaMovement(Vec3.ZERO);
            return false;
        });
        for (var p:e.getServer().getPlayerList().getPlayers()) {
            long now=p.level().getGameTime();
            long left=p.getPersistentData().getLong(FIELD)-now;
            if ((left<0 && now%4!=0) || !wearing(p) || !p.isAlive() || p.isSpectator()) continue;
            if (left>=0 && left%2==0) field(p,left);
            if (now%4!=0 || p.isShiftKeyDown() || !p.mayBuild()) continue;
            var l=p.serverLevel();
            var feet=p.blockPosition().below();
            for (var pos:BlockPos.betweenClosed(feet.offset(-1,0,-1),feet.offset(1,0,1))) {
                var s=l.getBlockState(pos);
                if (!l.isEmptyBlock(pos.above()) || !(s.getBlock() instanceof LiquidBlock) || !s.getFluidState().isSource()
                        || !l.mayInteract(p,pos)) continue;
                Block b=s.is(Blocks.WATER)?Blocks.FROSTED_ICE:s.is(Blocks.LAVA)?SinBlocks.LAVA_CRUST.get():null;
                if (b!=null && !net.minecraftforge.event.ForgeEventFactory.onBlockPlace(p,
                        net.minecraftforge.common.util.BlockSnapshot.create(l.dimension(),l,pos.immutable()),net.minecraft.core.Direction.UP)) {
                    l.setBlockAndUpdate(pos,b.defaultBlockState());
                    l.scheduleTick(pos.immutable(),b,55);
                }
            }
        }
    }
}
