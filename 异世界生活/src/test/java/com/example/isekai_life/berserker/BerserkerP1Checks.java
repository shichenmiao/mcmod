package com.example.isekai_life.berserker;

import com.example.isekai_life.skill.SkillEffects;
import com.example.isekai_life.skill.SkillNode;

import java.util.Locale;
import java.util.Set;

/**
 * 狂战士 P1-2 的断言套餐：<b>零 Minecraft 依赖</b>，由 {@code selfCheck} 直接跑 main。
 *
 * <h2>为什么不并进 {@code SkillTreeChecks}</h2>
 * 那边管「树画得对不对」（坐标、互斥、图标、翻译）；这边管「P1-2 的数值口径对不对」。
 * 本任务卡只允许改五个文件，所以入口先独立成 {@code run()}，由总自检统一挂载。
 *
 * <h2>每条断言对应什么事故</h2>
 * <ul>
 *   <li><b>痛苦壁垒</b>：消耗比例写错 → 残血放技能直接自杀；</li>
 *   <li><b>浴血狂骨 Boss 封顶</b>：漏掉 {@code clampPercentDamage} → 残血一刀附带真伤跳过 Boss 血量；</li>
 *   <li><b>爆血 5 点门槛</b>：写成 &gt; 5 或漏判 → 空放 / 白嫖；</li>
 *   <li><b>猩红共鸣 50% 上限</b>：重载没接进 {@code crimsonShieldGain} → 学了 B2 还是 30% 盾；</li>
 *   <li><b>假血债</b>：抵扣顺序写反 → 治疗既还债又回血，等于白送一条命。</li>
 * </ul>
 */
public final class BerserkerP1Checks {

    private static final double EPS = 1.0E-4D;

    private static int total;
    private static int failures;

    private BerserkerP1Checks() {
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        total = 0;
        failures = 0;

        System.out.println("=== 异世界生活 · 狂战士 P1-2 · 承伤流 / 血魔流 B2 / 通用树 自检 ===");

        checkTankConstants();
        checkPainBarrier();
        checkBloodBone();
        checkBloodBurst();
        checkGluttonous();
        checkCrimsonResonance();
        checkCrimsonShockwave();
        checkCommonTree();
        checkBloodForBlood();
        checkConstantsAgree();

        System.out.println("----------------------------------------");
        if (failures == 0) {
            System.out.println("P1CHECK OK: " + total + " 条断言全部通过");
            return 0;
        }
        System.out.println(String.format(Locale.ROOT,
                "P1CHECK FAILED: %d / %d 条断言失败", failures, total));
        return failures;
    }

    // ------------------------------------------------------------------
    // 承伤流：常量
    // ------------------------------------------------------------------

    private static void checkTankConstants() {
        check("主动冷却缩短", BerserkerP1Rules.scaledCooldown(500, 0.5D) == 250L, "500 × 0.5");
        check("主动冷却延长并四舍五入", BerserkerP1Rules.scaledCooldown(501, 1.5D) == 752L, "501 × 1.5");
        check("主动冷却至少一刻", BerserkerP1Rules.scaledCooldown(500, 0D) == 1L, "500 × 0");
        check("痛苦壁垒：消耗 20% 当前生命",
                close(BerserkerP1Rules.PAIN_BARRIER_HP_COST_RATIO, 0.20D),
                String.valueOf(BerserkerP1Rules.PAIN_BARRIER_HP_COST_RATIO));
        check("痛苦壁垒：血盾 = 消耗量 × 2.0",
                close(BerserkerP1Rules.PAIN_BARRIER_SHIELD_MULT, 2.0D),
                String.valueOf(BerserkerP1Rules.PAIN_BARRIER_SHIELD_MULT));
        check("痛苦壁垒：持续 120 tick（6 秒）",
                BerserkerP1Rules.PAIN_BARRIER_DURATION_TICKS == 120,
                String.valueOf(BerserkerP1Rules.PAIN_BARRIER_DURATION_TICKS));
        check("痛苦壁垒：反震半径 4 格",
                close(BerserkerP1Rules.PAIN_BARRIER_EXPLODE_RADIUS, 4.0D),
                String.valueOf(BerserkerP1Rules.PAIN_BARRIER_EXPLODE_RADIUS));
        check("痛苦壁垒：反震伤害 = 攻击力 × 1.5",
                close(BerserkerP1Rules.PAIN_BARRIER_EXPLODE_MULT, 1.5D),
                String.valueOf(BerserkerP1Rules.PAIN_BARRIER_EXPLODE_MULT));
        check("痛苦壁垒：冷却 500 tick（25 秒）",
                BerserkerP1Rules.PAIN_BARRIER_COOLDOWN_TICKS == 500,
                String.valueOf(BerserkerP1Rules.PAIN_BARRIER_COOLDOWN_TICKS));
    }

