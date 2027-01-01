package com.example.isekai_life.mixin.client;

import com.example.isekai_life.client.AssassinRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 拦截具体的 LivingEntity 重载，避开 Entity 桥接方法。 */
@Mixin({HumanoidArmorLayer.class, ElytraLayer.class, CustomHeadLayer.class})
public class HumanoidArmorLayerMixin {

    @Inject(method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void isekai$hideArmorWhileHidden(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                             LivingEntity entity, float limbSwing, float limbSwingAmount,
                                             float partialTicks, float ageInTicks, float netHeadYaw,
                                             float headPitch, CallbackInfo ci) {
        if (AssassinRender.shouldHideWearableLayers(entity)) {
            ci.cancel();
        }
    }
}
