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
    /** 两种引爆和致命一箭 Boss 附伤上限共用的远程基准。 */
    public static final double RANGED_BASE_ATTACK = 8.0D;

    public static double drawSpeedBonus(Set<String> learned) {
        return Math.max(hasPointBlankShot(learned) ? POINT_BLANK_DRAW_BONUS : 0.0D,
                hasSwiftReload(learned) ? SWIFT_RELOAD_DRAW_BONUS : 0.0D);
    }

    public static int extraDrawAdvanceTicks(int usedTicks, double bonus) {
        if (usedTicks <= 0 || bonus <= 0.0D) return 0;
        return (int) Math.floor(usedTicks * bonus) - (int) Math.floor((usedTicks - 1) * bonus);
    }

    // Forge 会写回剩余时长。第 t 刻（t > 0）回调前，progress = t + floor((t - 1) * bonus).
    static int drawAdvanceForProgress(int progress, double bonus) {
        int elapsed = (int) Math.ceil(progress / (1.0D + bonus));
        return extraDrawAdvanceTicks(elapsed, bonus);
    }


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

    // ==================================================================
    // P2-2 游侠后端：两条流派的 16 个节点数值 + 通用树弓箭线
    //
    // 口径纪律（与前几波一致，别随手改）：
    //   1) 本类<b>零 Minecraft / EpicFight / Forge 依赖</b>，只放「数字与纯函数」，
    //      所以 {@code selfCheck} 能在没有游戏的环境里把每一个边界钉住；
    //   2) 所有「倍率」都写成<b>增量</b>（0.30 = +30%），调用点统一乘 {@code (1 + 常量)}。
    //      早先有人在别的职业里直接写 1.30 再乘，结果叠了两次变成 1.69；
    //   3) 所有「触发阈值 / 半径 / 冷却」都以 tick 与「格」为单位，格 = MC 的方块距离。
    // ==================================================================

    // ---- 极限流 · 致命专注（LETHAL_FOCUS）----

    /**
     * 致命专注：闪避增伤的持续时间。
     *
     * <p>未学时仍是 {@link #DODGE_BUFF_DURATION_TICKS}（5 秒），学了才延长到 8 秒。
     * 通过 {@link #dodgeBuffDurationTicks(Set)} 取用，<b>不要</b>在调用点直接抄这个常量——
     * 那样「没学节点也吃 8 秒」的 bug 会在真机上表现为「极限流爆伤窗口翻倍」。</p>
     */
    public static final int LETHAL_FOCUS_BUFF_TICKS = 160;

    /** 致命专注：暴击箭（死眼 / 雷暴共鸣触发的那一箭）额外增伤 +25%。 */
    public static final double LETHAL_FOCUS_CRIT_BONUS = 0.25D;

    // ---- 极限流 A 线 · 鹰眼穿刺（HAWKEYE_PIERCE）----

    /** 鹰眼穿刺：无视目标护甲的比例（60%）。 */
    public static final double HAWKEYE_ARMOR_IGNORE = 0.60D;

    /** 鹰眼穿刺：距离增伤的上限（+35%）。 */
    public static final double HAWKEYE_DIST_BONUS_MAX = 0.35D;

    /** 鹰眼穿刺：距离增伤封顶距离（20 格）。 */
    public static final double HAWKEYE_MAX_DIST = 20.0D;

    /**
     * 鹰眼穿刺：判「满蓄力」的力度门槛。
     *
     * <p>{@code BowItem#getPowerForTime} 满蓄力正好是 1.0；留 0.90 的余量是因为
     * 客户端在 19/20 tick 之间松开鼠标时算出来的往往是 0.96~0.99，卡 1.0 会让「满蓄力」
     * 变成手感玄学。弩的蓄力参数恒为 0，调用点按 1.0 处理。</p>
     */
    public static final double HAWKEYE_FULL_DRAW_POWER = 0.90D;

    /**
     * 每点护甲折算的减伤比例。
     *
     * <p>与 {@code SwordsmanEffects#ARMOR_PER_POINT_REDUCTION} 同一口径（0.04 = 每点 4%）。
     * 两处写成各自类里的常量而不是互相引用：这个类要求零依赖，反向引用会让
     * {@code selfCheck} 的类加载链变长。</p>
     */
    public static final double ARMOR_PER_POINT_REDUCTION = 0.04D;

    // ---- 极限流 A 线终端 · 致命一箭（DEADEYE_SHOT）----

    /** 致命一箭：按目标缺失生命的 15% 折算追加伤害。 */
    public static final double DEADEYE_MISSING_HP_RATIO = 0.15D;

    /** 致命一箭：就绪窗口 120 tick（6 秒）——挂上后 6 秒内的下一箭命中才消耗。 */
    public static final int DEADEYE_WINDOW_TICKS = 120;

    /** 致命一箭：冷却 500 tick（25 秒）。 */
    public static final int DEADEYE_COOLDOWN_TICKS = 500;

    /** 致命一箭：必暴击的倍率（×1.5）。 */
    public static final double DEADEYE_CRIT_MULT = 1.5D;

    // ---- 极限流 B 线 · 抵近射击（POINT_BLANK_SHOT）----

    public static final double POINT_BLANK_DRAW_BONUS = 0.40D;

    /** 抵近射击：判「贴脸」的半径（8 格）。 */
    public static final double POINT_BLANK_RADIUS = 8.0D;

    /** 抵近射击：8 格内远程命中增伤（+30%）。 */
    public static final double POINT_BLANK_DMG_BONUS = 0.30D;

    // ---- 极限流 B 线终端 · 疾风齐射（GALE_VOLLEY）----

    /** 疾风齐射：一次射出的箭数（5）。 */
    public static final int GALE_VOLLEY_COUNT = 5;

    /** 疾风齐射：每支箭的伤害系数（基础伤害 ×0.60）。 */
    public static final double GALE_VOLLEY_DMG_RATIO = 0.60D;

    /** 疾风齐射：冷却 500 tick（25 秒）。 */
    public static final int GALE_VOLLEY_COOLDOWN_TICKS = 500;

    /** 疾风齐射：扇形每支箭的偏转角（度）。5 支 ×10° = ±20° 的扇面。 */
    public static final double GALE_VOLLEY_SPREAD_DEG = 10.0D;

    // ---- 迅捷流 · 迅捷装填（SWIFT_RELOAD）----

    public static final double SWIFT_RELOAD_DRAW_BONUS = 0.50D;

    // ---- 迅捷流 A 线 · 箭矢爆破（ARROW_DETONATION）----

    /** 狩猎标记：叠到第几层引爆（7）。 */
    public static final int HUNTING_MARK_TRIGGER = 7;

    /** 狩猎标记：引爆半径（5 格）。 */
    public static final double HUNTING_DETONATE_RADIUS = 5.0D;

    /** 狩猎标记：引爆伤害 = 攻击力 × 2。 */
    public static final double HUNTING_DETONATE_MULT = 2.0D;

    /**
     * 标记（狩猎 / 电流）的保留时长：超过这么久没有再叠层就清零。
     *
     * <p>没有这条，层数会永久挂在目标 UUID 上，玩家换个目标打时旧层数还在，
     * 表现为「打一只新怪第一箭就引爆」。同时它也是标记表定期回收的判据。</p>
     */
    public static final int HUNTING_MARK_MEMORY_TICKS = 600;

    // ---- 迅捷流 A 线终端 · 猎杀过载（HUNTING_OVERLOAD）----

    /** 猎杀过载：引爆后回复最大生命的 10%。 */
    public static final double HUNTING_OVERLOAD_HEAL_RATIO = 0.10D;

    /** 猎杀过载：引爆后加速幅度（+25%，实际以原版「速度 II」表达）。 */
    public static final double HUNTING_OVERLOAD_SPD_BONUS = 0.25D;

    /** 猎杀过载：加速持续 60 tick（3 秒）。 */
    public static final int HUNTING_OVERLOAD_SPD_TICKS = 60;

    // ---- 迅捷流 B 线 · 伏特箭（VOLT_ARROW）----

    /** 电流标记：叠到第几层引爆（5）。 */
    public static final int VOLT_MARK_TRIGGER = 5;

    /** 电流标记：引爆伤害 = 攻击力 × 1。 */
    public static final double VOLT_DETONATE_MULT = 1.0D;

    /** 电流标记：麻痹持续 40 tick（2 秒）。 */
    public static final int VOLT_PARALYZE_TICKS = 40;

    /** 电流标记：连锁半径（5 格）。 */
    public static final double VOLT_CHAIN_RADIUS = 5.0D;

    /** 电流标记：麻痹免疫冷却 600 tick（30 秒）—— 同一个目标不会被连续麻痹锁死。 */
    public static final int VOLT_IMMUNITY_TICKS = 600;

    /** 伏特箭的麻痹强度：缓慢 V（amplifier = 4，0 起算）。 */
    public static final int VOLT_PARALYZE_SLOW_AMPLIFIER = 4;

    // ---- 迅捷流 B 线终端 · 风暴共鸣（STORM_RESONANCE）----

    /** 风暴共鸣：对「处于麻痹或麻痹免疫期」的目标，远程攻击的暴击概率（30%）。 */
    public static final double STORM_RESONANCE_CRIT_CHANCE = 0.30D;

    /** 风暴共鸣：暴击倍率（×1.5，与死眼一击同档）。 */
    public static final double STORM_RESONANCE_CRIT_MULT = 1.5D;

    // ---- 通用树 · 箭袋整备（QUIVER_CONSERVATION）----

    /** 箭袋整备：射箭时返还 1 支原版箭的概率（25%）。 */
    public static final double QUIVER_SAVE_CHANCE = 0.25D;

    /** 箭袋整备：箭矢飞行速度加成（+20%）。 */
    public static final double QUIVER_ARROW_SPEED_BONUS = 0.20D;

    // ---- 通用树 · 灵巧翻滚（ACROBATIC_EVADE）----

    /** 灵巧翻滚：闪避开始后免疫弹射物伤害的时长（30 tick = 1.5 秒）。 */
    public static final int ACROBATIC_PROJ_IMMUNE_TICKS = 30;

    // ---- 通用树 · 屏息瞄准（STEADY_AIM）----

    /** 屏息瞄准：需要保持「潜行或水平静止」多久才算就绪（20 tick = 1 秒）。 */
    public static final int STEADY_AIM_HOLD_TICKS = 20;

    /** 屏息瞄准：就绪状态下射出的箭增伤（+15%）。 */
    public static final double STEADY_AIM_DMG_BONUS = 0.15D;

    /**
     * 屏息瞄准：判「水平静止」的速度阈值（格/tick）。
     *
     * <p>取 0.02：正常步行约 0.1、潜行约 0.03，而玩家被平台/水流轻微推动时水平速度
     * 常在 0.005 以下。卡 0.02 能把「站着微动」算作静止，又不会把「潜行走路」放过。</p>
     */
    public static final double STEADY_AIM_MOVE_EPSILON = 0.02D;

    // ---- 通用树 · 后跃撤步射击（BACKSTEP_SHOT）----

    /** 后跃距离（4 格，用来换算成初速度）。 */
    public static final double BACKSTEP_DIST = 4.0D;

    /** 后跃那一箭的伤害系数（基础伤害 ×0.80）。 */
    public static final double BACKSTEP_ARROW_DMG_RATIO = 0.80D;

    /** 后跃撤步射击：冷却 240 tick（12 秒）。 */
    public static final int BACKSTEP_COOLDOWN_TICKS = 240;

    /** 后跃那一箭命中后施加的缓慢持续时长（60 tick = 3 秒）。 */
    public static final int BACKSTEP_SLOW_TICKS = 60;

    /** 后跃那一箭的缓慢强度：缓慢 II（amplifier = 1，0 起算）。 */
    public static final int BACKSTEP_SLOW_AMPLIFIER = 1;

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

    // ==================================================================
    // P2-2：16 个新节点的识别
    //
    // 全是「这个集合里有没有这个 id」的薄封装。抽成方法而不是让调用点写
    // {@code learned.contains(SkillNode.XXX.id())}，是因为命中路径（每支箭一次）
    // 里写十几遍会让那种方法难以通读，而这里每一个都能被 selfCheck 单点断言。
    // ==================================================================

    private static boolean has(Set<String> learned, SkillNode node) {
        return learned != null && node != null && learned.contains(node.id());
    }

    /** 极限流后端：致命专注。 */
    public static boolean hasLethalFocus(Set<String> learned) {
        return has(learned, SkillNode.LETHAL_FOCUS);
    }

    /** 极限流 A 线：鹰眼穿刺。 */
    public static boolean hasHawkeyePierce(Set<String> learned) {
        return has(learned, SkillNode.HAWKEYE_PIERCE);
    }

    /** 极限流 A 线终端：致命一箭（V 键主动）。 */
    public static boolean hasDeadeyeShot(Set<String> learned) {
        return has(learned, SkillNode.DEADEYE_SHOT);
    }

    /** 极限流 B 线：抵近射击。 */
    public static boolean hasPointBlankShot(Set<String> learned) {
        return has(learned, SkillNode.POINT_BLANK_SHOT);
    }

    /** 极限流 B 线终端：疾风齐射（V 键主动）。 */
    public static boolean hasGaleVolley(Set<String> learned) {
        return has(learned, SkillNode.GALE_VOLLEY);
    }

    /** 迅捷流后端：迅捷装填。 */
    public static boolean hasSwiftReload(Set<String> learned) {
        return has(learned, SkillNode.SWIFT_RELOAD);
    }

    /** 迅捷流 A 线：箭矢爆破。 */
    public static boolean hasArrowDetonation(Set<String> learned) {
        return has(learned, SkillNode.ARROW_DETONATION);
    }

    /** 迅捷流 A 线终端：猎杀过载。 */
    public static boolean hasHuntingOverload(Set<String> learned) {
        return has(learned, SkillNode.HUNTING_OVERLOAD);
    }

    /** 迅捷流 B 线：伏特箭。 */
    public static boolean hasVoltArrow(Set<String> learned) {
        return has(learned, SkillNode.VOLT_ARROW);
    }

    /** 迅捷流 B 线终端：风暴共鸣。 */
    public static boolean hasStormResonance(Set<String> learned) {
        return has(learned, SkillNode.STORM_RESONANCE);
    }

    /**
     * 狩猎标记线是否启用（箭矢爆破 <b>或</b> 猎杀过载）。
     *
     * <p>用「或」而不是只看 A 线：猎杀过载的前置就是箭矢爆破，正常点法下两个都在；
     * 但脏存档里只剩终端时也该继续叠层，否则玩家的引爆会直接失效。</p>
     */
    public static boolean hasHuntingLine(Set<String> learned) {
        return hasArrowDetonation(learned) || hasHuntingOverload(learned);
    }

    /** 电流标记线是否启用（伏特箭 <b>或</b> 风暴共鸣），理由同上。 */
    public static boolean hasVoltLine(Set<String> learned) {
        return hasVoltArrow(learned) || hasStormResonance(learned);
    }

    /** 通用树：箭袋整备（唯一的通用树根）。 */
    public static boolean hasQuiverConservation(Set<String> learned) {
        return has(learned, SkillNode.QUIVER_CONSERVATION);
    }

    /** 通用树：灵巧翻滚。 */
    public static boolean hasAcrobaticEvade(Set<String> learned) {
        return has(learned, SkillNode.ACROBATIC_EVADE);
    }

    /** 通用树：屏息瞄准。 */
    public static boolean hasSteadyAim(Set<String> learned) {
        return has(learned, SkillNode.STEADY_AIM);
    }

    /** 通用树：后跃撤步射击（侧键4 + 右键）。 */
    public static boolean hasBackstepShot(Set<String> learned) {
        return has(learned, SkillNode.BACKSTEP_SHOT);
    }

    /** 通用树 · 自然线：陷阱大师（侧键5 布置陷阱的门禁）。 */
    public static boolean hasTrapMaster(Set<String> learned) {
        return has(learned, SkillNode.TRAP_MASTER);
    }

    /** 通用树 · 自然线终端：野兽契约。 */
    public static boolean hasBeastPact(Set<String> learned) {
        return has(learned, SkillNode.BEAST_PACT);
    }

    // ==================================================================
    // P2-2：数值函数（全部纯函数，selfCheck 直接钉边界）
    // ==================================================================

    /**
     * 闪避增伤能持续多久：学了致命专注 8 秒（{@value #LETHAL_FOCUS_BUFF_TICKS}），
     * 否则维持基准 {@value #DODGE_BUFF_DURATION_TICKS}（5 秒）。
     *
     * <p>⚠ 调用点必须是这个函数，不能直接写 {@link #LETHAL_FOCUS_BUFF_TICKS}：
     * 那个常量是「学了之后」的值，没学的人吃到就是白嫖 3 秒。</p>
     */
    public static int dodgeBuffDurationTicks(Set<String> learned) {
        return hasLethalFocus(learned) ? LETHAL_FOCUS_BUFF_TICKS : DODGE_BUFF_DURATION_TICKS;
    }

    /**
     * 鹰眼穿刺的距离增伤：从 0 格线性涨到 {@value #HAWKEYE_MAX_DIST} 格的
     * {@value #HAWKEYE_DIST_BONUS_MAX}，再远也不涨（封顶）。
     *
     * @param distance 玩家到命中目标的距离（格）；非有限值 / 负数按 0 处理
     */
    public static double hawkeyeDistanceBonus(double distance) {
        if (!Double.isFinite(distance) || distance <= 0.0D) {
            return 0.0D;
        }
        double clamped = Math.min(distance, HAWKEYE_MAX_DIST);
        return HAWKEYE_DIST_BONUS_MAX * (clamped / HAWKEYE_MAX_DIST);
    }

    /**
     * 鹰眼穿刺的破甲穿透伤：按目标护甲被无视的那一截折算。
     *
     * <p>系数与 {@code SwordsmanEffects} 的破甲完全一致（每点护甲 4% 减伤 × 无视比例），
     * 所以「鹰眼打重甲」与「不动要塞破甲」在玩家体感上是同一种收益曲线：
     * 轻甲收益小、重甲 Boss 收益大。</p>
     *
     * @param amount     本次箭矢伤害（含其它加成后的值）
     * @param armorValue 目标护甲值（{@code LivingEntity#getArmorValue}）
     */
    public static double hawkeyeArmorPierce(double amount, double armorValue) {
        double base = Double.isFinite(amount) && amount > 0.0D ? amount : 0.0D;
        double armor = Double.isFinite(armorValue) && armorValue > 0.0D ? armorValue : 0.0D;
        return base * armor * ARMOR_PER_POINT_REDUCTION * HAWKEYE_ARMOR_IGNORE;
    }

    /**
     * 致命一箭的追加伤害。
     *
     * <p>公式：{@code 目标缺失生命 × 0.15}，然后<b>强制</b>过一遍
     * {@link BossDamageRules#clampPercentDamage} —— 对 Boss 封顶「玩家攻击力 × maxAttackMult」。
     * 这一步不能省：游侠的箭本来就吃「造成伤害 +100%」，再叠一层按缺失生命放大的伤害，
     * 打到高血量 Boss 上会直接变成「一箭削掉几格血条」，而 Boss 的设计血量是按
     * 近战面板算的。</p>
     *
     * @param missingHp       目标缺失的生命值（{@code 最大生命 - 当前生命}，点数而不是比例）
     * @param baseAttack      玩家本次攻击力面板
     * @param isBoss          目标是否按 Boss 处理（{@link AssassinRules#isBossByHealth} 同口径）
     * @param maxAttackMult   Boss 封顶的攻击力倍率；调用点传
     *                        {@link BossDamageRules#DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT}
     * @return 追加伤害；非正输入返回 0，Boss 已封顶
     */
    public static double deadeyeBonusDamage(double missingHp, double baseAttack, boolean isBoss,
                                            double maxAttackMult) {
        double raw = Double.isFinite(missingHp) && missingHp > 0.0D
                ? missingHp * DEADEYE_MISSING_HP_RATIO
                : 0.0D;
        // hardCap 传 0 = 不设绝对硬顶：上限只由「攻击力 × 倍率」表达，
        // 这样玩家堆攻击力仍然有效（与 BossDamageRules 的设计意图一致）。
        return BossDamageRules.clampPercentDamage(raw, baseAttack, isBoss, maxAttackMult, 0.0D);
    }

    /** 致命一箭的暴击伤害（必暴击 ×{@value #DEADEYE_CRIT_MULT}）。 */
    public static double deadeyeCritDamage(double amount) {
        double base = Double.isFinite(amount) && amount > 0.0D ? amount : 0.0D;
        return base * DEADEYE_CRIT_MULT;
    }

    /** 致命专注：暴击箭的额外 +25%。 */
    public static double lethalFocusCritBonus(double amount) {
        double base = Double.isFinite(amount) && amount > 0.0D ? amount : 0.0D;
        return base * (1.0D + LETHAL_FOCUS_CRIT_BONUS);
    }

    /** 抵近射击：8 格内的远程命中增伤（+30%）。 */
    public static double pointBlankDamage(double amount) {
        double base = Double.isFinite(amount) && amount > 0.0D ? amount : 0.0D;
        return base * (1.0D + POINT_BLANK_DMG_BONUS);
    }

    /** 这次远程命中算不算「贴脸」（{@value #POINT_BLANK_RADIUS} 格内）。 */
    public static boolean withinPointBlank(double distance) {
        return Double.isFinite(distance) && distance >= 0.0D && distance <= POINT_BLANK_RADIUS;
    }

    /**
     * 疾风齐射每支箭的基础伤害（基础伤害 ×{@value #GALE_VOLLEY_DMG_RATIO}）。
     *
     * <p>原版箭的 {@code baseDamage} 默认 2.0，所以调用点传 2.0 → 1.2。
     * 箭的最终伤害还要乘速度，这里只缩放「基础」那一截，弹道手感与原版一致。</p>
     */
    public static double galeVolleyDamage(double baseAttack) {
        double base = Double.isFinite(baseAttack) && baseAttack > 0.0D ? baseAttack : 0.0D;
        return base * GALE_VOLLEY_DMG_RATIO;
    }

    /** 狩猎标记引爆伤害（攻击力 ×{@value #HUNTING_DETONATE_MULT}）。 */
    public static double huntingDetonateDamage(double baseAttack) {
        double base = Double.isFinite(baseAttack) && baseAttack > 0.0D ? baseAttack : 0.0D;
        return base * HUNTING_DETONATE_MULT;
    }

    /** 猎杀过载的引爆回血（最大生命 ×{@value #HUNTING_OVERLOAD_HEAL_RATIO}）。 */
    public static double huntingOverloadHeal(double maxHealth) {
        double base = Double.isFinite(maxHealth) && maxHealth > 0.0D ? maxHealth : 0.0D;
        return base * HUNTING_OVERLOAD_HEAL_RATIO;
    }

    /** 电流标记引爆伤害（攻击力 ×{@value #VOLT_DETONATE_MULT}）。 */
    public static double voltDetonateDamage(double baseAttack) {
        double base = Double.isFinite(baseAttack) && baseAttack > 0.0D ? baseAttack : 0.0D;
        return base * VOLT_DETONATE_MULT;
    }

    /** 屏息瞄准：就绪状态下射出的箭增伤（+15%）。 */
    public static double steadyAimDamage(double amount) {
        double base = Double.isFinite(amount) && amount > 0.0D ? amount : 0.0D;
        return base * (1.0D + STEADY_AIM_DMG_BONUS);
    }

    /** 后跃撤步那一箭的基础伤害（基础伤害 ×{@value #BACKSTEP_ARROW_DMG_RATIO}）。 */
    public static double backstepArrowDamage(double baseAttack) {
        double base = Double.isFinite(baseAttack) && baseAttack > 0.0D ? baseAttack : 0.0D;
        return base * BACKSTEP_ARROW_DMG_RATIO;
    }

    /** 箭袋整备的箭速倍率（1 + {@value #QUIVER_ARROW_SPEED_BONUS} = 1.20 倍）。 */
    public static double quiverSpeedMultiplier() {
        return 1.0D + QUIVER_ARROW_SPEED_BONUS;
    }
}