    private static void checkPainBarrier() {
        check("痛苦壁垒：20 血消耗 4 点", close(BerserkerP1Rules.painBarrierHealthCost(20.0F), 4.0D),
                String.valueOf(BerserkerP1Rules.painBarrierHealthCost(20.0F)));
        check("痛苦壁垒：20 血换 8 点盾",
                close(BerserkerP1Rules.painBarrierShield(4.0D), 8.0D),
                String.valueOf(BerserkerP1Rules.painBarrierShield(4.0D)));
        check("痛苦壁垒：2 血也只扣 0.4（按 20%）",
                close(BerserkerP1Rules.painBarrierHealthCost(2.0F), 0.4D),
                String.valueOf(BerserkerP1Rules.painBarrierHealthCost(2.0F)));
        check("痛苦壁垒：至少留 1 点血（1 血放不出）",
                close(BerserkerP1Rules.painBarrierHealthCost(1.0F), 0.0D),
                String.valueOf(BerserkerP1Rules.painBarrierHealthCost(1.0F)));
        check("痛苦壁垒：残血 1.1 只扣 0.1（留 1 点血的硬上限生效）",
                close(BerserkerP1Rules.painBarrierHealthCost(1.1F), 0.1D),
                String.valueOf(BerserkerP1Rules.painBarrierHealthCost(1.1F)));
        check("痛苦壁垒：负血 / NaN 不扣",
                close(BerserkerP1Rules.painBarrierHealthCost(-5.0F), 0.0D)
                        && close(BerserkerP1Rules.painBarrierHealthCost(Float.NaN), 0.0D),
                "负血或 NaN 返回了非 0");
        check("痛苦壁垒：反震 = 攻击力 10 → 15",
                close(BerserkerP1Rules.painBarrierExplodeDamage(10.0D), 15.0D),
                String.valueOf(BerserkerP1Rules.painBarrierExplodeDamage(10.0D)));
    }

    // ------------------------------------------------------------------
    // 承伤流：浴血狂骨
    // ------------------------------------------------------------------

    private static void checkBloodBone() {
        check("浴血狂骨：每损 10% 血 +10% 击退抗性",
                close(BerserkerP1Rules.BLOOD_BONE_KB_PER_10PCT, 0.10D),
                String.valueOf(BerserkerP1Rules.BLOOD_BONE_KB_PER_10PCT));
        check("浴血狂骨：真伤 = 已损生命 5%",
                close(BerserkerP1Rules.BLOOD_BONE_TRUE_DMG_RATIO, 0.05D),
                String.valueOf(BerserkerP1Rules.BLOOD_BONE_TRUE_DMG_RATIO));

        check("浴血狂骨：满血无击退抗性",
                close(BerserkerP1Rules.bloodBoneKnockbackResistance(20.0F, 20.0F), 0.0D),
                String.valueOf(BerserkerP1Rules.bloodBoneKnockbackResistance(20.0F, 20.0F)));
        check("浴血狂骨：半血 50% 击退抗性",
                close(BerserkerP1Rules.bloodBoneKnockbackResistance(10.0F, 20.0F), 0.50D),
                String.valueOf(BerserkerP1Rules.bloodBoneKnockbackResistance(10.0F, 20.0F)));
        check("浴血狂骨：残血 25% → 25% 击退抗性",
                close(BerserkerP1Rules.bloodBoneKnockbackResistance(15.0F, 20.0F), 0.25D),
                String.valueOf(BerserkerP1Rules.bloodBoneKnockbackResistance(15.0F, 20.0F)));
        check("浴血狂骨：空血上限 1.0（不会超过属性区间）",
                close(BerserkerP1Rules.bloodBoneKnockbackResistance(0.0F, 20.0F), 1.0D),
                String.valueOf(BerserkerP1Rules.bloodBoneKnockbackResistance(0.0F, 20.0F)));
        check("浴血狂骨：最大生命非法时返回 0",
                close(BerserkerP1Rules.bloodBoneKnockbackResistance(10.0F, 0.0F), 0.0D),
                String.valueOf(BerserkerP1Rules.bloodBoneKnockbackResistance(10.0F, 0.0F)));

        check("浴血狂骨：20 血 10 血时真伤 0.5（普通怪不封顶）",
                close(BerserkerP1Rules.bloodBoneTrueDamage(10.0F, 20.0F, 10.0D, false, 5.0D), 0.5D),
                String.valueOf(BerserkerP1Rules.bloodBoneTrueDamage(10.0F, 20.0F, 10.0D, false, 5.0D)));
        // 1000 血空血 → 50 真伤；Boss 封顶到「攻击力 2 × 5 = 10」
        check("浴血狂骨：Boss 真伤按攻击力 × 倍率封顶",
                close(BerserkerP1Rules.bloodBoneTrueDamage(0.0F, 1000.0F, 2.0D, true, 5.0D), 10.0D),
                String.valueOf(BerserkerP1Rules.bloodBoneTrueDamage(0.0F, 1000.0F, 2.0D, true, 5.0D)));
        check("浴血狂骨：非 Boss 的同一组数值仍是 50",
                close(BerserkerP1Rules.bloodBoneTrueDamage(0.0F, 1000.0F, 2.0D, false, 5.0D), 50.0D),
                String.valueOf(BerserkerP1Rules.bloodBoneTrueDamage(0.0F, 1000.0F, 2.0D, false, 5.0D)));
        check("浴血狂骨：满血真伤 0",
                close(BerserkerP1Rules.bloodBoneTrueDamage(20.0F, 20.0F, 10.0D, true, 5.0D), 0.0D),
                String.valueOf(BerserkerP1Rules.bloodBoneTrueDamage(20.0F, 20.0F, 10.0D, true, 5.0D)));
    }

