package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.util.Set;

/**
 * 技能树的规则层：<b>能不能学</b>，以及为什么不能。零 MC 依赖，{@code selfCheck} 直接跑。
 *
 * <h2>点数与互斥（本模组的最小可用方案）</h2>
 * <ul>
 *   <li>新玩家起始 <b>{@value #DEFAULT_TREE_POINTS} 点</b>技能点（配置项 {@code startingTreePoints}）；</li>
 *   <li>每个节点 <b>1 点</b>；互斥后一条完整分支最多 3 点（根 + 分支 + 终端），正好花完；</li>
 *   <li>只有「已学根节点」才解锁它下面的两个分支，两个分支<b>同属互斥组</b> {@code berserker_path}，
 *       学了一个之后另一个永久不可学（想换只能控制台洗点，1.0 不做洗点）；</li>
 *   <li>每个终端节点再要求它那条分支已经学过。</li>
 * </ul>
 *
 * <h2>为什么判定顺序是「前置 → 互斥 → 点数」</h2>
 * 同一个节点可能同时踩两三条限制。先报最根本的那条，玩家才知道下一步该做什么：
 * 「先学铁皮」比「点数不足」有用；而「点数不足」永远放最后——它是唯一一条靠升级能自己消失的。
 */
public final class SkillTreeRules {

    /** 新玩家起始技能点。默认 3：一条完整分支（根 + 分支 + 终端）刚好花完。 */
    public static final int DEFAULT_TREE_POINTS = 3;

    /** 判定结果。{@link #NONE} 表示可以学。 */
    public enum Failure {
        /** 可以学。 */
        NONE,
        /** 这个节点不属于该职业的树，或该职业的技能树还没开放（筹备中）。 */
        WRONG_JOB,
        /** 已经学过了。 */
        ALREADY_LEARNED,
        /** 前置没学。 */
        MISSING_PREREQUISITE,
        /** 同组的另一个分支已经学过。 */
        EXCLUSIVE_CONFLICT,
        /** 点数不够。 */
        NOT_ENOUGH_POINTS,
        /**
         * 终极技能缺 Boss 印记 / 职业秘典（P3-2 门禁）。
         *
         * <p>只在 {@code BossProgressionGate} 生效（配置打开或检测到 Boss 模组）时出现；
         * 裸存档里永远不会看到它——否则单装本模组会把 16 个终极技能全锁死，那是 bug 不是难度。</p>
         */
        BOSS_GATE_LOCKED
    }

    /**
     * 界面状态：把 7 种失败原因归并成 5 类视觉。
     *
     * <p><b>互斥与「缺前置」在界面上完全同态</b>：两者都落到 {@link #LOCKED}，用同一种灰框、
     * 同一句「未解锁」，不再用红框 + 「已选另一分支」单独区分。原因写在详情区的说明行里，
     * 不靠颜色区分——玩家在混战里分不清红框和暗红框的区别。</p>
     *
     * <p>{@link #SEALED} 与 {@link #LOCKED} 分开：缺前置是「去点前面的节点」，缺 Boss 印记是
     * 「去打 Boss 或找秘典」——两件事的下一步动作完全不同，混成一个显示态会让玩家在树里找一圈
     * 也没发现真正缺的是副本进度。</p>
     */
    public enum DisplayState {
        /** 已学。 */
        LEARNED,
        /** 可学。 */
        LEARNABLE,
        /** 未解锁：缺前置 / 互斥冲突 / 职业未开放，三者同态。 */
        LOCKED,
        /** 点数不足。 */
        NO_POINTS,
        /** 封印中：终极技能缺 Boss 印记 / 秘典（门禁生效时才会出现）。 */
        SEALED
    }

    /**
     * 一次判定的结果。
     *
     * @param failure 失败原因（{@link Failure#NONE} = 成功）
     * @param other   相关的另一个节点：前置没学时是那个前置，互斥冲突时是已学的那个分支
     */
    public record Check(Failure failure, SkillNode other) {

        public boolean ok() {
            return this.failure == Failure.NONE;
        }

        static Check pass() {
            return new Check(Failure.NONE, null);
        }

        static Check fail(Failure failure) {
            return new Check(failure, null);
        }

