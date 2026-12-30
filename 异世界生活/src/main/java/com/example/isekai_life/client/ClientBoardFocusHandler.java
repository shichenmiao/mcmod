package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.gui.GuildBoardScreen;
import com.example.isekai_life.guild.npc.BoardFocusPacket;
import com.example.isekai_life.skill.CameraTransitionMath;
import com.mojang.math.Axis;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;

import static com.example.isekai_life.client.BoardAnimConfig.*;

@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT)
public final class ClientBoardFocusHandler {
    private enum State { IDLE, ENTERING, ACTIVE, EXITING }
    private static State state = State.IDLE;
    private static BlockPos origin;
    private static Vec3 start, target, current;
    private static float savedYaw, savedPitch, targetYaw, startYaw, startPitch, yaw, pitch;
    private static float rise, startRise, breath, gripX, gripY;
    private static int ticks;
    private static double phaseStart, tearStart = Double.NEGATIVE_INFINITY;
    private static float tearFrame = Float.POSITIVE_INFINITY;
    private static Method setter = findSetter();

    private ClientBoardFocusHandler() {}

    public static boolean beginFocus(BoardFocusPacket packet) {
        LocalPlayer player = Minecraft.getInstance().player;
        BlockPos pos = BlockPos.of(packet.boardOriginPos());
        if (unsafe(player, pos)) return false;
        origin = pos;
        Direction face = Direction.from2DDataValue(packet.facing2D());
        target = new Vec3(packet.centerX() + face.getStepX() * CAMERA_DISTANCE,
                packet.centerY() + CAMERA_Y_OFFSET, packet.centerZ() + face.getStepZ() * CAMERA_DISTANCE);
        targetYaw = face.getOpposite().toYRot();
        savedYaw = player.getYRot();
        savedPitch = player.getXRot();
        Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        start = current = camera.isInitialized() ? camera.getPosition() : player.getEyePosition();
        startYaw = yaw = camera.isInitialized() ? camera.getYRot() : savedYaw;
        startPitch = pitch = camera.isInitialized() ? camera.getXRot() : savedPitch;
        if (state == State.IDLE) rise = 0;
        startRise = rise;
        ticks = 0;
        phaseStart = Minecraft.getInstance().getFrameTime();
        tearStart = Double.NEGATIVE_INFINITY;
        tearFrame = Float.POSITIVE_INFINITY;
        state = State.ENTERING;
        return true;
    }

    public static void beginExit() {
        if (state != State.ACTIVE && state != State.ENTERING) return;
        start = current;
        startYaw = yaw;
        startPitch = pitch;
        startRise = rise;
        phaseStart = ticks + Minecraft.getInstance().getFrameTime();
        state = State.EXITING;
    }

    private static boolean unsafe(LocalPlayer player, BlockPos pos) {
        return ClientCameraTransitionHandler.isActive() || player == null || !player.isAlive()
                || player.hurtTime > 0 || player.position().distanceToSqr(Vec3.atCenterOf(pos)) > 64;
    }

