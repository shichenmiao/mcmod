package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.gui.BackpackScreen;
import com.example.isekai_life.client.gui.GuildBoardScreen;
import com.example.isekai_life.client.gui.ParchmentReadScreen;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.RenderTooltipEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import static com.example.isekai_life.client.BackpackAnimConfig.*;

@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT)
public final class ClientBackpackAnimHandler {
    private enum State { IDLE, OPENING, OPEN, CLOSING }
    private record Bounds(int left, int top, int right, int bottom) {
        static Bounds read(AbstractContainerScreen<?> screen) {
            int x = screen.getGuiLeft(), y = screen.getGuiTop();
            return new Bounds(x, y, x + screen.getXSize(), y + screen.getYSize());
        }
    }
    private record Frame(int top, int bottom, float stretch, float sway, float scale) {}

    private static State state = State.IDLE;
    private static AbstractContainerScreen<?> active;
    private static Bounds bounds;
    private static Palette colors;
    private static double start;
    private static float from, duration;
    private static Frame pendingFrame;
    private static float partialTick;

    private ClientBackpackAnimHandler() {}

    private static double now() {
        return System.nanoTime() / 50_000_000.0;
    }

    private static boolean valid(Minecraft mc) {
        if (mc.level != null && mc.player != null && mc.player.isAlive()) return true;
        state = State.IDLE;
        active = null;
        pendingFrame = null;
        bounds = null;
        return false;
    }

    // Reverse at the same speed even when the previous motion was interrupted.
    private static float phase(double time) {
        if (state == State.IDLE) return 0;
        if (state == State.OPEN) return 1;
        float elapsed = (float) (time - start) / duration;
        if (state == State.CLOSING) {
            if (elapsed >= from) state = State.IDLE;
            return Math.max(0, from - elapsed);
        }
        if (from + elapsed >= 1) state = State.OPEN;
        return Math.min(1, from + elapsed);
    }

    private static float ease(float t) {
        t = Mth.clamp(t, 0F, 1F);
        return t * t * (3 - 2 * t);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void opening(ScreenEvent.Opening event) {
        Minecraft mc = Minecraft.getInstance();
        Screen next = event.getNewScreen();
        if (!valid(mc) || next == active || next instanceof CreativeModeInventoryScreen) return;
        if (next instanceof BackpackScreen pack) colors = palette(pack.getMenu().kind);
        else if (next instanceof InventoryScreen) colors = ADVENTURER;
        else return;

        // Forge posts Opening before Closing on a direct screen switch.
        double time = now();
        from = phase(time);
        start = time;
        active = (AbstractContainerScreen<?>) next;
        bounds = null; // init() has not positioned the new container yet.
        pendingFrame = null;
        LocalPlayer player = mc.player;
        boolean combat = player.hurtTime > 0
                || player.tickCount - player.getLastHurtByMobTimestamp() < COMBAT_WINDOW;
        duration = combat ? COMBAT_OPEN_TICKS : OPEN_TICKS;
        state = State.OPENING;
        player.playSound(SoundEvents.ARMOR_EQUIP_LEATHER, OPEN_VOLUME, OPEN_PITCH);
    }

    @SubscribeEvent
    public static void closing(ScreenEvent.Closing event) {
        if (event.getScreen() == active) close(Minecraft.getInstance());
    }

    private static void close(Minecraft mc) {
        if (!valid(mc) || active == null) return;
        if (bounds == null) bounds = Bounds.read(active);
        active = null;
        pendingFrame = null;
        double time = now();
        from = phase(time);
        start = time;
        duration = CLOSE_TICKS;
        state = State.CLOSING;
        mc.player.playSound(SoundEvents.ARMOR_EQUIP_LEATHER, CLOSE_VOLUME, CLOSE_PITCH);
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || state == State.IDLE) return;
        Minecraft mc = Minecraft.getInstance();
        if (!valid(mc)) return;
        if (active != null && active != mc.screen) close(mc);
        phase(now());
    }

    private static boolean firstPerson(Minecraft mc) {
        return state != State.IDLE && valid(mc) && mc.options.getCameraType().isFirstPerson();
    }

