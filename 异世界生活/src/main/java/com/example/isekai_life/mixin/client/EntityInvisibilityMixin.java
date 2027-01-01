package com.example.isekai_life.mixin.client;

import com.example.isekai_life.client.AssassinRender;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 仅本人观察自己时进入原版和 EF 的 0.15 淡影分支。 */
@Mixin(Entity.class)
public abstract class EntityInvisibilityMixin {

    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true, require = 0)
    private void isekai$renderSelfWhileStealthed(Player player, CallbackInfoReturnable<Boolean> cir) {
        Minecraft minecraft = Minecraft.getInstance();
        if (player != minecraft.player || minecraft.player != (Object) this) {
            // 只处理「被渲染的实体就是本地玩家自己」这一种情况
            return;
        }
        if (!AssassinRender.isLocalPlayerStealthed()) {
            return;
        }
        cir.setReturnValue(false);
    }
}
