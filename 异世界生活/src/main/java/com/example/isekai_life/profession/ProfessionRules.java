package com.example.isekai_life.profession;

/**
 * 「按职业取曲线」的唯一分派点。
 *
 * <h2>为什么必须存在</h2>
 * 加锻造师之前，{@link ProfessionData#level} 与 {@code ProfessionHandler.syncNow}
 * 都直接调 {@link AlchemistRules}。那是「只有一个副职业」时的合理偷懒，但第二个职业一进来，
 * 锻造师就会套上炼药师的曲线——而且不会报错，只会出现「显示 Lv.4、实际按 Lv.1 给产出」
 * 这种最难查的分叉。
 *
 * <p>所有对外只暴露「职业 + 输入 → 数值」，不暴露曲线数组本身。挑一条曲线是调用方的意图，
 * 读某个数组不是。</p>
 */
public final class ProfessionRules {

    private ProfessionRules() {
    }

    /** 没有副职业时按 1 级报，避免界面出现「Lv.0」。 */
    public static int maxLevel(Profession profession) {
        return switch (profession) {
            case ALCHEMIST -> AlchemistRules.maxLevel();
            case FORGESMITH, RUNESMITH -> ForgesmithRules.maxLevel();
            case CHEF -> ChefRules.maxLevel();
            case WEAVER -> WeaverRules.maxLevel();
            case MINER -> MinerTalentRules.maxLevel();
            case NONE -> 1;
        };
    }

    public static int levelForXp(Profession profession, int xp) {
        return switch (profession) {
            case ALCHEMIST -> AlchemistRules.levelForXp(xp);
            case FORGESMITH, RUNESMITH -> ForgesmithRules.levelForXp(xp);
            case CHEF -> ChefRules.levelForXp(xp);
            case WEAVER -> WeaverRules.levelForXp(xp);
            case MINER -> MinerTalentRules.levelForXp(xp);
            case NONE -> 1;
        };
    }

    public static int levelFloorXp(Profession profession, int level) {
        return switch (profession) {
            case ALCHEMIST -> AlchemistRules.levelFloorXp(level);
            case FORGESMITH, RUNESMITH -> ForgesmithRules.levelFloorXp(level);
            case CHEF -> ChefRules.levelFloorXp(level);
            case WEAVER -> WeaverRules.levelFloorXp(level);
            case MINER -> MinerTalentRules.levelFloorXp(level);
            case NONE -> 0;
        };
    }

    public static int levelCeilXp(Profession profession, int level) {
        return switch (profession) {
            case ALCHEMIST -> AlchemistRules.levelCeilXp(level);
            case FORGESMITH, RUNESMITH -> ForgesmithRules.levelCeilXp(level);
            case CHEF -> ChefRules.levelCeilXp(level);
            case WEAVER -> WeaverRules.levelCeilXp(level);
            case MINER -> MinerTalentRules.levelCeilXp(level);
            case NONE -> 0;
        };
    }

    public static int xpToNextLevel(Profession profession, int xp) {
        return switch (profession) {
            case ALCHEMIST -> AlchemistRules.xpToNextLevel(xp);
            case FORGESMITH, RUNESMITH -> ForgesmithRules.xpToNextLevel(xp);
            case CHEF -> ChefRules.xpToNextLevel(xp);
            case WEAVER -> WeaverRules.xpToNextLevel(xp);
            case MINER -> MinerTalentRules.xpToNextLevel(xp);
            case NONE -> 0;
        };
    }

    /** 加经验之后的等级。所有升级判定都走这一个入口，界面与服务端不会算出两个结果。 */
    public static int levelAfter(Profession profession, int xp, int gain) {
        return levelForXp(profession, Math.max(0, xp) + Math.max(0, gain));
    }
}
