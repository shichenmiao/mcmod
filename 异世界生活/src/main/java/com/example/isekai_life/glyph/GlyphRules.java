package com.example.isekai_life.glyph;

import com.example.isekai_life.oath.BloodOath;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * 魔符的准入规则：<b>谁能用、为什么不能用</b>。零 MC 依赖，{@code selfCheck} 直接跑。
 *
 * <h2>两层门禁，顺序不能反</h2>
 * <ol>
 *   <li><b>职业</b>：只有刻印了魔法师血誓的人能用本模组的魔符。别人就算通过创造模式拿到
 *       魔符物品，也不该让它生效——魔符是职业内容，不是通用道具；</li>
 *   <li><b>天赋</b>：每个魔符挂在一个技能树节点上（{@link IsekaiGlyph#unlockNodeId()}）。</li>
 * </ol>
 * 先报职业、再报天赋，和 {@code SkillTreeRules} 的「前置 → 互斥 → 点数」同一个思路：
 * 「你得先刻印魔法师」比「你还没学定位魔符」有用得多（后者对非魔法师永远学不到）。
 *
 * <h2>为什么现在只剩这两层</h2>
 * 定位魔符曾经自带一套「待触发」（延迟、存档、生命周期），那些规则原本也在这里。0.8.0 把它
 * 改成「只重定向目标点、不延迟」之后，延迟交给新生魔艺原生的延时魔符，这些规则<b>连同它们的
 * 数据结构一起删掉了</b>——留着就是没人调用的死代码，而「有没有延迟」这件事现在只看法术链里
 * 有没有延时魔符，不再需要一份平行的判定。
 *
 * <p>⚠ 这也意味着：定位魔符<b>不再有任何持久状态</b>。它的全部影响就是「把本 tick 之后的效果
 * 指向某个方块」，改完即弃；跨 tick 的部分由延时魔符自己负责（它会把命中结果锁进
 * {@code DelayedSpellEvent}）。</p>
 */
public final class GlyphRules {

    /** 施放准入结果。{@link #NONE} 表示可以施放。 */
    public enum Failure {
        /** 可以施放。 */
        NONE,
        /** 当前血誓不是魔法师（含「还没刻印任何血誓」）。 */
        WRONG_JOB,
        /** 是魔法师，但没学解锁这个魔符的技能节点。 */
        NOT_UNLOCKED
    }

    private GlyphRules() {
    }

    /**
     * 这名玩家现在能不能施放这个魔符。
     *
     * @param oath    当前血誓；{@code null} 视为「没有职业」
     * @param learned 已学技能节点 id；{@code null} 视为空
     * @param glyph   要施放的魔符；{@code null} 视为不可用
     */
    public static Failure canCast(BloodOath oath, Set<String> learned, IsekaiGlyph glyph) {
        if (glyph == null) {
            return Failure.NOT_UNLOCKED;
        }
        if (oath != BloodOath.MAGICIAN) {
            return Failure.WRONG_JOB;
        }
        return knows(learned, glyph) ? Failure.NONE : Failure.NOT_UNLOCKED;
    }

    /** 是否学过解锁这个魔符的节点（不看职业）。 */
    public static boolean knows(Set<String> learned, IsekaiGlyph glyph) {
        return glyph != null && learned != null && learned.contains(glyph.unlockNodeId());
    }

    /**
     * 当前已解锁的魔符集合。返回 {@link EnumSet}（枚举顺序），没职业时返回空集而不是 {@code null}。
     */
    public static Set<IsekaiGlyph> unlockedGlyphs(BloodOath oath, Set<String> learned) {
        if (oath != BloodOath.MAGICIAN || learned == null || learned.isEmpty()) {
            return Collections.emptySet();
        }
        Set<IsekaiGlyph> result = EnumSet.noneOf(IsekaiGlyph.class);
        for (IsekaiGlyph glyph : IsekaiGlyph.values()) {
            if (learned.contains(glyph.unlockNodeId())) {
                result.add(glyph);
            }
        }
        return result;
    }

    /** 这名玩家是不是魔法师（含「职业已选但没有天赋」）。 */
    public static boolean isMagician(BloodOath oath) {
        return oath == BloodOath.MAGICIAN;
    }
}
