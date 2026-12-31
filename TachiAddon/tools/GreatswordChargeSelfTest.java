import com.hm.tachiaddon.compat.GreatswordChargeLogic;
import com.hm.tachiaddon.compat.GreatswordChargeLogic.ParryResult;

/**
 * 大剑蓄力斩纯逻辑断言（零 Minecraft 依赖）。
 *
 * <pre>
 * javac -encoding UTF-8 -d out tools/GreatswordChargeSelfTest.java ^
 *       src/main/java/com/hm/tachiaddon/compat/GreatswordChargeLogic.java
 * java -Dfile.encoding=UTF-8 -cp out GreatswordChargeSelfTest
 * </pre>
 *
 * 退出码 = 失败条数。
 */
public final class GreatswordChargeSelfTest {

    private static int passed;
    private static int failed;

    public static void main(String[] args) {
        constants();
        stageBoundaries();
        effectiveLevels();
        allMultipliers();
        mergeRules();
        abnormalBounds();
        slashFovCurve();

        System.out.println("SELFCHECK " + (failed == 0 ? "OK" : "FAILED") + ": " + passed + " passed, "
                + failed + " failed");
        System.exit(failed);
    }

    /** 常量：4t 进入一蓄、15t 二蓄、30t 三蓄；招架加成 0/1/2。 */
    private static void constants() {
        check("CHARGE_START_TICKS == 4", GreatswordChargeLogic.CHARGE_START_TICKS, 4);
        check("STAGE_2_TICKS == 15", GreatswordChargeLogic.STAGE_2_TICKS, 15);
        check("STAGE_3_TICKS == 30", GreatswordChargeLogic.STAGE_3_TICKS, 30);
        check("ParryResult.NONE.bonus == 0", ParryResult.NONE.bonus(), 0);
        check("ParryResult.NORMAL.bonus == 1", ParryResult.NORMAL.bonus(), 1);
        check("ParryResult.PERFECT.bonus == 2", ParryResult.PERFECT.bonus(), 2);
    }

    /** 阶段时间边界：<0 -> 0，0..14 -> 1，15..29 -> 2，>=30 -> 3。 */
    private static void stageBoundaries() {
        check("tick=-1 -> 0", GreatswordChargeLogic.stageForTicks(-1), 0);
        check("tick=Integer.MIN_VALUE -> 0", GreatswordChargeLogic.stageForTicks(Integer.MIN_VALUE), 0);
        check("tick=0 -> 1", GreatswordChargeLogic.stageForTicks(0), 1);
        check("tick=1 -> 1", GreatswordChargeLogic.stageForTicks(1), 1);
        check("tick=3 -> 1", GreatswordChargeLogic.stageForTicks(3), 1);
        check("tick=4（进入一蓄）-> 1", GreatswordChargeLogic.stageForTicks(4), 1);
        check("tick=14 -> 1", GreatswordChargeLogic.stageForTicks(14), 1);
        check("tick=15（二蓄门槛）-> 2", GreatswordChargeLogic.stageForTicks(15), 2);
        check("tick=29 -> 2", GreatswordChargeLogic.stageForTicks(29), 2);
        check("tick=30（三蓄门槛）-> 3", GreatswordChargeLogic.stageForTicks(30), 3);
        check("tick=31 -> 3", GreatswordChargeLogic.stageForTicks(31), 3);
        check("tick=Integer.MAX_VALUE -> 3", GreatswordChargeLogic.stageForTicks(Integer.MAX_VALUE), 3);
    }

    /** 全部 9 种 (stage 1..3) x (NONE/NORMAL/PERFECT) 的有效阶位。 */
    private static void effectiveLevels() {
        int[] stages = {1, 2, 3};
        ParryResult[] parries = {ParryResult.NONE, ParryResult.NORMAL, ParryResult.PERFECT};
        int[][] expected = {
                {1, 2, 3},
                {2, 3, 4},
                {3, 4, 5}
        };
        for (int s = 0; s < stages.length; s++) {
            for (int p = 0; p < parries.length; p++) {
                check("effectiveLevel(stage=" + stages[s] + ", parry=" + parries[p] + ")",
                        GreatswordChargeLogic.effectiveLevel(stages[s], parries[p]), expected[s][p]);
            }
        }
    }

