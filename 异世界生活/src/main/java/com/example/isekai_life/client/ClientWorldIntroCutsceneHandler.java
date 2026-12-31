package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.intro.WorldIntroCutsceneMath;
import com.example.isekai_life.intro.WorldIntroCutsceneMath.FrameState;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/**
 * 「首次进入世界的苏醒过场」客户端执行器。
 *
 * <h2>四层表现</h2>
 * <ol>
 *   <li><b>镜头</b>：{@code ComputeCameraAngles} 按数学层采样覆盖 yaw/pitch 并叠加 ±0.5° 呼吸 roll；</li>
 *   <li><b>输入</b>：每 tick 把玩家朝向锁回基准、清空移动输入；ESC 打开 {@link PauseScreen} 时取消界面并
 *       转入 8 tick 平滑收镜（不硬切、不弹暂停菜单）；</li>
 *   <li><b>双手</b>：屏蔽原版/史诗战斗的 {@code RenderHandEvent}，改为在 {@code RenderGuiEvent.Post} 里用
 *       {@link PlayerRenderer#renderLeftHand}/{@link PlayerRenderer#renderRightHand} 对称渲染双臂；</li>
 *   <li><b>遮罩</b>：上下黑色眼睑从屏幕边缘向中央闭合（内边缘多层羽化带）与右下角半透明跳过提示。</li>
 * </ol>
 *
 * <p>交还控制权的顺序固定：先写回玩家朝向与插值旧值，再恢复原 {@link CameraType}，最后才关
 * {@code active}——否则下一帧镜头会弹回原位或卡在强制第一人称。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT)
public final class ClientWorldIntroCutsceneHandler {

    private static final float HUD_VISIBLE_ALPHA = 0.95F;
    private static final float SKIP_HINT_MAX_EYELID = 0.85F;
    private static final float HAND_RENDER_THRESHOLD = 0.005F;
    private static final float EYELID_RENDER_THRESHOLD = 0.002F;
    private static final float MAX_BREATH_ROLL_DEGREES = 0.5F;

    private static final float HAND_Z = 270.0F;
    private static final int EYELID_Z = 400;
    private static final float HINT_Z = 420.0F;
    private static final float HAND_MODEL_DEPTH = 130.0F;
    private static final float HAND_SCALE_RATIO = 0.80F;
    private static final float HAND_SPREAD_RATIO = 0.19F;
    private static final float HAND_HIDDEN_EXTRA = 0.32F;
    private static final float HAND_SHOWN_Y_RATIO = 0.82F;
    private static final float HAND_BREATH_BOB_RATIO = 0.012F;
    private static final float HAND_BREATH_ROLL_DEGREES = 1.1F;
    private static final int HAND_MIN_BLOCK_LIGHT = 12;
    private static final int FEATHER_BANDS = 5;
    private static final int HINT_MARGIN = 12;
    private static final int HINT_PADDING_X = 6;
    private static final int HINT_PADDING_Y = 4;

    // ---- 过场状态（随本存档生命周期，掉线时 reset）----
    private static boolean active;
    private static int elapsedTicks;
    private static boolean skipping;
    private static int skipElapsedTicks;
    private static float skipStartEyelid;
    private static float skipStartYawOffset;
    private static float skipStartPitchOffset;
    private static float skipStartHandsLift;
    private static float baseYaw;
    private static CameraType savedCameraType;

    // 跳过时其它通道的起点快照：同样从当前画面平滑收到终点，避免收起时手/遮罩/HUD 跳变。
    private static float skipStartHandsInspect;
    private static float skipStartHudAlpha;
    private static float skipStartBreathPhase;
    /** 最近一帧真正渲染过的采样，供 ESC 跳过时无缝接续。 */
    private static FrameState lastRenderedFrame;

    private ClientWorldIntroCutsceneHandler() {
    }

    // ==================================================================
    // 对外接口
    // ==================================================================

    /**
     * 开始过场。
     *
     * @param forceReplay false=登录自动触发（已在播则忽略重复包）；true=强制从头重播
     */
    public static void start(boolean forceReplay) {
        if (active && !forceReplay) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            reset();
            return;
        }
        // 强制重播时先清理旧状态并恢复旧的 CameraType，避免把临时的第一人称误存成玩家设置。
        reset();

        baseYaw = player.getYRot();
        CameraType current = mc.options.getCameraType();
        if (!current.isFirstPerson()) {
            savedCameraType = current;
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        } else {
            savedCameraType = null;
        }

        elapsedTicks = 0;
        skipping = false;
        skipElapsedTicks = 0;
        clearSkipSnapshot();
        lastRenderedFrame = WorldIntroCutsceneMath.sample(0.0D);
        active = true;
        lockPlayerView(player);
    }

    public static boolean isActive() {
        return active;
    }

    /** 清理状态并在必要时恢复进入过场前的相机视角（掉线 / 重播前调用）。 */
    public static void reset() {
        active = false;
        elapsedTicks = 0;
        skipping = false;
        skipElapsedTicks = 0;
        clearSkipSnapshot();
        lastRenderedFrame = null;
        restoreCameraType(Minecraft.getInstance());
    }

    /**
     * ESC 跳过：记录当前画面快照，用 {@link WorldIntroCutsceneMath#SKIP_TICKS} 平滑收镜回正。
     * 重复调用无副作用。
     */
    public static void requestSkip() {
        if (!active || skipping) {
            return;
        }
        FrameState snapshot = lastRenderedFrame != null
                ? lastRenderedFrame
                : WorldIntroCutsceneMath.sample(elapsedTicks);
        skipStartEyelid = snapshot.eyelidClosed();
        skipStartYawOffset = snapshot.yawOffset();
        skipStartPitchOffset = snapshot.pitchOffset();
        skipStartHandsLift = snapshot.handsLift();
        skipStartHandsInspect = snapshot.handsInspect();
        skipStartHudAlpha = snapshot.hudAlpha();
        skipStartBreathPhase = snapshot.breathPhase();
        skipElapsedTicks = 0;
        skipping = true;
    }

    // ==================================================================
    // Tick：推进、锁视角、收尾
    // ==================================================================

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            reset();
            return;
        }
        // 即使暂停也锁住朝向，防止鼠标/插值让镜头在恢复的瞬间抖一下。
        lockPlayerView(player);
        if (mc.isPaused()) {
            return;
        }

        if (!skipping) {
            elapsedTicks++;
            if (elapsedTicks >= WorldIntroCutsceneMath.TOTAL_TICKS) {
                finish(mc, player);
            }
        } else {
            skipElapsedTicks++;
            if (skipElapsedTicks >= WorldIntroCutsceneMath.SKIP_TICKS) {
                finish(mc, player);
            }
        }
    }

    /** 每 tick 把玩家自身朝向钳在基准上，并同步渲染插值用的旧值，避免视角来源打架。 */
    private static void lockPlayerView(LocalPlayer player) {
        player.setYRot(baseYaw);
        player.setXRot(0.0F);
        player.yRotO = baseYaw;
        player.xRotO = 0.0F;
    }

    /**
     * 收尾顺序不可换：先写回玩家朝向与旧值，再恢复 CameraType，最后才关 active。
     * 这样下一帧原版相机用玩家自身朝向算基准时正好是 (baseYaw, 0)，画面无缝衔接。
     */
    private static void finish(Minecraft mc, LocalPlayer player) {
        player.setYRot(baseYaw);
        player.setXRot(0.0F);
        player.yRotO = baseYaw;
        player.xRotO = 0.0F;
        restoreCameraType(mc);

        active = false;
        skipping = false;
        elapsedTicks = 0;
        skipElapsedTicks = 0;
        clearSkipSnapshot();
        lastRenderedFrame = null;
    }

    // ==================================================================
    // 输入与 ESC
    // ==================================================================

    @SubscribeEvent
    public static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        if (!active) {
            return;
        }
        Input input = event.getInput();
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    /**
     * 按 ESC 时原版会尝试打开暂停界面：过场期间取消该打开动作，并转入 8 tick 平滑收镜。
     * 取消后界面不会打开，单机也不会进入 isPaused()，计时照常推进。
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onScreenOpening(ScreenEvent.Opening event) {
        if (!active) {
            return;
        }
        if (event.getNewScreen() instanceof PauseScreen) {
            event.setCanceled(true);
            requestSkip();
        }
    }

    // ==================================================================
    // 采样与相机
    // ==================================================================

    /**
     * 当前帧采样：正常时走数学层连续进度；跳过时从快照用 smoothstep 平滑插值到终点
     * （闭合度 / 偏移 / 抬手 / inspect / 呼吸 → 0，HUD → 1）。
     */
    private static FrameState sampleFrame(double partialTick) {
        if (skipping) {
            double raw = (skipElapsedTicks + partialTick) / (double) WorldIntroCutsceneMath.SKIP_TICKS;
            float eased = (float) WorldIntroCutsceneMath.smoothstep(raw);
            return new FrameState(
                    Mth.lerp(eased, skipStartEyelid, 0.0F),
                    Mth.lerp(eased, skipStartYawOffset, 0.0F),
                    Mth.lerp(eased, skipStartPitchOffset, 0.0F),
                    Mth.lerp(eased, skipStartHandsLift, 0.0F),
                    Mth.lerp(eased, skipStartHandsInspect, 0.0F),
                    Mth.lerp(eased, skipStartBreathPhase, 0.0F),
                    Mth.lerp(eased, skipStartHudAlpha, 1.0F));
        }
        return WorldIntroCutsceneMath.sample(elapsedTicks + partialTick);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!active) {
            return;
        }
        FrameState frame = sampleFrame(event.getPartialTick());
        lastRenderedFrame = frame;

        event.setYaw(baseYaw + frame.yawOffset());
        event.setPitch(Mth.clamp(frame.pitchOffset(), -89.0F, 89.0F));
        // 呼吸 roll 只在过场覆盖期间存在；尾段/跳过时随 (1 - hudAlpha) 衰减振幅到 0，不倒转也不跳变。
        float breathAmplitude = Math.max(0.0F, 1.0F - frame.hudAlpha());
        event.setRoll(event.getRoll() + Mth.sin(frame.breathPhase()) * MAX_BREATH_ROLL_DEGREES * breathAmplitude);
    }

    // ==================================================================
    // 屏蔽原版手与 HUD
    // ==================================================================

    /** 过场期间完全屏蔽原版与史诗战斗等模组的手部渲染，避免两套手臂叠加。 */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderHand(RenderHandEvent event) {
        if (active) {
            event.setCanceled(true);
        }
    }

    /** HUD 尚未显到 95% 前隐藏所有原版覆盖层；96~112 tick 的 hudAlpha 渐显到 1。 */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        if (!active) {
            return;
        }
        FrameState frame = sampleFrame(event.getPartialTick());
        if (frame.hudAlpha() < HUD_VISIBLE_ALPHA) {
            event.setCanceled(true);
        }
    }

    // ==================================================================
    // 过场绘制：双手 → 眼睑 → 跳过提示（后画的在更上层）
    // ==================================================================

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderGuiPost(RenderGuiEvent.Post event) {
        if (!active) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        float partialTick = event.getPartialTick();
        FrameState frame = sampleFrame(partialTick);
        GuiGraphics g = event.getGuiGraphics();

        if (frame.handsLift() > HAND_RENDER_THRESHOLD && mc.options.getCameraType().isFirstPerson()) {
            renderHands(g, mc, player, frame, partialTick);
        }
        if (frame.eyelidClosed() > EYELID_RENDER_THRESHOLD) {
            renderEyelids(g, frame.eyelidClosed());
        }
        if (frame.eyelidClosed() < SKIP_HINT_MAX_EYELID) {
            renderSkipHint(g, mc, partialTick);
        }
    }

    /**
     * 在屏幕中下偏中央对称渲染左右双臂。
     *
     * <p>沿用 {@link ClientBackpackAnimHandler} 已验证的 GUI 手部呈现方式（负 Z 缩放、相机对齐的
     * {@code Lighting.setupForEntityInInventory()}、表内最低方块光），手臂模型由
     * {@link PlayerRenderer} 按当前玩家皮肤自动选择经典/纤细模型与袖子。</p>
     */
    private static void renderHands(GuiGraphics g, Minecraft mc, LocalPlayer player,
                                    FrameState frame, float partialTick) {
        var dispatcher = mc.getEntityRenderDispatcher();
        if (!(dispatcher.getRenderer(player) instanceof PlayerRenderer renderer)) {
            return;
        }
        int light = dispatcher.getPackedLightCoords(player, partialTick);
        int packedLight = LightTexture.pack(
                Math.max(HAND_MIN_BLOCK_LIGHT, LightTexture.block(light)),
                LightTexture.sky(light));

        float scale = Math.min(g.guiWidth(), g.guiHeight()) * HAND_SCALE_RATIO;
        float centerX = g.guiWidth() * 0.5F;
        float lift = frame.handsLift();
        float inspect = frame.handsInspect();
        float breath = Mth.sin(frame.breathPhase());

        // 抬起：从屏幕下缘外抬到视野中下；端详时再微抬一点并带呼吸起伏。
        float bob = breath * scale * HAND_BREATH_BOB_RATIO;
        float shownY = g.guiHeight() * HAND_SHOWN_Y_RATIO - scale * 0.03F * inspect;
        float hiddenY = g.guiHeight() + scale * HAND_HIDDEN_EXTRA;
        float y = Mth.lerp(lift, hiddenY, shownY) + bob;

        // 刚抬起时双手略分开，到位后向中线靠拢；端详时再微微内收。
        float spread = scale * HAND_SPREAD_RATIO
                * Mth.lerp(lift, 1.22F, 1.0F)
                * (1.0F - 0.10F * inspect);

        g.flush();
        Lighting.setupForEntityInInventory();
        RenderSystem.enableDepthTest();
        try {
            renderArm(g, renderer, player, packedLight, scale, centerX - spread, y, inspect, breath, false);
            renderArm(g, renderer, player, packedLight, scale, centerX + spread, y, inspect, breath, true);
        } finally {
            Lighting.setupFor3DItems();
        }
    }

    /**
     * 单只手臂的摆放：左右双臂均从屏幕下方对称抬起（左 -164° / 右 +164° 为底端对称基线），
     * 负 Z 缩放面向屏幕、X 轴前倾 -42°、Y 轴向中线收拢 16°。端详时双臂同步向内微微翻转并抬高。
     */
    private static void renderArm(GuiGraphics g, PlayerRenderer renderer, LocalPlayer player,
                                  int packedLight, float scale, float x, float y,
                                  float inspect, float breath, boolean right) {
        float inspectRoll = 14.0F * inspect;
        float roll = right ? 164.0F - inspectRoll : -164.0F + inspectRoll;
        roll += (right ? 1.0F : -1.0F) * breath * HAND_BREATH_ROLL_DEGREES;
        float yaw = (right ? 1.0F : -1.0F) * (16.0F + 16.0F * inspect);
        float pitch = -42.0F + 10.0F * inspect;

        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x, y, HAND_Z);
            pose.mulPoseMatrix(new Matrix4f().scaling(scale, scale, -Math.min(scale, HAND_MODEL_DEPTH)));
            pose.mulPose(Axis.ZP.rotationDegrees(roll));
            pose.mulPose(Axis.XP.rotationDegrees(pitch));
            pose.mulPose(Axis.YP.rotationDegrees(yaw));
            pose.translate((right ? 5.0F : -5.0F) / 16.0F, -12.0F / 16.0F, 0.0F);
            if (right) {
                renderer.renderRightHand(pose, g.bufferSource(), packedLight, player);
            } else {
                renderer.renderLeftHand(pose, g.bufferSource(), packedLight, player);
            }
            g.bufferSource().endBatch();
        } finally {
            pose.popPose();
        }
    }

    /**
     * 上下黑色眼睑：每侧覆盖屏幕高度的 {@code 0.5 * closed}；靠近不透明主体处为整黑，
     * 向中央内边缘过渡为多层递减透明度的羽化带。closed=1 时两侧在中央贴合，整屏全黑无亮缝。
     */
    private static void renderEyelids(GuiGraphics g, float closed) {
        int width = g.guiWidth();
        int height = g.guiHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        float clamped = Mth.clamp(closed, 0.0F, 1.0F);
        float cover = height * 0.5F * clamped;
        int topInner = Math.round(cover);
        if (topInner <= 0) {
            return;
        }
        int bottomInner = height - topInner;

        // 越接近全闭，羽化带收得越窄，避免完全闭眼时中央出现一条半透明亮缝。
        float maxFeather = Math.max(6.0F, height * 0.045F);
        float feather = Math.min(cover, maxFeather) * Mth.clamp((1.0F - clamped) * 5.0F, 0.0F, 1.0F);
        int featherPx = Math.min(topInner, Math.round(feather));

        // 上眼睑：不透明主体 + 内边缘羽化带。
        int topBody = topInner - featherPx;
        if (topBody > 0) {
            g.fill(0, 0, width, topBody, EYELID_Z, 0xFF000000);
        }
        drawFeatherBands(g, width, topBody, topInner, true);

        // 下眼睑：内边缘羽化带 + 不透明主体。
        int bottomBody = bottomInner + featherPx;
        drawFeatherBands(g, width, bottomInner, bottomBody, false);
        if (bottomBody < height) {
            g.fill(0, bottomBody, width, height, EYELID_Z, 0xFF000000);
        }
    }

    /**
     * 把 [fromY, toY) 切成 {@link #FEATHER_BANDS} 层黑色半透明阴影带。
     * 上眼睑从主体侧走向内边缘（越来越透明）；下眼睑从内边缘走向主体侧（越来越不透明）。
     */
    private static void drawFeatherBands(GuiGraphics g, int width, int fromY, int toY, boolean top) {
        int span = toY - fromY;
        if (span <= 0) {
            return;
        }
        for (int i = 0; i < FEATHER_BANDS; i++) {
            int y0 = fromY + span * i / FEATHER_BANDS;
            int y1 = fromY + span * (i + 1) / FEATHER_BANDS;
            if (y1 <= y0) {
                continue;
            }
            float center = (i + 0.5F) / FEATHER_BANDS;
            float opacity = top ? (0.80F - 0.68F * center) : (0.12F + 0.68F * center);
            int alpha = Mth.clamp(Math.round(opacity * 255.0F), 0, 255);
            g.fill(0, y0, width, y1, EYELID_Z, alpha << 24);
        }
    }

    /** 右下角半透明跳过提示；跳过收镜期间随进度淡出。 */
    private static void renderSkipHint(GuiGraphics g, Minecraft mc, double partialTick) {
        Component hint = Component.translatable("isekai.intro.skip_hint");
        int textWidth = mc.font.width(hint);
        int x = g.guiWidth() - HINT_MARGIN - textWidth;
        int y = g.guiHeight() - HINT_MARGIN - mc.font.lineHeight;

        float fade = 1.0F;
        if (skipping) {
            double raw = (skipElapsedTicks + partialTick) / (double) WorldIntroCutsceneMath.SKIP_TICKS;
            fade = 1.0F - (float) WorldIntroCutsceneMath.smoothstep(raw);
        }
        int textAlpha = Mth.clamp(Math.round(0xCC * fade), 0, 255);
        int backgroundAlpha = Mth.clamp(Math.round(0x66 * fade), 0, 255);

        g.pose().pushPose();
        try {
            g.pose().translate(0.0F, 0.0F, HINT_Z);
            g.fill(x - HINT_PADDING_X, y - HINT_PADDING_Y,
                    x + textWidth + HINT_PADDING_X, y + mc.font.lineHeight + HINT_PADDING_Y,
                    backgroundAlpha << 24);
            g.drawString(mc.font, hint, x, y, (textAlpha << 24) | 0x00E8E8E8, true);
        } finally {
            g.pose().popPose();
        }
    }

    // ==================================================================
    // 内部工具
    // ==================================================================

    private static void clearSkipSnapshot() {
        skipStartEyelid = 0.0F;
        skipStartYawOffset = 0.0F;
        skipStartPitchOffset = 0.0F;
        skipStartHandsLift = 0.0F;
        skipStartHandsInspect = 0.0F;
        skipStartHudAlpha = 0.0F;
        skipStartBreathPhase = 0.0F;
    }

    private static void restoreCameraType(Minecraft mc) {
        CameraType saved = savedCameraType;
        savedCameraType = null;
        if (saved != null && mc != null && mc.options != null) {
            mc.options.setCameraType(saved);
        }
    }
}
