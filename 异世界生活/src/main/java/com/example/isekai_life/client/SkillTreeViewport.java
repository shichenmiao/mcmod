package com.example.isekai_life.client;

/**
 * 技能树视口的纯数学：内容包围盒 → 平移范围 → 节点坐标（面板相对）。
 *
 * <h2>为什么单独一个类，而不是写在 Screen 里</h2>
 * 本工程绝对路径含中文，Gradle 的 test worker 起不来（README 6.3），所有断言都挂在
 * {@code gradlew selfCheck} 的纯 Java main 上（{@code src/test/java}）。
 * {@code SkillTreeScreen} import 了 Minecraft，断言拿不到；但「节点摆在哪、最多能拖多远、
 * 拖到底会不会把内容拖出屏幕」全是整数运算，抽到这里就能被 {@link com.example.isekai_life.skill.SkillTreeViewportChecks} 覆盖。
 *
 * <h2>坐标口径</h2>
 * 本类所有返回值都是<b>相对面板左上角</b>的像素坐标，Screen 负责再加 {@code panelX/panelY}。
 * 视口 = 面板内留给树的那块矩形。默认边界是静态常量（右侧 x≥372 是详情区，所以默认止于 368）；
 * 屏幕按窄屏/宽屏计算后可以用 {@link #setViewBounds(int, int, int, int)} 换成动态视口，
 * 未调用时所有行为与原实现完全一致。
 *
 * <h2>平移规则（为什么只往负方向）</h2>
 * {@code panX=0, panY=0} 表示「内容左上角在固定起点」，与旧版固定布局完全一致。
 * 只能往负方向拖（内容往左上移 = 玩家看到右下部分），最多拖到内容右下角贴住视口右下角。
 * 这样<b>永远不会出现</b>「拖过头、整棵树跑到屏幕外」。内容比视口小时 pan 恒为 0，
 * 小树（现在狂战士 6 节点、刺客 11 节点）不会跟着鼠标乱晃。
 */
public final class SkillTreeViewport {

    /** 视口左边界：比第一列节点左沿（20）再往左 8px，给节点边框留白。 */
    public static final int VIEW_LEFT = 12;
    /** 视口上边界：标题行（y=8）下面。 */
    public static final int VIEW_TOP = 26;
    /** 视口右边界：详情区文字从 372 开始，这里止于 368。 */
    public static final int VIEW_RIGHT = 368;
    /** 视口下边界：第 3 行节点（row=2 → y=156..200）必须完整露出。 */
    public static final int VIEW_BOTTOM = 200;

    /** 第一列节点的左沿（面板相对）。 */
    public static final int TREE_X = 20;
    /** 第一行节点的上沿（面板相对）。 */
    public static final int ROW0_Y = 36;
    public static final int COL_STEP = 60;
    public static final int ROW_STEP = 60;
    public static final int NODE_SIZE = 44;

    private int maxCol;
    private int maxRow;
    private int panX;
    private int panY;

    /** 动态视口边界（面板相对）；默认值与 VIEW_* 常量逐像素一致。 */
    private int viewLeft = VIEW_LEFT;
    private int viewTop = VIEW_TOP;
    private int viewRight = VIEW_RIGHT;
    private int viewBottom = VIEW_BOTTOM;

    /** 设置内容规模（最大列 / 最大行），并把当前平移夹回合法区间。 */
    public void setContent(int maxCol, int maxRow) {
        this.maxCol = Math.max(0, maxCol);
        this.maxRow = Math.max(0, maxRow);
        this.clamp();
    }

    /**
     * 设置动态视口范围（面板相对），并把当前平移夹回新边界内。
     * 不调用时等价于默认的 VIEW_LEFT/VIEW_TOP/VIEW_RIGHT/VIEW_BOTTOM。
     */
    public void setViewBounds(int left, int top, int right, int bottom) {
        this.viewLeft = left;
        this.viewTop = top;
        this.viewRight = right;
        this.viewBottom = bottom;
        this.clamp();
    }

    public int viewLeft() {
        return this.viewLeft;
    }

    public int viewTop() {
        return this.viewTop;
    }

    public int viewRight() {
        return this.viewRight;
    }

    public int viewBottom() {
        return this.viewBottom;
    }

    public int panX() {
        return this.panX;
    }

    public int panY() {
        return this.panY;
    }