    // ------------------------------------------------------------------
    // 承伤流：爆血
    // ------------------------------------------------------------------

    private static void checkBloodBurst() {
        check("爆血：最低血池门槛 5 点",
                close(BerserkerP1Rules.BLOOD_BURST_MIN_POOL, 5.0D),
                String.valueOf(BerserkerP1Rules.BLOOD_BURST_MIN_POOL));
        check("爆血：半径 6 格",
                close(BerserkerP1Rules.BLOOD_BURST_RADIUS, 6.0D),
                String.valueOf(BerserkerP1Rules.BLOOD_BURST_RADIUS));
        check("爆血：无敌 100 tick（5 秒）",
                BerserkerP1Rules.BLOOD_BURST_INVULN_TICKS == 100,
                String.valueOf(BerserkerP1Rules.BLOOD_BURST_INVULN_TICKS));
        check("爆血：冷却 1800 tick（90 秒）",
                BerserkerP1Rules.BLOOD_BURST_COOLDOWN_TICKS == 1800,
                String.valueOf(BerserkerP1Rules.BLOOD_BURST_COOLDOWN_TICKS));

        check("爆血：普通目标伤害 = 池量（100 池 → 100 真伤）",
                close(BerserkerP1Rules.bloodBurstTrueDamage(100.0D, 2.0D, false, 5.0D), 100.0D),
                String.valueOf(BerserkerP1Rules.bloodBurstTrueDamage(100.0D, 2.0D, false, 5.0D)));
        check("爆血：Boss 伤害按攻击力 × 倍率封顶（100 池 → 10）",
                close(BerserkerP1Rules.bloodBurstTrueDamage(100.0D, 2.0D, true, 5.0D), 10.0D),
                String.valueOf(BerserkerP1Rules.bloodBurstTrueDamage(100.0D, 2.0D, true, 5.0D)));
        check("爆血：0 池不产生伤害",
                close(BerserkerP1Rules.bloodBurstTrueDamage(0.0D, 10.0D, false, 5.0D), 0.0D),
                String.valueOf(BerserkerP1Rules.bloodBurstTrueDamage(0.0D, 10.0D, false, 5.0D)));
    }

    private static void checkGluttonous() {
        check("暴食之血：持续 100 tick（5 秒）",
                BerserkerP1Rules.GLUTTONOUS_BLOOD_DURATION_TICKS == 100,
                String.valueOf(BerserkerP1Rules.GLUTTONOUS_BLOOD_DURATION_TICKS));
        check("暴食之血：冷却 2400 tick（120 秒）",
                BerserkerP1Rules.GLUTTONOUS_BLOOD_COOLDOWN_TICKS == 2400,
                String.valueOf(BerserkerP1Rules.GLUTTONOUS_BLOOD_COOLDOWN_TICKS));
    }

