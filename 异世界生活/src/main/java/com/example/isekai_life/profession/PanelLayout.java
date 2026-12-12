package com.example.isekai_life.profession;

/**
 * 副职业面板的下半区布局常量（纯数学，零 MC 依赖）。
 *
 * <h2>为什么这些数字要从界面类里搬出来</h2>
 * 加「淬火印记」按钮时踩过一次：按钮写在 {@code panelY + 124}，而描述文字从
 * {@code panelY + 128} 起、按整行宽（{@code PANEL_WIDTH - 24}）排版到 {@code x = 328}——
 * 结果按钮正好压在描述上，玩家看到的是「一行字被切掉一半，旁边莫名多个按钮」。
 *
 * <p>这类错编译不出问题、自检也发现不了，只能靠进游戏看。把矩形集中到这里以后，
 * 自检可以对「谁和谁不相交」下断言（见 {@code ForgesmithChecks#checkLayout}），
 * 以后再往下半区塞东西会先在这里撞红。</p>
 *
 * <h2>坐标系</h2>
 * 全部是<b>相对面板左上角</b>的像素，不是屏幕坐标。界面把 {@code panelX/panelY} 加一次即可。
 *
 * <pre>
 * y=128  详情：定位行 / 描述（整行宽，2 行）
 * y=166  熟练度条（x=12，宽 140）
 * y=178  底部提示（居中一行）
 * y=190  [淬火印记]（右对齐，只有锻造师可见）
 * y=214  [修习] [天赋] [关闭]
 * y=244  面板下沿
 * </pre>
 */
public final class PanelLayout {

    public static final int PANEL_WIDTH = 340;
    /**
     * 面板高度。224 → 244：底部按钮行与提示行之间原本只有 16px，挤不下第四个按钮。
     * 加高 20px 比压缩现有三个按钮的宽度更不伤手感。
     */
    public static final int PANEL_HEIGHT = 244;

    /** 卡片区（顶部对齐，与下半区无关，仅用于断言不越界）。 */
    public static final int CARD_TOP = 42;
    public static final int CARD_HEIGHT = 80;

    /** 详情区第一行（定位行）的 y。描述跟在它下面 +12。 */
    public static final int DETAIL_TOP = 128;
    /** 熟练度条的 y。 */
    public static final int PROGRESS_Y = 166;
    /** 底部提示行的 y（居中，单行 9px 高）。 */
    public static final int HINT_Y = 178;

    /** 淬火印记按钮（右对齐）。 */
    public static final int QUENCH_X = 236;
    public static final int QUENCH_Y = 190;
    public static final int QUENCH_W = 92;
    public static final int QUENCH_H = 18;

    /** 底部按钮行的 y（行高 20）。 */
    public static final int BUTTON_ROW_Y = PANEL_HEIGHT - 30;
    public static final int BUTTON_ROW_H = 20;

    /** 描述最多几行（超出被裁掉，所以文案不能太长）。 */
    public static final int DESCRIPTION_LINES = 2;
    /** 描述行高。 */
    public static final int LINE_HEIGHT = 11;

    private PanelLayout() {
    }

    /** 淬火按钮的矩形：{x, y, w, h}。 */
    public static int[] quenchRect() {
        return new int[]{QUENCH_X, QUENCH_Y, QUENCH_W, QUENCH_H};
    }

    /** 详情区整块（定位行 + 描述若干行）的矩形：{x, y, w, h}。 */
    public static int[] detailRect() {
        int height = 12 + DESCRIPTION_LINES * LINE_HEIGHT;
        return new int[]{12, DETAIL_TOP, PANEL_WIDTH - 24, height};
    }

    /** 底部提示行的矩形（居中文字按整行宽保守估算）。 */
    public static int[] hintRect() {
        return new int[]{0, HINT_Y, PANEL_WIDTH, 10};
    }

    /** 底部按钮行里某个按钮的矩形（x/w 由调用方给，y 固定）。 */
    public static int[] buttonRect(int x, int w) {
        return new int[]{x, BUTTON_ROW_Y, w, BUTTON_ROW_H};
    }

    /** 两个矩形是否相交（边贴边不算相交）。 */
    public static boolean overlaps(int[] a, int[] b) {
        return a[0] < b[0] + b[2] && b[0] < a[0] + a[2]
                && a[1] < b[1] + b[3] && b[1] < a[1] + a[3];
    }

    /** 矩形是否完整落在面板内。 */
    public static boolean insidePanel(int[] rect) {
        return rect[0] >= 0 && rect[1] >= 0
                && rect[0] + rect[2] <= PANEL_WIDTH
                && rect[1] + rect[3] <= PANEL_HEIGHT;
    }
}
