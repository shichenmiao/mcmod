package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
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
 * 职业技能树界面：左边一棵树，右边节点详情 + 学习/遗忘按钮，底部可以回到职业列表。
 *
 * <h2>布局（相对面板左上角）</h2>
 * <pre>
 * x=20                      x=98                      x=176          x=248
 * y=36   [根 0,1]──────────[分支 A 1,0]────────────[终端 A 2,0]     名称/状态/消耗/简介
 * y=96                          │                        │            原因行
 * y=156                     [分支 B 1,2]────────────[终端 B 2,2]     [学习] [遗忘] (y=150)
 *                                                                     [返回职业列表] (y=176)
 * </pre>
 * 树的连线由 {@code requiredId} 决定，节点的位置由 {@code column/row} 决定——
 * 加节点只改数据，不用动这个类。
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
 * 树区是一个固定大小的<b>视口</b>（{@link SkillTreeViewport} 定义边界），节点通过
 * {@code panX/panY} 平移，绘制时用 {@code enableScissor} 裁到视口内。
 * <ul>
 *   <li>拖动：在视口内按下并移动 ≥ {@link #DRAG_THRESHOLD} 像素 → 平移；没超过阈值就当点击选节点，
 *       所以「点一下」和「拖一下」不会互相吃掉。</li>
 *   <li>滚轮：视口内滚轮纵向平移，按住 Shift 横向。</li>
 *   <li>Home：复位到初始位置；方向键微调。</li>
 *   <li>只有内容真的超出视口时才在右下角显示提示（小树不提示，免得玩家以为能拖却没反应）。</li>
 * </ul>
 * 平移范围由 {@code SkillTreeViewport} 夹死：拖到头时内容边缘刚好贴住视口边缘，
 * <b>不会把树拖出屏幕</b>。pan=0 时坐标与旧版固定布局逐像素一致，所以这次改动不会移动任何现有节点。
 *
 * <p>为什么坐标计算不放这里：本工程路径含中文跑不了 Gradle test worker，断言只能挂在
 * {@code gradlew selfCheck} 的纯 Java main 上；把整数运算抽到 {@link SkillTreeViewport}
 * 才能被 {@code SkillTreeViewportChecks} 覆盖（拖动的边界 bug 肉眼极难发现）。</p>
 */
public class SkillTreeScreen extends Screen {

    private static final int PANEL_WIDTH = 526;
    private static final int PANEL_HEIGHT = 228;

    private static final int NODE_SIZE = SkillTreeViewport.NODE_SIZE;
    private static final int ICON_SIZE = 32;
    private static final int ICON_INSET = (NODE_SIZE - ICON_SIZE) / 2;

    private static final int DETAIL_X = 372;
    private static final int DETAIL_WIDTH = 120;

    private static final int BUTTON_Y = 150;
    private static final int BUTTON_W = 58;
    private static final int BUTTON_H = 20;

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

    private final BloodOath job;

    private int panelX;
    private int panelY;
    private Button learnButton;
    private Button forgetButton;
    private Button backButton;

    private SkillNode selected;

    /** 正在等待二次确认的节点；null = 没有待确认的遗忘。 */
    private SkillNode pendingForget;
    private int pendingTicks;

    /** 树视口的平移与裁剪（纯数学，见 {@link SkillTreeViewport}）。 */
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
     * 拖标题栏移动<b>整个面板</b>。
     *
     * <p>为什么需要它：面板固定 526×228，而默认窗口 GUI 只有 427×240（854×480 / 缩放 2），
     * 面板左右各被裁掉约 49px —— 左边「无惧痛苦」少一半、右边说明文字被切。
     * 这跟「树里节点多」是两回事：树视口拖动解决后者，这里解决前者。</p>
     *
     * <p>拖动区只取<b>标题栏</b>（面板顶部 20px）：那一带没有任何按钮，
     * 不会和「学习 / 遗忘 / 返回」抢点击；树视口从 y=26 开始，也不重叠。</p>
     */
    private boolean pressingPanel;
    private boolean draggingPanel;
    private int pressPanelX;
    private int pressPanelY;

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
        this.panelX = (this.width - PANEL_WIDTH) / 2;
        this.panelY = (this.height - PANEL_HEIGHT) / 2;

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
        // 血魔流整排在 row 3（视口外），不滚的话玩家学完三个天赋回到这里，屏幕上只有承伤流，
        // 会以为「我学的天赋没了」。反过来学承伤流的人初始停在顶部，看到的是自己的分支。
        // 两个都没学（新玩家）时 pan 保持 0，看到的是最上面的根节点。
        if (ClientSkillTreeData.has(SkillNode.BLOOD_DEMON_WRATH)
                && !ClientSkillTreeData.has(SkillNode.UNBREAKABLE)) {
            this.viewport.panBy(0, this.viewport.minPanY());
        }

        this.learnButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.skill.learn"),
                        button -> this.onLearnPressed())
                .bounds(this.panelX + DETAIL_X, this.panelY + BUTTON_Y, BUTTON_W, BUTTON_H)
                .build());

        this.forgetButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.skill.forget"),
                        button -> this.onForgetPressed())
                .bounds(this.panelX + DETAIL_X + BUTTON_W + 4, this.panelY + BUTTON_Y,
                        BUTTON_W, BUTTON_H)
                .build());

        this.backButton = this.addRenderableWidget(Button.builder(
                        Component.translatable("isekai.screen.skill.back"),
                        button -> this.onBackPressed())
                .bounds(this.panelX + DETAIL_X, this.panelY + 176, DETAIL_WIDTH, 20)
                .build());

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

        graphics.fill(this.panelX - 1, this.panelY - 1,
                this.panelX + PANEL_WIDTH + 1, this.panelY + PANEL_HEIGHT + 1, 0xFF3A2A2A);
        graphics.fill(this.panelX, this.panelY,
                this.panelX + PANEL_WIDTH, this.panelY + PANEL_HEIGHT, 0xF0181010);

        graphics.drawCenteredString(this.font, this.title,
                this.panelX + 10 + (PANEL_WIDTH - 20) / 2, this.panelY + 8, 0xFFE0C0C0);

        String points = Component.translatable("isekai.screen.skill.points",
                ClientSkillTreeData.points()).getString();
        // 左上角而不是右上角：右上角会被原版的「移动教程」浮层盖住（实测在 GUI 缩放 2 时正好压住）
        graphics.drawString(this.font, points, this.panelX + 12, this.panelY + 8, 0xFFC8A0A0, false);

        SkillNode[] nodes = SkillNode.tree(this.job);
        if (nodes.length == 0) {
            this.renderEmptyState(graphics);
        } else {
            this.renderTree(graphics, nodes, mouseX, mouseY);
            // 边框与「可拖动」提示必须画在树之后（否则会被节点盖住），且刻意放在 scissor 之外
            this.renderViewportChrome(graphics);
            this.renderDetail(graphics);
        }

        super.render(graphics, mouseX, mouseY, partialTick);

        // 悬浮框必须画在最后：super.render 会画三个按钮、renderViewportChrome 会画视口边框，
        // 早一步画都会被它们盖住——tooltip 的语义就是「最上层」。
        this.renderWeaponTooltip(graphics, mouseX, mouseY);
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
        int centerX = this.panelX + PANEL_WIDTH / 2;
        graphics.drawCenteredString(this.font,
                Component.translatable("isekai.screen.skill.empty"),
                centerX, this.panelY + 92, 0xFFD8B070);
        graphics.drawCenteredString(this.font,
                Component.translatable("isekai.screen.skill.empty_hint"),
                centerX, this.panelY + 108, 0xFF9C9C9C);
    }

    private void renderTree(GuiGraphics graphics, SkillNode[] nodes, int mouseX, int mouseY) {
        // 把树裁到视口里：拖出去的部分必须被切掉，否则会盖住右边的详情区与下面的按钮。
        // enableScissor 收的是 GUI 坐标（内部自己乘 scale），与 fill/blit 同一套口径。
        int clipX0 = this.panelX + SkillTreeViewport.VIEW_LEFT;
        int clipY0 = this.panelY + SkillTreeViewport.VIEW_TOP;
        int clipX1 = this.panelX + SkillTreeViewport.VIEW_RIGHT;
        int clipY1 = this.panelY + SkillTreeViewport.VIEW_BOTTOM;
        graphics.enableScissor(clipX0, clipY0, clipX1, clipY1);
        try {
            // 先画连线再画节点，节点会盖住线头，看起来是从节点边缘长出来的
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

    /** 一条前置连线的三种颜色：已学通（绿）/ 只学了前置（棕）/ 都没学（暗）。 */
    private void drawPrerequisite(GuiGraphics graphics, SkillNode parent, SkillNode child) {
        boolean lit = ClientSkillTreeData.has(parent) && ClientSkillTreeData.has(child);
        boolean half = ClientSkillTreeData.has(parent);
        int color = lit ? 0xFF3FA34D : (half ? 0xFF7A6A3A : 0xFF3A3034);
        this.drawLink(graphics, parent, child, color);
    }

    private void drawLink(GuiGraphics graphics, SkillNode parent, SkillNode child, int color) {
        int px = this.nodeScreenX(parent.column()) + NODE_SIZE / 2;
        int py = this.nodeScreenY(parent.row()) + NODE_SIZE / 2;
        int cx = this.nodeScreenX(child.column()) + NODE_SIZE / 2;
        int cy = this.nodeScreenY(child.row()) + NODE_SIZE / 2;
        int midX = (px + cx) / 2;

        graphics.fill(px, py - 1, midX, py + 1, color);
        graphics.fill(midX - 1, Math.min(py, cy), midX + 1, Math.max(py, cy), color);
        graphics.fill(midX, cy - 1, cx + 1, cy + 1, color);
    }

    private void renderNode(GuiGraphics graphics, SkillNode node, int mouseX, int mouseY) {
        int x = this.nodeScreenX(node.column());
        int y = this.nodeScreenY(node.row());
        SkillTreeRules.DisplayState state = this.displayOf(node);
        boolean learned = state == SkillTreeRules.DisplayState.LEARNED;
        boolean hovered = hitTest(x, y, NODE_SIZE, NODE_SIZE, mouseX, mouseY);
        boolean isSelected = node == this.selected;

        int fillColor = isSelected ? 0xFF2C1A1C : (hovered ? 0xFF241618 : 0xFF1A1012);
        graphics.fill(x, y, x + NODE_SIZE, y + NODE_SIZE, fillColor);
        drawBorder(graphics, x, y, NODE_SIZE, NODE_SIZE, stateColor(state, isSelected));

        ResourceLocation icon = new ResourceLocation(IsekaiLife.MOD_ID, node.iconPath());
        // ⚠ 必须用 9 参 blit：7 参重载把 UV 基准写死成 256×256，32×32 图标只会画出左上 1/8
        // 图标靠上摆（y+2 而不是居中）：节点底部要留给名称，居中会让名称压住图标下沿
        graphics.blit(icon, x + ICON_INSET, y + 2, 0.0F, 0.0F,
                ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        if (state == SkillTreeRules.DisplayState.LOCKED) {
            // 未解锁（含互斥冲突）：压暗，但保持能看清是什么图标
            graphics.fill(x + ICON_INSET, y + 2,
                    x + ICON_INSET + ICON_SIZE, y + 2 + ICON_SIZE, 0x99000000);
        } else if (state == SkillTreeRules.DisplayState.SEALED) {
            // 封印中（P3-2）：比 LOCKED 再暗一档（0xCC 对 0x99）。
            // 两档必须能一眼分开：LOCKED 的下一步是「回去点前置」，SEALED 是「去打 Boss / 找秘典」，
            // 混成同一种灰会让玩家在树里反复找根本不存在的可点前置。
            graphics.fill(x + ICON_INSET, y + 2,
                    x + ICON_INSET + ICON_SIZE, y + 2 + ICON_SIZE, 0xCC000000);
            // 右上角的锁标。用字符而不是新贴图：本模组不为单个显示态再加一张 32×32 资源，
            // 而 "🔒" 走原版字体的回退字形，零资源成本。
            // ⚠ 位置压在图标右上角外面一点（x + NODE_SIZE - 11），不遮节点中部的图标主体。
            graphics.drawString(this.font, "🔒", x + NODE_SIZE - 11, y + 1, 0xFFFFE080, false);
        }

        graphics.drawCenteredString(this.font, node.displayName(),
                x + NODE_SIZE / 2, y + NODE_SIZE - 9,
                learned ? 0xFF8CE89A : 0xFFD8C8C8);
    }

    /** 颜色只按 5 个显示态走：互斥与缺前置同色，红框已经取消；封印中单独一档紫色。 */
    private int stateColor(SkillTreeRules.DisplayState state, boolean selected) {
        return switch (state) {
            case LEARNED -> selected ? 0xFFE0B060 : 0xFF3FA34D;
            case LEARNABLE -> selected ? 0xFFE0B060 : 0xFFB08A40;
            case LOCKED -> 0xFF4A4046;
            case NO_POINTS -> 0xFFB0602A;
            // 封印中：紫灰。不用红色——红色在本界面是「出错了」的语义，封印是进度状态不是错误
            case SEALED -> 0xFF5C3E6E;
        };
    }

    private void renderDetail(GuiGraphics graphics) {
        int x = this.panelX + DETAIL_X;
        int y = this.panelY + 36;

        if (this.selected == null) {
            return;
        }
        SkillNode node = this.selected;
        SkillTreeRules.Check check = this.checkOf(node);
        SkillTreeRules.DisplayState state = this.displayOf(node);

        graphics.drawString(this.font, node.displayName(), x, y, 0xFFE8D8D8, false);
        graphics.drawString(this.font, this.stateLabel(state), x, y + 12,
                this.stateTextColor(state), false);
        graphics.drawString(this.font,
                Component.translatable("isekai.screen.skill.cost", node.cost()),
                x, y + 24, 0xFFA89A8A, false);

        // 简介最多 5 行：y+40 起，每行 11，落到 y+95；原因行在 y+106
        List<FormattedCharSequence> lines = this.font.split(node.description(), DETAIL_WIDTH);
        for (int i = 0; i < Math.min(lines.size(), 5); i++) {
            graphics.drawString(this.font, lines.get(i), x, y + 40 + i * 11, 0xFFB0A0A0, false);
        }

        // 拒绝原因：互斥的说明写在这里（界面上不再用红框区分）
        Component reason = this.reasonLine(node, check);
        if (reason != null) {
            graphics.drawString(this.font, reason, x, y + 106, 0xFFC07A5A, false);
        }

        // 遗忘的二次确认提示：列出级联数量与退点（客户端预估，服务端会再算一次）。
        // 画在面板底部（按钮下方那片空区），按整块面板宽度换行——
        // 详情区右侧只有 120px 宽、纵向又被描述和按钮挤满，写在那边一定会被按钮压住。
        if (this.pendingForget == node) {
            SkillTreeRules.ForgetPlan plan =
                    SkillTreeRules.forgetPlan(node, ClientSkillTreeData.learned());
            Component hint = Component.translatable("isekai.screen.skill.forget_confirm_hint",
                    plan.nodes().size(), plan.refund());
            List<FormattedCharSequence> hintLines = this.font.split(hint, PANEL_WIDTH - 24);
            int hintY = this.panelY + PANEL_HEIGHT - 26;
            for (int i = 0; i < Math.min(hintLines.size(), 2); i++) {
                graphics.drawString(this.font, hintLines.get(i), this.panelX + 12,
                        hintY + i * 10, 0xFFD0A050, false);
            }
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
            case LEARNED -> 0xFF66DD66;
            case LEARNABLE -> 0xFFE0B060;
            case LOCKED -> 0xFF8C8C8C;
            case NO_POINTS -> 0xFFD08040;
            // 比边框亮一档：文字要能压在同色系背景上读清
            case SEALED -> 0xFFB98CE0;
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
            // 具体的 Boss 名与秘典 id 在悬浮框里给（见 renderWeaponTooltip 的 gate 分支）——
            // 详情区只有 120px 宽，塞整串 id 会溢出。
            case BOSS_GATE_LOCKED -> Component.translatable("isekai.screen.skill.boss_locked");
            default -> null;
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            // ① 标题栏：拖动整个面板。
            // 面板固定 526 宽，窄屏（GUI 427）会左右各裁掉约 49px，右侧说明与左侧根节点都看不全；
            // 这一条让玩家能把面板拖回来看。标题栏没有按钮，不会和「学习/遗忘/返回」抢点击。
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

    /** 视口内滚轮平移：默认纵向，按住 Shift 横向。 */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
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
                    // 换节点就取消待确认的遗忘，避免「看着 A 却确认了 B」
                    this.pendingForget = null;
                }
                this.selected = node;
                this.refreshButtons();
                return;
            }
        }
    }

    /** 鼠标是否在标题栏（面板顶部 20px，这一带没有任何按钮）。 */
    private boolean inTitleBar(double mouseX, double mouseY) {
        return mouseX >= this.panelX && mouseX < this.panelX + PANEL_WIDTH
                && mouseY >= this.panelY && mouseY < this.panelY + 20;
    }

    /**
     * 移动整个面板并同步三个按钮。
     *
     * <p>clamp 保证至少 {@link #PANEL_MIN_VISIBLE} 像素横竖都留在屏幕内——
     * 面板比窄屏宽是常态，但拖丢了就再也抓不回来了。</p>
     */
    private void movePanelTo(int x, int y) {
        int minX = PANEL_MIN_VISIBLE - PANEL_WIDTH;
        int maxX = this.width - PANEL_MIN_VISIBLE;
        int minY = -(PANEL_HEIGHT - 40);
        int maxY = this.height - 40;
        this.panelX = Math.max(minX, Math.min(maxX, x));
        this.panelY = Math.max(minY, Math.min(maxY, y));
        this.syncWidgetPositions();
    }

    /** 按钮是独立 widget（有自己的 bounds），面板移动后必须手动跟过去。 */
    private void syncWidgetPositions() {
        if (this.learnButton != null) {
            this.learnButton.setX(this.panelX + DETAIL_X);
            this.learnButton.setY(this.panelY + BUTTON_Y);
        }
        if (this.forgetButton != null) {
            this.forgetButton.setX(this.panelX + DETAIL_X + BUTTON_W + 4);
            this.forgetButton.setY(this.panelY + BUTTON_Y);
        }
        if (this.backButton != null) {
            this.backButton.setX(this.panelX + DETAIL_X);
            this.backButton.setY(this.panelY + 176);
        }
    }

    /**
     * 视口边框（拖动时变亮）+ 两种提示。
     *
     * <ul>
     *   <li>内容溢出 → 边框 +「拖动查看 · 滚轮平移 · Home 复位」；</li>
     *   <li>装得下但玩家刚拖过 → 「整棵树已全部可见」，告诉他不是拖动坏了。</li>
     * </ul>
     */
    private void renderViewportChrome(GuiGraphics graphics) {
        if (this.viewport.overflows()) {
            int x0 = this.panelX + SkillTreeViewport.VIEW_LEFT;
            int y0 = this.panelY + SkillTreeViewport.VIEW_TOP;
            int x1 = this.panelX + SkillTreeViewport.VIEW_RIGHT;
            int y1 = this.panelY + SkillTreeViewport.VIEW_BOTTOM;
            int border = this.draggingTree ? 0xFFB08A40 : 0xFF4A3A38;
            drawBorder(graphics, x0, y0, x1 - x0, y1 - y0, border);

            // 画在视口「顶部空带」（VIEW_TOP 到第一行节点 36 之间那 10px）：
            // 放右下角会压住最后一排节点的名称，放视口外又会和底部的遗忘确认提示抢位置。
            Component hint = Component.translatable("isekai.screen.skill.drag_hint");
            int hintWidth = this.font.width(hint);
            graphics.drawString(this.font, hint, x1 - hintWidth - 4, y0 + 1, 0xFF8A7A6A, false);
            return;
        }

        if (this.noNeedHintTicks > 0) {
            // 只在玩家尝试拖动后的 2 秒内出现，平时不占屏幕
            Component hint = Component.translatable("isekai.screen.skill.drag_no_need");
            int hintWidth = this.font.width(hint);
            graphics.drawString(this.font, hint,
                    this.panelX + SkillTreeViewport.VIEW_RIGHT - hintWidth - 4,
                    this.panelY + SkillTreeViewport.VIEW_TOP + 1, 0xFF8A7A6A, false);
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
