package com.example.isekai_life.skill;

/**
 * 友军过滤口径——<b>纯逻辑，零 Minecraft 依赖</b>。
 *
 * <h2>为什么要有一个统一口径</h2>
 * 本模组里「对谁生效」的判定散在四五处：AOE 技能（血之狂宴 / 灾兆群袭）、治疗转化
 * （牧师伤害流派）、召唤物与宠物的归属、友方 NPC 的保护。每处手写一遍
 * 「这不是我自己 && 不是队友 && 不是我宠物 && 不是友方 NPC」的结果是必然分叉：
 * 有一处漏掉宠物，玩家的狗就会被自己的狂宴打死。
 *
 * <p>所以判定收敛到这一个类，输入是<b>已经算好的四个布尔</b>而不是实体对象——
 * 因为「是否同队 / 是否自己的宠物 / 是否友方 NPC」各自需要不同的 MC 侧查询
 * （scoreboard team、{@code getOwner()}、整合包 NPC 标记），把它们留在调用点，
 * 这个类就能在零 MC 依赖的 selfCheck 里被完整覆盖。</p>
 *
 * <h2>两个渠道的区别</h2>
 * <ul>
 *   <li><b>敌对渠道</b>（{@link #canAffectAsEnemy}）：打伤害 / 施加负面效果。友军必须全部排除；
 *       自己也在排除之列（自己不该被自己的 AOE 打到）。</li>
 *   <li><b>友方渠道</b>（{@link #canAffectAsAlly}）：治疗 / 增益 / 护盾。同队、宠物、友方 NPC 都算；
 *       <b>自己也算</b>——自我治疗是常态，不应被「友军过滤」挡掉。</li>
 * </ul>
 */
public final class TeamRules {

    private TeamRules() {
    }

    /**
     * 这个目标算不算「自己人」。
     *
     * @param isSelf        就是玩家本人
     * @param sameTeam      与玩家在同一个计分板队伍 / 同一阵营
     * @param ownedByPlayer 玩家的宠物 / 召唤物（{@code getOwner()} 指向该玩家）
     * @param isFriendlyNpc 整合包提供的友方 NPC（村民类的功能性 NPC 不算，见调用点）
     */
    public static boolean isFriendly(boolean isSelf, boolean sameTeam, boolean ownedByPlayer,
                                     boolean isFriendlyNpc) {
        // 四个条件取并集：任意一条成立就是友军。分开写而不是塞进一个表达式，
        // 是为了让调用点与断言都能一眼看出「哪一条生效」。
        return isSelf || sameTeam || ownedByPlayer || isFriendlyNpc;
    }

    /**
     * 敌对渠道能不能作用到这个目标：<b>友军一律不行</b>（含自己）。
     *
     * <p>注意参数语义与 {@link #isFriendly} 完全一致，只是判定取反——保持同一组入参，
     * 才不会出现「A 处认为同队、B 处认为不同队」的口径漂移。</p>
     */
    public static boolean canAffectAsEnemy(boolean isSelf, boolean sameTeam, boolean ownedByPlayer,
                                           boolean isFriendlyNpc) {
        return !isFriendly(isSelf, sameTeam, ownedByPlayer, isFriendlyNpc);
    }

    /**
     * 友方渠道能不能作用到这个目标：<b>友军全部可以，自己也可以</b>（自我治疗 / 自我增益）。
     *
     * <p>与 {@link #canAffectAsEnemy} 不是简单的「一个取反、一个不取反」：
     * 敌对渠道把自己排除掉，友方渠道把自己包含进来。这正是「自己」必须单独分支的原因。</p>
     */
    public static boolean canAffectAsAlly(boolean isSelf, boolean sameTeam, boolean ownedByPlayer,
                                          boolean isFriendlyNpc) {
        return isFriendly(isSelf, sameTeam, ownedByPlayer, isFriendlyNpc);
    }
}
