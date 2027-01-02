package com.example.isekai_life.berserker;

import com.example.isekai_life.skill.BossDamageRules;

/**
 * 狂战士 P1 三条线（承伤流 / 血魔流 B2 / 通用树）的<b>纯数值与纯规则</b>。
 *
 * <h2>为什么单独一层</h2>
 * 这些公式要同时被三处使用：服务端 Handler 结算、tooltip/命令展示、以及
 * {@code gradlew selfCheck} 的断言。断言跑在零 Minecraft 依赖的 classpath 上，
 * 所以本类<b>不引用任何 MC / EpicFight / Forge 类</b>，只依赖同为纯逻辑的
 * {@link BossDamageRules}。
 *
 * <h2>口径来源（用户 2026-12-13 定稿）</h2>
 * <ul>
 *   <li><b>承伤流</b>：痛苦壁垒（20% 当前生命 → 200% 消耗量的血盾，至少留 1 点血）、
 *       浴血狂骨（每损 10% 血 +10% 击退抗性 + 近战附带已损生命 5% 真伤）、
 *       爆血（额外血池 ≥ 5 才可引爆，5 秒无敌）、暴食之血（5 秒受伤转治疗）；</li>
 *   <li><b>血魔流 B2</b>：猩红共鸣（血盾上限 50%、有盾时 15% 减伤 + 霸体）、
 *       猩红震荡（消耗全部血盾，5 格内造成血盾 × 2 伤害并施加 5 秒 25% 虚弱）；</li>
 *   <li><b>通用树</b>：嗜血、痛觉狂乱、背水一战、困兽之怒、血债血偿（假血债）。</li>
 * </ul>
 *
 * <h2>⚠ 真伤为什么必须过 Boss 封顶</h2>
 * 「已损生命 5%」在玩家残血时接近 0，但「爆血」消耗的是<b>额外血池</b>，重甲 build 可以堆到
 * 40 点以上；不打 Boss 封顶的话，一次爆血就能把末影龙打掉一大截。所以两条真伤都调用
 * {@link BossDamageRules#clampPercentDamage}，对 Boss 压回「攻击力 × 倍率」的量纲。
 */
public final class BerserkerP1Rules {

    // ==================================================================
    // 承伤流（tank）
    // ==================================================================

    /** 痛苦壁垒：消耗<b>当前生命</b>的比例（20%）。 */
    public static final double PAIN_BARRIER_HP_COST_RATIO = 0.20D;

    /** 痛苦壁垒：每消耗 1 点生命换多少血盾（200%）。 */
    public static final double PAIN_BARRIER_SHIELD_MULT = 2.0D;

    /** 痛苦壁垒持续时间：120 tick = 6 秒。 */
    public static final int PAIN_BARRIER_DURATION_TICKS = 120;

    /** 痛苦壁垒受击反震半径：4 格。 */
    public static final double PAIN_BARRIER_EXPLODE_RADIUS = 4.0D;

    /** 痛苦壁垒反震伤害倍率：攻击力 × 1.5。 */
    public static final double PAIN_BARRIER_EXPLODE_MULT = 1.5D;

    /** 痛苦壁垒冷却：500 tick = 25 秒。 */
    public static final int PAIN_BARRIER_COOLDOWN_TICKS = 500;

    /**
     * 浴血狂骨：每损失 10% 生命提供的击退抗性（+10%）。
     *
     * <p>公式按「已损比例 × (本值 / 0.10)」计算，所以 50% 残血 = +50% 击退抗性，
     * 与「每 10% 加 10%」逐段累加的结果一致，且不会在 10% 边界上产生台阶。</p>
     */
    public static final double BLOOD_BONE_KB_PER_10PCT = 0.10D;

    /** 浴血狂骨：近战命中附带「已损生命」的 5% 真实伤害。 */
    public static final double BLOOD_BONE_TRUE_DMG_RATIO = 0.05D;

    /** 爆血：可引爆的最低额外血池。低于这个数按「池不足」提示，不空放。 */
    public static final double BLOOD_BURST_MIN_POOL = 5.0D;

    /** 爆血波及半径：6 格。 */
    public static final double BLOOD_BURST_RADIUS = 6.0D;

    /** 爆血无敌：100 tick = 5 秒。 */
    public static final int BLOOD_BURST_INVULN_TICKS = 100;

