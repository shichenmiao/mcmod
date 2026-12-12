/**
 * PerfectBlockWindow 的边界自测（不依赖 Minecraft，直接用 JDK 跑）。
 *
 * <p>跑法（在工程根目录）：
 * <pre>
 *   javac -encoding UTF-8 -d out tools\WindowSelfTest.java src\main\java\com\hm\efperfectblock\PerfectBlockWindow.java
 *   java -cp out WindowSelfTest
 * </pre>
 * 退出码 0 = 全部通过，1 = 有失败用例。</p>
 *
 * <p>窗口语义：<b>半开区间</b> {@code 0 <= elapsed < windowTicks}，与 EFN / WOM 一致（8 tick 覆盖 0..7）。</p>
 */
import com.hm.efperfectblock.PerfectBlockWindow;

public final class WindowSelfTest {
    private static int failed = 0;
    private static int passed = 0;

    public static void main(String[] args) {
        // === 秒 → tick 换算 ===
        checkTicks("0.4s -> 8t", 0.4D, 8);
        checkTicks("0.0s -> 0t", 0.0D, 0);
        checkTicks("0.5s -> 10t", 0.5D, 10);
        checkTicks("0.38s 四舍五入 -> 8t", 0.38D, 8);
        checkTicks("0.02s 四舍五入 -> 0t", 0.02D, 0);
        checkTicks("0.03s 四舍五入 -> 1t", 0.03D, 1);
        checkTicks("0.1s -> 2t", 0.1D, 2);

        // === 完美格挡窗口（0.4s = 8 tick，覆盖第 0..7 tick）===
        int guardWindow = PerfectBlockWindow.secondsToTicks(0.4D);
        int start = 1000;

        checkWindow("格挡：同一 tick 格挡并受击", start, start, guardWindow, true);
        checkWindow("格挡：第 1 tick 受击", start + 1, start, guardWindow, true);
        checkWindow("格挡：第 7 tick 受击（窗口末帧）", start + 7, start, guardWindow, true);
        checkWindow("格挡：第 8 tick 受击（超出 8 tick 窗口）", start + 8, start, guardWindow, false);
        checkWindow("格挡：第 40 tick 受击（格挡已久）", start + 40, start, guardWindow, false);
        checkWindow("格挡：受击早于格挡（时序异常）", start - 1, start, guardWindow, false);
        checkWindow("格挡：不在格挡态（start = -1）", start + 1, -1, guardWindow, false);

        // === 完美闪避窗口（同 0.4s = 8 tick）===
        int dodgeWindow = PerfectBlockWindow.secondsToTicks(0.4D);

        checkWindow("闪避：翻滚当 tick 就被打中", start, start, dodgeWindow, true);
        checkWindow("闪避：第 2 tick 闪开", start + 2, start, dodgeWindow, true);
        checkWindow("闪避：第 7 tick 闪开（窗口末帧）", start + 7, start, dodgeWindow, true);
        checkWindow("闪避：第 8 tick 闪开（超窗）", start + 8, start, dodgeWindow, false);
        checkWindow("闪避：翻滚结束后才被打（未翻滚态）", start + 20, -1, dodgeWindow, false);

        // === 闪避窗口被配小（0.1s = 2 tick，覆盖 0..1）===
        int shortDodge = PerfectBlockWindow.secondsToTicks(0.1D);
        checkWindow("短窗口闪避：第 1 tick 闪开（末帧）", start + 1, start, shortDodge, true);
        checkWindow("短窗口闪避：第 2 tick 闪开（动画内但超窗）", start + 2, start, shortDodge, false);
        checkWindow("短窗口闪避：第 4 tick 闪开（动画内但超窗）", start + 4, start, shortDodge, false);

        // === 窗口 0 = 关闭 ===
        checkWindow("window=0 一律不触发", start, start, 0, false);
        checkWindow("window=0 且下一 tick", start + 1, start, 0, false);

        // === 窗口 1 秒（20 tick，覆盖 0..19）===
        int oneSecond = PerfectBlockWindow.secondsToTicks(1.0D);
        checkWindow("1s 窗口第 19 tick（末帧）", start + 19, start, oneSecond, true);
        checkWindow("1s 窗口第 20 tick（超窗）", start + 20, start, oneSecond, false);

        // === 逐 tick 扫描：确认恰好 8 个 tick 在窗口内 ===
        StringBuilder timeline = new StringBuilder();
        int inWindow = 0;
        int lastHit = -1;
        for (int elapsed = 0; elapsed <= 12; elapsed++) {
            boolean hit = PerfectBlockWindow.isWithinWindow(start + elapsed, start, guardWindow);
            timeline.append(elapsed).append(':').append(hit ? 'Y' : 'n').append(' ');
            if (hit) {
                inWindow++;
                lastHit = elapsed;
            }
        }
        System.out.println("[时间线] 相对起始 tick 的判定: " + timeline.toString().trim());
        check("8 tick 窗口恰好覆盖 8 个 tick（实际 " + inWindow + "）", inWindow == 8);
        check("窗口末帧 = 第 7 tick（实际 " + lastHit + "）", lastHit == 7);

        // === 异常输入 ===
        check("负窗口不触发", !PerfectBlockWindow.isWithinWindow(start, start, -5));
        checkTicks("负秒数 -> 0t", -1.0D, 0);

        // === 三套招架窗口统一（WOM Mixin 的 arm 值计算）===
        // WOM 判定 LAST_ACTIVE > 阈值(8)，所以「arm - 8」就是实际覆盖的 tick 数；必须等于本模组窗口
        check("WOM arm(窗口8) = 16", PerfectBlockWindow.womCounterArmTicks(8) == 16);
        check("WOM arm(窗口6) = 14", PerfectBlockWindow.womCounterArmTicks(6) == 14);
        check("WOM arm(窗口10) = 18", PerfectBlockWindow.womCounterArmTicks(10) == 18);
        check("WOM 窗口换算自洽(8)", PerfectBlockWindow.womCounterArmTicks(8) - PerfectBlockWindow.WOM_PARRY_THRESHOLD == 8);
        check("WOM 窗口换算自洽(10)", PerfectBlockWindow.womCounterArmTicks(10) - PerfectBlockWindow.WOM_PARRY_THRESHOLD == 10);
        check("WOM 阈值 = 8", PerfectBlockWindow.WOM_PARRY_THRESHOLD == 8);
        check("WOM 零窗口不越界", PerfectBlockWindow.womCounterArmTicks(0) == PerfectBlockWindow.WOM_PARRY_THRESHOLD);

        // === 三套语义一致性自检 ===
        // 本模组：elapsed < 8 → 0..7（8 个）
        // WOM：   LAST_ACTIVE(16) > 8 → 16..9（8 个）
        // EFN：   timeSinceLastActive < parry_window(8) → 0..7（8 个）
        check("三套都是 8 tick（本模组）", countTicks(guardWindow) == 8);
        check("三套都是 8 tick（WOM 等价换算）", (PerfectBlockWindow.womCounterArmTicks(8) - PerfectBlockWindow.WOM_PARRY_THRESHOLD) == 8);
        check("三套都是 8 tick（EFN parry_window=8）", countStrictLess(8) == 8);

        System.out.println();
        System.out.println("通过 " + passed + " 项，失败 " + failed + " 项");
        System.exit(failed == 0 ? 0 : 1);
    }

    private static int countTicks(int windowTicks) {
        int count = 0;
        for (int elapsed = 0; elapsed <= 100; elapsed++) {
            if (PerfectBlockWindow.isWithinWindow(1000 + elapsed, 1000, windowTicks)) {
                count++;
            }
        }
        return count;
    }

    /** 模拟 EFN 的 {@code timeSinceLastActive < parryWindow} 语义。 */
    private static int countStrictLess(int parryWindow) {
        int count = 0;
        for (int elapsed = 0; elapsed <= 100; elapsed++) {
            if (elapsed < parryWindow) {
                count++;
            }
        }
        return count;
    }

    private static void checkTicks(String name, double seconds, int expected) {
        int actual = PerfectBlockWindow.secondsToTicks(seconds);
        check(name + " (期望 " + expected + "，实际 " + actual + ")", actual == expected);
    }

    private static void checkWindow(String name, int hitTick, int startTick, int window, boolean expected) {
        boolean actual = PerfectBlockWindow.isWithinWindow(hitTick, startTick, window);
        check(name + " (期望 " + expected + "，实际 " + actual + ")", actual == expected);
    }

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("  PASS  " + name);
        } else {
            failed++;
            System.out.println("  FAIL  " + name);
        }
    }
}