    // ------------------------------------------------------------------
    // 血魔流 B2：猩红共鸣 / 猩红震荡
    // ------------------------------------------------------------------

    private static void checkCrimsonResonance() {
        check("猩红共鸣：血盾上限 50%",
                close(BerserkerP1Rules.CRIMSON_RESONANCE_SHIELD_CAP_RATIO, 0.50D),
                String.valueOf(BerserkerP1Rules.CRIMSON_RESONANCE_SHIELD_CAP_RATIO));
        check("猩红共鸣：有盾时减伤 15%",
                close(BerserkerP1Rules.CRIMSON_RESONANCE_DR, 0.15D),
                String.valueOf(BerserkerP1Rules.CRIMSON_RESONANCE_DR));
        check("猩红共鸣：减伤倍率 0.85",
                close(BerserkerP1Rules.crimsonResonanceDamageMultiplier(), 0.85D),
                String.valueOf(BerserkerP1Rules.crimsonResonanceDamageMultiplier()));

        // 旧签名必须保持 30%（命令层与既有断言在用）
        check("血盾上限：无共鸣 20 血 → 6（旧签名 30%）",
                close(SkillEffects.crimsonShieldCap(20.0F), 6.0D),
                String.valueOf(SkillEffects.crimsonShieldCap(20.0F)));
        check("血盾上限：无共鸣 20 血 → 6（新重载同样 30%）",
                close(SkillEffects.crimsonShieldCap(Set.of(), 20.0F), 6.0D),
                String.valueOf(SkillEffects.crimsonShieldCap(Set.of(), 20.0F)));
        check("血盾上限：学了猩红共鸣 20 血 → 10（50%）",
                close(SkillEffects.crimsonShieldCap(Set.of(SkillNode.CRIMSON_RESONANCE.id()), 20.0F), 10.0D),
                String.valueOf(SkillEffects.crimsonShieldCap(
                        Set.of(SkillNode.CRIMSON_RESONANCE.id()), 20.0F)));
        check("血盾上限：最大生命 0 → 0",
                close(SkillEffects.crimsonShieldCap(Set.of(SkillNode.CRIMSON_RESONANCE.id()), 0.0F), 0.0D),
                String.valueOf(SkillEffects.crimsonShieldCap(
                        Set.of(SkillNode.CRIMSON_RESONANCE.id()), 0.0F)));

        check("hasCrimsonResonance：学了为真",
                SkillEffects.hasCrimsonResonance(Set.of(SkillNode.CRIMSON_RESONANCE.id())),
                "返回 false");
        check("hasCrimsonResonance：只学血液沸腾为假",
                !SkillEffects.hasCrimsonResonance(Set.of(SkillNode.BLOOD_BOILING.id())),
                "返回 true");
        check("hasCrimsonResonance：脏数据两个都学时按 normalise 只认血液沸腾",
                !SkillEffects.hasCrimsonResonance(Set.of(
                        SkillNode.BLOOD_BOILING.id(), SkillNode.CRIMSON_RESONANCE.id())),
                "脏数据下仍判定为学了共鸣");

        // 血盾溢出必须走 50% 上限：20 血满血吸 20 → 无共鸣 6、有共鸣 10
        Set<String> demonShield = Set.of(
                SkillNode.BLOOD_DEMON_WRATH.id(),
                SkillNode.CRIMSON_AFTERIMAGE.id());
        Set<String> demonShieldResonance = Set.of(
                SkillNode.BLOOD_DEMON_WRATH.id(),
                SkillNode.CRIMSON_AFTERIMAGE.id(),
                SkillNode.CRIMSON_RESONANCE.id());
        check("猩红残影：无共鸣满血溢出上限 6",
                close(SkillEffects.crimsonShieldGain(demonShield, 20.0D, 20.0F, 20.0F, 0.0D), 6.0D),
                String.valueOf(SkillEffects.crimsonShieldGain(
                        demonShield, 20.0D, 20.0F, 20.0F, 0.0D)));
        check("猩红残影 + 猩红共鸣：满血溢出上限 10（crimsonShieldGain 已接新重载）",
                close(SkillEffects.crimsonShieldGain(
                        demonShieldResonance, 20.0D, 20.0F, 20.0F, 0.0D), 10.0D),
                String.valueOf(SkillEffects.crimsonShieldGain(
                        demonShieldResonance, 20.0D, 20.0F, 20.0F, 0.0D)));
    }

