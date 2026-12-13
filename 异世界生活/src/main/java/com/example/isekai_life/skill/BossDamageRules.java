package com.example.isekai_life.skill;

/**
 * Boss 百分比伤害的封顶规则——<b>纯逻辑，零 Minecraft 依赖</b>。
 *
 * <h2>为什么需要封顶</h2>
 * 本模组有一批「按目标百分比扣血」的效果（处决、易伤、真实伤害类）。这类效果对普通生物
 * 是可控的，但打到 Boss 上会直接跳过 Boss 的设计血量：一次 30% 就能把末影龙打掉三分之一，
 * 三条命都不够玩家自己试伤害。
 *
 * <p>规则很简单：<b>对 Boss 的单次百分比伤害，不得超过玩家本次攻击力 × 倍率</b>。
 * 它把「百分比」从「无限扩张的比例伤害」压回到「以玩家面板为基准的爆发」——
 * 玩家堆攻击力仍然有用，但堆到多少就吃多少，不会出现「等级低却秒 Boss」。</p>
 *
 * <h2>为什么倍率与硬顶都要有</h2>
 * <ul>
 *   <li><b>倍率</b>（默认 {@value #DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT}×）：跟随玩家强度，自动适配等级；</li>
 *   <li><b>硬顶</b>（{@code hardCap > 0} 时生效）：绝对上界，防止「玩家面板被别的模组叠到几百」时
 *       倍率仍然给出离谱的数值。0 或负数表示不设硬顶。</li>
 * </ul>
 * 两者是「且」的关系：先按倍率压，再按硬顶压，取更小的那个。
 */
public final class BossDamageRules {

    /**
     * 默认的攻击力倍率：对 Boss 的百分比伤害最多 = 攻击力 × 5。
     *
     * <p>取 5 的理由：整合包里一次重击（大剑满蓄）大约是面板攻击力的 1.5-2 倍，
     * 5 倍相当于「一次爆发能打出两三刀的量」，既让百分比效果保留「爆发」定位，
     * 又不至于把 Boss 血量当成可无限吃的一次性资源。</p>
     */
    public static final double DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT = 5.0D;

    private BossDamageRules() {
    }

    /**
     * 把一次百分比伤害钳制到允许范围内。
     *
     * <p>处理顺序：非正 / 非有限值直接归零 →（对 Boss）按攻击力 × 倍率压 →（有硬顶）按硬顶压
     * → 保证结果非负。<b>非 Boss 也会走硬顶</b>：硬顶是绝对上界，不该因为目标不是 Boss 就失效。</p>
     *
     * @param rawDamage         原始百分比伤害（已经由调用方按目标最大生命算好）
     * @param playerAttackDamage 玩家本次的攻击力面板
     * @param isBoss            目标是否按 Boss 处理（末影龙 / 凋灵 / 最大生命 ≥ 100，沿用
     *                          {@code AssassinRules.isBoss} 的同一口径）
     * @param maxAttackMult     攻击力倍率；非正或非有限值时回退到
     *                          {@link #DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT}
     * @param hardCap           绝对硬顶；{@code <= 0} 或非有限值表示不设
     * @return 钳制后的伤害，保证 {@code >= 0} 且有限
     */
    public static double clampPercentDamage(double rawDamage, double playerAttackDamage, boolean isBoss,
                                            double maxAttackMult, double hardCap) {
        // NaN / Infinity 必须先挡掉：Math.min(NaN, x) 仍然是 NaN，会一路污染到血量
        if (!Double.isFinite(rawDamage) || rawDamage <= 0.0D) {
            return 0.0D;
        }
        double result = rawDamage;

        if (isBoss) {
            double mult = Double.isFinite(maxAttackMult) && maxAttackMult > 0.0D
                    ? maxAttackMult
                    : DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT;
            // 攻击力为负 / 非有限值按 0 处理：结果就是「百分比伤害被完全压掉」，
            // 比放行一个负数上限再把伤害算成负值安全
            double attack = Double.isFinite(playerAttackDamage) && playerAttackDamage > 0.0D
                    ? playerAttackDamage
                    : 0.0D;
            result = Math.min(result, attack * mult);
        }

        if (Double.isFinite(hardCap) && hardCap > 0.0D) {
            result = Math.min(result, hardCap);
        }
        return Math.max(0.0D, result);
    }
}
