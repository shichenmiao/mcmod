package com.example.isekai_life.client.render.boss;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.boss.BossTelegraphZonePacket;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * B-01 通用地面预警渲染器（暴怒 B-02 / 其余七罪 Boss 共用）。
 *
 * <h2>数据流</h2>
 * 服务端通过 {@link BossTelegraphZonePacket} 下发一次预警区；本类在静态初始化时把回调
 * 挂到包上（FORGE 总线自动订阅者加载类时即触发，早于游戏内任何网络包），收到后加入并发队列，
 * 每帧在 {@code RenderLevelStageEvent(AFTER_TRANSLUCENT_BLOCKS)} 里绘制并清理过期项。
 *
 * <h2>四种预警形状（kind）</h2>
 * <ul>
 *   <li>{@code 0}：圆形光圈——外圈高亮边界 + 随蓄能进度由中心向外扩散的内圈填充；</li>
 *   <li>{@code 1}：矩形红框——按 yaw 旋转，边框 + 半透明填充随进度向前延伸；</li>
 *   <li>{@code 2}：1×1 生存光柱——预留白风/色欲的竖直半透明光柱；</li>
 *   <li>{@code 3}：细线/丝线——预留时辰的地面细亮线。</li>
 * </ul>
 *
 * <h2>⚠ 渲染格式的坑</h2>
 * 这里直接用 {@code Tesselator + BufferBuilder + RenderSystem}，而不是
 * {@code RenderType.debugFilledBox()/lines()}：
 * <ul>
 *   <li>{@code RenderType.lines()} 需要 {@code POSITION_COLOR_NORMAL}，漏 normal 会崩；
 *       自己用 {@code DEBUG_LINES + POSITION_COLOR} 没这个问题，也与工程里
 *       {@code MinerWeakpointRenderer} 的已验证写法一致；</li>
 *   <li>所有填充都用 {@code QUADS}（圆形填充也拆成退化四边形），避免额外 shader/格式分支，
 *       在 1.20.1 Forge 47.x 下最稳；</li>
 *   <li>线条统一抬高 {@link #LINE_LIFT}，避免与填充面共面导致深度测试闪烁。</li>
 * </ul>
 *
 * <h2>坐标约定</h2>
 * {@code x,y,z} 是预警区锚点；kind 1/3 从锚点沿 {@code yaw} 前方（本地 +Z）延伸；
 * kind 0 的半径按 {@code max(width, length) * 0.5}（即宽/长按直径理解）计算；
 * kind 2 缺省为 1×1，高度 {@link #PILLAR_HEIGHT}。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BossTelegraphRenderer {

    /** 并发队列：网络回调可能在客户端主线程之外触发，画面线程每帧消费。 */
    private static final Queue<Zone> ZONES = new ConcurrentLinkedQueue<>();

    /** 当前追踪的客户端世界；换世界/重登时清空旧预警，避免跨维度残留。 */
    private static volatile ClientLevel trackedLevel;

    /** 队列上限，防止异常情况下无限堆积。 */
    private static final int MAX_ZONES = 256;

    /** 网格面离地高度（格），避免与地面 z-fighting。 */
    private static final float GROUND_LIFT = 0.03F;

    /** 线条离填充面的额外抬高（格）。 */
    private static final float LINE_LIFT = 0.012F;

    /** 默认警示色（当服务端传 0 时兜底为红色）。 */
    private static final int DEFAULT_COLOR = 0xFFFF3A22;

    /** 生存光柱高度（格）。 */
    private static final float PILLAR_HEIGHT = 3.0F;

    /** 圆形分段数：72 段在常见半径下已看不出折角，顶点量也可控。 */
    private static final int CIRCLE_SEGMENTS = 72;

    static {
        // 静态初始化注册回调：类被 FORGE 总线订阅者扫描加载时即完成，不受客户端初始化顺序影响
        BossTelegraphZonePacket.setClientHandler(BossTelegraphRenderer::enqueue);
    }

    private BossTelegraphRenderer() {
    }

    // ==================================================================
    // 包回调：加入队列
    // ==================================================================

    private static void enqueue(BossTelegraphZonePacket packet) {
        if (packet == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            // 尚未进入世界：丢弃，不留到进世界后突然冒出来
            return;
        }
        resetForLevel(level);

        int duration = Math.max(1, (int) packet.durationTicks());
        int kind = (int) packet.kind();
        long start = level.getGameTime();
        int color = (int) packet.argbColor();
        if (color == 0) {
            color = DEFAULT_COLOR;
        }

        ZONES.add(new Zone(
                kind,
                (double) packet.x(),
                (double) packet.y(),
                (double) packet.z(),
                (float) packet.yaw(),
                (float) packet.width(),
                (float) packet.length(),
                start,
                start + duration,
                duration,
                color));

        while (ZONES.size() > MAX_ZONES) {
            ZONES.poll();
        }
    }

    private static void resetForLevel(ClientLevel level) {
        if (level != trackedLevel) {
            trackedLevel = level;
            ZONES.clear();
        }
    }

    // ==================================================================
    // 渲染入口
    // ==================================================================

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            return;
        }
        resetForLevel(level);

        long tick = level.getGameTime();
        // 自动清理过期项（gameTime >= expireGameTime 即移除）
        ZONES.removeIf(zone -> tick >= zone.expireGameTime());
        if (ZONES.isEmpty()) {
            return;
        }

        double now = tick + (double) event.getPartialTick();
        List<Zone> snapshot = new ArrayList<>(ZONES);
        if (snapshot.isEmpty()) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        Tesselator tesselator = Tesselator.getInstance();
        BufferBuilder builder = tesselator.getBuilder();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        try {
            // ---- 先画半透明填充面 ----
            builder.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
            for (Zone zone : snapshot) {
                pose.pushPose();
                pose.translate(zone.x() - camera.x, zone.y() + GROUND_LIFT - camera.y, zone.z() - camera.z);
                pose.mulPose(Axis.YP.rotationDegrees(-zone.yaw()));
                emitFill(builder, pose.last().pose(), zone, zone.progress(now), now);
                pose.popPose();
            }
            BufferUploader.drawWithShader(builder.end());

            // ---- 再画高亮边框线（在填充面之上） ----
            builder.begin(VertexFormat.Mode.DEBUG_LINES, DefaultVertexFormat.POSITION_COLOR);
            for (Zone zone : snapshot) {
                pose.pushPose();
                pose.translate(zone.x() - camera.x, zone.y() + GROUND_LIFT - camera.y, zone.z() - camera.z);
                pose.mulPose(Axis.YP.rotationDegrees(-zone.yaw()));
                emitLines(builder, pose.last().pose(), zone, zone.progress(now), now);
                pose.popPose();
            }
            BufferUploader.drawWithShader(builder.end());
        } finally {
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
        }
    }

    // ==================================================================
    // 填充面
    // ==================================================================

    private static void emitFill(BufferBuilder builder, Matrix4f matrix, Zone zone, float progress, double now) {
        int color = zone.argbColor();
        float pulse = 0.78F + 0.22F * Mth.sin((float) (now * 0.55D));

        switch (zone.kind()) {
            case 0 -> {
                // 圆形光圈：内圈填充随蓄能进度由中心向外扩散
                float radius = circleRadius(zone.width(), zone.length());
                float fillRadius = radius * progress;
                float alpha = (0.22F + 0.20F * progress) * pulse;
                circleDiscFill(builder, matrix, fillRadius, 0.0F, withAlpha(color, alpha));
                if (progress > 0.9F) {
                    // 蓄满前一瞬整圈微亮，强化「要炸了」的读条感
                    circleDiscFill(builder, matrix, radius, 0.0F, withAlpha(color, 0.10F * pulse));
                }
            }
            case 1 -> {
                // 矩形红框：填充面随进度沿本地 +Z（yaw 前方）延伸
                float width = Math.max(0.2F, zone.width());
                float length = Math.max(0.2F, zone.length());
                float half = width * 0.5F;
                float current = Math.max(0.02F, length * progress);
                int fillColor = withAlpha(color, (0.24F + 0.12F * progress) * pulse);
                quad(builder, matrix,
                        -half, 0.0F, 0.0F,
                        half, 0.0F, 0.0F,
                        half, 0.0F, current,
                        -half, 0.0F, current,
                        fillColor);
            }
            case 2 -> {
                // 竖直半透明光柱：四面侧壁（不含顶/底，保持通透）
                float w = zone.width() > 0.0F ? zone.width() : 1.0F;
                float l = zone.length() > 0.0F ? zone.length() : 1.0F;
                float hw = w * 0.5F;
                float hl = l * 0.5F;
                float h = PILLAR_HEIGHT;
                int fillColor = withAlpha(color, 0.14F * pulse);
                quad(builder, matrix,
                        -hw, 0.0F, -hl, -hw, 0.0F, hl, -hw, h, hl, -hw, h, -hl, fillColor);
                quad(builder, matrix,
                        hw, 0.0F, hl, hw, 0.0F, -hl, hw, h, -hl, hw, h, hl, fillColor);
                quad(builder, matrix,
                        hw, 0.0F, -hl, -hw, 0.0F, -hl, -hw, h, -hl, hw, h, -hl, fillColor);
                quad(builder, matrix,
                        -hw, 0.0F, hl, hw, 0.0F, hl, hw, h, hl, -hw, h, hl, fillColor);
            }
            case 3 -> {
                // 地面细亮线：细长条带
                float length = zone.length() > 0.0F ? zone.length() : Math.max(0.5F, zone.width());
                float half = thinLineWidth(zone.width()) * 0.5F;
                int fillColor = withAlpha(color, 0.55F * pulse);
                quad(builder, matrix,
                        -half, 0.0F, 0.0F,
                        half, 0.0F, 0.0F,
                        half, 0.0F, length,
                        -half, 0.0F, length,
                        fillColor);
            }
            default -> {
                // 未知 kind：仅忽略，不崩
            }
        }
    }

    // ==================================================================
    // 边框线
    // ==================================================================

    private static void emitLines(BufferBuilder builder, Matrix4f matrix, Zone zone, float progress, double now) {
        int color = zone.argbColor();
        float pulse = 0.72F + 0.28F * Mth.sin((float) (now * 0.55D));
        float y = LINE_LIFT;

        switch (zone.kind()) {
            case 0 -> {
                // 外圈高亮边界（双圈加粗视觉）+ 蓄能前沿圆环
                float radius = circleRadius(zone.width(), zone.length());
                circleRing(builder, matrix, radius, y, withAlpha(color, 1.0F));
                circleRing(builder, matrix, Math.max(0.01F, radius - 0.07F), y, withAlpha(color, 0.55F));
                float charge = radius * progress;
                if (charge > 0.02F) {
                    circleRing(builder, matrix, charge, y, withAlpha(color, 0.85F * pulse));
                }
            }
            case 1 -> {
                float width = Math.max(0.2F, zone.width());
                float length = Math.max(0.2F, zone.length());
                float half = width * 0.5F;

                // 最终范围淡轮廓：提前告诉玩家这一刀会打到哪里
                int ghost = withAlpha(color, 0.25F);
                line(builder, matrix, -half, y, 0.0F, -half, y, length, ghost);
                line(builder, matrix, half, y, 0.0F, half, y, length, ghost);
                line(builder, matrix, -half, y, length, half, y, length, ghost);

                // 当前已蓄能的矩形边框
                float current = Math.max(0.02F, length * progress);
                line(builder, matrix, -half, y, 0.0F, half, y, 0.0F, withAlpha(color, 1.0F));
                line(builder, matrix, -half, y, 0.0F, -half, y, current, withAlpha(color, 1.0F));
                line(builder, matrix, half, y, 0.0F, half, y, current, withAlpha(color, 1.0F));
                line(builder, matrix, -half, y, current, half, y, current, withAlpha(color, 0.85F + 0.15F * pulse));
            }
            case 2 -> {
                float w = zone.width() > 0.0F ? zone.width() : 1.0F;
                float l = zone.length() > 0.0F ? zone.length() : 1.0F;
                float hw = w * 0.5F;
                float hl = l * 0.5F;
                float h = PILLAR_HEIGHT;
                int edge = withAlpha(color, 0.95F);

                // 底框
                line(builder, matrix, -hw, y, -hl, hw, y, -hl, edge);
                line(builder, matrix, hw, y, -hl, hw, y, hl, edge);
                line(builder, matrix, hw, y, hl, -hw, y, hl, edge);
                line(builder, matrix, -hw, y, hl, -hw, y, -hl, edge);
                // 顶框
                line(builder, matrix, -hw, h, -hl, hw, h, -hl, edge);
                line(builder, matrix, hw, h, -hl, hw, h, hl, edge);
                line(builder, matrix, hw, h, hl, -hw, h, hl, edge);
                line(builder, matrix, -hw, h, hl, -hw, h, -hl, edge);
                // 四条竖棱
                line(builder, matrix, -hw, y, -hl, -hw, h, -hl, edge);
                line(builder, matrix, hw, y, -hl, hw, h, -hl, edge);
                line(builder, matrix, hw, y, hl, hw, h, hl, edge);
                line(builder, matrix, -hw, y, hl, -hw, h, hl, edge);
            }
            case 3 -> {
                float length = zone.length() > 0.0F ? zone.length() : Math.max(0.5F, zone.width());
                float half = thinLineWidth(zone.width()) * 0.5F;
                // 中央亮线 + 两侧细边
                line(builder, matrix, 0.0F, y + 0.01F, 0.0F, 0.0F, y + 0.01F, length, withAlpha(color, 1.0F));
                line(builder, matrix, -half, y, 0.0F, -half, y, length, withAlpha(color, 0.75F));
                line(builder, matrix, half, y, 0.0F, half, y, length, withAlpha(color, 0.75F));
                line(builder, matrix, -half, y, length, half, y, length, withAlpha(color, 0.9F));
            }
            default -> {
                // 未知 kind：仅忽略
            }
        }
    }

    // ==================================================================
    // 几何/颜色工具
    // ==================================================================

    private static void quad(BufferBuilder builder, Matrix4f matrix,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float x4, float y4, float z4,
                             int color) {
        builder.vertex(matrix, x1, y1, z1).color(color).endVertex();
        builder.vertex(matrix, x2, y2, z2).color(color).endVertex();
        builder.vertex(matrix, x3, y3, z3).color(color).endVertex();
        builder.vertex(matrix, x4, y4, z4).color(color).endVertex();
    }

    private static void line(BufferBuilder builder, Matrix4f matrix,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             int color) {
        builder.vertex(matrix, x1, y1, z1).color(color).endVertex();
        builder.vertex(matrix, x2, y2, z2).color(color).endVertex();
    }

    /**
     * 圆盘填充。拆成 {@code QUADS} 三角形扇：每次用 (圆心, 边点i, 边点i+1, 圆心)，
     * 第二个三角形退化为零面积，只渲染前一个——不引入新的 VertexFormat.Mode 分支。
     */
    private static void circleDiscFill(BufferBuilder builder, Matrix4f matrix,
                                       float radius, float y, int color) {
        if (radius <= 0.01F) {
            return;
        }
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            double a0 = Math.PI * 2.0D * i / CIRCLE_SEGMENTS;
            double a1 = Math.PI * 2.0D * (i + 1) / CIRCLE_SEGMENTS;
            float x0 = (float) (Math.cos(a0) * radius);
            float z0 = (float) (Math.sin(a0) * radius);
            float x1 = (float) (Math.cos(a1) * radius);
            float z1 = (float) (Math.sin(a1) * radius);
            builder.vertex(matrix, 0.0F, y, 0.0F).color(color).endVertex();
            builder.vertex(matrix, x0, y, z0).color(color).endVertex();
            builder.vertex(matrix, x1, y, z1).color(color).endVertex();
            builder.vertex(matrix, 0.0F, y, 0.0F).color(color).endVertex();
        }
    }

    private static void circleRing(BufferBuilder builder, Matrix4f matrix,
                                   float radius, float y, int color) {
        if (radius <= 0.005F) {
            return;
        }
        float prevX = radius;
        float prevZ = 0.0F;
        for (int i = 1; i <= CIRCLE_SEGMENTS; i++) {
            double angle = Math.PI * 2.0D * i / CIRCLE_SEGMENTS;
            float x = (float) (Math.cos(angle) * radius);
            float z = (float) (Math.sin(angle) * radius);
            line(builder, matrix, prevX, y, prevZ, x, y, z, color);
            prevX = x;
            prevZ = z;
        }
    }

    /** 圆形预警半径：宽/长按直径理解，取较大者的一半。 */
    private static float circleRadius(float width, float length) {
        float diameter = Math.max(width, length);
        return Math.max(0.3F, diameter * 0.5F);
    }

    /** 细线宽度：缺省 0.12 格，限制在 [0.04, 1.0] 以免糊成一大片或看不见。 */
    private static float thinLineWidth(float width) {
        if (width <= 0.0F) {
            return 0.12F;
        }
        return Mth.clamp(width, 0.04F, 1.0F);
    }

    /** 按倍率缩放 alpha；alpha 为 0 时视为不透明（兼容服务端只传 RGB 的情况）。 */
    private static int withAlpha(int argb, float alphaScale) {
        int alpha = (argb >>> 24) & 0xFF;
        if (alpha == 0) {
            alpha = 0xFF;
        }
        int outAlpha = Mth.clamp((int) (alpha * alphaScale), 0, 255);
        return (outAlpha << 24) | (argb & 0x00FFFFFF);
    }

    // ==================================================================
    // 队列元素
    // ==================================================================

    private record Zone(int kind, double x, double y, double z, float yaw,
                        float width, float length,
                        long startGameTime, long expireGameTime, int totalTicks,
                        int argbColor) {

        /** 蓄能进度 [0, 1]，带渲染 partialTick 做帧间平滑。 */
        float progress(double nowWithPartial) {
            if (totalTicks <= 0) {
                return 1.0F;
            }
            return Mth.clamp((float) ((nowWithPartial - startGameTime) / totalTicks), 0.0F, 1.0F);
        }
    }
}
