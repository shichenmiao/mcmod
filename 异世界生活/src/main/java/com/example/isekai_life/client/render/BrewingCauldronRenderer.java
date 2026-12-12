package com.example.isekai_life.client.render;

import com.example.isekai_life.brewing.BrewingCauldronBlock;
import com.example.isekai_life.brewing.BrewingCauldronBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

/**
 * 炼药锅水面渲染器：每帧现画一层带染色的水面。
 *
 * <h2>为什么不用 BlockColors（上一版的做法）</h2>
 * 方块染色是在<b>区块网格烘焙</b>时算的，那一刻传给 {@code BlockColor} 的是
 * {@code RenderChunkRegion}——它只有方块状态，<b>没有 BlockEntity</b>。
 * 于是「按坐标查锅里是什么药水」永远查不到，颜色永远回落到默认水蓝。
 * 另外原版 {@code sendBlockUpdated} 不会下发 BlockEntity 数据包，客户端连颜色都收不到。
 *
 * <p>改成 BlockEntityRenderer 之后这两个问题一起消失：颜色直接从 BE 字段读，
 * 每帧重画，不需要重建区块网格，也不依赖任何烘焙时机。</p>
 *
 * <h2>水面高度为什么从 BE 读而不是 blockstate</h2>
 * 「等量降低」要按瓶数折算（3 瓶锅每瓶降一档；6 瓶锅每瓶降半档），
 * 三档 blockstate 只能表达「满/半/浅」的显示，装瓶逻辑与显示解耦更简单：
 * 逻辑读 {@code hasPotion()/servings()}，显示读 {@code batch()/servings()}（随数据包同步）。
 *
 * <h2>为什么用 entityTranslucent</h2>
 * 原版 {@code water_still} 是半透明动画贴图（alpha 180），必须走 translucent 层；
 * 而 {@code entityTranslucent} 关掉了背面剔除，省得为「俯视四边形的绕序」赌一次——
 * 绕序写反的表现是「水面彻底看不见」，很难和「没渲染」区分。</p>
 */
public class BrewingCauldronRenderer implements BlockEntityRenderer<BrewingCauldronBlockEntity> {

    private static final ResourceLocation WATER_STILL =
            new ResourceLocation("minecraft", "block/water_still");

    /** 与原版模板一致：内壁 2..14；水面高度按剩余瓶数取原版三档（9/12/15）。 */
    private static final float INSET = 2.0F / 16.0F;
    private static final float WATER_Y_FULL = 15.0F / 16.0F;
    private static final float WATER_Y_MID = 12.0F / 16.0F;
    private static final float WATER_Y_LOW = 9.0F / 16.0F;

    /** 没投药效剂时的水色（原版水蓝）。 */
    private static final int DEFAULT_WATER_COLOR = 0x3F76E4;

    public BrewingCauldronRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public void render(BrewingCauldronBlockEntity cauldron, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffers, int packedLight, int packedOverlay) {
        BlockState state = cauldron.getBlockState();
        if (!(state.getBlock() instanceof BrewingCauldronBlock) || !state.getValue(BrewingCauldronBlock.WATER)) {
            return;
        }
        if (cauldron.getLevel() == null) {
            return;
        }

        // 水面高度 = 剩余瓶数折算的原版三档水位。未成锅（batch=0）视为满水；
        // servings/batch 由 BlockEntity 数据包同步过来（见 getUpdateTag）。
        int level = cauldron.batch() > 0
                ? com.example.isekai_life.brewing.BrewingRules.displayLevel(
                        cauldron.batch(), cauldron.batch() - cauldron.servings())
                : 3;
        float waterY = switch (level) {
            case 2 -> WATER_Y_MID;
            case 1 -> WATER_Y_LOW;
            default -> WATER_Y_FULL;
        };

        TextureAtlasSprite sprite = Minecraft.getInstance()
                .getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(WATER_STILL);
        int color = cauldron.brewColor() == 0 ? DEFAULT_WATER_COLOR : cauldron.brewColor();
        float red = ((color >> 16) & 0xFF) / 255.0F;
        float green = ((color >> 8) & 0xFF) / 255.0F;
        float blue = (color & 0xFF) / 255.0F;

        VertexConsumer consumer = buffers.getBuffer(RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS));
        Matrix4f pose = poseStack.last().pose();

        float x0 = INSET;
        float x1 = 1.0F - INSET;
        float z0 = INSET;
        float z1 = 1.0F - INSET;
        float u0 = sprite.getU0();
        float u1 = sprite.getU1();
        float v0 = sprite.getV0();
        float v1 = sprite.getV1();

        // 顺时针绕一圈即可：entityTranslucent 不做背面剔除，绕序只影响三角形扇形是否闭合
        quad(consumer, pose, x0, x1, z0, z1, waterY, u0, u1, v0, v1, red, green, blue,
                packedLight, packedOverlay);
    }

    private static void quad(VertexConsumer consumer, Matrix4f pose, float x0, float x1,
                             float z0, float z1, float y, float u0, float u1, float v0, float v1,
                             float red, float green, float blue, int light, int overlay) {
        vertex(consumer, pose, x0, y, z0, u0, v0, red, green, blue, light, overlay);
        vertex(consumer, pose, x1, y, z0, u1, v0, red, green, blue, light, overlay);
        vertex(consumer, pose, x1, y, z1, u1, v1, red, green, blue, light, overlay);
        vertex(consumer, pose, x0, y, z1, u0, v1, red, green, blue, light, overlay);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose, float x, float y, float z,
                               float u, float v, float red, float green, float blue,
                               int light, int overlay) {
        consumer.vertex(pose, x, y, z)
                .color(red, green, blue, 1.0F)
                .uv(u, v)
                .overlayCoords(overlay)
                .uv2(light)
                .normal(0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    /** 同区块内多口锅共用一个渲染器，不需要额外剔除。 */
    @Override
    public boolean shouldRenderOffScreen(BrewingCauldronBlockEntity blockEntity) {
        return false;
    }
}
