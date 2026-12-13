package com.example.isekai_life.skill;

import java.util.ArrayList;
import java.util.List;

/**
 * Boss 过场拉镜的数学层断言——<b>零 MC / Forge 依赖</b>，与 {@code BerserkerMathChecks} 同一套
 * 「纯 Java main + 返回失败数」的执行器（本机路径含中文，Gradle 的 JUnit Test worker 起不来，
 * 所以不用 JUnit）。
 *
 * <p>由 Wave 2 统一挂进 {@code SelfCheck}：{@code failures += CameraTransitionChecks.run();}</p>
 *
 * <h2>每条断言挡的是什么</h2>
 * <ul>
 *   <li>缓动端点 / 单调性 —— 端点不归零会让 t=1 时镜头差一点点没落位，收尾"抖一下"；</li>
 *   <li>角度最短弧 —— 170° → -170° 直接数值插值会经过 0°，镜头当场转半圈；</li>
 *   <li>单步跳变上限 —— 就算公式对，只要某一段导数过大，60 帧里也会看到"闪一下"；</li>
 *   <li>时长钳制 —— 外部 Boss 模组传 0 或 200 时不能把过场拖成定格。</li>
 * </ul>
 */
public final class CameraTransitionChecks {

    private static final double EPS = 1.0E-6D;

    /** 角度容差（度）：0.01° 在 4K 上都是一个像素以内，足够严。 */
    private static final float ANGLE_EPS = 1.0E-2F;

    private static final List<String> FAILURES = new ArrayList<>();
    private static int total = 0;

    private CameraTransitionChecks() {
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        FAILURES.clear();
        total = 0;

        System.out.println("=== 异世界生活 · Boss 过场拉镜 · 数学层自检 ===");

        checkConstants();
        checkEaseOutCubicEndpoints();
        checkEaseOutCubicClamps();
        checkEaseOutCubicMidpoint();
        checkEaseOutCubicMonotonic();
        checkLerp();
        checkLerpFollowsEasing();
        checkLerpAngleShortestPath();
        checkLerpAngleDoesNotGoLongWay();
        checkLerpAngleOtherCrossings();
        checkLerpAngleNoStepJump();
        checkWrapDegreesMatchesVanilla();
        checkClampDuration();
        checkSkipShorterThanStandard();

        System.out.println("----------------------------------------");
        if (FAILURES.isEmpty()) {
            System.out.println("SELFCHECK OK: " + total + " 条断言全部通过");
            return 0;
        }
        System.out.println("SELFCHECK FAILED: " + FAILURES.size() + " / " + total + " 条断言失败");
        for (String failure : FAILURES) {
            System.out.println("  FAIL " + failure);
        }
        return FAILURES.size();
    }

    // ==================================================================
    // 常量口径
    // ==================================================================

    /** 标准时长必须是 1.0s，且落在 0.8s~1.2s 的验收区间里。 */
    private static void checkConstants() {
        expect("STANDARD_TICKS = 20", 20.0D, CameraTransitionMath.STANDARD_TICKS);
        expect("MIN_TICKS = 16（0.8s）", 16.0D, CameraTransitionMath.MIN_TICKS);
        expect("MAX_TICKS = 24（1.2s）", 24.0D, CameraTransitionMath.MAX_TICKS);
        expect("SKIP_TICKS = 8（0.4s）", 8.0D, CameraTransitionMath.SKIP_TICKS);
        expect("PROTECTION_TICKS = 10（0.5s）", 10.0D, CameraTransitionMath.PROTECTION_TICKS);

        double standardSeconds = CameraTransitionMath.STANDARD_TICKS / 20.0D;
        expect("标准时长换算 = 1.0s", 1.0D, standardSeconds);
        isTrue("标准时长在 0.8s~1.2s 验收区间内",
                standardSeconds >= 0.8D && standardSeconds <= 1.2D);
        isTrue("MIN <= STANDARD <= MAX",
                CameraTransitionMath.MIN_TICKS <= CameraTransitionMath.STANDARD_TICKS
                        && CameraTransitionMath.STANDARD_TICKS <= CameraTransitionMath.MAX_TICKS);
    }

    // ==================================================================
    // easeOutCubic
    // ==================================================================

    /** t=0 必须严格是 0，t=1 必须严格是 1——否则收尾处镜头差一截。 */
    private static void checkEaseOutCubicEndpoints() {
        expect("easeOutCubic(0) = 0", 0.0D, CameraTransitionMath.easeOutCubic(0.0D));
        expect("easeOutCubic(1) = 1", 1.0D, CameraTransitionMath.easeOutCubic(1.0D));
    }

