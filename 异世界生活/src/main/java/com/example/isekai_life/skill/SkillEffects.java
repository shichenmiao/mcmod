package com.example.isekai_life.skill;

import com.example.isekai_life.berserker.BerserkerP1Rules;

import java.util.Set;

/**
 * 技能树里「已学节点 → 数值修正」的唯一换算处。零 MC 依赖，可被 selfCheck 直接断言。
 *
 * <p>为什么不把这些乘法散在 {@code BerserkerHandler} 里：一旦散开，「学了什么」和「生效什么」
 * 就会分叉，而这类分叉在游戏里只表现为「数值好像不太对」，查起来极慢。集中在这里之后，
 * selfCheck 可以直接核对「学 IRONHIDE 池上限就是 ×1.10」「学血魔之怒护甲就是 0.40」。</p>
 *
 * <h2>两套并列形态（互斥组 {@code berserker_root}）</h2>
 * <table>
 *   <tr><th>形态</th><th>护甲</th><th>伤害去向</th></tr>
 *   <tr><td>无惧痛苦</td><td>效率 0（全部换血）</td><td>等额回填额外血量池</td></tr>
 *   <tr><td>血魔之怒</td><td>效率 {@value #BLOOD_DEMON_ARMOR_EFFICIENCY}（保留 40%）</td>
 *       <td>造成伤害的 {@value #BLOOD_DEMON_DAMAGE_TO_HEALTH} 转化为生命值</td></tr>
 * </table>
 *
 * <h2>单支节点的数值修正</h2>
 * <table>
 *   <tr><th>节点</th><th>效果</th></tr>
 *   <tr><td>血之淬炼</td><td>单次回填上限 +5 个百分点（0.20 → 0.25）</td></tr>
 *   <tr><td>铁皮</td><td>池上限 ×1.10</td></tr>
 *   <tr><td>痛觉盛宴</td><td>回填系数 ×1.10</td></tr>
 *   <tr><td>二次呼吸</td><td>池上限再 ×1.10（与铁皮叠乘 → ×1.21）</td></tr>
 * </table>
 */
public final class SkillEffects {

    /** 铁皮 / 二次呼吸：池上限倍率。 */
    public static final double POOL_CAP_STEP = 1.10D;
    /** 血之淬炼：单次回填上限的加点（绝对值，加在 0.20 这类比例上）。 */
    public static final double PER_HIT_CAP_STEP = 0.05D;
    /** 痛觉盛宴：回填系数倍率。 */
    public static final double RECOVERY_STEP = 1.10D;

    /**
     * 血魔之怒：护甲效率。
     *
     * <p>0.40 = 「你的护甲值只有 40% 的效率」。挂到 {@code generic.armor} 上的
     * MULTIPLY_TOTAL 修饰器值是 {@code efficiency - 1 = -0.6}，最终护甲 ×0.4。</p>
     */
    public static final double BLOOD_DEMON_ARMOR_EFFICIENCY = 0.40D;

    /** 血魔之怒：造成伤害转化为生命值的比例（50%）。 */
    public static final double BLOOD_DEMON_DAMAGE_TO_HEALTH = 0.50D;

    /**
     * 鲜血代偿：残血时吸血效率的<b>额外</b>倍率上限（+100%）。
     *
     * <p>满血 ×1.0、半血 ×1.5、残血 ×2.0 —— 即「残血时吸血效率翻倍」这句设计的精确落点。
     * 写成 1.0 而不是 2.0，是因为它乘在 {@code 1 + missing × 本值} 上：
     * 若把它写成 2.0，残血会变成 ×3，与需求不符。</p>
     */
    public static final double BLOOD_COMPENSATION_MAX_BONUS = 1.0D;

    /**
     * 猩红残影：血盾上限占最大生命的比例（30%）。
     *
     * <p>超过这个数就不再叠——否则残血高倍率吸血 + 满血溢出会滚成一条无视伤害的护盾，
     * 一场战斗下来等于多出半条命。</p>
     */
    public static final double CRIMSON_SHIELD_CAP_RATIO = 0.30D;

