import com.hm.tachiaddon.compat.BattoParryWindow;

/**
 * 拔刀斩格挡判定的纯逻辑断言（零 Minecraft 依赖）。
 *
 * <pre>
 * javac -encoding UTF-8 -d out tools/BattoParrySelfTest.java ^
 *       src/main/java/com/hm/tachiaddon/compat/BattoParryWindow.java
 * java -Dfile.encoding=UTF-8 -cp out BattoParrySelfTest
 * </pre>
 *
 * 退出码 = 失败条数。
 */
public final class BattoParrySelfTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        windowEdges();
        windowFromConfig();
        tickConversion();
        tierAtByTime();
        tierMerge();
        multiplier();

        System.out.println("SELFCHECK " + (failed == 0 ? "OK" : "FAILED") + ": " + passed + " passed, "
                + failed + " failed");
        System.exit(failed);
    }

    /** 半开区间：8 tick 覆盖 0..7，第 8 tick 出窗。 */
    private static void windowEdges() {
        check("elapsed=0 在窗内", BattoParryWindow.isWithinWindow(0, 8), true);
        check("elapsed=7 在窗内", BattoParryWindow.isWithinWindow(7, 8), true);
        check("elapsed=8 出窗", BattoParryWindow.isWithinWindow(8, 8), false);
        check("elapsed=-1 视为不在动作中", BattoParryWindow.isWithinWindow(-1, 8), false);
        check("window=0 关闭判定", BattoParryWindow.isWithinWindow(0, 0), false);
        check("window<0 关闭判定", BattoParryWindow.isWithinWindow(3, -2), false);
    }

    /** 窗口跟随 efperfectblock 配置：改成 0.5 秒（10 tick）时边界一起动。 */
    private static void windowFromConfig() {
        check("10t 窗口内 elapsed=9", BattoParryWindow.isWithinWindow(9, 10), true);
        check("10t 窗口 elapsed=10 出窗", BattoParryWindow.isWithinWindow(10, 10), false);
        check("默认窗口是 8 tick", BattoParryWindow.DEFAULT_WINDOW_TICKS, 8);
    }

    /** 动画秒数 → tick：0.4 秒正好是第 8 tick（已出窗），0.3999 秒仍在窗内。 */
    private static void tickConversion() {
        check("0.0s -> 0t", BattoParryWindow.ticksOf(0.0F), 0);
        check("0.05s -> 1t", BattoParryWindow.ticksOf(0.05F), 1);
        check("0.3999s -> 7t", BattoParryWindow.ticksOf(0.3999F), 7);
        check("0.4s -> 8t", BattoParryWindow.ticksOf(0.4F), 8);
        check("0.5833s -> 11t", BattoParryWindow.ticksOf(0.5833F), 11);
        check("负数 -> -1", BattoParryWindow.ticksOf(-0.1F), -1);
        check("0.3999s 仍在窗内", BattoParryWindow.isWithinWindow(BattoParryWindow.ticksOf(0.3999F),
                BattoParryWindow.DEFAULT_WINDOW_TICKS), true);
        check("0.4s 已出窗", BattoParryWindow.isWithinWindow(BattoParryWindow.ticksOf(0.4F),
                BattoParryWindow.DEFAULT_WINDOW_TICKS), false);
    }

    /** 分档只看时间：前 8 tick 完美，之后到动画结束都是普通（不再有死区）。 */
    private static void tierAtByTime() {
        check("0t 完美", BattoParryWindow.tierAt(0, 8), BattoParryWindow.Tier.PERFECT);
        check("7t 仍是完美", BattoParryWindow.tierAt(7, 8), BattoParryWindow.Tier.PERFECT);
        check("8t 降为普通（半开区间）", BattoParryWindow.tierAt(8, 8), BattoParryWindow.Tier.NORMAL);
        check("11t（动画末）仍是普通、不是不挡", BattoParryWindow.tierAt(11, 8), BattoParryWindow.Tier.NORMAL);
        check("perfect=0 时一律普通", BattoParryWindow.tierAt(3, 0), BattoParryWindow.Tier.NORMAL);
        check("perfect=-1 时一律普通", BattoParryWindow.tierAt(3, -1), BattoParryWindow.Tier.NORMAL);
        check("完美窗口跟随配置 10t：9t 完美", BattoParryWindow.tierAt(9, 10), BattoParryWindow.Tier.PERFECT);
        check("完美窗口跟随配置 10t：10t 普通", BattoParryWindow.tierAt(10, 10), BattoParryWindow.Tier.NORMAL);
    }

    /** 两档互斥且完美优先：普通永远不会把完美降回去。 */
    private static void tierMerge() {
        check("普通+普通 = 普通", BattoParryWindow.merge(BattoParryWindow.Tier.NORMAL,
                BattoParryWindow.Tier.NORMAL), BattoParryWindow.Tier.NORMAL);
        check("普通+完美 = 完美", BattoParryWindow.merge(BattoParryWindow.Tier.NORMAL,
                BattoParryWindow.Tier.PERFECT), BattoParryWindow.Tier.PERFECT);
        check("完美+普通 = 完美（不降级）", BattoParryWindow.merge(BattoParryWindow.Tier.PERFECT,
                BattoParryWindow.Tier.NORMAL), BattoParryWindow.Tier.PERFECT);
        check("完美+完美 = 完美", BattoParryWindow.merge(BattoParryWindow.Tier.PERFECT,
                BattoParryWindow.Tier.PERFECT), BattoParryWindow.Tier.PERFECT);
        check("null+普通 = 普通", BattoParryWindow.merge(null, BattoParryWindow.Tier.NORMAL),
                BattoParryWindow.Tier.NORMAL);
        check("null+完美 = 完美", BattoParryWindow.merge(null, BattoParryWindow.Tier.PERFECT),
                BattoParryWindow.Tier.PERFECT);
    }

    /** 倍率：1.2 / 1.5，且不能出现「叠加成 1.8」。 */
    private static void multiplier() {
        check("普通档 1.2", BattoParryWindow.multiplier(BattoParryWindow.Tier.NORMAL), 1.2F);
        check("完美档 1.5", BattoParryWindow.multiplier(BattoParryWindow.Tier.PERFECT), 1.5F);
        check("两档不叠加", 1.2F * 1.5F != BattoParryWindow.multiplier(BattoParryWindow.Tier.PERFECT), true);
    }

    private static void check(String name, boolean actual, boolean expected) {
        report(name, expected, actual, String.valueOf(expected), String.valueOf(actual));
    }

    private static void check(String name, int actual, int expected) {
        report(name, expected, actual, String.valueOf(expected), String.valueOf(actual));
    }

    private static void check(String name, float actual, float expected) {
        report(name, expected, actual, String.valueOf(expected), String.valueOf(actual));
    }

    private static <T> void check(String name, T actual, T expected) {
        report(name, expected, actual, String.valueOf(expected), String.valueOf(actual));
    }

    private static void report(String name, Object expected, Object actual, String expectedText, String actualText) {
        boolean ok = expected == null ? actual == null : expected.equals(actual);

        if (ok) {
            passed++;
            System.out.println("  [PASS] " + name);
        } else {
            failed++;
            System.out.println("  [FAIL] " + name + "  期望 " + expectedText + "，实际 " + actualText);
        }
    }
}
