package com.example.isekai_life.guild.companion;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.effect.*;
import net.minecraft.server.level.*;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

@Mod.EventBusSubscriber(modid="isekai_life")
public class StoryCombat {
    private static final UUID ARMOR=UUID.fromString("cf88b740-7322-41c6-b4c3-48406ae23d7d");
    static boolean ready(CompanionEntity c,String name,int period){
        if(c.profile.getLong(name)>c.time())return false;
        c.profile.putLong(name,c.time()+period);
        return true;
    }
    static void bind(Monster m,int ticks){
        m.getPersistentData().putLong("isekai:bind",m.level().getGameTime()+ticks);
        m.getNavigation().stop();
        m.setDeltaMovement(Vec3.ZERO);
    }
    @SubscribeEvent public static void immobilize(LivingEvent.LivingTickEvent e){
        if(!(e.getEntity() instanceof Monster m)||m.level().isClientSide)return;
        var n=m.getPersistentData();
        long now=m.level().getGameTime();
        if(n.contains("isekai:shred")&&n.getLong("isekai:shred")<=now){
            var armor=m.getAttribute(Attributes.ARMOR);
            if(armor!=null)armor.removeModifier(ARMOR);
            n.remove("isekai:shred");
        }
        if(n.getLong("isekai:bind")>now){
            m.setDeltaMovement(Vec3.ZERO);
            e.setCanceled(true);
        }
    }
    @SubscribeEvent public static void curse(LivingHurtEvent e){
        if(e.getEntity() instanceof Monster m&&m.getPersistentData().getLong("isekai:seal")>m.level().getGameTime())
            e.setAmount(e.getAmount()*1.25f);
    }
    static List<LivingEntity> party(CompanionEntity c,ServerPlayer p){
        var allies=new ArrayList<LivingEntity>();
        if(p.level()==c.level()&&c.distanceTo(p)<12)allies.add(p);
        for(var a:c.level().getEntitiesOfClass(CompanionEntity.class,c.getBoundingBox().inflate(12)))
            if(a.owned(p)&&!a.down()&&!a.mystery()&&!a.profile.contains("visiting"))allies.add(a);
        return allies;
    }
    static boolean dodge(CompanionEntity c,Entity attacker){
        if(!"shichen_clone".equals(c.id())||!(attacker instanceof Monster m)||c.getRandom().nextFloat()>=.42||!ready(c,"dodge",40))return false;
        var pos=m.position().subtract(m.getForward().multiply(1.4,0,1.4));
        if(c.level().noCollision(c,c.getBoundingBox().move(pos.subtract(c.position())))){
            c.teleportTo(pos.x,pos.y,pos.z);
            m.hurt(c.damageSources().mobAttack(c),(float)c.getAttributeValue(Attributes.ATTACK_DAMAGE)*2);
        }
        return true;
    }
    static void cycle(CompanionEntity c,ServerPlayer p,ServerLevel l,List<Monster> mobs,Monster t){
        switch(c.id()){
            case "mikasaoka" -> {
                var allies=party(c,p);
                var ailments=List.of(MobEffects.POISON,MobEffects.WITHER,MobEffects.WEAKNESS,MobEffects.MOVEMENT_SLOWDOWN);
                if(allies.stream().anyMatch(a->ailments.stream().anyMatch(a::hasEffect))&&ready(c,"heart",60))
                    for(var a:allies)ailments.forEach(a::removeEffect);
                if(allies.stream().anyMatch(a->a.getHealth()<a.getMaxHealth()*.6)&&ready(c,"strength",120))
                    for(var a:allies){
                        a.heal(8);
                        a.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,120,1));
                        a.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED,120,1));
                    }
                if(t!=null&&ready(c,"seal",100)){
                    for(int i=1;i<=6;i++){
                        var v=c.getEyePosition().lerp(t.getEyePosition(),i/6d);
                        l.sendParticles(ParticleTypes.ENCHANT,v.x,v.y,v.z,6,.1,.1,.1,.02);
                    }
                    t.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,80,2));
                    t.getPersistentData().putLong("isekai:seal",c.time()+80);
                }
            }
            case "qishuang" -> {
                if(t==null||c.distanceTo(t)>3.8||!ready(c,"frost",100))return;
                var axis=t.position().subtract(c.position()).normalize();
                for(var m:mobs)if(c.distanceTo(m)<=3.8&&axis.dot(m.position().subtract(c.position()).normalize())>=.5){
                    m.hurt(c.damageSources().mobAttack(c),7);
                    bind(m,40);
                    m.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,40,3));
                    l.sendParticles(ParticleTypes.SNOWFLAKE,m.getX(),m.getY()+1,m.getZ(),30,.5,.5,.5,.04);
                }
            }
            case "noah" -> {
                if(c.getHealth()<c.getMaxHealth()*.25&&!c.profile.getBoolean("eyeUsed")){
                    c.profile.putBoolean("eyeUsed",true);
                    c.profile.putLong("eye",c.time()+120);
                    c.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE,120,2));
                    for(var m:mobs)if(c.distanceTo(m)<=5)m.knockback(1.6,c.getX()-m.getX(),c.getZ()-m.getZ());
                }
                if(c.getHealth()==c.getMaxHealth())c.profile.remove("eyeUsed");
            }
            case "lan_xinghai" -> {
                if(t!=null&&ready(c,"chain",160)){
                    var m=mobs.stream().max(Comparator.comparingDouble(Monster::getMaxHealth)).orElseThrow();
                    bind(m,50);
                    var armor=m.getAttribute(Attributes.ARMOR);
                    if(armor!=null){
                        armor.removeModifier(ARMOR);
                        armor.addTransientModifier(new AttributeModifier(ARMOR,"Star chain",-.5,AttributeModifier.Operation.MULTIPLY_TOTAL));
                        m.getPersistentData().putLong("isekai:shred",c.time()+50);
                    }
                    l.sendParticles(ParticleTypes.END_ROD,m.getX(),m.getY()+1,m.getZ(),32,.4,1,.4,0);
                }
                int count=c.profile.getInt("stars");
                if(count>0){
                    var pos=Vec3.atCenterOf(net.minecraft.core.BlockPos.of(c.profile.getLong("center")));
                    double a=count*Math.PI*2/7;
                    l.sendParticles(ParticleTypes.SPLASH,pos.x+Math.cos(a)*2,pos.y,pos.z+Math.sin(a)*2,20,.2,.2,.2,.1);
                    for(var m:mobs)if(m.position().distanceTo(pos)<3)m.hurt(c.damageSources().indirectMagic(c,c),5);
                    c.profile.putInt("stars",count-1);
                }
            }
            case "shichen_clone" -> {
                if(t==null||!ready(c,"satchel",500))return;
                if(c.getRandom().nextBoolean())for(var m:mobs)bind(m,30);
                else for(var a:party(c,p))if(a.getHealth()<a.getMaxHealth()*.6){
                    l.sendParticles(ParticleTypes.LARGE_SMOKE,a.getX(),a.getY()+1,a.getZ(),35,.7,.6,.7,.04);
                    a.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,100));
                    for(var m:mobs)if(m.getTarget()==a)m.setTarget(null);
                }
            }
        }
    }
    static void hit(CompanionEntity c,Monster t,List<Monster> mobs,float damage){
        if(c.id().equals("noah")){
            var n=t.getPersistentData();
            if(c.profile.getLong("eye")>c.time())c.heal(damage*.8f);
            else if(n.getLong("isekai:blood")>c.time())c.heal(damage*.25f);
            n.putLong("isekai:blood",c.time()+80);
            if((c.tickCount/100)%2==0)bind(t,12);
            else for(var m:mobs)if(m!=t&&c.distanceTo(m)<3)m.hurt(c.damageSources().mobAttack(c),damage*.6f);
        }
        if(c.id().equals("lan_xinghai")){
            int combo=(c.profile.getInt("combo")+1)%3;
            c.profile.putInt("combo",combo);
            if(combo==0){
                c.profile.putInt("stars",7);
                c.profile.putLong("center",t.blockPosition().asLong());
            }
        }
    }
}
