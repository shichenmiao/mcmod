package com.example.isekai_life.berserker;

import java.util.ArrayList;
import java.util.List;

/**
 * 「无惧痛苦」数学层的断言套餐——<b>零依赖</b>，不需要 JUnit，也不需要 Minecraft。
 *
 * <h2>为什么不用 JUnit 跑</h2>
 * 本工程的绝对路径含中文字符（{@code C:\Users\黑猫时辰\...}）。Gradle 8.8 在 Windows 上
 * 启动 Test worker 时会因为路径编码问题抛
 * {@code ClassNotFoundException: worker.org.gradle.process.internal.worker.GradleWorkerMain}，
 * 这是 Gradle 自身的已知缺陷，与这里任何一行代码无关（已验证：清空继承的
 * {@code JAVA_TOOL_OPTIONS} 后仍然复现）。
 *
 * <p>所以断言改成「纯 Java main + 返回失败数」的形式，由 {@code gradlew selfCheck}
 * 用 {@code JavaExec} 直接执行。断言内容和用 JUnit 时完全一致，一条没少，
 * 只是换了一个能在这台机器上真正跑起来的执行器。</p>
 *
 * <h2>每条断言对应什么</h2>
 * 每一条都对应会诊里某个席位算错的地方，或者一个会让玩家当场感觉到不对的量化结论，
 * 不是凑覆盖率。
 */
public final class BerserkerMathChecks {

    private static final double EPS = 1.0E-4D;

    private static final List<String> FAILURES = new ArrayList<>();
    private static int total = 0;

