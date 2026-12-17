package com.example.isekai_life.compat.epicfight;

import com.example.isekai_life.entity.boss.WrathBlacksmithBossEntity;
import com.example.isekai_life.client.render.boss.WrathBossRenderer;
import com.example.isekai_life.registry.ModEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.client.forgeevent.PatchedRenderersEvent;
import yesman.epicfight.api.client.model.Meshes;
import yesman.epicfight.api.client.model.SkinnedMesh;
import yesman.epicfight.client.renderer.patched.entity.PatchedLivingEntityRenderer;

/** Separate class prevents dedicated-server linkage to Minecraft client classes. */
final class SinBossEpicFightClient {
    static void register(IEventBus bus) { bus.addListener(SinBossEpicFightClient::renderers); }
    private static void renderers(PatchedRenderersEvent.Add event) {
        event.addPatchedEntityRenderer(ModEntities.WRATH_BOSS.get(), type -> new Renderer(event.getContext(), type));
    }
    private static final class Renderer extends PatchedLivingEntityRenderer<WrathBlacksmithBossEntity,
            WrathBossPatch, HumanoidModel<WrathBlacksmithBossEntity>, WrathBossRenderer, SkinnedMesh> {
        private final AssetAccessor<SkinnedMesh> mesh = Meshes.getOrCreate(
                ResourceLocation.fromNamespaceAndPath("isekai_life", "entity/wrath_blacksmith"),
                loader -> loader.loadSkinnedMesh(SkinnedMesh::new));
        private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
                "isekai_life", "textures/entity/boss/wrath_blacksmith_ef.png");
        Renderer(EntityRendererProvider.Context context, EntityType<?> type) { super(context, type); }
        @Override public AssetAccessor<SkinnedMesh> getDefaultMesh() { return mesh; }
        @Override public void render(WrathBlacksmithBossEntity entity, WrathBossPatch patch,
                WrathBossRenderer vanilla, MultiBufferSource buffers, PoseStack stack, int light, float partial) {
            if (entity.isInvisible()) return;
            stack.pushPose();
            var armature = patch.getArmature();
            setArmaturePose(patch, armature, partial);
            mulPoseStack(stack, armature, entity, patch, partial);
            stack.scale(1.45F, 1.45F, 1.45F);
            mesh.get().draw(stack, buffers, RenderType.entityCutoutNoCull(TEXTURE), light,
                    1, 1, 1, 1, getOverlayCoord(entity, patch, partial), armature, armature.getPoseMatrices());
            stack.popPose();
        }
    }
}
