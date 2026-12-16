package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestProfessionPacket;
import com.example.isekai_life.profession.Profession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * 「冒险者凭证 · 副职业」页。首期只有一个条目：炼药师。
 *
 * <h2>为什么和职业页长得一模一样</h2>
 * 两页是同一本冒险者凭证的两面，玩家不应该在翻页时重新学一遍布局。所以这里刻意复用了
 * {@link BloodOathScreen} 的全部尺寸与配色：
 * <pre>
 * y=8    标题（右上角是「职业」返回）
 * y=24   副职业状态（已修习 / 未修习）
 * y=42   条目卡（60x80，居中，与职业卡同尺寸；以后加条目不用改布局）
 * y=128  定位行
 * y=142  描述（最多 2 行）
 * y=166  熟练度（Lv + 进度条）——只有已修习时才画
 * y=178  提示行（为什么点不了）
 * y=194  [修习/取消] [关闭]
 * </pre>
 *
 * <h2>为什么按钮状态本地算、结果服务端定</h2>
 * 与职业页同一条纪律：本地只看缓存决定按钮能不能点（体验），服务端收到请求后重新校验
 * 职业是否开放、是否已有别的副职业（真相）。客户端改 jar 也刷不出一个没实现的副职业。
 *
 * <h2>首期只有一条为什么也要画卡片</h2>
 * 「只有一个选项」是进度，不是设计。用卡片而不是一行文字，是为了以后加「厨师 / 铁匠」时
 * 只往 {@code Profession} 里追加一条，界面自己会多一张卡——不需要重写这个类。
 */
public class ProfessionScreen extends AdventurerCredentialScreen {

    // ⚠ 面板尺寸与下半区坐标统一放在 PanelLayout：那里有自检断言「淬火按钮不得压住描述」，
    // 这里只做别名，避免两处各写一套数字（上一版就是因为 124 和 128 差 4px 压字）。
    private static final int PANEL_WIDTH = com.example.isekai_life.profession.PanelLayout.PANEL_WIDTH;
    private static final int PANEL_HEIGHT = com.example.isekai_life.profession.PanelLayout.PANEL_HEIGHT;

    private static final int CARD_WIDTH = 60;
    private static final int CARD_HEIGHT = 80;
    private static final int CARD_GAP = 6;
    private static final int CARDS_TOP = 42;
    /** 每页最多显示的卡片数：4*60 + 3*6 = 258px，左右各留 41px 给翻页按钮。 */
    private static final int PAGE_SIZE = 4;

    private static final int ICON_SIZE = 32;
    private static final int ICON_INSET_X = (CARD_WIDTH - ICON_SIZE) / 2;

    /** 熟练度条的尺寸（相对面板）。 */
    private static final int BAR_WIDTH = 140;
    private static final int BAR_HEIGHT = 5;

    private int panelX;
    private int panelY;
    private int cardsX;
    private int cardsY;
    private int page = 0;

    private Button actionButton;
    private Button talentButton;
    private Button quenchButton;
    private Button closeButton;
    private Button prevPageButton;
    private Button nextPageButton;

    private Profession selected;

    public ProfessionScreen() {
        super(Component.translatable("isekai.screen.profession.title"),1);
    }

