package com.example.isekai_life.entity;

import com.example.isekai_life.registry.*;
import com.example.isekai_life.skill.TeamRules;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrowableItemProjectile;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;

public class ThrownAlchemyFlask extends ThrowableItemProjectile {
    public ThrownAlchemyFlask(EntityType<? extends ThrownAlchemyFlask> type,Level l) { super(type,l); }
    protected Item getDefaultItem() { return ModItems.ALCHEMY_FLASK.get(); }
    public static void launch(Player p,ItemStack s) {
        var flask=new ThrownAlchemyFlask(ModEntities.FLASK.get(),p.level());
        flask.setOwner(p);
        flask.setItem(s.copyWithCount(1));
        flask.setPos(p.getEyePosition().add(0,-.1,0));
        flask.shootFromRotation(p,p.getXRot(),p.getYRot(),-4,1.65f,.5f);
        p.level().addFreshEntity(flask);
    }
    private static boolean ally(Player p, LivingEntity t) {
        return TeamRules.isFriendly(p == t, p.isAlliedTo(t),
                t instanceof TamableAnimal pet && pet.isOwnedBy(p),
                TeamRules.isAlliedCompanion(p, t) || t instanceof Npc
                        || t instanceof com.example.isekai_life.guild.npc.GuildReceptionistEntity);
    }
    private static boolean enemy(Player p, LivingEntity t) {
        return !ally(p, t) && (t instanceof Enemy
                || t instanceof Mob m && m.getTarget() == p
                || t instanceof Player q && p.canHarmPlayer(q) && p.getServer() != null
                && p.getServer().isPvpAllowed() && !q.isCreative() && !q.isSpectator());
    }
    @Override protected void onHit(HitResult hit) {
        if (!(level() instanceof ServerLevel l)) return;
        if (getOwner() instanceof Player p) {
            for (var t:l.getEntitiesOfClass(LivingEntity.class,getBoundingBox().inflate(4),e->e.distanceToSqr(this)<=16)) {
                boolean ally=ally(p,t);
                for (var f:PotionUtils.getMobEffects(getItem())) {
                    if (f.getEffect().isBeneficial()?!ally:!enemy(p,t)) continue;
                    if (f.getEffect().isInstantenous()) {
                        f.getEffect().applyInstantenousEffect(this,p,t,f.getAmplifier(),1.0D);
                    } else {
                        t.addEffect(new MobEffectInstance(f),p);
                    }
                }
            }
        }
        l.sendParticles(ParticleTypes.INSTANT_EFFECT,getX(),getY(),getZ(),56,1,.7,1,.15);
        l.levelEvent(2002,blockPosition(),PotionUtils.getColor(getItem()));
        discard();
    }
}