    /** 全部 9 种倍率：1.2 / 1.4 / 1.6 / 1.8 / 2.0，严格字面量相等。 */
    private static void allMultipliers() {
        int[] stages = {1, 2, 3};
        ParryResult[] parries = {ParryResult.NONE, ParryResult.NORMAL, ParryResult.PERFECT};
        float[][] expected = {
                {1.2F, 1.4F, 1.6F},
                {1.4F, 1.6F, 1.8F},
                {1.6F, 1.8F, 2.0F}
        };
        for (int s = 0; s < stages.length; s++) {
            for (int p = 0; p < parries.length; p++) {
                check("multiplier(stage=" + stages[s] + ", parry=" + parries[p] + ")",
                        GreatswordChargeLogic.multiplier(stages[s], parries[p]), expected[s][p]);
            }
        }
        check("一蓄无招架 = 1.2F", GreatswordChargeLogic.multiplier(1, ParryResult.NONE), 1.2F);
        check("二蓄普通招架 = 1.6F", GreatswordChargeLogic.multiplier(2, ParryResult.NORMAL), 1.6F);
        check("三蓄完美招架 = 2.0F", GreatswordChargeLogic.multiplier(3, ParryResult.PERFECT), 2.0F);
    }

    /** 招架合并：完美优先、只升不降、不叠加；null 按 NONE。 */
    private static void mergeRules() {
        check("NONE+NONE = NONE", GreatswordChargeLogic.mergeParry(ParryResult.NONE, ParryResult.NONE),
                ParryResult.NONE);
        check("NONE+NORMAL = NORMAL", GreatswordChargeLogic.mergeParry(ParryResult.NONE, ParryResult.NORMAL),
                ParryResult.NORMAL);
        check("NORMAL+NONE = NORMAL", GreatswordChargeLogic.mergeParry(ParryResult.NORMAL, ParryResult.NONE),
                ParryResult.NORMAL);
        check("NORMAL+NORMAL = NORMAL", GreatswordChargeLogic.mergeParry(ParryResult.NORMAL, ParryResult.NORMAL),
                ParryResult.NORMAL);
        check("NONE+PERFECT = PERFECT", GreatswordChargeLogic.mergeParry(ParryResult.NONE, ParryResult.PERFECT),
                ParryResult.PERFECT);
        check("NORMAL+PERFECT = PERFECT", GreatswordChargeLogic.mergeParry(ParryResult.NORMAL, ParryResult.PERFECT),
                ParryResult.PERFECT);
        check("PERFECT+NORMAL = PERFECT（不降级）",
                GreatswordChargeLogic.mergeParry(ParryResult.PERFECT, ParryResult.NORMAL), ParryResult.PERFECT);
        check("PERFECT+PERFECT = PERFECT",
                GreatswordChargeLogic.mergeParry(ParryResult.PERFECT, ParryResult.PERFECT), ParryResult.PERFECT);
        check("PERFECT+NONE = PERFECT",
                GreatswordChargeLogic.mergeParry(ParryResult.PERFECT, ParryResult.NONE), ParryResult.PERFECT);
        check("null+NORMAL = NORMAL", GreatswordChargeLogic.mergeParry(null, ParryResult.NORMAL),
                ParryResult.NORMAL);
        check("null+PERFECT = PERFECT", GreatswordChargeLogic.mergeParry(null, ParryResult.PERFECT),
                ParryResult.PERFECT);
        check("NORMAL+null = NORMAL", GreatswordChargeLogic.mergeParry(ParryResult.NORMAL, null),
                ParryResult.NORMAL);
        check("null+null = NONE", GreatswordChargeLogic.mergeParry(null, null), ParryResult.NONE);

        ParryResult repeatedNormal = GreatswordChargeLogic.mergeParry(
                GreatswordChargeLogic.mergeParry(
                        GreatswordChargeLogic.mergeParry(ParryResult.NONE, ParryResult.NORMAL),
                        ParryResult.NORMAL),
                ParryResult.NORMAL);
        check("连续三次普通招架：仍为 NORMAL（不叠加）", repeatedNormal, ParryResult.NORMAL);

        ParryResult upgraded = GreatswordChargeLogic.mergeParry(
                GreatswordChargeLogic.mergeParry(repeatedNormal, ParryResult.PERFECT), ParryResult.NORMAL);
        check("普通→完美→普通：仍为 PERFECT（只升不降）", upgraded, ParryResult.PERFECT);

        check("三蓄连续完美招架：倍率仍封顶 2.0F（不叠加）",
                GreatswordChargeLogic.multiplier(3,
                        GreatswordChargeLogic.mergeParry(
                                GreatswordChargeLogic.mergeParry(ParryResult.PERFECT, ParryResult.PERFECT),
                                ParryResult.PERFECT)),
                2.0F);
        check("一蓄连续完美招架：倍率仍为 1.6F（不叠加）",
                GreatswordChargeLogic.multiplier(1,
                        GreatswordChargeLogic.mergeParry(
                                GreatswordChargeLogic.mergeParry(ParryResult.PERFECT, ParryResult.PERFECT),
                                ParryResult.PERFECT)),
                1.6F);
    }

