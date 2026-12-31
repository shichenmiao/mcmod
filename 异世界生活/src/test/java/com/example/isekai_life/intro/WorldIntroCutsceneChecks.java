package com.example.isekai_life.intro;

import com.example.isekai_life.intro.WorldIntroCutsceneMath.FrameState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 「首次进入世界的苏醒过场」数学层断言——零 MC / Forge 依赖，与 {@code CameraTransitionChecks}
 * 同一套「纯 Java main + 返回失败条数」的执行器。
 *
 * <p>覆盖：常量口径、缓动函数端点/钳制、tick&lt;=0 与 tick&gt;=TOTAL_TICKS 的精确边界、黑屏缓冲、
 * 睁眼与一次眨眼（65% → 35% → 100%）、左看停顿与右看、低头抬手端详、回正与 HUD 渐显、全程值域。</p>
 */
public final class WorldIntroCutsceneChecks {

    private static final double EPS = 1.0E-6D;
    private static final float FLOAT_EPS = 1.0E-3F;
    private static final float ANGLE_EPS = 1.0E-2F;
    private static final List<String> FAILURES = new ArrayList<>();
    private static int total = 0;

    private WorldIntroCutsceneChecks() {
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        FAILURES.clear();
        total = 0;

        System.out.println("=== 异世界生活 · 首次苏醒过场 · 数学层自检 ===");

        checkConstants();
        checkEasingHelpers();
        checkStartBoundary();
        checkBlackout();
        checkEyelidBlink();
        checkLookAround();
        checkLookDownAndHands();
        checkReturnAndTerminal();
        checkRangeAndContinuity();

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
    // 常量与缓动工具
    // ==================================================================

    private static void checkConstants() {
        expect("TOTAL_TICKS = 112", 112.0D, WorldIntroCutsceneMath.TOTAL_TICKS);
        expect("SKIP_TICKS = 8", 8.0D, WorldIntroCutsceneMath.SKIP_TICKS);
        expect("PROTECTION_TICKS = 140", 140.0D, WorldIntroCutsceneMath.PROTECTION_TICKS);
        expect("总时长换算 = 5.6s", 5.6D, WorldIntroCutsceneMath.TOTAL_TICKS / 20.0D);
        expect("跳过时长换算 = 0.4s", 0.4D, WorldIntroCutsceneMath.SKIP_TICKS / 20.0D);
        isTrue("SKIP_TICKS < TOTAL_TICKS", WorldIntroCutsceneMath.SKIP_TICKS < WorldIntroCutsceneMath.TOTAL_TICKS);
    }

    private static void checkEasingHelpers() {
        expect("smoothstep(0) = 0", 0.0D, WorldIntroCutsceneMath.smoothstep(0.0D));
        expect("smoothstep(0.5) = 0.5", 0.5D, WorldIntroCutsceneMath.smoothstep(0.5D));
        expect("smoothstep(1) = 1", 1.0D, WorldIntroCutsceneMath.smoothstep(1.0D));
        expect("smoothstep(-1) 钳到 0", 0.0D, WorldIntroCutsceneMath.smoothstep(-1.0D));
        expect("smoothstep(2) 钳到 1", 1.0D, WorldIntroCutsceneMath.smoothstep(2.0D));
        expect("smoothstep(16,23,16) = 0", 0.0D, WorldIntroCutsceneMath.smoothstep(16.0D, 23.0D, 16.0D));
        expect("smoothstep(16,23,23) = 1", 1.0D, WorldIntroCutsceneMath.smoothstep(16.0D, 23.0D, 23.0D));
        expect("smoothstep(16,23,19.5) = 0.5", 0.5D, WorldIntroCutsceneMath.smoothstep(16.0D, 23.0D, 19.5D));

        expect("easeInOutCubic(0) = 0", 0.0D, WorldIntroCutsceneMath.easeInOutCubic(0.0D));
        expect("easeInOutCubic(0.25) = 0.0625", 0.0625D, WorldIntroCutsceneMath.easeInOutCubic(0.25D));
        expect("easeInOutCubic(0.5) = 0.5", 0.5D, WorldIntroCutsceneMath.easeInOutCubic(0.5D));
        expect("easeInOutCubic(0.75) = 0.9375", 0.9375D, WorldIntroCutsceneMath.easeInOutCubic(0.75D));
        expect("easeInOutCubic(1) = 1", 1.0D, WorldIntroCutsceneMath.easeInOutCubic(1.0D));
        expect("easeInOutCubic(-1) 钳到 0", 0.0D, WorldIntroCutsceneMath.easeInOutCubic(-1.0D));
        expect("easeInOutCubic(2) 钳到 1", 1.0D, WorldIntroCutsceneMath.easeInOutCubic(2.0D));
    }

    // ==================================================================
    // 起点 / 黑屏
    // ==================================================================

    private static void checkStartBoundary() {
        FrameState zero = WorldIntroCutsceneMath.sample(0.0D);
        expectFloat("tick=0 eyelidClosed = 1", 1.0F, zero.eyelidClosed(), FLOAT_EPS);
        expectFloat("tick=0 yawOffset = 0", 0.0F, zero.yawOffset(), FLOAT_EPS);
        expectFloat("tick=0 pitchOffset = 0", 0.0F, zero.pitchOffset(), FLOAT_EPS);
        expectFloat("tick=0 handsLift = 0", 0.0F, zero.handsLift(), FLOAT_EPS);
        expectFloat("tick=0 handsInspect = 0", 0.0F, zero.handsInspect(), FLOAT_EPS);
        expectFloat("tick=0 hudAlpha = 0", 0.0F, zero.hudAlpha(), FLOAT_EPS);

        FrameState negative = WorldIntroCutsceneMath.sample(-25.5D);
        expectFloat("tick<0 eyelidClosed = 1", 1.0F, negative.eyelidClosed(), FLOAT_EPS);
        expectFloat("tick<0 yawOffset = 0", 0.0F, negative.yawOffset(), FLOAT_EPS);
        expectFloat("tick<0 pitchOffset = 0", 0.0F, negative.pitchOffset(), FLOAT_EPS);
        expectFloat("tick<0 handsLift = 0", 0.0F, negative.handsLift(), FLOAT_EPS);
        expectFloat("tick<0 hudAlpha = 0", 0.0F, negative.hudAlpha(), FLOAT_EPS);
    }

    private static void checkBlackout() {
        for (double tick : new double[] {1.0D, 8.0D, 15.0D, 15.999D}) {
            FrameState frame = WorldIntroCutsceneMath.sample(tick);
            String at = "tick=" + fmt(tick);
            expectFloat(at + " 黑屏：eyelidClosed = 1", 1.0F, frame.eyelidClosed(), FLOAT_EPS);
            expectFloat(at + " 黑屏：yawOffset = 0", 0.0F, frame.yawOffset(), FLOAT_EPS);
            expectFloat(at + " 黑屏：pitchOffset = 0", 0.0F, frame.pitchOffset(), FLOAT_EPS);
            expectFloat(at + " 黑屏：handsLift = 0", 0.0F, frame.handsLift(), FLOAT_EPS);
            expectFloat(at + " 黑屏：hudAlpha = 0", 0.0F, frame.hudAlpha(), FLOAT_EPS);
        }
    }

    // ==================================================================
    // 睁眼 + 一次眨眼
    // ==================================================================

    private static void checkEyelidBlink() {
        expectFloat("16 tick 开始睁眼前仍全闭", 1.0F, WorldIntroCutsceneMath.sample(16.0D).eyelidClosed(), FLOAT_EPS);
        expectFloat("23 tick 睁到 65%（闭合度 0.35）", 0.35F,
                WorldIntroCutsceneMath.sample(23.0D).eyelidClosed(), FLOAT_EPS);
        expectFloat("25 tick 眯眼途中闭合度 0.50", 0.5F,
                WorldIntroCutsceneMath.sample(25.0D).eyelidClosed(), FLOAT_EPS);
        expectFloat("27 tick 眯回只剩 35% 睁开（闭合度 0.65）", 0.65F,
                WorldIntroCutsceneMath.sample(27.0D).eyelidClosed(), FLOAT_EPS);
        expectFloat("36 tick 完全睁开（闭合度 0）", 0.0F,
                WorldIntroCutsceneMath.sample(36.0D).eyelidClosed(), FLOAT_EPS);

        isTrue("16~23 睁眼阶段闭合度单调下降",
                WorldIntroCutsceneMath.sample(18.0D).eyelidClosed()
                        > WorldIntroCutsceneMath.sample(20.0D).eyelidClosed()
                        && WorldIntroCutsceneMath.sample(20.0D).eyelidClosed()
                        > WorldIntroCutsceneMath.sample(22.0D).eyelidClosed());
        isTrue("23~27 眯眼阶段闭合度单调上升",
                WorldIntroCutsceneMath.sample(23.0D).eyelidClosed()
                        < WorldIntroCutsceneMath.sample(25.0D).eyelidClosed()
                        && WorldIntroCutsceneMath.sample(25.0D).eyelidClosed()
                        < WorldIntroCutsceneMath.sample(27.0D).eyelidClosed());
        isTrue("27~36 完全睁开阶段闭合度单调下降",
                WorldIntroCutsceneMath.sample(27.0D).eyelidClosed()
                        > WorldIntroCutsceneMath.sample(31.0D).eyelidClosed()
                        && WorldIntroCutsceneMath.sample(31.0D).eyelidClosed()
                        > WorldIntroCutsceneMath.sample(35.0D).eyelidClosed());
        isTrue("36 tick 之后眼睑保持全开（45/66/96 均为 0）",
                WorldIntroCutsceneMath.sample(45.0D).eyelidClosed() == 0.0F
                        && WorldIntroCutsceneMath.sample(66.0D).eyelidClosed() == 0.0F
                        && WorldIntroCutsceneMath.sample(96.0D).eyelidClosed() == 0.0F);
    }

    // ==================================================================
    // 环顾：左看停顿 → 右看
    // ==================================================================

    private static void checkLookAround() {
        FrameState leftHalf = WorldIntroCutsceneMath.sample(41.0D);
        expectAngle("41 tick 左看途中 yaw = -25°（缓入缓出中点）", -25.0F, leftHalf.yawOffset());
        expectAngle("41 tick 左看途中 pitch = -2°（缓入缓出中点）", -2.0F, leftHalf.pitchOffset());

        FrameState left = WorldIntroCutsceneMath.sample(46.0D);
        expectAngle("46 tick 左看到位 yaw = -50°", -50.0F, left.yawOffset());
        expectAngle("46 tick 左看到位 pitch = -4°", -4.0F, left.pitchOffset());
        FrameState leftHold = WorldIntroCutsceneMath.sample(49.0D);
        expectAngle("46~50 左侧停顿 yaw 保持 -50°", -50.0F, leftHold.yawOffset());
        expectAngle("46~50 左侧停顿 pitch 保持 -4°", -4.0F, leftHold.pitchOffset());

        FrameState rightHalf = WorldIntroCutsceneMath.sample(57.0D);
        expectAngle("57 tick 转向右途中 yaw = +1°（缓入缓出中点）", 1.0F, rightHalf.yawOffset());
        expectAngle("57 tick 转向右途中 pitch = -1°（缓入缓出中点）", -1.0F, rightHalf.pitchOffset());

        FrameState right = WorldIntroCutsceneMath.sample(64.0D);
        expectAngle("64 tick 右看到位 yaw = +52°", 52.0F, right.yawOffset());
        expectAngle("64 tick 右看到位 pitch = +2°", 2.0F, right.pitchOffset());
        FrameState rightHold = WorldIntroCutsceneMath.sample(65.5D);
        expectAngle("64~66 右侧短暂停顿 yaw 保持 +52°", 52.0F, rightHold.yawOffset());
        expectAngle("64~66 右侧短暂停顿 pitch 保持 +2°", 2.0F, rightHold.pitchOffset());
    }

    // ==================================================================
    // 低头看自己 + 抬手端详
    // ==================================================================

    private static void checkLookDownAndHands() {
        FrameState at66 = WorldIntroCutsceneMath.sample(66.0D);
        expectAngle("66 tick 低头起点 yaw 仍为 +52°", 52.0F, at66.yawOffset());
        expectAngle("66 tick 低头起点 pitch 仍为 +2°", 2.0F, at66.pitchOffset());
        expectFloat("66 tick 双手尚未抬起", 0.0F, at66.handsLift(), FLOAT_EPS);
        expectFloat("66 tick handsInspect = 0", 0.0F, at66.handsInspect(), FLOAT_EPS);
        expectFloat("66 tick hudAlpha 仍为 0", 0.0F, at66.hudAlpha(), FLOAT_EPS);

        FrameState at76 = WorldIntroCutsceneMath.sample(76.0D);
        isTrue("76 tick 已抬起过半（0.5 < handsLift < 1）",
                at76.handsLift() > 0.5F && at76.handsLift() < 1.0F);
        isTrue("76 tick 低头途中 pitch 位于 +2° 与 +40° 之间",
                at76.pitchOffset() > 2.0F && at76.pitchOffset() < 40.0F);
        isTrue("76 tick yaw 仍在向 0° 回正途中", at76.yawOffset() > 0.0F && at76.yawOffset() < 52.0F);

        FrameState at84 = WorldIntroCutsceneMath.sample(84.0D);
        expectAngle("84 tick yaw 已回到 0°", 0.0F, at84.yawOffset());
        expectFloat("84 tick handsLift 抬满 = 1", 1.0F, at84.handsLift(), FLOAT_EPS);
        isTrue("84 tick handsInspect 正在端详（0 < inspect < 1）",
                at84.handsInspect() > 0.0F && at84.handsInspect() < 1.0F);

        FrameState at86 = WorldIntroCutsceneMath.sample(86.0D);
        expectAngle("86 tick 低头到位 pitch = +40°", 40.0F, at86.pitchOffset());
        expectAngle("86 tick yaw 保持 0°", 0.0F, at86.yawOffset());

        FrameState at92 = WorldIntroCutsceneMath.sample(92.0D);
        expectAngle("92 tick yaw 保持 0°", 0.0F, at92.yawOffset());
        expectAngle("92 tick pitch 保持 +40°", 40.0F, at92.pitchOffset());
        expectFloat("92 tick handsLift = 1", 1.0F, at92.handsLift(), FLOAT_EPS);
        expectFloat("92 tick handsInspect 到位 = 1", 1.0F, at92.handsInspect(), FLOAT_EPS);
        expectFloat("92 tick hudAlpha 仍为 0", 0.0F, at92.hudAlpha(), FLOAT_EPS);

        FrameState at96 = WorldIntroCutsceneMath.sample(96.0D);
        expectAngle("96 tick yaw = 0°", 0.0F, at96.yawOffset());
        expectAngle("96 tick pitch = +40°", 40.0F, at96.pitchOffset());
        expectFloat("96 tick handsLift = 1", 1.0F, at96.handsLift(), FLOAT_EPS);
        expectFloat("96 tick handsInspect = 1", 1.0F, at96.handsInspect(), FLOAT_EPS);
        expectFloat("96 tick hudAlpha = 0", 0.0F, at96.hudAlpha(), FLOAT_EPS);
    }

    // ==================================================================
    // 回正、HUD 渐显与终点归零
    // ==================================================================

    private static void checkReturnAndTerminal() {
        FrameState mid = WorldIntroCutsceneMath.sample(104.0D);
        expectAngle("104 tick 回正途中 yaw = 0°", 0.0F, mid.yawOffset());
        expectAngle("104 tick 回正途中 pitch = +20°", 20.0F, mid.pitchOffset());
        expectFloat("104 tick handsLift = 0.5", 0.5F, mid.handsLift(), FLOAT_EPS);
        expectFloat("104 tick handsInspect = 0.5", 0.5F, mid.handsInspect(), FLOAT_EPS);
        expectFloat("104 tick hudAlpha = 0.5", 0.5F, mid.hudAlpha(), FLOAT_EPS);

        FrameState beforeEnd = WorldIntroCutsceneMath.sample(110.0D);
        isTrue("110 tick pitch 已接近 0 但尚未归零",
                beforeEnd.pitchOffset() > 0.0F && beforeEnd.pitchOffset() < 1.5F);
        isTrue("110 tick 双手已接近放下但尚未归零",
                beforeEnd.handsLift() > 0.0F && beforeEnd.handsLift() < 0.05F);
        isTrue("110 tick HUD 已接近显示但尚未到 1",
                beforeEnd.hudAlpha() > 0.95F && beforeEnd.hudAlpha() < 1.0F);

        for (double tick : new double[] {112.0D, 120.0D, 500.0D}) {
            FrameState end = WorldIntroCutsceneMath.sample(tick);
            String at = "tick=" + fmt(tick) + " 终点";
            expectFloat(at + " eyelidClosed = 0", 0.0F, end.eyelidClosed(), FLOAT_EPS);
            expectFloat(at + " yawOffset = 0", 0.0F, end.yawOffset(), FLOAT_EPS);
            expectFloat(at + " pitchOffset = 0", 0.0F, end.pitchOffset(), FLOAT_EPS);
            expectFloat(at + " handsLift = 0", 0.0F, end.handsLift(), FLOAT_EPS);
            expectFloat(at + " handsInspect = 0", 0.0F, end.handsInspect(), FLOAT_EPS);
            expectFloat(at + " hudAlpha = 1", 1.0F, end.hudAlpha(), FLOAT_EPS);
        }
    }

    // ==================================================================
    // 全程值域 / 有限性
    // ==================================================================

    private static void checkRangeAndContinuity() {
        boolean finite = true;
        boolean normalizedInRange = true;
        boolean anglesInRange = true;
        for (double tick = 0.0D; tick <= WorldIntroCutsceneMath.TOTAL_TICKS; tick += 0.25D) {
            FrameState frame = WorldIntroCutsceneMath.sample(tick);
            if (!Float.isFinite(frame.eyelidClosed()) || !Float.isFinite(frame.yawOffset())
                    || !Float.isFinite(frame.pitchOffset()) || !Float.isFinite(frame.handsLift())
                    || !Float.isFinite(frame.handsInspect()) || !Float.isFinite(frame.breathPhase())
                    || !Float.isFinite(frame.hudAlpha())) {
                finite = false;
                break;
            }
            if (frame.eyelidClosed() < -FLOAT_EPS || frame.eyelidClosed() > 1.0F + FLOAT_EPS
                    || frame.handsLift() < -FLOAT_EPS || frame.handsLift() > 1.0F + FLOAT_EPS
                    || frame.handsInspect() < -FLOAT_EPS || frame.handsInspect() > 1.0F + FLOAT_EPS
                    || frame.hudAlpha() < -FLOAT_EPS || frame.hudAlpha() > 1.0F + FLOAT_EPS) {
                normalizedInRange = false;
            }
            if (frame.yawOffset() < -50.0F - ANGLE_EPS || frame.yawOffset() > 52.0F + ANGLE_EPS
                    || frame.pitchOffset() < -4.0F - ANGLE_EPS || frame.pitchOffset() > 40.0F + ANGLE_EPS) {
                anglesInRange = false;
            }
        }
        isTrue("0~112 tick 全部字段有限（无 NaN / Inf）", finite);
        isTrue("0~112 tick 眼睑/抬手/端详/HUD 均落在 [0,1]", normalizedInRange);
        isTrue("0~112 tick yaw 落在 [-50°, +52°]、pitch 落在 [-4°, +40°]", anglesInRange);

        // 相邻 0.05 tick 采样的最大跳变：分段边界必须连续（各曲线在相邻段首尾值相等）。
        final double step = 0.05D;
        FrameState previous = WorldIntroCutsceneMath.sample(0.0D);
        float maxEyelidStep = 0.0F;
        float maxLiftStep = 0.0F;
        float maxInspectStep = 0.0F;
        float maxHudStep = 0.0F;
        float maxYawStep = 0.0F;
        float maxPitchStep = 0.0F;
        for (double tick = step; tick <= WorldIntroCutsceneMath.TOTAL_TICKS + 1.0E-9D; tick += step) {
            FrameState current = WorldIntroCutsceneMath.sample(Math.min(tick, WorldIntroCutsceneMath.TOTAL_TICKS));
            maxEyelidStep = Math.max(maxEyelidStep, Math.abs(current.eyelidClosed() - previous.eyelidClosed()));
            maxLiftStep = Math.max(maxLiftStep, Math.abs(current.handsLift() - previous.handsLift()));
            maxInspectStep = Math.max(maxInspectStep, Math.abs(current.handsInspect() - previous.handsInspect()));
            maxHudStep = Math.max(maxHudStep, Math.abs(current.hudAlpha() - previous.hudAlpha()));
            maxYawStep = Math.max(maxYawStep, Math.abs(current.yawOffset() - previous.yawOffset()));
            maxPitchStep = Math.max(maxPitchStep, Math.abs(current.pitchOffset() - previous.pitchOffset()));
            previous = current;
        }
        isTrue("0~112 tick 分段连续：0.05 tick 内闭眼变化 < 0.02（实际 "
                + fmt(maxEyelidStep) + "）", maxEyelidStep < 0.02F);
        isTrue("0~112 tick 分段连续：0.05 tick 内抬手变化 < 0.02（实际 "
                + fmt(maxLiftStep) + "）", maxLiftStep < 0.02F);
        isTrue("0~112 tick 分段连续：0.05 tick 内端详变化 < 0.02（实际 "
                + fmt(maxInspectStep) + "）", maxInspectStep < 0.02F);
        isTrue("0~112 tick 分段连续：0.05 tick 内 HUD 变化 < 0.02（实际 "
                + fmt(maxHudStep) + "）", maxHudStep < 0.02F);
        isTrue("0~112 tick 分段连续：0.05 tick 内 yaw 变化 < 1.5°（实际 "
                + fmt(maxYawStep) + "）", maxYawStep < 1.5F);
        isTrue("0~112 tick 分段连续：0.05 tick 内 pitch 变化 < 1.0°（实际 "
                + fmt(maxPitchStep) + "）", maxPitchStep < 1.0F);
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

    private static void expectFloat(String name, float expected, float actual, float eps) {
        total++;
        if (Float.isFinite(actual) && Math.abs(expected - actual) <= eps) {
            pass(name + "  [期望 " + fmt(expected) + "，实际 " + fmt(actual) + "]");
        } else {
            fail(name + "  [期望 " + fmt(expected) + "，实际 " + fmt(actual) + "]");
        }
    }

    private static void expectAngle(String name, float expected, float actual) {
        total++;
        if (Float.isFinite(actual) && Math.abs(expected - actual) <= ANGLE_EPS) {
            pass(name + "  [期望 " + fmt(expected) + "°，实际 " + fmt(actual) + "°]");
        } else {
            fail(name + "  [期望 " + fmt(expected) + "°，实际 " + fmt(actual) + "°]");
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
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
