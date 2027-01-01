package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.gui.GuildUiTheme;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestOathPacket;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * 「冒险者凭证」的职业选择界面：六张职业卡（图标 + 名称 + 状态），点卡看详情，底部刻印/取消。
 *
 * <h2>为什么还是 Screen 而不是容器菜单</h2>
 * 这里没有任何物品槽位要同步。容器菜单会强迫我们写 MenuType + Container + MenuScreen 三件套，
 * 换零收益。状态从 {@link ClientBerserkerData} 读，动作靠 {@link RequestOathPacket} 发。
 *
 * <h2>「筹备中」的卡片仍然要画</h2>
 * 目录里保留 {@link BloodOath#isAvailable()} 这个开关：以后再加职业时，可以先只放图标、名字、
 * 定位和一句话描述，机制没落地就把开关关着——卡片压一层暗色遮罩、状态写「筹备中」、主按钮置灰，
 * 服务端 {@code BerserkerHandler#signOath} 还会再拦一次。当前六条血誓都已开放，所以遮罩不会出现，
 * 但这条路径不能删：它是「加了目录项但忘开机制」时的兜底。
 *
 * <h2>为什么按钮状态在客户端算、但结果由服务端定</h2>
 * 客户端按本地缓存（点数、当前血誓）决定按钮能不能点，只为体验；服务端收到请求后会再校验一次，
 * 客户端说了不算。这样改客户端也刷不出点数，更刻不出一条没实现的血誓。
 *
 * <h2>布局坐标（都相对面板左上角）</h2>
 * <pre>
 * y=10   标题（古金）
 * y=24   技能点（青绿）
 * y=42   六张卡片（52x80，间距 4，总宽 332）
 * y=125  详情凹槽（高 48，内含定位行与描述）
 * y=178  状态提示（为什么点不了）
 * y=194  [刻印/取消] [技能树] [关闭] 三个按钮
 * </pre>
 */
public class BloodOathScreen extends AdventurerCredentialScreen {

    private static final int PANEL_WIDTH = 340;
    private static final int PANEL_HEIGHT = 224;

    /**
     * 卡片宽 52 / 间距 4：**六个职业必须装进 340 宽的面板**。
     *
     * <p>算式：{@code 6 × 52 + 5 × 4 = 332}，两侧各剩 4px。第五个职业时是 60/6
     * （{@code 5 × 60 + 4 × 6 = 324}），加魔法师后 6 × 60 会到 390、直接顶出面板，
     * 卡片会被裁掉左右两半——所以宽度与间距一起收。图标仍是 32×32，卡片内水平居中，
     * 收窄只影响左右留白，三个字的职业名（狂战士 / 魔法师）依然放得下。</p>
     */
    private static final int CARD_WIDTH = 52;
    private static final int CARD_HEIGHT = 80;
    private static final int CARD_GAP = 4;
    private static final int CARDS_TOP = 42;

    /** 图标是 32x32，卡片内水平居中：52 - 32 = 20，两侧各 10。 */
    private static final int ICON_SIZE = 32;
    private static final int ICON_INSET_X = (CARD_WIDTH - ICON_SIZE) / 2;

    private int panelX;
    private int panelY;
    private int cardsX;
    private int cardsY;

    private GuildUiTheme.GoldButton actionButton;
    private GuildUiTheme.GoldButton treeButton;

    /** 当前在界面上被选中的职业。默认落在「已刻印的那个」，没刻印就落狂战士。 */
    private BloodOath selected;

    public BloodOathScreen() {
        super(Component.translatable("isekai.screen.ledger.title"), TAB_OATH);
    }

    @Override
    protected void init() {
        this.panelX = (this.width - PANEL_WIDTH) / 2;
        this.panelY = Math.max(19, (this.height - PANEL_HEIGHT + 18) / 2);

        BloodOath[] cards = BloodOath.catalog();
        int rowWidth = cards.length * CARD_WIDTH + Math.max(0, cards.length - 1) * CARD_GAP;
        this.cardsX = this.panelX + (PANEL_WIDTH - rowWidth) / 2;
        this.cardsY = this.panelY + CARDS_TOP;

        BloodOath current = ClientBerserkerData.getOath();
        this.selected = current.isReal() ? current : BloodOath.BERSERKER;

        int buttonY = this.panelY + PANEL_HEIGHT - 30;
        this.actionButton = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                this.panelX + 12, buttonY, 96, 20,
                Component.translatable("isekai.screen.ledger.sign"),
                GuildUiTheme.Style.PRIMARY, this::onActionPressed));

        // 「技能树」对选中的职业生效：狂战士有真树，筹备中的职业打开的是空状态页。
        // 始终可点——让玩家能确认「这个职业确实还没做」，比按钮灰着不给理由好。
        this.treeButton = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                this.panelX + 116, buttonY, 96, 20,
                Component.translatable("isekai.screen.ledger.tree"),
                GuildUiTheme.Style.NORMAL, this::openTree));

        this.addRenderableWidget(new GuildUiTheme.GoldButton(
                this.panelX + 220, buttonY, 72, 20,
                Component.translatable("isekai.screen.ledger.close"),
                GuildUiTheme.Style.NORMAL, this::onClose));

        navigation(panelY-22);
        this.refreshActionButton();
    }

    /** 打开选中职业的技能树。界面自己读客户端缓存，不需要再走一趟服务端。 */
    private void openTree() {
        BloodOath target = this.selected == null ? BloodOath.NONE : this.selected;
        this.minecraft.setScreen(new SkillTreeScreen(target));
    }

    /**
     * 每 tick 刷新按钮状态。
     *
     * <p>⚠ 坑（1.0 踩过，别再踩）：只在 {@code init()} 里刷新是不够的——点「刻印」之后服务端的结果包
     * 回到客户端时，这个界面<b>不会</b>重新 init，于是按钮一直停在「刻印」，玩家以为没生效又点一次。
     * 必须跟着客户端缓存走。</p>
     */
    @Override
    public void tick() {
        super.tick();
        this.refreshActionButton();
    }

    /** 按「选中职业 + 当前血誓 + 点数」三者决定主按钮的文字与可用性。 */
    private void refreshActionButton() {
        if (this.actionButton == null) {
            return;
        }
        BloodOath current = ClientBerserkerData.getOath();

        if (!this.selected.isAvailable()) {
            // 筹备中：文字就说筹备中，不要显示一个能点的「刻印」再失败
            this.actionButton.setMessage(Component.translatable("isekai.screen.ledger.locked"));
            this.actionButton.active = false;
            return;
        }
        if (this.selected == current) {
            this.actionButton.setMessage(Component.translatable("isekai.screen.ledger.revoke"));
            this.actionButton.active = true;
            return;
        }
        this.actionButton.setMessage(Component.translatable("isekai.screen.ledger.sign"));
        // 已经有别的血誓时不能直接换（服务端也会拦），按钮置灰，原因写在提示行里
        boolean slotFree = !current.isReal();
        this.actionButton.active = slotFree
                && ClientBerserkerData.getPoints() >= this.selected.pointCost();
    }

    private void onActionPressed() {
        if (!this.selected.isAvailable()) {
            return;
        }
        BloodOath current = ClientBerserkerData.getOath();
        if (this.selected == current) {
            NetworkHandler.sendToServer(new RequestOathPacket(
                    RequestOathPacket.ACTION_CLEAR, (byte) this.selected.ordinal()));
        } else {
            NetworkHandler.sendToServer(new RequestOathPacket(
                    RequestOathPacket.ACTION_SIGN, (byte) this.selected.ordinal()));
        }
        // 不在这里关屏：等服务端的结果包回来、按钮与卡片状态刷新，玩家能看见「已刻印」再自己关。
        // 直接关屏会让失败（点数不够）变成「点了一下界面就没了」的无反馈。
    }

    /** 点卡片选中；点别处交给父类（按钮自己会处理）。 */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            BloodOath[] cards = BloodOath.catalog();
            for (int i = 0; i < cards.length; i++) {
                int x = this.cardsX + i * (CARD_WIDTH + CARD_GAP);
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

        GuildUiTheme.frame(graphics, this.panelX, this.panelY, PANEL_WIDTH, PANEL_HEIGHT);

        graphics.drawCenteredString(this.font, this.title,
                this.panelX + PANEL_WIDTH / 2, this.panelY + 8, GuildUiTheme.GOLD);
        graphics.drawString(this.font,
                Component.translatable("isekai.screen.ledger.points", ClientBerserkerData.getPoints()),
                this.panelX + 12, this.panelY + 24, GuildUiTheme.TEAL, false);

        this.renderCards(graphics, mouseX, mouseY);
        this.renderDetail(graphics, mouseX, mouseY);
        this.renderHint(graphics);

        // 按钮由父类统一画（widget 列表），放在自定义绘制之后，保证压在面板上面
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void renderCards(GuiGraphics graphics, int mouseX, int mouseY) {
        BloodOath[] cards = BloodOath.catalog();
        BloodOath current = ClientBerserkerData.getOath();
        BloodOath hovered = this.cardAt(mouseX, mouseY);

        for (int i = 0; i < cards.length; i++) {
            BloodOath oath = cards[i];
            int x = this.cardsX + i * (CARD_WIDTH + CARD_GAP);
            int y = this.cardsY;

            boolean isSelected = oath == this.selected;
            boolean isSigned = oath == current;
            boolean isHovered = oath == hovered;

            // 深海蓝 + 古金手账风：已刻印=深蓝翠绿高亮 + 顶部金条；选中=亮金边；悬停=青边；其余=暗金边。
            int edge = isSelected ? GuildUiTheme.GOLD : isHovered ? GuildUiTheme.TEAL : GuildUiTheme.EDGE;
            int light = isSigned ? 0xff1d4f46 : isHovered ? 0xff24485a : 0xff192d49;
            int dark = isSigned ? 0xff0a211e : isHovered ? 0xff122433 : GuildUiTheme.INK;
            GuildUiTheme.card(graphics, x, y, CARD_WIDTH, CARD_HEIGHT, edge, light, dark);
            if (isSigned) {
                graphics.fill(x + 1, y, x + CARD_WIDTH - 1, y + 2, GuildUiTheme.GOLD);
            }

            if (oath.iconPath() != null) {
                ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, oath.iconPath());
                // ⚠ 坑（本轮真机实测踩到）：7 参的 blit(tex, x, y, u, v, w, h) 内部把 UV 基准写死成 256×256，
                // 把 32×32 的图标喂进去只会采样「左上 1/8 区域再放大」——表现是卡片里一小块色斑。
                // 必须用带 texWidth/texHeight 的 9 参重载（javap 实证：blit(ResourceLocation,int,int,float,float,int,int,int,int)）。
                graphics.blit(icon, x + ICON_INSET_X, y + 8, 0.0F, 0.0F,
                        ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
                if (!oath.isAvailable()) {
                    // 未开放压一层 60% 黑：不用读字也能看出「这张卡还点不动」
                    graphics.fill(x + ICON_INSET_X, y + 8,
                            x + ICON_INSET_X + ICON_SIZE, y + 8 + ICON_SIZE, 0x99000000);
                }
            }

            graphics.drawCenteredString(this.font, oath.displayName(),
                    x + CARD_WIDTH / 2, y + 46, isSigned ? GuildUiTheme.TEAL : GuildUiTheme.PAPER);
            graphics.drawCenteredString(this.font, this.stageLabel(oath, isSigned),
                    x + CARD_WIDTH / 2, y + 60, this.stageColor(oath, isSigned));
        }
    }

    /** 卡片底部那行状态：已刻印 / 筹备中 / 可刻印 / 点数不足。 */
    private Component stageLabel(BloodOath oath, boolean isSigned) {
        if (isSigned) {
            return Component.translatable("isekai.screen.ledger.card.signed");
        }
        if (!oath.isAvailable()) {
            return Component.translatable("isekai.screen.ledger.card.locked");
        }
        if (ClientBerserkerData.getPoints() >= oath.pointCost()) {
            return Component.translatable("isekai.screen.ledger.card.ready");
        }
        return Component.translatable("isekai.screen.ledger.card.no_points");
    }

    private int stageColor(BloodOath oath, boolean isSigned) {
        if (isSigned) {
            return GuildUiTheme.GREEN;
        }
        if (!oath.isAvailable()) {
            return GuildUiTheme.MUTED;
        }
        return ClientBerserkerData.getPoints() >= oath.pointCost() ? GuildUiTheme.GOLD : 0xFFFF8974;
    }

    private void renderDetail(GuiGraphics graphics, int mouseX, int mouseY) {
        int detailX = this.panelX + 14;
        int detailY = this.panelY + 128;

        // 详情只跟随「选中」的职业，不跟随鼠标。
        // 试过让悬停覆盖详情：点击选中后鼠标往往还压在原来那张卡上，详情不动，玩家会以为点击没生效。
        // 悬停的反馈交给卡片边框和底色（renderCards 里做），选中才是唯一的语义来源。
        BloodOath shown = this.selected;

        GuildUiTheme.slot(graphics, this.panelX + 10, this.panelY + 125, PANEL_WIDTH - 20, 48, false);

        graphics.drawString(this.font,
                Component.translatable("isekai.screen.ledger.role_line", shown.role()),
                detailX, detailY, GuildUiTheme.GOLD, false);

        // 描述最多 3 行：142 起到 142+2*11=164 结束，178 是提示行，顶部不会打架。
        // 超过 3 行说明文案该缩短了，不要靠加大面板来兜。
        List<FormattedCharSequence> lines =
                this.font.split(shown.description(), PANEL_WIDTH - 28);
        for (int i = 0; i < Math.min(lines.size(), 3); i++) {
            graphics.drawString(this.font, lines.get(i),
                    detailX, detailY + 14 + i * 11, GuildUiTheme.PAPER, false);
        }
    }

    /** 面板底部那行「为什么这个按钮点不了」，没有原因就不画。 */
    private void renderHint(GuiGraphics graphics) {
        BloodOath current = ClientBerserkerData.getOath();
        Component hint = null;
        int color = GuildUiTheme.MUTED;

        if (!this.selected.isAvailable()) {
            hint = Component.translatable("isekai.screen.ledger.locked_hint",
                    BloodOath.BERSERKER.displayName());
            color = GuildUiTheme.MUTED;
        } else if (current.isReal() && current != this.selected) {
            hint = Component.translatable("isekai.message.oath_slot_taken", current.displayName());
            color = 0xFFFF8974;
        } else if (this.selected != current
                && ClientBerserkerData.getPoints() < this.selected.pointCost()) {
            hint = Component.translatable("isekai.screen.ledger.need_points");
            color = GuildUiTheme.GOLD;
        }

        if (hint != null) {
            graphics.drawCenteredString(this.font, hint,
                    this.panelX + PANEL_WIDTH / 2, this.panelY + 178, color);
        }
    }

    /** 鼠标下面的那张职业卡；不在任何卡片上返回 null。 */
    private BloodOath cardAt(double mouseX, double mouseY) {
        BloodOath[] cards = BloodOath.catalog();
        for (int i = 0; i < cards.length; i++) {
            int x = this.cardsX + i * (CARD_WIDTH + CARD_GAP);
            if (hitTest(x, this.cardsY, CARD_WIDTH, CARD_HEIGHT, mouseX, mouseY)) {
                return cards[i];
            }
        }
        return null;
    }

    /**
     * 点是否落在矩形内。
     *
     * <p>自己写而不是用父类的 {@code isHovering}：那个方法的实现带 ±1 外扩，
     * 卡片间距只有 4px，外扩会让相邻卡片的可点区域叠在一起，点边缘时选错职业。</p>
     */
    private static boolean hitTest(int x, int y, int w, int h, double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
