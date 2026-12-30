package com.example.isekai_life.client.gui;

import com.example.isekai_life.backpack.BackpackKind;
import com.example.isekai_life.backpack.BackpackRules;
import com.example.isekai_life.inventory.BackpackMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/**
 * 异世界行囊客户端界面：延续 {@link WorkshopScreen} 深蓝描金风格，
 * 主面板左侧为 9×rows 存储区与玩家背包，右侧外挂【功能插件】与【饰品挂扣】模块化侧翼。
 */
public class BackpackScreen extends AbstractContainerScreen<BackpackMenu> {

    private static final int MAIN_WIDTH = 176;
    private static final int WING_WIDTH = 52;

    private Button sortButton;
    private Button filterButton;
    private Button xpButton;

    public BackpackScreen(BackpackMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.imageWidth = MAIN_WIDTH + WING_WIDTH;
        this.imageHeight = 114 + menu.rows * 18;
        this.titleLabelX = 8;
        this.titleLabelY = 5;
        this.inventoryLabelX = 8;
        this.inventoryLabelY = 20 + menu.rows * 18;
    }

    @Override
    protected void init() {
        super.init();
        int x = this.leftPos;
        int y = this.topPos;

        this.sortButton = addRenderableWidget(Button.builder(
                        Component.translatable("isekai.backpack.btn.sort"),
                        btn -> sendMenuButton(BackpackMenu.BTN_SORT))
                .bounds(x + 136, y + 3, 34, 12)
                .build());

        this.filterButton = addRenderableWidget(Button.builder(
                        filterLabel(),
                        btn -> sendMenuButton(BackpackMenu.BTN_CYCLE_FILTER))
                .bounds(x + 92, y + this.inventoryLabelY - 2, 78, 12)
                .build());

        if (this.menu.kind == BackpackKind.RUNESMITH) {
            int wingBtnY = y + (this.menu.pluginCount > 2 ? 130 : 112);
            this.xpButton = addRenderableWidget(Button.builder(
                            Component.translatable("isekai.backpack.btn.withdraw_xp"),
                            btn -> sendMenuButton(BackpackMenu.BTN_WITHDRAW_XP))
                    .bounds(x + MAIN_WIDTH + 4, wingBtnY, WING_WIDTH - 8, 14)
                    .build());
        }
    }

    private void sendMenuButton(int buttonId) {
        if (this.minecraft != null && this.minecraft.gameMode != null) {
            this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, buttonId);
        }
    }

    private Component filterLabel() {
        return switch (this.menu.getFilterMode()) {
            case BackpackRules.FILTER_ORES_AND_MATERIALS ->
                    Component.translatable("isekai.backpack.filter.ores");
            case BackpackRules.FILTER_DISABLED ->
                    Component.translatable("isekai.backpack.filter.off");
            default -> Component.translatable("isekai.backpack.filter.match");
        };
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (this.filterButton != null) {
            this.filterButton.setMessage(filterLabel());
        }
        if (this.xpButton != null) {
            this.xpButton.active = this.menu.getStoredXp() > 0;
        }
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = this.leftPos;
        int y = this.topPos;

        // 1. 主面板背景（深蓝描金）
        g.fill(x, y, x + MAIN_WIDTH, y + this.imageHeight, 0xffba935f);
        g.fill(x + 1, y + 1, x + MAIN_WIDTH - 1, y + this.imageHeight - 1, 0xff152336);
        g.fill(x + 2, y + 2, x + MAIN_WIDTH - 2, y + 16, 0xff263953);

        // 2. 右侧模块化侧翼（插件区 + 挂扣区）
        int wingH = Math.min(this.imageHeight, this.menu.kind == BackpackKind.RUNESMITH
                || this.menu.kind == BackpackKind.WEAVER ? 156 : 134);
        g.fill(x + MAIN_WIDTH - 1, y + 14, x + this.imageWidth, y + 14 + wingH, 0xffba935f);
        g.fill(x + MAIN_WIDTH, y + 15, x + this.imageWidth - 1, y + 13 + wingH, 0xff111d2d);

        // 3. 逐槽绘制底框（按主槽 / 插件槽 / 挂扣槽 / 玩家背包区分边框色）
        for (int i = 0; i < this.menu.slots.size(); i++) {
            Slot slot = this.menu.slots.get(i);
            int sx = x + slot.x;
            int sy = y + slot.y;
            int borderColor;
            if (i < this.menu.mainCount) {
                borderColor = 0xff537080;
            } else if (i < this.menu.mainCount + this.menu.pluginCount) {
                borderColor = 0xff3898c4; // 插件槽：青蓝框
            } else if (i < this.menu.playerStartIndex) {
                borderColor = 0xffa86bd9; // 挂扣槽：紫金框
            } else {
                borderColor = 0xff3f5566;
            }
            g.fill(sx - 1, sy - 1, sx + 17, sy + 17, borderColor);
            g.fill(sx, sy, sx + 16, sy + 16, 0xff0b1423);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(this.font, this.title, this.titleLabelX, this.titleLabelY, 0xffda94);
        g.drawString(this.font, this.playerInventoryTitle, this.inventoryLabelX, this.inventoryLabelY, 0xb4cfdd);

        // 右侧侧翼小标题
        g.drawString(this.font, Component.translatable("isekai.backpack.wing.plugins"),
                MAIN_WIDTH + 6, 18, 0x6ad4f5, false);
        if (this.menu.charmCount > 0) {
            int charmLabelY = this.menu.pluginCount > 2 ? 73 : 55;
            g.drawString(this.font, Component.translatable("isekai.backpack.wing.charms"),
                    MAIN_WIDTH + 6, charmLabelY, 0xd89eff, false);
        }
        if (this.menu.kind == BackpackKind.RUNESMITH) {
            int infoY = this.menu.pluginCount > 2 ? 120 : 102;
            g.drawString(this.font, "XP " + this.menu.getStoredXp(), MAIN_WIDTH + 5, infoY, 0xdf80ff, false);
        } else if (this.menu.kind == BackpackKind.WEAVER) {
            int infoY = 128;
            g.drawString(this.font,
                    Component.translatable("isekai.backpack.wing.source", this.menu.getSourceBuffer()),
                    MAIN_WIDTH + 4, infoY, 0x8ff7ff, false);
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }
}
