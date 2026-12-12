package com.example.isekai_life.berserker;

import java.util.List;

/**
 * 「无惧痛苦」的纯数学层。
 *
 * <p>这个类刻意 <b>不 import 任何 Minecraft 类</b>：所有公式都能用 JUnit 直接验证，
 * 不需要启动游戏。游戏侧的调用点只负责把 MC 的数据结构翻译成这里的入参。</p>
 *
 * <h2>为什么单独抽出来</h2>
 * 会诊里三个席位对「1 护甲应该换几点血」给出了互相矛盾的答案，根源是大家心算时把
 * 护甲减伤当成了线性（每点 4%、满 20 点 80%）。真实公式是
 * <pre>
 *   有效护甲 g = clamp(armor - damage / (2 + toughness/4), armor * 0.2, 20)
 *   减伤     = g / 25
 * </pre>
 * 一旦写成可执行代码 + 断言，「保本汇率」就不再是口味题。
 */
public final class BerserkerMath {

    /** 对应 {@code AttributeModifier.Operation.ADDITION} 的序号。 */
    public static final int OP_ADDITION = 0;
    /** 对应 {@code AttributeModifier.Operation.MULTIPLY_BASE} 的序号。 */
    public static final int OP_MULTIPLY_BASE = 1;
    /** 对应 {@code AttributeModifier.Operation.MULTIPLY_TOTAL} 的序号。 */
    public static final int OP_MULTIPLY_TOTAL = 2;

    /**
     * 一个属性修饰器的纯数据快照。
     *
     * @param id        修饰器 UUID 的字符串形式，用来跳过「我们自己那条归零修饰器」
     * @param amount    修饰器数值
     * @param operation 运算类型，取 {@link #OP_ADDITION} / {@link #OP_MULTIPLY_BASE} / {@link #OP_MULTIPLY_TOTAL}
     */
    public record ModifierSample(String id, double amount, int operation) {
    }

    private BerserkerMath() {
    }

    /** 无 MC 依赖的 clamp。 */
    public static double clamp(double value, double min, double max) {
        return value < min ? min : (value > max ? max : value);
    }

    /**
     * 复刻 1.20.1 {@code AttributeInstance#calculateValue()}，但允许跳过指定的修饰器。
     *
     * <p><b>为什么不能直接读 {@code getAttributeValue(ARMOR)}：</b>技能生效时我们自己的
     * 归零修饰器已经把最终值压到 0 了，再读只会读到 0，池上限永远是 0。必须自己重算一遍
     * 「如果我不在，这个属性是多少」。</p>
     *
     * <p>运算顺序严格照抄原版：ADDITION 全部相加 → MULTIPLY_BASE <b>各自</b>基于加法后的
     * 基础值累加（不是连乘）→ MULTIPLY_TOTAL 连乘 → 最后按属性的上下限 clamp。</p>
     *
     * ⚠ 坑：MULTIPLY_BASE 写成连乘是常见错误，20 点护甲上两条 +0.1 会得到 24.2 而不是 24。
     */
    public static double attributeValue(double base, List<ModifierSample> modifiers, String skipId,
                                        double min, double max) {
        double addition = 0.0D;
        double multiplyBase = 0.0D;
        double multiplyTotal = 1.0D;
        if (modifiers != null) {
            for (ModifierSample m : modifiers) {
                if (m == null) {
                    continue;
                }
                if (skipId != null && skipId.equals(m.id())) {
                    continue;
                }
                switch (m.operation()) {
                    case OP_ADDITION -> addition += m.amount();
                    case OP_MULTIPLY_BASE -> multiplyBase += m.amount();
                    case OP_MULTIPLY_TOTAL -> multiplyTotal *= 1.0D + m.amount();
                    default -> {
                        // 未知运算类型直接忽略，不让一条脏数据把整个上限打穿
                    }
                }
            }
        }
        double afterAddition = base + addition;
        double afterMultiplyBase = afterAddition + afterAddition * multiplyBase;
        double result = afterMultiplyBase * multiplyTotal;
        return clamp(result, min, max);
    }

    /**
     * 池上限 = floor(护甲) × 每点护甲兑换量。
     *
     * <p>取整规则固定为<b>向下取整</b>：护甲 15.9 与 15.0 给同样的池子，避免小数护甲
     * （匠魂/新生魔艺的强化词条经常给出小数）让同一句 tooltip 在两次穿戴间跳数字。</p>
     *
     * @param hardCap 硬上限，传 0 或负数表示不设上限（本模组默认不设）
     */
    public static double poolCap(double armor, double perArmor, double hardCap) {
        double raw = Math.floor(Math.max(0.0D, armor)) * Math.max(0.0D, perArmor);
        if (hardCap > 0.0D) {
            raw = Math.min(raw, hardCap);
        }
        return Math.max(0.0D, raw);
    }

