package com.example.isekai_life.client;

import com.example.isekai_life.skill.SkillNode;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 客户端技能树缓存：已学节点 + 技能点。
 *
 * <p>和 {@link ClientBerserkerData} 一样，客户端<b>不自己算</b>能不能学——界面按这份缓存把按钮
 * 置灰只是体验，真正的判定在服务端 {@code SkillTreeRules.canLearn}。客户端算一遍的唯一后果
 * 是延迟期间两端口径不一致（比如刚学完还显示「可学」）。</p>
 */
public final class ClientSkillTreeData {

    private static Set<String> learned = new LinkedHashSet<>();
    private static int points;

    private ClientSkillTreeData() {
    }

    /** 由 {@code SyncSkillTreePacket} 调用。 */
    public static void apply(Collection<String> ids, int newPoints) {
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
    }

    /** 断线时清空，防止在主菜单/别的存档里看到上一个存档的技能树。 */
    public static void reset() {
        learned = new LinkedHashSet<>();
        points = 0;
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
}
