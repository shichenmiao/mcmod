package com.example.isekai_life.profession;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 锻造师的成熟度曲线与收益汇总（纯数学，零 MC 依赖）。
 *
 * <h2>红线：不产生任何战斗数值</h2>
 * 整合包里 EF 与匠魂武器的联动已经很密（{@code epicfighttinkercompat}），副职业再往上加
 * 攻击力会直接顶掉血誓技能树的价值。所以本类的产出只有两类：
 * <ul>
 *   <li><b>产能</b>（{@code fuelSavingPct} / {@code fluidPct} / {@code coolingPct}）——
 *       让同样的矿出更多件、让同样的燃料烧更久；</li>
 *   <li><b>维护</b>（{@code markDurabilityPct} / {@code markMiningPct} / {@code markSaveChance}）——
 *       让一件工具活更久、挖得更快。</li>
 * </ul>
 * 两者都不改 {@code ATTACK_DAMAGE} / {@code ATTACK_SPEED}，也不给额外强化槽。
 *
 * <h2>为什么经验按复杂度而不是按次数</h2>
 * 与炼药师同一个理由：按次数计会让「刷最便宜的铸件」成为最优解。
 * 铸造一次 {@code 4 + 2 × tier}，低阶材料练级慢、高阶材料练级快，玩家自然会去攀材料等级。
 *
 * <h2>为什么曲线与炼药师一模一样</h2>
 * 两个副职业的「练满成本」必须可比，玩家换职业时的体感才一致。数值上刻意共用同一组
 * 累计经验；将来要单独调时改这个数组即可，不影响炼药师。
 */
public final class ForgesmithRules {

    /**
     * 每一级所需<b>累计</b>经验，下标 = 等级 - 1。长度就是最高等级（9 级）。
     *
     * <p>与 {@link AlchemistRules#levelFloorXp} 的曲线对齐：Lv2 只要 120 点，
     * 大约 10 次低阶铸造。</p>
     */
    private static final int[] LEVEL_XP = {
            0, 120, 320, 640, 1100, 1750, 2600, 3600, 4800
    };

    /** 单次铸造的基础经验。 */
    public static final int BASE_CAST_XP = 4;
    /** 每级材料 tier 的额外经验。 */
    public static final int XP_PER_TIER = 2;

    /** 打一次淬火印记消耗的材料锭数量（不消耗熟练度）。 */
    public static final int MARK_COST_INGOTS = 2;

    /** 燃料节省的硬上限：防止天赋与等级叠加出「免燃料」。 */
    public static final int FUEL_SAVING_CAP = 35;
    /** 冷却缩减的硬上限：再高会让铸造台一 tick 出货。 */
    public static final int COOLING_CAP = 50;

    private ForgesmithRules() {
    }

    // ------------------------------------------------------------------
    // 曲线
    // ------------------------------------------------------------------

    public static int maxLevel() {
        return LEVEL_XP.length;
    }

    /** 累计经验 → 等级（1..{@link #maxLevel()}）。负数按 1 级处理。 */
    public static int levelForXp(int xp) {
        int level = 1;
        for (int i = 0; i < LEVEL_XP.length; i++) {
            if (xp >= LEVEL_XP[i]) {
                level = i + 1;
            } else {
                break;
            }
        }
        return level;
    }

    public static int xpToNextLevel(int xp) {
        int level = levelForXp(xp);
        if (level >= maxLevel()) {
            return 0;
        }
        return Math.max(0, LEVEL_XP[level] - xp);
    }

    public static int levelFloorXp(int level) {
        int index = Math.max(0, Math.min(level - 1, LEVEL_XP.length - 1));
        return LEVEL_XP[index];
    }

    /** 当前等级的经验上限；满级返回自身（进度条画满）。 */
    public static int levelCeilXp(int level) {
        if (level >= maxLevel()) {
            return LEVEL_XP[LEVEL_XP.length - 1];
        }
        return LEVEL_XP[Math.min(level, LEVEL_XP.length - 1)];
    }

    public static int levelAfter(int xp, int gain) {
        return levelForXp(Math.max(0, xp) + Math.max(0, gain));
    }

    // ------------------------------------------------------------------
    // 经验
    // ------------------------------------------------------------------

    /** 铸造一件的经验。{@code tier} 是材料的匠魂等级（0 起）。 */
    public static int xpForCast(int tier) {
        return BASE_CAST_XP + XP_PER_TIER * Math.max(0, Math.min(tier, 6));
    }

    /** 组装一件工具。{@code parts} 是部件数（通常 2~4）。 */
    public static int xpForAssembly(int parts) {
        return 10 + 4 * Math.max(0, Math.min(parts, 8));
    }