    /** 越界的 t 必须被钳制，不能外推出 <0 或 >1（partialTick 会给出 0.9999~1.0001 这种值）。 */
    private static void checkEaseOutCubicClamps() {
        expect("easeOutCubic(-0.5) 钳到 0", 0.0D, CameraTransitionMath.easeOutCubic(-0.5D));
        expect("easeOutCubic(1.5) 钳到 1", 1.0D, CameraTransitionMath.easeOutCubic(1.5D));
        expect("easeOutCubic(-12.0) 钳到 0", 0.0D, CameraTransitionMath.easeOutCubic(-12.0D));
    }

    /** 三次缓出在 0.5 处是 0.875，不是 0.5——这是"跟手"的数学来源。 */
    private static void checkEaseOutCubicMidpoint() {
        expect("easeOutCubic(0.5) = 0.875", 0.875D, CameraTransitionMath.easeOutCubic(0.5D));
        expect("easeOutCubic(0.25) = 1-(0.75)^3 = 0.578125",
                0.578125D, CameraTransitionMath.easeOutCubic(0.25D));
        expect("easeOutCubic(0.75) = 1-(0.25)^3 = 0.984375",
                0.984375D, CameraTransitionMath.easeOutCubic(0.75D));
    }

    /** 0→1 全程必须严格单调不减，且值域不越界（曲线算错最容易表现为"收尾回弹"）。 */
    private static void checkEaseOutCubicMonotonic() {
        int samples = 1000;
        double previous = -1.0D;
        boolean monotonic = true;
        boolean inRange = true;
        for (int i = 0; i <= samples; i++) {
            double t = i / (double) samples;
            double value = CameraTransitionMath.easeOutCubic(t);
            if (value < previous - EPS) {
                monotonic = false;
            }
            if (value < -EPS || value > 1.0D + EPS) {
                inRange = false;
            }
            previous = value;
        }
        isTrue("easeOutCubic 在 [0,1] 上单调不减", monotonic);
        isTrue("easeOutCubic 值域不越出 [0,1]", inRange);
    }

    // ==================================================================
    // lerp
    // ==================================================================

    private static void checkLerp() {
        expect("lerp(0,10,0) = 0", 0.0D, CameraTransitionMath.lerp(0.0D, 10.0D, 0.0D));
        expect("lerp(0,10,1) = 10", 10.0D, CameraTransitionMath.lerp(0.0D, 10.0D, 1.0D));
        expect("lerp(-20,20,0.5) = 15（缓动后不是中点 0）",
                15.0D, CameraTransitionMath.lerp(-20.0D, 20.0D, 0.5D));
        expect("lerp 越界 t=-1 钳到起点", 0.0D, CameraTransitionMath.lerp(0.0D, 10.0D, -1.0D));
        expect("lerp 越界 t=2 钳到终点", 10.0D, CameraTransitionMath.lerp(0.0D, 10.0D, 2.0D));
        expect("起点=终点时不产生偏移", 7.5D, CameraTransitionMath.lerp(7.5D, 7.5D, 0.5D));
    }

    /** lerp 必须走缓动：t=0.5 时应走完 87.5%，而不是 50%。 */
    private static void checkLerpFollowsEasing() {
        expect("lerp(0,100,0.5) = 87.5（前快后慢）",
                87.5D, CameraTransitionMath.lerp(0.0D, 100.0D, 0.5D));
        expect("lerp(0,100,0.25) = 57.8125",
                57.8125D, CameraTransitionMath.lerp(0.0D, 100.0D, 0.25D));
    }

    // ==================================================================
    // 角度插值：最短弧（本组最重要）
    // ==================================================================

    /**
     * 170° → -170°：最短弧只差 20°，中位点应落在 ±180° 附近（约 187.5°），
     * <b>绝不能经过 0°</b>。
     */
    private static void checkLerpAngleShortestPath() {
        float start = 170.0F;
        float end = -170.0F;
        float middle = CameraTransitionMath.lerpAngleDegrees(start, end, 0.5D);

        // 缓动 0.875 × 最短增量 20° = 17.5°，170 + 17.5 = 187.5（与 -172.5 视觉等价）
        expectAngle("170°→-170° 的 t=0.5 落在 187.5°（±180 附近）", 187.5F, middle);
        isTrue("中点没有经过 0°（|wrap| 应 > 170，实际 " + fmtAngle(middle) + "）",
                Math.abs(CameraTransitionMath.wrapDegrees(middle)) > 170.0F);

        // 走错方向的话结果是 170 + (-340)×0.875 = -127.5。
        // 它与正确值 187.5 的最短角差恰好是 45°（315° → -45°），所以阈值取 40° 留余量。
        isTrue("没有走 -340° 的长路（与错误终点的角差应 > 40°，实际 "
                        + fmtAngle(Math.abs(CameraTransitionMath.wrapDegrees(middle - (-127.5F)))) + "°）",
                Math.abs(CameraTransitionMath.wrapDegrees(middle - (-127.5F))) > 40.0F);

        expectAngle("t=0 时等于起点", start, CameraTransitionMath.lerpAngleDegrees(start, end, 0.0D));
        // t=1 返回值可能是 190（等价于 -170），用角度差比较
        expectAngle("t=1 时与终点角等价", end,
                CameraTransitionMath.lerpAngleDegrees(start, end, 1.0D));
    }