    /** 爆血冷却：1800 tick = 90 秒。 */
    public static final int BLOOD_BURST_COOLDOWN_TICKS = 1800;

    /** 暴食之血持续时间：100 tick = 5 秒。 */
    public static final int GLUTTONOUS_BLOOD_DURATION_TICKS = 100;

    /** 暴食之血冷却：2400 tick = 120 秒。 */
    public static final int GLUTTONOUS_BLOOD_COOLDOWN_TICKS = 2400;

    // ==================================================================
    // 血魔流 B2（单兵血盾）
    // ==================================================================

    /** 猩红共鸣：血盾上限占最大生命的 50%（普通猩红残影是 30%）。 */
    public static final double CRIMSON_RESONANCE_SHIELD_CAP_RATIO = 0.50D;

    /** 猩红共鸣：有盾时的减伤（15%），同时附带霸体（击退抗性 +100%）。 */
    public static final double CRIMSON_RESONANCE_DR = 0.15D;

    /** 猩红震荡半径：5 格。 */
    public static final double CRIMSON_SHOCKWAVE_RADIUS = 5.0D;

    /** 猩红震荡伤害倍率：血盾 × 2。 */
    public static final double CRIMSON_SHOCKWAVE_DAMAGE_MULT = 2.0D;

    /** 猩红震荡附加的虚弱时长：100 tick = 5 秒。 */
    public static final int CRIMSON_SHOCKWAVE_WEAKNESS_TICKS = 100;

    /** 猩红震荡虚弱：带该效果的攻击者伤害 ×0.75（即降低 25%）。 */
    public static final double CRIMSON_SHOCKWAVE_WEAKNESS_REDUCE = 0.25D;

    /** 猩红震荡冷却：900 tick = 45 秒。 */
    public static final int CRIMSON_SHOCKWAVE_COOLDOWN_TICKS = 900;

    // ==================================================================
    // 狂战士通用树
    // ==================================================================

    /** 嗜血：每次击杀回复最大生命的 3%。 */
    public static final double BLOOD_THIRST_HEAL_RATIO = 0.03D;

    /** 嗜血：每层提供 5% 移速。 */
    public static final double BLOOD_THIRST_SPEED_PER_STACK = 0.05D;

    /** 嗜血：最多 3 层。 */
    public static final int BLOOD_THIRST_MAX_STACKS = 3;

    /** 嗜血：单层持续 100 tick = 5 秒。 */
    public static final int BLOOD_THIRST_DURATION_TICKS = 100;

    /** 痛觉狂乱：每层提供 3% 攻击力。 */
    public static final double PAIN_FRENZY_ATK_PER_STACK = 0.03D;

    /** 痛觉狂乱：最多 5 层（合计 +15%）。 */
    public static final int PAIN_FRENZY_MAX_STACKS = 5;

    /** 痛觉狂乱：单层持续 300 tick = 15 秒。 */
    public static final int PAIN_FRENZY_DURATION_TICKS = 300;

    /** 背水一战 / 困兽之怒的触发阈值：生命 < 30%。 */
    public static final double LOW_HP_THRESHOLD = 0.30D;

    /** 背水一战：减伤 20%。 */
    public static final double LAST_STAND_DR = 0.20D;

    /** 背水一战持续：600 tick = 30 秒。 */
    public static final int LAST_STAND_DURATION_TICKS = 600;

    /** 背水一战冷却：1200 tick = 60 秒。 */
    public static final int LAST_STAND_COOLDOWN_TICKS = 1200;

    /** 困兽之怒：攻速 / 移速加成 +25%。 */
    public static final double DESPERATE_FURY_SPEED_BONUS = 0.25D;

    /** 困兽之怒：暴击伤害 +30%。 */
    public static final double DESPERATE_FURY_CRIT_BONUS = 0.30D;

    /** 困兽之怒持续：300 tick = 15 秒。 */
    public static final int DESPERATE_FURY_DURATION_TICKS = 300;

    /** 困兽之怒冷却：1200 tick = 60 秒。 */
    public static final int DESPERATE_FURY_COOLDOWN_TICKS = 1200;

    /** 血债血偿：假血缓冲时长，200 tick = 10 秒。 */
    public static final int BLOOD_FOR_BLOOD_DURATION_TICKS = 200;