    private static void checkCrimsonShockwave() {
        check("猩红震荡：半径 5 格",
                close(BerserkerP1Rules.CRIMSON_SHOCKWAVE_RADIUS, 5.0D),
                String.valueOf(BerserkerP1Rules.CRIMSON_SHOCKWAVE_RADIUS));
        check("猩红震荡：伤害 = 血盾 × 2",
                close(BerserkerP1Rules.CRIMSON_SHOCKWAVE_DAMAGE_MULT, 2.0D)
                        && close(BerserkerP1Rules.crimsonShockwaveDamage(10.0D), 20.0D),
                String.valueOf(BerserkerP1Rules.crimsonShockwaveDamage(10.0D)));
        check("猩红震荡：0 盾不产生伤害",
                close(BerserkerP1Rules.crimsonShockwaveDamage(0.0D), 0.0D),
                String.valueOf(BerserkerP1Rules.crimsonShockwaveDamage(0.0D)));
        check("猩红震荡：虚弱 100 tick（5 秒）",
                BerserkerP1Rules.CRIMSON_SHOCKWAVE_WEAKNESS_TICKS == 100,
                String.valueOf(BerserkerP1Rules.CRIMSON_SHOCKWAVE_WEAKNESS_TICKS));
        check("猩红震荡：虚弱降低 25% 伤害",
                close(BerserkerP1Rules.CRIMSON_SHOCKWAVE_WEAKNESS_REDUCE, 0.25D),
                String.valueOf(BerserkerP1Rules.CRIMSON_SHOCKWAVE_WEAKNESS_REDUCE));
        check("猩红震荡：冷却 900 tick（45 秒）",
                BerserkerP1Rules.CRIMSON_SHOCKWAVE_COOLDOWN_TICKS == 900,
                String.valueOf(BerserkerP1Rules.CRIMSON_SHOCKWAVE_COOLDOWN_TICKS));
    }

    // ------------------------------------------------------------------
    // 通用树
    // ------------------------------------------------------------------

