package com.example.isekai_life.skill;

import java.util.Set;

/**
 * 剑士「盾卫流派」与「盾牌反击」的数值口径。零 MC 依赖，{@code selfCheck} 直接跑。
 *
 * <h2>盾卫流派（{@code swordsman_shield_guard}）</h2>
 * 每 {@value #TAUNT_REFRESH_TICKS} tick 把 {@value #TAUNT_RADIUS} 格内、
 * 已经锁定别人（或还没锁定）的敌对生物的目标改成剑士本人。
 * <ul>
 *   <li>只对 {@code Enemy}（原版敌对接口）与「当前目标不是它的同类」的生物动手，
 *       不抢别人的宠物、不抢已经锁着你的怪（那本来就是你），也不碰中立生物；</li>
 *   <li>不改阵营、不改 AI 目标之外的任何字段：它们仍然正常寻路、正常攻击。</li>
 * </ul>
 *
 * <h2>盾牌反击（{@code swordsman_shield_counter}）</h2>
 * 处于防御形态时受伤，把「受伤刻 + {@value #COUNTER_WINDOW_TICKS} tick（0.5 秒）」记下来；
 * 在这个窗口内按下攻击键，则：
 * <ol>
 *   <li>把这一次伤害<b>完全无效</b>（退回受伤前的血量，并清掉击退/着火这类附带效果不合算，
 *       只还原血量与吸收盾）；</li>
 *   <li>把<b>全额</b>伤害返还给来源（{@code × }{@value #REFLECT_RATIO}）。</li>
 * </ol>
 * 窗口过完没按，就什么也不发生——不能变成「受伤就自动反弹」。
 */
public final class SwordsmanEffects {

    /** 挑衅半径（格）。 */
    public static final double TAUNT_RADIUS = 16.0D;
    /** 挑衅的重扫间隔（tick）：0.5 秒扫一次，够快又不会每 tick 遍历一次实体表。 */
    public static final int TAUNT_REFRESH_TICKS = 10;

    /** 盾牌反击窗口：0.5 秒 = 10 tick。 */
    public static final int COUNTER_WINDOW_TICKS = 10;
    /** 返还比例：全额（1.0）。 */
    public static final double REFLECT_RATIO = 1.0D;

    private SwordsmanEffects() {
    }

    public static boolean hasShieldGuard(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.SWORDSMAN_SHIELD_GUARD.id());
    }

    public static boolean hasShieldCounter(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.SWORDSMAN_SHIELD_COUNTER.id());
    }

    /** 盾卫流派或盾牌反击任一学过（用于「这个职业是否有任何效果」的判断）。 */
    public static boolean isActive(Set<String> learned) {
        return hasShieldGuard(learned) || hasShieldCounter(learned);
    }

    /**
     * 这一次受伤是否还在反击窗口内。
     *
     * @param hurtTick   受伤的游戏刻
     * @param pressTick  按下攻击键的游戏刻
     */
    public static boolean withinCounterWindow(long hurtTick, long pressTick) {
        long delta = pressTick - hurtTick;
        return delta >= 0L && delta <= COUNTER_WINDOW_TICKS;
    }

    /** 返还给来源的伤害（全额）。 */
    public static double reflectedDamage(double original) {
        return Math.max(0.0D, original) * REFLECT_RATIO;
    }

    /**
     * 挑衅是否该抢这一个生物。
     *
     * <p>只抢「敌对且目标还不是自己」的：原本就锁着你的怪不需要处理，
     * 中立生物（{@code NeutralMob} 未被打过）不碰，避免把村民/狼这类东西变成追着你跑的敌人。</p>
     *
     * @param hostile   是否敌对生物（{@code Enemy}）
     * @param alreadyMe 当前目标是不是已经是这名剑士
     */
    public static boolean shouldTaunt(boolean hostile, boolean alreadyMe) {
        return hostile && !alreadyMe;
    }
}
