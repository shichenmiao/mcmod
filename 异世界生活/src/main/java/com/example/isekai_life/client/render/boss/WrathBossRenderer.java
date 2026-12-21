package com.example.isekai_life.client.render.boss;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.entity.boss.WrathBlacksmithBossEntity;
import com.example.isekai_life.registry.ModEntities;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

/**
 * B-02 暴怒 Boss（牛兽人铁匠）GeckoLib 渲染器。
 *
 * <p>模型、贴图与动画由 {@link SinBossGeoModel} 按 bossId
 * {@code wrath_blacksmith} 定位；动作状态由 {@code AbstractSinBossEntity}
 * 的同步动画状态驱动。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class WrathBossRenderer extends GeoEntityRenderer<WrathBlacksmithBossEntity> {

    public WrathBossRenderer(EntityRendererProvider.Context context) {
        super(context, new SinBossGeoModel<>("wrath_blacksmith"));
        this.shadowRadius = 0.85F;
        this.addRenderLayer(new software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer<>(this));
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
