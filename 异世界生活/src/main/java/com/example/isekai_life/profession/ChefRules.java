package com.example.isekai_life.profession;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 厨师的成熟度曲线与天赋收益汇总（纯数学，零 MC 依赖）。
 *
 * <p>曲线与 {@link ForgesmithRules} / {@link AlchemistRules} 同形，九级累计经验
 * {@code 0, 120, 320, 640, 1100, 1750, 2600, 3600, 4800}，保证副职业练满成本可比。
 * 天赋收益只做「烹饪参数」：经验、盛宴时长/等级、额外产出、补给箱，不改战斗数值。</p>
 */
public final class ChefRules {

    /** 每一级所需累计经验，下标 = 等级 - 1。 */
    private static final int[] LEVEL_XP = {
            0, 120, 320, 640, 1100, 1750, 2600, 3600, 4800
    };

    /** 单次烹饪的基础经验。 */
    public static final int BASE_COOK_XP = 6;
    /** 每级食材复杂度的额外经验。 */
    public static final int XP_PER_TIER = 3;

    private ChefRules() {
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

    /** 烹饪一份料理的经验；{@code tier} 是食材复杂度（0 起）。 */
    public static int xpForDish(int tier) {
        return BASE_COOK_XP + XP_PER_TIER * Math.max(0, Math.min(tier, 6));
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
            ChefTalent talent = ChefTalent.byId(id);
            if (talent != null) {
                result.add(talent.id());
            }
        }
        return result;
    }

    private static int sum(Collection<String> learned, java.util.function.ToIntFunction<ChefTalent> getter) {
        int total = 0;
        for (String id : normalize(learned)) {
            ChefTalent talent = ChefTalent.byId(id);
            if (talent != null) {
                total += getter.applyAsInt(talent);
            }
        }
        return total;
    }

    private static boolean has(Collection<String> learned, ChefTalent target) {
        return target != null && normalize(learned).contains(target.id());
    }

    /** 烹饪经验倍率：1.0 + Σ百分比/100。 */
    public static double xpMultiplier(Collection<String> learned) {
        return 1.0D + sum(learned, ChefTalent::xpPct) / 100.0D;
    }

    /** 「盛宴」时长倍率：1.0 + Σ百分比/100（慢火熬煮 +50% → 1.5）。 */
    public static double feastDurationMultiplier(Collection<String> learned) {
        return 1.0D + sum(learned, ChefTalent::feastDurationPct) / 100.0D;
    }

    /** 「盛宴」等级加成（丰盛大宴 +1）。 */
    public static int feastLevelBonus(Collection<String> learned) {
        return sum(learned, ChefTalent::feastLevelBonus);
    }

    /** 烹饪额外产出一份的概率（0..1）。 */
    public static double extraYieldChance(Collection<String> learned) {
        return Math.min(1.0D, sum(learned, ChefTalent::extraYieldPct) / 100.0D);
    }

    /** 是否学会行军炊事（解锁行军宴席补给箱配方）。 */
    public static boolean hasFieldCatering(Collection<String> learned) {
        return has(learned, ChefTalent.FIELD_CATERING);
    }

    /** 是否学会丰盛大宴。 */
    public static boolean hasGrandFeast(Collection<String> learned) {
        return has(learned, ChefTalent.GRAND_FEAST);
    }

    /** 是否学会刀工火候（料理附带饱和度）。 */
    public static boolean grantsSaturation(Collection<String> learned) {
        return has(learned, ChefTalent.KNIFE_AND_FIRE);
    }

    /** 耐力恢复提升百分比（慢火熬煮 +25%）。 */
    public static int staminaRecoveryPct(Collection<String> learned) {
        return sum(learned, ChefTalent::staminaRecoveryPct);
    }

    /** 光盘时盛宴扩散半径（格）；未学丰盛大宴返回 0。 */
    public static int partyFeastRadius(Collection<String> learned) {
        return sum(learned, ChefTalent::partyFeastRadius);
    }

    /** 派遣失败时不损耗补给箱的概率（0..1）。 */
    public static double dispatchFailureSaveChance(Collection<String> learned) {
        return Math.min(1.0D, sum(learned, ChefTalent::dispatchFailureSavePct) / 100.0D);
    }
}
