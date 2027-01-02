package com.example.isekai_life.skill;

import java.util.Locale;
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
 *
 * <h2>P2-3：两条互斥流派 + 通用树</h2>
 * <ul>
 *   <li><b>秘法魔符流</b>（{@link School#GLYPH}，根 {@link SkillNode#MAGICIAN_GLYPH_INSCRIPTION}）：
 *       连锁弹射、奥术法阵、奇点坍缩、过载铭文；</li>
 *   <li><b>魔纹剑士流</b>（{@link School#SPELLBLADE}，并列根 {@link SkillNode#MAGICIAN_ELEMENTAL_SURGE}）：
 *       剑击触发副手法术书、符文共鸣、符文疾风、剑刃风暴、符文过载、咒剑裁决；</li>
 *   <li><b>通用树</b>（根 {@link SkillNode#ARCANE_FLOW}，两条流派都能点）：奥术流转、法力屏障、快速咏唱。</li>
 * </ul>
 *
 * <p>⚠ 数值（而非行为）全部下沉到这里：{@code MagicianHandler} 只管「什么时候挂效果 / 打伤害」，
 * 具体乘多少一律读本类。这样 {@code MagicianP2Checks} 不加载任何 MC 类就能把公式钉死。</p>
 */
public final class MagicianEffects {
    public static final double SPELL_BASE_ATTACK = 8.0D;

    public static long cooldownTicks(int ticks, double multiplier) {
        return Math.max(1L, Math.round(ticks * multiplier));
    }


    /**
     * 「魔符铭刻」：新生魔艺的法术伤害倍率。
     *
     * <p>1.10 = +10%。取这个数是因为它<b>不会改变任何一击的击杀阈值</b>
     * （20 点血的目标仍需要同样的次数），只让长线输出略微占优——魔法师的强度主要来自
     * 后续魔符，不来自这条乘区。</p>
     */
    public static final double SPELL_DAMAGE_MULTIPLIER = 1.10D;

    // ==================================================================
    // 双流派：魔符铭刻（根）与元素涌流（并列根）二选一
    // ==================================================================

    /** 魔法师当前处于哪条流派。 */
    public enum School {
        /** 没有流派（两个根都没学）。 */
        NONE,
        /** 秘法魔符流：连锁 / 法阵 / 奇点。 */
        GLYPH,
        /** 魔纹剑士流：剑击触发副手法术书。 */
        SPELLBLADE
    }

    /**
     * 魔纹剑士的护甲效率：<b>80%</b>。
     *
     * <p>与剑士「剑势流」、刺客连击流同为 0.80 档：用护甲换机动与法术联动。
     * 秘法魔符流与无流派保持 1.0（魔符师不该因为点了根节点反而变脆）。</p>
     */
    public static final double SPELLBLADE_ARMOR_EFFICIENCY = 0.80D;

    // ==================================================================
    // 秘法魔符：连锁 / 奥术法阵 / 奇点坍缩 / 过载铭文
    // ==================================================================

    /** 连锁魔符最多弹射的目标数。 */
    public static final int CHAIN_MAX_TARGETS = 3;
    /** 连锁魔符的搜索半径（格）。 */
    public static final double CHAIN_RADIUS = 6.0D;
    /** 每次弹射的衰减：第 1 次 −15%、第 2 次 −30%、第 3 次 −45%。 */
    public static final double CHAIN_DECAY_PER_BOUNCE = 0.15D;

    /** 奥术法阵的连爆次数。 */
    public static final int ARCANE_MATRIX_BURSTS = 3;
    /** 奥术法阵两次爆炸的间隔（tick）：16t = 0.8 秒。 */
    public static final int ARCANE_MATRIX_INTERVAL_TICKS = 16;
    /** 奥术法阵每次爆炸的伤害比例。 */
    public static final double ARCANE_MATRIX_POWER_RATIO = 0.60D;
    /** 奥术法阵主动技冷却（tick）：900t = 45 秒。 */
    public static final int ARCANE_MATRIX_CD_TICKS = 900;

    /** 过载铭文：法术伤害 +60%。 */
    public static final double OVERLOAD_GLYPH_DMG_BONUS = 0.60D;
    /** 过载铭文：范围 +50%。 */
    public static final double OVERLOAD_GLYPH_RADIUS_BONUS = 0.50D;

    /** 奇点持续（tick）：60t = 3 秒。 */
    public static final int SINGULARITY_DURATION_TICKS = 60;
    /** 奇点引力半径（格）。 */
    public static final double SINGULARITY_RADIUS = 8.0D;
    /** 奇点结束时引爆的额外倍率：+25%。 */
    public static final double SINGULARITY_DETONATE_BONUS = 0.25D;
    /** 奇点坍缩主动技冷却（tick）：900t = 45 秒。 */
    public static final int SINGULARITY_CD_TICKS = 900;

    // ==================================================================
    // 魔纹剑士
    // ==================================================================

    /** 魔纹剑士基础内置 CD（tick）：60t = 3 秒。 */
    public static final int SPELLBLADE_BASE_ICD_TICKS = 60;
    /** 剑刃风暴期间的内置 CD（tick）：10t = 0.5 秒。 */
    public static final int SPELLBLADE_STORM_ICD_TICKS = 10;
    /** 学了符文过载后的内置 CD（tick）：100t = 5 秒（换来双魔纹齐发）。 */
    public static final int SPELLBLADE_OVERLOAD_ICD_TICKS = 100;

    /** 每次剑击触发回蓝：最大魔力的 5%。 */
    public static final double SPELLBLADE_MANA_RESTORE_RATIO = 0.05D;
    /** 「低魔力」阈值：当前魔力 < 10% 最大魔力。 */
    public static final double SPELLBLADE_LOW_MANA_THRESHOLD = 0.10D;
    /** 低魔力时物理伤害惩罚：−15%（×0.85）。 */
    public static final double SPELLBLADE_LOW_MANA_PHYS_PENALTY = 0.15D;

    /** 附魔师之剑的主手加成：+15% 法术伤害。 */
    public static final double ENCHANTERS_SWORD_BONUS = 0.15D;
    /** 附魔师之剑的注册名关键字（{@code ars_nouveau:enchanters_sword}）。 */
    public static final String ENCHANTERS_SWORD_ID = "enchanters_sword";

    /** 符文共鸣：法术伤害 +25%。 */
    public static final double RUNE_RESONANCE_SPELL_BONUS = 0.25D;
    /** 符文共鸣：法术耗蓝 −20%。 */
    public static final double RUNE_RESONANCE_MANA_REDUCE = 0.20D;
    /** 符文共鸣：物理命中追加 50% 法伤。 */
    public static final double RUNE_RESONANCE_PHYS_FROM_SPELL = 0.50D;

    /** 符文疾风：连续命中 3 次无视内置 CD。 */
    public static final int RUNE_FLURRY_HITS = 3;
    /** 符文疾风：攻速 +20%。 */
    public static final double RUNE_FLURRY_ASPD_BONUS = 0.20D;

    /** 剑刃风暴持续（tick）：200t = 10 秒。 */
    public static final int SWORD_STORM_DURATION_TICKS = 200;
    /** 剑刃风暴的剑气射程（格）。 */
    public static final double SWORD_STORM_RANGE = 6.0D;
    /** 剑刃风暴主动技冷却（tick）：900t = 45 秒。 */
    public static final int SWORD_STORM_CD_TICKS = 900;

    /** 符文过载：剑击伤害 +60%。 */
    public static final double RUNE_OVERLOAD_POWER_BONUS = 0.60D;
    /** 符文过载：剑击暴击倍率 ×1.50。 */
    public static final double RUNE_OVERLOAD_CRIT_MULT = 1.50D;

    /** 咒剑裁决：消耗最大魔力的 30%。 */
    public static final double JUDGMENT_MANA_COST_RATIO = 0.30D;
    /** 咒剑裁决的扇形半径（格）。 */
    public static final double JUDGMENT_RANGE = 5.0D;
    /** 咒剑裁决的麻痹时长（tick）：40t = 2 秒。 */
    public static final int JUDGMENT_PARALYZE_TICKS = 40;
    /** 咒剑裁决冷却（tick）：800t = 40 秒。 */
    public static final int JUDGMENT_CD_TICKS = 800;

    // ==================================================================
    // 通用树：奥术流转 / 法力屏障 / 快速咏唱
    // ==================================================================

    /** 奥术流转的持续时间（tick）：60t = 3 秒。 */
    public static final int ARCANE_FLOW_TICKS = 60;
    /** 奥术流转期间法术伤害 +10%。 */
    public static final double ARCANE_FLOW_DMG_BONUS = 0.10D;

    /** 法力屏障最多减免 30% 伤害。 */
    public static final double MANA_BARRIER_MAX_REDUCE = 0.30D;
    /** 法力屏障：每减免 1 点伤害消耗 10 点魔力。 */
    public static final double MANA_BARRIER_MANA_PER_DMG = 10.0D;
    /** 法力屏障的魔力下限：低于最大魔力的 20% 时不再生效（防止把自己抽干）。 */
    public static final double MANA_BARRIER_MIN_MANA_RATIO = 0.20D;

    /** 快速咏唱：法术耗蓝 −15%。 */
    public static final double QUICK_CASTING_MANA_REDUCE = 0.15D;
    /** 快速咏唱：移速窗口（tick）：40t = 2 秒。 */
    public static final int QUICK_CASTING_SPD_TICKS = 40;

    /**
     * 一次法力屏障结算的结果。
     *
     * @param blockedDamage 被挡掉的伤害（已按 30% 上限与剩余魔力封顶）
     * @param manaSpent     实际消耗的魔力（{@code blockedDamage / MANA_BARRIER_MANA_PER_DMG}）
     */
    public record BarrierResult(double blockedDamage, double manaSpent) {
    }

    private static final BarrierResult NO_BARRIER = new BarrierResult(0.0D, 0.0D);

    private MagicianEffects() {
    }

    // ==================================================================
    // 流派判定
    // ==================================================================

    /** 是否学了魔法师的根节点「魔符铭刻」。 */
    public static boolean hasInscription(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id());
    }

    /** 是否学了魔纹剑士的并列根「元素涌流」。 */
    public static boolean hasElementalSurge(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id());
    }

    /**
     * 当前流派（互斥脏数据按 {@link SkillTreeRules#normalise} 归一，先学的根留下）。
     *
     * <p>判定顺序与枚举顺序一致：魔符铭刻在元素涌流之前，所以脏存档里两个根都学过的玩家
     * 会稳定落到 {@link School#GLYPH}，不会出现「这一 tick 是法系、下一 tick 是剑士」。</p>
     */
    public static School school(Set<String> learned) {
        if (learned == null || learned.isEmpty()) {
            return School.NONE;
        }
        Set<String> effective = SkillTreeRules.normalise(learned);
        if (effective.contains(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id())) {
            return School.GLYPH;
        }
        if (effective.contains(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id())) {
            return School.SPELLBLADE;
        }
        return School.NONE;
    }

    public static boolean isGlyphSchool(Set<String> learned) {
        return school(learned) == School.GLYPH;
    }

    public static boolean isSpellbladeSchool(Set<String> learned) {
        return school(learned) == School.SPELLBLADE;
    }

    /**
     * 护甲效率：魔纹剑士 80%，秘法流 / 无流派 100%。
     *
     * <p>返回值直接作为 {@code Attributes.ARMOR} 的 {@code MULTIPLY_TOTAL} 倍数-1 使用
     * （{@code 0.80 - 1 = -0.20}），与剑士 / 游侠同一条口径。</p>
     */
    public static double armorEfficiency(Set<String> learned) {
        return school(learned) == School.SPELLBLADE ? SPELLBLADE_ARMOR_EFFICIENCY : 1.0D;
    }

    // ==================================================================
    // 秘法魔符
    // ==================================================================

    /** 是否学了连锁铭文。 */
    public static boolean hasChainGlyph(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.CHAIN_GLYPH.id());
    }

    /** 是否学了奥术法阵。 */
    public static boolean hasArcaneMatrix(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.ARCANE_MATRIX.id());
    }

    /** 是否学了过载铭文。 */
    public static boolean hasOverloadGlyph(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.OVERLOAD_GLYPH.id());
    }

    /** 是否学了奇点坍缩。 */
    public static boolean hasSingularityCollapse(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.SINGULARITY_COLLAPSE.id());
    }

    /**
     * 连锁魔符第 {@code bounceIndex} 次弹射的伤害。
     *
     * <p>第 1 次 85%、第 2 次 70%、第 3 次 55%（每弹一次 −15%）。
     * {@code bounceIndex} 会被钳到 {@code [1, CHAIN_MAX_TARGETS]}：0 按第 1 次算，
     * 越界按最后一次算——不返回负数、也不让「弹到第 4 个」白嫖满额。</p>
     */
    public static double chainDamage(double base, int bounceIndex) {
        if (base <= 0.0D) {
            return 0.0D;
        }
        int index = Math.max(1, Math.min(CHAIN_MAX_TARGETS, bounceIndex));
        double multiplier = 1.0D - CHAIN_DECAY_PER_BOUNCE * index;
        return Math.max(0.0D, base * multiplier);
    }

    /**
     * 奥术法阵每次爆炸的伤害：{@code 基础伤害 × 60%}，学 {@code OVERLOAD_GLYPH} 时再 ×1.60。
     *
     * <p>与奇点不同，法阵的「过载增伤」是乘在每一次爆炸上的——三次都吃到，所以单看一次
     * 只有 96%，连续三次才是这套的爆发点。</p>
     */
    public static double arcaneMatrixDamage(double base, boolean overload) {
        if (base <= 0.0D) {
            return 0.0D;
        }
        double multiplier = ARCANE_MATRIX_POWER_RATIO
                * (1.0D + (overload ? OVERLOAD_GLYPH_DMG_BONUS : 0.0D));
        return base * multiplier;
    }

    /** 奇点引力半径：基础 8 格，学 {@code OVERLOAD_GLYPH} 时 +50%。 */
    public static double singularityRadius(boolean overload) {
        return SINGULARITY_RADIUS * (1.0D + (overload ? OVERLOAD_GLYPH_RADIUS_BONUS : 0.0D));
    }

    /**
     * 奇点结束时引爆的伤害：{@code 基础伤害 × (1 + 25%)}，学 {@code OVERLOAD_GLYPH} 时再 ×1.60。
     *
     * <p>引爆加成与过载加成是相乘关系：两者都在描述「同一个最终爆发」，
     * 加法会让「既学过载又攒满奇点」的收益低于两条天赋各自的描述值。</p>
     */
    public static double singularityDamage(double base, boolean overload) {
        if (base <= 0.0D) {
            return 0.0D;
        }
        double detonate = 1.0D + SINGULARITY_DETONATE_BONUS;
        double overloadMultiplier = 1.0D + (overload ? OVERLOAD_GLYPH_DMG_BONUS : 0.0D);
        return base * detonate * overloadMultiplier;
    }

    // ==================================================================
    // 魔纹剑士
    // ==================================================================

    /** 是否学了符文共鸣。 */
    public static boolean hasRuneResonance(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.RUNE_RESONANCE.id());
    }

    /** 是否学了符文疾风。 */
    public static boolean hasRuneFlurry(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.RUNE_FLURRY.id());
    }

    /** 是否学了剑刃风暴。 */
    public static boolean hasSwordStorm(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.ARCANE_SWORD_STORM.id());
    }

    /** 是否学了符文过载。 */
    public static boolean hasRuneOverload(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.RUNE_OVERLOAD.id());
    }

    /** 是否学了咒剑裁决。 */
    public static boolean hasJudgment(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.SPELLBLADE_JUDGMENT.id());
    }

    /**
     * 魔纹剑士当前的内置 CD（tick）。
     *
     * <p>三档优先级有语义，不能调换：</p>
     * <ol>
     *   <li><b>剑刃风暴期间</b> → 10t（0.5 秒）。风暴本身只有 10 秒，若还按 3 秒一次，
     *       一条命最多触发 3 次，和「爆发窗口」的定位不符；</li>
     *   <li><b>学了符文过载</b> → 100t（5 秒）。作为交换，剑击会同时打两格魔纹，
     *       所以必须拉长间隔，否则双魔纹的期望收益直接翻倍；</li>
     *   <li><b>其它</b> → 60t（3 秒）。</li>
     * </ol>
     */
    public static int spellbladeIcdTicks(Set<String> learned, boolean stormActive) {
        if (stormActive) {
            return SPELLBLADE_STORM_ICD_TICKS;
        }
        return hasRuneOverload(learned) ? SPELLBLADE_OVERLOAD_ICD_TICKS : SPELLBLADE_BASE_ICD_TICKS;
    }

    /** 剑击触发后回复的魔力：{@code 最大魔力 × 5%}。 */
    public static double spellbladeManaRestore(double maxMana) {
        return Math.max(0.0D, maxMana) * SPELLBLADE_MANA_RESTORE_RATIO;
    }

    /** 当前魔力比例是否低于 10%（低魔力惩罚的判据）。 */
    public static boolean isLowMana(double currentMana, double maxMana) {
        return maxMana > 0.0D && currentMana / maxMana < SPELLBLADE_LOW_MANA_THRESHOLD;
    }

    /** 低魔力时的物理伤害：×0.85；魔力充足时原样返回。 */
    public static double lowManaPhysicalDamage(double damage, boolean lowMana) {
        if (damage <= 0.0D) {
            return 0.0D;
        }
        return lowMana ? damage * (1.0D - SPELLBLADE_LOW_MANA_PHYS_PENALTY) : damage;
    }

    /**
     * 这个物品 id 是不是「附魔师之剑」。
     *
     * <p>只做小写包含判断：整合包里的注册名可能是 {@code ars_nouveau:enchanters_sword}
     * 或带命名空间的变体，比全等更稳；传 {@code null} 返回 {@code false}。</p>
     */
    public static boolean isEnchantersSword(String itemId) {
        return itemId != null
                && itemId.toLowerCase(Locale.ROOT).contains(ENCHANTERS_SWORD_ID);
    }

    /**
     * 魔纹剑士的法术伤害倍率。
     *
     * <p>三个来源<b>相加</b>（都是「+x% 法术伤害」的同一乘区）：</p>
     * <ul>
     *   <li>{@code enchanters_sword} +15%</li>
     *   <li>符文共鸣 +25%</li>
     *   <li>符文过载 +60%</li>
     * </ul>
     */
    public static double spellbladeSpellMultiplier(Set<String> learned, boolean enchantersSword) {
        double bonus = 0.0D;
        if (enchantersSword) {
            bonus += ENCHANTERS_SWORD_BONUS;
        }
        if (hasRuneResonance(learned)) {
            bonus += RUNE_RESONANCE_SPELL_BONUS;
        }
        if (hasRuneOverload(learned)) {
            bonus += RUNE_OVERLOAD_POWER_BONUS;
        }
        return 1.0D + bonus;
    }

    /** 符文共鸣后的法术耗蓝：−20%；没学时原样返回。 */
    public static double runeResonanceManaCost(double baseCost, Set<String> learned) {
        if (baseCost <= 0.0D || !hasRuneResonance(learned)) {
            return baseCost;
        }
        return baseCost * (1.0D - RUNE_RESONANCE_MANA_REDUCE);
    }

    /** 咒剑裁决的魔力消耗：{@code 最大魔力 × 30%}。 */
    public static double judgmentManaCost(double maxMana) {
        return Math.max(0.0D, maxMana) * JUDGMENT_MANA_COST_RATIO;
    }

    // ==================================================================
    // 通用树
    // ==================================================================

    /** 是否学了奥术流转。 */
    public static boolean hasArcaneFlow(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.ARCANE_FLOW.id());
    }

    /** 是否学了法力屏障。 */
    public static boolean hasManaBarrier(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.MANA_BARRIER.id());
    }

    /** 是否学了快速咏唱。 */
    public static boolean hasQuickCasting(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.QUICK_CASTING.id());
    }

    /** 奥术流转期间的伤害倍率：+10%；未激活时 1.0。 */
    public static double arcaneFlowDamageMultiplier(boolean active) {
        return active ? 1.0D + ARCANE_FLOW_DMG_BONUS : 1.0D;
    }

    /** 快速咏唱后的法术耗蓝：−15%；没学时原样返回。 */
    public static double quickCastingManaCost(double baseCost, boolean active) {
        if (baseCost <= 0.0D || !active) {
            return baseCost;
        }
        return baseCost * (1.0D - QUICK_CASTING_MANA_REDUCE);
    }

    /**
     * 法力屏障的一次结算。
     *
     * <h2>公式</h2>
     * <pre>
     *   可挡上限 = incomingDmg × 30%
     *   可用魔力 = currentMana - maxMana × 20%
     *   魔力能挡 = 可用魔力 × 10
     *   blocked  = min(可挡上限, 魔力能挡, incomingDmg)
     *   manaSpent = blocked / 10
     * </pre>
     *
     * <p>三个封顶都必要：只按 30% 封顶会让「魔力很少」时把蓝抽成负数；
     * 只按魔力封顶会让高蓝玩家获得远超 30% 的减伤；不按 {@code incomingDmg} 封顶时，
     * 极端小数值会因浮点误差产生「挡得比伤害还多」。</p>
     *
     * @param incomingDmg 即将受到的伤害
     * @param currentMana 当前魔力
     * @param maxMana     最大魔力
     * @return 挡掉的伤害与实际消耗的魔力；任何一项无法结算时返回 {@code (0, 0)}
     */
    public static BarrierResult manaBarrierMitigation(double incomingDmg, double currentMana, double maxMana) {
        if (incomingDmg <= 0.0D || currentMana <= 0.0D || maxMana <= 0.0D) {
            return NO_BARRIER;
        }
        double floorMana = maxMana * MANA_BARRIER_MIN_MANA_RATIO;
        double availableMana = currentMana - floorMana;
        if (availableMana <= 0.0D) {
            return NO_BARRIER;
        }
        double capByRatio = incomingDmg * MANA_BARRIER_MAX_REDUCE;
        double capByMana = availableMana * MANA_BARRIER_MANA_PER_DMG;
        double blocked = Math.min(Math.min(capByRatio, capByMana), incomingDmg);
        if (blocked <= 0.0D) {
            return NO_BARRIER;
        }
        double spent = Math.min(availableMana, blocked / MANA_BARRIER_MANA_PER_DMG);
        return new BarrierResult(blocked, spent);
    }

    // ==================================================================
    // 旧口径：法术伤害倍率（保留不变，供既有调用点与断言使用）
    // ==================================================================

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
