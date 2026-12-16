package com.example.isekai_life.mixin.common;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(net.minecraft.server.level.ServerLevel.class)
abstract class FrostProjectileMixin {
    @Inject(method="tickNonPassenger",at=@At("HEAD"),cancellable=true,require=1)
    private void isekai$hold(Entity e,CallbackInfo ci) {
        if (com.example.isekai_life.curios.sins.CrownOfPermafrostHandler.held(e)) ci.cancel();
    }
}