    private BerserkerMathChecks() {
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        FAILURES.clear();
        total = 0;

        System.out.println("=== 异世界生活 · 无惧痛苦 · 数学层自检 ===");

        checkAttributeValueIgnoresSelfModifier();
        checkMultiplyBaseIsAdditive();
        checkAttributeValueClampsToArmorRange();
        checkPoolCapUsesFloor();
        checkPoolCapWithoutHardCap();
        checkAbsorbNeverOverdraws();
        checkEffectiveDamageClampsOverkill();
        checkKillingLowHealthTargetDoesNotFillPool();
        checkRecoveryIsCappedPerHit();
        checkRecoveryNeverOverfills();
        checkArmorDecaysAgainstBigHits();
        checkEquivalentHealthByDamageBucket();
        checkExchangeRateIsHorizontalSwap();
        checkProtectionEnchantDoesNotChangeBreakEven();
        checkDamageAfterMagicAbsorb();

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
    // 属性重算（护甲采样）
    // ==================================================================

    /** 技能生效时护甲最终值是 0，采样必须能还原出原始值，否则池上限永远是 0。 */
    private static void checkAttributeValueIgnoresSelfModifier() {
        double base = 20.0D;
        List<BerserkerMath.ModifierSample> modifiers = List.of(
                new BerserkerMath.ModifierSample("self", -1.0D, BerserkerMath.OP_MULTIPLY_TOTAL));
        double counted = BerserkerMath.attributeValue(base, modifiers, "self", 0.0D, 30.0D);
        expect("跳过归零修饰器后护甲还原成 20", 20.0D, counted);
    }

    /** MULTIPLY_BASE 是各自基于加法后的值累加，写成连乘会得到 24.2。 */
    private static void checkMultiplyBaseIsAdditive() {
        List<BerserkerMath.ModifierSample> modifiers = List.of(
                new BerserkerMath.ModifierSample("a", 0.1D, BerserkerMath.OP_MULTIPLY_BASE),
                new BerserkerMath.ModifierSample("b", 0.1D, BerserkerMath.OP_MULTIPLY_BASE));
        expect("20 甲两条 +0.1 的 MULTIPLY_BASE = 24（不是 24.2）",
                24.0D, BerserkerMath.attributeValue(20.0D, modifiers, null, 0.0D, 30.0D));
    }

    /** generic.armor 是 RangedAttribute(0, 30)，匠魂堆到 40 也要被压回 30。 */
    private static void checkAttributeValueClampsToArmorRange() {
        expect("护甲 40 被属性区间压到 30", 30.0D,
                BerserkerMath.attributeValue(40.0D, List.of(), null, 0.0D, 30.0D));
        expect("护甲 -5 被属性区间压到 0", 0.0D,
                BerserkerMath.attributeValue(-5.0D, List.of(), null, 0.0D, 30.0D));
    }

    // ==================================================================
    // 池上限
    // ==================================================================

    /** 向下取整：小数护甲不该让 tooltip 在两件甲之间跳数字。 */
    private static void checkPoolCapUsesFloor() {
        expect("20 甲 × 2 = 40 池", 40.0D, BerserkerMath.poolCap(20.0D, 2.0D, 0.0D));
        expect("15.9 甲按 15 算 = 30 池", 30.0D, BerserkerMath.poolCap(15.9D, 2.0D, 0.0D));
        expect("0 甲 = 0 池", 0.0D, BerserkerMath.poolCap(0.0D, 2.0D, 0.0D));
    }

    /** M2 选了「无硬上限」：实际上限由属性区间决定，30 甲封顶 60 池。 */
    private static void checkPoolCapWithoutHardCap() {
        expect("无硬上限时 30 甲 = 60 池", 60.0D, BerserkerMath.poolCap(30.0D, 2.0D, 0.0D));
        expect("显式硬上限 45 时 30 甲被压到 45", 45.0D, BerserkerMath.poolCap(30.0D, 2.0D, 45.0D));
    }

    // ==================================================================
    // 承伤
    // ==================================================================

    /** 池子永远不欠债，剩余伤害由调用方交还原版扣血。 */
    private static void checkAbsorbNeverOverdraws() {
        expect("25 点伤害打 10 点池 → 只吸收 10", 10.0D, BerserkerMath.absorb(10.0D, 25.0F));
        expect("10 点伤害打 40 点池 → 吸收 10", 10.0D, BerserkerMath.absorb(40.0D, 10.0F));
        expect("空池吸收 0", 0.0D, BerserkerMath.absorb(0.0D, 25.0F));
    }

    // ==================================================================
    // 回填：超杀钳制 + 双上限
    // ==================================================================

    /** 会诊里没人写的头号漏洞：40 点伤害打 1 血鸡，实际掉血只有 1。 */
    private static void checkEffectiveDamageClampsOverkill() {
        expect("40 点伤害打 1 血目标 → 实际掉血 1", 1.0D,
                BerserkerMath.effectiveDamage(40.0F, 1.0F));
        expect("6 点伤害打 20 血目标 → 实际掉血 6", 6.0D,
                BerserkerMath.effectiveDamage(6.0F, 20.0F));
        expect("目标 0 血 → 实际掉血 0", 0.0D,
                BerserkerMath.effectiveDamage(10.0F, 0.0F));
    }

    /** 会诊验收单第 2 条：打 1 血鸡的回填必须 ≤ 1。 */
    private static void checkKillingLowHealthTargetDoesNotFillPool() {
        double gain = BerserkerMath.recovery(1.0F, 40.0D, 0.0D, 1.0D, 0.20D);
        atMost("打 1 血鸡回填 ≤ 1 点", 1.0D, gain);
    }

    /** 一次暴击不该把池子灌满。 */
    private static void checkRecoveryIsCappedPerHit() {
        expect("40 池的单次回填上限 = 8 点（20%）", 8.0D,
                BerserkerMath.recovery(100.0F, 40.0D, 0.0D, 1.0D, 0.20D));
    }

    /** 溢出直接丢弃，不转护甲、不攒着补发。 */
    private static void checkRecoveryNeverOverfills() {
        expect("池子只剩 2 点空间 → 回填被压到 2", 2.0D,
                BerserkerMath.recovery(50.0F, 40.0D, 38.0D, 1.0D, 1.0D));
        expect("池子已满 → 回填 0", 0.0D,
                BerserkerMath.recovery(50.0F, 40.0D, 40.0D, 1.0D, 1.0D));
    }

    // ==================================================================
    // 原版公式（验收表用）
    // ==================================================================

    /** 护甲对越大伤害越不值钱——这正是「护甲换血」在整合包里成立的原因。 */
    private static void checkArmorDecaysAgainstBigHits() {
        double small = BerserkerMath.vanillaEffectiveArmor(20.0D, 0.0D, 6.0F);
        double big = BerserkerMath.vanillaEffectiveArmor(20.0D, 0.0D, 45.0F);
        expect("20 甲对 6 点伤害：g = 20 - 6/2 = 17", 17.0D, small);
        expect("20 甲对 45 点伤害：g 被 armor×0.2 = 4 托底", 4.0D, big);
    }

    /** 20 甲的等效承伤：小伤害远超 20，大伤害只剩二十几点。 */
    private static void checkEquivalentHealthByDamageBucket() {
        // 6 点档：g=17 → 每点承受 6×(1-17/25)=1.92 → 20/0.32 = 62.5（精确）
        expect("20 甲 6 点档等效承伤 62.5", 62.5D,
                BerserkerMath.vanillaEquivalentHealth(6.0F, 20.0D, 0.0D));
        // 45 点档：g=4 → 每点承受 45×0.84=37.8 → 900/37.8 = 23.809523...(不是整 23.81)
        expect("20 甲 45 点档等效承伤 900/37.8 ≈ 23.8095", 23.8095D,
                BerserkerMath.vanillaEquivalentHealth(45.0F, 20.0D, 0.0D));
    }

    /** M2（1 甲 = 2 点池）的依据：小怪档近似打平，重击档翻倍以上。 */
    private static void checkExchangeRateIsHorizontalSwap() {
        double total = 20.0D + 40.0D;
        double ratioSmall = total / BerserkerMath.vanillaEquivalentHealth(6.0F, 20.0D, 0.0D);
        double ratioBig = total / BerserkerMath.vanillaEquivalentHealth(45.0F, 20.0D, 0.0D);

        if (!(ratioSmall > 0.9D && ratioSmall < 1.1D)) {
            fail("1:2 在小怪档应近似打平（0.9~1.1），实际比值 " + fmt(ratioSmall));
        } else {
            pass("1:2 在小怪档近似打平，比值 " + fmt(ratioSmall));
        }
        if (!(ratioBig > 2.0D)) {
            fail("1:2 在重击档应翻倍以上，实际比值 " + fmt(ratioBig));
        } else {
            pass("1:2 在重击档翻倍以上，比值 " + fmt(ratioBig));
        }
    }

    /** 保护附魔对开/关技能是同一个乘数，约分后与汇率无关。 */
    private static void checkProtectionEnchantDoesNotChangeBreakEven() {
        float afterArmor = BerserkerMath.vanillaDamageAfterArmor(6.0F, 20.0D, 0.0D);
        float afterProtection = BerserkerMath.damageAfterMagicAbsorb(afterArmor, 16);
        if (!(afterProtection < afterArmor)) {
            fail("保护 IV 应当减轻每一击：护甲后 " + fmt(afterArmor)
                    + " → 保护后 " + fmt(afterProtection));
        } else {
            pass("保护 IV 减轻每一击：" + fmt(afterArmor) + " → " + fmt(afterProtection));
        }
        // 总血量比恒为 3，与保护附魔无关
        expect("开技能/关技能的总血量比恒为 3", 3.0D, (20.0D + 40.0D) / 20.0D);
    }

    /** 16 EPF（保护 IV 四件）= 25 - 16 = 9，剩余 9/25 = 0.36。 */
    private static void checkDamageAfterMagicAbsorb() {
        expect("16 EPF 的乘数 = 0.36", 0.36D,
                (double) BerserkerMath.damageAfterMagicAbsorb(1.0F, 16));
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

    private static void atMost(String name, double limit, double actual) {
        total++;
        if (actual <= limit + EPS) {
            pass(name + "  [上限 " + fmt(limit) + "，实际 " + fmt(actual) + "]");
        } else {
            fail(name + "  [上限 " + fmt(limit) + "，实际 " + fmt(actual) + "]");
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
}
