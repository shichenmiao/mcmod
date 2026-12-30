package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.gui.GuildBoardScreen;
import com.example.isekai_life.guild.npc.BoardFocusPacket;
import com.example.isekai_life.skill.CameraTransitionMath;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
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

    public static void triggerTearAnimation(float screenNormX, float screenNormY) {
        if (state != State.ACTIVE && state != State.ENTERING) return;
        Minecraft mc = Minecraft.getInstance();
        float halfHeight = -RIGHT.z() * (float) Math.tan(Math.toRadians(mc.options.fov().get() * 0.5));
        gripX = (2 * screenNormX - 1) * halfHeight * mc.getWindow().getGuiScaledWidth()
                / Math.max(1, mc.getWindow().getGuiScaledHeight());
        gripY = (1 - 2 * screenNormY) * halfHeight;
        tearStart = animationTime();
    }

    public static float tearProgress() {
        return (float) (animationTime() - tearStart) / TEAR_TICKS;
    }

    private static float smooth(float value) {
        float t = Mth.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }

    @SubscribeEvent
    public static void hands(RenderHandEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (state == State.IDLE || !mc.options.getCameraType().isFirstPerson() || unsafe(mc.player, origin)) return;
        event.setCanceled(true);
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (mc.getEntityRenderDispatcher().getRenderer(mc.player) instanceof PlayerRenderer renderer) {
            arm(event, renderer, mc.player, LEFT, false);
            arm(event, renderer, mc.player, RIGHT, true);
        }
    }

    private static void arm(RenderHandEvent event, PlayerRenderer renderer, LocalPlayer player, Arm pose, boolean right) {
        float x = pose.x(), y = pose.y() + HAND_BREATH * breath, roll = pose.roll();
        float t = tearProgress();
        if (right && t < 1 + RETURN_TICKS / TEAR_TICKS) {
            float reach = smooth(t / REACH_END) * (1 - smooth((t - 1) * TEAR_TICKS / RETURN_TICKS));
            float pull = Mth.clamp((t - GRIP_END) / (1 - GRIP_END), 0, 1);
            x = Mth.lerp(reach, x, gripX);
            y = Mth.lerp(reach, y, gripY - PULL_DISTANCE * pull * pull);
            roll += GRIP_ROLL * reach;
        }
        var stack = event.getPoseStack();
        stack.pushPose();
        try {
            stack.translate(x, y - (1 - rise) * HAND_DROP, pose.z());
            stack.mulPose(Axis.YP.rotationDegrees(pose.yaw()));
            stack.mulPose(Axis.XP.rotationDegrees(pose.pitch()));
            stack.mulPose(Axis.ZP.rotationDegrees(roll));
            stack.scale(ARM_SCALE, ARM_SCALE, ARM_SCALE);
            // PlayerModel arm tips are at ±6,12 in model pixels.
            stack.translate((right ? 6 : -6) / 16F, -12 / 16F, 0);
            if (right) renderer.renderRightHand(stack, event.getMultiBufferSource(), event.getPackedLight(), player);
            else renderer.renderLeftHand(stack, event.getMultiBufferSource(), event.getPackedLight(), player);
        } finally {
            stack.popPose();
        }
    }
}
