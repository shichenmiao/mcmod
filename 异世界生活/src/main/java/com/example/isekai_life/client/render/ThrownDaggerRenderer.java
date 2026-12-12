package com.example.isekai_life.client.render;

import com.example.isekai_life.entity.ThrownDagger;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * 飞刀的渲染：把同步过来的匕首 ItemStack 用原版物品模型画出来，朝向摄像机并斜转 45°。
 *
 * <h2>为什么不自己写模型/贴图</h2>
 * 用户要求「飞刀外观随玩家手持的匕首变化」。如果自己做一套资源，就得维护
 * 「每种匕首 → 飞刀模型」的映射表，而且别的模组的匕首根本覆盖不到。
 * 直接渲染投掷时复制的那份 ItemStack，等于把「映射表」交给物品本身：
 * 玩家拿哪把匕首，飞刀就是哪把匕首的样子（包括模型、贴图、甚至别的模组的自定义模型）。
 *
 * <h2>为什么不用 {@code ThrownItemRenderer}</h2>
 * 那个类要求实体实现 {@code ItemSupplier}，并且在不同版本里构造函数签名不一样
 * （带不带 scale / fullBright）。自己画 30 行更稳，也不依赖内部实现。
 */
public class ThrownDaggerRenderer extends EntityRenderer<ThrownDagger> {

    private static final org.slf4j.Logger LOGGER =
            org.slf4j.LoggerFactory.getLogger("isekai_life/render");

    /** 只打一次：用来在真机日志里确认「客户端真的在渲染飞刀」，而不是同步/注册失败。 */
    private static boolean loggedFirstRender;

    private final ItemRenderer itemRenderer;

    public ThrownDaggerRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemRenderer = context.getItemRenderer();
    }

    @Override
    public void render(ThrownDagger entity, float entityYaw, float partialTicks,
                       PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        ItemStack stack = entity.getItem();
        if (stack.isEmpty()) {
            return;
        }
        if (!loggedFirstRender) {
            loggedFirstRender = true;
            // 真机排查用：这行出现 = 客户端确实收到了实体并进了渲染器；
            // 只看到服务端 [assassin] 日志却看不到这行，说明是同步/注册问题，不是「太快看不见」。
            LOGGER.info("[render] 首次渲染灾兆飞刀 entityId={} item={}", entity.getId(), stack.getItem());
        }
        poseStack.pushPose();
        // 抬到实体中心附近，再贴着摄像头方向摆平（像原版雪球那样总是正面朝向玩家）
        poseStack.translate(0.0D, 0.12D, 0.0D);
        poseStack.mulPose(this.entityRenderDispatcher.cameraOrientation());
        poseStack.mulPose(Axis.YP.rotationDegrees(180.0F));
        // 再自转 45°：匕首的物品图标是竖直的，斜着飞更像「刀」
        poseStack.mulPose(Axis.ZP.rotationDegrees(45.0F));
        poseStack.scale(0.8F, 0.8F, 0.8F);
        this.itemRenderer.renderStatic(stack, ItemDisplayContext.GROUND, packedLight,
                OverlayTexture.NO_OVERLAY, poseStack, buffer, entity.level(), entity.getId());
        poseStack.popPose();
        super.render(entity, entityYaw, partialTicks, poseStack, buffer, packedLight);
    }

    /** 我们不用 bindTexture（物品模型自带图集），但父类要求实现。 */
    @Override
    public ResourceLocation getTextureLocation(ThrownDagger entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
