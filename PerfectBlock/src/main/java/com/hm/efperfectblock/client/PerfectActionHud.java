package com.hm.efperfectblock.client;

import com.hm.efperfectblock.PerfectBlockMod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 完美格挡 / 完美闪避的屏幕中央提示（纯客户端，HUD 覆盖层，不走聊天栏）。
 *
 * <p>只保留「最近一条」：连续触发时后来的消息直接覆盖前一条并重置计时，
 * 所以连按两次不会出现两行字互相挤压。</p>
 */
@Mod.EventBusSubscriber(modid = PerfectBlockMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PerfectActionHud {
    /** 完全显示的时间占比，剩下的时间线性淡出。 */
    private static final float FADE_START = 0.65F;

    private static String text = "";
    private static int color = 0xFFFFFF;
    private static long shownAt = 0L;
    private static int durationMs = 0;

    private PerfectActionHud() {
    }

    /**
     * 由网络包（主线程）调用。
     *
     * @param rawText      语言 key 或自定义文本
     * @param translatable true = 按客户端当前语言翻译 {@code rawText}
     */
    public static void show(String rawText, boolean translatable, int newColor, int newDurationMs) {
        String resolved = rawText == null ? "" : rawText;

        if (translatable && !resolved.isEmpty()) {
            // 在客户端解析语言 key：中文/英文环境都能显示正确文案
            resolved = Component.translatable(resolved).getString();
        }

        text = resolved;
        color = newColor;
        durationMs = Math.max(200, newDurationMs);
        shownAt = System.currentTimeMillis();

        // 客户端日志：证明「服务端下发 -> 客户端 HUD」这条链路真的通了（截图不可用时靠它取证）
        PerfectBlockMod.LOGGER.info("[{}] hud shown: text='{}' translatable={} color=#{} duration={}ms",
                PerfectBlockMod.MOD_ID, resolved, translatable, String.format("%06X", newColor & 0xFFFFFF),
                durationMs);
    }

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        if (text.isEmpty() || durationMs <= 0) {
            return;
        }

        long elapsed = System.currentTimeMillis() - shownAt;

        if (elapsed >= durationMs) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.options.hideGui || minecraft.player == null || minecraft.font == null) {
            return;
        }

        float progress = (float) elapsed / (float) durationMs;
        float alpha = 1.0F;

        if (progress > FADE_START) {
            alpha = 1.0F - (progress - FADE_START) / (1.0F - FADE_START);
        }

        int alphaByte = Math.max(0, Math.min(255, (int) (alpha * 255.0F)));
        int argb = (alphaByte << 24) | (color & 0xFFFFFF);

        GuiGraphics graphics = event.getGuiGraphics();
        int centerX = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 - 46;
        int width = minecraft.font.width(text);

        // 带阴影：亮色文字在天空/草地背景上都能看清
        graphics.drawString(minecraft.font, text, centerX - width / 2, y, argb, true);
    }
}