    /** 血债血偿：清偿后额外吸收生命的持续时长，600 tick = 30 秒。 */
    public static final int BLOOD_FOR_BLOOD_OVERFLOW_TICKS = 600;

    /** 血债血偿冷却：6000 tick = 300 秒。 */
    public static final int BLOOD_FOR_BLOOD_COOLDOWN_TICKS = 6000;

    public static long scaledCooldown(int ticks, double multiplier) {
        return Math.max(1L, Math.round(ticks * multiplier));
    }

    private BerserkerP1Rules() {
    }

    // ==================================================================
    // 承伤流：纯函数
    // ==================================================================

    /**
     * 痛苦壁垒这一次要消耗多少生命。
     *
     * <p>两个上限同时生效：</p>
     * <ol>
     *   <li>按当前生命的 {@value #PAIN_BARRIER_HP_COST_RATIO}；</li>
     *   <li><b>至少给玩家留 1 点生命</b>——否则残血按技能会把自己直接按死，
     *       而技能说明是「以血换盾」不是「自杀」。</li>
     * </ol>
     *
     * @param health 当前生命
     * @return 应扣的生命；生命 ≤ 1 时返回 0（放不出来）
     */
    public static double painBarrierHealthCost(float health) {
        if (!Float.isFinite(health) || health <= 1.0F) {
            return 0.0D;
        }
        double raw = (double) health * PAIN_BARRIER_HP_COST_RATIO;
        // 留 1 点：消耗不能超过 health - 1
        return Math.max(0.0D, Math.min(raw, (double) health - 1.0D));
    }

    /** 痛苦壁垒：消耗 1 点生命换 {@value #PAIN_BARRIER_SHIELD_MULT} 点血盾。 */
    public static double painBarrierShield(double healthCost) {
        if (!Double.isFinite(healthCost) || healthCost <= 0.0D) {
            return 0.0D;
        }
        return healthCost * PAIN_BARRIER_SHIELD_MULT;
    }

    /** 痛苦壁垒受击反震：攻击力 × {@value #PAIN_BARRIER_EXPLODE_MULT}。 */
    public static double painBarrierExplodeDamage(double attackDamage) {
        if (!Double.isFinite(attackDamage) || attackDamage <= 0.0D) {
            return 0.0D;
        }
        return attackDamage * PAIN_BARRIER_EXPLODE_MULT;
    }

    // ==================================================================
    // 承伤流：浴血狂骨
    // ==================================================================

    /**
     * 浴血狂骨：按已损生命比例给出击退抗性（0 ~ 1）。
     *
     * <p>{@code Attributes.KNOCKBACK_RESISTANCE} 的区间就是 [0, 1]，1.0 = 完全免疫击退，
     * 所以这里直接返回可用的加算值，Handler 用 ADDITION 修饰器挂上即可。</p>
     *
     * @param hp      当前生命
     * @param maxHp   最大生命
     * @return 击退抗性加值；最大生命非法时 0
     */
    public static double bloodBoneKnockbackResistance(float hp, float maxHp) {
        if (!Float.isFinite(hp) || !Float.isFinite(maxHp) || maxHp <= 0.0F) {
            return 0.0D;
        }
        double missing = 1.0D - (double) hp / (double) maxHp;
        if (missing < 0.0D) {
            missing = 0.0D;
        } else if (missing > 1.0D) {
            missing = 1.0D;
        }
        // 「每损 10% 加 10%」⇔ 比例 1:1；写成除法是为了让常量改动时口径仍然自洽
        return Math.min(1.0D, missing * (BLOOD_BONE_KB_PER_10PCT / 0.10D));
    }