    private static void holdLook(LocalPlayer player, boolean restore) {
        float dy = CameraTransitionMath.wrapDegrees(player.getYRot() - savedYaw);
        player.setYRot(savedYaw + (restore ? 0 : Mth.clamp(dy, -YAW_DRIFT, YAW_DRIFT)));
        player.setXRot(savedPitch + (restore ? 0 : Mth.clamp(player.getXRot() - savedPitch, -PITCH_DRIFT, PITCH_DRIFT)));
        player.yRotO = player.getYRot();
        player.xRotO = player.getXRot();
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || state == State.IDLE) return;
        Minecraft mc = Minecraft.getInstance();
        if (unsafe(mc.player, origin)) {
            state = State.IDLE;
            if (mc.screen instanceof GuildBoardScreen screen && screen.isBoardMode()) mc.setScreen(null);
            return;
        }
        ticks++;
        holdLook(mc.player, state == State.EXITING);
        if (state == State.EXITING && ticks - phaseStart >= EXIT_TICKS) state = State.IDLE;
    }

    @SubscribeEvent
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (state == State.IDLE || unsafe(mc.player, origin)) return;
        Camera camera = event.getCamera();
        // Sample once so the two arm passes and paper see the same phase.
        tearFrame = (float) ((animationTime() - tearStart) / TEAR_TICKS);
        double time = ticks + event.getPartialTick();
        boolean leaving = state == State.EXITING;
        double t = Mth.clamp((time - phaseStart) / (leaving ? EXIT_TICKS : ENTER_TICKS), 0, 1);
        if (t >= 1 && !leaving) state = State.ACTIVE;
        float eased = (float) CameraTransitionMath.easeOutCubic(t);
        rise = Mth.lerp(eased, startRise, leaving ? 0F : 1F);
        breath = (float) Math.sin(time * BREATH_RAD_PER_TICK);
        // Camera.setup already interpolated the live eye height (and any third-person collision).
        Vec3 end = leaving ? camera.getPosition() : target.add(0, CAMERA_BREATH * breath, 0);
        boolean front = mc.options.getCameraType().isMirrored();
        current = start.lerp(end, eased);
        yaw = CameraTransitionMath.lerpAngleDegrees(startYaw, leaving ? savedYaw + (front ? 180 : 0) : targetYaw, t);
        pitch = CameraTransitionMath.lerpAngleDegrees(startPitch, leaving ? (front ? -savedPitch : savedPitch) : TARGET_PITCH_DEG, t);
        event.setYaw(yaw);
        event.setPitch(pitch);
        if (setter == null) return;
        try {
            setter.invoke(camera, current.x, current.y, current.z);
        } catch (ReflectiveOperationException | RuntimeException ex) {
            setter = null;
            LoggerFactory.getLogger(ClientBoardFocusHandler.class).warn("Board camera rotation only", ex);
        }
    }

    private static Method findSetter() {
        // 1.20.1 move (m_90568_) has the same signature. Never rely on declaration order.
        Class<?>[] signature = {double.class, double.class, double.class};
        for (Method method : Camera.class.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != void.class
                    || !Arrays.equals(method.getParameterTypes(), signature)) continue;
            if ((method.getName().equals("setPosition") || method.getName().equals("m_90584_")
                    || method.getName().equals("m_90575_"))
                    && method.trySetAccessible()) return method;
        }
        LoggerFactory.getLogger(ClientBoardFocusHandler.class).warn("Camera position setter unavailable");
        return null;
    }

    public static float paperOpacity() {
        return smooth((rise - PAPER_FADE_START) / (1 - PAPER_FADE_START));
    }

    // Shared real-time clock keeps UI and hands together between client ticks.
    public static double animationTime() {
        return System.nanoTime() / 50_000_000.0;
    }

    public static void triggerTearAnimation(float screenPxX, float screenPxY) {
        if (state != State.ACTIVE && state != State.ENTERING) return;
        gripX = screenPxX;
        gripY = screenPxY;
        tearStart = animationTime();
        tearFrame = 0;
    }

    public static float tearProgress() {
        return tearFrame;
    }

    public static float pullProgress() {
        return Mth.clamp((tearFrame - GRIP_END) / (1 - GRIP_END), 0, 1);
    }

    public static float tugOffset() {
        if (tearFrame < REACH_END || tearFrame >= GRIP_END) return 0;
        float t = (tearFrame - REACH_END) / (GRIP_END - REACH_END);
        return TUG_PIXELS * Mth.sin(t * Mth.TWO_PI);
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    @SubscribeEvent
    public static void hands(RenderHandEvent event) {
        if (state != State.IDLE && Minecraft.getInstance().options.getCameraType().isFirstPerson())
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void exitOverlay(RenderGuiOverlayEvent.Post event) {
        if (state != State.EXITING || !VanillaGuiOverlay.HOTBAR.id().equals(event.getOverlay().id())) return;
        if (Minecraft.getInstance().screen instanceof GuildBoardScreen screen && screen.isBoardMode()) return;
        renderRestingHands(event.getGuiGraphics(), event.getWindow().getGuiScaledWidth(),
                event.getWindow().getGuiScaledHeight(), event.getPartialTick());
    }

    public static void renderRestingHands(GuiGraphics g, int w, int h, float partialTick) {
        renderRestingHands(g, w, h, partialTick, 0);
    }

    public static void renderRestingHands(GuiGraphics g, int w, int h, float partialTick, float inspectBlend) {
        renderBoardHands(g, w, h, partialTick, false, inspectBlend);
    }

    public static void renderForegroundTearHand(GuiGraphics g, int w, int h, float partialTick) {
        renderBoardHands(g, w, h, partialTick, true, 0);
    }

    public static void renderBoardHands(GuiGraphics g, int w, int h, boolean foregroundRightOnly) {
        renderBoardHands(g, w, h, Minecraft.getInstance().getFrameTime(), foregroundRightOnly, 0);
    }

    private static void renderBoardHands(GuiGraphics g, int w, int h, float partialTick,
                                         boolean foreground, float inspectBlend) {
        Minecraft mc = Minecraft.getInstance();
        if (state == State.IDLE || !mc.options.getCameraType().isFirstPerson() || unsafe(mc.player, origin)) return;
        boolean gripping = state != State.EXITING && tearFrame < 1;
        if (foreground && !gripping) return;
        var dispatcher = mc.getEntityRenderDispatcher();
        if (!(dispatcher.getRenderer(mc.player) instanceof PlayerRenderer renderer)) return;
        int light = dispatcher.getPackedLightCoords(mc.player, partialTick);
        int packed = LightTexture.pack(Math.max(12, LightTexture.block(light)), LightTexture.sky(light));
        // The right hand changes columns only while completely below the screen.
        float recovery = smooth((tearFrame - 1) * TEAR_TICKS / RETURN_TICKS);
        float rightBrace = (1 - inspectBlend) * recovery;
        if (!foreground) {
            contactShadow(g, LEFT, w, h, rise);
            if (!gripping) contactShadow(g, RIGHT, w, h, rise * rightBrace);
        }
        g.flush();
        Lighting.setupForEntityInInventory();
        RenderSystem.enableDepthTest();
        try {
            if (!foreground) arm(g, renderer, mc.player, LEFT, w, h, false, 1, packed);
            if (foreground == gripping)
                arm(g, renderer, mc.player, RIGHT, w, h, foreground, rightBrace, packed);
        } finally {
            try {
                g.bufferSource().endBatch();
            } finally {
                Lighting.setupFor3DItems();
            }
        }
    }

    private static void contactShadow(GuiGraphics g, Arm pose, int w, int h, float contact) {
        float alpha = smooth((contact - CONTACT_START) / (1 - CONTACT_START));
        if (alpha <= 0) return;
        var stack = g.pose();
        stack.pushPose();
        try {
            // Keep even the deepest sleeve vertices in front of the shadow's depth writes.
            stack.translate(w * pose.x(), h * pose.y(), SHADOW_Z);
            stack.mulPose(Axis.ZP.rotationDegrees(pose.roll()));
            float scale = h * GUI_ARM_SCALE;
            for (int i = 0; i < 8; i++) {
                int radius = Math.round(scale * (0.185F - 0.011F * i));
                int depth = Math.round(scale * (0.17F - 0.01F * i));
                int color = (Math.round(alpha * (12 + i * 3)) << 24) | 0x1c0c04;
                g.fillGradient(-radius, -depth, radius, 0, 0x001c0c04, color);
                g.fillGradient(-radius, 0, radius, depth, color, 0x001c0c04);
            }
        } finally {
            stack.popPose();
        }
    }

    private static void arm(GuiGraphics g, PlayerRenderer renderer, LocalPlayer player,
                            Arm pose, int w, int h, boolean foreground, float brace, int light) {
        boolean right = pose == RIGHT;
        float x = w * pose.x();
        float restY = pose.y() + HAND_BREATH * breath + (1 - rise) * HAND_DROP;
        float y = h * Mth.lerp(brace, REACH_START_Y, restY);
        float pitch = pose.pitch() - (1 - rise * brace) * DROP_PITCH;
        float roll = pose.roll();
        if (foreground) {
            float reach = smooth(tearFrame / REACH_END);
            float pull = pullProgress(), tug = tugOffset();
            x = gripX + (1 - reach) * w * REACH_OFFSET_X + tug;
            y = Mth.lerp(reach, h * REACH_START_Y, gripY) - Math.abs(tug) + PULL_DISTANCE * h * pull * pull;
            pitch = GRIP_PITCH;
            roll = GRIP_ROLL;
        }
        float scale = h * GUI_ARM_SCALE;
        var stack = g.pose();
        stack.pushPose();
        try {
            stack.translate(x, y, foreground ? GRIP_Z : REST_Z);
            // InventoryScreen mirrors depth for the Y-down GUI projection, leaving normals
            // to the rotations. Bound depth independently so layers never cross on tall GUIs.
            stack.mulPoseMatrix(new Matrix4f().scaling(scale, scale, -Math.min(scale, ARM_DEPTH)));
            stack.mulPose(Axis.ZP.rotationDegrees(roll));
            stack.mulPose(Axis.XP.rotationDegrees(pitch));
            stack.mulPose(Axis.YP.rotationDegrees(pose.yaw()));
            // Anchor at the arm pivot X and the distal end (2 + 10 pixels).
            stack.translate((right ? 5 : -5) / 16F, -12 / 16F, 0);
            if (right) renderer.renderRightHand(stack, g.bufferSource(), light, player);
            else renderer.renderLeftHand(stack, g.bufferSource(), light, player);
        } finally {
            stack.popPose();
        }
    }
}
