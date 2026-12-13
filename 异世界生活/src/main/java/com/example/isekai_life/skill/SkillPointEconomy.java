package com.example.isekai_life.skill;

/**
 * 技能点的获取上限规则——<b>纯逻辑，零 Minecraft 依赖</b>。
 *
 * <h2>两条互相独立的获取渠道</h2>
 * <ol>
 *   <li><b>等级里程碑</b>：玩家原版经验等级到达 15 / 30 / 45 时各自动发 1 点，
 *       最多 {@value #DEFAULT_MAX_MILESTONE_POINTS} 点（三个里程碑、每个 1 点）；</li>
 *   <li><b>技能点卷轴</b>：消耗物品换点，最多 {@value #DEFAULT_MAX_SCROLL_POINTS} 次。
 *       创造模式不计次（否则服主现场测试会把额度耗光）。</li>
 * </ol>
 *
 * <h2>为什么必须封顶</h2>
 * 技能树是「3 点起手、一条分支刚好花完」的预算模型（见 {@code SkillTreeRules}）。
 * 若不封顶：等级可以通过刷经验无限推、卷轴可以通过刷怪无限掉，最终「点数」这个资源会失去
 * 约束力，玩家把 12 个流派全部点满——那等于取消了流派取舍。
 *
 * <p>两条渠道分开计数（{@code milestoneGranted} / {@code scrollUsed} 两个 NBT 键）：
 * 合成一个计数器会让「我刷了 100 级所以没得拿卷轴了」这种无意义的联动出现。</p>
 *
 * <h2>为什么返回「增量」而不是「应该有多少」</h2>
 * 玩家可能通过 {@code /xp} 一次跳多级，也可能在离线/重登后重新计算。返回增量后，
 * 调用方只需要「把返回值加进点数」，天然幂等：重复调用时增量是 0，不会重复发点。
 */
public final class SkillPointEconomy {

    /** 发技能点的等级里程碑。数组顺序即发放顺序，允许间隔出现。 */
    public static final int[] MILESTONE_LEVELS = {15, 30, 45};

    /** 里程碑最多发多少点。默认 3 = 三个里程碑各 1 点。 */
    public static final int DEFAULT_MAX_MILESTONE_POINTS = 3;

    /** 卷轴最多用多少次。默认 3。 */
    public static final int DEFAULT_MAX_SCROLL_POINTS = 3;

    private SkillPointEconomy() {
    }

    /**
     * 这次应该补发多少里程碑技能点。
     *
     * <p>算法：数出玩家已到达几个里程碑，把「已到达数」限制在 {@code maxMilestonePoints} 以内，
     * 再减去已经发过的数量。结果不会是负数——已超发的部分不回收（回收会让玩家已有的点数
     * 被系统倒扣，那是最容易激起投诉的一类改动）。</p>
     *
     * @param playerXpLevel      玩家当前原版经验等级
     * @param alreadyGranted     已经通过里程碑发放过的点数（存在 {@code isekai:milestone_granted}）
     * @param maxMilestonePoints 上限（配置项 {@code MAX_MILESTONE_POINTS}，默认 3）
     * @return 本次应补发的点数（{@code >= 0}）
     */
    public static int milestoneGain(int playerXpLevel, int alreadyGranted, int maxMilestonePoints) {
        int reached = 0;
        for (int milestone : MILESTONE_LEVELS) {
            if (playerXpLevel >= milestone) {
                reached++;
            }
        }
        int allowed = Math.max(0, maxMilestonePoints);
        int granted = Math.max(0, alreadyGranted);
        int target = Math.min(reached, allowed);
        return Math.max(0, target - granted);
    }

    /**
     * 这张卷轴能不能用。
     *
     * <p>创造模式<b>总是</b>允许：服主需要现场发点验证技能树，不该被上限卡住。
     * 非创造模式按次数上限判定。</p>
     *
     * @param alreadyUsed     已经用过多少次（存在 {@code isekai:scroll_used}）
     * @param maxScrollPoints 上限（配置项 {@code MAX_SCROLL_POINTS}，默认 3；0 = 完全禁用卷轴）
     * @param creative        是否创造模式
     * @return {@code true} = 可以用
     */
    public static boolean canUseScroll(int alreadyUsed, int maxScrollPoints, boolean creative) {
        if (creative) {
            return true;
        }
        return Math.max(0, alreadyUsed) < Math.max(0, maxScrollPoints);
    }
}
