package com.example.isekai_sins.curios.sins;

import com.example.isekai_life.curios.sins.CuriosLookup;

import com.example.isekai_sins.IsekaiSins;

import com.example.isekai_sins.entity.MirageDecoyEntity;
import com.example.isekai_life.profession.*;
import com.example.isekai_sins.registry.SinItems;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID)
public final class BewitchingVenomHandler {
    private static final String KEY="isekai:venom", CD="isekai:mirage_cd", WEAK="isekai:venom_weak";
    public static boolean wearing(ServerPlayer p) { return CuriosLookup.isWearing(p,SinItems.BEWITCHING_VENOM.get()); }
    private static boolean alchemist(ServerPlayer p) { return ProfessionData.has(p,Profession.ALCHEMIST); }
    public static boolean vulnerable(ServerPlayer p) { return p.getPersistentData().getLong(WEAK)>p.level().getGameTime(); }
    public static MobEffectInstance potion(LivingEntity target,MobEffectInstance effect) {
        if (!(target instanceof ServerPlayer p) || !alchemist(p) || !wearing(p)) return effect;
        var from=effect.getEffect();
        if (from.getCategory()==MobEffectCategory.HARMFUL) {
            var to=from==MobEffects.HARM?MobEffects.HEAL:from==MobEffects.MOVEMENT_SLOWDOWN?MobEffects.MOVEMENT_SPEED:
                    from==MobEffects.WEAKNESS?MobEffects.DAMAGE_BOOST:from==MobEffects.BLINDNESS?MobEffects.NIGHT_VISION:
                    from==MobEffects.DIG_SLOWDOWN?MobEffects.DIG_SPEED:MobEffects.REGENERATION;
            return new MobEffectInstance(to,effect.getDuration(),effect.getAmplifier());
        }
        if (from.isBeneficial()) {
            p.getPersistentData().putLong(WEAK,p.level().getGameTime()+100);
            return new MobEffectInstance(from,Math.max(1,Math.round(effect.getDuration()*.3f)),effect.getAmplifier());
        }
        return effect;
    }
    public static void instant(MobEffect from,Entity direct,Entity owner,LivingEntity t,int amp,double factor) {
        var to=potion(t,new MobEffectInstance(from,1,amp)).getEffect();
        if (to==from && from.isBeneficial() && t instanceof ServerPlayer p && alchemist(p) && wearing(p)) factor*=.3;
        to.applyInstantenousEffect(direct,owner,t,amp,factor);
    }
    private static void add(ServerPlayer p,LivingEntity t,int n) {
        var data=t.getPersistentData().getCompound(KEY);
        long now=t.level().getGameTime();
        int old=data.getLong("end")>now?data.getInt("stacks"):0;
        data.putInt("stacks",Math.min(alchemist(p)?15:10,old+n));
        data.putLong("end",now+100);
        data.putUUID("owner",p.getUUID());
        t.getPersistentData().put(KEY,data);
    }
    public static void strike(ServerPlayer p,LivingEntity t) {
        if (wearing(p) && !SinCombat.ally(p,t)) add(p,t,1);
    }
    @SubscribeEvent public static void poison(LivingEvent.LivingTickEvent e) {
        var t=e.getEntity();
        var root=t.getPersistentData();
        if (t.level().isClientSide || !root.contains(KEY)) return;
        long now=t.level().getGameTime();
        var data=root.getCompound(KEY);
        if (now>data.getLong("end")) { root.remove(KEY); return; }
        if (now%20==0 && data.hasUUID("owner") && t.level().getPlayerByUUID(data.getUUID("owner")) instanceof ServerPlayer p
                && p.level()==t.level() && !SinCombat.ally(p,t)) SinCombat.spirit(p,t,data.getInt("stacks")*.4f);
    }
    public static void burst(ServerPlayer p,LivingEntity t,float damage) {
        var root=t.getPersistentData();
        var data=root.getCompound(KEY);
        long now=t.level().getGameTime();
        if (data.getLong("end")>now && now>=root.getLong("isekai:burst_cd")) {
            damage+=Math.max(0,data.getLong("end")/20-now/20)*data.getInt("stacks")*.4f;
            root.remove(KEY);
            root.putLong("isekai:burst_cd",now+50);
        }
        SinCombat.spirit(p,t,damage);
    }
    private static void mist(ServerPlayer p,int r,int amount) {
        for (var t:p.level().getEntitiesOfClass(LivingEntity.class,p.getBoundingBox().inflate(r),v->SinCombat.enemy(p,v)))
            add(p,t,amount);
        p.serverLevel().sendParticles(ParticleTypes.WITCH,p.getX(),p.getY()+.6,p.getZ(),r*3,r*.5,.4,r*.5,.02);
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase==TickEvent.Phase.END && e.player instanceof ServerPlayer p && p.tickCount%20==0 && p.isAlive()
                && !p.isCreative() && !p.isSpectator() && wearing(p)) mist(p,3,1);
    }
    public static void activate(ServerPlayer p) {
        long now=p.level().getGameTime();
        if (!wearing(p) || p.getPersistentData().getLong(CD)>now) return;
        p.getPersistentData().putLong(CD,now+100);
        MirageDecoyEntity.spawn(p,0);
    }
    public static void triggerCatFate(ServerPlayer p) {
        mist(p,10,15);
        for (int i=0;i<3;i++) MirageDecoyEntity.spawn(p,i+1);
    }
}
