package com.example.isekai_life.client.render.boss;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.entity.boss.WrathBlacksmithBossEntity;
import com.example.isekai_life.registry.ModEntities;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * B-02 暴怒 Boss（牛兽人铁匠）渲染器。
 *
 * <h2>为什么用原版玩家皮肤骨架</h2>
 * 不新增模型/骨骼资源，直接复用 {@link ModelLayers#PLAYER} 的 64×64 玩家皮肤 UV：
 * 一张 PNG 就能同时表达暗铜肤色、熔岩红纹围裙、炽热双眸与铁匠靴；构建零新依赖。
 *
 * <h2>体型与「不戴面具」</h2>
 * <ul>
 *   <li>{@code scale(...)} 放大到 1.45 倍，体现魁梧牛兽人铁匠的压迫感；</li>
 *   <li>只叠加 {@link HumanoidMobRenderer} 的基础人形层，不添加任何头部/面具装饰层；
 *       皮肤贴图的 hat 叠加层也保持透明，确保脸部完整露出。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WrathBossRenderer
        extends HumanoidMobRenderer<WrathBlacksmithBossEntity, HumanoidModel<WrathBlacksmithBossEntity>> {

    /** 暴怒 Boss 皮肤贴图（64×64，暗铜肤色 + 熔岩红纹围裙 + 炽热双眸，无面具）。 */
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(IsekaiLife.MOD_ID, "textures/entity/boss/wrath_blacksmith.png");

    /** 体型放大倍率：魁梧牛兽人铁匠。 */
    private static final float MODEL_SCALE = 1.45F;

    public WrathBossRenderer(EntityRendererProvider.Context context) {
        // ModelLayers.PLAYER 的烘焙结果与 HumanoidModel 的部件名兼容（head/body/right_arm/left_arm/right_leg/left_leg）
        super(context,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER)),
                0.6F);
    }

    @Override
    public ResourceLocation getTextureLocation(WrathBlacksmithBossEntity entity) {
        return TEXTURE;
    }

    @Override
    protected void scale(WrathBlacksmithBossEntity entity, PoseStack poseStack, float partialTickTime) {
        poseStack.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);
    }

    /**
     * MOD 总线渲染器注册（与 {@code RangerTrapRenderer} 相同的写法：类本身即订阅者）。
     *
     * <p>不改动 {@code ClientModEvents}，避免与并行会话对同一文件的修改冲突。</p>
     */
    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.WRATH_BOSS.get(), WrathBossRenderer::new);
    }
}
