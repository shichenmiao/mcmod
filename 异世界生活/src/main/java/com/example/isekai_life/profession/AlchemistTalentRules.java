package com.example.isekai_life.profession;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 炼药师天赋的<b>纯规则</b>：点数、可否学习、遗忘级联、加成汇总。
 *
 * <h2>为什么点数是推导值</h2>
 * 「这级有多少点」只由等级与已学节点决定：<b>累计点数 = 等级 - 1</b>，可用 = 累计 - 已花费。
 * 不存「剩余点数」这个字段——一旦存下来，调等级曲线或者发补偿点时就会出现
 * 「点数显示 2、实际花掉 3」这种自相矛盾的状态。存「学了哪些」就够了，其余现算。
 *
 * <h2>为什么遗忘要级联</h2>
 * 与主职业技能树同一条纪律：前置没学，后继就不能存在。所以遗忘一个节点时，
 * 它下面所有已学的后继一起退掉，退款按各自的 cost 累加。这样任何时刻的已学集合
 * 都满足「后继 ⇒ 前置」的闭包，验算只需要看这一个条件。
 *
 * 本类不碰 Minecraft（没有 Component / Player），所以能挂在 {@code gradlew selfCheck} 上跑。
 */
public final class AlchemistTalentRules {

    /** 每级给几点天赋点。 */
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

    private AlchemistTalentRules() {
    }

    // ------------------------------------------------------------------
    // 点数
    // ------------------------------------------------------------------

    /** 该等级累计获得的天赋点：Lv1 没有，Lv2 起每级 +1。 */
    public static int earnedPoints(int level) {
        return Math.max(0, level - 1) * POINTS_PER_LEVEL;
    }

    /** 已花费的点数。认不出来的 id 不计（脏数据不吞点数，也不白送）。 */
    public static int spent(Collection<String> learned) {
        int total = 0;
        if (learned == null) {
            return 0;
        }
        for (String id : learned) {
            AlchemistTalent talent = AlchemistTalent.byId(id);
            if (talent != null) {
                total += talent.cost();
            }
        }
        return total;
    }

    /** 可用点数 = 累计 - 已花。负数按 0 报（老档/调曲线后可能出现，不该显示成负的）。 */
    public static int availablePoints(int level, Collection<String> learned) {
        return Math.max(0, earnedPoints(level) - spent(learned));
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
    public static Check canLearn(AlchemistTalent talent, int level, Collection<String> learned) {
        if (talent == null) {
            return new Check(State.LOCKED, "isekai.talent.reason.unknown");
        }
        Set<String> owned = normalize(learned);
        if (owned.contains(talent.id())) {
            return new Check(State.LEARNED, "isekai.talent.reason.learned");
        }
        AlchemistTalent required = talent.required();
        if (required != null && !owned.contains(required.id())) {
            return new Check(State.LOCKED, "isekai.talent.reason.locked");
        }
        if (availablePoints(level, owned) < talent.cost()) {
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
     * <p>返回值顺序是「先自己、再后代」，界面提示直接数它的长度就是「将遗忘 N 个」。
     * 没学过的节点返回空表（调用方据此报「还没学」）。</p>
     */
    public static List<AlchemistTalent> forgetPlan(AlchemistTalent talent, Collection<String> learned) {
        List<AlchemistTalent> plan = new ArrayList<>();
        Set<String> owned = normalize(learned);
        if (talent == null || !owned.contains(talent.id())) {
            return plan;
        }
        plan.add(talent);
        collectDescendants(talent, owned, plan);
        return plan;
    }

    private static void collectDescendants(AlchemistTalent parent, Set<String> owned, List<AlchemistTalent> out) {
        for (AlchemistTalent child : AlchemistTalent.children(parent)) {
            if (owned.contains(child.id()) && !out.contains(child)) {
                out.add(child);
                collectDescendants(child, owned, out);
            }
        }
    }

    /** 遗忘计划退还的点数。 */
    public static int refund(List<AlchemistTalent> plan) {
        int total = 0;
        for (AlchemistTalent talent : plan) {
            total += talent.cost();
        }
        return total;
    }

    // ------------------------------------------------------------------
    // 加成汇总
    // ------------------------------------------------------------------

    public static int capacityBonus(Collection<String> learned) {
        return sum(learned, AlchemistTalent::capacityBonus);
    }

    public static int effectLimitBonus(Collection<String> learned) {
        return sum(learned, AlchemistTalent::effectLimitBonus);
    }

    public static int yieldBonus(Collection<String> learned) {
        return sum(learned, AlchemistTalent::yieldBonus);
    }

    /** 时长倍率：1.0 + Σ百分比/100（两个 20% 节点 = 1.4，而不是 1.2×1.2）。 */
    public static double durationMultiplier(Collection<String> learned) {
        return 1.0D + sum(learned, AlchemistTalent::durationPct) / 100.0D;
    }

    /** 炼制经验倍率：1.0 + Σ百分比/100。 */
    public static double xpMultiplier(Collection<String> learned) {
        return 1.0D + sum(learned, AlchemistTalent::xpPct) / 100.0D;
    }

    private static int sum(Collection<String> learned, java.util.function.ToIntFunction<AlchemistTalent> getter) {
        int total = 0;
        for (AlchemistTalent talent : learnedTalents(learned)) {
            total += getter.applyAsInt(talent);
        }
        return total;
    }

    /** 只保留认得的 id。 */
    private static Set<String> normalize(Collection<String> learned) {
        Set<String> result = new LinkedHashSet<>();
        if (learned == null) {
            return result;
        }
        for (String id : learned) {
            AlchemistTalent talent = AlchemistTalent.byId(id);
            if (talent != null) {
                result.add(talent.id());
            }
        }
        return result;
    }

    private static List<AlchemistTalent> learnedTalents(Collection<String> learned) {
        List<AlchemistTalent> result = new ArrayList<>();
        for (String id : normalize(learned)) {
            AlchemistTalent talent = AlchemistTalent.byId(id);
            if (talent != null) {
                result.add(talent);
            }
        }
        return result;
    }
}
