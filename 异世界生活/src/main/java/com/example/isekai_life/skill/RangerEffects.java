package com.example.isekai_life.skill;

import java.util.Set;

/**
 * 游侠两条流派的数值口径。零 MC 依赖，{@code selfCheck} 直接跑。
 *
 * <h2>极限流派（{@code ranger_extreme}）</h2>
 * <table>
 *   <tr><th>项</th><th>值</th></tr>
 *   <tr><td>护甲效率</td><td>{@value #EXTREME_ARMOR_EFFICIENCY}（完全不享受护甲加成）</td></tr>
 *   <tr><td>受到伤害</td><td>×{@value #EXTREME_DAMAGE_TAKEN_MULTIPLIER}</td></tr>
 *   <tr><td>造成伤害</td><td>×{@value #EXTREME_DAMAGE_DEALT_MULTIPLIER}（攻击伤害 +100%）</td></tr>
 *   <tr><td>闪避增伤</td><td>普通闪避后 {@value #NORMAL_DODGE_DAMAGE_MULTIPLIER} 倍、
 *       完美闪避后 {@value #PERFECT_DODGE_DAMAGE_MULTIPLIER} 倍，持续
 *       {@value #DODGE_BUFF_DURATION_TICKS} tick（5 秒）</td></tr>
 * </table>
 *
 * <p>增伤与「攻击伤害 +100%」<b>叠乘</b>：完美闪避 + 命中 = 2 × 2 = 4 倍基础伤害。
 * 这是刻意留的上限——极限流派没有任何减伤手段，护甲 0 且受伤翻倍，打出 4 倍是它的生存空间。</p>
 *
 * <h2>迅捷流派（{@code ranger_swift}）</h2>
 * <table>
 *   <tr><th>项</th><th>值</th></tr>
 *   <tr><td>护甲效率</td><td>{@value #SWIFT_ARMOR_EFFICIENCY}（60%）</td></tr>
 *   <tr><td>闪避 / 完美闪避窗口</td><td>×{@value #SWIFT_WINDOW_MULTIPLIER}（翻倍）</td></tr>
 *   <tr><td>额外箭</td><td>普通闪避 +{@value #NORMAL_DODGE_ARROWS} 箭 / 完美闪避
 *       +{@value #PERFECT_DODGE_ARROWS} 箭，作用于「下一次射击」</td></tr>
 * </table>
 *
 * <h2>为什么「窗口」是我们自己的一套常量</h2>
 * 「完美格挡组」（efperfectblock）自己有一套判定窗口，但那是<b>它</b>的口径、且是全局配置，
 * 我们改不了别人家的东西，也不该改。所以这里的窗口只描述<b>我们接受信号的时限</b>：
 * 闪避开始后 {@value #BASE_DODGE_WINDOW_TICKS} tick 内的攻击被躲开算一次「普通闪避成交」，
 * {@value #BASE_PERFECT_WINDOW_TICKS} tick 内到达的完美信号才升格为「完美闪避」。
 * 迅捷流派把这两个窗口一起翻倍，这就是「闪避/完美闪避窗口翻倍」的落点。
 */
public final class RangerEffects {

    /** 极限流派：护甲效率（0 = 护甲完全不生效）。 */
    public static final double EXTREME_ARMOR_EFFICIENCY = 0.0D;
    /** 极限流派：受到伤害倍率（翻倍）。 */
    public static final double EXTREME_DAMAGE_TAKEN_MULTIPLIER = 2.0D;
    /** 极限流派：造成伤害倍率（+100%）。 */
    public static final double EXTREME_DAMAGE_DEALT_MULTIPLIER = 2.0D;

    /** 迅捷流派：护甲效率（60%）。 */
    public static final double SWIFT_ARMOR_EFFICIENCY = 0.60D;
    /** 迅捷流派：窗口倍率（翻倍）。 */
    public static final double SWIFT_WINDOW_MULTIPLIER = 2.0D;