    /** 反向跨越（-170 → 170）同样必须走最短弧，且不经过 0°。 */
    private static void checkLerpAngleDoesNotGoLongWay() {
        float middle = CameraTransitionMath.lerpAngleDegrees(-170.0F, 170.0F, 0.5D);
        // 最短增量 -20° → -170 + (-20)×0.875 = -187.5（与 172.5 等价）
        expectAngle("-170°→170° 的 t=0.5 落在 -187.5°", -187.5F, middle);
        isTrue("反向跨越也没有经过 0°",
                Math.abs(CameraTransitionMath.wrapDegrees(middle)) > 170.0F);
    }

    /** 其它常见跨越与普通场景（不跨 ±180 时应退化为"缓动 + 直线"）。 */
    private static void checkLerpAngleOtherCrossings() {
        // 179 → -179：只差 2°
        float tiny = CameraTransitionMath.lerpAngleDegrees(179.0F, -179.0F, 0.5D);
        expectAngle("179°→-179° 的 t=0.5 = 180.75°", 180.75F, tiny);

        // 普通区间：-30 → 30，增量 60，缓动 0.875 → 22.5
        expectAngle("-30°→30° 的 t=0.5 = 22.5°", 22.5F,
                CameraTransitionMath.lerpAngleDegrees(-30.0F, 30.0F, 0.5D));

        // 起点=终点：全程不动
        expectAngle("起点=终点时不产生旋转", 42.0F,
                CameraTransitionMath.lerpAngleDegrees(42.0F, 42.0F, 0.5D));

        // pitch 走同一条通道（俯仰不会跨 ±180，但必须能精确落位）
        expectAngle("pitch -40°→20° 的 t=0.5 = 12.5°", 12.5F,
                CameraTransitionMath.lerpAngleDegrees(-40.0F, 20.0F, 0.5D));
    }

    /**
     * 连续采样下相邻两帧的角度差必须足够小——60fps 下每帧 <1.5° 才不会看到"闪一下"。
     *
     * <p>缓出曲线的导数上界是 3（起点处），20° 跨越 / 20 tick 拉镜 → 单 tick 最大 3°；
     * 按 60fps 拆到帧级约 1°，所以 1.5° 的上限是"能过但不会放过真跳变"的口径。</p>
     */
    private static void checkLerpAngleNoStepJump() {
        float start = 170.0F;
        float end = -170.0F;
        int samples = 600;
        float previous = CameraTransitionMath.lerpAngleDegrees(start, end, 0.0D);
        float maxStep = 0.0F;
        for (int i = 1; i <= samples; i++) {
            double t = i / (double) samples;
            float value = CameraTransitionMath.lerpAngleDegrees(start, end, t);
            float step = Math.abs(CameraTransitionMath.wrapDegrees(value - previous));
            if (step > maxStep) {
                maxStep = step;
            }
            previous = value;
        }
        isTrue("170°→-170° 相邻采样最大跳变 " + fmtAngle(maxStep) + "° < 1.5°",
                maxStep < 1.5F);
    }

    // ==================================================================
    // wrapDegrees：与 Mth.wrapDegrees 逐值一致
    // ==================================================================

    private static void checkWrapDegreesMatchesVanilla() {
        expectAngle("wrapDegrees(0) = 0", 0.0F, CameraTransitionMath.wrapDegrees(0.0F));
        expectAngle("wrapDegrees(180) = -180（原版边界）", -180.0F,
                CameraTransitionMath.wrapDegrees(180.0F));
        expectAngle("wrapDegrees(-180) = -180", -180.0F,
                CameraTransitionMath.wrapDegrees(-180.0F));
        expectAngle("wrapDegrees(190) = -170", -170.0F,
                CameraTransitionMath.wrapDegrees(190.0F));
        expectAngle("wrapDegrees(-190) = 170", 170.0F,
                CameraTransitionMath.wrapDegrees(-190.0F));
        expectAngle("wrapDegrees(540) = -180", -180.0F,
                CameraTransitionMath.wrapDegrees(540.0F));
        expectAngle("wrapDegrees(360) = 0", 0.0F,
                CameraTransitionMath.wrapDegrees(360.0F));
        expectAngle("wrapDegrees(-360) = 0", 0.0F,
                CameraTransitionMath.wrapDegrees(-360.0F));
        expectAngle("wrapDegrees(359.9) = -0.1", -0.1F,
                CameraTransitionMath.wrapDegrees(359.9F));
        expectAngle("wrapDegrees(-359.9) = 0.1", 0.1F,
                CameraTransitionMath.wrapDegrees(-359.9F));

        // 任意采样都必须落到 [-180, 180)
        boolean inRange = true;
        for (int i = -720; i <= 720; i++) {
            float wrapped = CameraTransitionMath.wrapDegrees(i * 0.5F);
            if (wrapped < -180.0F || wrapped >= 180.0F) {
                inRange = false;
                break;
            }
        }
        isTrue("任意采样 wrapDegrees 都落在 [-180, 180)", inRange);
    }

