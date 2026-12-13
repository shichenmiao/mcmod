package com.example.isekai_life.client;

import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.SkillNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

/**
 * 剑士双资源 HUD：盾卫流的「盾势」与剑势流的「剑势」，都是一排小槽位。
 *
 * <h2>为什么把两条流放到同一个图层里</h2>
 * 盾卫与剑意在数据层<b>互斥</b>（同属 {@code swordsman_root}），一个玩家只会走其中一条。
 * 拆成两个 {@code registerAbove} 图层的话，注册名要多一个、还要在各自类里各写一遍
 * 「职业 + 隐藏 GUI + 观察者」三重前置判断——两份几乎相同的代码，只有槽位形状不同。
 * 所以这里一个图层、内部二选一：在 {@link #render} 里先判流派，再决定画哪一套。
 *
 * <h2>为什么以「是否学过某个节点」而不是「服务端推来的上限 &gt; 0」当流派判据</h2>
 * 刚登录、或者刚点完节点但 {@code SyncSwordsmanPacket} 还没到的那一瞬，服务端数值仍是 0。
 * 若只认数值，HUD 会在那一瞬整块消失再出现（视觉上是「抽搐」）。学过节点是本地技能树缓存，
 * 登录即有、点完即到，用它当「该不该画」的开关更稳；<b>画几格亮</b>仍然只认服务端数值。
 *
 * <h2>位置与尺寸</h2>
 * 与 {@link BerserkerHud} 共用 {@code height - 44} 这一行（经验条之上）：
 * 三个职业的资源互斥，不会同时出现。槽位 8×8、间距 3，整组水平居中。
 */
public class SwordsmanHud implements IGuiOverlay {

    /** 单格边长。8 在 GUI 缩放 2/3/4 下都能看出「盾 / 刃」的形状，再小就只剩一个色点。 */
    private static final int SLOT_SIZE = 8;
    /** 格间距。留 3 而不是 1：满层时要在每格外画 1px 描边，间距太小会糊成一片。 */
    private static final int SLOT_GAP = 3;
    /** 盾势上限固定 5 层（{@code 重盾蓄能} 的文档口径），不随节点变化。 */
    private static final int SHIELD_SLOTS = 5;
    /** 剑势在没有断钢决斗时的基础上限 5 层。 */
    private static final int BLADE_BASE_SLOTS = 5;
    /** 学了断钢决斗后的剑势上限 6 层。 */
    private static final int BLADE_RAISED_SLOTS = 6;

    /** 已有层数：亮金。 */
    private static final int SHIELD_FILLED = 0xFFE6B800;
    /** 已有层数：亮青。 */
    private static final int BLADE_FILLED = 0xFF38D6FF;
    /** 空槽：暗灰。与 {@link BerserkerHud} 的底槽同色系，压得住不抢视线。 */
    private static final int SLOT_EMPTY = 0x88333344;
    /** 满层描边：金白（「满层边框泛金白光」）。 */
    private static final int BLADE_FULL_GLOW = 0xFFFFE8A0;

    /** 盾势标签色（壁垒誓约 / 不动要塞）。 */
    private static final int SHIELD_LABEL_COLOR = 0xFFFFD966;
    /** 剑势标签色（余波）。 */
    private static final int BLADE_LABEL_COLOR = 0xFF9FF0FF;

    @Override
    public void render(ForgeGui gui, GuiGraphics graphics, float partialTick, int screenWidth, int screenHeight) {
        if (ClientBerserkerData.getOath() != BloodOath.SWORDSMAN) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.options.hideGui || minecraft.player.isSpectator()) {
            return;
        }

