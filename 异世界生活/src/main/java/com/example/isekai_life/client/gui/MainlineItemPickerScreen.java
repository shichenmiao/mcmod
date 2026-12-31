package com.example.isekai_life.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * 主线物品选择器（深蓝羊皮纸风格）。
 *
 * <p>全量列出 {@link ForgeRegistries#ITEMS}（排除 {@link Items#AIR}），支持按物品中文名
 * （{@code getDescription().getString()}）或注册名（{@code ResourceLocation.toString()}）
 * 做不区分大小写的模糊过滤；11 列 × 6 行图标网格分页，滚轮或上下页按钮翻页。</p>
 */
public final class MainlineItemPickerScreen extends Screen {

    private static final int COLS = 11;
    private static final int ROWS = 6;
    private static final int CELL = 24;
    private static final int PAGE_SIZE = COLS * ROWS;

    private final Screen parent;
    private final String initialFilter;
    private final Consumer<String> onSelected;
    private final List<ItemEntry> allItems = new ArrayList<>();
    private final List<ItemEntry> filtered = new ArrayList<>();

    private EditBox searchBox;
    private GuildUiTheme.GoldButton prevButton;
    private GuildUiTheme.GoldButton nextButton;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int gridX;
    private int gridY;
    private int page;
    private String filterText;
    private String lastQuery;

    public MainlineItemPickerScreen(Screen parent, String initialFilter, Consumer<String> onSelected) {
        super(Component.literal("选择物品"));
        this.parent = parent;
        this.initialFilter = initialFilter == null ? "" : initialFilter;
        this.filterText = this.initialFilter;
        this.onSelected = onSelected == null ? id -> { } : onSelected;
    }

    @Override
    protected void init() {
        panelW = Math.min(width - 24, 340);
        panelH = Math.min(height - 24, 240);
        panelX = (width - panelW) / 2;
        panelY = (height - panelH) / 2;

        loadItems();

        gridX = panelX + (panelW - COLS * CELL) / 2;
        gridY = panelY + 34;
        int navY = gridY + ROWS * CELL + 8;
        int navW = 44;

        prevButton = addRenderableWidget(new GuildUiTheme.GoldButton(
                gridX, navY, navW, "上一页", GuildUiTheme.Style.NORMAL, () -> turnPage(-1)));
        nextButton = addRenderableWidget(new GuildUiTheme.GoldButton(
                gridX + COLS * CELL - navW, navY, navW, "下一页", GuildUiTheme.Style.NORMAL, () -> turnPage(1)));

        int cancelW = 44;
        int topY = panelY + 8;
        int searchW = Math.max(40, panelW - 20 - cancelW - 6);
        searchBox = new EditBox(font, panelX + 10, topY, searchW, 18, Component.literal("搜索物品"));
        searchBox.setMaxLength(128);
        searchBox.setHint(Component.literal("搜索中文名 / 注册名"));
        searchBox.setResponder(this::applyFilter);
        searchBox.setValue(filterText);
        addRenderableWidget(searchBox);

        addRenderableWidget(new GuildUiTheme.GoldButton(
                panelX + panelW - 10 - cancelW, topY, cancelW, "取消", GuildUiTheme.Style.NORMAL,
                () -> Minecraft.getInstance().setScreen(parent)));

        applyFilter(filterText);
    }

    private void loadItems() {
        if (!allItems.isEmpty()) {
            return;
        }
        for (var id : ForgeRegistries.ITEMS.getKeys()) {
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (item == null || item == Items.AIR) {
                continue;
            }
            // 1.20.1 必须用 getDescription()：无参 getName() 会走混淆命名，不能用于展示/过滤。
            String name = item.getDescription().getString();
            allItems.add(new ItemEntry(new ItemStack(item), name, id.toString()));
        }
        allItems.sort(Comparator.comparing(ItemEntry::id));
    }

    private void applyFilter(String text) {
        filterText = text == null ? "" : text;
        String query = filterText.trim().toLowerCase(Locale.ROOT);
        if (lastQuery == null || !lastQuery.equals(query)) {
            lastQuery = query;
            page = 0;
        }
        filtered.clear();
        for (ItemEntry entry : allItems) {
            if (query.isEmpty()
                    || entry.name().toLowerCase(Locale.ROOT).contains(query)
                    || entry.id().toLowerCase(Locale.ROOT).contains(query)) {
                filtered.add(entry);
            }
        }
        page = Math.max(0, Math.min(page, pageCount() - 1));
        updatePaging();
    }

    private int pageCount() {
        return Math.max(1, (filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private void turnPage(int delta) {
        int target = Math.max(0, Math.min(pageCount() - 1, page + delta));
        if (target == page) {
            return;
        }
        page = target;
        updatePaging();
    }

    private void updatePaging() {
        if (prevButton != null) {
            prevButton.active = page > 0;
        }
        if (nextButton != null) {
            nextButton.active = page < pageCount() - 1;
        }
    }

    /** 返回鼠标所指格在 {@code filtered} 中的下标；不在网格内或该格为空时返回 -1。 */
    private int hoveredIndex(double mouseX, double mouseY, int start, int end) {
        if (mouseX < gridX || mouseX >= gridX + COLS * CELL
                || mouseY < gridY || mouseY >= gridY + ROWS * CELL) {
            return -1;
        }
        int col = (int) ((mouseX - gridX) / CELL);
        int row = (int) ((mouseY - gridY) / CELL);
        int idx = start + row * COLS + col;
        return idx >= start && idx < end ? idx : -1;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, width, height, 0x99020409);
        GuildUiTheme.frame(g, panelX, panelY, panelW, panelH);

        int start = page * PAGE_SIZE;
        int end = Math.min(filtered.size(), start + PAGE_SIZE);
        int hovered = hoveredIndex(mouseX, mouseY, start, end);
        for (int idx = start; idx < end; idx++) {
            int local = idx - start;
            int cellX = gridX + (local % COLS) * CELL;
            int cellY = gridY + (local / COLS) * CELL;
            GuildUiTheme.slot(g, cellX, cellY, CELL, CELL, idx == hovered);
            g.renderItem(filtered.get(idx).stack(), cellX + 4, cellY + 4);
        }
        if (filtered.isEmpty()) {
            g.drawCenteredString(font, "未找到匹配的物品", gridX + COLS * CELL / 2,
                    gridY + ROWS * CELL / 2 - 4, GuildUiTheme.MUTED);
        }

        // 必须经 super.render 渲染 EditBox 与 GoldButton，否则输入框和按钮不可见、不可输入。
        super.render(g, mouseX, mouseY, partialTick);

        String pageText = "第 " + (page + 1) + " / " + pageCount() + " 页";
        g.drawCenteredString(font, pageText, gridX + COLS * CELL / 2,
                gridY + ROWS * CELL + 13, GuildUiTheme.PAPER);

        if (hovered >= 0) {
            ItemEntry entry = filtered.get(hovered);
            g.renderComponentTooltip(font,
                    List.of(Component.literal(entry.name()), Component.literal(entry.id())),
                    mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (delta != 0 && pageCount() > 1
                && mouseX >= gridX && mouseX < gridX + COLS * CELL
                && mouseY >= gridY && mouseY < gridY + ROWS * CELL) {
            turnPage(delta < 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (super.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (button == 0) {
            int start = page * PAGE_SIZE;
            int end = Math.min(filtered.size(), start + PAGE_SIZE);
            int idx = hoveredIndex(mouseX, mouseY, start, end);
            if (idx >= 0) {
                ItemEntry entry = filtered.get(idx);
                onSelected.accept(entry.id());
                Minecraft.getInstance().setScreen(parent);
                return true;
            }
        }
        return false;
    }

    private record ItemEntry(ItemStack stack, String name, String id) {
    }
}
