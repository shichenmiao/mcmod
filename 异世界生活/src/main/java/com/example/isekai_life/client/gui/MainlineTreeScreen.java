package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.mainline.MainlineModels;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineObjective;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineQuest;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineReward;
import com.example.isekai_life.guild.mainline.MainlinePackets;
import com.example.isekai_life.guild.mainline.MainlinePackets.QuestProgressDto;
import com.example.isekai_life.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.example.isekai_life.client.gui.GuildUiTheme.*;

/**
 * 冒险者大厅 · 主线星图：深蓝羊皮纸鎏金三栏界面（章节 / 星图画布 / 任务详情）。
 *
 * <p>画布坐标约定：{@code screen = 画布中心 + (tree + pan) * zoom}；
 * 命中检测与拖拽使用该变换的精确逆运算，保证缩放后点击仍然对齐。</p>
 */
public class MainlineTreeScreen extends Screen {

    private static final int CH_ROW_H = 32;
    private static final int CH_STEP = 34;
    private static final int NODE_W = 84;
    private static final int NODE_H = 34;
    private static final float MIN_ZOOM = 0.55f;
    private static final float MAX_ZOOM = 1.8f;

    private enum NodeState { LOCKED, IN_PROGRESS, CLAIMABLE, CLAIMED }

    private record ToolButton(String text, Style style, Runnable action) {
    }

    // 必须持有同一个 Runnable 实例，onClose 才能用 == 判断回调是否仍属于本界面。
    private final Runnable updateHook = this::refreshFromCache;
    private final Map<String, int[]> layout = new LinkedHashMap<>();

    private int left, top, w, h;
    private int contentY, contentH;
    private int chapX, chapW;
    private int canvasX, canvasY, canvasW, canvasH;
    private int detailX, detailW;
    private int titleX, titleW;

    private float panX, panY;
    private float zoom = 1f;
    private boolean editLayoutMode;
    private String selectedChapterId;
    private String selectedQuestId;
    private int chapterScroll, detailScroll, detailMaxScroll;

    private String dragQuestId;
    private double dragStartX, dragStartY;
    private int dragOrigX, dragOrigY;
    private boolean panning;
    private int panButton = -1;
    private double panStartX, panStartY;
    private float panOrigX, panOrigY;

    public MainlineTreeScreen() {
        super(Component.literal("主线星图"));
    }

