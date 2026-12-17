package com.example.isekai_life.compat.epicfight;

import com.example.isekai_life.entity.boss.AbstractSinBossEntity;
import com.example.isekai_life.registry.ModEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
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
    private static final String NAMESPACE = "isekai_life";

    private SinBossEpicFightClient() {}

    static void register(IEventBus bus) {
        bus.addListener(SinBossEpicFightClient::renderers);
    }

    private static void renderers(PatchedRenderersEvent.Add event) {
        registerBossRenderer(event, ModEntities.WRATH_BOSS.get(),
                "entity/wrath_blacksmith", "textures/entity/boss/wrath_blacksmith_ef.png", 1.45F);
        // M2~M4: 其余大罪 Boss 在此按行追加 registerBossRenderer(...)。
    }

    /**
     * 注册一个大罪 Boss 的 EF 补丁渲染器。
     *
     * @param meshPath    骨骼网格路径（相对 isekai_life 命名空间）
     * @param texturePath 贴图路径（相对 isekai_life 命名空间）
     * @param scale       渲染缩放
     */
    private static <E extends AbstractSinBossEntity> void registerBossRenderer(
            PatchedRenderersEvent.Add event, EntityType<E> entityType,
            String meshPath, String texturePath, float scale) {
        EntityRendererProvider.Context context = event.getContext();
        ResourceLocation meshId = ResourceLocation.fromNamespaceAndPath(NAMESPACE, meshPath);
        ResourceLocation texture = ResourceLocation.fromNamespaceAndPath(NAMESPACE, texturePath);
        event.addPatchedEntityRenderer(entityType, type ->
                new SinBossPatchedRenderer<E, AbstractSinBossPatch<E>, LivingEntityRenderer<E, HumanoidModel<E>>>(
                        context, type, meshId, texture, scale));
    }

    private static final class SinBossPatchedRenderer<
            E extends AbstractSinBossEntity,
            P extends AbstractSinBossPatch<E>,
            R extends LivingEntityRenderer<E, HumanoidModel<E>>>
            extends PatchedLivingEntityRenderer<E, P, HumanoidModel<E>, R, SkinnedMesh> {
        private final AssetAccessor<SkinnedMesh> mesh;
        private final ResourceLocation texture;
        private final float scale;

        SinBossPatchedRenderer(EntityRendererProvider.Context context, EntityType<?> type,
                ResourceLocation meshId, ResourceLocation texture, float scale) {
            super(context, type);
            this.mesh = Meshes.getOrCreate(meshId, loader -> loader.loadSkinnedMesh(SkinnedMesh::new));
            this.texture = texture;
            this.scale = scale;
        }

        @Override
        public AssetAccessor<SkinnedMesh> getDefaultMesh() {
            return mesh;
        }

        @Override
        public void render(E entity, P patch, R vanilla, MultiBufferSource buffers,
                PoseStack stack, int light, float partial) {
            if (entity.isInvisible()) return;
            stack.pushPose();
            var armature = patch.getArmature();
            setArmaturePose(patch, armature, partial);
            mulPoseStack(stack, armature, entity, patch, partial);
            stack.scale(scale, scale, scale);
            mesh.get().draw(stack, buffers, RenderType.entityCutoutNoCull(texture), light,
                    1, 1, 1, 1, getOverlayCoord(entity, patch, partial), armature, armature.getPoseMatrices());
            stack.popPose();
        }
    }
}
