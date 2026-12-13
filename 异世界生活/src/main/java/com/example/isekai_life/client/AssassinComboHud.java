package com.example.isekai_life.client;

import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.SkillNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/**
 * 刺客连击流的「影点」HUD：经验条上方居中的 5 颗槽位。
 *
 * <h2>为什么和血池条分开画</h2>
 * 影点属于<b>刺客连击流</b>，血池属于<b>狂战士</b>；两个职业互斥，但混在一个类里会让
 * 「换血誓后旧资源没清」变成一类隐蔽 bug（转职业后 HUD 还在画上一职业的资源）。
 * 所以两条 HUD 各自独立、各自判门禁。
 *
 * <h2>门禁为什么是「血誓 + 已学影子大师」</h2>
 * 影点不是「所有刺客的资源」，而是<b>连击流</b>的资源：潜行流（暗杀专家）没有影点这套循环，
 * 给它画 5 颗空槽只会让玩家以为「我的点数怎么一直是空的」。所以两个条件都满足才画：
 * <ul>
 *   <li>{@code getOath() == ASSASSIN}：职业对；</li>
 *   <li>{@code has(SHADOW_MASTER)}：走了连击流（影子大师是连击流的并列根）。</li>
 * </ul>
 * 用 {@link ClientSkillTreeData} 的客户端缓存判定，与按键层同一份事实源——
 * 不另开同步通道，服务端拒绝时 HUD 最多多画一帧，下一帧技能树同步就对齐了。
 *
 * <h2>视觉口径</h2>
 * <ul>
 *   <li>亮紫 {@code 0xFFAA44FF} = 当前影点；</li>
 *   <li>暗灰 {@code 0x88333344} = 空槽；</li>
 *   <li>满 4 点起外框泛紫红光（五连击的最后一段是这个流派的核心爆发窗口，
 *       玩家需要「一眼看出还能不能放影舞」，而不是去数 5 个小方块）；</li>
 *   <li>影舞期间在右侧补「影舞 ×虚影数（守护）」——影舞的收益全在虚影数量上，
 *       而保护期决定这几秒能不能贴身打，两者都必须可见。</li>
 * </ul>
 *
 * <h2>位置</h2>
 * {@code height - 44}：与血池条同一行（两者不会同时出现），在经验条（{@code height - 29}）上方，
 * 界面缩放 2/3/4 下都不会压到准星。总宽 46px（5×6 + 4×4），居中。
 */
public class AssassinComboHud implements IGuiOverlay {

    /** 影点槽位固定 5 颗（设计方案的口径，上限也是 5）。 */
    private static final int SLOT_COUNT = 5;
    private static final int SLOT_SIZE = 6;
    private static final int SLOT_GAP = 4;
    private static final int ROW_WIDTH = SLOT_COUNT * SLOT_SIZE + (SLOT_COUNT - 1) * SLOT_GAP;

    /** 经验条在上方 29px，这里再往上留出 15px，与血池条同高。 */
    private static final int Y_OFFSET = 44;

    /** 满 4 点起进入「可爆发」高亮。 */
    private static final int GLOW_THRESHOLD = 4;

    private static final int FILLED = 0xFFAA44FF;
    private static final int FILLED_TOP = 0xFFFFD0FF;
    private static final int EMPTY = 0x88333344;
    private static final int FRAME = 0x99000000;
    private static final int GLOW_OUTER = 0x55CC66FF;
    private static final int GLOW_INNER = 0x33AA44FF;

    /**
     * 两个标签缓存成常量。
     *
     * <p>HUD 每帧都会调 {@link #render}，如果在那里 {@code Component.translatable(...)}，
     * 影舞期间每秒会白造 60 组对象并触发一次翻译查找。{@code TranslatableContents} 本身是
     * 延迟解析的，所以放静态常量不会锁死语言——切换语言后 {@code getString()} 仍读当前表。</p>
     */
    private static final Component LABEL_DANCING =
            Component.translatable("isekai.hud.assassin_combo.dancing");
    private static final Component LABEL_GUARD =
            Component.translatable("isekai.hud.assassin_combo.guard");

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        if (ClientBerserkerData.getOath() != BloodOath.ASSASSIN) {
            return;
        }
        if (!ClientSkillTreeData.has(SkillNode.SHADOW_MASTER)) {
            return;   // 潜行流没有影点循环，不画空槽
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || minecraft.player.isSpectator()) {
            return;
        }

        int points = ClientAssassinComboData.getShadowPoints();
        int x = (screenWidth - ROW_WIDTH) / 2;
        int y = screenHeight - Y_OFFSET;

        // 底板：先铺一层半透明黑，避免亮紫落在浅色地形上发虚
        graphics.fill(x - 2, y - 2, x + ROW_WIDTH + 2, y + SLOT_SIZE + 2, FRAME);

        // ≥4 点：外框泛紫红（由外向内两层，越靠内越亮）
        if (points >= GLOW_THRESHOLD) {
            graphics.fill(x - 4, y - 4, x + ROW_WIDTH + 4, y + SLOT_SIZE + 4, GLOW_OUTER);
            graphics.fill(x - 3, y - 3, x + ROW_WIDTH + 3, y + SLOT_SIZE + 3, GLOW_INNER);
            graphics.fill(x - 2, y - 2, x + ROW_WIDTH + 2, y + SLOT_SIZE + 2, FRAME);
        }

        // 5 颗槽位：已有点数填亮紫 + 顶行高光，其余留暗灰
        for (int i = 0; i < SLOT_COUNT; i++) {
            int sx = x + i * (SLOT_SIZE + SLOT_GAP);
            if (i < points) {
                graphics.fill(sx, y, sx + SLOT_SIZE, y + SLOT_SIZE, FILLED);
                graphics.fill(sx, y, sx + SLOT_SIZE, y + 1, FILLED_TOP);
            } else {
                graphics.fill(sx, y, sx + SLOT_SIZE, y + SLOT_SIZE, EMPTY);
            }
        }

        // 影舞期间：右侧补「影舞 ×N（守护）」
        if (ClientAssassinComboData.isShadowDancing()) {
            String label = LABEL_DANCING.getString();
            int mirages = ClientAssassinComboData.getMirageCount();
            if (mirages > 0) {
                label = label + " ×" + mirages;
            }
            if (ClientAssassinComboData.isMirageProtected()) {
                label = label + " " + LABEL_GUARD.getString();
            }
            graphics.drawString(minecraft.font, label,
                    x + ROW_WIDTH + 6, y - 1, 0xFFCC88FF, true);
        }
    }
}