    /** 主线下发后打开界面：已打开则原地刷新并保留当前选中章节/任务。 */
    public static void openFromSync() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen instanceof MainlineTreeScreen screen) {
            screen.refreshFromCache();
        } else {
            minecraft.setScreen(new MainlineTreeScreen());
        }
    }

    @Override
    protected void init() {
        w = Math.max(160, Math.min(width - 20, 560));
        h = Math.max(120, Math.min(height - 20, 320));
        left = (width - w) / 2;
        top = (height - h) / 2;

        int usable = Math.max(60, w - 20);
        chapW = Math.min(115, Math.max(58, w * 21 / 100));
        detailW = Math.min(165, Math.max(92, w * 30 / 100));
        int lack = 24 - (usable - chapW - detailW);
        if (lack > 0) {
            int cut = Math.min(lack, Math.max(0, detailW - 56));
            detailW -= cut;
            lack -= cut;
            cut = Math.min(lack, Math.max(0, chapW - 44));
            chapW -= cut;
        }
        chapX = left + 6;
        detailX = left + w - 6 - detailW;
        canvasX = chapX + chapW + 4;
        canvasW = Math.max(12, detailX - 4 - canvasX);
        contentY = top + 32;
        contentH = Math.max(40, h - 38);
        canvasY = contentY;
        canvasH = contentH;

        if (editLayoutMode && !ClientMainlineCache.canEdit()) {
            editLayoutMode = false;
        }
        ClientMainlineCache.onUpdated = updateHook;
        ensureSelection();
        syncLayout();
        chapterScroll = Math.max(0, Math.min(chapterScroll, maxChapterScroll()));
        buildToolbar();
    }

    @Override
    public void onClose() {
        if (ClientMainlineCache.onUpdated == updateHook) {
            ClientMainlineCache.onUpdated = null;
        }
        super.onClose();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void refreshFromCache() {
        if (Minecraft.getInstance().screen != this) {
            return;
        }
        if (editLayoutMode && !ClientMainlineCache.canEdit()) {
            editLayoutMode = false;
            reloadLayout();
        }
        ensureSelection();
        rebuildWidgets();
    }

    private void ensureSelection() {
        List<MainlineChapter> chapters = ClientMainlineCache.chapters();
        if (chapters.isEmpty()) {
            selectedChapterId = null;
            selectedQuestId = null;
            detailScroll = 0;
            return;
        }
        MainlineChapter chapter = null;
        for (MainlineChapter ch : chapters) {
            if (ch != null && ch.id().equals(selectedChapterId)) {
                chapter = ch;
                break;
            }
        }
        if (chapter == null) {
            for (MainlineChapter ch : chapters) {
                if (ch != null) {
                    chapter = ch;
                    break;
                }
            }
            selectedChapterId = chapter == null ? null : chapter.id();
            selectedQuestId = null;
            detailScroll = 0;
        }
        if (chapter == null) {
            return;
        }
        boolean found = false;
        for (MainlineQuest q : chapter.quests()) {
            if (q != null && q.id().equals(selectedQuestId)) {
                found = true;
                break;
            }
        }
        if (!found) {
            selectedQuestId = null;
            for (MainlineQuest q : chapter.quests()) {
                if (q != null) {
                    selectedQuestId = q.id();
                    break;
                }
            }
            detailScroll = 0;
            detailMaxScroll = 0;
        }
    }

    private MainlineChapter selectedChapter() {
        if (selectedChapterId == null) {
            return null;
        }
        for (MainlineChapter ch : ClientMainlineCache.chapters()) {
            if (ch != null && ch.id().equals(selectedChapterId)) {
                return ch;
            }
        }
        return null;
    }

    private MainlineQuest selectedQuest() {
        if (selectedQuestId == null) {
            return null;
        }
        MainlineChapter chapter = selectedChapter();
        if (chapter == null) {
            return null;
        }
        for (MainlineQuest q : chapter.quests()) {
            if (q != null && q.id().equals(selectedQuestId)) {
                return q;
            }
        }
        return null;
    }

    private void selectChapter(MainlineChapter chapter) {
        if (chapter == null) {
            return;
        }
        selectedChapterId = chapter.id();
        selectedQuestId = null;
        for (MainlineQuest q : chapter.quests()) {
            if (q != null) {
                selectedQuestId = q.id();
                break;
            }
        }
        detailScroll = 0;
        detailMaxScroll = 0;
    }

    private void selectQuest(String questId) {
        if (questId == null || questId.equals(selectedQuestId)) {
            return;
        }
        selectedQuestId = questId;
        detailScroll = 0;
        detailMaxScroll = 0;
    }

    /** 非排版模式始终跟随服务端坐标；排版模式保留尚未保存的临时坐标。 */
    private void syncLayout() {
        Map<String, int[]> next = new LinkedHashMap<>();
        for (MainlineChapter ch : ClientMainlineCache.chapters()) {
            if (ch == null) {
                continue;
            }
            for (MainlineQuest q : ch.quests()) {
                if (q == null) {
                    continue;
                }
                int[] old = editLayoutMode ? layout.get(q.id()) : null;
                next.put(q.id(), old != null ? new int[]{old[0], old[1]} : new int[]{q.treeX(), q.treeY()});
            }
        }
        layout.clear();
        layout.putAll(next);
    }

    private void reloadLayout() {
        layout.clear();
        for (MainlineChapter ch : ClientMainlineCache.chapters()) {
            if (ch == null) {
                continue;
            }
            for (MainlineQuest q : ch.quests()) {
                if (q == null) {
                    continue;
                }
                layout.put(q.id(), new int[]{q.treeX(), q.treeY()});
            }
        }
    }

    private int[] position(MainlineQuest quest) {
        int[] p = layout.get(quest.id());
        return p != null ? p : new int[]{quest.treeX(), quest.treeY()};
    }

    /** 为新任务挑选一个不与本章现有节点重叠的默认坐标（列 120px、行 64px）。 */
    private int[] nextQuestPosition(MainlineChapter chapter) {
        for (int row = 0; row < 30; row++) {
            for (int col = -2; col <= 2; col++) {
                int cx = col * 120;
                int cy = row * 64;
                boolean free = true;
                for (MainlineQuest quest : chapter.quests()) {
                    if (quest == null) {
                        continue;
                    }
                    int[] p = position(quest);
                    if (Math.abs(p[0] - cx) < 100 && Math.abs(p[1] - cy) < 50) {
                        free = false;
                        break;
                    }
                }
                if (free) {
                    return new int[]{cx, cy};
                }
            }
        }
        return new int[]{0, chapter.quests().size() * 64};
    }

    private static NodeState stateOf(MainlineQuest quest, QuestProgressDto dto) {
        if (dto.completed() && dto.claimedVersion() >= quest.rewardVersion()) {
            return NodeState.CLAIMED;
        }
        if (dto.canClaim()) {
            return NodeState.CLAIMABLE;
        }
        if (!dto.unlocked()) {
            return NodeState.LOCKED;
        }
        return NodeState.IN_PROGRESS;
    }

    private static int progressPercent(MainlineQuest quest, QuestProgressDto dto) {
        List<MainlineObjective> objectives = quest.objectives();
        if (objectives.isEmpty()) {
            return dto.completed() ? 100 : 0;
        }
        int[] counts = dto.counts();
        int sum = 0;
        int n = 0;
        for (int i = 0; i < objectives.size(); i++) {
            MainlineObjective objective = objectives.get(i);
            if (objective == null) {
                continue;
            }
            int target = objective.count();
            int cur = counts != null && i < counts.length ? counts[i] : 0;
            int pct;
            if (target > 0) {
                pct = (int) Math.max(0, Math.min(100, (long) cur * 100 / target));
            } else {
                pct = cur > 0 ? 100 : 0;
            }
            sum += pct;
            n++;
        }
        return n == 0 ? (dto.completed() ? 100 : 0) : sum / n;
    }

    // ------------------------------------------------------------------
    // 绘制
    // ------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        frame(g, left, top, w, h);
        drawToolbar(g);

        List<MainlineChapter> chapters = ClientMainlineCache.chapters();
        Map<String, QuestProgressDto> dtos = new HashMap<>();
        for (MainlineChapter ch : chapters) {
            if (ch == null) {
                continue;
            }
            for (MainlineQuest q : ch.quests()) {
                if (q != null) {
                    dtos.put(q.id(), ClientMainlineCache.progress(q.id()));
                }
            }
        }

        MainlineChapter chapter = selectedChapter();
        drawChapters(g, chapters, dtos, mouseX, mouseY);
        drawCanvas(g, chapter, dtos);
        MainlineQuest quest = selectedQuest();
        QuestProgressDto dto = quest == null
                ? QuestProgressDto.empty()
                : dtos.getOrDefault(quest.id(), QuestProgressDto.empty());
        drawDetail(g, quest, dto, mouseX, mouseY);

        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawToolbar(GuiGraphics g) {
        g.fill(left + 6, top + 30, left + w - 6, top + 31, 0xff2b3d54);
        if (titleW <= 0) {
            return;
        }
        String title = "冒险者大厅 · 主线星图";
        line(g, title, titleX, top + 13, titleW, GOLD);
        int titleDrawn = Math.min(font.width(title), titleW);
        int infoX = titleX + titleDrawn + 8;
        int infoW = titleW - titleDrawn - 8;
        if (infoW > 16) {
            String info = "评级 " + ClientMainlineCache.rank() + " · 大厅 Lv." + ClientMainlineCache.hallLevel();
            line(g, info, infoX, top + 13, infoW, TEAL);
        }
    }

    private void buildToolbar() {
        List<ToolButton> buttons = new ArrayList<>();
        buttons.add(new ToolButton("居中", Style.NORMAL, () -> {
            panX = 0f;
            panY = 0f;
            zoom = 1f;
            playClick();
        }));
        if (ClientMainlineCache.canEdit()) {
            buttons.add(new ToolButton(editLayoutMode ? "退出排版" : "排版模式",
                    editLayoutMode ? Style.SELECTED : Style.NORMAL, this::toggleLayoutMode));
            if (editLayoutMode) {
                buttons.add(new ToolButton("保存排版", Style.PRIMARY, this::saveLayout));
                buttons.add(new ToolButton("+章节", Style.NORMAL,
                        () -> Minecraft.getInstance().setScreen(
                                MainlineQuestEditorScreen.forChapter(this, null))));
                if (selectedChapter() != null) {
                    buttons.add(new ToolButton("改章节", Style.NORMAL, () -> {
                        MainlineChapter active = selectedChapter();
                        if (active != null) {
                            Minecraft.getInstance().setScreen(
                                    MainlineQuestEditorScreen.forChapter(this, active));
                        }
                    }));
                    buttons.add(new ToolButton("+任务", Style.NORMAL, () -> {
                        MainlineChapter active = selectedChapter();
                        if (active != null) {
                            int[] next = nextQuestPosition(active);
                            Minecraft.getInstance().setScreen(MainlineQuestEditorScreen.forQuest(
                                    this, active.id(), null, next[0], next[1]));
                        }
                    }));
                }
            }
            buttons.add(new ToolButton("重载", Style.NORMAL, () -> sendAction("reload", "")));
            if (ClientMainlineCache.canExportGlobal()) {
                buttons.add(new ToolButton("导出JSON", Style.NORMAL, () -> sendAction("export", "")));
            }
            if (ClientMainlineCache.ftbLoaded()) {
                buttons.add(new ToolButton("FTB编辑", Style.NORMAL, () -> sendAction("ftb_edit", "")));
            }
        }
        buttons.add(new ToolButton("关闭", Style.NORMAL, this::onClose));

        int n = buttons.size();
        int[] widths = new int[n];
        int gap = 3;
        int total = 0;
        for (int i = 0; i < n; i++) {
            widths[i] = Math.max(22, font.width(buttons.get(i).text()) + 12);
            total += widths[i];
        }
        total += gap * (n - 1);
        int avail = Math.max(40, w - 12);
        if (total > avail) {
            double factor = (double) Math.max(0, avail - gap * (n - 1))
                    / Math.max(1, total - gap * (n - 1));
            total = gap * (n - 1);
            for (int i = 0; i < n; i++) {
                widths[i] = Math.max(14, (int) Math.floor(widths[i] * factor));
                total += widths[i];
            }
        }
        int x = left + w - 6;
        for (int i = n - 1; i >= 0; i--) {
            x -= widths[i];
            ToolButton b = buttons.get(i);
            addRenderableWidget(new GoldButton(x, top + 8, widths[i], b.text(), b.style(), b.action()));
            x -= gap;
        }
        titleX = left + 9;
        titleW = Math.max(0, x + gap - 6 - titleX);
    }

    private void drawChapters(GuiGraphics g, List<MainlineChapter> chapters,
                              Map<String, QuestProgressDto> dtos, int mouseX, int mouseY) {
        card(g, chapX, contentY, chapW, contentH, EDGE, 0xff14243a, 0xff0a1322);
        int vx = chapX + 2;
        int vy = contentY + 2;
        int vw = Math.max(1, chapW - 4);
        int vh = Math.max(1, contentH - 4);
        g.enableScissor(vx, vy, vx + vw, vy + vh);
        try {
            if (chapters.isEmpty()) {
                g.drawString(font, "暂无章节", chapX + 6, contentY + 8, MUTED);
            }
            int startY = vy - chapterScroll;
            int rowW = Math.max(1, vw - 4);
            for (int i = 0; i < chapters.size(); i++) {
                MainlineChapter ch = chapters.get(i);
                if (ch == null) {
                    continue;
                }
                int ry = startY + i * CH_STEP;
                if (ry + CH_ROW_H < vy || ry > vy + vh) {
                    continue;
                }
                boolean selected = ch.id().equals(selectedChapterId);
                boolean locked = !ClientMainlineCache.isChapterUnlocked(ch);
                boolean hover = mouseX >= chapX && mouseX < chapX + chapW
                        && mouseY >= ry && mouseY < ry + CH_ROW_H;
                int edge = selected ? GOLD : hover ? TEAL : EDGE;
                int light = selected ? 0xff2a4a63 : locked ? 0xff172133 : hover ? 0xff203750 : 0xff182a41;
                int dark = locked ? 0xff0c131f : 0xff0c1728;
                card(g, vx + 4, ry, rowW, CH_ROW_H, edge, light, dark);
                if (selected) {
                    g.fill(vx + 4, ry + 1, vx + 6, ry + CH_ROW_H - 1, GOLD);
                }
                Item icon = resolveItem(ch.icon(), Items.BOOK);
                g.renderItem(new ItemStack(icon), vx + 9, ry + 8);
                int textX = vx + 28;
                int titleRight = vx + 4 + rowW - 3;
                int titleWidth = Math.max(8, titleRight - textX);
                if (locked) {
                    line(g, "[锁]", titleRight - 18, ry + 5, 18, 0xff5c6d80);
                    titleWidth = Math.max(8, titleWidth - 20);
                }
                String title = ch.title() == null || ch.title().isBlank() ? ch.id() : ch.title();
                line(g, title, textX, ry + 5, titleWidth,
                        locked ? 0xff6e8093 : selected ? 0xffffe6ad : PAPER);
                int done = 0;
                int total = 0;
                for (MainlineQuest q : ch.quests()) {
                    if (q == null) {
                        continue;
                    }
                    total++;
                    QuestProgressDto d = dtos.get(q.id());
                    if (d != null && d.completed()) {
                        done++;
                    }
                }
                int countColor = locked ? 0xff56677a : done >= total && total > 0 ? GREEN : TEAL;
                line(g, done + "/" + total, textX, ry + 18, titleWidth, countColor);
            }
        } finally {
            g.disableScissor();
        }
        int max = maxChapterScroll();
        if (max > 0) {
            int trackX = chapX + chapW - 4;
            int len = Math.max(12, vh * vh / Math.max(vh, chapters.size() * CH_STEP));
            int off = (int) ((long) (vh - len) * chapterScroll / max);
            g.fill(trackX, vy, trackX + 2, vy + vh, 0xff263244);
            g.fillGradient(trackX, vy + off, trackX + 2, vy + off + len, GOLD, EDGE);
        }
    }

    private int maxChapterScroll() {
        int total = ClientMainlineCache.chapters().size() * CH_STEP;
        return Math.max(0, total - (contentH - 4));
    }

    private void drawCanvas(GuiGraphics g, MainlineChapter chapter, Map<String, QuestProgressDto> dtos) {
        g.fill(canvasX - 1, canvasY - 1, canvasX + canvasW + 1, canvasY + canvasH + 1, 0xff53657b);
        g.enableScissor(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH);
        try {
            g.fillGradient(canvasX, canvasY, canvasX + canvasW, canvasY + canvasH, 0xff0b1b33, 0xff050b16);
            drawBackdrop(g);
            if (chapter != null) {
                drawEdges(g, chapter, dtos);
                drawNodes(g, chapter, dtos);
            } else {
                g.drawCenteredString(font, "暂无主线章节", canvasX + canvasW / 2, canvasY + canvasH / 2 - 4, MUTED);
            }
            String zoomText = "缩放 " + Math.round(zoom * 100) + "%";
            g.drawString(font, zoomText, canvasX + 4, canvasY + canvasH - 11, 0xff6f8ea8);
            String hint = editLayoutMode ? "排版：拖动节点 · 吸附10px" : "拖动平移 · 滚轮缩放";
            int hintW = font.width(hint);
            if (canvasW - 12 - font.width(zoomText) >= hintW) {
                g.drawString(font, hint, canvasX + canvasW - 4 - hintW, canvasY + canvasH - 11, 0xff6f8ea8);
            }
        } finally {
            g.disableScissor();
        }
    }

    private void drawBackdrop(GuiGraphics g) {
        int right = canvasX + canvasW;
        int bottom = canvasY + canvasH;
        for (int i = 0; i < 48; i++) {
            int sx = canvasX + 1 + Math.floorMod(i * 97 + 13, Math.max(1, canvasW - 2));
            int sy = canvasY + 1 + Math.floorMod(i * 173 + 29, Math.max(1, canvasH - 2));
            int color = switch (i % 7) {
                case 0 -> 0x6682eadc;
                case 3 -> 0x77edca89;
                default -> 0x446b8fb8;
            };
            g.fill(sx, sy, sx + 1, sy + 1, color);
            if (i % 11 == 0) {
                g.fill(sx - 1, sy, sx + 2, sy + 1, color);
                g.fill(sx, sy - 1, sx + 1, sy + 2, color);
            }
        }
        double cx = canvasX + canvasW / 2.0;
        double cy = canvasY + canvasH / 2.0;
        double worldLeft = (-canvasW / 2.0) / zoom - panX;
        double worldRight = (canvasW / 2.0) / zoom - panX;
        double worldTop = (-canvasH / 2.0) / zoom - panY;
        double worldBottom = (canvasH / 2.0) / zoom - panY;
        int step = 40;
        long x0 = (long) Math.floor(worldLeft / step) * step;
        for (long wx = x0; wx <= worldRight + 0.001; wx += step) {
            int sx = (int) Math.round(cx + (wx + panX) * zoom);
            int color = (Math.floorMod(wx, step * 4L) == 0) ? 0x30345c84 : 0x1c294a6c;
            g.fill(sx, canvasY, sx + 1, bottom, color);
        }
        long y0 = (long) Math.floor(worldTop / step) * step;
        for (long wy = y0; wy <= worldBottom + 0.001; wy += step) {
            int sy = (int) Math.round(cy + (wy + panY) * zoom);
            int color = (Math.floorMod(wy, step * 4L) == 0) ? 0x30345c84 : 0x1c294a6c;
            g.fill(canvasX, sy, right, sy + 1, color);
        }
    }

    private double screenX(int treeX) {
        return canvasX + canvasW / 2.0 + (treeX + panX) * zoom;
    }

    private double screenY(int treeY) {
        return canvasY + canvasH / 2.0 + (treeY + panY) * zoom;
    }

    private void drawEdges(GuiGraphics g, MainlineChapter chapter, Map<String, QuestProgressDto> dtos) {
        Map<String, MainlineQuest> local = new HashMap<>();
        for (MainlineQuest q : chapter.quests()) {
            if (q != null) {
                local.put(q.id(), q);
            }
        }
        for (MainlineQuest q : chapter.quests()) {
            if (q == null) {
                continue;
            }
            int[] target = position(q);
            double x2 = screenX(target[0]);
            double y2 = screenY(target[1]);
            for (String requiredId : q.requires()) {
                if (requiredId == null || requiredId.equals(q.id())) {
                    continue;
                }
                MainlineQuest required = local.get(requiredId);
                if (required == null) {
                    continue;
                }
                int[] source = position(required);
                double x1 = screenX(source[0]);
                double y1 = screenY(source[1]);
                QuestProgressDto rd = dtos.get(requiredId);
                boolean done = rd != null && rd.completed();
                int color = done ? GOLD : 0xff3a506b;
                drawLink(g, x1, y1, x2, y2, color, done ? 2 : 1);
            }
        }
    }

    private void drawLink(GuiGraphics g, double x1, double y1, double x2, double y2,
                          int color, int thickness) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        double len = Math.hypot(dx, dy);
        if (len < 0.5) {
            return;
        }
        double ux = dx / len;
        double uy = dy / len;
        // 箭头落在目标节点卡片外缘，避免被后绘制的节点盖住。
        double halfW = NODE_W / 2.0 * zoom + 2.0;
        double halfH = NODE_H / 2.0 * zoom + 2.0;
        double border = Math.min(
                Math.abs(ux) > 1e-6 ? halfW / Math.abs(ux) : Double.MAX_VALUE,
                Math.abs(uy) > 1e-6 ? halfH / Math.abs(uy) : Double.MAX_VALUE);
        double tipX = x2 - ux * border;
        double tipY = y2 - uy * border;
        double startT = Math.max(0, len - border);
        drawSegment(g, x1, y1, x1 + ux * startT, y1 + uy * startT, color, thickness);
        double back = 6.5;
        double bx = tipX - ux * back;
        double by = tipY - uy * back;
        double px = -uy * 3.6;
        double py = ux * 3.6;
        drawSegment(g, tipX, tipY, bx + px, by + py, color, thickness);
        drawSegment(g, tipX, tipY, bx - px, by - py, color, thickness);
    }

    private static void drawSegment(GuiGraphics g, double x1, double y1, double x2, double y2,
                                    int color, int thickness) {
        double dx = x2 - x1;
        double dy = y2 - y1;
        int steps = (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)));
        if (steps <= 0) {
            int px = (int) Math.floor(x1);
            int py = (int) Math.floor(y1);
            g.fill(px, py, px + thickness, py + thickness, color);
            return;
        }
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            int px = (int) Math.round(x1 + dx * t);
            int py = (int) Math.round(y1 + dy * t);
            g.fill(px, py, px + thickness, py + thickness, color);
        }
    }

    private void drawNodes(GuiGraphics g, MainlineChapter chapter, Map<String, QuestProgressDto> dtos) {
        long now = net.minecraft.Util.getMillis();
        double centerX = canvasX + canvasW / 2.0;
        double centerY = canvasY + canvasH / 2.0;
        for (MainlineQuest q : chapter.quests()) {
            if (q == null) {
                continue;
            }
            int[] p = position(q);
            double sx = centerX + (p[0] + panX) * zoom;
            double sy = centerY + (p[1] + panY) * zoom;
            double margin = 70 * zoom;
            if (sx < canvasX - margin || sx > canvasX + canvasW + margin
                    || sy < canvasY - margin || sy > canvasY + canvasH + margin) {
                continue;
            }
            QuestProgressDto dto = dtos.getOrDefault(q.id(), QuestProgressDto.empty());
            NodeState state = stateOf(q, dto);
            boolean selected = q.id().equals(selectedQuestId);
            g.pose().pushPose();
            try {
                g.pose().translate((float) sx, (float) sy, 0f);
                g.pose().scale(zoom, zoom, 1f);
                drawNode(g, q, dto, state, selected, now);
            } finally {
                g.pose().popPose();
            }
        }
    }

    private void drawNode(GuiGraphics g, MainlineQuest quest, QuestProgressDto dto,
                          NodeState state, boolean selected, long now) {
        int hw = NODE_W / 2;
        int hh = NODE_H / 2;
        float pulse = (float) (0.5 + 0.5 * Math.sin(now / 280.0));
        boolean claimable = state == NodeState.CLAIMABLE;
        if (claimable) {
            int alpha = Math.min(255, (int) (0x38 + 0x58 * pulse));
            int glow = (alpha << 24) | (GOLD & 0x00ffffff);
            g.fill(-hw - 2, -hh - 2, hw + 2, -hh - 1, glow);
            g.fill(-hw - 2, hh + 1, hw + 2, hh + 2, glow);
            g.fill(-hw - 2, -hh - 1, -hw - 1, hh + 1, glow);
            g.fill(hw + 1, -hh - 1, hw + 2, hh + 1, glow);
        }
        if (selected) {
            int sel = PAPER;
            g.fill(-hw - 3, -hh - 3, hw + 3, -hh - 2, sel);
            g.fill(-hw - 3, hh + 2, hw + 3, hh + 3, sel);
            g.fill(-hw - 3, -hh - 2, -hw - 2, hh + 2, sel);
            g.fill(hw + 2, -hh - 2, hw + 3, hh + 2, sel);
        }
        int border;
        int light;
        int dark;
        int titleColor;
        int subColor;
        switch (state) {
            case LOCKED -> {
                border = 0xff445566;
                light = 0xff172438;
                dark = 0xff0c1421;
                titleColor = 0xff788a9d;
                subColor = 0xff6b7e92;
            }
            case CLAIMABLE -> {
                border = mix(GOLD, 0xfffff6d5, pulse);
                light = 0xff2a3448;
                dark = 0xff0e1726;
                titleColor = 0xfffff1c9;
                subColor = 0xffffe1a1;
            }
            case CLAIMED -> {
                border = GREEN;
                light = 0xff1b3a3e;
                dark = 0xff0b1a20;
                titleColor = PAPER;
                subColor = GREEN;
            }
            default -> {
                border = BLUE;
                light = 0xff1d3852;
                dark = 0xff0b182a;
                titleColor = PAPER;
                subColor = BLUE;
            }
        }
        card(g, -hw, -hh, NODE_W, NODE_H, border, light, dark);
        g.fill(-hw + 2, -hh + 2, hw - 2, -hh + 3, 0x30ffffff);
        slot(g, -hw + 4, -hh + 6, 18, 18, false);
        Item icon = resolveItem(quest.icon(), Items.BOOK);
        g.renderItem(new ItemStack(icon), -hw + 5, -hh + 7);
        boolean lockMark = editLayoutMode && quest.hasCommandReward();
        int titleW = lockMark ? 37 : 56;
        String title = quest.title() == null || quest.title().isBlank() ? quest.id() : quest.title();
        line(g, title, -hw + 25, -hh + 5, titleW, titleColor);
        if (lockMark) {
            line(g, "[锁]", -hw + 26 + titleW, -hh + 5, 18, GOLD);
        }
        String sub = switch (state) {
            case LOCKED -> "未解锁";
            case IN_PROGRESS -> "进行中 " + progressPercent(quest, dto) + "%";
            case CLAIMABLE -> "可领奖";
            case CLAIMED -> "已领奖 ✓";
        };
        line(g, sub, -hw + 25, -hh + 18, 56, subColor);
        if (state == NodeState.IN_PROGRESS) {
            int pct = progressPercent(quest, dto);
            g.fill(-hw + 4, hh - 6, hw - 4, hh - 2, 0xff0a1525);
            g.fill(-hw + 4, hh - 6, hw - 4, hh - 5, 0xff2b4a66);
            int fillW = (NODE_W - 8) * Math.max(0, Math.min(100, pct)) / 100;
            if (fillW > 0) {
                g.fill(-hw + 4, hh - 5, -hw + 4 + fillW, hh - 3, BLUE);
            }
        }
    }

    private void drawDetail(GuiGraphics g, MainlineQuest quest, QuestProgressDto dto, int mouseX, int mouseY) {
        card(g, detailX, contentY, detailW, contentH, EDGE, 0xff14243a, 0xff0a1322);
        int bx = detailX + 6;
        int bw = Math.max(20, detailW - 12);
        int by = contentY + contentH - 22;
        int bh = 18;
        if (quest == null) {
            detailMaxScroll = 0;
            int cy = contentY + contentH / 2 - 18;
            g.drawCenteredString(font, "◇", detailX + detailW / 2, cy, GOLD);
            g.drawCenteredString(font, "选择任务", detailX + detailW / 2, cy + 14, PAPER);
            g.drawCenteredString(font, "查看详情", detailX + detailW / 2, cy + 26, MUTED);
            drawClaimButton(g, null, dto, bx, by, bw, bh, mouseX, mouseY);
            return;
        }
        int viewX = detailX + 5;
        int viewW = Math.max(20, detailW - 10);
        int viewTop = contentY + 4;
        int viewBottom = by - 4;
        detailScroll = Math.max(0, Math.min(detailScroll, detailMaxScroll));
        g.enableScissor(viewX, viewTop, viewX + viewW, viewBottom);
        try {
            int x = viewX + 2;
            int width = Math.max(16, viewW - 4);
            int y = viewTop - detailScroll;
            NodeState state = stateOf(quest, dto);

            // 标题区
            slot(g, x, y + 1, 20, 20, false);
            g.renderItem(new ItemStack(resolveItem(quest.icon(), Items.BOOK)), x + 2, y + 3);
            int tx = x + 25;
            int tw = Math.max(12, width - 25);
            String title = quest.title() == null || quest.title().isBlank() ? quest.id() : quest.title();
            List<FormattedCharSequence> titleLines = font.split(Component.literal(title), tw);
            int ty = y + 1;
            for (int i = 0; i < Math.min(3, titleLines.size()); i++) {
                g.drawString(font, titleLines.get(i), tx, ty, PAPER);
                ty += 10;
            }
            int headerBottom = Math.max(y + 23, ty) + 2;
            String stateLabel = switch (state) {
                case LOCKED -> "未解锁";
                case IN_PROGRESS -> "进行中";
                case CLAIMABLE -> "可领奖";
                case CLAIMED -> "已完成";
            };
            int stateColor = switch (state) {
                case LOCKED -> MUTED;
                case IN_PROGRESS -> BLUE;
                case CLAIMABLE -> GOLD;
                case CLAIMED -> GREEN;
            };
            chip(g, x, headerBottom, Math.min(52, Math.max(30, width)), stateLabel,
                    stateColor, state == NodeState.CLAIMABLE);
            y = headerBottom + 22;

            // 描述
            if (quest.description() != null && !quest.description().isBlank()) {
                List<FormattedCharSequence> desc = font.split(Component.literal(quest.description()), width);
                for (FormattedCharSequence ln : desc) {
                    g.drawString(font, ln, x, y, 0xffd8ccb6);
                    y += 10;
                }
                y += 4;
            }

            // 目标列表
            y = sectionTitle(g, "目标", x, y, width);
            int[] counts = dto.counts();
            List<MainlineObjective> objectives = quest.objectives();
            int shownObjectives = 0;
            for (int i = 0; i < objectives.size(); i++) {
                MainlineObjective objective = objectives.get(i);
                if (objective == null) {
                    continue;
                }
                shownObjectives++;
                int cur = counts != null && i < counts.length ? counts[i] : 0;
                int count = objective.count();
                boolean done = count > 0 ? cur >= count : cur > 0;
                String text = objectiveText(objective);
                String progress = cur + "/" + count;
                int progressW = font.width(progress);
                int labelW = Math.max(18, width - progressW - 6);
                List<FormattedCharSequence> labelLines = font.split(Component.literal(text), labelW);
                for (int li = 0; li < labelLines.size(); li++) {
                    g.drawString(font, labelLines.get(li), x, y + li * 10, done ? GREEN : PAPER);
                }
                g.drawString(font, progress, x + width - progressW, y, done ? GREEN : BLUE);
                int lines = Math.max(1, labelLines.size());
                int meterY = y + lines * 10 + 1;
                int pct = count > 0
                        ? (int) Math.max(0, Math.min(100, (long) cur * 100 / count))
                        : (cur > 0 ? 100 : 0);
                meter(g, x, meterY, width, pct, false);
                y = meterY + 12;
            }
            if (shownObjectives == 0) {
                g.drawString(font, "（无目标）", x, y, MUTED);
                y += 12;
            }
            y += 2;

            // 奖励列表
            y = sectionTitle(g, "奖励", x, y, width);
            List<MainlineReward> rewards = quest.rewards();
            int shownRewards = 0;
            for (MainlineReward reward : rewards) {
                if (reward == null) {
                    continue;
                }
                MainlineModels.RewardType type = reward.type();
                if (type == null) {
                    continue;
                }
                shownRewards++;
                switch (type) {
                    case COINS -> {
                        g.drawString(font, "◆ +" + reward.coins() + " 铜", x, y, GOLD);
                        y += 12;
                    }
                    case ITEM -> {
                        Item item = resolveItem(reward.item(), Items.BOOK);
                        slot(g, x, y, 16, 16, false);
                        g.renderItem(new ItemStack(item), x, y);
                        // 1.20.1 必须用 getDescription().getString()，无参 getName() 会走混淆命名。
                        String name = item.getDescription().getString();
                        if (reward.count() > 1) {
                            name += " ×" + reward.count();
                        }
                        line(g, name, x + 20, y + 4, Math.max(10, width - 20), PAPER);
                        y += 18;
                    }
                    case REPUTATION -> {
                        int n = reward.reputation();
                        g.drawString(font, "◆ 声望 " + (n >= 0 ? "+" : "") + n, x, y, TEAL);
                        y += 12;
                    }
                    case RANK -> {
                        String rankName = reward.rank() == null || reward.rank().isBlank()
                                ? reward.label() : reward.rank();
                        line(g, "◆ 评级 " + (rankName == null ? "" : rankName), x, y, width, GOLD);
                        y += 12;
                    }
                    case MILESTONE -> {
                        line(g, "◆ 里程碑 #" + reward.milestone(), x, y, width, GOLD);
                        y += 12;
                    }
                    case COMMAND -> {
                        String label = reward.label();
                        String text = "[服务端指令]" + (label == null || label.isBlank() ? "" : " " + label);
                        line(g, text, x, y, width, 0xffcbbd9f);
                        y += 12;
                    }
                }
            }
            if (shownRewards == 0) {
                g.drawString(font, "（无奖励）", x, y, MUTED);
                y += 12;
            }
            detailMaxScroll = Math.max(0, y + detailScroll - viewBottom);
        } finally {
            g.disableScissor();
        }
        if (detailScroll > detailMaxScroll) {
            detailScroll = detailMaxScroll;
        }
        drawClaimButton(g, quest, dto, bx, by, bw, bh, mouseX, mouseY);
    }

    private int sectionTitle(GuiGraphics g, String title, int x, int y, int width) {
        g.drawString(font, title, x, y, GOLD);
        g.fill(x, y + 10, x + width, y + 11, 0xff33445a);
        return y + 14;
    }

    private static String objectiveText(MainlineObjective objective) {
        String label = objective.label() == null ? "" : objective.label().trim();
        if (label.isEmpty()) {
            label = localizeObjective(objective);
        }
        if (objective.consume()) {
            label += " [交付扣除]";
        }
        return label;
    }

    private static String localizeObjective(MainlineObjective objective) {
        MainlineModels.ObjectiveType type = objective.type();
        if (type == null) {
            return "完成目标";
        }
        String rawTarget = objective.target() == null ? "" : objective.target().trim();
        String fallback = objective.fallback() == null ? "" : objective.fallback().trim();
        String target = resolveEffectiveTarget(rawTarget, fallback);
        return switch (type) {
            case KILL -> "讨伐 " + localizeEntity(target);
            case MINE -> {
                String base = "挖掘 " + localizeBlockOrTag(target);
                if (objective.maxY() != null) {
                    base += "（Y≤" + objective.maxY() + "）";
                }
                if (objective.requireNoSilkTouch()) {
                    base += "（无精准采集）";
                }
                yield base;
            }
            case COLLECT -> "收集 " + localizeItemOrTag(target);
            case CRAFT -> "合成 " + localizeItemOrTag(target);
            case COMMISSION -> (target.isEmpty() || "any".equalsIgnoreCase(target))
                    ? "完成任意公会委托"
                    : "完成 " + target.toUpperCase(java.util.Locale.ROOT) + " 级公会委托";
            case HALL_BUILD -> "建成冒险者大厅";
            case HALL_LEVEL -> "公会大厅升至 Lv." + objective.count();
            case SLOT_BUILD -> (target.isEmpty() || "any".equalsIgnoreCase(target))
                    ? "建造任意大厅设施"
                    : "建造设施：" + localizeSlot(target);
            case COMPANION_RECRUIT -> (target.isEmpty() || "any".equalsIgnoreCase(target))
                    ? "招募任意冒险同伴"
                    : "招募同伴：" + com.example.isekai_life.guild.GuildLabels.label(target);
            case RANK_REACH -> "冒险者评级达到 " + target.toUpperCase(java.util.Locale.ROOT) + " 级";
            case DIMENSION -> "前往维度：" + localizeDimension(target);
            case STRUCTURE -> "发现结构：" + localizeRegistryFallback(target, "structure");
            case BIOME -> "探索群系：" + localizeBiome(target);
            case LOCATION -> "抵达坐标 (" + objective.x() + ", " + objective.y() + ", " + objective.z() + ")";
        };
    }

    private static String resolveEffectiveTarget(String target, String fallback) {
        if (target.isEmpty()) {
            return fallback;
        }
        String bare = target.startsWith("#") ? target.substring(1) : target;
        int colon = bare.indexOf(':');
        if (colon > 0) {
            String ns = bare.substring(0, colon);
            if (!"minecraft".equals(ns) && !"isekai_life".equals(ns)
                    && !net.minecraftforge.fml.ModList.get().isLoaded(ns)
                    && !fallback.isEmpty()) {
                return fallback;
            }
        }
        return target;
    }

    private static String localizeEntity(String id) {
        if (id.isEmpty() || "any".equalsIgnoreCase(id)) return "任意生物";
        String mapped = com.example.isekai_life.guild.GuildLabels.label(id);
        if (!mapped.equals(id)) return mapped;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null && ForgeRegistries.ENTITY_TYPES.containsKey(rl)) {
            var et = ForgeRegistries.ENTITY_TYPES.getValue(rl);
            if (et != null) return et.getDescription().getString();
        }
        return id;
    }

    private static String localizeBlockOrTag(String id) {
        if (id.isEmpty() || "any".equalsIgnoreCase(id)) return "任意方块";
        if (id.startsWith("#")) {
            return switch (id) {
                case "#minecraft:diamond_ores" -> "钻石矿";
                case "#minecraft:iron_ores" -> "铁矿";
                case "#minecraft:gold_ores" -> "金矿";
                case "#minecraft:copper_ores" -> "铜矿";
                case "#minecraft:coal_ores" -> "煤矿";
                case "#minecraft:lapis_ores" -> "青金石矿";
                case "#minecraft:redstone_ores" -> "红石矿";
                case "#minecraft:emerald_ores" -> "绿宝石矿";
                case "#minecraft:logs" -> "原木";
                default -> {
                    String tagKey = "tag.block." + id.substring(1).replace(':', '.').replace('/', '.');
                    String translated = Component.translatable(tagKey).getString();
                    yield translated.equals(tagKey) ? id.substring(id.indexOf(':') + 1) + "（标签）" : translated;
                }
            };
        }
        String mapped = com.example.isekai_life.guild.GuildLabels.label(id);
        if (!mapped.equals(id)) return mapped;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null && ForgeRegistries.BLOCKS.containsKey(rl)) {
            var block = ForgeRegistries.BLOCKS.getValue(rl);
            if (block != null) return block.getName().getString();
        }
        return localizeItemOrTag(id);
    }

    private static String localizeItemOrTag(String id) {
        if (id.isEmpty() || "any".equalsIgnoreCase(id)) return "任意物品";
        if (id.startsWith("#")) {
            String tagKey = "tag.item." + id.substring(1).replace(':', '.').replace('/', '.');
            String translated = Component.translatable(tagKey).getString();
            return translated.equals(tagKey) ? id.substring(id.indexOf(':') + 1) + "（标签）" : translated;
        }
        String mapped = com.example.isekai_life.guild.GuildLabels.label(id);
        if (!mapped.equals(id)) return mapped;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null && ForgeRegistries.ITEMS.containsKey(rl)) {
            Item item = ForgeRegistries.ITEMS.getValue(rl);
            if (item != null && item != Items.AIR) return item.getDescription().getString();
        }
        return id;
    }

    private static String localizeSlot(String slotId) {
        return switch (slotId) {
            case "blacksmith" -> "铁匠铺";
            case "alchemist" -> "炼金工坊";
            case "tavern" -> "冒险者酒馆";
            case "appraisal" -> "鉴定行";
            case "arcane_library" -> "秘法书库";
            case "guild_warehouse" -> "公会仓库";
            case "training_dojo" -> "演武场";
            case "eco_greenhouse" -> "生态温室";
            case "war_room" -> "作战室";
            default -> slotId;
        };
    }

    private static String localizeDimension(String dimId) {
        return switch (dimId) {
            case "minecraft:overworld" -> "主世界";
            case "minecraft:the_nether" -> "下界";
            case "minecraft:the_end" -> "末地";
            case "twilightforest:twilight_forest" -> "暮色森林";
            default -> dimId;
        };
    }

    private static String localizeBiome(String biomeId) {
        ResourceLocation rl = ResourceLocation.tryParse(biomeId);
        if (rl != null) {
            String key = "biome." + rl.getNamespace() + "." + rl.getPath();
            String translated = Component.translatable(key).getString();
            if (!translated.equals(key)) return translated;
        }
        return biomeId;
    }

    private static String localizeRegistryFallback(String id, String prefix) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null) {
            String key = prefix + "." + rl.getNamespace() + "." + rl.getPath();
            String translated = Component.translatable(key).getString();
            if (!translated.equals(key)) return translated;
        }
        return id;
    }

    private void drawClaimButton(GuiGraphics g, MainlineQuest quest, QuestProgressDto dto,
                                 int x, int y, int bw, int bh, int mouseX, int mouseY) {
        if (editLayoutMode) {
            boolean editable = quest != null && !quest.hasCommandReward();
            boolean hot = editable && mouseX >= x && mouseX < x + bw && mouseY >= y && mouseY < y + bh;
            String label = quest == null ? "暂无任务"
                    : quest.hasCommandReward() ? "指令节点只读" : "编辑任务";
            int rim = !editable ? 0xff364252 : hot ? TEAL : GOLD;
            int light = !editable ? 0xff202938 : hot ? 0xff37617a : 0xff265760;
            int dark = !editable ? 0xff121923 : 0xff102d37;
            int textColor = !editable ? 0xff8994a2 : hot ? 0xffffffff : 0xffffe1a1;
            card(g, x, y, bw, bh, rim, light, dark);
            g.fill(x + 2, y + 1, x + bw - 2, y + 2, hot ? 0x80ffffff : 0x24ffffff);
            g.drawCenteredString(font, label, x + bw / 2, y + 5, textColor);
            return;
        }
        String label;
        int rim;
        int light;
        int dark;
        int textColor;
        boolean claimable = false;
        if (quest == null) {
            label = "暂无任务";
            rim = 0xff364252;
            light = 0xff202938;
            dark = 0xff121923;
            textColor = 0xff8994a2;
        } else {
            NodeState state = stateOf(quest, dto);
            if (state == NodeState.CLAIMED) {
                label = "已完成并领奖";
                rim = 0xff364252;
                light = 0xff202938;
                dark = 0xff121923;
                textColor = 0xff8994a2;
            } else if (state == NodeState.CLAIMABLE) {
                claimable = true;
                label = "提交并领奖";
                float pulse = (float) (0.5 + 0.5 * Math.sin(net.minecraft.Util.getMillis() / 280.0));
                rim = mix(GOLD, 0xfffff6d5, pulse);
                light = 0xff996733;
                dark = 0xff102d37;
                textColor = 0xffffe1a1;
            } else {
                label = "目标未完成";
                rim = 0xff364252;
                light = 0xff202938;
                dark = 0xff121923;
                textColor = 0xff8994a2;
            }
        }
        boolean hot = claimable && mouseX >= x && mouseX < x + bw && mouseY >= y && mouseY < y + bh;
        card(g, x, y, bw, bh, rim, light, dark);
        g.fill(x + 2, y + 1, x + bw - 2, y + 2, hot ? 0x80ffffff : 0x24ffffff);
        g.drawCenteredString(font, label, x + bw / 2, y + 5, hot ? 0xffffffff : textColor);
    }

    private boolean claimButtonHit(double mx, double my) {
        int bx = detailX + 6;
        int bw = Math.max(20, detailW - 12);
        int by = contentY + contentH - 22;
        return inRect(mx, my, bx, by, bw, 18);
    }

    // ------------------------------------------------------------------
    // 鼠标交互
    // ------------------------------------------------------------------

    private static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private MainlineQuest findNodeAt(double mx, double my) {
        MainlineChapter chapter = selectedChapter();
        if (chapter == null) {
            return null;
        }
        double centerX = canvasX + canvasW / 2.0;
        double centerY = canvasY + canvasH / 2.0;
        double halfW = NODE_W / 2.0 * zoom;
        double halfH = NODE_H / 2.0 * zoom;
        List<MainlineQuest> quests = chapter.quests();
        for (int i = quests.size() - 1; i >= 0; i--) {
            MainlineQuest q = quests.get(i);
            if (q == null) {
                continue;
            }
            int[] p = position(q);
            double sx = centerX + (p[0] + panX) * zoom;
            double sy = centerY + (p[1] + panY) * zoom;
            if (mx >= sx - halfW && mx <= sx + halfW && my >= sy - halfH && my <= sy + halfH) {
                return q;
            }
        }
        return null;
    }

    private void beginPan(double mx, double my, int button) {
        panning = true;
        panButton = button;
        panStartX = mx;
        panStartY = my;
        panOrigX = panX;
        panOrigY = panY;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && inRect(mx, my, chapX, contentY, chapW, contentH)) {
            int index = (int) Math.floor((my - (contentY + 2) + chapterScroll) / CH_STEP);
            List<MainlineChapter> chapters = ClientMainlineCache.chapters();
            if (index >= 0 && index < chapters.size()) {
                MainlineChapter ch = chapters.get(index);
                if (ch != null) {
                    selectChapter(ch);
                    playClick();
                }
            }
            return true;
        }
        if (inRect(mx, my, canvasX, canvasY, canvasW, canvasH) && (button == 0 || button == 2)) {
            if (button == 2) {
                beginPan(mx, my, button);
                return true;
            }
            MainlineQuest q = findNodeAt(mx, my);
            if (q != null) {
                selectQuest(q.id());
                if (editLayoutMode && !q.hasCommandReward()) {
                    int[] p = position(q);
                    dragQuestId = q.id();
                    dragStartX = mx;
                    dragStartY = my;
                    dragOrigX = p[0];
                    dragOrigY = p[1];
                }
                playClick();
                return true;
            }
            beginPan(mx, my, button);
            return true;
        }
        if (inRect(mx, my, detailX, contentY, detailW, contentH)) {
            if (button == 0 && claimButtonHit(mx, my)) {
                if (editLayoutMode) {
                    MainlineChapter active = selectedChapter();
                    MainlineQuest q = selectedQuest();
                    if (active != null && q != null && !q.hasCommandReward()) {
                        Minecraft.getInstance().setScreen(MainlineQuestEditorScreen.forQuest(
                                this, active.id(), q, q.treeX(), q.treeY()));
                        playClick();
                    }
                } else {
                    MainlineQuest q = selectedQuest();
                    if (q != null) {
                        QuestProgressDto dto = ClientMainlineCache.progress(q.id());
                        if (stateOf(q, dto) == NodeState.CLAIMABLE) {
                            NetworkHandler.sendToServer(new MainlinePackets.MainlineActionPacket("claim", q.id()));
                            playClick();
                        }
                    }
                }
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dragX, double dragY) {
        if (dragQuestId != null && button == 0) {
            int nx = (int) (Math.round((dragOrigX + (mx - dragStartX) / zoom) / 10.0) * 10L);
            int ny = (int) (Math.round((dragOrigY + (my - dragStartY) / zoom) / 10.0) * 10L);
            layout.put(dragQuestId, new int[]{nx, ny});
            return true;
        }
        if (panning && button == panButton) {
            panX = Math.max(-4000f, Math.min(4000f, panOrigX + (float) ((mx - panStartX) / zoom)));
            panY = Math.max(-4000f, Math.min(4000f, panOrigY + (float) ((my - panStartY) / zoom)));
            return true;
        }
        return super.mouseDragged(mx, my, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragQuestId != null && button == 0) {
            dragQuestId = null;
            return true;
        }
        if (panning && button == panButton) {
            panning = false;
            panButton = -1;
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (delta != 0 && inRect(mx, my, canvasX, canvasY, canvasW, canvasH)) {
            // 缩放以画布中心为原点：pan 不变，画布中心对应的世界点保持不动。
            zoom = (float) Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, zoom * (delta > 0 ? 1.12 : 1.0 / 1.12)));
            return true;
        }
        if (delta != 0 && inRect(mx, my, chapX, contentY, chapW, contentH)) {
            chapterScroll = Math.max(0, Math.min(maxChapterScroll(),
                    chapterScroll - (int) Math.round(delta * 28)));
            return true;
        }
        if (delta != 0 && inRect(mx, my, detailX, contentY, detailW, contentH)) {
            detailScroll = Math.max(0, Math.min(detailMaxScroll,
                    detailScroll - (int) Math.round(delta * 24)));
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    // ------------------------------------------------------------------
    // 排版 / 网络 / 工具
    // ------------------------------------------------------------------

    private void toggleLayoutMode() {
        if (!ClientMainlineCache.canEdit()) {
            return;
        }
        editLayoutMode = !editLayoutMode;
        dragQuestId = null;
        panning = false;
        panButton = -1;
        reloadLayout();
        playClick();
        rebuildWidgets();
    }

    private void saveLayout() {
        if (!ClientMainlineCache.canEdit()) {
            return;
        }
        Map<String, int[]> positions = new LinkedHashMap<>();
        for (MainlineChapter ch : ClientMainlineCache.chapters()) {
            if (ch == null) {
                continue;
            }
            for (MainlineQuest q : ch.quests()) {
                if (q == null || q.hasCommandReward()) {
                    continue;
                }
                int[] p = position(q);
                positions.put(q.id(), new int[]{p[0], p[1]});
            }
        }
        NetworkHandler.sendToServer(new MainlinePackets.SaveMainlineLayoutPacket(positions));
        playClick();
    }

    private static void sendAction(String action, String payload) {
        NetworkHandler.sendToServer(new MainlinePackets.MainlineActionPacket(action, payload));
        playClick();
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    private static Item resolveItem(String raw, Item fallback) {
        if (raw != null && !raw.isBlank()) {
            ResourceLocation id = ResourceLocation.tryParse(raw.trim());
            if (id != null) {
                Item item = ForgeRegistries.ITEMS.getValue(id);
                if (item != null && item != Items.AIR) {
                    return item;
                }
            }
        }
        return fallback == null ? Items.BOOK : fallback;
    }

    private static int mix(int a, int b, float t) {
        float k = Math.max(0f, Math.min(1f, t));
        int ar = (a >> 16) & 0xff;
        int ag = (a >> 8) & 0xff;
        int ab = a & 0xff;
        int br = (b >> 16) & 0xff;
        int bg = (b >> 8) & 0xff;
        int bb = b & 0xff;
        int r = Math.round(ar + (br - ar) * k);
        int g = Math.round(ag + (bg - ag) * k);
        int bl = Math.round(ab + (bb - ab) * k);
        return 0xff000000 | (r << 16) | (g << 8) | bl;
    }
}
