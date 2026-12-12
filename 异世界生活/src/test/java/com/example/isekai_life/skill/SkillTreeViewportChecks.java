package com.example.isekai_life.skill;

import com.example.isekai_life.client.SkillTreeViewport;

import java.util.Locale;

/**
 * 技能树「可拖动视口」的纯数学断言。
 *
 * <h2>为什么这组断言值得写</h2>
 * 拖动最容易出的三个 bug 都不会崩游戏，只会让玩家莫名其妙：
 * <ul>
 *   <li><b>拖过头</b>——内容被拖到视口外，屏幕上只剩背景，玩家以为技能丢了；</li>
 *   <li><b>拖不到</b>——最后一列/最后一行永远差几十像素，怎么拖都看不全；</li>
 *   <li><b>小树乱晃</b>——只有 2 个节点时也能拖，松手后树偏到角落。</li>
 * </ul>
 * 这三条都是整数区间问题，肉眼在 44px 的格子上几乎量不出来，但写成断言一跑就知道。
 *
 * <p>本类<b>不碰 Minecraft</b>（{@link SkillTreeViewport} 也没有 import 任何 MC 类），
 * 所以能挂在 {@code gradlew selfCheck} 上跑——本工程路径含中文，Gradle test worker 起不来。</p>
 */
public final class SkillTreeViewportChecks {

    private static int failures;
    private static int total;

    private SkillTreeViewportChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkBackwardCompatible();
        checkClampRange();
        checkReachability();
        checkSmallTreeStatic();
        checkContainsEdges();
        checkReset();
        checkScrollAndKeySteps();