        static Check fail(Failure failure, SkillNode other) {
            return new Check(failure, other);
        }
    }

    /**
     * 界面该画成什么样。{@code learned} 优先——已学的节点不管规则怎么说都算已学。
     */
    public static DisplayState displayState(Check check, boolean learned) {
        if (learned) {
            return DisplayState.LEARNED;
        }
        if (check == null) {
            return DisplayState.LOCKED;
        }
        return switch (check.failure()) {
            case NONE -> DisplayState.LEARNABLE;
            case NOT_ENOUGH_POINTS -> DisplayState.NO_POINTS;
            // Boss 门禁独立一档：下一步动作与「缺前置」不同（打 Boss / 找秘典）
            case BOSS_GATE_LOCKED -> DisplayState.SEALED;
            // 互斥与「缺前置」同态：都画成未解锁
            case MISSING_PREREQUISITE, EXCLUSIVE_CONFLICT, WRONG_JOB -> DisplayState.LOCKED;
            case ALREADY_LEARNED -> DisplayState.LEARNED;
        };
    }

    private SkillTreeRules() {
    }

    /**
     * 判定一个节点现在能不能学（旧口径：不带 Boss 印记）。
     *
     * <p>直接委托 5 参版本并传 {@code null}（视为「一个印记都没有」）。门禁关闭时
     * {@code SkillUnlockRequirement.isUnlocked} 恒为 {@code true}，所以既有调用点与
     * 全部 selfCheck 的行为一字不变；只有整合包把门禁打开时，这里才会对终极节点报
     * {@link Failure#BOSS_GATE_LOCKED}——那时维护者本来就必须改用 5 参入口。</p>
     *
     * @param node    要学的节点
     * @param oath    玩家当前血誓
     * @param learned 已学节点 id
     * @param points  当前技能点
     */
    public static Check canLearn(SkillNode node, BloodOath oath, Set<String> learned, int points) {
        return canLearn(node, oath, learned, points, null);
    }

    /**
     * 判定一个节点现在能不能学（P3-2：带 Boss 印记 / 秘典门禁）。
     *
     * <p>判定顺序：职业 → 已学 → 前置 → 互斥 → <b>Boss 门禁</b> → 点数。</p>
     *
     * <p>门禁放在点数<b>之前</b>：缺印记是「去打 Boss / 找秘典」这类根本障碍，缺点数只是等升级。
     * 两者同时不满足时报前者，玩家才知道下一步该做什么（与类注释里「先报最根本的那条」一致）。</p>
     *
     * @param unlockedBossMarks 玩家已持有的印记 / 秘典 id；{@code null} 视为空集合。
     *                          门禁没生效时这个参数被完全忽略。
     */
    public static Check canLearn(SkillNode node, BloodOath oath, Set<String> learned, int points,
                                 Set<String> unlockedBossMarks) {
        if (node == null) {
            return Check.fail(Failure.WRONG_JOB);
        }
        // 筹备中的职业没有节点，但这里仍然挡一道：万一以后有人加了节点却忘了开放职业
        if (!oath.isAvailable() || node.job() != oath) {
            return Check.fail(Failure.WRONG_JOB);
        }
        if (learned != null && learned.contains(node.id())) {
            return Check.fail(Failure.ALREADY_LEARNED);
        }
        SkillNode required = node.required();
        SkillNode alternate = node.alternateRequired();
        // 「二选一」前置（极限切割：死兆 或 灾兆群袭）。两者互斥，玩家只会学到其中一个，
        // 所以判定必须是「任一已学」，不能只认 requiredId。
        if (required != null) {
            boolean requiredLearned = learned != null && learned.contains(required.id());
            boolean alternateLearned = alternate != null && learned != null && learned.contains(alternate.id());
            if (!requiredLearned && !alternateLearned) {
                return Check.fail(Failure.MISSING_PREREQUISITE, required);
            }
        }
        SkillNode conflict = exclusiveConflict(node, learned);
        if (conflict != null) {
            return Check.fail(Failure.EXCLUSIVE_CONFLICT, conflict);
        }
        // Boss 进度门禁（P3-2）：只在 BossProgressionGate 生效时才会拦；裸存档恒放行。
        // 判定逻辑（哪 16 个节点、各要哪枚印记）全部在 SkillUnlockRequirement 里，
        // 这里不复制条件——那份表是 BossProgressionChecks 逐条钉住的唯一来源。
        if (!SkillUnlockRequirement.isUnlocked(node, unlockedBossMarks)) {
            return Check.fail(Failure.BOSS_GATE_LOCKED);
        }
        if (points < node.cost()) {
            return Check.fail(Failure.NOT_ENOUGH_POINTS);
        }
        return Check.pass();
    }

