package com.example.isekai_life.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

import java.util.Locale;

/**
 * 额外血量的 HUD：快捷栏正上方一条暗红细条 + 右侧数字。
 *
 * <h2>为什么不做成「血条右端加暗红心」</h2>
 * 会诊的体验席位主张画暗红心，理由是「MC 玩家读心不读横条」。但原版 {@code Gui#renderHearts}
 * 的心形位置依赖 {@code guiTicks} 抖动、吸收心、中毒/凋零/冰冻心，横向偏移量随效果变——
 * 精确对齐需要复刻一整段渲染逻辑，而且任何一个用同样手段画心的模组都会和我们抢像素。
 * 1.0 用独立细条，代价是「不读心」；换到 1.1 再评估叠心。
 *
 * <h2>位置</h2>
 * {@code height - 44} 起，高 4，宽 120 居中。这个位置在经验条（{@code height - 29}）上方
 * 且远低于准星，界面缩放 2/3/4 下都不会压到准星。
 */
public class BerserkerHud implements IGuiOverlay {

    private static final int BAR_WIDTH = 120;
    private static final int BAR_HEIGHT = 4;

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        if (!ClientBerserkerData.isBerserker()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || minecraft.player.isSpectator()) {
            return;
        }

        double pool = ClientBerserkerData.getPool();
        double cap = ClientBerserkerData.getCap();
        if (cap <= 0.0D) {
            return;
        }

        int x = (screenWidth - BAR_WIDTH) / 2;
        int y = screenHeight - 44;

        // 外框 + 底槽
        graphics.fill(x - 1, y - 1, x + BAR_WIDTH + 1, y + BAR_HEIGHT + 1, 0xC0000000);
        graphics.fill(x, y, x + BAR_WIDTH, y + BAR_HEIGHT, 0xFF2A0A0A);

        // 实际填充：低于 20% 换成更亮的警示色，让「池子快空了」在大混战里也能一眼看见
        double ratio = Math.min(1.0D, pool / cap);
        int fillWidth = (int) Math.round(BAR_WIDTH * ratio);
        if (fillWidth > 0) {
            int body = ratio <= 0.2D ? 0xFFD84040 : 0xFF9B1B1B;
            int highlight = ratio <= 0.2D ? 0xFFFF7070 : 0xFFC62828;
            graphics.fill(x, y, x + fillWidth, y + BAR_HEIGHT, body);
            graphics.fill(x, y, x + fillWidth, y + 1, highlight);
        }

        // 数字靠右，避免盖住准星下方视线
        String text = String.format(Locale.ROOT, "%.1f / %.0f", pool, cap);
        int textWidth = minecraft.font.width(text);
        int color = ratio <= 0.2D ? 0xFFFF8080 : 0xFFCC5555;
        graphics.drawString(minecraft.font, text,
                x + BAR_WIDTH - textWidth, y - 10, color, true);
    }
}