    /** 异常边界：stage<=0 / 超上界 / parry=null。 */
    private static void abnormalBounds() {
        check("stage=0 倍率 1.0F", GreatswordChargeLogic.multiplier(0, ParryResult.NONE), 1.0F);
        check("stage=0 + 完美招架 仍 1.0F", GreatswordChargeLogic.multiplier(0, ParryResult.PERFECT), 1.0F);
        check("stage=-1 倍率 1.0F", GreatswordChargeLogic.multiplier(-1, ParryResult.PERFECT), 1.0F);
        check("stage=Integer.MIN_VALUE 倍率 1.0F",
                GreatswordChargeLogic.multiplier(Integer.MIN_VALUE, ParryResult.PERFECT), 1.0F);
        check("effectiveLevel(stage=0) = 0", GreatswordChargeLogic.effectiveLevel(0, ParryResult.PERFECT), 0);
        check("effectiveLevel(stage=-5) = 0", GreatswordChargeLogic.effectiveLevel(-5, ParryResult.PERFECT), 0);
        check("stage=4 钳制为 3（effectiveLevel=3）",
                GreatswordChargeLogic.effectiveLevel(4, ParryResult.NONE), 3);
        check("stage=4 倍率按三蓄基准 1.6F", GreatswordChargeLogic.multiplier(4, ParryResult.NONE), 1.6F);
        check("stage=Integer.MAX_VALUE 钳制为 3",
                GreatswordChargeLogic.effectiveLevel(Integer.MAX_VALUE, ParryResult.NONE), 3);
        check("stage=99 + 完美：effectiveLevel 封顶 5",
                GreatswordChargeLogic.effectiveLevel(99, ParryResult.PERFECT), 5);
        check("stage=99 + 完美：倍率封顶 2.0F",
                GreatswordChargeLogic.multiplier(99, ParryResult.PERFECT), 2.0F);
        check("stage=3 + parry=null 视作 NONE -> 1.6F", GreatswordChargeLogic.multiplier(3, null), 1.6F);
        check("stage=2 + parry=null -> 1.4F", GreatswordChargeLogic.multiplier(2, null), 1.4F);
    }

    private static void slashFovCurve() {
        check("FOV 0.00s 保持 1.0", Math.abs(GreatswordChargeLogic.slashFovMultiplier(0.0F) - 1.0D) < 1.0E-6D, true);
        check("FOV 0.28s 起跳前仍 1.0", Math.abs(GreatswordChargeLogic.slashFovMultiplier(0.28F) - 1.0D) < 1.0E-6D, true);
        check("FOV 0.53s 空中慢放中段明显拉近", GreatswordChargeLogic.slashFovMultiplier(0.53F) < 0.90D, true);
        check("FOV 0.78s 慢放顶点达最深拉近 0.76", Math.abs(GreatswordChargeLogic.slashFovMultiplier(0.78F) - 0.76D) < 1.0E-6D, true);
        check("FOV 1.00s 砸地瞬间外弹至 1.06", Math.abs(GreatswordChargeLogic.slashFovMultiplier(1.00F) - 1.06D) < 1.0E-6D, true);
        check("FOV 1.33s 收势恢复 1.0", Math.abs(GreatswordChargeLogic.slashFovMultiplier(1.33F) - 1.0D) < 1.0E-6D, true);
        check("FOV NaN 兜底 1.0", Math.abs(GreatswordChargeLogic.slashFovMultiplier(Float.NaN) - 1.0D) < 1.0E-6D, true);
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