    @Override
    protected void init() {
        this.panelX = (this.width - PANEL_WIDTH) / 2;
        this.panelY = height<264?height-PANEL_HEIGHT:(height-PANEL_HEIGHT+18)/2;

        this.cardsY = this.panelY + CARDS_TOP;

        Profession current = ClientProfessionData.getProfession();
        this.selected = current.isReal() ? current : firstAvailable();
        // 翻页：初始页定位到包含当前选中卡片的页，再按该页实际卡片数居中
        Profession[] cards = Profession.catalog();
        this.page = 0;
        for (int i = 0; i < cards.length; i++) {
            if (cards[i] == this.selected) {
                this.page = i / PAGE_SIZE;
                break;
            }
        }
        this.page = Math.max(0, Math.min(this.page, this.totalPages() - 1));
        this.cardsX = this.pageCardsX();

        navigation(Math.max(0,panelY-18));
        // 翻页按钮放在卡片区左右留白（各 41px）里，只有多页时才显示
        this.prevPageButton = this.addRenderableWidget(Button.builder(
                        Component.literal("<"), button -> this.turnPage(-1))
                .bounds(this.panelX + 10, this.cardsY + 30, 20, 20)
                .build());
        this.nextPageButton = this.addRenderableWidget(Button.builder(
                        Component.literal(">"), button -> this.turnPage(1))
                .bounds(this.panelX + PANEL_WIDTH - 30, this.cardsY + 30, 20, 20)
                .build());
        // 三个按钮的宽度与职业页一致（96/96/72 + 间距 8），翻页时手感不会变
        int buttonY = this.panelY + PANEL_HEIGHT - 30;
        this.actionButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.profession.sign"),
                        button -> this.onActionPressed())
                .bounds(this.panelX + 12, buttonY, 96, 20)
                .build());

        this.talentButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.profession.talents"),
                        button -> this.minecraft.setScreen(new ProfessionTalentScreen()))
                .bounds(this.panelX + 116, buttonY, 96, 20)
                .build());

        // 淬火印记：只有修习了锻造师才显示（见 refreshQuenchButton）。
        // 它不判断「主手是不是匠魂工具」——客户端不该 import 匠魂类型；点错时服务端会提示。
        // ⚠ 位置必须避开描述区（y=128~162，按整行宽排版到 x=328）：
        // 放在提示行（y=178）与底部按钮行（y=214）之间的空隙里，右侧对齐。
        this.quenchButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.profession.quench"),
                        button -> NetworkHandler.sendToServer(
                                new com.example.isekai_life.network.RequestQuenchPacket(
                                        com.example.isekai_life.profession.ForgesmithRules.markLevelCap(
                                                ClientProfessionData.getLevel()))))
                .bounds(this.panelX + com.example.isekai_life.profession.PanelLayout.QUENCH_X,
                        this.panelY + com.example.isekai_life.profession.PanelLayout.QUENCH_Y,
                        com.example.isekai_life.profession.PanelLayout.QUENCH_W,
                        com.example.isekai_life.profession.PanelLayout.QUENCH_H)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(
                        Component.translatable("isekai.screen.profession.quench_hint")))
                .build());

        this.closeButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.ledger.close"),
                        button -> this.onClose())
                .bounds(this.panelX + 220, buttonY, 72, 20)
                .build());

        this.refreshActionButton();
        this.refreshPageButtons();
    }

    private int totalPages() {
        Profession[] cards = Profession.catalog();
        return Math.max(1, (cards.length + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    /** 当前页可见的卡片数（最后一页可能不满 PAGE_SIZE）。 */
    private int pageCardCount() {
        int start = this.page * PAGE_SIZE;
        return Math.max(0, Math.min(PAGE_SIZE, Profession.catalog().length - start));
    }

    /** 按当前页卡片数居中算 cardsX，保证 4 张卡（258px）不压到两侧翻页按钮。 */
    private int pageCardsX() {
        int count = this.pageCardCount();
        int rowWidth = count * CARD_WIDTH + Math.max(0, count - 1) * CARD_GAP;
        return this.panelX + (PANEL_WIDTH - rowWidth) / 2;
    }

    private void turnPage(int delta) {
        int target = Math.max(0, Math.min(this.page + delta, this.totalPages() - 1));
        if (target == this.page) {
            return;
        }
        this.page = target;
        this.cardsX = this.pageCardsX();
        this.refreshPageButtons();
    }

    private void refreshPageButtons() {
        int total = this.totalPages();
        if (this.prevPageButton != null) {
            this.prevPageButton.visible = total > 1;
            this.prevPageButton.active = this.page > 0;
        }
        if (this.nextPageButton != null) {
            this.nextPageButton.visible = total > 1;
            this.nextPageButton.active = this.page < total - 1;
        }
    }

    private Profession firstAvailable() {
        for (Profession profession : Profession.catalog()) {
            if (profession.isAvailable()) {
                return profession;
            }
        }
        return Profession.NONE;
    }

    /**
     * 每 tick 刷新按钮：服务端的结果包回来时这个界面不会重新 {@code init}，
     * 只在 init 里刷会让按钮永远停在「修习」（与职业页踩过的是同一个坑）。
     */
    @Override
    public void tick() {
        super.tick();
        this.refreshActionButton();
    }

    private void refreshActionButton() {
        if (this.actionButton == null || this.selected == null) {
            return;
        }
        if (!this.selected.isAvailable()) {
            this.actionButton.setMessage(Component.translatable("isekai.screen.ledger.locked"));
            this.actionButton.active = false;
            this.refreshTalentButton();
            return;
        }
        if (ClientProfessionData.has(this.selected)) {
            this.actionButton.setMessage(Component.translatable("isekai.screen.profession.revoke"));
            this.actionButton.active = true;
            this.refreshTalentButton();
            return;
        }
        this.actionButton.setMessage(Component.translatable("isekai.screen.profession.sign"));
        // 已有别的副职业时置灰：一人一条，服务端也会拦
        this.actionButton.active = !ClientProfessionData.getProfession().isReal();
        this.refreshTalentButton();
    }

    /**
     * 天赋按钮：只要当前修习的副职业<b>有树</b>就可点。
     *
     * <p>以前这里写死 {@code == ALCHEMIST}，加锻造师时必然要改；改成「有树」之后，
     * 第三个副职业进来不用动这里。没修习时置灰而不是隐藏：让玩家看到「这条路上还有一页」。</p>
     */
    private void refreshTalentButton() {
        if (this.talentButton != null) {
            Profession current = ClientProfessionData.getProfession();
            this.talentButton.active = current.isReal()
                    && !com.example.isekai_life.profession.TalentCatalog.of(current).isEmpty();
        }
        this.refreshQuenchButton();
    }

    /**
     * 淬火按钮：只有修习了锻造师才出现。
     *
     * <p>缺匠魂时锻造师本身就不在 catalog 里（也不可能修习），所以这里不用再判模组——
     * 只判「当前职业是锻造师」。隐藏而不是置灰：炼药师看到一个永远点不动的「淬火」
     * 只会以为是 bug。</p>
     */
    private void refreshQuenchButton() {
        if (this.quenchButton == null) {
            return;
        }
        boolean forgesmith = ClientProfessionData.has(Profession.FORGESMITH);
        this.quenchButton.visible = forgesmith;
        this.quenchButton.active = forgesmith;
    }

    private void onActionPressed() {
        if (this.selected == null || !this.selected.isAvailable()) {
            return;
        }
        byte action = ClientProfessionData.has(this.selected)
                ? RequestProfessionPacket.ACTION_CLEAR
                : RequestProfessionPacket.ACTION_SIGN;
        NetworkHandler.sendToServer(RequestProfessionPacket.of(action, this.selected));
        // 不关屏：等服务端结果包回来刷新状态，玩家看得见「已修习」再自己关
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            Profession[] cards = Profession.catalog();
            int start = this.page * PAGE_SIZE;
            int end = Math.min(cards.length, start + PAGE_SIZE);
            for (int i = start; i < end; i++) {
                int x = this.cardsX + (i - start) * (CARD_WIDTH + CARD_GAP);
                if (hitTest(x, this.cardsY, CARD_WIDTH, CARD_HEIGHT, mouseX, mouseY)) {
                    this.selected = cards[i];
                    this.refreshActionButton();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);

        // 面板配色与职业页完全一致：外框深红、内底近黑
        graphics.fill(this.panelX - 1, this.panelY - 1,
                this.panelX + PANEL_WIDTH + 1, this.panelY + PANEL_HEIGHT + 1, 0xFF3A2A2A);
        graphics.fill(this.panelX, this.panelY,
                this.panelX + PANEL_WIDTH, this.panelY + PANEL_HEIGHT, 0xF0181010);

        if(height>=264)graphics.drawCenteredString(this.font, this.title,
                this.panelX + PANEL_WIDTH / 2, this.panelY + 8, 0xFFE0C0C0);

        Profession current = ClientProfessionData.getProfession();
        Component statusLine = current.isReal()
                ? Component.translatable("isekai.screen.profession.current", current.displayName(),
                ClientProfessionData.getLevel(), ClientProfessionData.getTalentPoints())
                : Component.translatable("isekai.screen.profession.none");
        graphics.drawString(this.font, statusLine, this.panelX + 12, Math.max(22,this.panelY + 24), 0xFFC8A0A0, false);

        this.renderCards(graphics, mouseX, mouseY);
        this.renderDetail(graphics);
        this.renderHint(graphics);

        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderCards(GuiGraphics graphics, int mouseX, int mouseY) {
        Profession[] cards = Profession.catalog();
        Profession current = ClientProfessionData.getProfession();
        Profession hovered = this.cardAt(mouseX, mouseY);

        int start = this.page * PAGE_SIZE;
        int end = Math.min(cards.length, start + PAGE_SIZE);
        for (int i = start; i < end; i++) {
            Profession profession = cards[i];
            int x = this.cardsX + (i - start) * (CARD_WIDTH + CARD_GAP);
            int y = this.cardsY;

            boolean isSelected = profession == this.selected;
            boolean isSigned = profession == current;
            boolean isHovered = profession == hovered;

            int fillColor = isSelected ? 0xFF2C1A1C : (isHovered ? 0xFF241618 : 0xFF1A1012);
            graphics.fill(x, y, x + CARD_WIDTH, y + CARD_HEIGHT, fillColor);

            int borderColor = isSigned ? 0xFFC23A3A : (isSelected ? 0xFFE0B060 : 0xFF4A3034);
            drawBorder(graphics, x, y, CARD_WIDTH, CARD_HEIGHT, borderColor);

            // ⚠ 必须用 9 参 blit（带 texWidth/texHeight）。7 参重载把 UV 基准写死 256×256，
            // 32×32 的图标会被采样成左上角一小块色斑——职业页踩过同一个坑。
            if (profession.iconPath() != null) {
                ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, profession.iconPath());
                graphics.blit(icon, x + ICON_INSET_X, y + 8, 0.0F, 0.0F,
                        ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
                if (!profession.isAvailable()) {
                    graphics.fill(x + ICON_INSET_X, y + 8,
                            x + ICON_INSET_X + ICON_SIZE, y + 8 + ICON_SIZE, 0x99000000);
                }
            }

            graphics.drawCenteredString(this.font, profession.displayName(),
                    x + CARD_WIDTH / 2, y + 46, isSigned ? 0xFFFF7777 : 0xFFE8D8D8);
            graphics.drawCenteredString(this.font, this.stageLabel(profession, isSigned),
                    x + CARD_WIDTH / 2, y + 60, this.stageColor(profession, isSigned));
        }

        int total = this.totalPages();
        if (total > 1) {
            String pageText = "第 " + (this.page + 1) + "/" + total + " 页";
            graphics.drawString(this.font, pageText,
                    this.panelX + PANEL_WIDTH - 12 - this.font.width(pageText),
                    this.cardsY - 9, 0xFFC8A0A0, false);
        }
    }

    private Component stageLabel(Profession profession, boolean isSigned) {
        if (isSigned) {
            return Component.translatable("isekai.screen.profession.card.signed");
        }
        if (!profession.isAvailable()) {
            return Component.translatable("isekai.screen.ledger.card.locked");
        }
        return Component.translatable("isekai.screen.profession.card.ready");
    }

    private int stageColor(Profession profession, boolean isSigned) {
        if (isSigned) {
            return 0xFF66DD66;
        }
        return profession.isAvailable() ? 0xFFE0B060 : 0xFF8C8C8C;
    }

    private void renderDetail(GuiGraphics graphics) {
        int detailX = this.panelX + 12;
        int detailY = this.panelY + com.example.isekai_life.profession.PanelLayout.DETAIL_TOP;
        Profession shown = this.selected == null ? Profession.NONE : this.selected;

        graphics.drawString(this.font,
                Component.translatable("isekai.screen.profession.role_line", shown.role()),
                detailX, detailY, 0xFFD8B070, false);

        // 描述最多 2 行：142、153；166 是熟练度条，留一行空白以免贴死
        List<FormattedCharSequence> lines = this.font.split(shown.description(), PANEL_WIDTH - 24);
        for (int i = 0; i < Math.min(lines.size(), 2); i++) {
            graphics.drawString(this.font, lines.get(i),
                    detailX, detailY + 12 + i * 11, 0xFFB0A0A0, false);
        }

        if (ClientProfessionData.has(shown)) {
            this.renderProgress(graphics, detailX,
                    this.panelY + com.example.isekai_life.profession.PanelLayout.PROGRESS_Y);
        }
    }

    /** 熟练度：一条细进度条 + 「120 / 320」文字。满级时条画满并写「已满级」。 */
    private void renderProgress(GuiGraphics graphics, int x, int y) {
        int level = ClientProfessionData.getLevel();
        int floor = ClientProfessionData.getFloorXp();
        int ceil = ClientProfessionData.getCeilXp();
        boolean maxed = ceil <= floor;

        graphics.fill(x, y, x + BAR_WIDTH, y + BAR_HEIGHT, 0xFF2A1A1A);
        drawBorder(graphics, x, y, BAR_WIDTH, BAR_HEIGHT, 0xFF4A3034);
        int filled = maxed ? BAR_WIDTH : (int) (BAR_WIDTH * ClientProfessionData.progress());
        if (filled > 0) {
            graphics.fill(x + 1, y + 1, x + 1 + Math.min(filled, BAR_WIDTH - 1), y + BAR_HEIGHT - 1,
                    0xFFB06A2A);
        }

        Component text = maxed
                ? Component.translatable("isekai.screen.profession.progress_max", level)
                : Component.translatable("isekai.screen.profession.progress",
                level, ClientProfessionData.getXp() - floor, ceil - floor);
        graphics.drawString(this.font, text, x + BAR_WIDTH + 8, y - 2, 0xFFC8B090, false);
    }

    private void renderHint(GuiGraphics graphics) {
        Component hint = null;
        int color = 0xFFFFAA00;
        Profession current = ClientProfessionData.getProfession();

        if (this.selected != null && !this.selected.isAvailable()) {
            hint = Component.translatable("isekai.screen.profession.locked_hint");
            color = 0xFF9C9C9C;
        } else if (current.isReal() && current != this.selected) {
            hint = Component.translatable("isekai.message.profession_slot_taken", current.displayName());
            color = 0xFFA05A5A;
        } else {
            hint = Component.translatable(this.selected == null ? "isekai.screen.profession.hint" : "isekai.screen.profession.hint." + this.selected.id());
            color = 0xFF9C9C9C;
        }

        if (hint != null) {
            graphics.drawCenteredString(this.font, hint,
                    this.panelX + PANEL_WIDTH / 2,
                    this.panelY + com.example.isekai_life.profession.PanelLayout.HINT_Y, color);
        }
    }

    private Profession cardAt(double mouseX, double mouseY) {
        Profession[] cards = Profession.catalog();
        int start = this.page * PAGE_SIZE;
        int end = Math.min(cards.length, start + PAGE_SIZE);
        for (int i = start; i < end; i++) {
            int x = this.cardsX + (i - start) * (CARD_WIDTH + CARD_GAP);
            if (hitTest(x, this.cardsY, CARD_WIDTH, CARD_HEIGHT, mouseX, mouseY)) {
                return cards[i];
            }
        }
        return null;
    }

    /** 自己写 hitTest：父类的 isHovering 带 ±1 外扩，卡片间距只有 6px，会选错卡。 */
    private static boolean hitTest(int x, int y, int w, int h, double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private static void drawBorder(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