    /** 在工具上应用一个强化。{@code level} 是强化等级。 */
    public static int xpForModifier(int level) {
        return 8 + 4 * Math.max(1, level);
    }

    /** 修理一次工具。 */
    public static int xpForRepair() {
        return 3;
    }

    // ------------------------------------------------------------------
    // 等级基础收益
    // ------------------------------------------------------------------

    /** 燃料节省（%）：Lv3 起 10，Lv9 起 20。 */
    public static int baseFuelSavingPct(int level) {
        if (level >= 9) {
            return 20;
        }
        return level >= 3 ? 10 : 0;
    }

    /** 铸造冷却缩减（%）：Lv3 起 10，Lv6 起 20。 */
    public static int baseCoolingPct(int level) {
        if (level >= 6) {
            return 20;
        }
        return level >= 3 ? 10 : 0;
    }

    /** 熔炼出液量加成（%）：Lv6 起 10，Lv9 起 15。 */
    public static int baseFluidPct(int level) {
        if (level >= 9) {
            return 15;
        }
        return level >= 6 ? 10 : 0;
    }

    /**
     * 淬火印记的等级上限。
     *
     * <p>Lv1–2 → 1、Lv3–5 → 2、Lv6–8 → 3、Lv9 → 4。升级后要回炉重打一次，
     * 这是「练级有实感」的回路：印记强度不是白给的，它跟着职业等级长。</p>
     */
    public static int markLevelCap(int level) {
        if (level >= 9) {
            return 4;
        }
        if (level >= 6) {
            return 3;
        }
        return level >= 3 ? 2 : 1;
    }

    // ------------------------------------------------------------------
    // 天赋汇总
    // ------------------------------------------------------------------

    private static Set<String> normalize(Collection<String> learned) {
        Set<String> result = new LinkedHashSet<>();
        if (learned == null) {
            return result;
        }
        for (String id : learned) {
            if (ForgesmithTalent.byId(id) != null) {
                result.add(id);
            }
        }
        return result;
    }

    private static int sum(Collection<String> learned, java.util.function.ToIntFunction<ForgesmithTalent> getter) {
        int total = 0;
        for (String id : normalize(learned)) {
            ForgesmithTalent talent = ForgesmithTalent.byId(id);
            if (talent != null) {
                total += getter.applyAsInt(talent);
            }
        }
        return total;
    }

    /** 燃料节省合计（等级 + 天赋），封顶 {@link #FUEL_SAVING_CAP}。 */
    public static int fuelSavingPct(int level, Collection<String> learned) {
        return Math.min(FUEL_SAVING_CAP, baseFuelSavingPct(level) + sum(learned, ForgesmithTalent::fuelPct));
    }

    /** 冷却缩减合计（等级 + 学徒之手），封顶 {@link #COOLING_CAP}。 */
    public static int coolingPct(int level, Collection<String> learned) {
        return Math.min(COOLING_CAP, baseCoolingPct(level) + sum(learned, ForgesmithTalent::castSpeedPct));
    }

    /** 出液量加成（只来自等级，天赋不叠）。 */
    public static int fluidPct(int level, Collection<String> learned) {
        return baseFluidPct(level);
    }

    /** 铸造经验倍率：1.0 + Σ百分比/100。 */
    public static double xpMultiplier(Collection<String> learned) {
        return 1.0D + sum(learned, ForgesmithTalent::xpPct) / 100.0D;
    }

    /** 铸模不消耗概率（0..1）。 */
    public static double patternSaveChance(Collection<String> learned) {
        return Math.min(1.0D, sum(learned, ForgesmithTalent::patternSavePct) / 100.0D);
    }

    /** 额外产出一件的概率（0..1）。 */
    public static double extraCastChance(Collection<String> learned) {
        return Math.min(1.0D, sum(learned, ForgesmithTalent::extraCastPct) / 100.0D);
    }

    // ------------------------------------------------------------------
    // 淬火印记（强度侧）
    // ------------------------------------------------------------------

    /** 印记给的耐久上限加成（%）：每级 +2。 */
    public static int markDurabilityPct(int markLevel) {
        return 2 * Math.max(0, markLevel);
    }

    /** 印记给的挖掘速度加成（%）：每级 +2。 */
    public static int markMiningPct(int markLevel) {
        return 2 * Math.max(0, markLevel);
    }

    /** 印记给的「损坏时保留 1 点耐久」概率：每级 +5%。 */
    public static double markSaveChance(int markLevel) {
        return Math.min(1.0D, 0.05D * Math.max(0, markLevel));
    }
}