    private static void checkCommonTree() {
        check("嗜血：击杀回 3% 最大生命",
                close(BerserkerP1Rules.BLOOD_THIRST_HEAL_RATIO, 0.03D)
                        && close(BerserkerP1Rules.bloodThirstHeal(20.0F), 0.6D),
                String.valueOf(BerserkerP1Rules.bloodThirstHeal(20.0F)));
        check("嗜血：每层 5% 移速，最多 3 层",
                close(BerserkerP1Rules.BLOOD_THIRST_SPEED_PER_STACK, 0.05D)
                        && BerserkerP1Rules.BLOOD_THIRST_MAX_STACKS == 3,
                "速度/层数常量不符");
        check("嗜血：0 层击杀 → 1 层",
                BerserkerP1Rules.bloodThirstStacksAfterKill(0) == 1,
                String.valueOf(BerserkerP1Rules.bloodThirstStacksAfterKill(0)));
        check("嗜血：2 层击杀 → 3 层",
                BerserkerP1Rules.bloodThirstStacksAfterKill(2) == 3,
                String.valueOf(BerserkerP1Rules.bloodThirstStacksAfterKill(2)));
        check("嗜血：满层击杀仍是 3 层",
                BerserkerP1Rules.bloodThirstStacksAfterKill(3) == 3,
                String.valueOf(BerserkerP1Rules.bloodThirstStacksAfterKill(3)));
        check("嗜血：1 层移速 +5%",
                close(BerserkerP1Rules.bloodThirstSpeedBonus(1), 0.05D),
                String.valueOf(BerserkerP1Rules.bloodThirstSpeedBonus(1)));
        check("嗜血：3 层移速 +15%",
                close(BerserkerP1Rules.bloodThirstSpeedBonus(3), 0.15D),
                String.valueOf(BerserkerP1Rules.bloodThirstSpeedBonus(3)));
        check("嗜血：脏数据 9 层按 3 层算",
                close(BerserkerP1Rules.bloodThirstSpeedBonus(9), 0.15D),
                String.valueOf(BerserkerP1Rules.bloodThirstSpeedBonus(9)));

        check("痛觉狂乱：每层 3% 攻击力，最多 5 层",
                close(BerserkerP1Rules.PAIN_FRENZY_ATK_PER_STACK, 0.03D)
                        && BerserkerP1Rules.PAIN_FRENZY_MAX_STACKS == 5,
                "攻击/层数常量不符");
        check("痛觉狂乱：0 层受击 → 1 层",
                BerserkerP1Rules.painFrenzyStacksAfterHit(0) == 1,
                String.valueOf(BerserkerP1Rules.painFrenzyStacksAfterHit(0)));
        check("痛觉狂乱：5 层满层受击仍是 5 层",
                BerserkerP1Rules.painFrenzyStacksAfterHit(5) == 5,
                String.valueOf(BerserkerP1Rules.painFrenzyStacksAfterHit(5)));
        check("痛觉狂乱：5 层攻击力 +15%",
                close(BerserkerP1Rules.painFrenzyAttackBonus(5), 0.15D),
                String.valueOf(BerserkerP1Rules.painFrenzyAttackBonus(5)));
        check("痛觉狂乱：15 秒窗口",
                BerserkerP1Rules.PAIN_FRENZY_DURATION_TICKS == 300,
                String.valueOf(BerserkerP1Rules.PAIN_FRENZY_DURATION_TICKS));

        check("低血阈值 30%，且为严格小于",
                close(BerserkerP1Rules.LOW_HP_THRESHOLD, 0.30D)
                        && BerserkerP1Rules.isLowHealth(29.0F, 100.0F)
                        && !BerserkerP1Rules.isLowHealth(30.0F, 100.0F),
                "阈值或边界判定不符");

        check("背水一战：20% 减伤，30 秒持续 / 60 秒冷却",
                close(BerserkerP1Rules.LAST_STAND_DR, 0.20D)
                        && BerserkerP1Rules.LAST_STAND_DURATION_TICKS == 600
                        && BerserkerP1Rules.LAST_STAND_COOLDOWN_TICKS == 1200,
                "常量不符");
        check("背水一战：100 伤害减到 80",
                close(BerserkerP1Rules.lastStandDamageAfterDR(100.0D), 80.0D),
                String.valueOf(BerserkerP1Rules.lastStandDamageAfterDR(100.0D)));

        check("困兽之怒：+25% 攻速/移速、+30% 暴伤、15 秒持续 / 60 秒冷却",
                close(BerserkerP1Rules.DESPERATE_FURY_SPEED_BONUS, 0.25D)
                        && close(BerserkerP1Rules.DESPERATE_FURY_CRIT_BONUS, 0.30D)
                        && BerserkerP1Rules.DESPERATE_FURY_DURATION_TICKS == 300
                        && BerserkerP1Rules.DESPERATE_FURY_COOLDOWN_TICKS == 1200,
                "常量不符");
        check("困兽之怒：暴伤倍率 1.30",
                close(BerserkerP1Rules.desperateFuryCritMultiplier(), 1.30D),
                String.valueOf(BerserkerP1Rules.desperateFuryCritMultiplier()));
    }

    // ------------------------------------------------------------------
    // 血债血偿
    // ------------------------------------------------------------------

