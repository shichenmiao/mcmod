package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.gui.GuildUiTheme;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RangerTrapPacket;
import com.example.isekai_life.skill.RangerTrapType;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * 游侠的陷阱轮盘：屏幕中心圆形排布 5 个陷阱按钮，点一个就选中并关屏。
 *
 * <h2>为什么是 Screen 而不是容器菜单</h2>
 * 轮盘里没有任何物品槽位要同步，也不需要服务端开菜单。它只做两件事：
 * <ol>
 *   <li>把「玩家想用第几种陷阱」写进 {@link ClientRangerData}（本地偏好）；</li>
 *   <li>发一个 {@link RangerTrapPacket}（{@code deployNow = false}，只切换、不布置）。</li>
 * </ol>
 * 所以 {@code Screen} 是最省的一层，不引入 {@code MenuType} / {@code Container} 三件套。
 *
 * <h2>两种关闭方式（都只切选择，不直接布置）</h2>
 * <ol>
 *   <li><b>左键点按钮</b>：鼠标在哪一格就选哪一格，适合慢慢挑；</li>
 *   <li><b>松开侧键5</b>：按「鼠标相对圆心的方向」选最近的一格再关屏，适合战斗中不松手、
 *       甩一下鼠标就定下来。鼠标离圆心不足 {@link #DEAD_ZONE} 像素时视为「没指向」，
 *       只关界面、不改选择——避免手抖在圆心附近误切换。</li>
 * </ol>
 * 真正的「布置」由 {@code ClientForgeEvents} 的侧键5 状态机在<b>短按松开</b>时发送
 * （{@code deployNow = true}）。轮盘这条路永远只切选择，所以连续开合轮盘不会在地上堆陷阱。
 *
 * <h2>为什么 {@link #isPauseScreen()} 返回 false</h2>
 * 联机与战斗中打开轮盘不该把世界冻住：单人时暂停会让「长按开轮盘」变成一个免费的思考时间，
 * 联机时服务端本来也不停。保持不暂停，轮盘就只是一个快速选择器。
 *
 * <h2>布局（427×240 下的实测像素）</h2>
 * <pre>
 *         1
 *    5        2      半径 93，从正上方（-90°）起顺时针每 72° 一格，按钮 54×54
 *    4        3      中心 94×94 的主题说明盘：当前 / 悬停陷阱的名字与简介
 * </pre>
 *
 * <p>⚠ 方形说明盘与方形按钮要真正不重叠：盘半宽 47 + 按钮半宽 27 = 74，
 * 下排两格（54° / 126°）的纵向偏移约 {@code R*0.809}，半径取 80 / 78 时只有 65 / 63，
 * 两格的内上角会压进说明盘底角约 9px。取 93 后下排按钮顶 y=168、盘底 y=167（1px 缝），
 * 上排按钮顶 y=0 仍完整在屏内，底部提示位于 y={@code height - 16}=224。</p>
 */
public class TrapWheelScreen extends Screen {

    /** 圆心到按钮中心的距离（像素）。94×94 方盘与 54×54 按钮下取 93，下排槽位顶边才在盘底之外。 */
    private static final int SLOT_RADIUS = 93;

    /** 单个按钮的边长。 */
    private static final int SLOT_SIZE = 54;

    /** 陷阱专属贴图与绘制边长（5 张 trap_<id>.png 均为 32×32）。 */
    private static final int ICON_SIZE = 32;

    /**
     * 死区半径：松手时鼠标离圆心这么近就当「没有指向任何陷阱」。
     *
     * <p>18px 是「中心说明盘半宽 47」的内侧一小圈：手停在圆心附近时方向角几乎是随机的，
     * 不设死区会出现「我想取消，结果切到了完全没看的一格」。</p>
     */
    private static final int DEAD_ZONE = 18;

    /** 中心说明盘的边长。 */
    private static final int HUB_SIZE = 94;

    private int centerX;
    private int centerY;

    /** 鼠标当前悬停的格子（-1 = 不在任何格子上）。 */
    private int hovered = -1;

    /** 上一帧的鼠标 GUI 坐标，仅在读不到窗口光标时兜底。 */
    private double lastMouseX = -1.0D;
    private double lastMouseY = -1.0D;

    /** 已经交过答案（选中 / 取消 / Esc），后续的松开事件不再重复发包。 */
    private boolean finished;

    /**
     * 界面已存在的 tick 数。
     *
     * <p>⚠ 打开当帧不判「侧键5 松开」：切屏那一瞬间按键状态可能闪一下，
     * 且光标还没摆到轮盘上，立刻判会变成「一开就自己关掉」。</p>
     */
    private int ticksOpen;

    /** 每格图标贴图是否真实存在（只查一次；缺失时走兜底记号，不因缺资源崩界面）。 */
    private final boolean[] iconAvailable = new boolean[RangerTrapType.count()];
    private boolean iconsChecked;

    public TrapWheelScreen() {
        super(Component.translatable("isekai.screen.trap_wheel"));
    }

    @Override
    protected void init() {
        this.centerX = this.width / 2;
        this.centerY = this.height / 2;
        this.hovered = -1;
        this.finished = false;
        this.ticksOpen = 0;
        this.iconsChecked = false;
    }

    // ------------------------------------------------------------------
    // 输入
    // ------------------------------------------------------------------

    /** 左键点哪格就选哪格。 */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && !this.finished) {
            int index = this.slotAt(mouseX, mouseY);
            if (index >= 0) {
                this.commit(index);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    /**
     * 松开鼠标键：若是侧键5，就按「鼠标方向」选最近的一格。
     *
     * <p>这条与 {@link #tick()} 的物理轮询是<b>同一个动作的快速路径</b>：鼠标松开事件先到，
     * 就不必再等下一 tick。两条路都走 {@link #commit(int)}，靠 {@code finished} 幂等。</p>
     */
    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!this.finished && this.isSide5Button(button)) {
            this.commit(this.sectorUnderCursor(mouseX, mouseY));
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** 侧键5 被改绑到键盘时，松开走这条路径（与 {@link #mouseReleased} 同一个 commit）。 */
    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (!this.finished && this.isSide5Key(keyCode)) {
            this.commit(this.sectorUnderCursor(this.cursorGuiX(), this.cursorGuiY()));
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    /**
     * 物理状态轮询：这是「松开侧键5」的主路径。
     *
     * <p>为什么主路径不是 {@link #mouseReleased}：玩家可能把侧键5 改绑到别的鼠标键或键盘键，
     * 而 {@code Screen} 收到的按钮编号会跟着变；直接问物理状态最稳。两条路互不依赖，
     * 谁先到都行，{@code finished} 保证只发一次包。</p>
     */
    @Override
    public void tick() {
        super.tick();
        if (this.finished) {
            return;
        }
        this.ticksOpen++;
        if (this.ticksOpen <= 1) {
            return;
        }
        if (!this.isSide5PhysicallyDown()) {
            this.commit(this.sectorUnderCursor(this.cursorGuiX(), this.cursorGuiY()));
        }
    }

    /** Esc / 右上角关闭：只关界面，不改选择、不发包。 */
    @Override
    public void onClose() {
        this.finished = true;
        super.onClose();
    }

    /** 轮盘只切选择：本地偏好 + 一个「只切换」的包，然后关屏。 */
    private void commit(int index) {
        if (this.finished) {
            return;
        }
        this.finished = true;
        if (index >= 0 && index < RangerTrapType.count()) {
            // 本地偏好先落：同步包回来之前 HUD 就能显示新选择（ClientRangerData 的约定：
            // 选中项是玩家偏好，允许客户端即时反馈；其余字段才必须等服务端）。
            ClientRangerData.setSelectedTrapIndex(index);
            NetworkHandler.sendToServer(new RangerTrapPacket(index, false));
        }
        Minecraft.getInstance().setScreen(null);
    }

    // ------------------------------------------------------------------
    // 绘制
    // ------------------------------------------------------------------

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(graphics);
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        this.hovered = this.slotAt(mouseX, mouseY);

        // 标题放左上角：顶部槽位的 x 跨度是 [186, 240)，与左上角标题不抢位置。
        graphics.drawString(this.font, this.title, 8, 4, GuildUiTheme.GOLD);

        this.renderHub(graphics);
        for (int i = 0; i < RangerTrapType.count(); i++) {
            this.renderSlot(graphics, i, this.hovered == i);
        }

        graphics.drawCenteredString(this.font,
                Component.translatable("isekai.screen.trap_wheel.hint"),
                this.width / 2, this.height - 16, GuildUiTheme.MUTED);

        // widget 列表为空，但保持与其它界面同一调用顺序：自定义绘制在下、widget 在上。
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    /** 中心说明盘：悬停优先，没有悬停就显示当前选中的陷阱。 */
    private void renderHub(GuiGraphics graphics) {
        int half = HUB_SIZE / 2;
        int left = this.centerX - half;
        int top = this.centerY - half;

        GuildUiTheme.frame(graphics, left, top, HUB_SIZE, HUB_SIZE);

        RangerTrapType shown = this.hovered >= 0
                ? RangerTrapType.byOrdinal(this.hovered)
                : ClientRangerData.getSelectedTrap();

        graphics.drawCenteredString(this.font,
                Component.translatable("isekai.screen.trap_wheel.current"),
                this.centerX, top + 6, GuildUiTheme.MUTED);
        graphics.drawCenteredString(this.font,
                Component.translatable(shown.nameKey()),
                this.centerX, top + 17,
                this.hovered >= 0 ? GuildUiTheme.PAPER : GuildUiTheme.GOLD);
        GuildUiTheme.divider(graphics, left + 11, top + 29, HUB_SIZE - 22);

        List<FormattedCharSequence> lines = this.font.split(
                Component.translatable(shown.descKey()), HUB_SIZE - 18);
        for (int i = 0; i < Math.min(lines.size(), 5); i++) {
            graphics.drawString(this.font, lines.get(i),
                    left + 9, top + 35 + i * 10, GuildUiTheme.PAPER, false);
        }
    }

    /** 一个陷阱按钮：主题槽位 + 32×32 专属图标 + 2–4 字简称，选中金框、悬停青框。 */
    private void renderSlot(GuiGraphics graphics, int index, boolean isHovered) {
        RangerTrapType type = RangerTrapType.byOrdinal(index);
        int x = this.slotX(index);
        int y = this.slotY(index);
        int left = x - SLOT_SIZE / 2;
        int top = y - SLOT_SIZE / 2;
        boolean selected = ClientRangerData.getSelectedTrapIndex() == index;

        GuildUiTheme.slot(graphics, left, top, SLOT_SIZE, SLOT_SIZE, selected || isHovered);
        if (selected) {
            // 选中：2px 古金内框；悬停且选中时再在更内侧压一圈青绿，两种状态都能看出。
            drawBorder(graphics, left, top, SLOT_SIZE, SLOT_SIZE, GuildUiTheme.GOLD);
            drawBorder(graphics, left + 1, top + 1, SLOT_SIZE - 2, SLOT_SIZE - 2, 0xCCFFECC0);
        }
        if (isHovered) {
            int inset = selected ? 2 : 0;
            drawBorder(graphics, left + inset, top + inset,
                    SLOT_SIZE - inset * 2, SLOT_SIZE - inset * 2, GuildUiTheme.TEAL);
        }

        int iconLeft = x - ICON_SIZE / 2;
        int iconTop = top + 4;
        // 图标下方垫一层暗色凹槽：32×32 像素画压上去更有立体感，也与暗蓝古金槽位更统一。
        graphics.fill(iconLeft - 1, iconTop - 1,
                iconLeft + ICON_SIZE + 1, iconTop + ICON_SIZE + 1, 0xAA030A15);
        graphics.fill(iconLeft, iconTop,
                iconLeft + ICON_SIZE, iconTop + ICON_SIZE, 0xCC0B1728);

        if (!this.iconsChecked) {
            this.checkIcons();
        }
        ResourceLocation texture = new ResourceLocation(IsekaiLife.MOD_ID, type.iconPath());
        if (this.iconAvailable[index]) {
            // 必须用带 texWidth/texHeight 的 9 参重载：7 参版把 UV 基准写死成 256×256，
            // 32×32 图标会被只采样左上 1/8 再放大，表现为一小块色斑。
            graphics.blit(texture, iconLeft, iconTop, 0, 0,
                    ICON_SIZE, ICON_SIZE, ICON_SIZE, ICON_SIZE);
        } else {
            // 贴图缺失兜底：暗槽里画一个陷阱本色十字记号，不依赖资源也不会崩。
            int accent = 0xFF000000 | type.color();
            graphics.fill(iconLeft + 12, iconTop + 4, iconLeft + 20, iconTop + 28, accent);
            graphics.fill(iconLeft + 4, iconTop + 12, iconLeft + 28, iconTop + 20, accent);
        }

        // 左上角 8×8 小角标：放 1~5 快捷键序号，不遮 32×32 图标（图标从 left+11 才开始）。
        int badgeLeft = left + 2;
        int badgeTop = top + 2;
        graphics.fill(badgeLeft, badgeTop, badgeLeft + 8, badgeTop + 8, 0xC0071220);
        graphics.drawString(this.font, String.valueOf(index + 1), badgeLeft + 1, badgeTop,
                selected ? GuildUiTheme.GOLD : (isHovered ? GuildUiTheme.PAPER : GuildUiTheme.MUTED),
                false);

        // 图标下方的中文简称：2–4 字（「震荡陷阱」这类去掉后缀「陷阱」），居中且超宽截断。
        String shortName = shortTrapName(Component.translatable(type.nameKey()).getString());
        int labelWidth = SLOT_SIZE - 6;
        String shownName = this.font.width(shortName) <= labelWidth
                ? shortName
                : this.font.plainSubstrByWidth(shortName, Math.max(0, labelWidth - 7)) + "…";
        int labelX = x - this.font.width(shownName) / 2;
        GuildUiTheme.line(graphics, shownName, labelX, top + 40, labelWidth,
                selected ? GuildUiTheme.GOLD : (isHovered ? GuildUiTheme.PAPER : GuildUiTheme.MUTED));
    }

    /** 只检查一次图标资源是否存在；缺失时由 {@link #renderSlot} 画兜底记号。 */
    private void checkIcons() {
        this.iconsChecked = true;
        var resourceManager = Minecraft.getInstance().getResourceManager();
        for (int i = 0; i < RangerTrapType.count(); i++) {
            ResourceLocation texture = new ResourceLocation(IsekaiLife.MOD_ID,
                    RangerTrapType.byOrdinal(i).iconPath());
            this.iconAvailable[i] = resourceManager.getResource(texture).isPresent();
        }
    }

    /** 槽位简称：带「陷阱」后缀的取前缀（震荡陷阱 → 震荡），其余原样保留（捕兽夹 / 荆棘毒刺）。 */
    private static String shortTrapName(String fullName) {
        if (fullName.endsWith("陷阱") && fullName.length() > 3) {
            return fullName.substring(0, fullName.length() - 2);
        }
        return fullName;
    }

    // ------------------------------------------------------------------
    // 几何 / 命中
    // ------------------------------------------------------------------

    /** 第 {@code index} 格的圆心角：从正上方开始顺时针均分。 */
    private static double slotAngle(int index) {
        return Math.toRadians(-90.0D + index * (360.0D / RangerTrapType.count()));
    }

    private int slotX(int index) {
        return this.centerX + (int) Math.round(Math.cos(slotAngle(index)) * SLOT_RADIUS);
    }

    private int slotY(int index) {
        return this.centerY + (int) Math.round(Math.sin(slotAngle(index)) * SLOT_RADIUS);
    }

    /** 鼠标落在哪个按钮上；不在任何按钮上返回 -1。 */
    private int slotAt(double mouseX, double mouseY) {
        for (int i = 0; i < RangerTrapType.count(); i++) {
            int left = this.slotX(i) - SLOT_SIZE / 2;
            int top = this.slotY(i) - SLOT_SIZE / 2;
            if (hitTest(left, top, SLOT_SIZE, SLOT_SIZE, mouseX, mouseY)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * 「鼠标相对圆心的方向」落在哪一格。
     *
     * <p>不是「离哪个按钮最近」而是「方向最接近哪个扇区」：松开侧键5 时鼠标通常在轮盘外圈，
     * 按距离判会永远命中离圆心最近的那一格，按角度判才符合「甩向哪边就是哪边」的直觉。</p>
     *
     * @return 扇区序号；鼠标在死区内返回 -1（只关界面，不改选择）
     */
    private int sectorUnderCursor(double mouseX, double mouseY) {
        double dx = mouseX - this.centerX;
        double dy = mouseY - this.centerY;
        if (dx * dx + dy * dy <= (double) DEAD_ZONE * DEAD_ZONE) {
            return -1;
        }
        double angle = Math.atan2(dy, dx);
        int best = -1;
        double bestDelta = Double.MAX_VALUE;
        for (int i = 0; i < RangerTrapType.count(); i++) {
            double delta = Math.abs(normaliseAngle(angle - slotAngle(i)));
            if (delta < bestDelta) {
                bestDelta = delta;
                best = i;
            }
        }
        return best;
    }

    /** 把角度归一化到 [-π, π]，否则跨 ±π 的差值会被算成 2π 而导致选错扇区。 */
    private static double normaliseAngle(double angle) {
        while (angle > Math.PI) {
            angle -= Math.PI * 2.0D;
        }
        while (angle < -Math.PI) {
            angle += Math.PI * 2.0D;
        }
        return angle;
    }

    // ------------------------------------------------------------------
    // 输入来源 / 工具
    // ------------------------------------------------------------------

    /** 侧键5 的物理状态（与事件层同一实现，避免两处各写一套 GLFW 判定）。 */
    private boolean isSide5PhysicallyDown() {
        Minecraft minecraft = this.minecraft;
        if (minecraft == null || minecraft.player == null) {
            // 玩家没了（掉线 / 切维度）就当作松手：界面下一 tick 自己关掉，不留在半空。
            return false;
        }
        return ClientForgeEvents.isHeld(ClientKeys.DEATH_OMEN);
    }

    private boolean isSide5Button(int button) {
        InputConstants.Key key = ClientKeys.DEATH_OMEN.getKey();
        return key.getType() == InputConstants.Type.MOUSE && key.getValue() == button;
    }

    private boolean isSide5Key(int keyCode) {
        InputConstants.Key key = ClientKeys.DEATH_OMEN.getKey();
        return key.getType() == InputConstants.Type.KEYSYM && key.getValue() == keyCode;
    }

    /** 光标在 GUI 缩放下的 X；读不到窗口时退回上一帧渲染时的鼠标坐标。 */
    private double cursorGuiX() {
        Minecraft minecraft = this.minecraft;
        if (minecraft == null || minecraft.mouseHandler == null) {
            return this.lastMouseX;
        }
        double scale = (double) this.width / Math.max(1, minecraft.getWindow().getScreenWidth());
        return minecraft.mouseHandler.xpos() * scale;
    }

    private double cursorGuiY() {
        Minecraft minecraft = this.minecraft;
        if (minecraft == null || minecraft.mouseHandler == null) {
            return this.lastMouseY;
        }
        double scale = (double) this.height / Math.max(1, minecraft.getWindow().getScreenHeight());
        return minecraft.mouseHandler.ypos() * scale;
    }

    private static boolean hitTest(int x, int y, int w, int h, double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    /** 1px 矩形边框（与 BloodOathScreen 同一种写法，GuiGraphics 没有 drawBorder）。 */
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
