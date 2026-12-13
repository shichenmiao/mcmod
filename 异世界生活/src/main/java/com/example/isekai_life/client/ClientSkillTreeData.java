package com.example.isekai_life.client;

import com.example.isekai_life.skill.SkillNode;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 客户端技能树缓存：已学节点 + 技能点 + 已持有的 Boss 印记（P3-2）。
 *
 * <p>和 {@link ClientBerserkerData} 一样，客户端<b>不自己算</b>能不能学——界面按这份缓存把按钮
 * 置灰只是体验，真正的判定在服务端 {@code SkillTreeRules.canLearn}。客户端算一遍的唯一后果
 * 是延迟期间两端口径不一致（比如刚学完还显示「可学」）。</p>
 *
 * <h2>印记为什么也要缓存</h2>
 * 「封印中」这个显示态来自 {@code SkillUnlockRequirement.isUnlocked(node, marks)}，
 * 它需要两份输入：门禁开没开（{@code BossProgressionGate}，客户端在 {@code IsekaiLife} 构造器里
 * 同样被注入，所以两端判得一致）与<b>玩家手里有哪些印记</b>（只有服务端知道）。
 * 所以印记必须随包下发；客户端拿到的集合只用来回答「在这份印记下这个节点解没解锁」，
 * 不做任何写入，也永远不作权威判定。
 */
public final class ClientSkillTreeData {

    private static Set<String> learned = new LinkedHashSet<>();
    private static int points;
    private static Set<String> unlockedBossMarks = new LinkedHashSet<>();

    private ClientSkillTreeData() {
    }

    /** 旧口径的 2 参入口：等价于「没有任何 Boss 印记」。 */
    public static void apply(Collection<String> ids, int newPoints) {
        apply(ids, newPoints, null);
    }

    /** 由 {@code SyncSkillTreePacket} 调用（3 参，含 Boss 印记）。 */
    public static void apply(Collection<String> ids, int newPoints, Collection<String> marks) {
        Set<String> copy = new LinkedHashSet<>();
        if (ids != null) {
            for (String id : ids) {
                // 不认识的 id 直接丢掉：删掉节点后的老存档不该让界面画出幽灵节点
                if (SkillNode.byId(id) != null) {
                    copy.add(id);
                }
            }
        }
        learned = copy;
        points = Math.max(0, newPoints);

        // 印记不做「认识才留」的过滤：它的合法性由服务端 SkillUnlockRequirement 表达，
        // 客户端这里只当一组字符串用。空/null 都落成空集合，避免下游到处判空。
        Set<String> markCopy = new LinkedHashSet<>();
        if (marks != null) {
            for (String mark : marks) {
                if (mark != null && !mark.isEmpty()) {
                    markCopy.add(mark);
                }
            }
        }
        unlockedBossMarks = markCopy;
    }

    /** 断线时清空，防止在主菜单/别的存档里看到上一个存档的技能树。 */
    public static void reset() {
        learned = new LinkedHashSet<>();
        points = 0;
        unlockedBossMarks = new LinkedHashSet<>();
    }

    public static boolean has(SkillNode node) {
        return node != null && learned.contains(node.id());
    }

    public static Set<String> learned() {
        return learned;
    }

    public static int points() {
        return points;
    }

    /**
     * 已持有的 Boss 印记（只读视图）。
     *
     * <p>返回的集合本身是每次下行时整体替换的新对象，调用方读到的不会半路变；但仍然不建议修改
     * 它——改缓存只有一个入口 {@link #apply}。</p>
     */
    public static Set<String> unlockedBossMarks() {
        return unlockedBossMarks;
    }
}
