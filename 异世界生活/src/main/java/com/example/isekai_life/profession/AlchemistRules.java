package com.example.isekai_life.profession;

/**
 * 炼药师熟练度曲线（纯数学，零 MC 依赖）。
 *
 * <h2>为什么熟练度不是「炼一瓶 +1」</h2>
 * 加一的曲线会让「刷最简单的单效果药水」成为最优解：一瓶 3 个金胡萝卜就能灌满等级，
 * 而多效果药水那套容量/顺序机制就白设计了。这里让经验随<b>复杂度</b>走：
 * <pre>
 *   每次炼制经验 = 8 + 4 × 药效剂数 + 3 × 增强剂数
 * </pre>
 * 单效果 12 点、双效果 + 红石 31 点、三效果 + 双增强 60 点——复杂度越高升级越快，
 * 但也没有到「一次跳两级」的程度。
 *
 * <h2>为什么等级会反过来影响产量</h2>
 * 这是副职业唯一的正反馈，也是 {@link com.example.isekai_life.brewing.BrewingRules#potionsPerBrew}
 * 读的那个数。Lv3 起一锅 4 瓶、Lv6 起 5 瓶：不改变单瓶强度，只改变「一趟能带多少」，
 * 所以不会让高等炼药师做出别人做不出来的药水，也不会把平衡推翻。
 */
public final class AlchemistRules {

    /**
     * 每一级所需<b>累计</b>经验，下标 = 等级 - 1。
     *
     * <p>长度就是最高等级（9 级）。曲线刻意做成前段平缓：Lv2 只要 120 点（约 10 次单效果炼制），
     * 让玩家在第一次做多效果药水之前就能看到等级动一下。</p>
     */
    private static final int[] LEVEL_XP = {
            0, 120, 320, 640, 1100, 1750, 2600, 3600, 4800
    };

    /** 单次炼制的基础经验。 */
    public static final int BASE_BREW_XP = 8;
    /** 每条药效的额外经验。 */
    public static final int XP_PER_EFFECT = 4;
    /** 每剂增强剂的额外经验。 */
    public static final int XP_PER_ENHANCE = 3;

    private AlchemistRules() {
    }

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

    /** 升到下一级还需要多少经验；已满级返回 0。 */
    public static int xpToNextLevel(int xp) {
        int level = levelForXp(xp);
        if (level >= maxLevel()) {
            return 0;
        }
        return Math.max(0, LEVEL_XP[level] - xp);
    }

    /** 当前等级的经验下限（用于界面上的「120 / 320」进度条文字）。 */
    public static int levelFloorXp(int level) {
        int index = Math.max(0, Math.min(level - 1, LEVEL_XP.length - 1));
        return LEVEL_XP[index];
    }

    /** 当前等级的经验上限；满级返回 {@link #levelFloorXp} 本身（进度条画满）。 */
    public static int levelCeilXp(int level) {
        if (level >= maxLevel()) {
            return LEVEL_XP[LEVEL_XP.length - 1];
        }
        // LEVEL_XP 按下标存「到第 n+1 级所需累计经验」，所以 Lv.N 的上限是 LEVEL_XP[N]。
        // ⚠ 这里曾经写成 LEVEL_XP[level - 1]，结果是上限等于下限、进度条永远是满的。
        return LEVEL_XP[Math.min(level, LEVEL_XP.length - 1)];
    }

    /** 一次炼制给多少经验。 */
    public static int xpForBrew(int effectAgents, int enhanceAgents) {
        int effects = Math.max(0, Math.min(effectAgents, LEVEL_XP.length));
        int enhances = Math.max(0, enhanceAgents);
        return BASE_BREW_XP + XP_PER_EFFECT * effects + XP_PER_ENHANCE * enhances;
    }

    /** 加经验之后的等级（升级判定只走这一个入口，界面与服务端不会算出两个结果）。 */
    public static int levelAfter(int xp, int gain) {
        return levelForXp(Math.max(0, xp) + Math.max(0, gain));
    }
}
