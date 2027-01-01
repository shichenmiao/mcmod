package com.example.isekai_life.mixin.client;

import com.example.isekai_life.client.AssassinRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.client.renderer.patched.layer.PatchedLayer;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

@Pseudo
@Mixin(targets = "yesman.epicfight.client.renderer.patched.entity.PatchedLivingEntityRenderer", remap = false)
public abstract class EpicFightStealthMixin {
    @Unique private static final Logger isekai$LOGGER = LoggerFactory.getLogger("isekai_life.assassin");
    @Unique private static boolean isekai$renderSeen;
    @Unique private static boolean isekai$layersSeen;

    // 20.14.17 的 EntityRenderer 桥接重载会转入此方法。HEAD 早于 super.render 和 pushPose。
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;"
            + "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;"
            + "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void isekai$stealthRender(LivingEntity entity, LivingEntityPatch<?> patch,
            LivingEntityRenderer<?, ?> renderer, MultiBufferSource buffers, PoseStack pose,
            int light, float partialTick, CallbackInfo ci) {
        if (!isekai$renderSeen) {
            isekai$renderSeen = true;
            isekai$LOGGER.info("[assassin] EpicFightStealthMixin active: render HEAD");
        }
        if (AssassinRender.shouldCancelWholeEntityRender(entity)) {
            ci.cancel();
        }
    }

    // 同一调用出现两次，分别来自 patchedLayers 和 customLayers（后者 original 为 null）。
    @Redirect(method = "renderLayer(Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;"
            + "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;"
            + "Lnet/minecraft/world/entity/LivingEntity;[Lyesman/epicfight/api/utils/math/OpenMatrix4f;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;Lcom/mojang/blaze3d/vertex/PoseStack;IF)V",
            at = @At(value = "INVOKE", target = "Lyesman/epicfight/client/renderer/patched/layer/PatchedLayer;"
                    + "renderLayer(Lnet/minecraft/world/entity/LivingEntity;"
                    + "Lyesman/epicfight/world/capabilities/entitypatch/LivingEntityPatch;"
                    + "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;"
                    + "I[Lyesman/epicfight/api/utils/math/OpenMatrix4f;FFFF)V", remap = false),
            require = 0, expect = 2)
    @SuppressWarnings({"rawtypes", "unchecked"})
    private void isekai$stealthLayer(PatchedLayer layer, LivingEntity entity, LivingEntityPatch patch,
            RenderLayer original, PoseStack pose, MultiBufferSource buffers, int light,
            OpenMatrix4f[] matrices, float a, float b, float c, float d) {
        if (!isekai$layersSeen) {
            isekai$layersSeen = true;
            isekai$LOGGER.info("[assassin] EpicFightStealthMixin active: renderLayer dispatch");
        }
        if (AssassinRender.shouldHideWearableLayers(entity) && isekai$isWearable(layer, original)) {
            return;
        }
        layer.renderLayer(entity, patch, original, pose, buffers, light, matrices, a, b, c, d);
    }

    @Unique
    private static boolean isekai$isWearable(Object layer, Object original) {
        String name = layer.getClass().getName();
        if (name.equals("yesman.epicfight.client.renderer.patched.layer.PatchedItemInHandLayer")) {
            return false;
        }
        // 匠魂修复包经 WearableItemLayer 的 AnimatedArmorTextureEvent 供图。
        if (original instanceof HumanoidArmorLayer || original instanceof ElytraLayer
                || original instanceof CapeLayer || original instanceof CustomHeadLayer
                || (original != null && original.getClass().getName().equals("top.theillusivec4.curios.client.render.CuriosLayer"))) {
            return true;
        }
        return switch (name) {
            case "yesman.epicfight.client.renderer.patched.layer.WearableItemLayer",
                 "yesman.epicfight.client.renderer.patched.layer.PatchedElytraLayer",
                 "yesman.epicfight.client.renderer.patched.layer.PatchedCapeLayer",
                 "yesman.epicfight.client.renderer.patched.layer.PatchedHeadLayer",
                 "com.contourlab.epicfightcurioscompat.ClientCuriosCompat$PatchedCuriosLayerRenderer",
                 "com.contourlab.epicfightcurioscompat.AccessoryLayerSync$SyncedLayer",
                 "com.contourlab.epicfightcurioscompat.PatchedBackpackLayer",
                 "com.contourlab.epicfightcurioscompat.PatchedBeansBackpackLayer",
                 "com.contourlab.epicfightcurioscompat.PatchedCreateBacktankLayer",
                 "com.contourlab.epicfightcurioscompat.PatchedModularBackpackLayer",
                 "com.contourlab.epicfightcurioscompat.PatchedRavenShoulderLayer",
                 "com.contourlab.epicfightcurioscompat.PatchedReliableBackpackLayer",
                 "com.contourlab.epicfightcurioscompat.PatchedToolBeltLayer",
                 "com.contourlab.epicfightcurioscompat.PatchedWingLayer" -> true;
            default -> false; // 未知层和战斗特效照常分发
        };
    }
}