    /**
     * 浴血狂骨：近战命中附带的真实伤害 = 已损生命 × {@value #BLOOD_BONE_TRUE_DMG_RATIO}。
     *
     * <p>对 Boss 走 {@link BossDamageRules#clampPercentDamage}：百分比伤害在 Boss 身上
     * 压回「玩家攻击力 × 倍率」，避免残血玩家一刀附带出远超面板的真伤。</p>
     *
     * @param hp             玩家当前生命
     * @param maxHp          玩家最大生命
     * @param attackDamage   玩家攻击力面板
     * @param isBoss         目标是否按 Boss 处理
     * @param maxAttackMult  Boss 攻击力倍率（{@code Config.BOSS_PERCENT_DAMAGE_MAX_ATTACK_MULT}）
     * @return 应额外结算的真伤；0 表示没有可加的量
     */
    public static double bloodBoneTrueDamage(float hp, float maxHp, double attackDamage,
                                             boolean isBoss, double maxAttackMult) {
        if (!Float.isFinite(hp) || !Float.isFinite(maxHp) || maxHp <= 0.0F) {
            return 0.0D;
        }
        double missing = Math.max(0.0D, (double) maxHp - (double) hp);
        double raw = missing * BLOOD_BONE_TRUE_DMG_RATIO;
        // hardCap 传 0 = 不设绝对硬顶，只吃 Boss 的「攻击力 × 倍率」
        return BossDamageRules.clampPercentDamage(raw, attackDamage, isBoss, maxAttackMult, 0.0D);
    }

    // ==================================================================
    // 承伤流：爆血
    // ==================================================================

    /**
     * 爆血伤害：引爆的是<b>整个额外血池</b>，所以原始伤害 = 消耗的池量。
     *
     * <p>它不是百分比伤害，但同样要对 Boss 封顶：重甲 build 的池可以堆到 40+，
     * 不封顶的话一次爆血就能跳过 Boss 的设计血量。<b>非 Boss 不受影响</b>。</p>
     *
     * @param pool           消耗掉的额外血池
     * @param attackDamage   玩家攻击力面板
     * @param isBoss         目标是否按 Boss 处理
     * @param maxAttackMult  Boss 攻击力倍率
     * @return 对单个目标的真伤
     */
    public static double bloodBurstTrueDamage(double pool, double attackDamage,
                                              boolean isBoss, double maxAttackMult) {
        if (!Double.isFinite(pool) || pool <= 0.0D) {
            return 0.0D;
        }
        return BossDamageRules.clampPercentDamage(pool, attackDamage, isBoss, maxAttackMult, 0.0D);
    }

    // ==================================================================
    // 血魔流 B2：猩红震荡
    // ==================================================================

    /** 猩红震荡：消耗的血盾 → 伤害（盾 × {@value #CRIMSON_SHOCKWAVE_DAMAGE_MULT}）。 */
    public static double crimsonShockwaveDamage(double shield) {
        if (!Double.isFinite(shield) || shield <= 0.0D) {
            return 0.0D;
        }
        return shield * CRIMSON_SHOCKWAVE_DAMAGE_MULT;
    }

    /** 猩红共鸣的减伤倍率：0.85（受到伤害 × 0.85）。 */
    public static double crimsonResonanceDamageMultiplier() {
        return 1.0D - CRIMSON_RESONANCE_DR;
    }

    // ==================================================================
    // 通用树：纯函数
    // ==================================================================

    /** 嗜血：击杀回复量 = 最大生命 × 3%。 */
    public static double bloodThirstHeal(float maxHealth) {
        if (!Float.isFinite(maxHealth) || maxHealth <= 0.0F) {
            return 0.0D;
        }
        return (double) maxHealth * BLOOD_THIRST_HEAL_RATIO;
    }

    /** 嗜血：击杀后叠 1 层（上限 {@value #BLOOD_THIRST_MAX_STACKS}）。 */
    public static int bloodThirstStacksAfterKill(int currentStacks) {
        return addStack(currentStacks, BLOOD_THIRST_MAX_STACKS);
    }

    /** 嗜血的移速加值：每层 5%，最多 3 层。 */
    public static double bloodThirstSpeedBonus(int stacks) {
        return (double) clampStacks(stacks, BLOOD_THIRST_MAX_STACKS) * BLOOD_THIRST_SPEED_PER_STACK;
    }

    /** 痛觉狂乱：受击后叠 1 层（上限 {@value #PAIN_FRENZY_MAX_STACKS}）。 */
    public static int painFrenzyStacksAfterHit(int currentStacks) {
        return addStack(currentStacks, PAIN_FRENZY_MAX_STACKS);
    }

    /** 痛觉狂乱的攻击力加值：每层 3%，最多 5 层。 */
    public static double painFrenzyAttackBonus(int stacks) {
        return (double) clampStacks(stacks, PAIN_FRENZY_MAX_STACKS) * PAIN_FRENZY_ATK_PER_STACK;
    }