    private static void checkBloodForBlood() {
        check("血债血偿：10 秒假血缓冲 / 30 秒溢出吸收 / 300 秒冷却",
                BerserkerP1Rules.BLOOD_FOR_BLOOD_DURATION_TICKS == 200
                        && BerserkerP1Rules.BLOOD_FOR_BLOOD_OVERFLOW_TICKS == 600
                        && BerserkerP1Rules.BLOOD_FOR_BLOOD_COOLDOWN_TICKS == 6000,
                "常量不符");

        check("假血债：取「最大生命 20%」与「伤害 - 当前生命 + 1」的较大者",
                close(BerserkerP1Rules.bloodForBloodDebt(20.0F, 5.0D, 5.0F), 4.0D),
                String.valueOf(BerserkerP1Rules.bloodForBloodDebt(20.0F, 5.0D, 5.0F)));
        check("假血债：大伤害时按缺口 + 1（100 伤害 / 5 血 / 20 上限 → 96）",
                close(BerserkerP1Rules.bloodForBloodDebt(20.0F, 100.0D, 5.0F), 96.0D),
                String.valueOf(BerserkerP1Rules.bloodForBloodDebt(20.0F, 100.0D, 5.0F)));
        check("假血债：伤害很小也有 20% 保底",
                close(BerserkerP1Rules.bloodForBloodDebt(20.0F, 0.5D, 5.0F), 4.0D),
                String.valueOf(BerserkerP1Rules.bloodForBloodDebt(20.0F, 0.5D, 5.0F)));

        BerserkerP1Rules.DebtResult noDebt =
                BerserkerP1Rules.applyHealToFakeDebt(0.0D, 5.0D);
        check("还债：没有债务时全部回血",
                close(noDebt.remainingDebt(), 0.0D) && close(noDebt.overflowHeal(), 5.0D),
                noDebt.remainingDebt() + " / " + noDebt.overflowHeal());

        BerserkerP1Rules.DebtResult partial =
                BerserkerP1Rules.applyHealToFakeDebt(10.0D, 4.0D);
        check("还债：治疗不足时全部抵扣，不溢出回血",
                close(partial.remainingDebt(), 6.0D) && close(partial.overflowHeal(), 0.0D),
                partial.remainingDebt() + " / " + partial.overflowHeal());

        BerserkerP1Rules.DebtResult overflow =
                BerserkerP1Rules.applyHealToFakeDebt(10.0D, 12.0D);
        check("还债：治疗超出时先还清，余 2 点才回血",
                close(overflow.remainingDebt(), 0.0D) && close(overflow.overflowHeal(), 2.0D),
                overflow.remainingDebt() + " / " + overflow.overflowHeal());

        BerserkerP1Rules.DebtResult exact =
                BerserkerP1Rules.applyHealToFakeDebt(10.0D, 10.0D);
        check("还债：刚好还清 → 债务 0、溢出 0",
                close(exact.remainingDebt(), 0.0D) && close(exact.overflowHeal(), 0.0D),
                exact.remainingDebt() + " / " + exact.overflowHeal());

        BerserkerP1Rules.DebtResult negative =
                BerserkerP1Rules.applyHealToFakeDebt(10.0D, -5.0D);
        check("还债：负治疗不改债务、不产生溢出",
                close(negative.remainingDebt(), 10.0D) && close(negative.overflowHeal(), 0.0D),
                negative.remainingDebt() + " / " + negative.overflowHeal());

        BerserkerP1Rules.DebtResult nan =
                BerserkerP1Rules.applyHealToFakeDebt(10.0D, Double.NaN);
        check("还债：NaN 治疗按 0 处理",
                close(nan.remainingDebt(), 10.0D) && close(nan.overflowHeal(), 0.0D),
                nan.remainingDebt() + " / " + nan.overflowHeal());
    }

    // ------------------------------------------------------------------
    // 常量之间不得自相矛盾
    // ------------------------------------------------------------------

    private static void checkConstantsAgree() {
        check("猩红共鸣的 50% 上限必须高于普通血盾 30%",
                BerserkerP1Rules.CRIMSON_RESONANCE_SHIELD_CAP_RATIO
                        > SkillEffects.CRIMSON_SHIELD_CAP_RATIO,
                "50% 未高于 30%");
        check("痛苦壁垒的盾量（2.0）必须高于消耗（0.2）——不能是亏本技能",
                BerserkerP1Rules.PAIN_BARRIER_SHIELD_MULT > 1.0D,
                String.valueOf(BerserkerP1Rules.PAIN_BARRIER_SHIELD_MULT));
        check("嗜血/痛觉狂乱的层数上限不为 0",
                BerserkerP1Rules.BLOOD_THIRST_MAX_STACKS > 0
                        && BerserkerP1Rules.PAIN_FRENZY_MAX_STACKS > 0,
                "层数上限为 0");
        check("B2 的冷却（45 秒）长于承伤流主技能冷却（25 秒）",
                BerserkerP1Rules.CRIMSON_SHOCKWAVE_COOLDOWN_TICKS
                        > BerserkerP1Rules.PAIN_BARRIER_COOLDOWN_TICKS,
                "冷却梯度不符");
    }

    // ------------------------------------------------------------------
    // 断言工具
    // ------------------------------------------------------------------

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) <= EPS;
    }

    private static void check(String name, boolean condition, String detail) {
        total++;
        if (!condition) {
            failures++;
            System.out.println("  FAIL " + name + " -> " + detail);
        }
    }
}
