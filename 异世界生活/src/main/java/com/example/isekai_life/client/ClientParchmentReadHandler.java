package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.gui.GuildBoardScreen;
import com.example.isekai_life.client.gui.ParchmentReadScreen;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import static com.example.isekai_life.client.ParchmentAnimConfig.*;

@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT)
public final class ClientParchmentReadHandler {
    private enum State { IDLE, OPENING, READING, CLOSING }
    private static State state = State.IDLE;
    private static ParchmentReadScreen reader;
    private static final float TOTAL = HAND_ENTER_TICKS + OPEN_TICKS;
    private static double start;
    private static float reverseFrom, duration;

    private ClientParchmentReadHandler() {}

    private static double now() {
        return System.nanoTime() / 50_000_000.0;
    }

    public static void begin(ParchmentReadScreen screen) {
        reader = screen;
        start = now();
        state = State.OPENING;
    }

    public static boolean reading() {
        return state == State.READING;
    }

    // Reverse the same timeline, including when interrupted halfway through the lift.
    private static float phase(double time) {
        float elapsed = (float) (time - start);
        return switch (state) {
            case IDLE -> 0;
            case OPENING -> Math.min(TOTAL, elapsed);
            case READING -> TOTAL;
            case CLOSING -> Math.max(0, reverseFrom - elapsed * TOTAL / duration);
        };
    }

    public static void close(boolean fast) {
        if (state == State.IDLE || state == State.CLOSING) return;
        double time = now();
        reverseFrom = phase(time);
        duration = fast ? INTERRUPT_TICKS : CLOSE_TICKS;
        start = time;
        state = State.CLOSING;
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    public record Frame(float appear, float open, float sway) {}

    public static Frame frame() {
        double time = now();
        float t = phase(time);
        if (state == State.OPENING && t >= TOTAL) state = State.READING;
        float open = ease((t - HAND_ENTER_TICKS) / OPEN_TICKS);
        return new Frame(ease(t / HAND_ENTER_TICKS), open,
                open * HAND_BREATH * (float) Math.sin(time * BREATH_RAD_PER_TICK));
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || state == State.IDLE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != reader || !reader.refreshHeldItem()) close(true);
        if (mc.player == null || mc.level == null || (state == State.CLOSING && phase(now()) <= 0)) {
            ParchmentReadScreen finished = reader;
            reader = null;
            state = State.IDLE;
            if (mc.screen == finished) finished.finishClose();
        }
    }

    // Board focus owns absolute pitch at NORMAL priority, including its screenless exit.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (state == State.IDLE || !mc.options.getCameraType().isFirstPerson()
                || ClientCameraTransitionHandler.isActive()
                || (mc.screen instanceof GuildBoardScreen board && board.isBoardMode())) return;
        event.setPitch(Mth.clamp(event.getPitch() + LOOK_DOWN_PITCH_DEG * frame().open(), -89F, 89F));
    }

    @SubscribeEvent
    public static void hands(RenderHandEvent event) {
        if (state != State.IDLE && Minecraft.getInstance().options.getCameraType().isFirstPerson())
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void exitOverlay(RenderGuiOverlayEvent.Post event) {
        if (state != State.CLOSING || Minecraft.getInstance().screen == reader
                || !VanillaGuiOverlay.HOTBAR.id().equals(event.getOverlay().id())) return;
        reader.renderScroll(event.getGuiGraphics(), -1, -1, event.getPartialTick());
    }

    public static void renderScrollHands(GuiGraphics g, int w, int h, float partialTick,
                                         float topRollerY, float bottomRollerY, float paperHalfWidth,
                                         float openAmount, float appearAmount) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.options.getCameraType().isFirstPerson()) return;
        var dispatcher = mc.getEntityRenderDispatcher();
        if (!(dispatcher.getRenderer(mc.player) instanceof PlayerRenderer renderer)) return;
        int light = dispatcher.getPackedLightCoords(mc.player, partialTick);
        int packed = LightTexture.pack(Math.max(12, LightTexture.block(light)), LightTexture.sky(light));
        float scale = Math.min(h, paperHalfWidth * 2.25F) * GUI_ARM_SCALE;
        float dx = paperHalfWidth * (1 + GRIP_EXTENSION);
        float left = w * 0.5F - dx, right = w * 0.5F + dx;
        shadow(g, left, topRollerY, scale);
        shadow(g, right, bottomRollerY, scale);
        g.flush();
        Lighting.setupForEntityInInventory();
        RenderSystem.enableDepthTest();
        try {
            arm(g, renderer, mc.player, packed, left, topRollerY, scale, false,
                    Mth.lerp(openAmount, -145F, LEFT_ROLL), appearAmount);
            arm(g, renderer, mc.player, packed, right, bottomRollerY, scale, true,
                    Mth.lerp(openAmount, 135F, RIGHT_ROLL), appearAmount);
        } finally {
            try {
                g.bufferSource().endBatch();
            } finally {
                Lighting.setupFor3DItems();
            }
        }
    }

    private static void shadow(GuiGraphics g, float x, float y, float scale) {
        g.pose().pushPose();
        g.pose().translate(x, y + 2, ROLLER_Z + 5);
        for (int i = 0; i < 5; i++) {
            int r = Math.round(scale * (0.145F - i * 0.014F));
            g.fillGradient(-r, -r / 2, r, 0, 0x001a0903, 0x301a0903);
            g.fillGradient(-r, 0, r, r / 2, 0x301a0903, 0x001a0903);
        }
        g.pose().popPose();
    }

    private static void arm(GuiGraphics g, PlayerRenderer renderer, LocalPlayer player, int light,
                            float x, float y, float scale, boolean right, float roll, float appear) {
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(x, y, HAND_Z);
            pose.mulPoseMatrix(new Matrix4f().scaling(scale, scale, -Math.min(scale, ARM_DEPTH)));
            pose.mulPose(Axis.ZP.rotationDegrees(roll));
            pose.mulPose(Axis.XP.rotationDegrees(ARM_PITCH - (1 - appear) * 12));
            pose.mulPose(Axis.YP.rotationDegrees(right ? ARM_YAW : -ARM_YAW));
            pose.translate((right ? 5 : -5) / 16F, -12 / 16F, 0);
            if (right) renderer.renderRightHand(pose, g.bufferSource(), light, player);
            else renderer.renderLeftHand(pose, g.bufferSource(), light, player);
        } finally {
            pose.popPose();
        }
    }
}
