package com.example.isekai_life.profession;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 织者的成熟度曲线与天赋收益汇总（纯数学，零 MC 依赖）。
 *
 * <p>九级累计经验曲线与 {@link ForgesmithRules} / {@link AlchemistRules} 同形。
 * 天赋加成按三条分支汇总：精纺省料、魔源自愈、精密扩容。</p>
 */
public final class WeaverRules {

    /** 每一级所需累计经验，下标 = 等级 - 1。 */
    private static final int[] LEVEL_XP = {
            0, 120, 320, 640, 1100, 1750, 2600, 3600, 4800
    };

    /** 单次织造的基础经验。 */
    public static final int BASE_WEAVE_XP = 5;
    /** 每级材料 tier 的额外经验。 */
    public static final int XP_PER_TIER = 2;

    private WeaverRules() {
    }

    // ------------------------------------------------------------------
    // 曲线
    // ------------------------------------------------------------------

    public static int maxLevel() {
        return LEVEL_XP.length;
    }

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

    public static int levelCeilXp(int level) {
        if (level >= maxLevel()) {
            return LEVEL_XP[LEVEL_XP.length - 1];
        }
        return LEVEL_XP[Math.min(level, LEVEL_XP.length - 1)];
    }

    public static int levelAfter(int xp, int gain) {
        return levelForXp(Math.max(0, xp) + Math.max(0, gain));
    }

    /** 织造一件的经验；{@code tier} 是材料等级（0 起）。 */
    public static int xpForWeave(int tier) {
        return BASE_WEAVE_XP + XP_PER_TIER * Math.max(0, Math.min(tier, 6));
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
            WeaverTalent talent = WeaverTalent.byId(id);
            if (talent != null) {
                result.add(talent.id());
            }
        }
        return result;
    }

    private static int sum(Collection<String> learned, java.util.function.ToIntFunction<WeaverTalent> getter) {
        int total = 0;
        for (String id : normalize(learned)) {
            WeaverTalent talent = WeaverTalent.byId(id);
            if (talent != null) {
                total += getter.applyAsInt(talent);
            }
        }
        return total;
    }

    private static boolean has(Collection<String> learned, WeaverTalent target) {
        return target != null && normalize(learned).contains(target.id());
    }

    /** 材料节省概率（0..1），精纺 + 惜料共 35%。 */
    public static double materialSaveChance(Collection<String> learned) {
        return Math.min(1.0D, sum(learned, WeaverTalent::materialSavePct) / 100.0D);
    }

    /** 额外产出概率（0..1），草木亲和 30%。 */
    public static double extraYieldChance(Collection<String> learned) {
        return Math.min(1.0D, sum(learned, WeaverTalent::extraOutputPct) / 100.0D);
    }

    /** 魔力恢复倍率：1.0 + Σ百分比/100。 */
    public static double manaRegenMultiplier(Collection<String> learned) {
        return 1.0D + sum(learned, WeaverTalent::manaRegenPct) / 100.0D;
    }

    /** 魔力恢复加成百分比。 */
    public static int manaRegenPct(Collection<String> learned) {
        return sum(learned, WeaverTalent::manaRegenPct);
    }

    /** 溢出魔源转化效率加成（%）。 */
    public static int overflowConvertPct(Collection<String> learned) {
        return sum(learned, WeaverTalent::overflowConvertPct);
    }

    /** 主动香囊效果加成（%）。 */
    public static int activeSachetBonusPct(Collection<String> learned) {
        return sum(learned, WeaverTalent::activeSachetPct);
    }

    /** 织造容量加成（双线密缝 +2）。 */
    public static int capacityBonus(Collection<String> learned) {
        return sum(learned, WeaverTalent::capacityBonus);
    }

    /** 额外储物格（暗袋 +4）。 */
    public static int extraStorageSlots(Collection<String> learned) {
        return sum(learned, WeaverTalent::extraStorageSlots);
    }

    /** 织梦加成（%）。 */
    public static int dreamweaverBonusPct(Collection<String> learned) {
        return sum(learned, WeaverTalent::dreamweaverPct);
    }

    public static boolean hasFineSpinning(Collection<String> learned) {
        return has(learned, WeaverTalent.A1_FINE_SPINNING);
    }

    public static boolean hasSourceThrift(Collection<String> learned) {
        return has(learned, WeaverTalent.A2_SOURCE_THRIFT);
    }

    public static boolean hasFloraAffinity(Collection<String> learned) {
        return has(learned, WeaverTalent.A3_FLORA_AFFINITY);
    }

    public static boolean hasManaWeft(Collection<String> learned) {
        return has(learned, WeaverTalent.B1_MANA_WEFT);
    }

    public static boolean hasOverflowConduit(Collection<String> learned) {
        return has(learned, WeaverTalent.B2_OVERFLOW_CONDUIT);
    }

    public static boolean hasActiveSachet(Collection<String> learned) {
        return has(learned, WeaverTalent.B3_ACTIVE_SACHET);
    }

    public static boolean hasDoubleStitch(Collection<String> learned) {
        return has(learned, WeaverTalent.C1_DOUBLE_STITCH);
    }

    public static boolean hasHiddenPocket(Collection<String> learned) {
        return has(learned, WeaverTalent.C2_HIDDEN_POCKET);
    }

    public static boolean hasDreamweaver(Collection<String> learned) {
        return has(learned, WeaverTalent.C3_DREAMWEAVER);
    }
}