    /** 闪避增伤持续时间：100 tick = 5 秒。 */
    public static final int DODGE_BUFF_DURATION_TICKS = 100;
    /** 普通闪避后的伤害倍率。 */
    public static final double NORMAL_DODGE_DAMAGE_MULTIPLIER = 1.5D;
    /** 完美闪避后的伤害倍率。 */
    public static final double PERFECT_DODGE_DAMAGE_MULTIPLIER = 2.0D;

    /** 闪避成功窗口（tick）：基准 0.5 秒。 */
    public static final int BASE_DODGE_WINDOW_TICKS = 10;
    /** 完美闪避窗口（tick）：基准 0.3 秒。 */
    public static final int BASE_PERFECT_WINDOW_TICKS = 6;

    /** 普通闪避后下一次射击额外增加的箭数。 */
    public static final int NORMAL_DODGE_ARROWS = 1;
    /** 完美闪避后下一次射击额外增加的箭数。 */
    public static final int PERFECT_DODGE_ARROWS = 2;
    /** 额外箭的硬上限：完美闪避也只是「多射 2 箭」，不随连续闪避累加。 */
    public static final int MAX_EXTRA_ARROWS = 2;

    /** 游侠当前处于哪条流派。两条互斥，同一时刻只可能有一个。 */
    public enum School {
        /** 没有（未刻印游侠 / 没学流派 / 脏数据被归一掉）。 */
        NONE,
        /** 极限流派。 */
        EXTREME,
        /** 迅捷流派。 */
        SWIFT
    }

    private RangerEffects() {
    }

    /**
     * 当前流派。
     *
     * <p>走 {@link SkillTreeRules#normalise}：手改存档让两个流派同时「学过」时，按枚举顺序
     * 稳定取先学的那个（极限流派在前），不会出现两套效果一起生效。</p>
     */
    public static School school(Set<String> learned) {
        if (learned == null || learned.isEmpty()) {
            return School.NONE;
        }
        Set<String> effective = SkillTreeRules.normalise(learned);
        if (effective.contains(SkillNode.RANGER_EXTREME.id())) {
            return School.EXTREME;
        }
        if (effective.contains(SkillNode.RANGER_SWIFT.id())) {
            return School.SWIFT;
        }
        return School.NONE;
    }

    public static boolean hasExtreme(Set<String> learned) {
        return school(learned) == School.EXTREME;
    }

    public static boolean hasSwift(Set<String> learned) {
        return school(learned) == School.SWIFT;
    }

    /** 护甲效率：极限 0 / 迅捷 0.6 / 其它 1.0（不受影响）。 */
    public static double armorEfficiency(Set<String> learned) {
        return switch (school(learned)) {
            case EXTREME -> EXTREME_ARMOR_EFFICIENCY;
            case SWIFT -> SWIFT_ARMOR_EFFICIENCY;
            case NONE -> 1.0D;
        };
    }

    /** 受到伤害的倍率：只有极限流派翻倍。 */
    public static double damageTakenMultiplier(Set<String> learned) {
        return school(learned) == School.EXTREME ? EXTREME_DAMAGE_TAKEN_MULTIPLIER : 1.0D;
    }

    /** 造成伤害的倍率：只有极限流派 +100%。 */
    public static double damageDealtMultiplier(Set<String> learned) {
        return school(learned) == School.EXTREME ? EXTREME_DAMAGE_DEALT_MULTIPLIER : 1.0D;
    }

    /** 「闪避成交」窗口：迅捷流派翻倍。 */
    public static int dodgeWindowTicks(Set<String> learned) {
        return scaleWindow(BASE_DODGE_WINDOW_TICKS, learned);
    }

    /** 「完美闪避」窗口：迅捷流派翻倍。 */
    public static int perfectWindowTicks(Set<String> learned) {
        return scaleWindow(BASE_PERFECT_WINDOW_TICKS, learned);
    }

    private static int scaleWindow(int base, Set<String> learned) {
        return hasSwift(learned) ? (int) Math.round(base * SWIFT_WINDOW_MULTIPLIER) : base;
    }

