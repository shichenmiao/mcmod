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
    private static Frame pendingHands;
    private static float partialTick;

    private ClientBackpackAnimHandler() {}

    private static double now() {
        return System.nanoTime() / 50_000_000.0;
    }

    private static boolean valid(Minecraft mc) {
        if (mc.level != null && mc.player != null && mc.player.isAlive()) return true;
        state = State.IDLE;
        active = null;
        pendingHands = null;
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
        pendingHands = null;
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
        pendingHands = null;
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
        float center = Mth.lerp(lift, g.guiHeight() + scale, (bounds.top + bounds.bottom) * 0.5F);
        float sway = stretch * scale * HAND_BREATH * (float) Math.sin(time * BREATH_RAD_PER_TICK);
        return new Frame(Math.round(Mth.lerp(stretch, center, bounds.top)),
                Math.round(Mth.lerp(stretch, center, bounds.bottom)), stretch, sway, scale);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeScreen(ScreenEvent.Render.Pre event) {
        if (active == null || event.getScreen() != active || !firstPerson(Minecraft.getInstance())) return;
        bounds = Bounds.read(active);
        partialTick = event.getPartialTick();
        pendingHands = frame(event.getGuiGraphics());
        shell(event.getGuiGraphics(), pendingHands);
    }

    // Vanilla draws tooltips inside render(). Submit hands once, before the first
    // tooltip if present, so even translucent tooltip backgrounds composite last.
    @SubscribeEvent
    public static void tooltip(RenderTooltipEvent.Pre event) {
        if (pendingHands != null && Minecraft.getInstance().screen == active) drawPending(event.getGraphics());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void afterScreen(ScreenEvent.Render.Post event) {
        if (event.getScreen() == active) drawPending(event.getGuiGraphics());
    }

    private static void drawPending(GuiGraphics g) {
        Frame f = pendingHands;
        pendingHands = null;
        if (f != null && firstPerson(Minecraft.getInstance())) hands(g, f, partialTick);
    }

    @SubscribeEvent
    public static void overlay(RenderGuiOverlayEvent.Post event) {
        if (state != State.CLOSING || !VanillaGuiOverlay.HOTBAR.id().equals(event.getOverlay().id())
                || !firstPerson(Minecraft.getInstance())) return;
        GuiGraphics g = event.getGuiGraphics();
        Frame f = frame(g);
        if (state == State.IDLE) return;
        shell(g, f);
        hands(g, f, event.getPartialTick());
    }

    private static boolean bookOpen() {
        return active instanceof InventoryScreen inventory && inventory.getRecipeBookComponent().isVisible();
    }

    private static boolean effectsVisible() {
        return active instanceof InventoryScreen inventory && inventory.canSeeEffects()
                && !Minecraft.getInstance().player.getActiveEffects().isEmpty();
    }

    private static void shell(GuiGraphics g, Frame f) {
        g.pose().pushPose();
        try {
            g.pose().translate(0, 0, RIM_Z);
            // Scissor changes flush managed batches, keeping each lip separate.
            g.drawManaged(() -> {
                if (!bookOpen()) gusset(g, bounds.left - GUSSET, f);
                if (!effectsVisible()) gusset(g, bounds.right, f);
                rim(g, f.top, true);
                rim(g, f.bottom, false);
            });
        } finally {
            g.pose().popPose();
        }
    }

    private static void gusset(GuiGraphics g, int x, Frame f) {
        int y = f.top - FLAP_HEIGHT + 4, end = f.bottom + BASE_HEIGHT - 3;
        g.fill(x, y, x + GUSSET, end, 0xff241821);
        g.fill(x + 1, y + 1, x + GUSSET - 1, end - 1, colors.leather());
        g.fill(x + 2, y + 2, x + 4, end - 2, colors.cloth());
        g.fill(x + GUSSET - 3, y + 2, x + GUSSET - 1, end - 2, 0x660e0912);
        for (int i = y + 4; i < end - 4; i += STITCH_STEP) {
            g.fill(x + 4, i, x + 5, i + STITCH_LENGTH, colors.trim());
        }
    }

    private static void rim(GuiGraphics g, int edge, boolean flap) {
        int y = flap ? edge - FLAP_HEIGHT : edge;
        int end = flap ? edge : edge + BASE_HEIGHT;
        int l = bounds.left, r = bounds.right, mid = (l + r) / 2;
        if (active != null) {
            if (y < bounds.top) end = Math.min(end, bounds.top);
            else if (end > bounds.bottom) y = Math.max(y, bounds.bottom);
            else return;
        }
        if (y >= g.guiHeight() || end <= 0 || y >= end) return;
        g.enableScissor(l - GUSSET, Math.max(0, y), r + GUSSET, Math.min(g.guiHeight(), end));
        try {
            int top = flap ? edge - FLAP_HEIGHT : edge;
            int bottom = flap ? edge : edge + BASE_HEIGHT;
            int seam = flap ? top + 4 : bottom - 5;
            int lip = flap ? bottom - 3 : top;
            g.fill(l - 7, top + 3, r + 7, bottom - 2, 0xff271923);
            g.fill(l - 4, top + 1, r + 4, bottom - 1, colors.leather());
            g.fill(l, top, r, bottom, colors.leather());
            g.fill(l + 2, top + 1, r - 2, bottom - 3, colors.cloth());
            g.fill(l + 3, top + 1, r - 3, top + 2, colors.trim());
            if (flap) {
                for (int i = 0; i < 3; i++) {
                    int inset = 7 + i * 8;
                    g.fill(l + inset, top + 7 + i * 2, r - inset, bottom - 2, colors.leather());
                }
            } else {
                g.fill(l, bottom - 3, r, bottom, 0x680f0914);
                g.fill(l, top + 3, l + 16, bottom - 1, colors.leather());
                g.fill(r - 16, top + 3, r, bottom - 1, colors.leather());
            }
            g.fill(l - 5, lip, r + 5, lip + 3, 0xff24151b);
            for (int x = l + 5; x < r - 5; x += STITCH_STEP) {
                g.fill(x, seam, x + STITCH_LENGTH, seam + 1, colors.trim());
            }
            int cy = flap ? bottom - 7 : top + 6;
            stud(g, l + 8, cy);
            stud(g, r - 8, cy);
            int half = CLASP_HALF;
            g.fill(mid - half - 2, top, mid + half + 2, bottom, colors.leather());
            g.fill(mid - half, cy - 4, mid + half, cy + 4, 0xff39222a);
            g.fill(mid - half, cy - 4, mid + half, cy + 3, colors.metal());
            g.fill(mid - half + 2, cy - 2, mid + half - 2, cy + 1, colors.leather());
            g.fill(mid - half, cy - 4, mid + half, cy - 3, 0x99ffffff);
            g.fill(mid - 1, cy - 2, mid + 1, cy + 2, colors.metal());
        } finally {
            g.disableScissor();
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
        int left = 0, top = 0, rightEdge = g.guiWidth(), bottom = g.guiHeight();
        if (active != null) {
            if (right) {
                left = bounds.right;
                if (effectsVisible()) top = bounds.bottom;
            } else {
                rightEdge = bounds.left;
                if (bookOpen()) bottom = bounds.top;
            }
        }
        if (left >= rightEdge || top >= bottom) return;
        float x = right ? bounds.right + GRIP_OFFSET : bounds.left - GRIP_OFFSET;
        float y = (right ? f.bottom + BASE_HEIGHT * 0.4F : f.top - FLAP_HEIGHT * 0.4F) + f.sway;
        float roll = right ? Mth.lerp(f.stretch, FOLDED_ROLL, RIGHT_ROLL)
                : Mth.lerp(f.stretch, -FOLDED_ROLL, LEFT_ROLL);
        g.enableScissor(left, top, rightEdge, bottom);
        var pose = g.pose();
        pose.pushPose();
        try {
            int sx = Math.round(x), sy = Math.round(y);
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
