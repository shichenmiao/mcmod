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
 *
 * <h2>P2-1：两套互斥流派 + 一棵通用树</h2>
 * 本类从「只有盾卫」扩展到「盾卫 / 剑势（决斗）+ 通用树」的全部<b>纯数值</b>：
 * <ul>
 *   <li><b>盾卫流</b>：护甲效率 {@value #SHIELD_GUARD_ARMOR_EFFICIENCY}（130%，即
 *       {@code MULTIPLY_TOTAL +0.30}）、盾势 5 层 / 15 秒、重盾蓄能把反击窗口放宽到
 *       {@value #COUNTER_WINDOW_HEAVY_TICKS}t、分担痛楚 40%、荆棘盾击、壁垒誓约、不动要塞；</li>
 *   <li><b>剑势流</b>：护甲效率 {@value #BLADE_INTENT_ARMOR_EFFICIENCY}（80%，即
 *       {@code MULTIPLY_TOTAL -0.20}）、剑势 5/6 层、精准拆招、剑意余波；</li>
 *   <li><b>通用树</b>：招架精通、稳固架势、迅捷突进。</li>
 * </ul>
 *
 * <p><b>为什么这些数字要放在零 MC 依赖的类里</b>：每一档都对应一次「玩家会不会觉得技能坏了」
 * 的判断（130% 写成 +130% 就是无敌、剑势上限 5 写成 6 会让断钢决斗的白嫖层数永远生效）。
 * 放在这里才能被 {@code SwordsmanP2Checks} 逐条钉住，而不用进游戏造状态。</p>
 *
 * <p>⚠ 互斥归一一律走 {@link SkillTreeRules#normalise}：存档被手改时同组两个都学过的脏数据，
 * 必须先归一成「先学的那个」再算数值，否则会出现 130% 与 80% 同时生效的中间态
 * （护甲效率取哪个都不对，界面上还会显示两个流派都亮着）。</p>
 */
public final class SwordsmanEffects {

    // ==================================================================
    // 既有口径（P2-1 之前已有，签名与数值一字不动，SchoolChecks 依赖它们）
    // ==================================================================

    /** 挑衅半径（格）。 */
    public static final double TAUNT_RADIUS = 16.0D;
    /** 挑衅的重扫间隔（tick）：0.5 秒扫一次，够快又不会每 tick 遍历一次实体表。 */
    public static final int TAUNT_REFRESH_TICKS = 10;

    /** 盾牌反击窗口：0.5 秒 = 10 tick。 */
    public static final int COUNTER_WINDOW_TICKS = 10;
    /** 返还比例：全额（1.0）。 */
    public static final double REFLECT_RATIO = 1.0D;

    // ==================================================================
    // 流派与护甲效率
    // ==================================================================

    /**
     * 盾卫流护甲效率 130%（{@code MULTIPLY_TOTAL +0.30}）。
     *
     * <p>「效率」不是「减伤」：它乘在 {@code Attributes.ARMOR} 上，所以护甲点数越高收益越大，
     * 这与盾卫「靠一身重甲站桩」的设计一致。写成 +1.30 会让任意护甲直接爆表。</p>
     */
    public static final double SHIELD_GUARD_ARMOR_EFFICIENCY = 1.30D;

    /**
     * 剑势流护甲效率 80%（{@code MULTIPLY_TOTAL -0.20}）。
     *
     * <p>纯刃流派用轻甲换机动与输出：护甲效率降低是<b>代价</b>，不是 bug，
     * 所以数值必须真的进 {@code Attributes.ARMOR}，让界面上的护甲值也跟着变。</p>
     */
    public static final double BLADE_INTENT_ARMOR_EFFICIENCY = 0.80D;

    /** 一个护甲点折算的减伤比例（MC 1.20.1 近似口径：每点 4%）。 */
    public static final double ARMOR_PER_POINT_REDUCTION = 0.04D;

    /** 剑士流派（互斥组 {@code swordsman_root} 的两个根 + 无流派）。 */
    public enum School {
        /** 两条流派都没学（只可能是通用树，或还没点根节点）。 */
        NONE,
        /** 盾卫流派。 */
        SHIELD_GUARD,
        /** 剑势 / 决斗流派。 */
        BLADE_INTENT
    }

    // ==================================================================
    // 盾卫流
    // ==================================================================

    /**
     * 重盾蓄能后的反击窗口：0.7 秒 = {@value} tick。
     *
     * <p>举着几百斤的塔盾挨打之后，抬手本就比轻甲慢；0.5 秒窗口在真机上常常只剩 3～4 tick，
     * 玩家反馈「明明挡住了却反不到」。放宽到 0.7 秒是<b>操作手感</b>修正，不是数值膨胀——
     * 反弹伤害仍然是全额 {@value #REFLECT_RATIO}，只是更容易按中。</p>
     */
    public static final int COUNTER_WINDOW_HEAVY_TICKS = 14;

    /** 盾势最大层数。 */
    public static final int SHIELD_STANCE_MAX_STACKS = 5;
    /** 盾势持续 15 秒 = {@value} tick（每叠一层刷新到满时长）。 */
    public static final int SHIELD_STANCE_DURATION_TICKS = 300;
    /** 举盾维持多少 tick 叠 1 层盾势：2 秒。 */
    public static final int SHIELD_STANCE_GUARD_INTERVAL_TICKS = 40;

    /** 重盾蓄能：举盾期间受到的魔法 / 弹射物伤害减免 20%。 */
    public static final double HEAVY_SHIELD_MAGIC_RANGED_DR = 0.20D;

    /** 分担痛楚半径（格）。 */
    public static final double SHARE_PAIN_RADIUS = 8.0D;
    /** 分担痛楚：剑士承接队友伤害的 40%。 */
    public static final double SHARE_PAIN_RATIO = 0.40D;

    /** 壁垒誓约持续 6 秒。 */
    public static final int BULWARK_VOW_DURATION_TICKS = 120;
    /** 壁垒誓约半径（格）。 */
    public static final double BULWARK_VOW_RADIUS = 8.0D;
    /** 壁垒誓约期间范围内友军减伤 30%。 */
    public static final double BULWARK_VOW_DR = 0.30D;
    /** 壁垒誓约：每层盾势给自己与友军 {@value} 点吸收盾。 */
    public static final double BULWARK_VOW_SHIELD_PER_STACK = 4.0D;
    /** 壁垒誓约期间盾牌反击升级为 3 格扇形。 */
    public static final double BULWARK_VOW_FAN_RADIUS = 3.0D;
    /** 壁垒誓约冷却 45 秒。 */
    public static final int BULWARK_VOW_COOLDOWN_TICKS = 900;

    /** 荆棘盾击半径（格）。 */
    public static final double THORN_BASH_RADIUS = 4.0D;
    /** 荆棘盾击：攻击力系数 0.8。 */
    public static final double THORN_BASH_ATK_RATIO = 0.80D;
    /** 荆棘盾击：护甲系数 0.4。 */
    public static final double THORN_BASH_ARMOR_RATIO = 0.40D;
    /** 荆棘盾击的防刷间隔：0.5 秒 = {@value} tick。 */
    public static final int THORN_BASH_INTERVAL_TICKS = 10;
    /** 每层盾势让下一次盾牌反击额外 +25% 伤害。 */
    public static final double THORN_COUNTER_PER_STACK_BONUS = 0.25D;

    /** 不动要塞持续 8 秒。 */
    public static final int FORTRESS_DURATION_TICKS = 160;
    /** 不动要塞期间护甲 +50%。 */
    public static final double FORTRESS_ARMOR_BONUS = 0.50D;
    /** 不动要塞的盾反附带 50% 破甲额外伤害。 */
    public static final double FORTRESS_ARMOR_IGNORE = 0.50D;
    /** 不动要塞盾反眩晕 1.5 秒。 */
    public static final int FORTRESS_STUN_TICKS = 30;
    /** 不动要塞冷却 40 秒。 */
    public static final int FORTRESS_COOLDOWN_TICKS = 800;

    // ==================================================================
    // 剑势 / 决斗流
    // ==================================================================

    /** 剑势基础上限 5 层。 */
    public static final int BLADE_INTENT_BASE_MAX = 5;
    /** 断钢决斗把剑势上限提到 6 层。 */
    public static final int BLADE_INTENT_DUEL_MAX = 6;
    /** 每层剑势 +4% 攻击力。 */
    public static final double BLADE_INTENT_ATK_PER_STACK = 0.04D;
    /** 每层剑势 +3% 移速。 */
    public static final double BLADE_INTENT_SPD_PER_STACK = 0.03D;
    /** 基础剑势衰减时间 8 秒。 */
    public static final int BLADE_INTENT_BASE_DECAY_TICKS = 160;
    /** 剑心通明把剑势衰减延长到 12 秒。 */
    public static final int BLADE_INTENT_CLARITY_DECAY_TICKS = 240;

    /** 精准拆招窗口 3 秒。 */
    public static final int PRECISE_PARRY_WINDOW_TICKS = 60;
    /** 精准拆招：无视 40% 护甲。 */
    public static final double PRECISE_PARRY_ARMOR_IGNORE = 0.40D;
    /** 精准拆招：该击 ×1.5 暴击。 */
    public static final double PRECISE_PARRY_CRIT_MULT = 1.50D;

    /** 剑心澄明：完美格挡时缩减 V 键技能 20% 剩余冷却。 */
    public static final double CLARITY_CD_REDUCE_RATIO = 0.20D;
    /** 剑心澄明：完美格挡时回复 5% 最大生命。 */
    public static final double CLARITY_HEAL_RATIO = 0.05D;

    /** 断钢决斗：对同一目标连续输出 +20% 伤害。 */
    public static final double DUEL_TARGET_BONUS = 0.20D;
    /** 断钢决斗的「同一目标」记忆时长：3 秒（60t）。 */
    public static final int DUEL_TARGET_MEMORY_TICKS = 60;

    /** 破势突刺窗口 4 秒。 */
    public static final int THRUST_WINDOW_TICKS = 80;
    /** 破势突刺：下一次攻击 +50% 伤害。 */
    public static final double THRUST_DMG_BONUS = 0.50D;
    /** 破势突刺冷却 30 秒。 */
    public static final int THRUST_COOLDOWN_TICKS = 600;
    /** 破势突刺：目标最近 20t 内出手过 → 视作完美招架。 */
    public static final int THRUST_PARRY_RECENT_TICKS = 20;
    /** 破势突刺破盾：给目标盾牌 100t 冷却。 */
    public static final int THRUST_SHIELD_BREAK_TICKS = 100;

    /** 压迫优势：满层剑势下攻击回复 5% 生命。 */
    public static final double PRESS_ADVANTAGE_HEAL_RATIO = 0.05D;
    /** 压迫优势：满层剑势 +20% 攻速。 */
    public static final double PRESS_ADVANTAGE_FULL_ASPD = 0.20D;

    /** 剑意余波持续 8 秒。 */
    public static final int AFTERSHOCK_DURATION_TICKS = 160;
    /** 剑意余波：每次命中额外引爆攻击力 × 30% 物理斩击。 */
    public static final double AFTERSHOCK_ATK_RATIO = 0.30D;
    /** 剑意余波冷却 40 秒。 */
    public static final int AFTERSHOCK_COOLDOWN_TICKS = 800;

    // ==================================================================
    // 剑士通用树
    // ==================================================================

    /** 招架精通：剑类武器伤害 +10%。 */
    public static final double PARRY_MASTERY_SWORD_BONUS = 0.10D;
    /** 稳固架势：击退抗性 +30%。 */
    public static final double STEADFAST_KB_RESIST = 0.30D;
    /** 稳固架势：受击后 2 秒减伤 15%。 */
    public static final double STEADFAST_DR = 0.15D;
    /** 稳固架势减伤窗口 2 秒 = {@value} tick。 */
    public static final int STEADFAST_DR_TICKS = 40;
    /** 迅捷突进：命中后下一次攻击 / 突进 +20% 伤害。 */
    public static final double SWIFT_LUNGE_BONUS = 0.20D;
    /** 迅捷突进：命中后 3 秒 +15% 移速。 */
    public static final double SWIFT_LUNGE_SPD_BONUS = 0.15D;
    /** 迅捷突进移速窗口 3 秒 = {@value} tick。 */
    public static final int SWIFT_LUNGE_SPD_TICKS = 60;

    static long cooldownTicks(int ticks, double multiplier) {
        return Math.max(1L, Math.round(ticks * multiplier));
    }

    static boolean attackRecordExpired(long tick, long now) {
        return now - tick > 4L * THRUST_PARRY_RECENT_TICKS;
    }

    private SwordsmanEffects() {
    }

    // ==================================================================
    // 既有判定（签名不动）
    // ==================================================================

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

    // ==================================================================
    // 流派判定
    // ==================================================================

    /**
     * 当前有效流派（先经 {@link SkillTreeRules#normalise} 去掉互斥脏数据）。
     *
     * <p>归一后同组最多留一个，所以这里只需按枚举顺序取「先学的那个」：
     * 盾卫流派在枚举里先于剑意，两个都学过（手改存档）时判定为盾卫——
     * 与 {@link SkillTreeRules#normalise} 的取舍完全一致。</p>
     */
    public static School school(Set<String> learned) {
        Set<String> effective = SkillTreeRules.normalise(learned);
        if (effective.contains(SkillNode.SWORDSMAN_SHIELD_GUARD.id())) {
            return School.SHIELD_GUARD;
        }
        if (effective.contains(SkillNode.SWORDSMAN_BLADE_INTENT.id())) {
            return School.BLADE_INTENT;
        }
        return School.NONE;
    }

    /** 盾卫流（含盾牌反击，因为它挂在这个根下面）。 */
    public static boolean isShieldSchool(Set<String> learned) {
        return school(learned) == School.SHIELD_GUARD;
    }

    /** 剑势 / 决斗流。 */
    public static boolean isBladeSchool(Set<String> learned) {
        return school(learned) == School.BLADE_INTENT;
    }

    /**
     * 护甲效率：盾卫 1.30 / 剑势 0.80 / 无流派 1.0。
     *
     * <p>返回值直接作为 {@code Attributes.ARMOR} 的 {@code MULTIPLY_TOTAL} 倍数-1 使用，
     * 所以调用方要减 1 再挂修饰器（{@code 1.30 → +0.30}）。这里返回「效率」而不是「增量」，
     * 是为了断言能直接写 130% / 80%，读起来不会歧义。</p>
     */
    public static double armorEfficiency(Set<String> learned) {
        return switch (school(learned)) {
            case SHIELD_GUARD -> SHIELD_GUARD_ARMOR_EFFICIENCY;
            case BLADE_INTENT -> BLADE_INTENT_ARMOR_EFFICIENCY;
            case NONE -> 1.0D;
        };
    }

    /** 护甲效率要挂到属性上的增量（效率 - 1）。 */
    public static double armorEfficiencyModifier(Set<String> learned) {
        return armorEfficiency(learned) - 1.0D;
    }

    // ==================================================================
    // 盾卫流：节点开关
    // ==================================================================

    public static boolean hasNode(Set<String> learned, SkillNode node) {
        return learned != null && node != null && learned.contains(node.id());
    }

    public static boolean hasHeavyShieldCharge(Set<String> learned) {
        return hasNode(learned, SkillNode.HEAVY_SHIELD_CHARGE);
    }

    public static boolean hasSharePain(Set<String> learned) {
        return hasNode(learned, SkillNode.SHARE_PAIN);
    }

    public static boolean hasThornShieldBash(Set<String> learned) {
        return hasNode(learned, SkillNode.THORN_SHIELD_BASH);
    }

    public static boolean hasBulwarkVow(Set<String> learned) {
        return hasNode(learned, SkillNode.BULWARK_VOW);
    }

    public static boolean hasImmovableFortress(Set<String> learned) {
        return hasNode(learned, SkillNode.IMMOVABLE_FORTRESS);
    }

    // ==================================================================
    // 盾卫流：反击窗口 / 盾势
    // ==================================================================

    /**
     * 这名玩家的反击窗口（tick）：学过重盾蓄能是 14t，否则 10t。
     *
     * <p>⚠ 不要改既有 {@link #COUNTER_WINDOW_TICKS}：{@code SchoolChecks} 用 10t 钉着
     * 「第 10 tick 仍算命中、第 11 tick 作废」。重盾蓄能是<b>另一档</b>，走这个函数。</p>
     */
    public static int counterWindowTicks(Set<String> learned) {
        return hasHeavyShieldCharge(learned) ? COUNTER_WINDOW_HEAVY_TICKS : COUNTER_WINDOW_TICKS;
    }

    /** 带重盾蓄能的窗口判定（与 {@link #withinCounterWindow(long, long)} 同一套边界语义）。 */
    public static boolean withinCounterWindow(Set<String> learned, long hurtTick, long pressTick) {
        long delta = pressTick - hurtTick;
        return delta >= 0L && delta <= counterWindowTicks(learned);
    }

    /** 盾势叠层后的层数（钳到 0～{@value #SHIELD_STANCE_MAX_STACKS}）。 */
    public static int shieldStacksAfterGain(int current, int gained) {
        int next = Math.max(0, current) + Math.max(0, gained);
        return Math.min(SHIELD_STANCE_MAX_STACKS, next);
    }

    /** 盾牌反击伤害倍率：荆棘盾击让每层盾势 +25%（没有该节点时恒为 1.0）。 */
    public static double counterDamageMultiplier(Set<String> learned, int shieldStacks) {
        if (!hasThornShieldBash(learned)) {
            return 1.0D;
        }
        int stacks = Math.max(0, Math.min(SHIELD_STANCE_MAX_STACKS, shieldStacks));
        return 1.0D + THORN_COUNTER_PER_STACK_BONUS * stacks;
    }

    /** 荆棘盾击伤害 = 攻击力 × 0.8 + 护甲 × 0.4（负数按 0 处理）。 */
    public static double thornBashDamage(double attack, double armor) {
        return Math.max(0.0D, attack) * THORN_BASH_ATK_RATIO
                + Math.max(0.0D, armor) * THORN_BASH_ARMOR_RATIO;
    }

    /** 分担痛楚：剑士承接的伤害量（队友那一侧被扣掉的等量）。 */
    public static double sharePainDamage(double amount) {
        return Math.max(0.0D, amount) * SHARE_PAIN_RATIO;
    }

    /** 壁垒誓约给一个目标加的吸收盾 = 当前盾势 × 4（层数钳到 0～5）。 */
    public static double bulwarkShieldPerStack(int shieldStacks) {
        int stacks = Math.max(0, Math.min(SHIELD_STANCE_MAX_STACKS, shieldStacks));
        return stacks * BULWARK_VOW_SHIELD_PER_STACK;
    }

    /** 壁垒誓约 / 不动要塞期间的减伤后伤害（壁垒 30%，不动要塞不减伤只加甲）。 */
    public static double afterBulwarkReduction(boolean inBulwarkVowAura, double amount) {
        double base = Math.max(0.0D, amount);
        return inBulwarkVowAura ? base * (1.0D - BULWARK_VOW_DR) : base;
    }

    /** 不动要塞盾反的破甲额外伤害：按目标护甲被无视的那一截折算。 */
    public static double fortressArmorPierce(double reflected, double armorValue) {
        double base = Math.max(0.0D, reflected);
        double armor = Math.max(0.0D, armorValue);
        return base * armor * ARMOR_PER_POINT_REDUCTION * FORTRESS_ARMOR_IGNORE;
    }

    // ==================================================================
    // 剑势 / 决斗流
    // ==================================================================

    public static boolean hasPreciseParry(Set<String> learned) {
        return hasNode(learned, SkillNode.PRECISE_PARRY);
    }

    public static boolean hasSwordHeartClarity(Set<String> learned) {
        return hasNode(learned, SkillNode.SWORD_HEART_CLARITY);
    }

    public static boolean hasSteelBreakerDuel(Set<String> learned) {
        return hasNode(learned, SkillNode.STEEL_BREAKER_DUEL);
    }

    public static boolean hasPressAdvantage(Set<String> learned) {
        return hasNode(learned, SkillNode.PRESS_ADVANTAGE);
    }

    public static boolean hasStanceBreakerThrust(Set<String> learned) {
        return hasNode(learned, SkillNode.STANCE_BREAKER_THRUST);
    }

    public static boolean hasBladeAftershock(Set<String> learned) {
        return hasNode(learned, SkillNode.BLADE_AFTERSHOCK);
    }

    /** 剑势上限：学了断钢决斗 6 层，否则 5 层。 */
    public static int bladeIntentMaxStacks(Set<String> learned) {
        return hasSteelBreakerDuel(learned) ? BLADE_INTENT_DUEL_MAX : BLADE_INTENT_BASE_MAX;
    }

    /** 剑势衰减时间：学了剑心通明 12 秒，否则 8 秒。 */
    public static int bladeIntentDecayTicks(Set<String> learned) {
        return hasSwordHeartClarity(learned)
                ? BLADE_INTENT_CLARITY_DECAY_TICKS : BLADE_INTENT_BASE_DECAY_TICKS;
    }

    /** 剑势攻击力加成（每层 4%，钳到 0～上限）。 */
    public static double bladeIntentAttackBonus(int stacks) {
        int clamped = Math.max(0, Math.min(BLADE_INTENT_DUEL_MAX, stacks));
        return clamped * BLADE_INTENT_ATK_PER_STACK;
    }

    /** 剑势移速加成（每层 3%，钳到 0～上限）。 */
    public static double bladeIntentSpeedBonus(int stacks) {
        int clamped = Math.max(0, Math.min(BLADE_INTENT_DUEL_MAX, stacks));
        return clamped * BLADE_INTENT_SPD_PER_STACK;
    }

    /** 剑势叠层后的层数（钳到 0～该玩家的上限）。 */
    public static int bladeStacksAfterGain(Set<String> learned, int current, int gained) {
        int next = Math.max(0, current) + Math.max(0, gained);
        return Math.min(bladeIntentMaxStacks(learned), next);
    }

    /** 精准拆招的护甲穿透补伤：按「护甲每点 4% 减伤」中被无视的 40% 折算。 */
    public static double preciseParryArmorPierce(double amount, double armorValue) {
        double base = Math.max(0.0D, amount);
        double armor = Math.max(0.0D, armorValue);
        return base * armor * ARMOR_PER_POINT_REDUCTION * PRECISE_PARRY_ARMOR_IGNORE;
    }

    /** 精准拆招的暴击伤害（×1.5）。 */
    public static double preciseParryCritDamage(double amount) {
        return Math.max(0.0D, amount) * PRECISE_PARRY_CRIT_MULT;
    }

    /** 断钢决斗：对记忆中的同一目标追加 20%。 */
    public static double duelTargetDamage(double amount, boolean sameTarget) {
        double base = Math.max(0.0D, amount);
        return sameTarget ? base * (1.0D + DUEL_TARGET_BONUS) : base;
    }

    /** 破势突刺：窗口内的强化伤害（+50%）。 */
    public static double thrustDamage(double amount) {
        return Math.max(0.0D, amount) * (1.0D + THRUST_DMG_BONUS);
    }

    /** 剑意余波：额外斩击伤害 = 攻击力 × 30%。 */
    public static double aftershockBonusDamage(double attack) {
        return Math.max(0.0D, attack) * AFTERSHOCK_ATK_RATIO;
    }

    /** 剑心澄明缩减后的冷却剩余（最低 0）。 */
    public static long afterClarityCooldown(long remainingTicks) {
        long remaining = Math.max(0L, remainingTicks);
        return Math.round(remaining * (1.0D - CLARITY_CD_REDUCE_RATIO));
    }

    /** 剑心澄明的回血量（5% 最大生命）。 */
    public static double clarityHeal(double maxHealth) {
        return Math.max(0.0D, maxHealth) * CLARITY_HEAL_RATIO;
    }

    /** 压迫优势的回血量（5% 最大生命）。 */
    public static double pressAdvantageHeal(double maxHealth) {
        return Math.max(0.0D, maxHealth) * PRESS_ADVANTAGE_HEAL_RATIO;
    }

    // ==================================================================
    // 通用树
    // ==================================================================

    public static boolean hasParryMastery(Set<String> learned) {
        return hasNode(learned, SkillNode.PARRY_MASTERY);
    }

    public static boolean hasSteadfastStance(Set<String> learned) {
        return hasNode(learned, SkillNode.STEADFAST_STANCE);
    }

    public static boolean hasSwiftLunge(Set<String> learned) {
        return hasNode(learned, SkillNode.SWIFT_LUNGE);
    }

    /** 招架精通：主手是刃类时对伤害的加成（×1.10）。 */
    public static double parryMasteryDamage(boolean mainHandBlade, double amount) {
        double base = Math.max(0.0D, amount);
        return mainHandBlade ? base * (1.0D + PARRY_MASTERY_SWORD_BONUS) : base;
    }

    /** 迅捷突进：命中后 3 秒内的伤害加成（×1.20）。 */
    public static double swiftLungeDamage(boolean windowActive, double amount) {
        double base = Math.max(0.0D, amount);
        return windowActive ? base * (1.0D + SWIFT_LUNGE_BONUS) : base;
    }

    /** 稳固架势：窗口内的减伤后伤害。 */
    public static double afterSteadfastReduction(boolean windowActive, double amount) {
        double base = Math.max(0.0D, amount);
        return windowActive ? base * (1.0D - STEADFAST_DR) : base;
    }
}
