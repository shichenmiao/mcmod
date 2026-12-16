package com.example.isekai_life.mixin.client;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.client.multiplayer.ClientLevel.class)
abstract class FrozenShotMixin {
    @Inject(method="tickNonPassenger",at=@At("HEAD"),cancellable=true,require=1)
    private void isekai$hold(Entity e,CallbackInfo ci) {
        if (e instanceof net.minecraft.world.entity.projectile.Projectile
                && e.getPersistentData().getLong("isekai:shot_until")>e.level().getGameTime()) ci.cancel();
    }
}
