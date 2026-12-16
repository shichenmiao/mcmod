package com.example.isekai_life.mixin.common;

import com.example.isekai_life.curios.sins.BewitchingVenomHandler;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(net.minecraft.world.item.PotionItem.class)
abstract class DrinkVenomMixin {
    @Redirect(method="finishUsingItem",require=1,at=@At(value="INVOKE",
        target="Lnet/minecraft/world/entity/LivingEntity;addEffect(Lnet/minecraft/world/effect/MobEffectInstance;)Z"))
    private boolean isekai$effect(LivingEntity t,MobEffectInstance effect) {
        return t.addEffect(BewitchingVenomHandler.potion(t,effect));
    }

    @Redirect(method="finishUsingItem",require=1,at=@At(value="INVOKE",
        target="Lnet/minecraft/world/effect/MobEffect;applyInstantenousEffect(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/LivingEntity;ID)V"))
    private void isekai$instant(MobEffect effect,Entity direct,Entity owner,LivingEntity t,int amp,double factor) {
        BewitchingVenomHandler.instant(effect,direct,owner,t,amp,factor);
    }
}