    /** 同组里已经学过的那个节点；没有互斥冲突时返回 {@code null}。 */
    public static SkillNode exclusiveConflict(SkillNode node, Set<String> learned) {
        if (node == null || node.exclusiveGroup() == null || learned == null || learned.isEmpty()) {
            return null;
        }
        for (String id : learned) {
            SkillNode other = SkillNode.byId(id);
            if (other != null && other != node && node.exclusiveGroup().equals(other.exclusiveGroup())) {
                return other;
            }
        }
        return null;
    }

    /** 学到某个节点之前必须先学的全部节点（只算直接前置，够界面显示一句「需要先学 X」）。 */
    public static SkillNode prerequisiteOf(SkillNode node) {
        return node == null ? null : node.required();
    }

    // ------------------------------------------------------------------
    // 遗忘（含级联）
    // ------------------------------------------------------------------

    /**
     * 一次遗忘的计划。
     *
     * @param nodes  要移除的节点（按前置顺序，第一个是玩家点的那个）
     * @param refund 退还的技能点总数
     */
    public record ForgetPlan(java.util.List<SkillNode> nodes, int refund) {

        public boolean isEmpty() {
            return this.nodes.isEmpty();
        }
    }

    /**
     * 计算遗忘计划：该节点 + <b>沿前置连线递归</b>的全部下游（子、孙……），只收已学的。
     *
     * <p>级联只沿 {@code requiredId} 走：忘记「无惧痛苦」会连带忘记它下面学过的分支与终端，
     * 但不会误伤同互斥组的兄弟（互斥组本来就不可能同时学），也不会误伤没有任何连线关系的节点
     * （比如并列根「血魔之怒」）。</p>
     */
    public static ForgetPlan forgetPlan(SkillNode node, Set<String> learned) {
        java.util.List<SkillNode> plan = new java.util.ArrayList<>();
        if (node != null && learned != null && learned.contains(node.id())) {
            collectLearned(node, learned, plan);
        }
        int refund = 0;
        for (SkillNode n : plan) {
            refund += n.cost();
        }
        return new ForgetPlan(plan, refund);
    }

    private static void collectLearned(SkillNode node, Set<String> learned, java.util.List<SkillNode> plan) {
        if (plan.contains(node) || !learned.contains(node.id())) {
            return;
        }
        plan.add(node);
        for (SkillNode child : childrenOf(node)) {
            collectLearned(child, learned, plan);
        }
    }

    /** 某个节点的全部下游（不管学没学），按前置顺序展开；用于文档与断言。 */
    public static java.util.List<SkillNode> descendants(SkillNode node) {
        java.util.List<SkillNode> out = new java.util.ArrayList<>();
        if (node != null) {
            collectAll(node, out);
        }
        return out;
    }

    /**
     * 递归收集全部下游。
     *
     * <p>⚠ 去重必须用 {@link java.util.List#contains} 显式判断：{@code List.add} 的返回值<b>恒为 true</b>
     * （{@code Collection.add} 的布尔返回值是「集合是否因此改变」，{@code ArrayList} 永远返回 true）。
     * 写成 {@code if (out.add(child))} 会把「去重」误当成「判断新元素」，菱形前置图
     * （痛苦壁垒同时挂在痛觉盛宴与二次呼吸下、暴食之血同时挂在浴血狂骨与爆血下）就会被重复收集，
     * 而重入的子树会再展开一次它的下游。</p>
     */
    private static void collectAll(SkillNode node, java.util.List<SkillNode> out) {
        for (SkillNode child : childrenOf(node)) {
            if (!out.contains(child)) {
                out.add(child);
                collectAll(child, out);
            }
        }
    }

