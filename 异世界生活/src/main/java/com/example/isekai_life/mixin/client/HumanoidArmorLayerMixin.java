package com.example.isekai_life.mixin.client;

import com.example.isekai_life.client.AssassinRender;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 在「隐身的本地玩家」身上跳过整层盔甲渲染。
 *
 * <h2>为什么从「半透明染色」退回「整层隐藏」</h2>
 * 上一版是在 {@code renderModel} 里 Redirect {@code armorCutoutNoCull} 与 {@code Model#renderToBuffer}
 * 做半透明。那一版在开发环境有效，但正式整合包里盔甲照旧显形——原因是
 * {@code HumanoidArmorLayer} 的方法在 official 与 SRG 两套映射下签名不同
 * （经 SRG 映射表核对：{@code renderModel} → {@code m_289609_(…, HumanoidModel, ZFFFL, String)}，
 * 而 dev 环境看到的是 {@code (…, Model, ZFFFL, ResourceLocation)}），写死的注入点对不上就静默失效。
 *
 * <p>现在只打一个点：{@code RenderLayer#render} 的 HEAD。它没有重载、参数恒定、映射稳定，
 * 取消掉就等于「这一层什么都不画」。观感上「连甲一起消失」本来也更符合隐身。</p>
 *
 * <p><b>只影响自己</b>：别的玩家看到的是原版的隐身（整个人不可见），
 * 这里只负责「自己在第三人称下别顶着一身铁甲」。</p>
 */
@Mixin(HumanoidArmorLayer.class)
public class HumanoidArmorLayerMixin {

    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private void isekai$hideArmorWhileHidden(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                                             LivingEntity entity, float limbSwing, float limbSwingAmount,
                                             float partialTicks, float ageInTicks, float netHeadYaw,
                                             float headPitch, CallbackInfo ci) {
        if (AssassinRender.shouldHideArmor(entity)) {
            ci.cancel();
        }
    }
}
