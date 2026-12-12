package com.example.isekai_life.profession;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 副职业天赋的<b>通用规则</b>：点数、可否学习、遗忘级联、退款。
 *
 * <h2>为什么抽出来</h2>
 * 炼药师与锻造师的点数规则一模一样（累计点数 = 等级 − 1，可用 = 累计 − 已花，
 * 遗忘要级联退点）。加第二个职业时如果复制一份，将来调「每级几点」就得改两处，
 * 迟早分叉。这里只依赖 {@link ProfessionTalent} 接口，加成数值仍然留在各自的枚举里。
 *
 * <h2>为什么点数是推导值</h2>
 * 不存「剩余点数」：一旦存下来，调等级曲线或者发补偿点时就会出现
 * 「点数显示 2、实际花掉 3」这种自相矛盾的状态。存「学了哪些」就够了，其余现算。
 *
 * <p>本类不碰 Minecraft，能挂在 {@code gradlew selfCheck} 上跑。</p>
 */
public final class TalentRules {

    /** 每级给几点天赋点（两个副职业共用）。 */
    public static final int POINTS_PER_LEVEL = 1;

    /** 界面/推送用的四种显示态。与主职业技能树的语义一致。 */
    public enum State {
        /** 已学。 */
        LEARNED,
        /** 可以学。 */
        LEARNABLE,
        /** 前置没学（或被删掉的脏数据）。 */
        LOCKED,
        /** 前置够了，点数不够。 */
        NO_POINTS
    }

    /** 一次判定的结果。{@code reasonKey} 只在不可学时非空。 */
    public record Check(State state, String reasonKey) {
        public boolean learnable() {
            return this.state == State.LEARNABLE;
        }
    }

    private TalentRules() {
    }

    // ------------------------------------------------------------------
    // 点数
    // ------------------------------------------------------------------

    /** 该等级累计获得的天赋点：Lv1 没有，Lv2 起每级 +1。 */
    public static int earnedPoints(int level) {
        return Math.max(0, level - 1) * POINTS_PER_LEVEL;
    }

    /** 已花费的点数。认不出来的 id 不计（脏数据不吞点数，也不白送）。 */
    public static int spent(Collection<? extends ProfessionTalent> catalog, Collection<String> learned) {
        return sumCost(planFor(catalog, learned));
    }

    /** 可用点数 = 累计 − 已花。负数按 0 报。 */
    public static int availablePoints(int level, Collection<? extends ProfessionTalent> catalog,
                                      Collection<String> learned) {
        return Math.max(0, earnedPoints(level) - spent(catalog, learned));
    }

    /** 已学集合里能在该目录中认出来的节点（保持目录顺序）。 */
    public static List<ProfessionTalent> planFor(Collection<? extends ProfessionTalent> catalog,
                                                 Collection<String> learned) {
        List<ProfessionTalent> result = new ArrayList<>();
        if (catalog == null || learned == null) {
            return result;
        }
        Set<String> owned = normalize(learned);
        for (ProfessionTalent talent : catalog) {
            if (owned.contains(talent.id())) {
                result.add(talent);
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 学习判定
    // ------------------------------------------------------------------

    /**
     * 能不能学这个节点。
     *
     * <p>判定顺序：已学 → 前置 → 点数。顺序就是提示语的优先级，玩家看到的第一个原因
     * 必须是最根本的那个（前置没学却说「点数不够」，会让人去攒点然后继续失败）。</p>
     */
    public static Check canLearn(ProfessionTalent talent, int level,
                                 Collection<? extends ProfessionTalent> catalog, Collection<String> learned) {
        if (talent == null) {
            return new Check(State.LOCKED, "isekai.talent.reason.unknown");
        }
        Set<String> owned = normalize(learned);
        if (owned.contains(talent.id())) {
            return new Check(State.LEARNED, "isekai.talent.reason.learned");
        }
        String required = talent.requiredId();
        if (required != null && !required.isEmpty() && !owned.contains(required)) {
            return new Check(State.LOCKED, "isekai.talent.reason.locked");
        }
        if (availablePoints(level, catalog, owned) < talent.cost()) {
            return new Check(State.NO_POINTS, "isekai.talent.reason.no_points");
        }
        return new Check(State.LEARNABLE, null);
    }

    // ------------------------------------------------------------------
    // 遗忘
    // ------------------------------------------------------------------

    /**
     * 遗忘计划：节点本身 + 所有已学的后代。
     *
     * <p>返回值顺序是「先自己、再后代」，界面提示直接数它的长度就是「将遗忘 N 个」。</p>
     */
    public static List<ProfessionTalent> forgetPlan(ProfessionTalent talent,
                                                    Collection<? extends ProfessionTalent> catalog,
                                                    Collection<String> learned) {
        List<ProfessionTalent> plan = new ArrayList<>();
        Set<String> owned = normalize(learned);
        if (talent == null || !owned.contains(talent.id())) {
            return plan;
        }
        plan.add(talent);
        collectDescendants(talent, catalog, owned, plan);
        return plan;
    }

    private static void collectDescendants(ProfessionTalent parent,
                                           Collection<? extends ProfessionTalent> catalog,
                                           Set<String> owned, List<ProfessionTalent> out) {
        if (catalog == null) {
            return;
        }
        for (ProfessionTalent child : catalog) {
            if (parent.id().equals(child.requiredId()) && owned.contains(child.id())
                    && !out.contains(child)) {
                out.add(child);
                collectDescendants(child, catalog, owned, out);
            }
        }
    }

    /** 遗忘计划退还的点数。 */
    public static int refund(List<? extends ProfessionTalent> plan) {
        return sumCost(plan);
    }

    private static int sumCost(Collection<? extends ProfessionTalent> talents) {
        int total = 0;
        if (talents == null) {
            return 0;
        }
        for (ProfessionTalent talent : talents) {
            if (talent != null) {
                total += talent.cost();
            }
        }
        return total;
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private static Set<String> normalize(Collection<String> learned) {
        Set<String> result = new LinkedHashSet<>();
        if (learned == null) {
            return result;
        }
        for (String id : learned) {
            if (id != null && !id.isEmpty()) {
                result.add(id);
            }
        }
        return result;
    }
}