    /** 以 {@code parent} 为直接前置的节点（同职业内；含「二选一」前置里的备选那一条）。 */
    public static java.util.List<SkillNode> childrenOf(SkillNode parent) {
        java.util.List<SkillNode> list = new java.util.ArrayList<>();
        if (parent == null) {
            return list;
        }
        for (SkillNode node : SkillNode.values()) {
            if (node.job() != parent.job()) {
                continue;
            }
            boolean direct = parent.id().equals(node.requiredId());
            boolean alternate = parent.id().equals(node.alternateRequired() == null
                    ? null : node.alternateRequired().id());
            if (direct || alternate) {
                list.add(node);
            }
        }
        return list;
    }

    /**
     * 把「已学节点」按互斥关系过滤成「当前仍然有效」的集合。
     *
     * <p>正常流程下不会出现同组两个都学过（判定会拦）。但存档被手改、或者以后有人调整互斥组时
     * 可能出现——效果计算必须对这种情况有确定行为：<b>先学的那个留下</b>，按枚举顺序稳定取舍。</p>
     */
    public static Set<String> normalise(Set<String> learned) {
        java.util.Set<String> result = new java.util.LinkedHashSet<>();
        java.util.Set<String> takenGroups = new java.util.HashSet<>();
        for (SkillNode node : SkillNode.values()) {
            if (learned == null || !learned.contains(node.id())) {
                continue;
            }
            if (node.exclusiveGroup() != null && takenGroups.contains(node.exclusiveGroup())) {
                continue;
            }
            result.add(node.id());
            if (node.exclusiveGroup() != null) {
                takenGroups.add(node.exclusiveGroup());
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 三根技能树的上限校验
    // ------------------------------------------------------------------

    /**
     * 一个职业最多允许的根节点数：<b>最多 2 个互斥流派根 + 1 个通用根</b>。
     *
     * <p>为什么是「3」而不是「1」：从本版开始一个职业不再是单根树。狂战士有两条平行流派
     * （承伤 / 血魔）、游侠与牧师各有两个互斥流派，剑士 / 刺客 / 魔法师则是「一个流派根」。
     * 再加一个不属于任何互斥组的「通用根」（例如护甲换血、魔符铭刻）就是 3 个上限。
     * 超过 3 个意味着界面上会出现第四棵并排的起点——那是设计事故，不是自由度。</p>
     */
    public static final int MAX_ROOTS_PER_JOB = 3;

    /**
     * 某个职业的<b>全部根节点</b>（{@code requiredId == null}），按枚举顺序。
     *
     * <p>和 {@code SkillNode.root(job)} 的区别：那个只返回第一个根，是「单根树」时代的遗留口径；
     * 这个返回全部并列根，供三根校验与界面/文档使用。{@code job} 为 {@code null} 或该职业没有节点时
     * 返回空表（不返回 {@code null}，调用方不用判空）。</p>
     */
    public static java.util.List<SkillNode> rootsOf(BloodOath job) {
        java.util.List<SkillNode> roots = new java.util.ArrayList<>();
        if (job == null) {
            return roots;
        }
        for (SkillNode node : SkillNode.values()) {
            if (node.job() == job && node.requiredId() == null) {
                roots.add(node);
            }
        }
        return roots;
    }

    /**
     * 该职业的根节点配置是否合法：根数不超过 {@link #MAX_ROOTS_PER_JOB}，
     * 且<b>不属于任何互斥组的「通用根」最多 1 个</b>。
     *
     * <p>为什么通用根要额外限 1：互斥根之间靠 {@code exclusiveGroup} 二选一，玩家天然只能点一条；
     * 而通用根没有互斥组约束，两个通用根就是「两条都能点满的平行主线」——点数预算会被直接翻倍，
     * 这与「3 点起手、一条分支刚好花完」的既有经济模型冲突。所以通用根只允许一个。</p>
     *
     * <p>筹备中（没有节点）的职业返回 {@code true}：空树不算违规，它只是还没长出来。</p>
     */
    public static boolean hasValidRoots(BloodOath job) {
        java.util.List<SkillNode> roots = rootsOf(job);
        if (roots.size() > MAX_ROOTS_PER_JOB) {
            return false;
        }
        int genericRoots = 0;
        for (SkillNode root : roots) {
            if (root.exclusiveGroup() == null) {
                genericRoots++;
            }
        }
        return genericRoots <= 1;
    }
}
