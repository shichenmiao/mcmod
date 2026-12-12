package com.example.isekai_life.skill;

import java.util.Set;

/**
 * 魔法师的数值层。与 {@link PriestEffects} 并列：同样只管「学过什么 → 乘多少」，
 * 完全零 MC 依赖，可被 {@code selfCheck} 直接断言。
 *
 * <h2>为什么魔法师需要一条法术侧数值，而不只是「解锁魔符」</h2>
 * 只做门禁的根节点在玩家眼里等于「什么都没给」——技能树上花 1 点，界面不显示任何变化，
 * 只能靠「魔符现在能用了」间接感知。给一条<b>可测</b>的乘区之后：
 * <ul>
 *   <li>技能树详情里有一句具体的话可以写；</li>
 *   <li>{@code SpellDamageEvent.Pre} 的日志里能直接看到 {@code 10.0 -> 11.0}，
 *       验收不必依赖「感觉伤害高了」；</li>
 *   <li>以后加「高阶魔符」时，这条乘区就是天然的成长轴（每层再 +x%）。</li>
 * </ul>
 *
 * <h2>与牧师的分工</h2>
 * 两者都监听 {@code SpellDamageEvent.Pre}，但互不重叠：牧师按 {@code oath == PRIEST} 走
 * 「治愈流派 ×0.2 / 伤害流派转队友治疗」，魔法师按 {@code oath == MAGICIAN} 走「×1.10」。
 * 一个玩家只有一个血誓，所以同一次伤害不可能被两套同时改。
 */
public final class MagicianEffects {

    /**
     * 「魔符铭刻」：新生魔艺的法术伤害倍率。
     *
     * <p>1.10 = +10%。取这个数是因为它<b>不会改变任何一击的击杀阈值</b>
     * （20 点血的目标仍需要同样的次数），只让长线输出略微占优——魔法师的强度主要来自
     * 后续魔符，不来自这条乘区。</p>
     */
    public static final double SPELL_DAMAGE_MULTIPLIER = 1.10D;

    private MagicianEffects() {
    }

    /** 是否学了魔法师的根节点「魔符铭刻」。 */
    public static boolean hasInscription(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id());
    }

    /**
     * 当前的法术伤害倍率（没学根节点就是 1.0，即完全不影响）。
     *
     * <p>不在这里判断职业：职业判断在调用方（{@code ArsNouveauListener}）做一次就够了，
     * 纯函数只回答「这组已学节点值多少」。这样断言可以直接喂 {@code learned("…")}
     * 而不必构造一个玩家。</p>
     */
    public static double spellDamageMultiplier(Set<String> learned) {
        return hasInscription(learned) ? SPELL_DAMAGE_MULTIPLIER : 1.0D;
    }

    /**
     * 把一次法术伤害按倍率放大。
     *
     * @param damage 事件里读到的原始伤害（{@code SpellDamageEvent.Pre#damage}）
     * @return 放大后的伤害；伤害 {@code <= 0} 时原样返回，避免把 0 放大成 0.0 还留下浮点噪声
     */
    public static double spellDamage(Set<String> learned, float damage) {
        if (damage <= 0.0F) {
            return damage;
        }
        return damage * spellDamageMultiplier(learned);
    }
}