    // ==================================================================
    // 时长钳制
    // ==================================================================

    private static void checkClampDuration() {
        expect("标准 20 tick 原样通过", 20.0D,
                CameraTransitionMath.clampDuration(CameraTransitionMath.STANDARD_TICKS, false));
        expect("过短 10 tick 被抬到 MIN=16", 16.0D, CameraTransitionMath.clampDuration(10, false));
        expect("过短 0 tick 被抬到 MIN=16", 16.0D, CameraTransitionMath.clampDuration(0, false));
        expect("过长 30 tick 被压到 MAX=24", 24.0D, CameraTransitionMath.clampDuration(30, false));
        expect("极端 200 tick 被压到 MAX=24", 24.0D, CameraTransitionMath.clampDuration(200, false));
        expect("负数被抬到 MIN=16", 16.0D, CameraTransitionMath.clampDuration(-5, false));
        expect("边界 MIN 原样通过", 16.0D, CameraTransitionMath.clampDuration(16, false));
        expect("边界 MAX 原样通过", 24.0D, CameraTransitionMath.clampDuration(24, false));

        expect("跳过分支：20 tick → SKIP=8", 8.0D, CameraTransitionMath.clampDuration(20, true));
        expect("跳过分支：10 tick → 仍是 SKIP=8",
                8.0D, CameraTransitionMath.clampDuration(10, true));
        expect("跳过分支：200 tick → 仍是 SKIP=8",
                8.0D, CameraTransitionMath.clampDuration(200, true));
    }

    /** 快速收镜必须短于正常下界，否则"跳过"比不跳过还慢。 */
    private static void checkSkipShorterThanStandard() {
        isTrue("SKIP_TICKS < MIN_TICKS", CameraTransitionMath.SKIP_TICKS < CameraTransitionMath.MIN_TICKS);
        isTrue("SKIP_TICKS < STANDARD_TICKS",
                CameraTransitionMath.SKIP_TICKS < CameraTransitionMath.STANDARD_TICKS);
        expect("跳过时长换算 = 0.4s", 0.4D, CameraTransitionMath.SKIP_TICKS / 20.0D);
    }

    // ==================================================================
    // 断言工具（零依赖）
    // ==================================================================

    private static void expect(String name, double expected, double actual) {
        total++;
        if (Math.abs(expected - actual) <= EPS) {
            pass(name + "  [期望 " + fmt(expected) + "，实际 " + fmt(actual) + "]");
        } else {
            fail(name + "  [期望 " + fmt(expected) + "，实际 " + fmt(actual) + "]");
        }
    }

    /** 角度断言：用最短角差比较，所以 187.5° 与 -172.5° 视为相等。 */
    private static void expectAngle(String name, float expected, float actual) {
        total++;
        float diff = Math.abs(CameraTransitionMath.wrapDegrees(expected - actual));
        if (diff <= ANGLE_EPS) {
            pass(name + "  [期望 " + fmtAngle(expected) + "°，实际 " + fmtAngle(actual) + "°]");
        } else {
            fail(name + "  [期望 " + fmtAngle(expected) + "°，实际 " + fmtAngle(actual)
                    + "°，角差 " + fmtAngle(diff) + "°]");
        }
    }

    private static void isTrue(String name, boolean condition) {
        total++;
        if (condition) {
            pass(name);
        } else {
            fail(name);
        }
    }

    private static void pass(String message) {
        System.out.println("  [PASS] " + message);
    }

    private static void fail(String message) {
        FAILURES.add(message);
        System.out.println("  [FAIL] " + message);
    }

    private static String fmt(double value) {
        return String.format(java.util.Locale.ROOT, "%.4f", value);
    }

    private static String fmtAngle(float value) {
        return String.format(java.util.Locale.ROOT, "%.2f", value);
    }
}