    /**
     * 闪避本身给多少增伤倍率（不看是否还在 5 秒内）。
     *
     * @param perfect 这次闪避是否被判定为完美闪避
     */
    public static double dodgeBuffMultiplier(boolean perfect) {
        return perfect ? PERFECT_DODGE_DAMAGE_MULTIPLIER : NORMAL_DODGE_DAMAGE_MULTIPLIER;
    }

    /**
     * 一次闪避<b>当下</b>能提供的增伤倍率。
     *
     * <p>只有极限流派有闪避增伤；迅捷流派的收益在「额外箭」与「窗口」上，
     * 两者不能叠加成「既加箭又加伤」。{@code nowTick} 超过 {@code buffUntil} 时返回 1.0。</p>
     */
    public static double activeBuffMultiplier(Set<String> learned, boolean perfect, long nowTick,
                                             long buffUntil) {
        if (school(learned) != School.EXTREME || nowTick > buffUntil) {
            return 1.0D;
        }
        return dodgeBuffMultiplier(perfect);
    }

    /**
     * 这次闪避给下一次射击留几支额外箭。
     *
     * <p>只有迅捷流派有；返回值已经过 {@link #MAX_EXTRA_ARROWS} 夹取，
     * 直接写进「待发射额外箭」的存档字段即可。</p>
     */
    public static int extraArrows(Set<String> learned, boolean perfect) {
        if (school(learned) != School.SWIFT) {
            return 0;
        }
        int arrows = perfect ? PERFECT_DODGE_ARROWS : NORMAL_DODGE_ARROWS;
        return Math.min(arrows, MAX_EXTRA_ARROWS);
    }

    /** 把新的额外箭数与已有值合并：取较大值而不是相加（完美闪避覆盖普通闪避）。 */
    public static int mergeExtraArrows(int current, int incoming) {
        int merged = Math.max(current, incoming);
        return Math.max(0, Math.min(merged, MAX_EXTRA_ARROWS));
    }

    /** 一次闪避是否还在「完美判定」窗口内（{@code elapsed} 是从闪避开始算起的 tick 数）。 */
    public static boolean withinPerfectWindow(Set<String> learned, int elapsed) {
        return elapsed >= 0 && elapsed <= perfectWindowTicks(learned);
    }

    /** 一次闪避是否还在「成交」窗口内。 */
    public static boolean withinDodgeWindow(Set<String> learned, int elapsed) {
        return elapsed >= 0 && elapsed <= dodgeWindowTicks(learned);
    }

    // ------------------------------------------------------------------
    // 增伤档位的合并（纯函数，供 RangerState 写入 NBT 前调用）
    //
    // 这两条抽出来是因为它们踩过坑：早先只存一个「是不是完美档」的布尔、且不和截止刻一起判，
    // 结果完美闪避过一次之后，后面每次普通闪避都会继承 2.0×（布尔永远不会自己变回 false）。
    // 抽成纯函数之后 selfCheck 能直接钉住这三个边界。
    // ------------------------------------------------------------------

    /**
     * 叠加一次闪避增伤后，档位是不是「完美」。
     *
     * @param currentPerfect 旧增伤是不是完美档
     * @param currentAlive   旧增伤是否还没过期（{@code currentUntil >= now}）
     * @param perfect        这次是不是完美闪避
     */
    public static boolean buffBecomesPerfect(boolean currentPerfect, boolean currentAlive, boolean perfect) {
        return perfect || (currentPerfect && currentAlive);
    }

    /**
     * 叠加一次闪避增伤后的截止刻：取「还活着的旧截止刻」与「新截止刻」里较晚的那个。
     *
     * <p>旧档已过期时不能把它的截止刻带过来——那会让一次普通闪避莫名其妙多续几 tick。</p>
     */
    public static long buffUntilAfter(long currentUntil, long nowTick, long untilTick) {
        long keptUntil = currentUntil >= nowTick ? currentUntil : 0L;
        return Math.max(untilTick, keptUntil);
    }
}
