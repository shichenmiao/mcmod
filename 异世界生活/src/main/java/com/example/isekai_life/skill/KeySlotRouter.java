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
 * SLOT2_SIDE4_LEFT   侧键4 + 左键   （瞬影杀 / 影舞 / 影步处决）
 * SLOT3_SIDE4_RIGHT  侧键4 + 右键   （极限切割 / 暴食之血）
 * SLOT4_SIDE5        侧键5          （死兆）
 * SLOT5_V            V 键           （暗影斗篷 / 弱点割裂；血之狂宴 / 痛觉壁垒 / 血爆）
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
        /** 侧键4 单击：刺客切影子形态（连击流除外）/ 狂战士血液沸腾或猩红冲击波。 */
        SLOT1_SIDE4,
        /** 侧键4 + 左键：刺客瞬影杀 / 影舞 / 影步处决。 */
        SLOT2_SIDE4_LEFT,
        /** 侧键4 + 右键：刺客极限切割 / 狂战士暴食之血。 */
        SLOT3_SIDE4_RIGHT,
        /** 侧键5：刺客死兆。 */
        SLOT4_SIDE5,
        /** V：刺客暗影斗篷或弱点割裂 / 狂战士血之狂宴、痛觉壁垒或血爆。 */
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
        BLOOD_BOILING,

        // ---- P1 新增的 7 个动作（追加在末尾，既有名字/顺序不动）----

        /** 弱点割裂（刺客连击流，V 键）。 */
        WEAKNESS_CLEAVE,
        /** 影舞（刺客连击流，侧键4 + 左键）。与影步处决因互斥分支不会并存。 */
        SHADOW_DANCE,
        /** 影步处决（刺客连击流，侧键4 + 左键）。与影舞因互斥分支不会并存。 */
        SHADOW_STEP_EXECUTION,
        /** 痛觉壁垒（狂战士承伤流，V 键；同槽与血爆共存时血爆优先）。 */
        PAIN_BARRIER,
        /** 血爆（狂战士承伤流，V 键）。 */
        BLOOD_BURST,
        /** 暴食之血（狂战士承伤流，侧键4 + 右键）。 */
        GLUTTONOUS_BLOOD,
        /** 猩红冲击波（狂战士血魔流 B2，侧键4）。 */
        CRIMSON_SHOCKWAVE,

        // ---- P2-1 新增的 4 个剑士 V 键大招（追加在末尾，既有名字/顺序不动）----

        /**
         * 盾誓（剑士盾卫流 A 线终端，V 键）。
         *
         * <p>与 {@link #IMMOVABLE_FORTRESS} 同属互斥组 {@code swordsman_shield_branch}，
         * 理论上不会并存；但本表仍写显式优先级（与刺客连击流同一条纪律），
         * 因为「互斥」是数据层约定，路由层不能把它当保证。</p>
         */
        BULWARK_VOW,
        /** 不动如山（剑士盾卫流 B 线终端，V 键）。 */
        IMMOVABLE_FORTRESS,
        /** 破势突刺（剑士剑势流 A 线终端，V 键）。 */
        STANCE_BREAKER_THRUST,
        /** 刃之余震（剑士剑势流 B 线终端，V 键）。 */
        BLADE_AFTERSHOCK,

        // ---- P2-2 新增的 4 个游侠动作（追加在末尾，既有名字/顺序不动）----

        /**
         * 致命一箭（游侠极限流 A 线终端，V 键）。
         *
         * <p>与 {@link #GALE_VOLLEY} 同属互斥组 {@code ranger_extreme_branch}，
         * 理论上不会并存；但本表仍写显式优先级（与刺客连击流、剑士 V 键同一条纪律），
         * 因为「互斥」是数据层约定，路由层不能把它当保证。</p>
         */
        DEADEYE_SHOT,
        /** 疾风连射（游侠极限流 B 线终端，V 键）。 */
        GALE_VOLLEY,
        /** 后跳射击（游侠通用树终端，侧键4 + 右键）。 */
        BACKSTEP_SHOT,
        /**
         * 布置陷阱（游侠通用树自然线，侧键5）。
         *
         * <p>这个动作只表达「我要布置陷阱」；<b>布置哪一种</b>由客户端另发的
         * {@code RangerTrapPacket} 携带（陷阱轮盘选择），两者是不同的包，不要合并——
         * 陷阱种类是客户端偏好，槽位归属是规则，混在一起会让本类重新依赖客户端状态。</p>
         */
        TRAP_DEPLOY,

        // ---- P2-3 新增的 8 个牧师 / 魔法师动作（追加在末尾，既有名字/顺序不动）----

        /**
         * 神圣干预（牧师光牧流 A 线终端，V 键）。
         *
         * <p>与 {@link #HOLY_BAPTISM} 同属互斥组 {@code priest_healing_branch}，
         * 理论上不会并存；但本表仍写显式优先级（与刺客连击流、剑士 / 游侠 V 键同一条纪律），
         * 因为「互斥」是数据层约定，路由层不能把它当保证。</p>
         */
        DIVINE_INTERVENTION,
        /** 圣洗礼（牧师光牧流 B 线终端，V 键）。 */
        HOLY_BAPTISM,
        /**
         * 绝望领域（牧师暗牧流 A 线终端，V 键）。
         *
         * <p>与 {@link #FANATIC_SACRIFICE} 同属互斥组 {@code priest_damage_branch}，
         * 同样仍写显式优先级。</p>
         */
        DOMAIN_OF_DESPAIR,
        /** 狂热献祭（牧师暗牧流 B 线终端，V 键）。 */
        FANATIC_SACRIFICE,
        /** 奥术法阵（魔法师魔符流 A 线终端，V 键；与诅咒类同名动作不冲突，职业互斥）。 */
        ARCANE_MATRIX,
        /** 奇点坍缩（魔法师魔符流 B 线终端，V 键）。 */
        SINGULARITY_COLLAPSE,
        /** 剑刃风暴（魔法师魔剑士 A 线终端，侧键4 + 左键）。 */
        ARCANE_SWORD_STORM,
        /** 咒剑裁决（魔法师魔剑士 B 线终端，侧键4 + 左键）。 */
        SPELLBLADE_JUDGMENT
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
            // 侧键4 单击（P1 起分四种情况，判定顺序有语义，别调换）：
            //   刺客 · 连击流（学了影子大师）→ 连击流没有影子形态，什么都不发；
            //   刺客 · 潜行流 → 切形态（常驻影子形态是暗杀专家的被动，不看是否学过某节点）；
            //   狂战士 · 血魔流 B2（学了猩红冲击波）→ 猩红冲击波；
            //   狂战士 · 承伤流（学了无惧痛苦）→ 单按侧键4 无动作，原样放行；
            //   狂战士 · 其余 → 血液沸腾（是否学沸腾 / 武器是否合格由事件层与服务端再判）
            case SLOT1_SIDE4 -> {
                if (oath == BloodOath.ASSASSIN) {
                    yield has && learned.contains(SkillNode.SHADOW_MASTER.id())
                            ? Action.NONE : Action.SHADOW_TOGGLE;
                }
                if (oath == BloodOath.BERSERKER && has) {
                    if (learned.contains(SkillNode.CRIMSON_SHOCKWAVE.id())) {
                        yield Action.CRIMSON_SHOCKWAVE;
                    }
                    if (learned.contains(SkillNode.UNBREAKABLE.id())) {
                        yield Action.NONE;
                    }
                }
                yield oath == BloodOath.BERSERKER ? Action.BLOOD_BOILING : Action.NONE;
            }

            // 侧键4 + 左键：刺客按「影舞 → 影步处决 → 瞬影杀」取第一个学过的。
            // 影舞与影步处决同属互斥组 assassin_combo_branch，理论上不会并存；
            // 但瞬影杀（潜行流）与它们不互斥，所以必须显式定优先级，不能写成互斥假设。
            // 其余情况一律放行给 EF 的冲刺攻击。
            case SLOT2_SIDE4_LEFT -> {
                if (oath == BloodOath.ASSASSIN && has) {
                    if (learned.contains(SkillNode.SHADOW_DANCE.id())) {
                        yield Action.SHADOW_DANCE;
                    }
                    if (learned.contains(SkillNode.SHADOW_STEP_EXECUTION.id())) {
                        yield Action.SHADOW_STEP_EXECUTION;
                    }
                    if (learned.contains(SkillNode.BLINK_STRIKE.id())) {
                        yield Action.BLINK_STRIKE;
                    }
                }
                // 魔法师（P2-3）：侧键4 + 左键按「剑刃风暴 → 咒剑裁决」取第一个学过的。
                // 两者同属互斥组 magician_spellblade_branch，理论上不会并存；与刺客段同一条纪律，
                // 仍写显式优先级。放在刺客之后不影响它：两职业互斥，同一时间只会命中一个分支。
                if (oath == BloodOath.MAGICIAN && has) {
                    if (learned.contains(SkillNode.ARCANE_SWORD_STORM.id())) {
                        yield Action.ARCANE_SWORD_STORM;
                    }
                    if (learned.contains(SkillNode.SPELLBLADE_JUDGMENT.id())) {
                        yield Action.SPELLBLADE_JUDGMENT;
                    }
                }
                yield Action.NONE;
            }

            // 侧键4 + 右键：刺客极限切割（潜行流）/ 狂战士暴食之血（承伤流）/
            //               游侠后跳射击（通用树，学过后才接管）
            case SLOT3_SIDE4_RIGHT -> {
                if (has && oath == BloodOath.ASSASSIN
                        && learned.contains(SkillNode.EXTREME_SLASH.id())) {
                    yield Action.EXTREME_SLASH;
                }
                if (has && oath == BloodOath.BERSERKER
                        && learned.contains(SkillNode.GLUTTONOUS_BLOOD.id())) {
                    yield Action.GLUTTONOUS_BLOOD;
                }
                // 游侠：后跳射击是通用树终端，两条流派都能点，所以只判「学过」不判流派根。
                // 放在刺客 / 狂战士之后不影响它们：三者职业互斥，同一时间只会命中一个分支。
                if (has && oath == BloodOath.RANGER
                        && learned.contains(SkillNode.BACKSTEP_SHOT.id())) {
                    yield Action.BACKSTEP_SHOT;
                }
                yield Action.NONE;
            }

            // 侧键5：刺客且学过死兆 → 死兆；
            //        游侠且学过陷阱大师 → 布置陷阱（P2-2 新增）。
            //        改成块而不是三元表达式，就是因为从「单条件」变成「两个职业各一个条件」，
            //        再堆三元会变成难读的嵌套。
            case SLOT4_SIDE5 -> {
                if (has && oath == BloodOath.ASSASSIN
                        && learned.contains(SkillNode.DEATH_OMEN.id())) {
                    yield Action.DEATH_OMEN;
                }
                if (has && oath == BloodOath.RANGER
                        && learned.contains(SkillNode.TRAP_MASTER.id())) {
                    yield Action.TRAP_DEPLOY;
                }
                yield Action.NONE;
            }

            // V（P1 起按「血爆 → 痛觉壁垒 → 血之狂宴」取第一个学过的）：
            //   承伤流与血魔流互斥，一个玩家最多命中前两个之一；狂宴是血魔流的老行为，留作兜底，
            //   三选全空则什么都不发（不再误发暗影斗篷）。
            //   刺客 V：学了弱点割裂就发它，否则恒为暗影斗篷（潜行流老行为一字不变）。
            case SLOT5_V -> {
                if (oath == BloodOath.BERSERKER) {
                    if (!has) {
                        yield Action.NONE;
                    }
                    if (learned.contains(SkillNode.BLOOD_BURST.id())) {
                        yield Action.BLOOD_BURST;
                    }
                    if (learned.contains(SkillNode.PAIN_BARRIER.id())) {
                        yield Action.PAIN_BARRIER;
                    }
                    if (learned.contains(SkillNode.BLOOD_FEAST.id())) {
                        yield Action.BLOOD_FEAST;
                    }
                    yield Action.NONE;
                }
                if (oath == BloodOath.ASSASSIN) {
                    yield has && learned.contains(SkillNode.WEAKNESS_CLEAVE.id())
                            ? Action.WEAKNESS_CLEAVE : Action.SHADOW_CLOAK;
                }
                // 剑士 V（P2-1）：四个 V 键大招按「盾誓 → 不动如山 → 破势突刺 → 刃之余震」取第一个学过的。
                // 盾卫线（盾誓 / 不动如山）与剑势线（破势突刺 / 刃之余震）因 swordsman_root 互斥不会并存，
                // 通用树则两条线都能点，所以仍必须显式定优先级——不能把「互斥」当成本表的保证。
                // 四选全空 → NONE：剑士的 V 键在没学任何大招时不该被本模组吃掉
                // （SLOT1_SIDE4 有硬约束，V 键没有，所以这里显式返回 NONE 而不是落到别的动作）。
                if (oath == BloodOath.SWORDSMAN) {
                    if (!has) {
                        yield Action.NONE;
                    }
                    if (learned.contains(SkillNode.BULWARK_VOW.id())) {
                        yield Action.BULWARK_VOW;
                    }
                    if (learned.contains(SkillNode.IMMOVABLE_FORTRESS.id())) {
                        yield Action.IMMOVABLE_FORTRESS;
                    }
                    if (learned.contains(SkillNode.STANCE_BREAKER_THRUST.id())) {
                        yield Action.STANCE_BREAKER_THRUST;
                    }
                    if (learned.contains(SkillNode.BLADE_AFTERSHOCK.id())) {
                        yield Action.BLADE_AFTERSHOCK;
                    }
                    yield Action.NONE;
                }
                // 游侠 V（P2-2）：按「致命一箭 → 疾风连射」取第一个学过的。
                // 两者同属互斥组 ranger_extreme_branch，理论上不会并存；与剑士 V 段同一条纪律，
                // 仍写显式优先级，不把「互斥」当成本表的保证。
                // 两选全空 → NONE：游侠的 V 键在没学这两个终端时不该被本模组吃掉
                // （与剑士 V 键同一口径：显式返回 NONE 而不是落到别职业的动作）。
                if (oath == BloodOath.RANGER) {
                    if (!has) {
                        yield Action.NONE;
                    }
                    if (learned.contains(SkillNode.DEADEYE_SHOT.id())) {
                        yield Action.DEADEYE_SHOT;
                    }
                    if (learned.contains(SkillNode.GALE_VOLLEY.id())) {
                        yield Action.GALE_VOLLEY;
                    }
                    yield Action.NONE;
                }
                // 牧师 V（P2-3）：按「神圣干预 → 圣洗礼 → 绝望领域 → 狂热献祭」取第一个学过的。
                // 治愈两条线（神圣干预 / 圣洗礼）与伤害两条线（绝望领域 / 狂热献祭）因
                // priest_healing_branch / priest_damage_branch 互斥、且光牧与暗牧由 priest_school 互斥，
                // 实际最多命中一个；但仍写显式优先级，不把「互斥」当成本表的保证
                // （与剑士 / 游侠 V 段完全同一条纪律）。
                // 四选全空 → NONE：牧师的 V 键在没学任何终端时不该被本模组吃掉。
                if (oath == BloodOath.PRIEST) {
                    if (!has) {
                        yield Action.NONE;
                    }
                    if (learned.contains(SkillNode.DIVINE_INTERVENTION.id())) {
                        yield Action.DIVINE_INTERVENTION;
                    }
                    if (learned.contains(SkillNode.HOLY_BAPTISM.id())) {
                        yield Action.HOLY_BAPTISM;
                    }
                    if (learned.contains(SkillNode.DOMAIN_OF_DESPAIR.id())) {
                        yield Action.DOMAIN_OF_DESPAIR;
                    }
                    if (learned.contains(SkillNode.FANATIC_SACRIFICE.id())) {
                        yield Action.FANATIC_SACRIFICE;
                    }
                    yield Action.NONE;
                }
                // 魔法师 V（P2-3）：按「奥术法阵 → 奇点坍缩 → 剑刃风暴 → 咒剑裁决」取第一个学过的。
                // 前两者属魔符流（互斥组 magician_glyph_branch），后两者属魔剑士流
                // （互斥组 magician_spellblade_branch），两条流派又因 magician_root 互斥，
                // 所以实际最多命中一个；本表仍写显式优先级。
                // ⚠ 剑刃风暴 / 咒剑裁决的主通道是侧键4 + 左键（SLOT2），这里保留 V 键兜底：
                //   剑刃风暴是范围技、咒剑裁决是终结技，两者「双手刃 + 法术书」的施法姿态下
                //   再给一个键盘入口不会与魔符流冲突（职业互斥）。
                // 四选全空 → NONE，与剑士 / 游侠 / 牧师 V 键同一口径。
                if (oath == BloodOath.MAGICIAN) {
                    if (!has) {
                        yield Action.NONE;
                    }
                    if (learned.contains(SkillNode.ARCANE_MATRIX.id())) {
                        yield Action.ARCANE_MATRIX;
                    }
                    if (learned.contains(SkillNode.SINGULARITY_COLLAPSE.id())) {
                        yield Action.SINGULARITY_COLLAPSE;
                    }
                    if (learned.contains(SkillNode.ARCANE_SWORD_STORM.id())) {
                        yield Action.ARCANE_SWORD_STORM;
                    }
                    if (learned.contains(SkillNode.SPELLBLADE_JUDGMENT.id())) {
                        yield Action.SPELLBLADE_JUDGMENT;
                    }
                    yield Action.NONE;
                }
                yield Action.NONE;
            }
        };
    }
}
