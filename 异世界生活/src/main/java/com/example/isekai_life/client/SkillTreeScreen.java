package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.gui.GuildUiTheme;
import com.example.isekai_life.compat.WeaponGate;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RequestForgetSkillPacket;
import com.example.isekai_life.network.RequestLearnSkillPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.SkillNode;
import com.example.isekai_life.skill.SkillTreeRules;
import com.example.isekai_life.skill.SkillUnlockRequirement;
import com.example.isekai_life.skill.WeaponRules;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 职业技能树界面：左侧星辰技能树视口，右侧节点详情卡片与学习/遗忘按钮，底部返回职业列表。
 *
 * <h2>响应式布局（相对面板左上角）</h2>
 * 面板宽 = {@code min(窗口宽 - 12, 480)}、高 = {@code min(窗口高 - 10, 230)}，
 * 在默认 427×240 的 GUI 下为 415×230，整块面板落在屏幕内，不再左右裁切。
 * 右侧详情区宽 {@code min(144, max(122, panelW / 3))}，左侧星图视口从 (10, 26) 到
 * (detailX - 8, panelH - 12)，两者同高、底部对齐。所有控件位置都在 {@link #init()}
 * 里由面板尺寸重新计算，窗口缩放后自动重排。
 *
 * <h2>互斥与「缺前置」同态</h2>
 * 两种拒绝在界面上都走 {@link SkillTreeRules.DisplayState#LOCKED}：同样的灰框、同一句「未解锁」，
 * 不再用红框 + 「已选另一分支」单独区分（见 {@code SkillTreeRules.displayState}）。
 * 真正的区别写在详情区的说明行里：「与已选分支「X」互斥」——文字能说清，颜色说不清。
 *
 * <h2>遗忘的二次确认</h2>
 * 点一次「遗忘」只是把按钮变成「确认遗忘」并在详情区列出「将遗忘 N 个技能、退还 M 点」；
 * 5 秒内再点一次才发请求。切换选中的节点会取消确认。服务端仍然自己算级联与退点，
 * 客户端这份只是给玩家看的预估。
 *
 * <h2>可拖动（技能多了看不见的解法）</h2>
 * 树区是一个动态大小的<b>视口</b>（{@link SkillTreeViewport} 定义边界），节点通过
 * {@code panX/panY} 平移，绘制时用 {@code enableScissor} 裁到视口内。
 * <ul>
 *   <li>拖动：在视口内按下并移动 ≥ {@link #DRAG_THRESHOLD} 像素 → 平移；没超过阈值就当点击选节点，
 *       所以「点一下」和「拖一下」不会互相吃掉。</li>
 *   <li>滚轮：视口内滚轮纵向平移，按住 Shift 横向。</li>
 *   <li>Home：复位到初始位置；方向键微调。</li>
 *   <li>只有内容真的超出视口时才在顶部显示提示，并在底边/右边显示星图滚动条。</li>
 *   <li>标题栏仍可拖动整个面板，兼顾极端超小屏。</li>
 * </ul>
 * 平移范围由 {@code SkillTreeViewport} 夹死：拖到头时内容边缘刚好贴住视口边缘，
 * <b>不会把树拖出屏幕</b>。pan=0 时坐标与旧版固定布局逐像素一致，所以这次改动不会移动任何现有节点。
 */
public class SkillTreeScreen extends Screen {

    /** 标题栏下沿 / 视口与详情卡的共同顶边（面板相对）。 */
    private static final int DETAIL_TOP = 26;
    /** 详情卡内部左右留白。 */
    private static final int DETAIL_PADDING = 6;
    private static final int BUTTON_H = 18;
    private static final int BUTTON_GAP = 4;

    private static final int NODE_SIZE = SkillTreeViewport.NODE_SIZE;
    private static final int ICON_SIZE = 32;
    private static final int ICON_INSET = (NODE_SIZE - ICON_SIZE) / 2;

    /** 拖动判定阈值（像素，曼哈顿距离）：小于它算点击，大于等于它算拖动。 */
    private static final int DRAG_THRESHOLD = 4;
    /** 滚轮一格的平移量（像素）。 */
    private static final int SCROLL_STEP = 24;
    /** 方向键一次平移量（像素）。 */
    private static final int KEY_PAN_STEP = 24;
    /** 拖面板时至少留多少像素在屏幕内（防止拖丢）。 */
    private static final int PANEL_MIN_VISIBLE = 120;
    /** 「整棵树已全部可见」提示持续多少 tick（2 秒）。 */
    private static final int NO_NEED_HINT_TICKS = 40;
    /** 遗忘确认的有效时间（tick）：5 秒。 */
    private static final int FORGET_CONFIRM_TICKS = 100;

    /** 星图暗网格步长与颜色（随 panX/panY 平移）。 */
    private static final int GRID_STEP = 30;
    private static final int GRID_COLOR = 0x1682eadc;
    /** 简介单行步高与最多显示行数。 */
    private static final int DESC_LINE_H = 10;
    private static final int DESC_MAX_LINES = 5;
    /** 遗忘确认提示单行步高。 */
    private static final int HINT_LINE_H = 9;

    private final BloodOath job;

    private int panelX;
    private int panelY;
    private int panelW;
    private int panelH;
    private int detailX;
    private int detailW;
    private int detailH;

    private Button learnButton;
    private Button forgetButton;
    private Button backButton;

    private SkillNode selected;

    /** 正在等待二次确认的节点；null = 没有待确认的遗忘。 */
    private SkillNode pendingForget;
    private int pendingTicks;

    /** 树视口动态边界、平移与裁剪（纯数学，见 {@link SkillTreeViewport}）。 */
    private final SkillTreeViewport viewport = new SkillTreeViewport();

    /** 鼠标在视口内按下了（还没决定是点击还是拖动）。 */
    private boolean pressingTree;
    /** 本次按下已经越过拖动阈值，松开时不再选节点。 */
    private boolean draggingTree;
    /** 按下点与按下时的平移量：拖动用「基准 + 总位移」，不做逐帧累加。 */
    private double pressMouseX;
    private double pressMouseY;
    private int pressPanX;
    private int pressPanY;

    /**
     * 拖标题栏移动整个面板。
     *
     * <p>响应式尺寸已经保证常规屏幕（含 427×240）下面板完整落在视口内；这里保留拖动是给
     * 极端超小屏的兜底。拖动区只取标题栏（面板顶部 24px）：那一带没有按钮，
     * 不会和「学习 / 遗忘 / 返回」抢点击；树视口从 y=26 开始，也不重叠。</p>
     */
    private boolean pressingPanel;
    private boolean draggingPanel;
    private int pressPanelX;
    private int pressPanelY;

    /** 详情区简介滚动偏移（像素）与当前最大可滚动量。 */
    private int descScroll;
    private int maxDescScroll;

    /** 「整棵树已全部可见」提示的剩余 tick（拖动被 clamp 拦住时给一次解释）。 */
    private int noNeedHintTicks;

    public SkillTreeScreen(BloodOath job) {
        super(Component.translatable("isekai.screen.skill.title",
                job == null ? BloodOath.NONE.displayName() : job.displayName()));
        this.job = job == null ? BloodOath.NONE : job;
        this.selected = SkillNode.root(this.job);
    }

    @Override
    protected void init() {
        // 响应式尺寸：窄屏完全落在屏幕内，宽屏舒展到 480×230，不再写死 526 顶出屏幕。
        this.panelW = Math.min(this.width - 12, 480);
        this.panelH = Math.min(this.height - 10, 230);
        this.panelX = (this.width - this.panelW) / 2;
        this.panelY = (this.height - this.panelH) / 2;

        this.detailW = Math.min(144, Math.max(122, this.panelW / 3));
        this.detailX = this.panelW - this.detailW - 10;
        int viewLeft = 10;
        int viewTop = DETAIL_TOP;
        int viewRight = this.detailX - 8;
        int viewBottom = this.panelH - 12;
        this.detailH = viewBottom - viewTop;
        this.viewport.setViewBounds(viewLeft, viewTop, viewRight, viewBottom);

        // 内容规模交给视口：它据此算出「最多能拖多远」，并在内容装得下时把 pan 固定为 0。
        // 每次 init 都重设（切换职业、窗口尺寸变化都会重新 init），但保留玩家已经拖出的位置，
        // 因为 setContent 只做 clamp、不清零——拖到一半关掉详情再打开不该跳回左上角。
        int maxCol = 0;
        int maxRow = 0;
        for (SkillNode node : SkillNode.tree(this.job)) {
            maxCol = Math.max(maxCol, node.column());
            maxRow = Math.max(maxRow, node.row());
        }
        this.viewport.setContent(maxCol, maxRow);

        // 学了血魔流（血魔之怒）却还没学承伤流（无惧痛苦）时，初始就把视口滚到底。
        // 血魔流整排在 row 3（旧视口外），不滚的话玩家学完三个天赋回到这里，屏幕上只有承伤流，
        // 会以为「我学的天赋没了」。反过来学承伤流的人初始停在顶部，看到的是自己的分支。
        // 两个都没学（新玩家）时 pan 保持 0，看到的是最上面的根节点。
        if (ClientSkillTreeData.has(SkillNode.BLOOD_DEMON_WRATH)
                && !ClientSkillTreeData.has(SkillNode.UNBREAKABLE)) {
            this.viewport.panBy(0, this.viewport.minPanY());
        }

        int innerX = this.panelX + this.detailX + DETAIL_PADDING;
        int innerW = Math.max(1, this.detailW - DETAIL_PADDING * 2);
        int btnW = Math.max(1, (innerW - BUTTON_GAP) / 2);
        int actionY = this.actionButtonY();

        this.learnButton = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                innerX, actionY, btnW, BUTTON_H,
                Component.translatable("isekai.screen.skill.learn"),
                GuildUiTheme.Style.PRIMARY,
                this::onLearnPressed));

        this.forgetButton = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                innerX + btnW + BUTTON_GAP, actionY, btnW, BUTTON_H,
                Component.translatable("isekai.screen.skill.forget"),
                GuildUiTheme.Style.NORMAL,
                this::onForgetPressed));

        this.backButton = this.addRenderableWidget(new GuildUiTheme.GoldButton(
                innerX, this.backButtonY(), innerW, BUTTON_H,
                Component.translatable("isekai.screen.skill.back"),
                GuildUiTheme.Style.NORMAL,
                this::onBackPressed));

        this.refreshButtons();
    }

    /**
     * 每 tick 刷新按钮，并给遗忘确认倒计时。
     *
     * <p>⚠ 坑（0.2 踩过）：服务端的结果包回来时界面不会重新 init，
     * 只在 init 里算状态会让按钮一直停在旧状态。</p>
     */
    @Override
    public void tick() {
        super.tick();
        if (this.pendingForget != null) {
            this.pendingTicks--;
            if (this.pendingTicks <= 0) {
                this.pendingForget = null;
            }
        }
        if (this.noNeedHintTicks > 0) {
            this.noNeedHintTicks--;
        }
        this.refreshButtons();
    }

    private void refreshButtons() {
        if (this.learnButton == null || this.forgetButton == null) {
            return;
        }
        // 拖标题栏会移动面板：按钮是独立 widget，bounds 不会自己跟着走，这里统一同步
        this.syncWidgetPositions();
        if (this.selected == null) {
            this.learnButton.active = false;
            this.forgetButton.active = false;
            return;
        }
        SkillTreeRules.DisplayState state = this.displayOf(this.selected);
        this.learnButton.active = state == SkillTreeRules.DisplayState.LEARNABLE;
        this.forgetButton.active = state == SkillTreeRules.DisplayState.LEARNED;
        this.forgetButton.setMessage(this.pendingForget == this.selected
                ? Component.translatable("isekai.screen.skill.forget_confirm")
                : Component.translatable("isekai.screen.skill.forget"));
    }

    private void onLearnPressed() {
        if (this.selected == null) {
            return;
        }
        NetworkHandler.sendToServer(new RequestLearnSkillPacket(this.selected.id()));
        // 不关界面：等服务端的结果包回来，节点状态与点数会自己刷新
    }

    /**
     * 遗忘：第一次点只进入「确认」状态，第二次点才发请求。
     *
     * <p>为什么不做弹窗确认：级联遗忘一次可能退 3 点，误触代价高；但一个 Screen 里的二次确认
     * 用「按钮变字 + 详情提示 + 5 秒超时」就够了，不必再叠一层子界面。</p>
     */
    private void onForgetPressed() {
        if (this.selected == null) {
            return;
        }
        if (this.pendingForget == this.selected) {
            this.pendingForget = null;
            NetworkHandler.sendToServer(new RequestForgetSkillPacket(this.selected.id()));
            this.refreshButtons();
            return;
        }
        this.pendingForget = this.selected;
        this.pendingTicks = FORGET_CONFIRM_TICKS;
        this.refreshButtons();
    }

    private void onBackPressed() {
        this.minecraft.setScreen(new BloodOathScreen());
    }

    /**
     * 规则判定（客户端视角）：必须和服务器喂同一份输入——当前血誓 + 已学 + 技能点
     * + <b>已持有的 Boss 印记</b>（P3-2）。
     *
     * <p>印记是第五个参数：它来自 {@code SyncSkillTreePacket} 的随包下发，与服务端
     * {@code SkillTreeHandler#requestLearn} 读的是同一份数据。门禁没生效时这个集合被
     * {@code SkillUnlockRequirement.isUnlocked} 完全忽略，所以裸存档里界面不会出现「封印中」。</p>
     */
    private SkillTreeRules.Check checkOf(SkillNode node) {
        return SkillTreeRules.canLearn(node, ClientBerserkerData.getOath(),
                ClientSkillTreeData.learned(), ClientSkillTreeData.points(),
                ClientSkillTreeData.unlockedBossMarks());
    }

    private SkillTreeRules.DisplayState displayOf(SkillNode node) {
        return SkillTreeRules.displayState(this.checkOf(node), ClientSkillTreeData.has(node));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);

        // 深海蓝双层金框 + 四角宝石铆钉
        GuildUiTheme.frame(graphics, this.panelX, this.panelY, this.panelW, this.panelH);
        this.renderHeader(graphics);

        SkillNode[] nodes = SkillNode.tree(this.job);
        if (nodes.length == 0) {
            this.renderEmptyState(graphics);
        } else {
            this.renderTree(graphics, nodes, mouseX, mouseY);
            // 滚动条与提示画在树之后（否则会被节点盖住），且刻意放在 scissor 之外
            this.renderViewportChrome(graphics);
            this.renderDetail(graphics);
        }

        super.render(graphics, mouseX, mouseY, partialTick);

        // 悬浮框必须画在最后：super.render 会画三个按钮、renderViewportChrome 会画滚动条，
        // 早一步画都会被它们盖住——tooltip 的语义就是「最上层」。
        this.renderWeaponTooltip(graphics, mouseX, mouseY);
    }

    /** 顶部 24px 标题栏：职业图标 + 金色标题 + 右侧星辰青技能点，底部 1px 古金分隔线。 */
    private void renderHeader(GuiGraphics graphics) {
        int iconX = this.panelX + 8;
        int titleX = iconX;
        String jobIcon = this.job.iconPath();
        if (jobIcon != null && !jobIcon.isEmpty()) {
            ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, jobIcon);
            graphics.blit(icon, iconX, this.panelY + 4, 0.0F, 0.0F, 16, 16, 16, 16);
            titleX += 21;
        }

        String points = Component.translatable("isekai.screen.skill.points",
                ClientSkillTreeData.points()).getString();
        int pointsW = this.font.width(points);
        int pointsX = this.panelX + this.panelW - 10 - pointsW;

        String title = this.font.plainSubstrByWidth(this.title.getString(),
                Math.max(0, pointsX - titleX - 8));
        graphics.drawString(this.font, title, titleX, this.panelY + 8, GuildUiTheme.GOLD, false);
        graphics.drawString(this.font, points, pointsX, this.panelY + 8, GuildUiTheme.TEAL, false);

        GuildUiTheme.divider(graphics, this.panelX + 8, this.panelY + 23, this.panelW - 16);
    }

    /**
     * 流派根节点的「适配武器」悬浮框（P0-3）。
     *
     * <h2>为什么每帧实时判定，而不是选中节点时算一次</h2>
     * 这个提示回答的是「<b>现在</b>手里这套装备算不算适配」，玩家可能一边开着技能树一边换武器
     * （切副手、卸盾）。缓存会立刻过期，于是玩家看到「已适配」却放不出技能——比没有提示更糟。
     * {@code WeaponGate.allows} 的读取开销是「两次物品读取 + 一次反射缓存查询」，
     * 一帧一次完全可忽略。
     *
     * <h2>为什么用客户端宽松档（authoritative = false）</h2>
     * 与按键预判同一个口径：读不到武器类别时放行，由服务端最终判定。
     * 这里是纯展示，宁可显示「已适配」而服务端拒绝（有 actionbar 提示），
     * 也不要在装了 EF 时因为一次探测失败就把所有节点标红。
     *
     * <h2>为什么只有「改了战斗形态」的节点才提示</h2>
     * {@link WeaponRules#profileOf} 对中间节点返回 {@code NONE}（例如铁皮、暗影天性），
     * 这些节点不额外限制武器。给它们也弹「适配武器」会让玩家误以为「学铁皮要特定武器」。
     */
    private void renderWeaponTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        SkillNode hovered = this.hoveredNode(mouseX, mouseY);
        if (hovered == null) {
            return;
        }

        // P3-2：封印中的节点先给「差什么」（Boss 印记 / 职业秘典），再合并武器适配行。
        // 为什么不拆成两个 tooltip：renderTooltip 后画的一定盖住先画的，玩家永远只能看到其中一个。
        boolean sealed = this.displayOf(hovered) == SkillTreeRules.DisplayState.SEALED;
        SkillUnlockRequirement.Requirement gate = sealed ? SkillUnlockRequirement.of(hovered) : null;

        WeaponRules.WeaponProfile profile = WeaponRules.profileOf(hovered);
        boolean hasWeaponGate = profile != WeaponRules.WeaponProfile.NONE;
        if (gate == null && !hasWeaponGate) {
            return;
        }
        // minecraft 在 Screen 生命周期里通常非空，但 render 可能被别的模组在异常路径上调用，
        // 空判一次比 NPE 打黑整个界面便宜
        boolean matched = hasWeaponGate && this.minecraft != null && this.minecraft.player != null
                && WeaponGate.allows(this.minecraft.player, profile, false);

        List<Component> lines = new ArrayList<>(6);
        if (gate != null) {
            lines.add(Component.translatable("isekai.tooltip.boss_gate.title")
                    .withStyle(ChatFormatting.DARK_PURPLE));
            // 印记 id 与秘典 id 都列出来：两条路任选其一，只写一条会让玩家以为必须凑齐两个。
            lines.add(Component.translatable("isekai.tooltip.boss_gate.mark", gate.bossTag())
                    .withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("isekai.tooltip.boss_gate.codex", gate.codexId())
                    .withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("isekai.tooltip.boss_gate.hint")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        if (hasWeaponGate) {
            lines.add(Component.translatable("isekai.tooltip.weapon_gate.title")
                    .withStyle(ChatFormatting.GOLD));
            lines.add(Component.translatable(matched
                            ? "isekai.tooltip.weapon_gate.matched"
                            : "isekai.tooltip.weapon_gate.unmatched")
                    .withStyle(matched ? ChatFormatting.GREEN : ChatFormatting.RED));
            if (WeaponRules.isShieldForbidden(profile)) {
                lines.add(Component.translatable("isekai.tooltip.weapon_gate.no_shield")
                        .withStyle(ChatFormatting.GRAY));
            }
        }

        // 没有武器档（例如纯封印节点）时不挂图标组件：WeaponIconTooltipComponent 对 NONE 返回空图标表，
        // 传进去只会得到一个 0 宽的图标列。
        // ⚠ 这里仍然必须走带 Optional 的重载：1.20.1 的 GuiGraphics 没有
        //   renderTooltip(Font, List<Component>, int, int) 这个三参版本，只有
        //   renderTooltip(Font, List, Optional<TooltipComponent>, int, int) 与 Component 单行版。
        //   之前写成三参在宿主编译时直接报 "no suitable method found"。
        if (!hasWeaponGate) {
            graphics.renderTooltip(this.font, lines, Optional.empty(), mouseX, mouseY);
            return;
        }
        // ⚠ 泛型不变性：Optional<Data> 不能直接传给 Optional<TooltipComponent>，
        //   必须先落到 TooltipComponent 类型的局部变量上，让 Optional.of 推断出正确类型参数。
        TooltipComponent icons = WeaponIconTooltipComponent.of(profile, matched);
        graphics.renderTooltip(this.font, lines, Optional.of(icons), mouseX, mouseY);
    }

    /**
     * 鼠标下的技能节点（只在树视口内算）。
     *
     * <p>为什么要限视口：节点坐标是「面板 + 平移」算出来的，拖出去的那些节点在屏幕坐标上
     * 可能落在右边详情区或按钮上；不禁视口的话，鼠标划过详情区会莫名其妙弹出一个
     * 已经看不见的节点的武器提示。</p>
     */
    private SkillNode hoveredNode(int mouseX, int mouseY) {
        if (!this.viewport.contains(mouseX - this.panelX, mouseY - this.panelY)) {
            return null;
        }
        for (SkillNode node : SkillNode.tree(this.job)) {
            if (hitTest(this.nodeScreenX(node.column()), this.nodeScreenY(node.row()),
                    NODE_SIZE, NODE_SIZE, mouseX, mouseY)) {
                return node;
            }
        }
        return null;
    }

    /** 筹备中职业：只说明情况，不画任何可点的节点。 */
    private void renderEmptyState(GuiGraphics graphics) {
        int left = this.viewport.viewLeft();
        int right = Math.max(left + 1, this.viewport.viewRight());
        int top = this.viewport.viewTop();
        int bottom = Math.max(top + 1, this.viewport.viewBottom());
        int centerX = this.panelX + (left + right) / 2;
        int centerY = this.panelY + (top + bottom) / 2;
        graphics.drawCenteredString(this.font,
                Component.translatable("isekai.screen.skill.empty"),
                centerX, centerY - 12, GuildUiTheme.GOLD);
        graphics.drawCenteredString(this.font,
                Component.translatable("isekai.screen.skill.empty_hint"),
                centerX, centerY + 2, GuildUiTheme.MUTED);
    }

    private void renderTree(GuiGraphics graphics, SkillNode[] nodes, int mouseX, int mouseY) {
        int clipX0 = this.panelX + this.viewport.viewLeft();
        int clipY0 = this.panelY + this.viewport.viewTop();
        int clipX1 = this.panelX + this.viewport.viewRight();
        int clipY1 = this.panelY + this.viewport.viewBottom();
        int viewW = clipX1 - clipX0;
        int viewH = clipY1 - clipY0;
        if (viewW <= 0 || viewH <= 0) {
            return;
        }

        // 深邃凹陷底槽：拖动时变亮，给玩家「正在拖动星图」的即时反馈
        GuildUiTheme.slot(graphics, clipX0, clipY0, viewW, viewH, this.draggingTree);

        // 把树裁到视口里：拖出去的部分必须被切掉，否则会盖住右边的详情区与下面的按钮。
        // enableScissor 收的是 GUI 坐标（内部自己乘 scale），与 fill/blit 同一套口径。
        graphics.enableScissor(clipX0, clipY0, clipX1, clipY1);
        try {
            // 星图网格与星点最底层，连线其次，节点最后（节点盖住线头，像从节点边缘长出来）
            this.renderStarGrid(graphics, clipX0, clipY0, clipX1, clipY1);

            for (SkillNode node : nodes) {
                SkillNode parent = node.required();
                if (parent != null) {
                    this.drawPrerequisite(graphics, parent, node);
                }
                // 「二选一」前置（极限切割：死兆 或 灾兆群袭）也画一条线，
                // 否则玩家只看到一条从死兆出来的线，会以为另一条分支学不了。
                SkillNode alternate = node.alternateRequired();
                if (alternate != null) {
                    this.drawPrerequisite(graphics, alternate, node);
                }
            }

            for (SkillNode node : nodes) {
                this.renderNode(graphics, node, mouseX, mouseY);
            }
        } finally {
            // try/finally：中途抛异常时不留下一个没关的 scissor，否则整个界面后续绘制全被裁掉
            graphics.disableScissor();
        }
    }

    /**
     * 星图暗网格 + 少量微弱星点：都在 scissor 内、连线之前绘制。
     * 网格步长 30px，随 panX/panY 同步平移；星点也在内容坐标里跟着视口一起移动。
     */
    private void renderStarGrid(GuiGraphics graphics, int clipX0, int clipY0, int clipX1, int clipY1) {
        int startX = this.panelX + SkillTreeViewport.TREE_X
                + Math.floorMod(this.viewport.panX(), GRID_STEP) - GRID_STEP;
        for (int x = startX; x < clipX1; x += GRID_STEP) {
            graphics.fill(x, clipY0, x + 1, clipY1, GRID_COLOR);
        }
        int startY = this.panelY + SkillTreeViewport.ROW0_Y
                + Math.floorMod(this.viewport.panY(), GRID_STEP) - GRID_STEP;
        for (int y = startY; y < clipY1; y += GRID_STEP) {
            graphics.fill(clipX0, y, clipX1, y + 1, GRID_COLOR);
        }

        int viewW = clipX1 - clipX0;
        int viewH = clipY1 - clipY0;
        int contentW = this.viewport.contentRight() - this.viewport.viewLeft();
        int contentH = this.viewport.contentBottom() - this.viewport.viewTop();
        int starW = Math.max(1, Math.max(contentW, viewW + 120));
        int starH = Math.max(1, Math.max(contentH, viewH + 120));
        for (int i = 0; i < 24; i++) {
            int sx = this.panelX + this.viewport.viewLeft() - 60
                    + (int) ((long) (i * 67 + 13) % 97 * starW / 97)
                    + this.viewport.panX();
            int sy = this.panelY + this.viewport.viewTop() - 60
                    + (int) ((long) (i * 43 + 7) % 89 * starH / 89)
                    + this.viewport.panY();
            if (i % 6 == 0) {
                // 极少量十字星芒，其余只是 1px 微光点
                graphics.fill(sx - 1, sy, sx + 2, sy + 1, 0x4C82eadc);
                graphics.fill(sx, sy - 1, sx + 1, sy + 2, 0x4C82eadc);
                graphics.fill(sx, sy, sx + 1, sy + 1, 0x6682eadc);
            } else {
                graphics.fill(sx, sy, sx + 1, sy + 1, 0x3382eadc);
            }
        }
    }

    /** 一条前置连线的三种颜色：已学通（星辰青）/ 只学了前置（暖古金）/ 未解锁（深海蓝暗线）。 */
    private void drawPrerequisite(GuiGraphics graphics, SkillNode parent, SkillNode child) {
        boolean lit = ClientSkillTreeData.has(parent) && ClientSkillTreeData.has(child);
        boolean half = ClientSkillTreeData.has(parent);
        int color = lit ? 0xFF63e6c8 : (half ? 0xFFc89d54 : 0xFF2a3d55);
        this.drawLink(graphics, parent, child, color);
    }

    /** 双层星轨折线：先 4px 深色底影，再 2px 彩色核心，让连线浮在星图槽底之上。 */
    private void drawLink(GuiGraphics graphics, SkillNode parent, SkillNode child, int color) {
        int px = this.nodeScreenX(parent.column()) + NODE_SIZE / 2;
        int py = this.nodeScreenY(parent.row()) + NODE_SIZE / 2;
        int cx = this.nodeScreenX(child.column()) + NODE_SIZE / 2;
        int cy = this.nodeScreenY(child.row()) + NODE_SIZE / 2;
        int midX = (px + cx) / 2;
        int yMin = Math.min(py, cy);
        int yMax = Math.max(py, cy);

        // 4px 深色底影
        graphics.fill(px, py - 2, midX + 2, py + 2, 0xAA060c18);
        graphics.fill(midX - 2, yMin - 2, midX + 2, yMax + 2, 0xAA060c18);
        graphics.fill(midX - 2, cy - 2, cx + 2, cy + 2, 0xAA060c18);

        // 2px 彩色核心
        graphics.fill(px, py - 1, midX + 1, py + 1, color);
        graphics.fill(midX - 1, yMin, midX + 1, yMax + 1, color);
        graphics.fill(midX - 1, cy - 1, cx + 1, cy + 1, color);
    }

    private void renderNode(GuiGraphics graphics, SkillNode node, int mouseX, int mouseY) {
        int x = this.nodeScreenX(node.column());
        int y = this.nodeScreenY(node.row());
        SkillTreeRules.DisplayState state = this.displayOf(node);
        boolean hovered = hitTest(x, y, NODE_SIZE, NODE_SIZE, mouseX, mouseY);
        boolean isSelected = node == this.selected;

        int edge;
        int light;
        int dark;
        switch (state) {
            case LEARNED -> {
                edge = 0xFF5cd69a;
                light = hovered ? 0xFF2a6661 : 0xFF1c4a4b;
                dark = 0xFF0b2330;
            }
            case LEARNABLE -> {
                edge = GuildUiTheme.GOLD;
                light = hovered ? 0xFF2d577f : 0xFF1f4266;
                dark = 0xFF0d2036;
            }
            case LOCKED -> {
                edge = 0xFF334458;
                light = hovered ? 0xFF223244 : 0xFF182736;
                dark = 0xFF0a111b;
            }
            case NO_POINTS -> {
                edge = 0xFFc87a3b;
                light = hovered ? 0xFF3a3c46 : 0xFF2b3240;
                dark = 0xFF141a24;
            }
            case SEALED -> {
                edge = 0xFF8b5fbf;
                light = hovered ? 0xFF322a52 : 0xFF25203b;
                dark = 0xFF100c1d;
            }
            default -> {
                edge = GuildUiTheme.EDGE;
                light = 0xFF1a2d44;
                dark = GuildUiTheme.INK;
            }
        }
        GuildUiTheme.card(graphics, x, y, NODE_SIZE, NODE_SIZE, edge, light, dark);

        if (state == SkillTreeRules.DisplayState.LEARNED) {
            // 已学：顶部 1px 亮金高光条
            graphics.fill(x + 2, y + 2, x + NODE_SIZE - 2, y + 3, 0xFFFFF0B0);
        }

        if (isSelected) {
            // 当前选中：外侧 1px 亮青/亮金外框 + 一圈同色柔光，一眼锁定
            int glow = (state == SkillTreeRules.DisplayState.LOCKED
                    || state == SkillTreeRules.DisplayState.SEALED)
                    ? 0xFFFFF0B0 : GuildUiTheme.TEAL;
            drawBorder(graphics, x - 2, y - 2, NODE_SIZE + 4, NODE_SIZE + 4,
                    (glow & 0x00FFFFFF) | 0x66000000);
            drawBorder(graphics, x - 1, y - 1, NODE_SIZE + 2, NODE_SIZE + 2, glow);
        }

        ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, node.iconPath());
        // ⚠ 必须用 9 参 blit：7 参重载把 UV 基准写死成 256×256，32×32 图标只会画出左上 1/8
        // 图标靠上摆（y+2 而不是居中）：节点底部要留给名称，居中会让名称压住图标下沿
        graphics.blit(icon, x + ICON_INSET, y + 2, 0.0F, 0.0F,
                ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        if (state == SkillTreeRules.DisplayState.LOCKED) {
            // 未解锁（含互斥冲突）：压 55% 黑，但保持能看清是什么图标
            graphics.fill(x + ICON_INSET, y + 2,
                    x + ICON_INSET + ICON_SIZE, y + 2 + ICON_SIZE, 0x8C000000);
        } else if (state == SkillTreeRules.DisplayState.SEALED) {
            // 封印中（P3-2）：压 75% 黑，比 LOCKED 更暗一档，与「缺前置」一眼分开。
            graphics.fill(x + ICON_INSET, y + 2,
                    x + ICON_INSET + ICON_SIZE, y + 2 + ICON_SIZE, 0xBF000000);
            // 右上角的锁标。用字符而不是新贴图：本模组不为单个显示态再加一张 32×32 资源，
            // 而 "🔒" 走原版字体的回退字形，零资源成本。
            // ⚠ 位置压在图标右上角外面一点（x + NODE_SIZE - 11），不遮节点中部的图标主体。
            graphics.drawString(this.font, "🔒", x + NODE_SIZE - 11, y + 1, 0xFFFFE080, false);
        }

        int labelColor = switch (state) {
            case LEARNED -> 0xFFB9F5D6;
            case LEARNABLE -> GuildUiTheme.PAPER;
            case LOCKED -> GuildUiTheme.MUTED;
            case NO_POINTS -> 0xFFE4B481;
            case SEALED -> 0xFFD2B3EF;
        };
        String label = this.font.plainSubstrByWidth(node.displayName().getString(), NODE_SIZE - 4);
        graphics.drawCenteredString(this.font, label,
                x + NODE_SIZE / 2, y + NODE_SIZE - 10, labelColor);
    }

    /**
     * 右侧详情卡：全部由 {@link GuildUiTheme} 承托。
     *
     * <p>纵向从下往上排：返回按钮贴卡片底部，学习/遗忘在其上方一行，遗忘确认提示贴在
     * 学习/遗忘按钮上方，原因行在提示上方，简介再往上。简介行数按「原因行上沿」的可用空间
     * 动态截断（上限 {@link #DESC_MAX_LINES} 行），所以任何高度都不会压到原因行、
     * 确认提示或按钮。</p>
     */
    private void renderDetail(GuiGraphics graphics) {
        SkillNode node = this.selected;
        if (node == null) {
            return;
        }
        int rx = this.panelX + this.detailX;
        int ry = this.panelY + DETAIL_TOP;
        int innerX = rx + DETAIL_PADDING;
        int innerW = Math.max(1, this.detailW - DETAIL_PADDING * 2);
        GuildUiTheme.card(graphics, rx, ry, this.detailW, this.detailH,
                GuildUiTheme.EDGE, 0xff132236, GuildUiTheme.INK);

        SkillTreeRules.Check check = this.checkOf(node);
        SkillTreeRules.DisplayState state = this.displayOf(node);

        // 顶部：20×20 图标 + 金色节点名
        ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, node.iconPath());
        graphics.blit(icon, innerX, ry + 6, 0.0F, 0.0F, 20, 20, 20, 20);
        int nameX = innerX + 25;
        String name = this.font.plainSubstrByWidth(node.displayName().getString(),
                Math.max(0, rx + this.detailW - DETAIL_PADDING - nameX));
        graphics.drawString(this.font, name, nameX, ry + 7, GuildUiTheme.GOLD, false);

        // 第二行：状态小标签（左，绿/金/灰/琥珀/紫）+ 消耗点数（右，星辰青）
        String costText = Component.translatable("isekai.screen.skill.cost", node.cost()).getString();
        int costW = this.font.width(costText);
        int costX = rx + this.detailW - DETAIL_PADDING - costW;
        int tagY = ry + 28;
        int stateColor = this.stateTextColor(state);
        int tagMaxW = Math.max(20, innerW - costW - 6);
        String stateText = this.font.plainSubstrByWidth(this.stateLabel(state).getString(),
                Math.max(0, tagMaxW - 8));
        int tagW = Math.max(8, Math.min(tagMaxW, this.font.width(stateText) + 8));
        GuildUiTheme.card(graphics, innerX, tagY, tagW, 14, stateColor, 0xff182d45, GuildUiTheme.INK);
        graphics.drawString(this.font, stateText, innerX + 4, tagY + 3, stateColor, false);
        graphics.drawString(this.font, costText, costX, tagY + 3, GuildUiTheme.TEAL, false);

        GuildUiTheme.divider(graphics, innerX, ry + 46, innerW);

        int actionY = this.actionButtonY();
        int descTop = ry + 52;

        // 遗忘二次确认提示：最多两行，贴在底部按钮上方（不与按钮重叠）
        boolean pending = this.pendingForget == node;
        List<FormattedCharSequence> hintLines = List.of();
        if (pending) {
            SkillTreeRules.ForgetPlan plan =
                    SkillTreeRules.forgetPlan(node, ClientSkillTreeData.learned());
            Component hint = Component.translatable("isekai.screen.skill.forget_confirm_hint",
                    plan.nodes().size(), plan.refund());
            hintLines = this.font.split(hint, innerW);
        }
        int hintCount = Math.min(2, hintLines.size());
        int hintH = hintCount * HINT_LINE_H;
        int hintTop = actionY - 5 - hintH;
        for (int i = 0; i < hintCount; i++) {
            graphics.drawString(this.font, hintLines.get(i), innerX,
                    hintTop + i * HINT_LINE_H, 0xFFE6BC72, false);
        }

        // 解锁 / 互斥原因行：单行，超宽由 GuildUiTheme.line 省略，绝不溢出详情卡
        Component reason = this.reasonLine(node, check);
        int reasonY = hintTop - 11;
        if (reason != null) {
            GuildUiTheme.line(graphics, reason.getString(), innerX, reasonY, innerW, 0xFFE3A77C);
        }

        // 技能简介：占满详情卡可用高度（不再硬截断 5 行），超出时支持滚轮滚动并绘制迷你滚动条
        int descLimit = hintTop - (reason != null ? 13 : 2);
        int descHeight = Math.max(0, descLimit - descTop);
        if (descHeight > 0) {
            List<FormattedCharSequence> lines = this.font.split(node.description(), innerW - 4);
            int totalH = lines.size() * DESC_LINE_H;
            this.maxDescScroll = Math.max(0, totalH - descHeight);
            this.descScroll = Math.max(0, Math.min(this.descScroll, this.maxDescScroll));
            graphics.enableScissor(innerX, descTop, innerX + innerW, descLimit);
            try {
                for (int i = 0; i < lines.size(); i++) {
                    int lineY = descTop + i * DESC_LINE_H - this.descScroll;
                    if (lineY + DESC_LINE_H < descTop || lineY > descLimit) {
                        continue;
                    }
                    graphics.drawString(this.font, lines.get(i), innerX,
                            lineY, GuildUiTheme.PAPER, false);
                }
            } finally {
                graphics.disableScissor();
            }
            if (this.maxDescScroll > 0) {
                int barX = innerX + innerW - 2;
                int thumbH = Math.max(10, descHeight * descHeight / Math.max(1, totalH));
                int thumbY = descTop + (descHeight - thumbH) * this.descScroll / this.maxDescScroll;
                graphics.fill(barX, descTop, barX + 2, descLimit, 0x661a2a3e);
                graphics.fill(barX, thumbY, barX + 2, thumbY + thumbH, GuildUiTheme.GOLD);
            }
        } else {
            this.maxDescScroll = 0;
            this.descScroll = 0;
        }
    }

    private Component stateLabel(SkillTreeRules.DisplayState state) {
        return Component.translatable(switch (state) {
            case LEARNED -> "isekai.screen.skill.state.learned";
            case LEARNABLE -> "isekai.screen.skill.state.available";
            case LOCKED -> "isekai.screen.skill.state.locked";
            case NO_POINTS -> "isekai.screen.skill.state.no_points";
            case SEALED -> "isekai.screen.skill.state.sealed";
        });
    }

    private int stateTextColor(SkillTreeRules.DisplayState state) {
        return switch (state) {
            case LEARNED -> GuildUiTheme.GREEN;
            case LEARNABLE -> GuildUiTheme.GOLD;
            case LOCKED -> GuildUiTheme.MUTED;
            case NO_POINTS -> 0xFFE0A060;
            case SEALED -> 0xFFC79BE8;
        };
    }

    /** 当前为什么学不了（能学时返回 null）。互斥与缺前置虽然同态，说明行仍写清原因。 */
    private Component reasonLine(SkillNode node, SkillTreeRules.Check check) {
        if (check == null || check.ok()) {
            return null;
        }
        SkillNode other = check.other();
        return switch (check.failure()) {
            case WRONG_JOB -> Component.translatable("isekai.screen.skill.need_oath",
                    this.job.displayName());
            case MISSING_PREREQUISITE -> other == null
                    ? Component.translatable("isekai.screen.skill.state.locked")
                    : Component.translatable("isekai.screen.skill.requirement", other.displayName());
            case EXCLUSIVE_CONFLICT -> Component.translatable("isekai.screen.skill.exclusive_hint",
                    other == null ? Component.empty() : other.displayName());
            case NOT_ENOUGH_POINTS -> Component.translatable("isekai.screen.skill.need_points");
            // 封印中：说明行必须写清「差的是 Boss 进度 / 秘典」，否则玩家会以为界面卡了。
            // 具体的 Boss 名与秘典 id 在悬浮框里给（见 renderWeaponTooltip 的 gate 分支）。
            case BOSS_GATE_LOCKED -> Component.translatable("isekai.screen.skill.boss_locked");
            default -> null;
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            // ① 标题栏：拖动整个面板（极端超小屏兜底）。标题栏没有按钮，不会和学习/遗忘/返回抢点击。
            if (this.inTitleBar(mouseX, mouseY)) {
                this.pressingPanel = true;
                this.draggingPanel = false;
                this.pressMouseX = mouseX;
                this.pressMouseY = mouseY;
                this.pressPanelX = this.panelX;
                this.pressPanelY = this.panelY;
                return true;
            }
            // ② 树视口：拖动树内容（内容超出视口时才真正会动）。
            if (this.viewport.contains(mouseX - this.panelX, mouseY - this.panelY)) {
                // 先只记录按下点：到底是「点击选节点」还是「拖动树」，要到松开时才判定。
                // 这里返回 true 把事件吞掉，否则原版 Screen 会继续把它派发下去。
                this.pressingTree = true;
                this.draggingTree = false;
                this.pressMouseX = mouseX;
                this.pressMouseY = mouseY;
                this.pressPanX = this.viewport.panX();
                this.pressPanY = this.viewport.panY();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (button == 0 && this.pressingPanel) {
            int totalX = (int) Math.round(mouseX - this.pressMouseX);
            int totalY = (int) Math.round(mouseY - this.pressMouseY);
            if (!this.draggingPanel && Math.abs(totalX) + Math.abs(totalY) >= DRAG_THRESHOLD) {
                this.draggingPanel = true;
            }
            if (this.draggingPanel) {
                this.movePanelTo(this.pressPanelX + totalX, this.pressPanelY + totalY);
            }
            return true;
        }
        if (this.pressingTree && button == 0) {
            int dx = (int) Math.round(mouseX - this.pressMouseX);
            int dy = (int) Math.round(mouseY - this.pressMouseY);
            if (!this.draggingTree && Math.abs(dx) + Math.abs(dy) >= DRAG_THRESHOLD) {
                this.draggingTree = true;
            }
            if (this.draggingTree) {
                // 用「按下时的 pan + 总位移」，不是逐帧累加：累加会把每帧取整误差越滚越大
                boolean moved = this.viewport.setPanFrom(this.pressPanX, this.pressPanY, dx, dy);
                // 树装得下时拖动会被 clamp 挡住：给一次「整棵树已全部可见」的说明，
                // 否则玩家会以为拖动坏了（这正是 0.5.28 之前收到的反馈）。
                if (!moved && !this.viewport.overflows()) {
                    this.noNeedHintTicks = NO_NEED_HINT_TICKS;
                }
            }
            // 未越过阈值也返回 true：手还按着，不该把拖动漏给别的组件
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && this.pressingPanel) {
            this.pressingPanel = false;
            this.draggingPanel = false;
            return true;
        }
        if (this.pressingTree && button == 0) {
            boolean wasDrag = this.draggingTree;
            this.pressingTree = false;
            this.draggingTree = false;
            if (!wasDrag) {
                // 没拖过 → 当成一次点击。拖动结束后不能选节点，否则「拖到某处松手」会误选节点
                this.selectAt(mouseX, mouseY);
            }
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** 视口内滚轮平移：默认纵向，按住 Shift 横向；右侧详情区内滚轮滚动技能简介。 */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (hitTest(this.panelX + this.detailX, this.panelY + DETAIL_TOP,
                this.detailW, this.detailH, mouseX, mouseY) && this.maxDescScroll > 0) {
            int step = (int) Math.round(-delta * DESC_LINE_H * 2);
            this.descScroll = Math.max(0, Math.min(this.maxDescScroll, this.descScroll + step));
            return true;
        }
        if (this.viewport.contains(mouseX - this.panelX, mouseY - this.panelY)) {
            int step = (int) Math.round(delta * SCROLL_STEP);
            if (Screen.hasShiftDown()) {
                this.viewport.panBy(step, 0);
            } else {
                this.viewport.panBy(0, step);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    /**
     * Home 复位 + 方向键微调。
     *
     * <p>方向键是给「滚轮被键位占用 / 触控板」的兜底；只认这四个键与 Home，
     * 其余按键原样交回父类，避免吞掉 E / ESC 关界面。</p>
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        switch (keyCode) {
            case GLFW.GLFW_KEY_HOME -> {
                this.viewport.reset();
                return true;
            }
            case GLFW.GLFW_KEY_LEFT -> {
                this.viewport.panBy(KEY_PAN_STEP, 0);
                return true;
            }
            case GLFW.GLFW_KEY_RIGHT -> {
                this.viewport.panBy(-KEY_PAN_STEP, 0);
                return true;
            }
            case GLFW.GLFW_KEY_UP -> {
                this.viewport.panBy(0, KEY_PAN_STEP);
                return true;
            }
            case GLFW.GLFW_KEY_DOWN -> {
                this.viewport.panBy(0, -KEY_PAN_STEP);
                return true;
            }
            default -> {
                return super.keyPressed(keyCode, scanCode, modifiers);
            }
        }
    }

    /** 点击选节点：只有「按下后没拖动就松开」才会走到这里。 */
    private void selectAt(double mouseX, double mouseY) {
        for (SkillNode node : SkillNode.tree(this.job)) {
            int x = this.nodeScreenX(node.column());
            int y = this.nodeScreenY(node.row());
            if (hitTest(x, y, NODE_SIZE, NODE_SIZE, mouseX, mouseY)) {
                if (this.selected != node) {
                    // 换节点就取消待确认的遗忘并重置简介滚动
                    this.pendingForget = null;
                    this.descScroll = 0;
                }
                this.selected = node;
                this.refreshButtons();
                return;
            }
        }
    }

    /** 鼠标是否在标题栏（面板顶部 24px，这一带没有任何按钮）。 */
    private boolean inTitleBar(double mouseX, double mouseY) {
        return mouseX >= this.panelX && mouseX < this.panelX + this.panelW
                && mouseY >= this.panelY && mouseY < this.panelY + 24;
    }

    /**
     * 移动整个面板并同步三个按钮。
     *
     * <p>clamp 保证至少 {@link #PANEL_MIN_VISIBLE} 像素横竖都留在屏幕内——
     * 极端超小屏下面板仍可能大于视口，但拖丢了就再也抓不回来了。</p>
     */
    private void movePanelTo(int x, int y) {
        int minX = PANEL_MIN_VISIBLE - this.panelW;
        int maxX = this.width - PANEL_MIN_VISIBLE;
        int minY = -(this.panelH - 40);
        int maxY = this.height - 40;
        this.panelX = Math.max(minX, Math.min(maxX, x));
        this.panelY = Math.max(minY, Math.min(maxY, y));
        this.syncWidgetPositions();
    }

    /** 按钮是独立 widget（有自己的 bounds），面板移动后必须手动跟过去。 */
    private void syncWidgetPositions() {
        int innerX = this.panelX + this.detailX + DETAIL_PADDING;
        int innerW = Math.max(1, this.detailW - DETAIL_PADDING * 2);
        int btnW = Math.max(1, (innerW - BUTTON_GAP) / 2);
        int actionY = this.actionButtonY();
        if (this.learnButton != null) {
            this.learnButton.setX(innerX);
            this.learnButton.setY(actionY);
        }
        if (this.forgetButton != null) {
            this.forgetButton.setX(innerX + btnW + BUTTON_GAP);
            this.forgetButton.setY(actionY);
        }
        if (this.backButton != null) {
            this.backButton.setX(innerX);
            this.backButton.setY(this.backButtonY());
        }
    }

    /** 详情区学习/遗忘按钮的屏幕 Y（返回按钮上方一行）。 */
    private int actionButtonY() {
        return this.panelY + DETAIL_TOP + this.detailH - 46;
    }

    /** 返回职业列表按钮的屏幕 Y（贴详情卡底部、留 6px 内边距）。 */
    private int backButtonY() {
        return this.panelY + DETAIL_TOP + this.detailH - 24;
    }

    /**
     * 视口滚动条（内容溢出时）与顶部柔和提示。
     *
     * <ul>
     *   <li>内容溢出 → 底边/右边 2px 古金滚动指示条 +「拖动查看 · 滚轮平移 · Home 复位」；</li>
     *   <li>装得下但玩家刚拖过 → 「整棵树已全部可见」，告诉他不是拖动坏了。</li>
     * </ul>
     */
    private void renderViewportChrome(GuiGraphics graphics) {
        if (this.viewport.viewRight() <= this.viewport.viewLeft()
                || this.viewport.viewBottom() <= this.viewport.viewTop()) {
            return;
        }
        int x0 = this.panelX + this.viewport.viewLeft();
        int y0 = this.panelY + this.viewport.viewTop();
        int x1 = this.panelX + this.viewport.viewRight();
        int y1 = this.panelY + this.viewport.viewBottom();
        if (this.viewport.overflows()) {
            this.renderScrollbars(graphics, x0, y0, x1, y1);
            this.drawViewportHint(graphics,
                    Component.translatable("isekai.screen.skill.drag_hint"), x0, x1, y0);
        } else if (this.noNeedHintTicks > 0) {
            // 只在玩家尝试拖动后的 2 秒内出现，平时不占屏幕
            this.drawViewportHint(graphics,
                    Component.translatable("isekai.screen.skill.drag_no_need"), x0, x1, y0);
        }
    }

    /** 顶角柔和提示：右上对齐，超宽自动截断，不压出视口。 */
    private void drawViewportHint(GuiGraphics graphics, Component hint, int x0, int x1, int y0) {
        int maxWidth = Math.max(0, x1 - x0 - 8);
        String text = this.font.plainSubstrByWidth(hint.getString(), maxWidth);
        graphics.drawString(this.font, text, x1 - this.font.width(text) - 4, y0 + 1,
                GuildUiTheme.MUTED, false);
    }

    /** 在视口底边/右边画 2px 古金滚动指示条：长度与位置表达当前可见区域在整棵树中的位置。 */
    private void renderScrollbars(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        boolean overflowX = this.viewport.overflowsX();
        boolean overflowY = this.viewport.overflowsY();

        if (overflowX) {
            int trackX0 = x0 + 4;
            int trackX1 = x1 - (overflowY ? 6 : 4);
            int trackLen = trackX1 - trackX0;
            if (trackLen > 0) {
                int y = y1 - 5;
                graphics.fill(trackX0, y, trackX1, y + 2, 0x6632445a);
                int viewW = this.viewport.viewRight() - this.viewport.viewLeft();
                int contentW = Math.max(1, this.viewport.contentRight() - this.viewport.viewLeft());
                int thumb = Math.min(trackLen, Math.max(14,
                        (int) ((long) trackLen * viewW / contentW)));
                int minPan = this.viewport.minPanX();
                int pos = minPan < 0
                        ? (int) Math.round((double) (trackLen - thumb)
                        * this.viewport.panX() / minPan)
                        : 0;
                pos = Math.max(0, Math.min(trackLen - thumb, pos));
                graphics.fill(trackX0 + pos, y, trackX0 + pos + thumb, y + 2, GuildUiTheme.GOLD);
                graphics.fill(trackX0 + pos, y, trackX0 + pos + thumb, y + 1, GuildUiTheme.PAPER);
            }
        }

        if (overflowY) {
            int trackY0 = y0 + 4;
            int trackY1 = y1 - (overflowX ? 6 : 4);
            int trackLen = trackY1 - trackY0;
            if (trackLen > 0) {
                int x = x1 - 5;
                graphics.fill(x, trackY0, x + 2, trackY1, 0x6632445a);
                int viewH = this.viewport.viewBottom() - this.viewport.viewTop();
                int contentH = Math.max(1, this.viewport.contentBottom() - this.viewport.viewTop());
                int thumb = Math.min(trackLen, Math.max(14,
                        (int) ((long) trackLen * viewH / contentH)));
                int minPan = this.viewport.minPanY();
                int pos = minPan < 0
                        ? (int) Math.round((double) (trackLen - thumb)
                        * this.viewport.panY() / minPan)
                        : 0;
                pos = Math.max(0, Math.min(trackLen - thumb, pos));
                graphics.fill(x, trackY0 + pos, x + 2, trackY0 + pos + thumb, GuildUiTheme.GOLD);
                graphics.fill(x, trackY0 + pos, x + 1, trackY0 + pos + thumb, GuildUiTheme.PAPER);
            }
        }
    }

    /** 节点左上角的屏幕坐标（面板偏移 + 视口平移）。 */
    private int nodeScreenX(int column) {
        return this.panelX + this.viewport.nodeX(column);
    }

    private int nodeScreenY(int row) {
        return this.panelY + this.viewport.nodeY(row);
    }

    private static boolean hitTest(int x, int y, int w, int h, double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    private static void drawBorder(GuiGraphics graphics, int x, int y, int w, int h, int color) {
        graphics.fill(x, y, x + w, y + 1, color);
        graphics.fill(x, y + h - 1, x + w, y + h, color);
        graphics.fill(x, y, x + 1, y + h, color);
        graphics.fill(x + w - 1, y, x + w, y + h, color);
    }

    /** 树不是一个「暂停界面」：开着它的时候世界继续跑（和职业列表一致）。 */
    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