    private static float look() {
        Minecraft mc = Minecraft.getInstance();
        if (!firstPerson(mc) || ClientCameraTransitionHandler.isActive()
                || ClientWorldIntroCutsceneHandler.isActive()
                || mc.screen instanceof GuildBoardScreen || mc.screen instanceof ParchmentReadScreen) return 0;
        return ease(phase(now()));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void camera(ViewportEvent.ComputeCameraAngles event) {
        float amount = look();
        if (amount > 0) event.setPitch(Mth.clamp(event.getPitch() + LOOK_DOWN_PITCH_DEG * amount, -89F, 89F));
    }

    @SubscribeEvent
    public static void zoom(ViewportEvent.ComputeFov event) {
        float amount = look();
        if (amount > 0) event.setFOV(Math.max(30.0, event.getFOV() - FOV_ZOOM_DEG * amount));
    }

    @SubscribeEvent
    public static void hideItem(RenderHandEvent event) {
        if (firstPerson(Minecraft.getInstance()) && phase(now()) > 0) event.setCanceled(true);
    }

    private static Frame frame(GuiGraphics g) {
        double time = now();
        float t = phase(time);
        float lift = ease(t / LIFT_PORTION);
        float stretch = ease((t - LIFT_PORTION) / (1 - LIFT_PORTION));
        float scale = Math.min(g.guiHeight(), bounds.right - bounds.left) * GUI_ARM_SCALE;
        float center = Mth.lerp(lift, g.guiHeight() + CLOSED_HEIGHT, (bounds.top + bounds.bottom) * 0.5F);
        float sway = stretch * scale * HAND_BREATH * (float) Math.sin(time * BREATH_RAD_PER_TICK);
        return new Frame(Math.round(Mth.lerp(stretch, center, bounds.top)),
                Math.round(Mth.lerp(stretch, center, bounds.bottom)), stretch, sway, scale);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeScreen(ScreenEvent.Render.Pre event) {
        if (active == null || event.getScreen() != active || !firstPerson(Minecraft.getInstance())) return;
        bounds = Bounds.read(active);
        partialTick = event.getPartialTick();
        pendingFrame = frame(event.getGuiGraphics());
    }

    // Vanilla draws tooltips inside render(). Submit the pack and hands once, before the first
    // tooltip if present, so even translucent tooltip backgrounds composite last.
    @SubscribeEvent
    public static void tooltip(RenderTooltipEvent.Pre event) {
        if (pendingFrame != null && Minecraft.getInstance().screen == active) drawPending(event.getGraphics());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void afterScreen(ScreenEvent.Render.Post event) {
        if (event.getScreen() == active) drawPending(event.getGuiGraphics());
    }

    private static void drawPending(GuiGraphics g) {
        Frame f = pendingFrame;
        pendingFrame = null;
        if (f != null && firstPerson(Minecraft.getInstance())) drawPack(g, f, partialTick);
    }

    @SubscribeEvent
    public static void overlay(RenderGuiOverlayEvent.Post event) {
        if (state != State.CLOSING || !VanillaGuiOverlay.HOTBAR.id().equals(event.getOverlay().id())
                || !firstPerson(Minecraft.getInstance())) return;
        GuiGraphics g = event.getGuiGraphics();
        Frame f = frame(g);
        if (state == State.IDLE) return;
        drawPack(g, f, event.getPartialTick());
    }

    // Both passes share the same horizontal limits, including shadows and sleeves.
    private static boolean clip(GuiGraphics g, Frame f, boolean lower) {
        int top = 0, bottom = g.guiHeight();
        if (f.stretch >= 0.99F) {
            if (lower) top = Math.max(top, bounds.bottom);
            else bottom = Math.min(bottom, bounds.top);
        }
        if (top >= bottom) return false;
        g.enableScissor(bounds.left, top, bounds.right, bottom);
        return true;
    }

    private static void drawPack(GuiGraphics g, Frame f, float partial) {
        g.pose().pushPose();
        try {
            g.pose().translate(0, 0, RIM_Z);
            g.drawManaged(() -> {
                half(g, f, false);
                half(g, f, true);
            });
        } finally {
            g.pose().popPose();
        }
        hands(g, f, partial);
    }

    // The inner edges start at a shared seam. As they separate, the body
    // folds into the two rims, leaving the opening between them transparent.
    private static void half(GuiGraphics g, Frame f, boolean lower) {
        if (!clip(g, f, lower)) return;
        try {
            int height = Math.round(Mth.lerp(f.stretch, CLOSED_HEIGHT * 0.5F,
                    lower ? BASE_HEIGHT : FLAP_HEIGHT));
            int top = lower ? f.bottom : f.top - height;
            int bottom = top + height;
            int l = bounds.left, r = bounds.right, mid = (l + r) / 2;
            g.fill(l, top + 3, r, bottom - 3, 0xff271923);
            g.fill(l + 3, top, r - 3, bottom, 0xff271923);
            g.fill(l + 2, top + 3, r - 2, bottom - 3, colors.leather());
            g.fill(l + 5, top + 1, r - 5, bottom - 1, colors.cloth());
            if (lower) {
                int base = bottom - BASE_HEIGHT;
                if (base > top + 6) {
                    // Twin stitched pockets below the buckle strap.
                    pocket(g, l + 12, mid - 13, top + 3, base);
                    pocket(g, mid + 13, r - 12, top + 3, base);
                }
                g.fill(mid - 6, top, mid + 6, bottom - 2, colors.leather());
                g.fill(l + 2, base + 2, r - 2, bottom - 2, colors.leather());
                g.fill(l + 4, bottom - 3, r - 4, bottom - 1, 0x680f0914);
                stitch(g, l + 14, r - 14, bottom - 6);
                stud(g, l + 8, bottom - 6);
                stud(g, r - 8, bottom - 6);
                g.fill(l + 3, top, r - 3, top + 2, 0xff24151b);
            } else {
                int handle = Math.round(10 * (1 - f.stretch));
                if (handle > 0) {
                    g.fill(mid - 18, top - handle, mid + 18, top - handle + 3, colors.leather());
                    g.fill(mid - 18, top - handle, mid - 14, top, colors.leather());
                    g.fill(mid + 14, top - handle, mid + 18, top, colors.leather());
                }
                g.fill(l + 6, top + 1, r - 6, top + 2, colors.trim());
                stitch(g, l + 8, r - 8, top + 4);
                for (int i = 0; i < 4; i++) {
                    int inset = 6 + i * 12;
                    int hem = bottom - 9 + 2 * i;
                    g.fill(l + inset, top + 6, r - inset, hem, colors.leather());
                    g.fill(l + inset, hem, r - inset, hem + 1, 0x800e0912);
                }
                g.fill(l + 3, bottom - 2, r - 3, bottom, 0xff24151b);
                int cy = bottom - 6;
                int half = CLASP_HALF;
                g.fill(mid - half - 2, top, mid + half + 2, bottom, colors.leather());
                g.fill(mid - half, cy - 4, mid + half, cy + 4, 0xff39222a);
                g.fill(mid - half, cy - 4, mid + half, cy + 3, colors.metal());
                g.fill(mid - half + 2, cy - 2, mid + half - 2, cy + 1, colors.leather());
                g.fill(mid - half, cy - 4, mid + half, cy - 3, 0x99ffffff);
                g.fill(mid - 1, cy - 2, mid + 1, cy + 2, colors.metal());
            }
        } finally {
            g.disableScissor();
        }
    }

    private static void pocket(GuiGraphics g, int l, int r, int top, int bottom) {
        g.fill(l, top, r, bottom, colors.leather());
        g.fill(l + 2, top + 2, r - 2, bottom - 1, colors.cloth());
        int hem = top + (bottom - top) / 2;
        g.fill(l, top, r, hem, colors.leather());
        stitch(g, l + 3, r - 3, hem - 1);
        if (hem - top >= 5) stud(g, (l + r) / 2, hem);
    }

    private static void stitch(GuiGraphics g, int l, int r, int y) {
        for (int x = l; x + STITCH_LENGTH <= r; x += STITCH_STEP) {
            g.fill(x, y, x + STITCH_LENGTH, y + 1, colors.trim());
        }
    }

    private static void stud(GuiGraphics g, int x, int y) {
        g.fill(x - 2, y - 2, x + 2, y + 2, 0xff372028);
        g.fill(x - 1, y - 2, x + 2, y + 1, colors.metal());
        g.fill(x - 1, y - 2, x + 1, y - 1, 0xbbffffff);
    }

    private static void hands(GuiGraphics g, Frame f, float partial) {
        Minecraft mc = Minecraft.getInstance();
        var dispatcher = mc.getEntityRenderDispatcher();
        if (!(dispatcher.getRenderer(mc.player) instanceof PlayerRenderer renderer)) return;
        int light = dispatcher.getPackedLightCoords(mc.player, partial);
        int packed = LightTexture.pack(Math.max(MIN_BLOCK_LIGHT, LightTexture.block(light)), LightTexture.sky(light));
        g.flush();
        Lighting.setupForEntityInInventory();
        RenderSystem.enableDepthTest();
        try {
            arm(g, renderer, mc.player, packed, f, false);
            arm(g, renderer, mc.player, packed, f, true);
        } finally {
            Lighting.setupFor3DItems();
        }
    }

    private static void arm(GuiGraphics g, PlayerRenderer renderer, LocalPlayer player,
                            int light, Frame f, boolean right) {
        if (!clip(g, f, right)) return;
        float x = right ? bounds.right - GRIP_INSET : bounds.left + GRIP_INSET;
        float y = (right ? f.bottom : f.top) + f.sway;
        float roll = right ? Mth.lerp(f.stretch, 180F - FOLDED_ROLL, RIGHT_ROLL)
                : Mth.lerp(f.stretch, -FOLDED_ROLL, LEFT_ROLL);
        var pose = g.pose();
        pose.pushPose();
        try {
            int sx = Math.round(x), sy = Math.round(y) + (right ? 4 : -4);
            int radius = Math.round(f.scale * 0.13F);
            g.fill(sx - radius, sy - 3, sx + radius, sy + 5, RIM_Z + 1, 0x53150806);
            g.fill(sx - radius / 2, sy - 2, sx + radius / 2, sy + 3, RIM_Z + 2, 0x66150806);
            pose.translate(x, y, HAND_Z);
            pose.mulPoseMatrix(new Matrix4f().scaling(f.scale, f.scale, -Math.min(f.scale, ARM_DEPTH)));
            pose.mulPose(Axis.ZP.rotationDegrees(roll));
            pose.mulPose(Axis.XP.rotationDegrees(ARM_PITCH));
            pose.mulPose(Axis.YP.rotationDegrees(right ? ARM_YAW : -ARM_YAW));
            pose.translate((right ? 5 : -5) / 16F, -12 / 16F, 0);
            if (right) renderer.renderRightHand(pose, g.bufferSource(), light, player);
            else renderer.renderLeftHand(pose, g.bufferSource(), light, player);
            g.bufferSource().endBatch();
        } finally {
            pose.popPose();
            g.disableScissor();
        }
    }
}
