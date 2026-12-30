package com.example.isekai_sins.client;

import com.example.isekai_sins.IsekaiSins;
import com.example.isekai_sins.client.hud.SinBossStatusHud;
import com.example.isekai_sins.client.renderer.MirageDecoyRenderer;
import com.example.isekai_sins.client.renderer.PermafrostCrownRenderer;
import com.example.isekai_sins.network.FrozenShotPacket;
import com.example.isekai_sins.network.SinCurioActionPacket;
import com.example.isekai_sins.network.SinNetworkHandler;
import com.example.isekai_sins.registry.SinEntities;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterGuiOverlaysEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

/**
 * DLC 客户端入口：
 * <ul>
 *   <li>FORGE 总线（本类自身）：J/K 按键发包、真实妄想的紫边屏幕计时与渲染、冻结箭矢位置保持；</li>
 *   <li>MOD 总线（嵌套 {@link Setup}）：HUD、渲染器、按键注册与客户端初始化。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID, value = Dist.CLIENT)
public final class SinClientEvents {

    private static KeyMapping key(String name, int code) {
        return new KeyMapping("key.isekai_sins." + name, code, "key.categories.isekai_sins");
    }

    private static final KeyMapping HEAD = key("head", GLFW.GLFW_KEY_J);
    private static final KeyMapping MIRAGE = key("mirage", GLFW.GLFW_KEY_K);

    private static int dream;

    private SinClientEvents() {
    }

    /** 冻结箭矢的客户端位置保持（原 WorkshopKeys.hold）。 */
    public static void hold(FrozenShotPacket packet) {
        var l = Minecraft.getInstance().level;
        if (l != null && l.getEntity(packet.id()) instanceof net.minecraft.world.entity.projectile.Projectile shot) {
            shot.getPersistentData().putLong("isekai:shot_until", packet.until());
            shot.setPos(packet.x(), packet.y(), packet.z());
            shot.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        }
    }

    /** 真实妄想的屏幕效果时长（tick）。 */
    public static void dream(int ticks) {
        dream = ticks;
    }

    // ==================================================================
    // MOD 总线：HUD / 渲染器 / 按键 / 客户端初始化
    // ==================================================================
    @Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID, value = Dist.CLIENT,
            bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Setup {

        private Setup() {
        }

        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) {
            e.register(HEAD);
            e.register(MIRAGE);
        }

        @SubscribeEvent
        public static void overlays(RegisterGuiOverlaysEvent e) {
            e.registerAbove(VanillaGuiOverlay.BOSS_EVENT_PROGRESS.id(), "sin_boss_status", new SinBossStatusHud());
        }

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(SinEntities.MIRAGE.get(), MirageDecoyRenderer::new);
            // WRATH_BOSS 的渲染器由 WrathBossRenderer 自身通过 MOD 总线注册，这里不重复注册。
        }

        @SubscribeEvent
        public static void setup(FMLClientSetupEvent e) {
            e.enqueueWork(() -> {
                NineLivesCatRenderer.setup();
                if (ModList.get().isLoaded("curios")) {
                    PermafrostCrownRenderer.install();
                }
            });
        }
    }

    // ==================================================================
    // FORGE 总线：按键 / 梦境计时 / 紫边渲染
    // ==================================================================
    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) {
            return;
        }
        var mc = Minecraft.getInstance();
        if (mc.player == null) {
            dream = 0;
            return;
        }
        if (dream > 0 && !mc.isPaused()) {
            dream--;
        }
        if (mc.screen != null) {
            return;
        }
        while (HEAD.consumeClick()) {
            SinNetworkHandler.sendToServer(new SinCurioActionPacket(0));
        }
        while (MIRAGE.consumeClick()) {
            SinNetworkHandler.sendToServer(new SinCurioActionPacket(1));
        }
    }

    /** 原 WorkshopKeys.overlay：真实妄想期间绘制紫边与星点。 */
    @SubscribeEvent
    public static void overlay(RenderGuiEvent.Post e) {
        if (dream <= 0) {
            return;
        }
        var g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        for (int i = 0; i < 24; i++) {
            int c = ((24 - i) * 4 << 24) | 0x9769ec;
            g.fill(i, i, w - i, i + 1, c);
            g.fill(i, h - i - 1, w - i, h - i, c);
            g.fill(i, i, i + 1, h - i, c);
            g.fill(w - i - 1, i, w - i, h - i, c);
        }
        for (int i = 0; i < 70; i++) {
            int x = (i * 139 + dream / 3) % w, y = i * 71 % 18;
            if (i % 2 == 0) {
                y = h - 1 - y;
            }
            g.fill(x - 1, y, x + 2, y + 1, 0x99ccffff);
            g.fill(x, y - 1, x + 1, y + 2, 0x99ffffff);
        }
    }
}
