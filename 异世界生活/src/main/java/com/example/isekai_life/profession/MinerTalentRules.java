package com.example.isekai_life.profession;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 矿工的成熟度曲线与天赋收益汇总（纯数学，零 MC 依赖）。
 *
 * <p>九级累计经验曲线与 {@link ForgesmithRules} / {@link AlchemistRules} 同形。
 * 天赋分三条链：地脉勘探（扫描/视距/晶洞）、深岩攻坚（粉尘/爆破/岩甲/深核）、
 * 伴生提纯（伴生/宝石/纯化/商人）。</p>
 */
public final class MinerTalentRules {

    /** 每一级所需累计经验，下标 = 等级 - 1。 */
    private static final int[] LEVEL_XP = {
            0, 120, 320, 640, 1100, 1750, 2600, 3600, 4800
    };

    /** 单次采矿的基础经验。 */
    public static final int BASE_MINE_XP = 4;
    /** 每级矿石 tier 的额外经验。 */
    public static final int XP_PER_TIER = 2;

    private MinerTalentRules() {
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

    /** 采掘一块矿石的经验；{@code tier} 是矿石等级（0 起）。 */
    public static int xpForOre(int tier) {
        return BASE_MINE_XP + XP_PER_TIER * Math.max(0, Math.min(tier, 6));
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
            MinerTalent talent = MinerTalent.byId(id);
            if (talent != null) {
                result.add(talent.id());
            }
        }
        return result;
    }

    private static int sum(Collection<String> learned, java.util.function.ToIntFunction<MinerTalent> getter) {
        int total = 0;
        for (String id : normalize(learned)) {
            MinerTalent talent = MinerTalent.byId(id);
            if (talent != null) {
                total += getter.applyAsInt(talent);
            }
        }
        return total;
    }

    private static boolean has(Collection<String> learned, MinerTalent target) {
        return target != null && normalize(learned).contains(target.id());
    }

    /** 矿脉声呐扫描半径加成（格）。 */
    public static int veinScanRadius(Collection<String> learned) {
        return sum(learned, MinerTalent::scanRadiusBonus);
    }

    /** 挖掘速度加成（%）。 */
    public static int miningSpeedPct(Collection<String> learned) {
        return sum(learned, MinerTalent::miningSpeedPct);
    }

    /** 矿工之眼视距加成（格）。 */
    public static int sightRange(Collection<String> learned) {
        return sum(learned, MinerTalent::sightRangeBonus);
    }

    /** 发现晶洞的概率（0..1）。 */
    public static double geodeChance(Collection<String> learned) {
        return Math.min(1.0D, sum(learned, MinerTalent::geodeChancePct) / 100.0D);
    }

    /** 粉尘抵抗（%）。 */
    public static int dustResistancePct(Collection<String> learned) {
        return Math.min(100, sum(learned, MinerTalent::dustResistancePct));
    }

    /** 爆破效率加成（%）。 */
    public static int blastEfficiencyPct(Collection<String> learned) {
        return Math.min(100, sum(learned, MinerTalent::blastEfficiencyPct));
    }

    /** 岩层减伤（%）。 */
    public static int rockArmorPct(Collection<String> learned) {
        return sum(learned, MinerTalent::rockArmorPct);
    }

    /** 深层采矿产出加成（%）。 */
    public static int coreAdaptationPct(Collection<String> learned) {
        return sum(learned, MinerTalent::coreAdaptationPct);
    }

    /** 发现伴生矿的概率（0..1）。 */
    public static double byproductChance(Collection<String> learned) {
        return Math.min(1.0D, sum(learned, MinerTalent::byproductChancePct) / 100.0D);
    }

    /** 宝石产出加成（%）。 */
    public static int gemAppraisalPct(Collection<String> learned) {
        return sum(learned, MinerTalent::gemAppraisalPct);
    }

    /** 纯化冶炼产出加成（%）。 */
    public static int pureSmeltingPct(Collection<String> learned) {
        return sum(learned, MinerTalent::pureSmeltingPct);
    }

    /** 矿脉商人交易收益加成（%）。 */
    public static int merchantBonusPct(Collection<String> learned) {
        return sum(learned, MinerTalent::merchantBonusPct);
    }

    public static boolean hasVeinSonar(Collection<String> learned) {
        return has(learned, MinerTalent.T1_VEIN_SONAR);
    }

    public static boolean hasWeakpointMastery(Collection<String> learned) {
        return has(learned, MinerTalent.T2_WEAKPOINT_MASTERY);
    }

    public static boolean hasMinerSight(Collection<String> learned) {
        return has(learned, MinerTalent.T3_MINER_SIGHT);
    }

    public static boolean hasGeodeInstinct(Collection<String> learned) {
        return has(learned, MinerTalent.T4_GEODE_INSTINCT);
    }

    public static boolean hasDustLungs(Collection<String> learned) {
        return has(learned, MinerTalent.T1_DUST_LUNGS);
    }

    public static boolean hasDirectionalBlast(Collection<String> learned) {
        return has(learned, MinerTalent.T2_DIRECTIONAL_BLAST);
    }

    public static boolean hasRockArmor(Collection<String> learned) {
        return has(learned, MinerTalent.T3_ROCK_ARMOR);
    }

    public static boolean hasCoreAdaptation(Collection<String> learned) {
        return has(learned, MinerTalent.T4_CORE_ADAPTATION);
    }

    public static boolean hasByproductSense(Collection<String> learned) {
        return has(learned, MinerTalent.T1_BYPRODUCT_SENSE);
    }

    public static boolean hasGemAppraisal(Collection<String> learned) {
        return has(learned, MinerTalent.T2_GEM_APPRAISAL);
    }

    public static boolean hasPureSmelting(Collection<String> learned) {
        return has(learned, MinerTalent.T3_PURE_SMELTING);
    }

    public static boolean hasVeinMerchant(Collection<String> learned) {
        return has(learned, MinerTalent.T4_VEIN_MERCHANT);
    }
}