        System.out.println(String.format(Locale.ROOT,
                "VIEWPORTCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 1. 向后兼容：pan=0 时坐标必须与旧版固定公式逐像素一致

    private static void checkBackwardCompatible() {
        SkillTreeViewport vp = new SkillTreeViewport();
        vp.setContent(5, 2); // 刺客树现状：col 0..5，row 0..2

        check("pan 初始为 0", vp.panX() == 0 && vp.panY() == 0,
                vp.panX() + "," + vp.panY());
        check("根节点坐标与旧公式一致 (20,36)",
                vp.nodeX(0) == 20 && vp.nodeY(0) == 36,
                vp.nodeX(0) + "," + vp.nodeY(0));
        check("末列节点 x = 20+5*60 = 320", vp.nodeX(5) == 320, String.valueOf(vp.nodeX(5)));
        check("末行节点 y = 36+2*60 = 156", vp.nodeY(2) == 156, String.valueOf(vp.nodeY(2)));
        // 现有树刚好装得下：不该给玩家显示「可拖动」提示，否则提示一出现就会被当成 bug 报上来
        check("现有刺客树不溢出（不显示拖动提示）", !vp.overflows(),
                "minPanX=" + vp.minPanX() + " minPanY=" + vp.minPanY());

        // 狂战士在 0.5.29 把血魔流整排下移到 row 3（与承伤流分开）；之后依次接上「血之狂宴」
        // 「血液沸腾」「生命养料」——血魔流现在排到 col 5，整棵树 11 个节点。
        // 4 行装不下 200px 高的视口，于是「拖动」从可选功能变成必需功能——这条断言就是它的回归哨兵。
        // 横向仍未溢出：col 5 的右边界 = 20 + 5*60 + 44 = 364 ≤ 368。
        SkillTreeViewport berserker = new SkillTreeViewport();
        berserker.setContent(5, 3);
        check("狂战士树（血魔流下移到 row 3）需要纵向拖动",
                berserker.overflowsY() && !berserker.overflowsX(),
                "x=" + berserker.overflowsX() + " y=" + berserker.overflowsY());
        check("狂战士树纵向下限 -60", berserker.minPanY() == -60, String.valueOf(berserker.minPanY()));
        check("生命养料（col 5）右边界 364 仍在视口内（368），横向不需要拖动",
                SkillTreeViewport.TREE_X + 5 * SkillTreeViewport.COL_STEP + SkillTreeViewport.NODE_SIZE
                        <= SkillTreeViewport.VIEW_RIGHT,
                String.valueOf(SkillTreeViewport.TREE_X + 5 * SkillTreeViewport.COL_STEP
                        + SkillTreeViewport.NODE_SIZE));
        check("狂战士树横向下限仍为 0（6 列 364px 装得下）", berserker.minPanX() == 0,
                String.valueOf(berserker.minPanX()));
    }

    // ------------------------------------------------------------------
    // 2. clamp：拖再远也只到边界，且边界值可预测

    private static void checkClampRange() {
        SkillTreeViewport vp = new SkillTreeViewport();
        vp.setContent(6, 3); // 多一列、多一行——正是「技能变多」之后的形状

        // contentRight = 20 + 6*60 + 44 = 424，视口右边界 368 → 只能往左拖 56
        check("横向下限 -56", vp.minPanX() == -56, String.valueOf(vp.minPanX()));
        // contentBottom = 36 + 3*60 + 44 = 260，视口下边界 200 → 只能往上拖 60
        check("纵向下限 -60", vp.minPanY() == -60, String.valueOf(vp.minPanY()));
        check("溢出被识别", vp.overflowsX() && vp.overflowsY(),
                vp.overflowsX() + "/" + vp.overflowsY());

        vp.panBy(-9999, -9999);
        check("狂拖到负无穷被夹在边界", vp.panX() == -56 && vp.panY() == -60,
                vp.panX() + "," + vp.panY());

        vp.panBy(9999, 9999);
        check("反向狂拖回到 0（不会跑到正值）", vp.panX() == 0 && vp.panY() == 0,
                vp.panX() + "," + vp.panY());

        // setPanFrom：拖动用的是「按下时的 pan + 总位移」，这里验证它同样受 clamp 约束
        vp.setPanFrom(0, 0, -30, -20);
        check("setPanFrom 正常生效", vp.panX() == -30 && vp.panY() == -20,
                vp.panX() + "," + vp.panY());
        vp.setPanFrom(0, 0, -9999, -9999);
        check("setPanFrom 同样被夹住", vp.panX() == -56 && vp.panY() == -60,
                vp.panX() + "," + vp.panY());
    }

    // ------------------------------------------------------------------
    // 3. 可达性：任意规模下，每个节点都存在一个合法 pan 让它完整露在视口内

    private static void checkReachability() {
        boolean allReachable = true;
        String firstBad = "";

        for (int maxCol = 0; maxCol <= 10 && allReachable; maxCol++) {
            for (int maxRow = 0; maxRow <= 6 && allReachable; maxRow++) {
                SkillTreeViewport vp = new SkillTreeViewport();
                vp.setContent(maxCol, maxRow);

                for (int col = 0; col <= maxCol; col++) {
                    int pan = vp.panToRevealX(col);
                    // panToRevealX 返回的是「设成这个 pan 之后」的绝对平移量，
                    // 所以节点坐标直接按 TREE_X + col*COL_STEP + pan 算，不要再叠加当前 pan。
                    int x = SkillTreeViewport.TREE_X + col * SkillTreeViewport.COL_STEP + pan;
                    boolean visible = x >= SkillTreeViewport.VIEW_LEFT
                            && x + SkillTreeViewport.NODE_SIZE <= SkillTreeViewport.VIEW_RIGHT;
                    if (!visible) {
                        allReachable = false;
                        firstBad = String.format(Locale.ROOT,
                                "col=%d maxCol=%d pan=%d x=%d", col, maxCol, pan, x);
                        break;
                    }
                }

                for (int row = 0; row <= maxRow && allReachable; row++) {
                    int pan = vp.panToRevealY(row);
                    int y = SkillTreeViewport.ROW0_Y + row * SkillTreeViewport.ROW_STEP + pan;
                    boolean visible = y >= SkillTreeViewport.VIEW_TOP
                            && y + SkillTreeViewport.NODE_SIZE <= SkillTreeViewport.VIEW_BOTTOM;
                    if (!visible) {
                        allReachable = false;
                        firstBad = String.format(Locale.ROOT,
                                "row=%d maxRow=%d pan=%d y=%d", row, maxRow, pan, y);
                    }
                }
            }
        }
        check("0..10 列 × 0..6 行内每个节点都能拖进视口", allReachable, firstBad);
    }

    // ------------------------------------------------------------------
    // 4. 小树固定：内容装得下时拖动无效果

    private static void checkSmallTreeStatic() {
        SkillTreeViewport vp = new SkillTreeViewport();
        vp.setContent(0, 0); // 单节点

        boolean moved = vp.panBy(-100, -100);
        check("单节点树拖不动", !moved && vp.panX() == 0 && vp.panY() == 0,
                "moved=" + moved + " pan=" + vp.panX() + "," + vp.panY());

        vp.setContent(2, 1);
        boolean moved2 = vp.panBy(-100, -100);
        check("小树（3 列 2 行）同样拖不动", !moved2 && vp.panX() == 0 && vp.panY() == 0,
                "moved=" + moved2 + " pan=" + vp.panX() + "," + vp.panY());
    }

    // ------------------------------------------------------------------
    // 5. 视口命中：左闭右开，与节点 hitTest 同口径

    private static void checkContainsEdges() {
        SkillTreeViewport vp = new SkillTreeViewport();
        vp.setContent(5, 2);

        check("左上角在视口内", vp.contains(SkillTreeViewport.VIEW_LEFT, SkillTreeViewport.VIEW_TOP),
                "left/top");
        check("右下边界外（右开）",
                !vp.contains(SkillTreeViewport.VIEW_RIGHT, SkillTreeViewport.VIEW_BOTTOM - 1),
                "right edge");
        check("左边外侧不算",
                !vp.contains(SkillTreeViewport.VIEW_LEFT - 1, SkillTreeViewport.VIEW_TOP),
                "left-1");
        check("详情区（x=380）不算视口", !vp.contains(380, 100), "x=380");
    }

    // ------------------------------------------------------------------
    // 6. 复位

    private static void checkReset() {
        SkillTreeViewport vp = new SkillTreeViewport();
        vp.setContent(6, 3);
        vp.panBy(-20, -20);
        boolean hadPan = vp.panX() != 0 || vp.panY() != 0;
        vp.reset();
        check("Home 复位回到 0", hadPan && vp.panX() == 0 && vp.panY() == 0,
                "hadPan=" + hadPan + " pan=" + vp.panX() + "," + vp.panY());
    }

    // ------------------------------------------------------------------
    // 7. 滚轮 / 方向键步长方向（下滚看下面 = panY 减小）

    private static void checkScrollAndKeySteps() {
        SkillTreeViewport vp = new SkillTreeViewport();
        vp.setContent(6, 6);

        int before = vp.panY();
        vp.panBy(0, -24); // 滚轮向下：屏幕坐标 y 变负
        check("向下平移让 panY 变小（看得到下面的节点）", vp.panY() < before,
                before + " -> " + vp.panY());

        vp.reset();
        vp.panBy(24, 0); // 左方向键
        check("pan 已到 0 时再往右拖不动", vp.panX() == 0, String.valueOf(vp.panX()));
    }

    // ------------------------------------------------------------------

    private static void check(String name, boolean ok, String detail) {
        total++;
        if (!ok) {
            failures++;
            System.out.println("  [FAIL] " + name + "  [" + detail + "]");
        } else {
            System.out.println("  [PASS] " + name);
        }
    }
}
