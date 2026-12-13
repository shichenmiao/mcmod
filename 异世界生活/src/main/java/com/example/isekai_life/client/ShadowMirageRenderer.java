package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 刺客「影舞」的虚影渲染：在玩家周围画一圈半透明紫影。
 *
 * <h2>为什么不用「生成真实体」</h2>
 * 影舞的虚影只要「看起来有几个分身」就够了，不需要碰撞箱、AI、仇恨、血量、同步。
 * 一旦生成实体，就要处理：服务端生成 / 客户端只读、销毁时机、传送、跨维度、掉落物、
 * 被别的模组当成真玩家（NPC 模组、任务模组会去交互）。这些成本远超收益，
 * 而且任何一处漏掉都是「下线后留下一个影子」这类脏数据。所以这里<b>零实体创建</b>：
 * 直接复用当前玩家的模型，在渲染阶段偏移几次。
 *
 * <h2>姿态为什么是「复制」而不是「新动画」</h2>
 * 虚影如果自己播一套动作，会和本体错拍，看起来像五个不同的人在原地乱挥。
 * 正确观感是「残影」：<b>与本体完全同姿态</b>，只有位置与颜色不同。
 * 所以 {@link PlayerModel#setupAnim} 用与本体一致的四个参数（walk position/speed、ageInTicks、
 * 头偏航/俯仰），不额外加相位偏移。
 *
 * <h2>为什么挂在 {@code RenderPlayerEvent.Post}</h2>
 * Pre 阶段本体还没画完，此时插画会被本体的深度写覆盖（半透明先画、本体后画，虚影会被吞掉）。
 * Post 时本体已就绪，模型姿态与光照参数也都拿到了，直接补画即可。
 *
 * <h2>防重入守卫</h2>
 * 某些模组会在渲染事件里再触发一次渲染（截图、镜像、第三人称复制）。没有守卫的话，
 * 虚影渲染里再次进入本方法会指数级放大——5 个 → 25 个 → 125 个，一帧卡死。
 * {@link #renderingMirage} 是静态布尔，进入前判、finally 里复位。
 *
 * <h2>数值</h2>
 * 环形半径 1.15 格（比玩家宽度 0.6 多一点，既不会和本体重叠，也不会飘到隔壁方块），
 * 颜色 {@code r=0.45 g=0.18 b=0.75 a=0.42}：紫偏蓝、半透明。用玩家自己的皮肤贴图染色，
 * 所以「穿什么甲、长什么发型」的轮廓是对的，只是整体蒙了一层紫。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ShadowMirageRenderer {

    /** 虚影环绕半径（格）。 */
    private static final float RING_RADIUS = 1.15F;

    private static final float TINT_R = 0.45F;
    private static final float TINT_G = 0.18F;
    private static final float TINT_B = 0.75F;
    private static final float TINT_A = 0.42F;

    /** 玩家模型的整体缩放（原版 {@code PlayerRenderer#scale} 用的就是 15/16）。 */
    private static final float PLAYER_SCALE = 0.9375F;

    /** 模型坐标系的脚底对齐偏移（原版 {@code LivingEntityRenderer} 的 -1.501）。 */
    private static final float FOOT_OFFSET = -1.501F;

    /** 防重入：渲染虚影时又被别的模组触发一次本事件。 */
    private static boolean renderingMirage;

    private ShadowMirageRenderer() {
    }

    @SubscribeEvent
    public static void onRenderPlayerPost(RenderPlayerEvent.Post event) {
        if (renderingMirage) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        // getEntity() 的静态返回类型是 Player（Forge 这里没收窄到 AbstractClientPlayer），
        // 直接赋值会类型不兼容。用 instanceof 模式匹配一次做两件事：类型收窄 + 排除非客户端玩家。
        // 模式变量 player 在「负条件 + 立即 return」之后仍然有效（Java 16+ 的 flow scoping）。
        if (!(event.getEntity() instanceof AbstractClientPlayer player)) {
            return;
        }
        // 只给「本地玩家自己」画：别的玩家的影舞由他们自己的客户端渲染，这里不越权
        if (player != minecraft.player) {
            return;
        }
        if (!ClientAssassinComboData.isShadowDancing()) {
            return;
        }
        int mirages = ClientAssassinComboData.getMirageCount();
        if (mirages <= 0) {
            return;
        }

        PlayerRenderer renderer = event.getRenderer();
        PlayerModel<AbstractClientPlayer> model = renderer.getModel();
        if (model == null) {
            return;
        }

        PoseStack poseStack = event.getPoseStack();
        MultiBufferSource buffer = event.getMultiBufferSource();
        int packedLight = event.getPackedLight();
        float partialTick = event.getPartialTick();

        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float headYaw = Mth.rotLerp(partialTick, player.yHeadRotO, player.yHeadRot) - bodyYaw;
        float headPitch = Mth.lerp(partialTick, player.xRotO, player.getXRot());
        float limbSwing = player.walkAnimation.position(partialTick);
        float limbSwingAmount = player.walkAnimation.speed(partialTick);
        float ageInTicks = (float) player.tickCount + partialTick;

        renderingMirage = true;
        try {
            // 同一张皮肤贴图 + 半透明渲染类型：模型自己会按 UV 取到对应的皮肤区域
            VertexConsumer consumer = buffer.getBuffer(
                    RenderType.entityTranslucent(player.getSkinTextureLocation()));

            // 模型姿态的公共参数只设一次（循环里 setupAnim 会重算关节旋转）
            model.attackTime = player.getAttackAnim(partialTick);
            model.riding = player.isPassenger();
            model.young = player.isBaby();

            for (int i = 0; i < mirages; i++) {
                double angle = Math.PI * 2.0D * i / mirages;
                float offsetX = (float) (Mth.cos((float) angle) * RING_RADIUS);
                float offsetZ = (float) (Mth.sin((float) angle) * RING_RADIUS);

                poseStack.pushPose();
                // ① 在实体原点做环形偏移（此时坐标系还是世界方向）
                poseStack.translate(offsetX, 0.0D, offsetZ);
                // ② 朝向与本体一致（180 - bodyYaw 是原版 LivingEntityRenderer 的口径）
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0F - bodyYaw));
                // ③ 模型坐标系（Y 轴向下为模型内部约定）
                poseStack.scale(-1.0F, -1.0F, 1.0F);
                poseStack.scale(PLAYER_SCALE, PLAYER_SCALE, PLAYER_SCALE);
                poseStack.translate(0.0D, FOOT_OFFSET, 0.0D);

                // 与本体同一姿态：不额外加相位，保证是「残影」而不是「五个各跳各的」
                model.setupAnim(player, limbSwing, limbSwingAmount, ageInTicks, headYaw, headPitch);
                model.renderToBuffer(poseStack, consumer, packedLight,
                        OverlayTexture.NO_OVERLAY, TINT_R, TINT_G, TINT_B, TINT_A);

                poseStack.popPose();
            }
        } finally {
            renderingMirage = false;
        }
    }
}