        // 脏存档的两条线同时成立时只画盾势：盾卫的层数有 5 格固定上限，剑势可能被断钢决斗撑到 6 格，
        // 两条叠在一起会互相压像素。互斥组在正常流程下保证不会发生，这里只是兜底。
        if (ClientSkillTreeData.has(SkillNode.HEAVY_SHIELD_CHARGE)) {
            renderShieldStacks(graphics, minecraft, screenWidth, screenHeight);
            return;
        }
        if (ClientSkillTreeData.has(SkillNode.SWORDSMAN_BLADE_INTENT)) {
            renderBladeStacks(graphics, minecraft, screenWidth, screenHeight);
        }
    }

    /**
     * 盾卫流：5 颗金盾「盾势」。
     *
     * <p>亮金 = 已有层数，暗灰 = 空槽。壁垒誓约 / 不动要塞激活时在整组右侧挂一个简短中文标签——
     * 这两个状态都是「按了 V、正在生效」的短时爆发，光靠槽位看不出，必须有一个字面的提示。</p>
     */
    private void renderShieldStacks(GuiGraphics graphics, Minecraft minecraft,
                                    int screenWidth, int screenHeight) {
        int stacks = ClientSwordsmanData.getShieldStacks();
        int totalWidth = SLOT_SIZE * SHIELD_SLOTS + SLOT_GAP * (SHIELD_SLOTS - 1);
        int startX = (screenWidth - totalWidth) / 2;
        int y = screenHeight - 44;

        for (int i = 0; i < SHIELD_SLOTS; i++) {
            int x = startX + i * (SLOT_SIZE + SLOT_GAP);
            drawShieldSlot(graphics, x, y, i < stacks ? SHIELD_FILLED : SLOT_EMPTY);
        }

        // 两个状态理论上不并存（都是 V 键大招，各自有冷却），同时出现时优先显示更「硬」的不动要塞。
        Component label = null;
        if (ClientSwordsmanData.isImmovable()) {
            label = Component.translatable("isekai.hud.swordsman_fortress");
        } else if (ClientSwordsmanData.isBulwarkVowing()) {
            label = Component.translatable("isekai.hud.swordsman_bulwark");
        }
        if (label != null) {
            int labelX = startX + totalWidth + 6;
            if (labelX + minecraft.font.width(label) > screenWidth - 2) {
                // 极窄窗口 / 超大 GUI 缩放时贴住右边界，宁可压住槽位也不画到屏幕外
                labelX = screenWidth - minecraft.font.width(label) - 2;
            }
            graphics.drawString(minecraft.font, label, labelX, y, SHIELD_LABEL_COLOR, true);
        }
    }

    /**
     * 剑势流：5 或 6 颗青蓝「剑势」。
     *
     * <p>格数取服务端推来的 {@code bladeMaxStacks}（学了断钢决斗才是 6）；刚登录、包还没到时
     * 该值为 0，用「是否学过断钢决斗」本地推一个 5/6 兜底，避免 HUD 先消失再出现。
     * 满层时每格加一圈金白描边，表示「下一击可以引爆 / 可以放余波」。</p>
     */
    private void renderBladeStacks(GuiGraphics graphics, Minecraft minecraft,
                                   int screenWidth, int screenHeight) {
        int maxStacks = ClientSwordsmanData.getBladeMaxStacks();
        if (maxStacks <= 0) {
            maxStacks = ClientSkillTreeData.has(SkillNode.STEEL_BREAKER_DUEL)
                    ? BLADE_RAISED_SLOTS : BLADE_BASE_SLOTS;
        }
        int stacks = ClientSwordsmanData.getBladeStacks();
        boolean full = stacks >= maxStacks;

        int totalWidth = SLOT_SIZE * maxStacks + SLOT_GAP * (maxStacks - 1);
        int startX = (screenWidth - totalWidth) / 2;
        int y = screenHeight - 44;

        for (int i = 0; i < maxStacks; i++) {
            int x = startX + i * (SLOT_SIZE + SLOT_GAP);
            if (full) {
                // 满层光晕：外扩 1px 的方框（不填充内部，避免把空槽染成「已满」的错觉）
                drawOutline(graphics, x - 1, y - 1, SLOT_SIZE + 2, SLOT_SIZE + 2, BLADE_FULL_GLOW);
            }
            drawBladeSlot(graphics, x, y, i < stacks ? BLADE_FILLED : SLOT_EMPTY);
        }

        if (ClientSwordsmanData.isAftershocking()) {
            Component label = Component.translatable("isekai.hud.swordsman_aftershock");
            int labelX = startX + totalWidth + 6;
            if (labelX + minecraft.font.width(label) > screenWidth - 2) {
                labelX = screenWidth - minecraft.font.width(label) - 2;
            }
            graphics.drawString(minecraft.font, label, labelX, y, BLADE_LABEL_COLOR, true);
        }
    }

    /**
     * 画一颗盾形槽位：上半 6 行满宽，向下收两格收成盾尖。
     *
     * <p>8×8 的像素尺寸下，只有「上宽下窄」这个特征还能被认成盾——完整的盾牌弧线在这里没有信息量。</p>
     */
    private static void drawShieldSlot(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x, y, x + SLOT_SIZE, y + 6, color);
        graphics.fill(x + 1, y + 6, x + SLOT_SIZE - 1, y + 7, color);
        graphics.fill(x + 2, y + 7, x + SLOT_SIZE - 2, y + SLOT_SIZE, color);
    }

    /** 画一颗剑势槽位：竖菱形（上下各收 1px），与盾形在同尺寸下形状可区分。 */
    private static void drawBladeSlot(GuiGraphics graphics, int x, int y, int color) {
        graphics.fill(x + 3, y, x + 5, y + 1, color);
        graphics.fill(x + 2, y + 1, x + 6, y + 7, color);
        graphics.fill(x + 3, y + 7, x + 5, y + SLOT_SIZE, color);
    }

    /** 空心方框（只用四条 1px 边，不填充内部）。 */
    private static void drawOutline(GuiGraphics graphics, int x, int y, int width, int height, int color) {
        graphics.fill(x, y, x + width, y + 1, color);
        graphics.fill(x, y + height - 1, x + width, y + height, color);
        graphics.fill(x, y, x + 1, y + height, color);
        graphics.fill(x + width - 1, y, x + width, y + height, color);
    }
}
