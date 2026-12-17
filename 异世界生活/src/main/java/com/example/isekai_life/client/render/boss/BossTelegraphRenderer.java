package com.example.isekai_life.client.render.boss;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.boss.BossTelegraphZonePacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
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
 * <h2>五种预警形状（kind）</h2>
 * <ul>
 *   <li>{@code 0}：圆形光圈——外圈高亮边界 + 随蓄能进度由中心向外扩散的内圈填充；</li>
 *   <li>{@code 1}：矩形红框——按 yaw 旋转，边框 + 半透明填充随进度向前延伸；</li>
 *   <li>{@code 2}：1×1 生存光柱——预留白风/色欲的竖直半透明光柱；</li>
 *   <li>{@code 3}：细线/丝线——预留时辰的地面细亮线；</li>
 *   <li>{@code 4}：扇形——{@code width} 为总张角（度，缺省 90），{@code length} 为半径；
 *       沿本地 +Z（yaw 正前方）对称展开，填充由中心向外扩散，带外弧/侧边/蓄能前沿。</li>
 * </ul>
 *
 * <h2>光影安全渲染（NEW_ENTITY + RenderType）</h2>
 * 不再使用 {@code Tesselator + BufferUploader.drawWithShader} 与 {@code DEBUG_LINES}：
 * <ul>
 *   <li>统一取 {@code minecraft.renderBuffers().bufferSource()} 的
 *       {@code RenderType.entityTranslucent(WHITE_TEXTURE)} 缓冲，使用完整 {@code NEW_ENTITY}
 *       顶点格式（position/color/uv/overlay/lightmap/normal），各光影模组对这条原版实体管线兼容更好；</li>
 *   <li>1.20.1 的 {@code entityTranslucent} 本身带 {@code NO_CULL}，单面即可双面可见；
 *       所有顶点统一法线 {@code (0, 1, 0)}，避免光照方向闪烁；</li>
 *   <li>所有边框线（圆环、矩形框、光柱棱、细线、扇形边界）都用细长 Quad 条带（线宽
 *       {@link #LINE_WIDTH}）拼出，不依赖 lines 图元；</li>
 *   <li>线条统一抬高 {@link #LINE_LIFT}，避免与填充面共面导致深度测试闪烁。</li>
 * </ul>
 *
 * <h2>坐标约定</h2>
 * {@code x,y,z} 是预警区锚点；kind 1/3/4 从锚点沿 {@code yaw} 前方（本地 +Z）延伸；
 * kind 0 的半径按 {@code max(width, length) * 0.5}（即宽/长按直径理解）计算；
 * kind 2 缺省为 1×1，高度 {@link #PILLAR_HEIGHT}。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BossTelegraphRenderer {

    /** 纯白不透明 2×2 RGBA 贴图，供 NEW_ENTITY 顶点格式采样并乘以顶点色。 */
    private static final ResourceLocation WHITE_TEXTURE =
            new ResourceLocation(IsekaiLife.MOD_ID, "textures/misc/telegraph_white.png");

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

    /** 边框 Quad 条带统一线宽（格）。 */
    private static final float LINE_WIDTH = 0.06F;

    /** 默认警示色（当服务端传 0 时兜底为红色）。 */
    private static final int DEFAULT_COLOR = 0xFFFF3A22;

    /** 生存光柱高度（格）。 */
    private static final float PILLAR_HEIGHT = 3.0F;

    /** 圆形分段数：72 段在常见半径下已看不出折角，顶点量也可控。 */
    private static final int CIRCLE_SEGMENTS = 72;

    /** 扇形预警协议 kind（直接引用网络包常量）。 */
    private static final int KIND_SECTOR = BossTelegraphZonePacket.KIND_SECTOR;

    /** 扇形每段约 5°，兼顾弧线平滑与顶点数。 */
    private static final float SECTOR_DEGREES_PER_SEGMENT = 5.0F;

    /** 扇形缺省总张角（度）。 */
    private static final float DEFAULT_SECTOR_ANGLE = 90.0F;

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

        // 光影安全：走原版实体半透明 RenderType（NEW_ENTITY 完整顶点格式，内置 NO_CULL）
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        RenderType renderType = RenderType.entityTranslucent(WHITE_TEXTURE);
        VertexConsumer vc = buffers.getBuffer(renderType);
        try {
            // ---- 先写半透明填充面 ----
            for (Zone zone : snapshot) {
                pose.pushPose();
                pose.translate(zone.x() - camera.x, zone.y() + GROUND_LIFT - camera.y, zone.z() - camera.z);
                pose.mulPose(Axis.YP.rotationDegrees(-zone.yaw()));
                emitFill(vc, pose.last().pose(), pose.last().normal(), zone, zone.progress(now), now);
                pose.popPose();
            }

            // ---- 再写高亮边框 Quad 条带（抬高 LINE_LIFT，在填充面之上） ----
            for (Zone zone : snapshot) {
                pose.pushPose();
                pose.translate(zone.x() - camera.x, zone.y() + GROUND_LIFT - camera.y, zone.z() - camera.z);
                pose.mulPose(Axis.YP.rotationDegrees(-zone.yaw()));
                emitLines(vc, pose.last().pose(), pose.last().normal(), zone, zone.progress(now), now);
                pose.popPose();
            }
        } finally {
            // 所有 Zone 写完后统一提交本 RenderType
            buffers.endBatch(renderType);
        }
    }

    // ==================================================================
    // 填充面
    // ==================================================================

    private static void emitFill(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                                 Zone zone, float progress, double now) {
        int color = zone.argbColor();
        float pulse = 0.78F + 0.22F * Mth.sin((float) (now * 0.55D));

        switch (zone.kind()) {
            case 0 -> {
                // 圆形光圈：内圈填充随蓄能进度由中心向外扩散
                float radius = circleRadius(zone.width(), zone.length());
                float fillRadius = radius * progress;
                float alpha = (0.22F + 0.20F * progress) * pulse;
                circleDiscFill(vc, matrix, normalMatrix, fillRadius, 0.0F, withAlpha(color, alpha));
                if (progress > 0.9F) {
                    // 蓄满前一瞬整圈微亮，强化「要炸了」的读条感
                    circleDiscFill(vc, matrix, normalMatrix, radius, 0.0F, withAlpha(color, 0.10F * pulse));
                }
            }
            case 1 -> {
                // 矩形红框：填充面随进度沿本地 +Z（yaw 前方）延伸
                float width = Math.max(0.2F, zone.width());
                float length = Math.max(0.2F, zone.length());
                float half = width * 0.5F;
                float current = Math.max(0.02F, length * progress);
                int fillColor = withAlpha(color, (0.24F + 0.12F * progress) * pulse);
                quad(vc, matrix, normalMatrix,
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
                quad(vc, matrix, normalMatrix,
                        -hw, 0.0F, -hl, -hw, 0.0F, hl, -hw, h, hl, -hw, h, -hl, fillColor);
                quad(vc, matrix, normalMatrix,
                        hw, 0.0F, hl, hw, 0.0F, -hl, hw, h, -hl, hw, h, hl, fillColor);
                quad(vc, matrix, normalMatrix,
                        hw, 0.0F, -hl, -hw, 0.0F, -hl, -hw, h, -hl, hw, h, -hl, fillColor);
                quad(vc, matrix, normalMatrix,
                        -hw, 0.0F, hl, hw, 0.0F, hl, hw, h, hl, -hw, h, hl, fillColor);
            }
            case 3 -> {
                // 地面细亮线：细长条带
                float length = zone.length() > 0.0F ? zone.length() : Math.max(0.5F, zone.width());
                float half = thinLineWidth(zone.width()) * 0.5F;
                int fillColor = withAlpha(color, 0.55F * pulse);
                quad(vc, matrix, normalMatrix,
                        -half, 0.0F, 0.0F,
                        half, 0.0F, 0.0F,
                        half, 0.0F, length,
                        -half, 0.0F, length,
                        fillColor);
            }
            case KIND_SECTOR -> {
                // 扇形填充：以 +Z 为中心对称展开，半径随 progress 由中心向外扩散
                float totalAngle = sectorTotalAngle(zone.width());
                float halfAngleRad = (float) Math.toRadians(totalAngle * 0.5F);
                float radius = sectorRadius(zone.length());
                float fillRadius = radius * progress;
                float alpha = (0.22F + 0.20F * progress) * pulse;
                sectorDiscFill(vc, matrix, normalMatrix, fillRadius,
                        -halfAngleRad, halfAngleRad, sectorSegments(totalAngle),
                        0.0F, withAlpha(color, alpha));
            }
            default -> {
                // 未知 kind：仅忽略，不崩
            }
        }
    }

    // ==================================================================
    // 边框（全部为细长 Quad 条带）
    // ==================================================================

    private static void emitLines(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                                  Zone zone, float progress, double now) {
        int color = zone.argbColor();
        float pulse = 0.72F + 0.28F * Mth.sin((float) (now * 0.55D));
        float y = LINE_LIFT;

        switch (zone.kind()) {
            case 0 -> {
                // 外圈高亮边界（双圈加粗视觉）+ 蓄能前沿圆环
                float radius = circleRadius(zone.width(), zone.length());
                circleRing(vc, matrix, normalMatrix, radius, y, withAlpha(color, 1.0F));
                circleRing(vc, matrix, normalMatrix, Math.max(0.01F, radius - 0.07F), y,
                        withAlpha(color, 0.55F));
                float charge = radius * progress;
                if (charge > 0.02F) {
                    circleRing(vc, matrix, normalMatrix, charge, y, withAlpha(color, 0.85F * pulse));
                }
            }
            case 1 -> {
                float width = Math.max(0.2F, zone.width());
                float length = Math.max(0.2F, zone.length());
                float half = width * 0.5F;

                // 最终范围淡轮廓：提前告诉玩家这一刀会打到哪里
                int ghost = withAlpha(color, 0.25F);
                groundLine(vc, matrix, normalMatrix, -half, 0.0F, -half, length, y, LINE_WIDTH, ghost);
                groundLine(vc, matrix, normalMatrix, half, 0.0F, half, length, y, LINE_WIDTH, ghost);
                groundLine(vc, matrix, normalMatrix, -half, length, half, length, y, LINE_WIDTH, ghost);

                // 当前已蓄能的矩形边框
                float current = Math.max(0.02F, length * progress);
                groundLine(vc, matrix, normalMatrix, -half, 0.0F, half, 0.0F, y, LINE_WIDTH,
                        withAlpha(color, 1.0F));
                groundLine(vc, matrix, normalMatrix, -half, 0.0F, -half, current, y, LINE_WIDTH,
                        withAlpha(color, 1.0F));
                groundLine(vc, matrix, normalMatrix, half, 0.0F, half, current, y, LINE_WIDTH,
                        withAlpha(color, 1.0F));
                groundLine(vc, matrix, normalMatrix, -half, current, half, current, y, LINE_WIDTH,
                        withAlpha(color, 0.85F + 0.15F * pulse));
            }
            case 2 -> {
                float w = zone.width() > 0.0F ? zone.width() : 1.0F;
                float l = zone.length() > 0.0F ? zone.length() : 1.0F;
                float hw = w * 0.5F;
                float hl = l * 0.5F;
                float h = PILLAR_HEIGHT;
                int edge = withAlpha(color, 0.95F);

                // 底框
                groundLine(vc, matrix, normalMatrix, -hw, -hl, hw, -hl, y, LINE_WIDTH, edge);
                groundLine(vc, matrix, normalMatrix, hw, -hl, hw, hl, y, LINE_WIDTH, edge);
                groundLine(vc, matrix, normalMatrix, hw, hl, -hw, hl, y, LINE_WIDTH, edge);
                groundLine(vc, matrix, normalMatrix, -hw, hl, -hw, -hl, y, LINE_WIDTH, edge);
                // 顶框
                groundLine(vc, matrix, normalMatrix, -hw, -hl, hw, -hl, h, LINE_WIDTH, edge);
                groundLine(vc, matrix, normalMatrix, hw, -hl, hw, hl, h, LINE_WIDTH, edge);
                groundLine(vc, matrix, normalMatrix, hw, hl, -hw, hl, h, LINE_WIDTH, edge);
                groundLine(vc, matrix, normalMatrix, -hw, hl, -hw, -hl, h, LINE_WIDTH, edge);
                // 四条竖棱
                pillarEdge(vc, matrix, normalMatrix, -hw, -hl, y, h, edge);
                pillarEdge(vc, matrix, normalMatrix, hw, -hl, y, h, edge);
                pillarEdge(vc, matrix, normalMatrix, hw, hl, y, h, edge);
                pillarEdge(vc, matrix, normalMatrix, -hw, hl, y, h, edge);
            }
            case 3 -> {
                float length = zone.length() > 0.0F ? zone.length() : Math.max(0.5F, zone.width());
                float half = thinLineWidth(zone.width()) * 0.5F;
                // 中央亮线 + 两侧细边 + 末端横线
                groundLine(vc, matrix, normalMatrix, 0.0F, 0.0F, 0.0F, length, y + 0.01F, LINE_WIDTH,
                        withAlpha(color, 1.0F));
                groundLine(vc, matrix, normalMatrix, -half, 0.0F, -half, length, y, LINE_WIDTH,
                        withAlpha(color, 0.75F));
                groundLine(vc, matrix, normalMatrix, half, 0.0F, half, length, y, LINE_WIDTH,
                        withAlpha(color, 0.75F));
                groundLine(vc, matrix, normalMatrix, -half, length, half, length, y, LINE_WIDTH,
                        withAlpha(color, 0.9F));
            }
            case KIND_SECTOR -> {
                float totalAngle = sectorTotalAngle(zone.width());
                float halfAngleRad = (float) Math.toRadians(totalAngle * 0.5F);
                float radius = sectorRadius(zone.length());
                int segments = sectorSegments(totalAngle);

                // 外弧线（半径 = radius）
                arcStrip(vc, matrix, normalMatrix, radius, -halfAngleRad, halfAngleRad,
                        segments, y, LINE_WIDTH, withAlpha(color, 1.0F));

                // 两条侧边线：原点 → 左右端点
                float sideX = Mth.sin(halfAngleRad) * radius;
                float sideZ = Mth.cos(halfAngleRad) * radius;
                groundLine(vc, matrix, normalMatrix, 0.0F, 0.0F, -sideX, sideZ, y, LINE_WIDTH,
                        withAlpha(color, 1.0F));
                groundLine(vc, matrix, normalMatrix, 0.0F, 0.0F, sideX, sideZ, y, LINE_WIDTH,
                        withAlpha(color, 1.0F));

                // 蓄能前沿弧线（半径 = radius * progress）
                float charge = radius * progress;
                if (charge > 0.02F) {
                    arcStrip(vc, matrix, normalMatrix, charge, -halfAngleRad, halfAngleRad,
                            segments, y, LINE_WIDTH, withAlpha(color, 0.85F * pulse));
                }
            }
            default -> {
                // 未知 kind：仅忽略
            }
        }
    }

    // ==================================================================
    // 几何/颜色工具（完整 NEW_ENTITY 顶点）
    // ==================================================================

    /**
     * 写入一个完整 NEW_ENTITY 顶点：position / color / uv / overlay / lightmap / normal。
     * 纯白贴图任取 (0.5, 0.5)，颜色由顶点色决定；法线统一 (0, 1, 0)。
     */
    private static void vertex(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                               float x, float y, float z,
                               float r, float g, float b, float a) {
        vc.vertex(matrix, x, y, z)
                .color(r, g, b, a)
                .uv(0.5F, 0.5F)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(LightTexture.FULL_BRIGHT)
                .normal(normalMatrix, 0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    private static void quad(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                             float x1, float y1, float z1,
                             float x2, float y2, float z2,
                             float x3, float y3, float z3,
                             float x4, float y4, float z4,
                             int argb) {
        float a = ((argb >>> 24) & 0xFF) / 255.0F;
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        vertex(vc, matrix, normalMatrix, x1, y1, z1, r, g, b, a);
        vertex(vc, matrix, normalMatrix, x2, y2, z2, r, g, b, a);
        vertex(vc, matrix, normalMatrix, x3, y3, z3, r, g, b, a);
        vertex(vc, matrix, normalMatrix, x4, y4, z4, r, g, b, a);
    }

    /** 地面水平条带：两点 (x1,z1)-(x2,z2) 在 XZ 平面按线段法向向两侧各展开 width/2。 */
    private static void groundLine(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                                   float x1, float z1, float x2, float z2,
                                   float y, float width, int color) {
        float dx = x2 - x1;
        float dz = z2 - z1;
        float lenSq = dx * dx + dz * dz;
        if (lenSq < 1.0E-6F) {
            return;
        }
        float invLen = (float) (1.0D / Math.sqrt(lenSq));
        float half = width * 0.5F;
        float ox = -dz * invLen * half;
        float oz = dx * invLen * half;
        quad(vc, matrix, normalMatrix,
                x1 + ox, y, z1 + oz,
                x1 - ox, y, z1 - oz,
                x2 - ox, y, z2 - oz,
                x2 + ox, y, z2 + oz,
                color);
    }

    /** 竖直光柱棱：十字双面（沿 X 展宽 + 沿 Z 展宽），从任意水平角度都能看到厚度。 */
    private static void pillarEdge(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                                   float x, float z, float yBottom, float yTop, int color) {
        float half = LINE_WIDTH * 0.5F;
        quad(vc, matrix, normalMatrix,
                x - half, yBottom, z,
                x + half, yBottom, z,
                x + half, yTop, z,
                x - half, yTop, z,
                color);
        quad(vc, matrix, normalMatrix,
                x, yBottom, z - half,
                x, yBottom, z + half,
                x, yTop, z + half,
                x, yTop, z - half,
                color);
    }

    /**
     * 圆盘填充。拆成 QUADS 三角形扇：每次 (圆心, 边点i, 边点i+1, 圆心)，
     * 第二个三角形退化为零面积，只渲染前一个。
     */
    private static void circleDiscFill(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                                       float radius, float y, int color) {
        if (radius <= 0.01F) {
            return;
        }
        for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
            float a0 = (float) (Math.PI * 2.0D * i / CIRCLE_SEGMENTS);
            float a1 = (float) (Math.PI * 2.0D * (i + 1) / CIRCLE_SEGMENTS);
            float x0 = Mth.sin(a0) * radius;
            float z0 = Mth.cos(a0) * radius;
            float x1 = Mth.sin(a1) * radius;
            float z1 = Mth.cos(a1) * radius;
            quad(vc, matrix, normalMatrix,
                    0.0F, y, 0.0F,
                    x0, y, z0,
                    x1, y, z1,
                    0.0F, y, 0.0F,
                    color);
        }
    }

    /** 扇形圆盘填充：每个扇片为 4 点退化 quad（圆心, 边点0, 边点1, 圆心）。 */
    private static void sectorDiscFill(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                                       float radius, float startRad, float endRad, int segments,
                                       float y, int color) {
        if (radius <= 0.01F || segments <= 0) {
            return;
        }
        for (int i = 0; i < segments; i++) {
            float a0 = startRad + (endRad - startRad) * i / segments;
            float a1 = startRad + (endRad - startRad) * (i + 1) / segments;
            float x0 = Mth.sin(a0) * radius;
            float z0 = Mth.cos(a0) * radius;
            float x1 = Mth.sin(a1) * radius;
            float z1 = Mth.cos(a1) * radius;
            quad(vc, matrix, normalMatrix,
                    0.0F, y, 0.0F,
                    x0, y, z0,
                    x1, y, z1,
                    0.0F, y, 0.0F,
                    color);
        }
    }

    /** 圆弧 Quad 条带：沿半径方向从 radius-width/2 展到 radius+width/2，逐段拼成环带。 */
    private static void arcStrip(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                                 float radius, float startRad, float endRad, int segments,
                                 float y, float width, int color) {
        if (radius <= 0.005F || segments <= 0) {
            return;
        }
        float half = width * 0.5F;
        float inner = Math.max(0.0F, radius - half);
        float outer = radius + half;
        float prevSin = Mth.sin(startRad);
        float prevCos = Mth.cos(startRad);
        float prevInnerX = prevSin * inner;
        float prevInnerZ = prevCos * inner;
        float prevOuterX = prevSin * outer;
        float prevOuterZ = prevCos * outer;
        for (int i = 1; i <= segments; i++) {
            float angle = startRad + (endRad - startRad) * i / segments;
            float sin = Mth.sin(angle);
            float cos = Mth.cos(angle);
            float innerX = sin * inner;
            float innerZ = cos * inner;
            float outerX = sin * outer;
            float outerZ = cos * outer;
            quad(vc, matrix, normalMatrix,
                    prevInnerX, y, prevInnerZ,
                    innerX, y, innerZ,
                    outerX, y, outerZ,
                    prevOuterX, y, prevOuterZ,
                    color);
            prevInnerX = innerX;
            prevInnerZ = innerZ;
            prevOuterX = outerX;
            prevOuterZ = outerZ;
        }
    }

    private static void circleRing(VertexConsumer vc, Matrix4f matrix, Matrix3f normalMatrix,
                                   float radius, float y, int color) {
        if (radius <= 0.005F) {
            return;
        }
        arcStrip(vc, matrix, normalMatrix, radius, 0.0F, (float) (Math.PI * 2.0D),
                CIRCLE_SEGMENTS, y, LINE_WIDTH, color);
    }

    /** 圆形预警半径：宽/长按直径理解，取较大者的一半。 */
    private static float circleRadius(float width, float length) {
        float diameter = Math.max(width, length);
        return Math.max(0.3F, diameter * 0.5F);
    }

    /** 扇形总张角（度）：<=0 时兜底 90°，限制在 [1, 360]。 */
    private static float sectorTotalAngle(float width) {
        if (width <= 0.0F) {
            return DEFAULT_SECTOR_ANGLE;
        }
        return Mth.clamp(width, 1.0F, 360.0F);
    }

    /** 扇形半径（格）。 */
    private static float sectorRadius(float length) {
        return Math.max(0.3F, length);
    }

    /** 扇形弧线分段数：每 5° 一段，限制在 [2, 72]。 */
    private static int sectorSegments(float totalAngle) {
        return Mth.clamp(Mth.ceil(totalAngle / SECTOR_DEGREES_PER_SEGMENT), 2, CIRCLE_SEGMENTS);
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
