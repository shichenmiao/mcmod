package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.util.Set;

/**
 * 5 个「无 G 键」槽位 → 动作的唯一分流表——<b>纯逻辑，不引用任何 GLFW / Minecraft 类</b>。
 *
 * <h2>为什么要有这张表</h2>
 * P0-2 之前，按键归属散落在两处：{@code ClientKeys} 里各自绑 {@code KeyMapping}，
 * {@code ClientForgeEvents} 里再用 {@code if (oath == ...)} 一层层判。同一个物理键
 * （侧键4）被刺客与狂战士共用、V 键被暗影斗篷与血之狂宴共用，于是「谁该响」这件事
 * 在客户端被写了三四种写法。这张表把它收敛成<b>一次查表</b>：
 * <ul>
 *   <li>{@code ClientForgeEvents} 只负责「读物理输入 + 查表 + 发包」；</li>
 *   <li>分流规则是可被 {@code selfCheck} 逐条钉住的纯函数；</li>
 *   <li>以后 P1/P2 换键、加职业、加技能，只改这张表，不动事件层。</li>
 * </ul>
 *
 * <h2>五个槽位（对应 5 个物理输入）</h2>
 * <pre>
 * SLOT1_SIDE4        侧键4 单击（按下/松开由事件层做成状态机）
 * SLOT2_SIDE4_LEFT   侧键4 + 左键   （瞬影杀）
 * SLOT3_SIDE4_RIGHT  侧键4 + 右键   （极限切割）
 * SLOT4_SIDE5        侧键5          （死兆）
 * SLOT5_V            V 键           （暗影斗篷 / 血之狂宴）
 * </pre>
 *
 * <h2>剑士 SLOT1_SIDE4 恒为 {@link Action#NONE}</h2>
 * 这是一条<b>硬约束</b>，不是普通规则：{@code TachiAddon} 把「太刀侧键4」用作纳刀，
 * 而本模组给刺客/狂战士也绑了侧键4。剑士按侧键4 必须<b>什么都不发生</b>，
 * 否则纳刀会被本模组吃掉。这条写成提前返回、放在所有分支之前，任何人后来加规则
 * 都不能覆盖它——{@code P0FoundationChecks} 里有一条专门的防回归哨兵盯着。
 *
 * <h2>为什么用 {@link BloodOath} 而不是自建职业枚举</h2>
 * 血誓是服务端权威、客户端有缓存的既有枚举（{@code ClientBerserkerData#getOath}），
 * 另立一套职业枚举会多一个必须同步的真值源。{@link BloodOath} 的构造参数全是字符串，
 * 类加载不触碰 MC 的 {@code Component}，所以本类在 selfCheck 的零 MC classpath 上可跑。
 */
public final class KeySlotRouter {

    /** 5 个物理输入槽位（名字里的 SIDE4/SIDE5 是鼠标拇指侧键，V 是键盘）。 */
    public enum Slot {
        /** 侧键4 单击：刺客切影子形态 / 狂战士血液沸腾。 */
        SLOT1_SIDE4,
        /** 侧键4 + 左键：刺客瞬影杀。 */
        SLOT2_SIDE4_LEFT,
        /** 侧键4 + 右键：刺客极限切割。 */
        SLOT3_SIDE4_RIGHT,
        /** 侧键5：刺客死兆。 */
        SLOT4_SIDE5,
        /** V：刺客暗影斗篷 / 狂战士血之狂宴。 */
        SLOT5_V
    }

    /** 槽位最终指向的动作；{@link #NONE} = 本次输入不属于本模组，原样放行。 */
    public enum Action {
        /** 不接管：按键交给原版 / EpicFight / 别的模组。 */
        NONE,
        /** 切换影子形态（刺客）。 */
        SHADOW_TOGGLE,
        /** 瞬影杀（刺客，需已学）。 */
        BLINK_STRIKE,
        /** 极限切割（刺客，需已学）。 */
        EXTREME_SLASH,
        /** 死兆（刺客，需已学）。 */
        DEATH_OMEN,
        /** 暗影斗篷（刺客）。 */
        SHADOW_CLOAK,
        /** 血之狂宴（狂战士，需已学）。 */
        BLOOD_FEAST,
        /** 血液沸腾（狂战士）。 */
        BLOOD_BOILING
    }

    private KeySlotRouter() {
    }

    /**
     * 查表：这个槽位在当前血誓 / 已学技能下归谁。
     *
     * @param slot    物理输入
     * @param oath    当前血誓；{@code null} 等同 {@link BloodOath#NONE}
     * @param learned 已学技能节点 id 集合（{@code ClientSkillTreeData#learned()} 同款）；
     *                {@code null} 视为什么都没学
     * @return 动作；不属于本模组的输入一律 {@link Action#NONE}
     */
    public static Action route(Slot slot, BloodOath oath, Set<String> learned) {
        if (slot == null || oath == null || oath == BloodOath.NONE) {
            return Action.NONE;
        }
        // ---- 硬约束：剑士侧键4 必须原样放行给 TachiAddon 的纳刀 ----
        // 放在所有分支之前，后来的规则不能覆盖它（P0FoundationChecks 有专门哨兵）。
        if (slot == Slot.SLOT1_SIDE4 && oath == BloodOath.SWORDSMAN) {
            return Action.NONE;
        }

        boolean has = learned != null;
        return switch (slot) {
            // 侧键4 单击：刺客无条件切形态（常驻影子形态是暗杀专家的被动，不看是否学过某节点）；
            // 狂战士走血液沸腾（是否学沸腾 / 武器是否合格由事件层与服务端再判，这里只归属）
            case SLOT1_SIDE4 -> oath == BloodOath.ASSASSIN
                    ? Action.SHADOW_TOGGLE
                    : (oath == BloodOath.BERSERKER ? Action.BLOOD_BOILING : Action.NONE);

            // 侧键4 + 左键：只有刺客且学过瞬影杀才归我们（其余放行给 EF 的冲刺攻击）
            case SLOT2_SIDE4_LEFT -> oath == BloodOath.ASSASSIN && has
                    && learned.contains(SkillNode.BLINK_STRIKE.id())
                    ? Action.BLINK_STRIKE : Action.NONE;

            // 侧键4 + 右键：刺客且学过极限切割
            case SLOT3_SIDE4_RIGHT -> oath == BloodOath.ASSASSIN && has
                    && learned.contains(SkillNode.EXTREME_SLASH.id())
                    ? Action.EXTREME_SLASH : Action.NONE;

            // 侧键5：刺客且学过死兆
            case SLOT4_SIDE5 -> oath == BloodOath.ASSASSIN && has
                    && learned.contains(SkillNode.DEATH_OMEN.id())
                    ? Action.DEATH_OMEN : Action.NONE;

            // V：狂战士优先（先学狂宴才发狂宴，否则什么都不发——不再误发暗影斗篷）；
            //    刺客 V 恒为暗影斗篷
            case SLOT5_V -> oath == BloodOath.BERSERKER && has
                    && learned.contains(SkillNode.BLOOD_FEAST.id())
                    ? Action.BLOOD_FEAST
                    : (oath == BloodOath.ASSASSIN ? Action.SHADOW_CLOAK : Action.NONE);
        };
    }
}
