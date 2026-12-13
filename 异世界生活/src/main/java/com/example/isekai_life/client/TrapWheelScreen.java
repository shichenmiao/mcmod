package com.example.isekai_life.client;

import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RangerTrapPacket;
import com.example.isekai_life.skill.RangerTrapType;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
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
 * <h2>布局</h2>
 * <pre>
 *         1
 *    5        2      半径 82，从正上方（-90°）起顺时针每 72° 一格
 *    4        3      中心 96x96 的说明盘：当前 / 悬停陷阱的名字与简介
 * </pre>
 */
public class TrapWheelScreen extends Screen {

    /** 圆心到按钮中心的距离（像素）。5 格时相邻按钮间距约 96px，比按钮边长 56 宽出一圈空隙。 */
    private static final int SLOT_RADIUS = 82;

    /** 单个按钮的边长。 */
    private static final int SLOT_SIZE = 56;

    /** 按钮里的色块边长（没有单独的 trap 贴图，用 {@link RangerTrapType#color()} 画色块 + 序号）。 */
    private static final int ICON_SIZE = 32;

    /**
     * 死区半径：松手时鼠标离圆心这么近就当「没有指向任何陷阱」。
     *
     * <p>18px 是「中心说明盘半宽 48」的内侧一小圈：手停在圆心附近时方向角几乎是随机的，
     * 不设死区会出现「我想取消，结果切到了完全没看的一格」。</p>
     */
    private static final int DEAD_ZONE = 18;

    /** 中心说明盘的边长。 */
    private static final int HUB_SIZE = 96;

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

        graphics.drawCenteredString(this.font, this.title, this.width / 2, 14, 0xFFFFE0A0);

        this.renderHub(graphics);
        for (int i = 0; i < RangerTrapType.count(); i++) {
            this.renderSlot(graphics, i, this.hovered == i);
        }

        graphics.drawCenteredString(this.font,
                Component.translatable("isekai.screen.trap_wheel.hint"),
                this.width / 2, this.height - 24, 0xFF9A8A6A);

        // widget 列表为空，但保持与其它界面同一调用顺序：自定义绘制在下、widget 在上。
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    /** 中心说明盘：悬停优先，没有悬停就显示当前选中的陷阱。 */
    private void renderHub(GuiGraphics graphics) {
        int half = HUB_SIZE / 2;
        int left = this.centerX - half;
        int top = this.centerY - half;

        graphics.fill(left - 1, top - 1, left + HUB_SIZE + 1, top + HUB_SIZE + 1, 0xFF3A2E18);
        graphics.fill(left, top, left + HUB_SIZE, top + HUB_SIZE, 0xE0181410);

        RangerTrapType shown = this.hovered >= 0
                ? RangerTrapType.byOrdinal(this.hovered)
                : ClientRangerData.getSelectedTrap();

        graphics.drawCenteredString(this.font,
                Component.translatable("isekai.screen.trap_wheel.current"),
                this.centerX, top + 8, 0xFF9A8A6A);
        graphics.drawCenteredString(this.font,
                Component.translatable(shown.nameKey()),
                this.centerX, top + 20, this.hovered >= 0 ? 0xFFFFD070 : 0xFFE0B060);
        graphics.fill(left + 10, top + 32, left + HUB_SIZE - 10, top + 33, 0xFF4A3A22);

        List<FormattedCharSequence> lines = this.font.split(
                Component.translatable(shown.descKey()), HUB_SIZE - 12);
        for (int i = 0; i < Math.min(lines.size(), 4); i++) {
            graphics.drawString(this.font, lines.get(i),
                    left + 6, top + 38 + i * 10, 0xFFC8B8A0, false);
        }
    }

    /** 一个陷阱按钮：色块 + 序号 + 名字首字，选中金框、悬停亮框。 */
    private void renderSlot(GuiGraphics graphics, int index, boolean isHovered) {
        RangerTrapType type = RangerTrapType.byOrdinal(index);
        int x = this.slotX(index);
        int y = this.slotY(index);
        int left = x - SLOT_SIZE / 2;
        int top = y - SLOT_SIZE / 2;
        boolean selected = ClientRangerData.getSelectedTrapIndex() == index;

        int fill = selected ? 0xF02A2014 : (isHovered ? 0xE0241E16 : 0xC0181410);
        graphics.fill(left, top, left + SLOT_SIZE, top + SLOT_SIZE, fill);

        int iconLeft = x - ICON_SIZE / 2;
        int iconTop = y - 22;
        // 外圈用陷阱本色描边、内层压暗：没有 trap 贴图时，颜色本身也是识别陷阱的线索。
        graphics.fill(iconLeft - 1, iconTop - 1,
                iconLeft + ICON_SIZE + 1, iconTop + ICON_SIZE + 1, 0xFF000000 | type.color());
        graphics.fill(iconLeft, iconTop,
                iconLeft + ICON_SIZE, iconTop + ICON_SIZE, darken(type.color()));
        graphics.drawCenteredString(this.font, Component.literal(String.valueOf(index + 1)),
                x, iconTop + 12, 0xFFFFFFFF);

        String name = Component.translatable(type.nameKey()).getString();
        if (!name.isEmpty()) {
            // 按钮只有 56 宽，放不下完整名字（「后跃撤步射击」6 个字）：
            // 只用首字做提示，完整名字与简介交给中心说明盘。
            graphics.drawCenteredString(this.font, Component.literal(name.substring(0, 1)),
                    x, y + 13, lighten(type.color()));
        }

        int border = selected ? 0xFFE0B060 : (isHovered ? 0xFFFFF0C0 : 0x66A08050);
        drawBorder(graphics, left, top, SLOT_SIZE, SLOT_SIZE, border);
        if (selected) {
            // 选中项多描一圈内框：暗底 + 金框在低亮度屏上仍能一眼分辨当前选择。
            drawBorder(graphics, left + 1, top + 1, SLOT_SIZE - 2, SLOT_SIZE - 2, 0x99FFE0A0);
        }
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

    /** 压暗到 55%：色块内层太亮会把白色序号吞掉。 */
    private static int darken(int rgb) {
        int r = (rgb >> 16 & 0xFF) * 55 / 100;
        int g = (rgb >> 8 & 0xFF) * 55 / 100;
        int b = (rgb & 0xFF) * 55 / 100;
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** 提亮 80：暗绿色（荆棘毒刺 0x2E8B57）在暗底上直接画名字会看不清。 */
    private static int lighten(int rgb) {
        int r = Math.min(255, (rgb >> 16 & 0xFF) + 80);
        int g = Math.min(255, (rgb >> 8 & 0xFF) + 80);
        int b = Math.min(255, (rgb & 0xFF) + 80);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
