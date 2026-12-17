package com.example.isekai_life.curios;

import com.example.isekai_life.curios.sins.*;
import com.example.isekai_life.entity.boss.AbstractSinBossEntity;
import com.example.isekai_life.skill.BossProgressionHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="isekai_life")
public final class GlobalDamagePipelineHandler {
    public static boolean boss(LivingEntity e) { return !(e instanceof Player) && BossProgressionHandler.isBossEntity(e); }
    public static float clamp(float damage,float max,boolean boss) {
        return Math.min(damage,max*(boss?.15f:.85f));
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void shield(LivingAttackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && NineLivesCatTailHandler.protectedNow(p)) e.setCanceled(true);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void settle(LivingDamageEvent e) {
        var victim=e.getEntity();
        if (victim.level().isClientSide || e.getAmount()<=0 || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (victim instanceof ServerPlayer p) {
            if (NineLivesCatTailHandler.protectedNow(p)) { e.setCanceled(true); return; }
            float mult=CrownOfPermafrostHandler.wearing(p)?2:1;
            if (BewitchingVenomHandler.vulnerable(p)) mult*=1.25f;
            e.setAmount(clamp(e.getAmount()*mult,p.getMaxHealth(),false));
            EndlessHungerHandler.onDamageAbsorb(e);
            if (e.getAmount()<=0) return;
            if (TrueDelusionHandler.incoming(p,e.getAmount()) ||
                    (e.getAmount()>=p.getHealth() && NineLivesCatTailHandler.save(p))) {
                e.setAmount(0);
                e.setCanceled(true);
                return;
            }
        } else if (boss(victim) && !(victim instanceof AbstractSinBossEntity)) e.setAmount(clamp(e.getAmount(),victim.getMaxHealth(),true));
        if (e.getSource().getEntity() instanceof ServerPlayer p && p!=victim) {
            TrueDelusionHandler.record(p,victim,Math.min(e.getAmount(),victim.getHealth()));
            if (!e.getSource().is(SinCombat.SPIRIT) && e.getSource().getDirectEntity()==p) BewitchingVenomHandler.strike(p,victim);
        }
    }
}
