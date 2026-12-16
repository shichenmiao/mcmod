package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestTalentPacket;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionTalent;
import com.example.isekai_life.profession.TalentCatalog;
import com.example.isekai_life.profession.TalentRules;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * 副职业天赋页：左边一棵三列小树，右边节点详情 + 学习/遗忘。
 *
 * <h2>为什么和主职业技能树长得一样</h2>
 * 需求是「与主职业一致的天赋点分配能力」，玩家对「天赋」这件事的心智模型来自职业页：
 * 节点是方块、连线表示前置、绿=已学、金=可学、灰=锁着、橙=点数不够。所以这里复用了
 * {@code SkillTreeScreen} 的全部视觉常量（44px 节点、32px 图标、同一套边框与状态色），
 * 只把「主职业」换成「当前副职业」，把拖动去掉——五个节点固定摆得下，不需要视口。
 *
 * <h2>为什么这里只认接口、不认具体职业</h2>
 * 加锻造师时这张界面几乎没改：它读 {@link TalentCatalog#of(Profession)}，画什么树由当前职业
 * 决定。之前写死 {@code AlchemistTalent} 的地方全部换成 {@link ProfessionTalent}，
 * 所以第三个副职业进来时这里一行都不用动。
 *
 * <h2>为什么点数在客户端也算一遍</h2>
 * 只用于按钮置灰与「还差几点」的提示；真正的判定在服务端（{@code ProfessionHandler}），
 * 两边读的是同一份 {@link TalentRules}，所以不会出现「点了没反应」以外的分叉。
 *
 * <h2>布局（相对面板左上角）</h2>
 * <pre>
 * y=8    标题；左上角「可用天赋点：N」
 * y=36   树（三列 × 三行，44px 节点，间距 60）
 *        x=20 [0,0] ── x=80 [1,0] ── x=140 [2,0]
 *        x=20 [0,1]（根）
 *        x=20 [0,2] ── x=80 [1,2] ── x=140 [2,2]
 * x=200  右侧详情（名称/状态/费用/描述/原因）
 * y=196  [学习] [遗忘] … [返回]
 * </pre>
 */
public class ProfessionTalentScreen extends Screen {

    private static final int PANEL_WIDTH = 400;
    private static final int PANEL_HEIGHT = 224;

    private static final int NODE_SIZE = 44;
    private static final int NODE_GAP = 16;
    private static final int ICON_SIZE = 32;

    /** 4 列及以上（如矿工）收窄节点与列步进：3*46 + 36 = 174px，落在 x=16..190。 */
    private static final int COMPACT_NODE_SIZE = 36;
    private static final int COMPACT_NODE_GAP = 10;
    private static final int COMPACT_ICON_SIZE = 24;

    private static final int TREE_X = 20;
    private static final int COMPACT_TREE_X = 16;
    private static final int TREE_Y = 36;

    private static final int DETAIL_X = 200;
    /** 树右沿与右侧描述区之间的最小安全边距。 */
    private static final int DETAIL_GAP = 12;

    private static final int BUTTON_Y = 196;
    private static final int BUTTON_W = 56;
    private static final int BUTTON_H = 20;

    /** 遗忘二次确认的有效时间（tick）。 */
    private static final int FORGET_CONFIRM_TICKS = 100;

    private int panelX;
    private int panelY;
    /** 当前职业树的最大列索引（至少按 2 算，保证 3 列及以下维持原布局）。 */
    private int maxColumn = 2;
    /** 是否启用 4 列及以上紧凑布局。 */
    private boolean compactTree;

    private Button learnButton;
    private Button forgetButton;

    private ProfessionTalent selected;

    /** 正在等待二次确认的遗忘节点。 */
    private ProfessionTalent pendingForget;
    private int pendingTicks;

    public ProfessionTalentScreen() {
        super(Component.translatable("isekai.screen.talent.title"));
    }

    /** 当前副职业的全部节点。职业变了界面就重建，所以每次现取即可。 */
    private List<ProfessionTalent> catalog() {
        return TalentCatalog.of(ClientProfessionData.getProfession());
    }

    @Override
    protected void init() {
        this.panelX = (this.width - PANEL_WIDTH) / 2;
        this.panelY = (this.height - PANEL_HEIGHT) / 2;

        this.maxColumn = 2;
        for (ProfessionTalent talent : this.catalog()) {
            this.maxColumn = Math.max(this.maxColumn, talent.column());
        }
        this.compactTree = this.maxColumn >= 3;

        this.selected = this.firstSelected();

        this.learnButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.talent.learn"),
                        button -> this.onLearnPressed())
                .bounds(this.panelX + this.treeX(), this.panelY + BUTTON_Y, BUTTON_W, BUTTON_H)
                .build());

        this.forgetButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.talent.forget"),
                        button -> this.onForgetPressed())
                .bounds(this.panelX + this.treeX() + BUTTON_W + 6, this.panelY + BUTTON_Y, BUTTON_W, BUTTON_H)
                .build());

        this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.talent.back"),
                        button -> this.minecraft.setScreen(new ProfessionScreen()))
                .bounds(this.panelX + PANEL_WIDTH - 12 - 72, this.panelY + BUTTON_Y, 72, BUTTON_H)
                .build());

        this.refreshButtons();
    }

    /** 默认选根节点（它一定存在）。没有树时返回 null。 */
    private ProfessionTalent firstSelected() {
        for (ProfessionTalent talent : this.catalog()) {
            if (talent.requiredId() == null || talent.requiredId().isEmpty()) {
                return talent;
            }
        }
        List<ProfessionTalent> all = this.catalog();
        return all.isEmpty() ? null : all.get(0);
    }

    /** 按 id 找前置节点（接口只有 requiredId，位置信息要在目录里查）。 */
    private ProfessionTalent parentOf(ProfessionTalent child) {
        if (child == null || child.requiredId() == null || child.requiredId().isEmpty()) {
            return null;
        }
        for (ProfessionTalent talent : this.catalog()) {
            if (talent.id().equals(child.requiredId())) {
                return talent;
            }
        }
        return null;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.pendingForget != null) {
            this.pendingTicks--;
            if (this.pendingTicks <= 0) {
                this.pendingForget = null;
            }
        }
        this.refreshButtons();
    }

    private void refreshButtons() {
        if (this.learnButton == null || this.forgetButton == null) {
            return;
        }
        // 不写死具体职业：只要当前修习了某个有树的副职业，按钮就可用
        boolean hasTree = ClientProfessionData.getProfession().isReal() && !this.catalog().isEmpty();
        if (this.selected == null || !hasTree) {
            this.learnButton.active = false;
            this.forgetButton.active = false;
            return;
        }
        TalentRules.Check check = TalentRules.canLearn(
                this.selected, ClientProfessionData.getLevel(), this.catalog(),
                ClientProfessionData.getTalents());
        boolean learned = ClientProfessionData.hasTalent(this.selected.id());

        this.learnButton.active = check.learnable();
        this.forgetButton.active = learned;
        this.forgetButton.setMessage(this.pendingForget == this.selected
                ? Component.translatable("isekai.screen.talent.forget_confirm")
                : Component.translatable("isekai.screen.talent.forget"));
    }

    private void onLearnPressed() {
        if (this.selected == null) {
            return;
        }
        NetworkHandler.sendToServer(RequestTalentPacket.learn(this.selected.id()));
        // 不关屏：等服务端结果包回来，节点颜色与点数自己刷新
    }

    private void onForgetPressed() {
        if (this.selected == null) {
            return;
        }
        if (this.pendingForget == this.selected) {
            this.pendingForget = null;
            NetworkHandler.sendToServer(RequestTalentPacket.forget(this.selected.id()));
            return;
        }
        this.pendingForget = this.selected;
        this.pendingTicks = FORGET_CONFIRM_TICKS;
        this.refreshButtons();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (ProfessionTalent talent : this.catalog()) {
                int x = this.nodeX(talent.column());
                int y = this.nodeY(talent.row());
                int size = this.nodeSize();
                if (hitTest(x, y, size, size, mouseX, mouseY)) {
                    if (this.selected != talent) {
                        // 换选中就取消待确认：避免「点了 A 的遗忘，又去点 B，结果忘了 A」
                        this.pendingForget = null;
                    }
                    this.selected = talent;
                    this.refreshButtons();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);

        graphics.fill(this.panelX - 1, this.panelY - 1,
                this.panelX + PANEL_WIDTH + 1, this.panelY + PANEL_HEIGHT + 1, 0xFF3A2A2A);
        graphics.fill(this.panelX, this.panelY,
                this.panelX + PANEL_WIDTH, this.panelY + PANEL_HEIGHT, 0xF0181010);

        graphics.drawCenteredString(this.font, this.title,
                this.panelX + 10 + (PANEL_WIDTH - 20) / 2, this.panelY + 8, 0xFFE0C0C0);
        graphics.drawString(this.font,
                Component.translatable("isekai.screen.talent.points",
                        ClientProfessionData.getTalentPoints()),
                this.panelX + 12, this.panelY + 8, 0xFFC8A0A0, false);

        this.renderTree(graphics, mouseX, mouseY);
        this.renderDetail(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderTree(GuiGraphics graphics, int mouseX, int mouseY) {
        // 先画线再画节点：线头会被节点盖住，看起来像从节点边缘长出来
        for (ProfessionTalent talent : this.catalog()) {
            ProfessionTalent parent = this.parentOf(talent);
            if (parent != null) {
                this.drawLink(graphics, parent, talent);
            }
        }
        for (ProfessionTalent talent : this.catalog()) {
            this.renderNode(graphics, talent, mouseX, mouseY);
        }
    }

    private void drawLink(GuiGraphics graphics, ProfessionTalent parent, ProfessionTalent child) {
        boolean lit = ClientProfessionData.hasTalent(parent.id())
                && ClientProfessionData.hasTalent(child.id());
        boolean half = ClientProfessionData.hasTalent(parent.id());
        int color = lit ? 0xFF3FA34D : (half ? 0xFF7A6A3A : 0xFF3A3034);

        int halfSize = this.nodeSize() / 2;
        int px = this.nodeX(parent.column()) + halfSize;
        int py = this.nodeY(parent.row()) + halfSize;
        int cx = this.nodeX(child.column()) + halfSize;
        int cy = this.nodeY(child.row()) + halfSize;
        int midX = (px + cx) / 2;

        graphics.fill(px, py - 1, midX, py + 1, color);
        graphics.fill(midX - 1, Math.min(py, cy), midX + 1, Math.max(py, cy), color);
        graphics.fill(midX, cy - 1, cx + 1, cy + 1, color);
    }

    private void renderNode(GuiGraphics graphics, ProfessionTalent talent, int mouseX, int mouseY) {
        int size = this.nodeSize();
        int x = this.nodeX(talent.column());
        int y = this.nodeY(talent.row());
        boolean learned = ClientProfessionData.hasTalent(talent.id());
        boolean hovered = hitTest(x, y, size, size, mouseX, mouseY);
        boolean isSelected = talent == this.selected;

        TalentRules.State state = learned
                ? TalentRules.State.LEARNED
                : TalentRules.canLearn(talent, ClientProfessionData.getLevel(), this.catalog(),
                ClientProfessionData.getTalents()).state();

        int fillColor = isSelected ? 0xFF2C1A1C : (hovered ? 0xFF241618 : 0xFF1A1012);
        graphics.fill(x, y, x + size, y + size, fillColor);
        drawBorder(graphics, x, y, size, size, stateColor(state, isSelected));

        ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, talent.iconPath());
        int iconSize = this.iconSize();
        int inset = this.iconInset();
        // ⚠ 9 参 blit：7 参重载把 UV 基准写死 256×256，32×32 图标只会画出左上 1/8；
        // 目标宽高用 iconSize、贴图基准固定 ICON_SIZE，紧凑布局下才能把 32×32 缩到 24×24。
        graphics.blit(icon, x + inset, y + 2, 0.0F, 0.0F,
                iconSize, iconSize, ICON_SIZE, ICON_SIZE);
        if (state == TalentRules.State.LOCKED) {
            graphics.fill(x + inset, y + 2,
                    x + inset + iconSize, y + 2 + iconSize, 0x99000000);
        }

        graphics.drawCenteredString(this.font, Component.translatable(talent.nameKey()),
                x + size / 2, y + size - 9,
                learned ? 0xFF8CE89A : 0xFFD8C8C8);
    }

    private int stateColor(TalentRules.State state, boolean selected) {
        return switch (state) {
            case LEARNED -> selected ? 0xFFE0B060 : 0xFF3FA34D;
            case LEARNABLE -> selected ? 0xFFE0B060 : 0xFFB08A40;
            case LOCKED -> 0xFF4A4046;
            case NO_POINTS -> 0xFFB0602A;
        };
    }

    private void renderDetail(GuiGraphics graphics) {
        int x = this.panelX + this.detailX();
        int y = this.panelY + 36;
        if (this.selected == null) {
            return;
        }
        ProfessionTalent talent = this.selected;
        Component talentName = Component.translatable(talent.nameKey());
        boolean learned = ClientProfessionData.hasTalent(talent.id());
        TalentRules.Check check = TalentRules.canLearn(
                talent, ClientProfessionData.getLevel(), this.catalog(), ClientProfessionData.getTalents());
        TalentRules.State state = learned
                ? TalentRules.State.LEARNED : check.state();

        graphics.drawString(this.font, talentName, x, y, 0xFFE8D8D8, false);
        graphics.drawString(this.font, this.stateLabel(state), x, y + 12,
                this.stateTextColor(state), false);
        graphics.drawString(this.font,
                Component.translatable("isekai.screen.talent.cost", talent.cost()),
                x, y + 24, 0xFFA89A8A, false);

        List<FormattedCharSequence> lines = this.font.split(
                Component.translatable(talent.descKey()), this.detailWidth());
        for (int i = 0; i < Math.min(lines.size(), 5); i++) {
            graphics.drawString(this.font, lines.get(i), x, y + 40 + i * 11, 0xFFB0A0A0, false);
        }

        if (!learned && check.reasonKey() != null) {
            graphics.drawString(this.font, Component.translatable(check.reasonKey()),
                    x, y + 102, 0xFFC07A5A, false);
        }

        if (this.pendingForget == talent) {
            List<ProfessionTalent> plan = TalentRules.forgetPlan(talent, this.catalog(),
                    ClientProfessionData.getTalents());
            Component hint = Component.translatable("isekai.screen.talent.forget_hint",
                    plan.size(), TalentRules.refund(plan));
            List<FormattedCharSequence> hintLines = this.font.split(hint, this.detailWidth());
            for (int i = 0; i < Math.min(hintLines.size(), 2); i++) {
                graphics.drawString(this.font, hintLines.get(i), x,
                        y + 118 + i * 11, 0xFFD0A050, false);
            }
        }
    }

    private Component stateLabel(TalentRules.State state) {
        return Component.translatable(switch (state) {
            case LEARNED -> "isekai.screen.talent.state.learned";
            case LEARNABLE -> "isekai.screen.talent.state.available";
            case LOCKED -> "isekai.screen.talent.state.locked";
            case NO_POINTS -> "isekai.screen.talent.state.no_points";
        });
    }

    private int stateTextColor(TalentRules.State state) {
        return switch (state) {
            case LEARNED -> 0xFF66DD66;
            case LEARNABLE -> 0xFFE0B060;
            case LOCKED -> 0xFF8C8C8C;
            case NO_POINTS -> 0xFFD08040;
        };
    }

    private int nodeSize() {
        return this.compactTree ? COMPACT_NODE_SIZE : NODE_SIZE;
    }

    private int iconSize() {
        return this.compactTree ? COMPACT_ICON_SIZE : ICON_SIZE;
    }

    private int iconInset() {
        return (this.nodeSize() - this.iconSize()) / 2;
    }

    private int treeX() {
        return this.compactTree ? COMPACT_TREE_X : TREE_X;
    }

    private int colStep() {
        return this.nodeSize() + (this.compactTree ? COMPACT_NODE_GAP : NODE_GAP);
    }

    /** 右侧描述区起点：4 列时紧跟树右沿再留 12px 安全边距；3 列及以下保持原 200。 */
    private int detailX() {
        if (!this.compactTree) {
            return DETAIL_X;
        }
        return this.treeX() + this.maxColumn * this.colStep() + this.nodeSize() + DETAIL_GAP;
    }

    private int detailWidth() {
        return PANEL_WIDTH - this.detailX() - DETAIL_GAP;
    }

    private int nodeX(int column) {
        return this.panelX + this.treeX() + column * this.colStep();
    }

    private int nodeY(int row) {
        return this.panelY + TREE_Y + row * 56;
    }

    /** 自己写 hitTest：父类的 isHovering 带 ±1 外扩，节点间距 16px，点边缘会选错。 */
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