    // ------------------------------------------------------------------
    // 血之狂宴（血魔流第三层，主动技能）
    // 数值口径（用户 2026-11-21 选的 A 档「温和」）：
    //   每 1 秒对每个目标 2 点伤害（10 秒共 20 点/目标）
    //   自身回复「实际伤害 × 50%」，且吃鲜血代偿的残血倍率
    //   冷却 60 秒，无额外消耗
    // ------------------------------------------------------------------

    /** 持续时间：200 tick = 10 秒。 */
    public static final int BLOOD_FEAST_DURATION_TICKS = 200;
    /** 作用半径：5 格。 */
    public static final double BLOOD_FEAST_RADIUS = 5.0D;
    /** 结算间隔：20 tick = 1 秒。 */
    public static final int BLOOD_FEAST_INTERVAL_TICKS = 20;
    /** 每次结算对每个目标的基础伤害。 */
    public static final double BLOOD_FEAST_DAMAGE = 2.0D;
    /** 吸血比例（沿用血魔之怒的 50%）。 */
    public static final double BLOOD_FEAST_HEAL_RATIO = 0.50D;
    /** 冷却：1200 tick = 60 秒。 */
    public static final int BLOOD_FEAST_COOLDOWN_TICKS = 1200;

    // ------------------------------------------------------------------
    // 血液沸腾（血魔流第四层，主动技能）
    // 口径：30 秒内所有吸血 → 等量真实伤害，打给该次吸血的目标；冷却 60 秒且从状态结束后计时。
    // ------------------------------------------------------------------

    /** 持续时间：600 tick = 30 秒。 */
    public static final int BLOOD_BOILING_DURATION_TICKS = 600;
    /** 冷却：1200 tick = 60 秒（在状态结束之后才开始走）。 */
    public static final int BLOOD_BOILING_COOLDOWN_TICKS = 1200;