    /**
     * 是否处于低血量档：<b>严格小于</b> 30%。
     *
     * <p>用严格小于而不是 ≤：刚好 30% 时还属于「没有残到触发线」，否则玩家会在血条
     * 正好 30% 的位置反复触发/结束，视觉效果像 bug。</p>
     */
    public static boolean isLowHealth(float hp, float maxHp) {
        if (!Float.isFinite(hp) || !Float.isFinite(maxHp) || maxHp <= 0.0F) {
            return false;
        }
        return (double) hp / (double) maxHp < LOW_HP_THRESHOLD;
    }

    /** 背水一战：把一次伤害按 20% 减伤后的值。 */
    public static double lastStandDamageAfterDR(double rawDamage) {
        if (!Double.isFinite(rawDamage) || rawDamage <= 0.0D) {
            return 0.0D;
        }
        return rawDamage * (1.0D - LAST_STAND_DR);
    }

    /** 困兽之怒：暴击伤害倍率（1.0 + 0.30）。 */
    public static double desperateFuryCritMultiplier() {
        return 1.0D + DESPERATE_FURY_CRIT_BONUS;
    }

    // ==================================================================
    // 血债血偿（假血债）
    // ==================================================================

    /**
     * 一次「假血债」的结算结果。
     *
     * @param remainingDebt 抵扣后仍欠的血债（0 = 已还清）
     * @param overflowHeal  还清债务后剩余的、真正能回的血量
     */
    public record DebtResult(double remainingDebt, double overflowHeal) {
    }

    /**
     * 受致死伤害时记下的假血债。
     *
     * <p>公式：{@code max(最大生命 × 20%, 本次伤害 - 当前生命 + 1)}。</p>
     * <ul>
     *   <li>前半段给一个<b>保底债务</b>：小伤害触发时（例如 1 点血的补刀）不能因为
     *       「伤害 - 血 + 1」很小就让玩家白嫖一次免死；</li>
     *   <li>后半段是真正的缺口 + 1：保留 1 点血意味着 1 点伤害被「免掉」，
     *       这部分也要在债务里还回来。</li>
     * </ul>
     *
     * @param maxHealth      最大生命
     * @param incomingDamage 本次致死伤害
     * @param health         受伤前当前生命
     */
    public static double bloodForBloodDebt(float maxHealth, double incomingDamage, float health) {
        if (!Float.isFinite(maxHealth) || maxHealth <= 0.0F) {
            return 0.0D;
        }
        double damage = Double.isFinite(incomingDamage) ? Math.max(0.0D, incomingDamage) : 0.0D;
        double current = Float.isFinite(health) ? Math.max(0.0D, (double) health) : 0.0D;
        return Math.max((double) maxHealth * 0.20D, damage - current + 1.0D);
    }

    /**
     * 把一次治疗优先用于抵扣假血债。
     *
     * <p>语义：<b>先还债、后回血</b>。还债的部分不会真的回血（Handler 会把事件治疗量改小），
     * 只有超出债务的部分才允许进血条，并累计成「溢出治疗」——10 秒结束时若债务归零，
     * 这些溢出量会转成 30 秒的额外吸收生命。</p>
     *
     * @param currentDebt 当前仍欠的假血债（≤ 0 表示没有债务）
     * @param healAmount  本次治疗量
     * @return 抵扣后的债务余额与可实际回血的溢出量
     */
    public static DebtResult applyHealToFakeDebt(double currentDebt, double healAmount) {
        double debt = Double.isFinite(currentDebt) ? Math.max(0.0D, currentDebt) : 0.0D;
        double heal = Double.isFinite(healAmount) ? Math.max(0.0D, healAmount) : 0.0D;
        if (debt <= 0.0D) {
            return new DebtResult(0.0D, heal);
        }
        if (heal <= 0.0D) {
            return new DebtResult(debt, 0.0D);
        }
        double used = Math.min(debt, heal);
        return new DebtResult(debt - used, heal - used);
    }

    /** 把层数夹到 [0, max]（顺手挡掉脏存档里的负数）。 */
    private static int clampStacks(int stacks, int max) {
        if (stacks <= 0) {
            return 0;
        }
        return Math.min(stacks, max);
    }

    /** 叠 1 层后夹到 [0, max]：已经是满层时保持满层，不会溢出。 */
    private static int addStack(int currentStacks, int max) {
        return Math.min(max, clampStacks(currentStacks, max) + 1);
    }
}
