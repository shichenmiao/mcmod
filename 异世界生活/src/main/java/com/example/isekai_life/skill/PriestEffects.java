package com.example.isekai_life.skill;

import java.util.Set;

/**
 * 牧师两条流派的数值口径。零 MC 依赖，{@code selfCheck} 直接跑。
 *
 * <h2>「法术」的口径</h2>
 * 只认「新生魔艺」（Ars Nouveau）：它的法术解析会走
 * {@code EffectResolveEvent.Pre}（每个效果部件结算前）与 {@code SpellDamageEvent}（法术伤害落地前），
 * 两个入口都在服务端、都拿得到施法者。其它模组的技能一律不算「法术」——
 * 这是用户口径「法术标准以新生魔艺为准」的字面落点，也是唯一能一致判定的口径。
 *
 * <h2>治愈流派（{@code priest_healing}）</h2>
 * <table>
 *   <tr><th>项</th><th>值</th></tr>
 *   <tr><td>治疗法术效力</td><td>×{@value #HEAL_POWER_MULTIPLIER}（+50%）</td></tr>
 *   <tr><td>伤害法术伤害</td><td>×{@value #HEAL_PATH_DAMAGE_MULTIPLIER}（−80%）</td></tr>
 * </table>
 *
 * <h2>伤害流派（{@code priest_damage}）</h2>
 * <table>
 *   <tr><th>项</th><th>值</th></tr>
 *   <tr><td>治疗法术</td><td>不再治疗，改为对同一目标造成等量伤害</td></tr>
 *   <tr><td>法术伤害</td><td>伤害的 {@value #DAMAGE_SHARE_TO_TEAMMATES} 治疗
 *       {@value #TEAMMATE_RADIUS} 格内的其他玩家</td></tr>
 * </table>
 */
public final class PriestEffects {

    /** 治愈流派：治疗效力倍率（1.5 = +50%）。 */
    public static final double HEAL_POWER_MULTIPLIER = 1.5D;
    /** 治愈流派：伤害法术倍率（0.2 = −80%）。 */
    public static final double HEAL_PATH_DAMAGE_MULTIPLIER = 0.2D;

    /** 伤害流派：法术伤害转队友治疗的比例（50%）。 */
    public static final double DAMAGE_SHARE_TO_TEAMMATES = 0.5D;
    /** 伤害流派：队友治疗的半径（格）。 */
    public static final double TEAMMATE_RADIUS = 8.0D;

    /** 新生魔艺里「治疗」效果部件的注册名（{@code ars_nouveau:glyph_heal}）。 */
    public static final String ARS_HEAL_GLYPH = "glyph_heal";

    /** 牧师当前处于哪条流派。 */
    public enum School {
        /** 没有流派。 */
        NONE,
        /** 治愈流派。 */
        HEALING,
        /** 伤害流派。 */
        DAMAGE
    }

    private PriestEffects() {
    }

    /** 当前流派（互斥脏数据按枚举顺序归一到治愈流派）。 */
    public static School school(Set<String> learned) {
        if (learned == null || learned.isEmpty()) {
            return School.NONE;
        }
        Set<String> effective = SkillTreeRules.normalise(learned);
        if (effective.contains(SkillNode.PRIEST_HEALING.id())) {
            return School.HEALING;
        }
        if (effective.contains(SkillNode.PRIEST_DAMAGE.id())) {
            return School.DAMAGE;
        }
        return School.NONE;
    }

    public static boolean hasHealing(Set<String> learned) {
        return school(learned) == School.HEALING;
    }

    public static boolean hasDamage(Set<String> learned) {
        return school(learned) == School.DAMAGE;
    }

    /**
     * 这个效果部件是不是「治疗法术」。
     *
     * <p>只比注册名，不看类名：新生魔艺的效果部件是一个单例注册表，类名随时可能被上游重命名，
     * 而 {@code glyph_heal} 是它自己的资源 ID，改动等于破坏存档，基本不会变。</p>
     */
    public static boolean isHealingGlyph(String registryPath) {
        return registryPath != null && ARS_HEAL_GLYPH.equals(registryPath);
    }

    /**
     * 这个效果部件算不算「伤害法术」。
     *
     * <p>判定交给调用方（它拿得到 {@code IDamageEffect} 这个接口），这里只排除治疗：
     * 新生魔艺的治疗部件本身也实现了 {@code IDamageEffect}（对亡灵造成伤害），
     * 若不排除，治愈流派的「伤害 −80%」会把治疗法术一起压掉。</p>
     *
     * @param damageEffect 部件是否实现了 {@code IDamageEffect}
     * @param healingGlyph 部件是不是治疗法术
     */
    public static boolean isDamageSpell(boolean damageEffect, boolean healingGlyph) {
        return damageEffect && !healingGlyph;
    }

    /** 治愈流派下，这次治疗实际生效多少（{@code baseHeal} 是新生魔艺自己算出来的量）。 */
    public static double healedAmount(Set<String> learned, double baseHeal) {
        if (baseHeal <= 0.0D || !hasHealing(learned)) {
            return baseHeal;
        }
        return healedAmountForHealingSchool(baseHeal);
    }

    /**
     * 治愈流派的治疗倍率（不判流派、不判正负）。
     *
     * <p>给它单独一个入口是给「治疗落地」那条路用的：那个时刻手里只有被治疗的目标，
     * 拿不到施法者，但「是谁施的法」在标记时就已经确定了（只有治愈流派牧师会打标记），
     * 所以这里直接按倍率放大即可。</p>
     */
    public static double healedAmountForHealingSchool(double baseHeal) {
        return Math.max(0.0D, baseHeal) * HEAL_POWER_MULTIPLIER;
    }

    /** 治愈流派下，这次法术伤害实际打出多少。 */
    public static double spellDamage(Set<String> learned, double baseDamage) {
        if (baseDamage <= 0.0D || !hasHealing(learned)) {
            return baseDamage;
        }
        return baseDamage * HEAL_PATH_DAMAGE_MULTIPLIER;
    }

    /**
     * 伤害流派下，本该治疗的法术改为造成多少伤害。
     *
     * <p>口径就是「等量」：新生魔艺算出来要治多少，这里就打多少。不额外乘任何倍率——
     * 否则同一条天赋树里「治疗转伤害」会比「治疗」本身强，玩家会拿它当输出循环用。</p>
     */
    public static double healingTurnedIntoDamage(double wouldBeHeal) {
        return Math.max(0.0D, wouldBeHeal);
    }

    /** 伤害流派下，一次法术伤害该给队友治疗多少。 */
    public static double teammateHeal(Set<String> learned, double spellDamage) {
        if (spellDamage <= 0.0D || !hasDamage(learned)) {
            return 0.0D;
        }
        return spellDamage * DAMAGE_SHARE_TO_TEAMMATES;
    }

    /** 新生魔艺治疗部件的治疗量：{@code 基础值 + 增幅值 × 增幅倍率}（与上游公式一致）。 */
    public static double baseHealAmount(double genericHeal, double ampValue, double ampMultiplier) {
        double amount = genericHeal + ampValue * ampMultiplier;
        return Math.max(0.0D, amount);
    }
}