    /** 是否学了「血液沸腾」。 */
    public static boolean hasBloodBoiling(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.BLOOD_BOILING.id());
    }

    /**
     * 血液沸腾：把「原始吸血量」等额转成真实伤害。
     *
     * <p>取<b>原始吸血量</b>（{@code BerserkerHandler} 里算出的 heal，尚未受生命上限钳制），
     * 不是「实际回复量」——否则满血时回复为 0、技能变成空转（详见 {@code SkillNode.BLOOD_BOILING} 的注释）。</p>
     *
     * @return 要打出的真实伤害；没学或没有吸血时返回 0
     */
    public static double bloodBoilingTrueDamage(Set<String> learned, double healAmount) {
        if (!hasBloodBoiling(learned) || healAmount <= 0.0D) {
            return 0.0D;
        }
        return healAmount;
    }

    // ------------------------------------------------------------------
    // 生命养料（血魔流第五层，被动）
    // 口径：血液沸腾期间每击杀一个生物，恢复自身最大生命的 5%。
    // ------------------------------------------------------------------

    /** 每次击杀回复的最大生命比例（5%）。 */
    public static final double LIFE_NOURISHMENT_HEAL_RATIO = 0.05D;

    /** 是否学了「生命养料」。 */
    public static boolean hasLifeNourishment(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.LIFE_NOURISHMENT.id());
    }

    /**
     * 一次击杀给多少治疗：{@code 最大生命 × 5%}。
     *
     * <p>按<b>最大生命</b>算而不是当前生命：否则残血时越回越少，与「养料」的定位相反。
     * 不在这里取整——{@code LivingEntity#heal} 会自己钳到生命上限，取整只会在 1 点/秒的
     * 大血量场景里造出台阶（40 点血条每次 2 点，取整后 39 点会变 1 点，差一倍）。</p>
     *
     * @param maxHealth 玩家最大生命
     * @return 应回复的生命值；最大生命非法时返回 0
     */
    public static double lifeNourishmentHeal(float maxHealth) {
        return maxHealth <= 0.0F ? 0.0D : (double) maxHealth * LIFE_NOURISHMENT_HEAL_RATIO;
    }

    /** 是否学了「血之狂宴」。 */
    public static boolean hasBloodFeast(Set<String> learned) {        return learned != null && learned.contains(SkillNode.BLOOD_FEAST.id());
    }

    /**
     * 血之狂宴一次结算的总伤害（对单个目标）。
     *
     * <p>写成方法而不是直接读常量：以后要给「每层血盾 +伤害」之类的加成时，
     * 只改这里，handler 与断言都不用动。</p>
     */
    public static double bloodFeastDamage() {
        return BLOOD_FEAST_DAMAGE;
    }

    /** 10 秒内对单个目标的伤害上限（10 次 × 2 点 = 20），断言与 tooltip 共用。 */
    public static double bloodFeastTotalDamage() {
        return BLOOD_FEAST_DAMAGE * (BLOOD_FEAST_DURATION_TICKS / BLOOD_FEAST_INTERVAL_TICKS);
    }

    /**
     * 一次结算里「由实际伤害换来的治疗量」——<b>仅用于 tooltip 与断言的口径说明</b>。
     *
     * <p>实际回血由 {@code BerserkerHandler.grantRecovery} 执行（它是 LivingDamageEvent 的监听者），
     * 所以这里不要被当成第二条回血路径调用，否则同一份伤害会被结算两次。
     * 保留它是因为断言需要一条「公式上应得多少」的参照。</p>
     */
    public static double bloodFeastHeal(Set<String> learned, double actualDamage, float health, float maxHealth) {
        if (!hasBloodFeast(learned) || actualDamage <= 0.0D) {
            return 0.0D;
        }
        return actualDamage * BLOOD_FEAST_HEAL_RATIO
                * bloodCompensationMultiplier(learned, health, maxHealth);
    }

    /**
     * 效果剩余时长里还该结算几次（用于断言「10 秒正好 10 次」）。
     *
     * <p>handler 的触发条件是 {@code duration % INTERVAL == 0}：200 → 20 一共 10 个整点，
     * 所以效果结束时正好结算 10 次，不会多一次也不会少一次。</p>
     */
    public static int bloodFeastSettlements(int remainingTicks) {
        if (remainingTicks <= 0) {
            return 0;
        }
        return remainingTicks / BLOOD_FEAST_INTERVAL_TICKS;
    }

    // ------------------------------------------------------------------
    // 刺客 · 暗杀专家（0.3）
    // 数值全部集中在这里，界面代码不出现任何魔数。
    // ------------------------------------------------------------------

    /** 刺客：护甲只发挥 20% 的效力。 */
    public static final double ASSASSIN_ARMOR_EFFICIENCY = 0.20D;
    /** 刺客：潜行时的移动速度加成（+50%）。 */
    public static final double ASSASSIN_SNEAK_SPEED_BONUS = 0.50D;
    /** 刺客：处决 boss 时的攻击力倍率（3 倍）。 */
    public static final double ASSASSIN_EXECUTION_DAMAGE_MULTIPLIER = 3.0D;

    /**
     * 刺客「灾兆群袭」：每把飞刀的伤害倍率（攻击力 × 2）。
     *
     * <p>口径与其它处决数值一致：都是「玩家当前攻击力 × 倍率」的乘法，不吃暴击/易伤之外的额外系数。
     * 与死兆的加算易伤（{@code 1 + 0.5×层数}）是两回事——两者互斥，不会同时在身上。</p>
     */
    public static final double ASSASSIN_CALAMITY_DAMAGE_MULTIPLIER = 2.0D;

    /**
     * 刺客「极限切割」：显形处决的<b>正常</b>处决倍率（招架成功 / 完美招架时打到这个数）。
     *
     * <p>与 boss 处决同一个量纲（攻击力 × 3），这样「正常处决伤害」在整条刺客线上只有一份口径；
     * 显形处决默认只打一半（{@link #ASSASSIN_EXTREME_SLASH_HALF_DAMAGE_MULTIPLIER}）。</p>
     */
    public static final double ASSASSIN_EXTREME_SLASH_DAMAGE_MULTIPLIER = ASSASSIN_EXECUTION_DAMAGE_MULTIPLIER;

    /**
     * 刺客「极限切割」：显形处决未招架时的<b>半额</b>倍率（3.0 的一半）。
     *
     * <p>单独写成常量而不是在运行时除以 2：断言可以直接钉住「半额 = 1.5」，
     * 以后有人改正常倍率却忘了改半额时，这条会先红。</p>
     */
    public static final double ASSASSIN_EXTREME_SLASH_HALF_DAMAGE_MULTIPLIER =
            ASSASSIN_EXTREME_SLASH_DAMAGE_MULTIPLIER / 2.0D;

    /** 刺客是否学了大招（暗杀专家）。 */
    public static boolean hasAssassinationExpert(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.ASSASSINATION_EXPERT.id());
    }

    /**
     * 刺客是否学了「灾兆群袭」（决定「对非 boss 的处决」是否改走飞刀群袭）。
     *
     * <p>走 {@link SkillTreeRules#normalise}：它和死兆同属互斥组 {@code assassin_execution}，
     * 手改存档导致两个都「学过」时，必须按枚举顺序稳定只认一个（死兆在前），
     * 不能出现「既叠易伤又改飞刀」两套同时生效。</p>
     */
    public static boolean hasCalamitySwarm(Set<String> learned) {
        return learned != null
                && SkillTreeRules.normalise(learned).contains(SkillNode.CALAMITY_SWARM.id());
    }

    /**
     * 刺客是否学了「极限切割」（显形状态下的半额处决 + 0.7 秒招架窗口）。
     *
     * <p>这里<b>不走</b> {@link SkillTreeRules#normalise}：极限切割不在任何互斥组里
     * （用户口径：选死兆或选灾兆群袭都能学），所以「学过就是学过」，没有要在脏数据里
     * 二选一的对象。走 normalise 反而会让「极限切割与某条分支冲突」的误会重新长出来。</p>
     */
    public static boolean hasExtremeSlash(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.EXTREME_SLASH.id());
    }

    /** 刺客的护甲效率：学了暗杀专家是 0.20，否则 1.0（不受影响）。 */
    public static double assassinArmorEfficiency(Set<String> learned) {
        return hasAssassinationExpert(learned) ? ASSASSIN_ARMOR_EFFICIENCY : 1.0D;
    }

    /** 潜行移速加成：学了暗杀专家才有。 */
    public static double assassinSneakSpeedBonus(Set<String> learned) {
        return hasAssassinationExpert(learned) ? ASSASSIN_SNEAK_SPEED_BONUS : 0.0D;
    }

    /** 狂战士当前吃哪一套效果。三者互斥，同一时刻只可能有一个。 */
    public enum Mode {
        /** 没有生效中的形态：护甲正常、不吸血、不换血。 */
        NONE,
        /** 无惧痛苦：护甲全部换成额外血量池。 */
        ARMOR_TO_POOL,
        /** 血魔之怒：护甲保留 40%，伤害的 50% 回血。 */
        BLOOD_DEMON
    }

    /**
     * 一次换算出来的池子修正值。
     *
     * @param poolCapMultiplier  乘在 {@code poolPerArmor} 上的倍率
     * @param recoveryMultiplier 乘在 {@code recoveryRatio} 上的倍率
     * @param perHitCapBonus     加在 {@code perHitPoolCapRatio} 上的绝对值
     */
    public record Modifiers(double poolCapMultiplier, double recoveryMultiplier, double perHitCapBonus) {

        /** 什么都没学时的单位元。 */
        public static final Modifiers NONE = new Modifiers(1.0D, 1.0D, 0.0D);
    }

    private SkillEffects() {
    }

    public static Modifiers modifiers(Set<String> learned) {
        if (learned == null || learned.isEmpty()) {
            return Modifiers.NONE;
        }
        // 互斥冲突的脏数据按「先学的留下」处理，效果不能出现两条分支同时生效
        Set<String> effective = SkillTreeRules.normalise(learned);

        double poolCap = 1.0D;
        double recovery = 1.0D;
        double perHit = 0.0D;

        if (effective.contains(SkillNode.BLOOD_TEMPERING.id())) {
            perHit += PER_HIT_CAP_STEP;
        }
        if (effective.contains(SkillNode.IRONHIDE.id())) {
            poolCap *= POOL_CAP_STEP;
        }
        if (effective.contains(SkillNode.PAIN_FEAST.id())) {
            recovery *= RECOVERY_STEP;
        }
        if (effective.contains(SkillNode.SECOND_WIND.id())) {
            poolCap *= POOL_CAP_STEP;
        }
        return new Modifiers(poolCap, recovery, perHit);
    }

    /**
     * 当前生效的形态。
     *
     * <p>两个根节点在同一个互斥组里，正常流程只可能学到一个；脏数据（手改存档）由
     * {@link SkillTreeRules#normalise} 按枚举顺序取先学的那个——「无惧痛苦」排在前面，
     * 所以脏数据会稳定落到换血形态，而不是两套效果同时开。</p>
     */
    public static Mode mode(Set<String> learned) {
        Set<String> effective = SkillTreeRules.normalise(learned);
        if (effective.contains(SkillNode.UNBREAKABLE.id())) {
            return Mode.ARMOR_TO_POOL;
        }
        if (effective.contains(SkillNode.BLOOD_DEMON_WRATH.id())) {
            return Mode.BLOOD_DEMON;
        }
        return Mode.NONE;
    }

    /**
     * 护甲最终效率（1.0 = 不受影响）。
     *
     * <p>换血形态是 0（护甲全部变成池子），血魔之怒是 0.40，其余 1.0。
     * 这个数是 {@code BerserkerHandler} 挂/摘护甲修饰器的唯一依据。</p>
     */
    public static double armorEfficiency(Set<String> learned) {
        return switch (mode(learned)) {
            case ARMOR_TO_POOL -> 0.0D;
            case BLOOD_DEMON -> BLOOD_DEMON_ARMOR_EFFICIENCY;
            case NONE -> 1.0D;
        };
    }

    /** 造成伤害转化为生命值的比例（只有血魔之怒有，其余 0）。 */
    public static double damageToHealthRatio(Set<String> learned) {
        return mode(learned) == Mode.BLOOD_DEMON ? BLOOD_DEMON_DAMAGE_TO_HEALTH : 0.0D;
    }

    /** 「护甲换血」是否生效：等价于当前形态是 {@link Mode#ARMOR_TO_POOL}。 */
    public static boolean hasRoot(Set<String> learned) {
        return mode(learned) == Mode.ARMOR_TO_POOL;
    }

    // ------------------------------------------------------------------
    // 狂战士 · 血魔流派
    // ------------------------------------------------------------------

    /** 是否学了「鲜血代偿」。 */
    public static boolean hasBloodCompensation(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.BLOOD_COMPENSATION.id());
    }

    /**
     * 鲜血代偿：按「已损失生命比例」返回吸血倍率（1.0 ~ 2.0）。
     *
     * <p>公式：{@code 1 + clamp(1 - health/maxHealth, 0, 1) × }{@value #BLOOD_COMPENSATION_MAX_BONUS}。
     * 满血 → 1.0（不加强），半血 → 1.5，残血 → 2.0（翻倍）。</p>
     *
     * <p><b>只在血魔之怒形态下生效</b>：脏存档里可能同时存在「无惧痛苦 + 鲜血代偿」，
     * 那时 {@link #mode} 会归一到换血形态、根本不走吸血分支；这里再判一次形态，
     * 是为了让 {@code bloodCompensationMultiplier} 单独被调用时也不会给出「换血形态也翻倍吸血」的错误结论。</p>
     *
     * <p>不取整：本体「狂战士」被动按 1% 粒度取整只为界面数字稳定，这里是乘在吸血量上的实数，
     * 取整会在满血/残血交界处产生 1% 的台阶，收益曲线不平滑。</p>
     */
    public static double bloodCompensationMultiplier(Set<String> learned, float health, float maxHealth) {
        if (mode(learned) != Mode.BLOOD_DEMON || !hasBloodCompensation(learned) || maxHealth <= 0.0F) {
            return 1.0D;
        }
        double missing = 1.0D - (double) health / (double) maxHealth;
        if (missing < 0.0D) {
            missing = 0.0D;
        } else if (missing > 1.0D) {
            missing = 1.0D;
        }
        return 1.0D + missing * BLOOD_COMPENSATION_MAX_BONUS;
    }

    /** 是否学了「猩红残影」（血盾）。 */
    public static boolean hasCrimsonAfterimage(Set<String> learned) {
        return learned != null && learned.contains(SkillNode.CRIMSON_AFTERIMAGE.id());
    }

    /**
     * 是否学了「猩红共鸣」（血魔流 B2，P1）。
     *
     * <p>走 {@link SkillTreeRules#normalise}：它与「血液沸腾」同属互斥组
     * {@code berserker_blood_branch}，手改存档导致两个都「学过」时必须按枚举顺序稳定
     * 只认一个。否则会出现「既吃 50% 血盾上限、又保留沸腾」两套同时生效。</p>
     */
    public static boolean hasCrimsonResonance(Set<String> learned) {
        return learned != null
                && SkillTreeRules.normalise(learned).contains(SkillNode.CRIMSON_RESONANCE.id());
    }

    /** 血盾上限（= 最大生命 × 30%）。 */
    public static double crimsonShieldCap(float maxHealth) {
        return maxHealth <= 0.0F ? 0.0D : (double) maxHealth * CRIMSON_SHIELD_CAP_RATIO;
    }

    /**
     * 血盾上限（按已学节点）：学了「猩红共鸣」是 50%，否则沿用 30%。
     *
     * <p>⚠ 旧签名 {@link #crimsonShieldCap(float)} 必须保持 30% 不动：命令层
     * {@code /isekai state} 与既有断言用的是「未学共鸣」的基准值。要按节点算请走这个重载。</p>
     *
     * @param learned   已学节点 id；{@code null} 等同没学
     * @param maxHealth 最大生命
     */
    public static double crimsonShieldCap(Set<String> learned, float maxHealth) {
        if (maxHealth <= 0.0F) {
            return 0.0D;
        }
        double ratio = hasCrimsonResonance(learned)
                ? BerserkerP1Rules.CRIMSON_RESONANCE_SHIELD_CAP_RATIO
                : CRIMSON_SHIELD_CAP_RATIO;
        return (double) maxHealth * ratio;
    }

    /**
     * 猩红残影：这一次吸血的<b>溢出量</b>能转成多少血盾。
     *
     * <p>溢出 = 治疗量 − 缺口（缺口 = 最大生命 − 当前生命）。满血时缺口 0，全部溢出；
     * 掉一半血时缺口等于治疗量，溢出 0。再按「上限 30% − 当前盾」夹一道。</p>
     *
     * <p>抽成纯函数是为了能被 selfCheck 直接钉住：满血全转、掉血不转、到顶不加、非血魔形态不生效。
     * 这些边界在游戏里各要造一次状态才能看到，写成断言一秒验证。</p>
     *
     * @param healAmount    本次吸血的原始治疗量（未受生命上限钳制）
     * @param health        治疗<b>前</b>的生命值
     * @param maxHealth     最大生命
     * @param currentShield 当前血盾值（原版 absorption）
     * @return 应增加的血盾量；0 表示没有溢出 / 没学 / 不是血魔形态 / 盾已满
     */
    public static double crimsonShieldGain(Set<String> learned, double healAmount,
                                           float health, float maxHealth, double currentShield) {
        if (!hasCrimsonAfterimage(learned) || mode(learned) != Mode.BLOOD_DEMON || maxHealth <= 0.0F) {
            return 0.0D;
        }
        double missing = Math.max(0.0D, (double) maxHealth - (double) health);
        double overflow = healAmount - missing;
        if (overflow <= 0.0D) {
            return 0.0D;
        }
        double room = crimsonShieldCap(learned, maxHealth) - currentShield;
        if (room <= 0.0D) {
            return 0.0D;
        }
        return Math.min(overflow, room);
    }
}