    /**
     * 一次伤害能从池子里扣掉多少。
     *
     * <p>池子永远不欠债：最多扣到 0，剩余伤害由调用方通过 {@code event.setAmount(amount - absorbed)}
     * 交还给原版扣血流程。</p>
     */
    public static double absorb(double pool, float damage) {
        if (damage <= 0.0F || pool <= 0.0D) {
            return 0.0D;
        }
        return Math.min(pool, (double) damage);
    }

    /**
     * 一次命中「实际掉的血」。
     *
     * <p>{@code LivingDamageEvent} 传入的是护甲/附魔/吸收心之后的待扣血量，但目标可能只剩
     * 1 点血而挨了 40 点——真实掉血是 1，不是 40。<b>这一步就是超杀钳制</b>：不做它，
     * 刷怪塔里一刀回满池子，上线第一天就会被发现。</p>
     */
    public static float effectiveDamage(float amount, float health) {
        if (amount <= 0.0F) {
            return 0.0F;
        }
        return Math.min(amount, Math.max(0.0F, health));
    }

    /**
     * 一次命中回填多少额外血量。
     *
     * <p>三条同时生效，取最小：</p>
     * <ol>
     *   <li>实际掉血 × 回填系数（默认 1.0 = 「等额」，照用户原话）</li>
     *   <li>池上限 × 单次比例上限（默认 20%），防止一次暴击直接灌满</li>
     *   <li>池子剩余空间，<b>溢出直接丢弃</b>——不做「溢出转护甲」也不攒着补发，
     *       否则「先回满再溢出」会变成新的最优解</li>
     * </ol>
     */
    public static double recovery(float effectiveDamage, double poolCap, double current,
                                  double ratio, double perHitRatio) {
        if (effectiveDamage <= 0.0F || poolCap <= 0.0D) {
            return 0.0D;
        }
        double gain = (double) effectiveDamage * Math.max(0.0D, ratio);
        gain = Math.min(gain, poolCap * Math.max(0.0D, perHitRatio));
        gain = Math.min(gain, Math.max(0.0D, poolCap - current));
        return Math.max(0.0D, gain);
    }

    /**
     * 把「护甲效率」翻译成 {@code MULTIPLY_TOTAL} 修饰器的数值。
     *
     * <p>MULTIPLY_TOTAL 的语义是 {@code 最终值 × (1 + amount)}，所以「只发挥效率 e」对应
     * {@code amount = e - 1}：效率 0 → -1.0（护甲归零，换血形态），效率 0.40 → -0.60（血魔之怒），
     * 效率 1.0 → 0（不需要修饰器）。</p>
     *
     * <p>放在纯数学层是为了能断言「40% 效率 = -0.6」——这个换算写错的话，护甲会变成 60% 而不是 40%，
     * 而在游戏里只看护甲条根本看不出来。</p>
     */
    public static double armorEfficiencyModifier(double efficiency) {
        return clamp(efficiency, 0.0D, 1.0D) - 1.0D;
    }

    /** 原版有效护甲（供 {@code /isekai state} 输出验收数字用）。 */
    public static double vanillaEffectiveArmor(double armor, double toughness, float damage) {
        double toughnessFactor = 2.0D + toughness / 4.0D;
        return clamp(armor - (double) damage / toughnessFactor, armor * 0.2D, 20.0D);
    }

    /** 原版「护甲减免后」的伤害。 */
    public static float vanillaDamageAfterArmor(float damage, double armor, double toughness) {
        double effective = vanillaEffectiveArmor(armor, toughness, damage);
        return (float) ((double) damage * (1.0D - effective / 25.0D));
    }

    /** 原版保护附魔减免：EPF 越高减免越多，25 - epf 就是剩余比例的分母。 */
    public static float damageAfterMagicAbsorb(float damage, int epf) {
        float factor = 25.0F - (float) Math.max(0, epf);
        return damage * factor / 25.0F;
    }

    /**
     * 验收辅助：同一套装备，开技能 / 关技能各自能扛多少原始伤害。
     *
     * <p>关技能 = {@code 20 / (1 - g/25)}；开技能 = {@code 20 + poolCap}（护甲归零后伤害不再衰减）。
     * 两个数相除就是会诊要求的「TTK 比值」的静态近似。</p>
     */
    public static double vanillaEquivalentHealth(float damage, double armor, double toughness) {
        float after = vanillaDamageAfterArmor(damage, armor, toughness);
        if (after <= 0.0F) {
            return Double.POSITIVE_INFINITY;
        }
        return 20.0D / ((double) after / (double) damage);
    }
}
