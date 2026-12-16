package com.example.isekai_life.entity;

import com.example.isekai_life.profession.MinerProspectingService;
import com.example.isekai_life.registry.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

public class DirectionalDynamiteEntity extends ThrowableItemProjectile {
    private Direction axis;
    private int fuse=30;
    public DirectionalDynamiteEntity(EntityType<? extends DirectionalDynamiteEntity> t,Level l){super(t,l);}
    protected Item getDefaultItem(){return ModItems.DIRECTIONAL_DYNAMITE.get();}
    public static boolean launch(ServerPlayer p,ItemStack stack,BlockPos pos,Direction face) {
        if (p.isSpectator() || p.getCooldowns().isOnCooldown(stack.getItem())) return false;
        var charge=new DirectionalDynamiteEntity(ModEntities.DYNAMITE.get(),p.level());
        charge.setOwner(p);
        if (pos!=null) charge.attach(new BlockHitResult(Vec3.atCenterOf(pos).relative(face,.51),face,pos,false));
        else {
            charge.setPos(p.getEyePosition());
            charge.shootFromRotation(p,p.getXRot(),p.getYRot(),0,1.1f,.5f);
        }
        if (!p.level().addFreshEntity(charge)) return false;
        p.getCooldowns().addCooldown(stack.getItem(),20);
        if (!p.isCreative()) stack.shrink(1);
        return true;
    }
    private void attach(BlockHitResult hit){
        axis=hit.getDirection().getOpposite();
        setPos(hit.getLocation().relative(hit.getDirection(),.05));
        setDeltaMovement(Vec3.ZERO);
        setNoGravity(true);
        hasImpulse=true;
    }
    protected void onHitBlock(BlockHitResult hit){if (axis==null) attach(hit);}
    public void tick(){
        if (axis==null) super.tick(); else baseTick();
        if (level().isClientSide) { level().addParticle(ParticleTypes.SMOKE,getX(),getY(),getZ(),0,.02,0); return; }
        if (axis!=null) setDeltaMovement(Vec3.ZERO);
        if (--fuse>0) return;
        if (getOwner() instanceof ServerPlayer p && p.level()==level() && p.isAlive()) {
            if (axis==null) axis=getMotionDirection();
            var dir=Vec3.atLowerCornerOf(axis.getNormal());
            var center=blockPosition();
            p.getPersistentData().putLong("isekai:survey",level().getGameTime());
            for (var pos:BlockPos.betweenClosed(center.offset(-5,-5,-5),center.offset(5,5,5))) {
                var diff=Vec3.atCenterOf(pos).subtract(position());
                double d=diff.dot(dir);
                if (d>=0 && d<=5 && diff.lengthSqr()-d*d<=Math.pow(.8+d*.45,2))
                    MinerProspectingService.clearStone(p,pos.immutable());
            }
            for (var pos:BlockPos.betweenClosed(center.offset(-6,-6,-6),center.offset(6,6,6)))
                if (pos.distSqr(center)<=36 && level().hasChunkAt(pos)) MinerProspectingService.mark(p,pos.immutable());
            p.serverLevel().sendParticles(ParticleTypes.EXPLOSION,getX(),getY(),getZ(),3,.4,.4,.4,0);
            level().playSound(null,center,SoundEvents.GENERIC_EXPLODE,SoundSource.BLOCKS,1,1);
        }
        discard();
    }
    public void addAdditionalSaveData(CompoundTag t){super.addAdditionalSaveData(t);t.putInt("Fuse",fuse);if(axis!=null)t.putInt("Axis",axis.get3DDataValue());}
    public void readAdditionalSaveData(CompoundTag t){super.readAdditionalSaveData(t);fuse=t.getInt("Fuse");if(t.contains("Axis"))axis=Direction.from3DDataValue(t.getInt("Axis"));}
}