    /** 内容右边缘（面板相对，pan=0 时）。 */
    public int contentRight() {
        return TREE_X + this.maxCol * COL_STEP + NODE_SIZE;
    }

    /** 内容下边缘（面板相对，pan=0 时）。 */
    public int contentBottom() {
        return ROW0_Y + this.maxRow * ROW_STEP + NODE_SIZE;
    }

    /** 横向平移下限：让内容右边缘贴住视口右边缘所需的最小 pan（≤ 0）。 */
    public int minPanX() {
        return Math.min(0, this.viewRight - this.contentRight());
    }

    /** 纵向平移下限：让内容下边缘贴住视口下边缘所需的最小 pan（≤ 0）。 */
    public int minPanY() {
        return Math.min(0, this.viewBottom - this.contentBottom());
    }

    /** 横向是否有内容露在视口外（决定要不要提示「可拖动」）。 */
    public boolean overflowsX() {
        return this.minPanX() < 0;
    }

    /** 纵向是否有内容露在视口外。 */
    public boolean overflowsY() {
        return this.minPanY() < 0;
    }

    /** 任一方向溢出。 */
    public boolean overflows() {
        return this.overflowsX() || this.overflowsY();
    }

    /**
     * 拖动：{@code dx/dy} 是相对按下点的鼠标总位移（不是每帧增量）。
     *
     * <p>用「按下时的 pan + 总位移」而不是逐帧累加：{@code mouseDragged} 的坐标是 double，
     * 每帧各自取整会丢像素，拖得越久越偏。</p>
     *
     * @return 平移量是否真的变了（没变说明已经拖到头，可以据此省掉一次重绘判断）
     */
    public boolean panBy(int dx, int dy) {
        int nx = clamp(this.panX + dx, this.minPanX(), 0);
        int ny = clamp(this.panY + dy, this.minPanY(), 0);
        boolean moved = nx != this.panX || ny != this.panY;
        this.panX = nx;
        this.panY = ny;
        return moved;
    }

    /** 直接设到「按下时的 pan + 总位移」，内部同样 clamp；给拖动用。 */
    public boolean setPanFrom(int basePanX, int basePanY, int dx, int dy) {
        int nx = clamp(basePanX + dx, this.minPanX(), 0);
        int ny = clamp(basePanY + dy, this.minPanY(), 0);
        boolean moved = nx != this.panX || ny != this.panY;
        this.panX = nx;
        this.panY = ny;
        return moved;
    }

    /** 复位（Home 键）。 */
    public void reset() {
        this.panX = 0;
        this.panY = 0;
    }

    /** 节点左上角的 x（面板相对）。 */
    public int nodeX(int column) {
        return TREE_X + column * COL_STEP + this.panX;
    }

    /** 节点左上角的 y（面板相对）。 */
    public int nodeY(int row) {
        return ROW0_Y + row * ROW_STEP + this.panY;
    }

    /** 鼠标是否在树视口内（面板相对坐标，左闭右开，与 {@code hitTest} 同口径）。 */
    public boolean contains(double mouseX, double mouseY) {
        return mouseX >= this.viewLeft && mouseX < this.viewRight
                && mouseY >= this.viewTop && mouseY < this.viewBottom;
    }

    /**
     * 让某个节点完全进入视口所需的 pan（clamp 之后），供「选中时自动滚过去」这类需求用。
     *
     * <p>目前界面没有调用它：鼠标只能点到可见节点，强行自动居中会让树在点击瞬间跳动。
     * 留着是因为它把「可达性」写成了可断言的纯函数（见 {@code SkillTreeViewportChecks}）。</p>
     */
    public int panToRevealX(int column) {
        return clamp(this.viewLeft - (TREE_X + column * COL_STEP), this.minPanX(), 0);
    }

    /** 纵向版本。 */
    public int panToRevealY(int row) {
        return clamp(this.viewTop - (ROW0_Y + row * ROW_STEP), this.minPanY(), 0);
    }

    private void clamp() {
        this.panX = clamp(this.panX, this.minPanX(), 0);
        this.panY = clamp(this.panY, this.minPanY(), 0);
    }

    /** 整数 clamp；提成包可见是为了让断言能直接测边界。 */
    static int clamp(int value, int min, int max) {
        return value < min ? min : Math.min(value, max);
    }
}
