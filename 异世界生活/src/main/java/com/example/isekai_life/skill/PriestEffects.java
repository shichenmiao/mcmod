package com.example.isekai_life.skill;

import java.util.Set;

/**
 * 牧师两条流派的数值口径。零 MC 依赖，{@code selfCheck} 直接跑。
 *
 * <h2>「法术」的口径</h2>
 * 只认「新生魔艺」（Ars Nouveau）：它的法术解析会走
 * {@code EffectResolveEvent.Pre}（每个效果部件结算前）与 {@code SpellDamageEvent}（法术伤害落地前），
 * 两个入口都在服务端、都拿得到施法者。其它模组的技能一律不算「法术」——
 * 这是用户口径「法术标准以新生魔艺为准」的字面落点，也是唯一能一致判定的口径。
 *
 * <h2>治愈流派（{@code priest_healing}）</h2>
 * <table>
 *   <tr><th>项</th><th>值</th></tr>
 *   <tr><td>治疗法术效力</td><td>×{@value #HEAL_POWER_MULTIPLIER}（+50%）</td></tr>
 *   <tr><td>伤害法术伤害</td><td>×{@value #HEAL_PATH_DAMAGE_MULTIPLIER}（−80%）</td></tr>
 * </table>
 *
 * <h2>伤害流派（{@code priest_damage}）</h2>
 * <table>
 *   <tr><th>项</th><th>值</th></tr>
 *   <tr><td>治疗法术</td><td>不再治疗，改为对同一目标造成等量伤害</td></tr>
 *   <tr><td>法术伤害</td><td>伤害的 {@value #DAMAGE_SHARE_TO_TEAMMATES} 治疗
 *       {@value #TEAMMATE_RADIUS} 格内的其他玩家</td></tr>
 * </table>
 *
 * <h2>P2-3：两棵后端树 + 一棵通用树</h2>
 * 本版在两条流派根之后各接了一串后端节点（光牧 5 个、暗牧 6 个），另加通用树 3 个。
 * 这一层只放<b>纯数值与纯函数</b>，运行期行为（事件挂载、吸收盾、DoT 巡检、V 键大招）
 * 全在 {@link PriestHandler}；{@code selfCheck} 因此能在没有任何 Minecraft 类的情况下
 * 把下面每一条口径钉死。
 *
 * <p>⚠ 三条口径上容易写错的边界，改数值前先读：</p>
 * <ol>
 *   <li><b>圣盾（圣光庇护）的 25% 上限是「总盾量」上限，不是「单次增量」上限</b>——
 *       已经顶着盾再吃溢出治疗时，只能补到剩余空间（见 {@link #holyAegisShieldGain}）；</li>
 *   <li><b>亡灵是治愈流派的翻盘点</b>：普通目标吃 −80%，亡灵不但不吃惩罚，还额外 ×1.5
 *       （见 {@link #spellDamageAgainst}）——这条不写进 {@code spellDamage} 是为了让旧口径
 *       （{@code SchoolChecks} 钉住的 {@code spellDamage}）保持一字不变；</li>
 *   <li><b>痛楚诅咒的跳伤只按层数算，不按施法者攻击力算</b>：每层 1.5、最多 5 层 = 7.5/跳，
 *       领域里跳频翻倍（每 0.5 秒）而不是伤害翻倍——两条倍率同时给会让暗牧单体直接超模。</li>
 * </ol>
 */
public final class PriestEffects {
    public static long cooldownTicks(int ticks, double multiplier) {
        return Math.max(1L, Math.round(ticks * multiplier));
    }


    /** 治愈流派：治疗效力倍率（1.5 = +50%）。 */
    public static final double HEAL_POWER_MULTIPLIER = 1.5D;
    /** 治愈流派：伤害法术倍率（0.2 = −80%）。 */
    public static final double HEAL_PATH_DAMAGE_MULTIPLIER = 0.2D;

    /** 伤害流派：法术伤害转队友治疗的比例（50%）。 */
    public static final double DAMAGE_SHARE_TO_TEAMMATES = 0.5D;
    /** 伤害流派：队友治疗的半径（格）。 */
    public static final double TEAMMATE_RADIUS = 8.0D;

    /** 新生魔艺里「治疗」效果部件的注册名（{@code ars_nouveau:glyph_heal}）。 */
    public static final String ARS_HEAL_GLYPH = "glyph_heal";

    // ==================================================================
    // P2-3 · 全职业共通代价
    //
    // 牧师的定位是「穿布甲的治疗/输出位」，两条流派都要背这个代价：
    // 只要学了任意一条流派，护甲效率就只有一半（相当于把铁甲的减伤砍半）。
    // 口径放在这里而不是 Handler 里，是因为它同时被技能树界面的说明文案引用。
    // ==================================================================

    /** 牧师护甲效率：学了任意流派后只发挥 50%（{@code MULTIPLY_TOTAL} 上挂 −0.50）。 */
    public static final double PRIEST_ARMOR_EFFICIENCY = 0.50D;

    // ==================================================================
    // P2-3 · 光牧（治愈流派后端）
    // ==================================================================

    /**
     * 治愈流派对亡灵的圣光法伤倍率（1.5 = +50%）。
     *
     * <p>为什么需要这一条：治愈流派的伤害法术本来 ×0.2（−80%），碰到亡灵时若仍按 −80%，
     * 光牧在亡灵副本里等于完全没有输出手段（连自保都做不到）。所以亡灵是<b>唯一豁免</b>：
     * 不但不吃惩罚，还额外 +50%。</p>
     */
    public static final double UNDEAD_HOLY_DAMAGE_MULT = 1.50D;

    /** 圣恩：治疗溅射半径额外 +3 格。 */
    public static final double SACRED_GRACE_RADIUS_BONUS = 3.0D;
    /** 圣恩：牧师自身获得急迫 I + 速度 I 的时长（100 tick = 5 秒）。 */
    public static final int SACRED_GRACE_BUFF_TICKS = 100;

    /** 圣盾（圣光庇护）：溢出治疗转吸收盾的总量上限 = 最大生命的 25%。 */
    public static final double HOLY_AEGIS_SHIELD_CAP_RATIO = 0.25D;
    /** 圣盾：吸收盾存活时长（300 tick = 15 秒），到点衰减清零。 */
    public static final int HOLY_AEGIS_DURATION_TICKS = 300;

    /** 神圣干预：护佑半径（格）——半径内的友军一并获得减伤。 */
    public static final double DIVINE_INTERVENTION_RADIUS = 10.0D;
    /** 神圣干预：持续时间（80 tick = 4 秒）。 */
    public static final int DIVINE_INTERVENTION_TICKS = 80;
    /** 神圣干预：减伤比例（50%）。 */
    public static final double DIVINE_INTERVENTION_DR = 0.50D;
    /** 神圣干预：冷却（1200 tick = 60 秒）。 */
    public static final int DIVINE_INTERVENTION_CD_TICKS = 1200;

    /** 光辉祝福：一次最多净化几个负面效果（2 个）。 */
    public static final int RADIANT_BLESSING_CLEANSE_MAX = 2;
    /** 光辉祝福：力量 II + 抗性 I + 速度 I 的时长（160 tick = 8 秒）。 */
    public static final int RADIANT_BLESSING_BUFF_TICKS = 160;

    /** 圣光洗礼：友军治疗半径（12 格）。 */
    public static final double HOLY_BAPTISM_RADIUS = 12.0D;
    /** 圣光洗礼：友军回复「已损生命」的比例（40%）。 */
    public static final double HOLY_BAPTISM_HEAL_MISSING_RATIO = 0.40D;
    /** 圣光洗礼：敌人致盲/击退半径（8 格）。 */
    public static final double HOLY_BAPTISM_ENEMY_RADIUS = 8.0D;
    /** 圣光洗礼：失明时长（60 tick = 3 秒）。 */
    public static final int HOLY_BAPTISM_BLIND_TICKS = 60;
    /** 圣光洗礼：冷却（1100 tick = 55 秒）。 */
    public static final int HOLY_BAPTISM_CD_TICKS = 1100;

    // ==================================================================
    // P2-3 · 暗牧（伤害流派后端）
    // ==================================================================

    /** 狂信之血：暗牧法术伤害的 25% 自愈。 */
    public static final double ZEALOUS_SELF_LIFESTEAL = 0.25D;
    /** 狂信之血：暗牧法术伤害 +15%。 */
    public static final double ZEALOUS_DMG_BONUS = 0.15D;
    /** 狂信之血：暗牧法力消耗 −15%。 */
    public static final double ZEALOUS_MANA_REDUCE = 0.15D;

    /** 痛楚诅咒：最大层数（5 层）。 */
    public static final int CURSE_MAX_STACKS = 5;
    /** 痛楚诅咒：持续时间（160 tick = 8 秒）。 */
    public static final int CURSE_DURATION_TICKS = 160;
    /** 痛楚诅咒：每层每跳的伤害（1.5）。跳伤 = 层数 × 这个值。 */
    public static final double CURSE_DMG_PER_STACK = 1.5D;
    /** 痛楚诅咒：域外跳伤间隔（20 tick = 1 秒）。 */
    public static final int CURSE_BASE_INTERVAL_TICKS = 20;
    /** 痛楚诅咒：绝望领域内的跳伤间隔（10 tick = 0.5 秒，跳频翻倍）。 */
    public static final int CURSE_DOMAIN_INTERVAL_TICKS = 10;

    /** 亵渎烙印：带诅咒的目标受到伤害 +15%。 */
    public static final double PROFANE_BRAND_VULN = 0.15D;
    /** 亵渎烙印：死亡传染半径（5 格）。 */
    public static final double PROFANE_BRAND_SPREAD_RADIUS = 5.0D;
    /** 亵渎烙印：死亡时最多传染给几个敌人（2 个）。 */
    public static final int PROFANE_BRAND_SPREAD_MAX = 2;

    /** 绝望领域：半径（8 格）。 */
    public static final double DOMAIN_DESPAIR_RADIUS = 8.0D;
    /** 绝望领域：持续时间（160 tick = 8 秒）。 */
    public static final int DOMAIN_DESPAIR_TICKS = 160;
    /** 绝望领域：域内敌人受到的全来源伤害 +30%。 */
    public static final double DOMAIN_DESPAIR_ALL_DMG_BONUS = 0.30D;
    /** 绝望领域：冷却（1000 tick = 50 秒）。 */
    public static final int DOMAIN_DESPAIR_CD_TICKS = 1000;

    /** 异端审判：治疗转伤害的倍率（150%）。 */
    public static final double HERETIC_INQUISITION_MULT = 1.50D;
    /** 异端审判：审判易伤时长（160 tick = 8 秒）。 */
    public static final int HERETIC_VULN_TICKS = 160;
    /** 异端审判：目标受到伤害 +30%。 */
    public static final double HERETIC_VULN_BONUS = 0.30D;

    /** 狂热献祭：施放时扣除当前生命的比例（20%），至少留 1 点。 */
    public static final double FANATIC_SACRIFICE_HP_COST = 0.20D;
    /** 狂热献祭：持续时间（160 tick = 8 秒）。 */
    public static final int FANATIC_SACRIFICE_TICKS = 160;
    /** 狂热献祭：暗牧法术伤害 +45%。 */
    public static final double FANATIC_SACRIFICE_DMG_BONUS = 0.45D;
    /** 狂热献祭：目标受到伤害 +25%（挂给被命中的目标）。 */
    public static final double FANATIC_SACRIFICE_VULN = 0.25D;
    /** 狂热献祭：冷却（900 tick = 45 秒）。 */
    public static final int FANATIC_SACRIFICE_CD_TICKS = 900;

    // ==================================================================
    // P2-3 · 牧师通用树
    // ==================================================================

    /** 法力虔诚：法力上限 +25%。 */
    public static final double MANA_DEVOTION_MAX_BONUS = 0.25D;
    /** 法力虔诚：法力回复 +20%。 */
    public static final double MANA_DEVOTION_REGEN_BONUS = 0.20D;
    /** 殉道决心：生命低于这个比例（40%）时触发减耗。 */
    public static final double MARTYR_HP_THRESHOLD = 0.40D;
    /** 殉道决心：殉道状态下的法力消耗 −30%。 */
    public static final double MARTYR_MANA_REDUCE = 0.30D;
    /** 共鸣咏唱：治疗/领域半径 +25%。 */
    public static final double RESONANCE_RADIUS_BONUS = 0.25D;
    /** 共鸣咏唱：法术伤害 +10%。 */
    public static final double RESONANCE_DMG_BONUS = 0.10D;

    /** 牧师当前处于哪条流派。 */
    public enum School {
        /** 没有流派。 */
        NONE,
        /** 治愈流派。 */
        HEALING,
        /** 伤害流派。 */
        DAMAGE
    }

    private PriestEffects() {
    }

    /** 当前流派（互斥脏数据按枚举顺序归一到治愈流派）。 */
    public static School school(Set<String> learned) {
        if (learned == null || learned.isEmpty()) {
            return School.NONE;
        }
        Set<String> effective = SkillTreeRules.normalise(learned);
        if (effective.contains(SkillNode.PRIEST_HEALING.id())) {
            return School.HEALING;
        }
        if (effective.contains(SkillNode.PRIEST_DAMAGE.id())) {
            return School.DAMAGE;
        }
        return School.NONE;
    }

    public static boolean hasHealing(Set<String> learned) {
        return school(learned) == School.HEALING;
    }

    public static boolean hasDamage(Set<String> learned) {
        return school(learned) == School.DAMAGE;
    }

    /**
     * 这个效果部件是不是「治疗法术」。
     *
     * <p>只比注册名，不看类名：新生魔艺的效果部件是一个单例注册表，类名随时可能被上游重命名，
     * 而 {@code glyph_heal} 是它自己的资源 ID，改动等于破坏存档，基本不会变。</p>
     */
    public static boolean isHealingGlyph(String registryPath) {
        return registryPath != null && ARS_HEAL_GLYPH.equals(registryPath);
    }

    /**
     * 这个效果部件算不算「伤害法术」。
     *
     * <p>判定交给调用方（它拿得到 {@code IDamageEffect} 这个接口），这里只排除治疗：
     * 新生魔艺的治疗部件本身也实现了 {@code IDamageEffect}（对亡灵造成伤害），
     * 若不排除，治愈流派的「伤害 −80%」会把治疗法术一起压掉。</p>
     *
     * @param damageEffect 部件是否实现了 {@code IDamageEffect}
     * @param healingGlyph 部件是不是治疗法术
     */
    public static boolean isDamageSpell(boolean damageEffect, boolean healingGlyph) {
        return damageEffect && !healingGlyph;
    }

    /** 治愈流派下，这次治疗实际生效多少（{@code baseHeal} 是新生魔艺自己算出来的量）。 */
    public static double healedAmount(Set<String> learned, double baseHeal) {
        if (baseHeal <= 0.0D || !hasHealing(learned)) {
            return baseHeal;
        }
        return healedAmountForHealingSchool(baseHeal);
    }

    /**
     * 治愈流派的治疗倍率（不判流派、不判正负）。
     *
     * <p>给它单独一个入口是给「治疗落地」那条路用的：那个时刻手里只有被治疗的目标，
     * 拿不到施法者，但「是谁施的法」在标记时就已经确定了（只有治愈流派牧师会打标记），
     * 所以这里直接按倍率放大即可。</p>
     */
    public static double healedAmountForHealingSchool(double baseHeal) {
        return Math.max(0.0D, baseHeal) * HEAL_POWER_MULTIPLIER;
    }

    /** 治愈流派下，这次法术伤害实际打出多少。 */
    public static double spellDamage(Set<String> learned, double baseDamage) {
        if (baseDamage <= 0.0D || !hasHealing(learned)) {
            return baseDamage;
        }
        return baseDamage * HEAL_PATH_DAMAGE_MULTIPLIER;
    }

    /**
     * 伤害流派下，本该治疗的法术改为造成多少伤害。
     *
     * <p>口径就是「等量」：新生魔艺算出来要治多少，这里就打多少。不额外乘任何倍率——
     * 否则同一条天赋树里「治疗转伤害」会比「治疗」本身强，玩家会拿它当输出循环用。</p>
     *
     * <p>异端审判（{@link #HERETIC_INQUISITION_MULT}）是唯一的重载入口，
     * 详见 {@link #healingTurnedIntoDamage(Set, double)}。</p>
     */
    public static double healingTurnedIntoDamage(double wouldBeHeal) {
        return Math.max(0.0D, wouldBeHeal);
    }

    /** 伤害流派下，一次法术伤害该给队友治疗多少。 */
    public static double teammateHeal(Set<String> learned, double spellDamage) {
        if (spellDamage <= 0.0D || !hasDamage(learned)) {
            return 0.0D;
        }
        return spellDamage * DAMAGE_SHARE_TO_TEAMMATES;
    }

    /** 新生魔艺治疗部件的治疗量：{@code 基础值 + 增幅值 × 增幅倍率}（与上游公式一致）。 */
    public static double baseHealAmount(double genericHeal, double ampValue, double ampMultiplier) {
        double amount = genericHeal + ampValue * ampMultiplier;
        return Math.max(0.0D, amount);
    }

    // ==================================================================
    // P2-3 · 纯函数
    // ==================================================================

    /**
     * 学了任意流派后的护甲效率（1.0 = 不吃惩罚；0.5 = 只有一半）。
     *
     * <p>⚠ 返回的是「效率」而不是「修饰器数值」：挂到 {@code Attributes.ARMOR} 上的
     * {@code MULTIPLY_TOTAL} 应当是 {@code efficiency - 1.0}（即 −0.50），
     * 别把 0.5 直接挂上去（那会变成「护甲再 +50%」）。</p>
     */
    public static double armorEfficiency(Set<String> learned) {
        return school(learned) == School.NONE ? 1.0D : PRIEST_ARMOR_EFFICIENCY;
    }

    /**
     * 这次法术伤害打某个目标时实际生效多少——<b>治愈流派的亡灵豁免</b>就在这一层。
     *
     * <p>为什么单独一个函数、而不改 {@link #spellDamage}：旧口径被 {@code SchoolChecks}
     * 逐条钉住（治愈 −80%），改它等于改既有断言；而「亡灵豁免」需要「目标是不是亡灵」这个
     * 调用方才知道的信息，所以只能是新入口。</p>
     *
     * <p>伤害流派与非牧师原样返回：暗牧的加成是<b>乘在施法侧</b>
     * （{@link #darkSpellDamageMultiplier}），不在这里重复算。</p>
     *
     * @param baseDamage   新生魔艺算出来的基础伤害
     * @param targetUndead 目标是不是亡灵（{@code UndeadMob}/{@code Zombie} 等，由调用方判定）
     */
    public static double spellDamageAgainst(Set<String> learned, double baseDamage, boolean targetUndead) {
        if (baseDamage <= 0.0D) {
            return baseDamage;
        }
        if (!hasHealing(learned)) {
            return baseDamage;
        }
        return targetUndead
                ? baseDamage * UNDEAD_HOLY_DAMAGE_MULT
                : baseDamage * HEAL_PATH_DAMAGE_MULTIPLIER;
    }

    /**
     * 圣光庇护（圣盾）：这次治疗有多少溢出量能转成吸收盾。
     *
     * <p>⚠ 上限是<b>总盾量</b>上限（最大生命的 25%），不是单次增量上限：
     * 已经顶着盾再吃溢出治疗时，只能补到剩余空间。否则连续几发治疗就能叠出远超 25% 的金色血条，
     * 而「25% 上限」正是它的设计约束（与狂战士猩红残影同一种写法）。</p>
     *
     * @param healAmount    这次治疗量（治愈流派已乘过 +50%）
     * @param health        治疗前的当前生命
     * @param maxHealth     最大生命
     * @param currentShield 当前已有的吸收盾（{@code getAbsorptionAmount()}）
     * @return 这次应该<b>新增</b>多少吸收盾（没有溢出时返回 0）
     */
    public static double holyAegisShieldGain(Set<String> learned, double healAmount,
                                             float health, float maxHealth, double currentShield) {
        if (!has(learned, SkillNode.HOLY_AEGIS) || healAmount <= 0.0D || maxHealth <= 0.0F) {
            return 0.0D;
        }
        double cap = maxHealth * HOLY_AEGIS_SHIELD_CAP_RATIO;
        double room = Math.max(0.0D, cap - Math.max(0.0D, currentShield));
        double overheal = Math.max(0.0D, health + healAmount - maxHealth);
        return Math.min(overheal, room);
    }

    /**
     * 治疗/领域的作用半径。
     *
     * <p>两个来源叠乘而不是相加：圣恩是「固定 +3 格」（门槛型天赋，学了就有一块稳定地盘），
     * 共鸣咏唱是「按比例 +25%」（成长型天赋，基础半径越大收益越高）。先加固定再乘比例，
     * 让两者互不吞收益——写作 {@code (8 + 3) × 1.25} 而不是 {@code 8 × 1.25 + 3}。</p>
     */
    public static double healRadius(Set<String> learned) {
        double radius = TEAMMATE_RADIUS;
        if (has(learned, SkillNode.SACRED_GRACE)) {
            radius += SACRED_GRACE_RADIUS_BONUS;
        }
        if (has(learned, SkillNode.RESONANCE_CHANT)) {
            radius *= 1.0D + RESONANCE_RADIUS_BONUS;
        }
        return radius;
    }

    /**
     * 暗牧一次法术伤害的倍率（狂信之血 +15%、共鸣咏唱 +10%、狂热献祭期间 +45%）。
     *
     * <p>三层是<b>加法</b>而不是乘法：它们都是「这条线给你的稳定增伤」，加法让玩家能直接心算
     * （1.0 → 1.15 → 1.25 → 1.70），乘法则会出现 1.15×1.10×1.45 = 1.83 这种说不清的数字。
     * 与「绝望领域 +30%」不同——那条是挂在<b>目标</b>身上的乘区，走
     * {@link #DOMAIN_DESPAIR_ALL_DMG_BONUS}，不在这个函数里。</p>
     *
     * @param fanaticActive 施法者此刻是否处于狂热献祭状态
     */
    public static double darkSpellDamageMultiplier(Set<String> learned, boolean fanaticActive) {
        double multiplier = 1.0D;
        if (has(learned, SkillNode.ZEALOUS_BLOOD)) {
            multiplier += ZEALOUS_DMG_BONUS;
        }
        if (has(learned, SkillNode.RESONANCE_CHANT)) {
            multiplier += RESONANCE_DMG_BONUS;
        }
        if (fanaticActive) {
            multiplier += FANATIC_SACRIFICE_DMG_BONUS;
        }
        return multiplier;
    }

    /**
     * 法力消耗倍率（狂信之血 −15%、殉道决心在残血时再 −30%，下限 0）。
     *
     * <p>残血判定用 {@code hp / maxHp < 0.40}（严格小于）：正好 40% 时不触发，
     * 与「低于 40%」的字面口径一致。{@code maxHp <= 0}（脏数据/构造中的实体）视为不触发，
     * 不让一次除法把整个施法流程炸掉。</p>
     */
    public static double manaCostMultiplier(Set<String> learned, float hp, float maxHp) {
        double reduce = 0.0D;
        if (has(learned, SkillNode.ZEALOUS_BLOOD)) {
            reduce += ZEALOUS_MANA_REDUCE;
        }
        boolean martyr = has(learned, SkillNode.MARTYR_RESOLVE)
                && maxHp > 0.0F
                && hp / maxHp < MARTYR_HP_THRESHOLD;
        if (martyr) {
            reduce += MARTYR_MANA_REDUCE;
        }
        return Math.max(0.0D, 1.0D - reduce);
    }

    /**
     * 痛楚诅咒一次跳伤的伤害：{@code 层数 × 1.5}，层数先夹到 [0, 5]。
     *
     * <p>夹层数而不是信任调用方：诅咒层数来自运行时 Map，脏数据（旧存档 / 手改）可能超出上限，
     * 而 {@code 8 层 × 1.5 = 12/跳} 会让暗牧的 DoT 直接翻倍。</p>
     */
    public static double curseTickDamage(int stacks) {
        int clamped = Math.max(0, Math.min(CURSE_MAX_STACKS, stacks));
        return clamped * CURSE_DMG_PER_STACK;
    }

    /**
     * 伤害流派：治疗转伤害，<b>异端审判期间 ×1.5</b>。
     *
     * <p>与单参版本的关系是「同一口径 + 一个天赋系数」：单参版本给没有流派的调用点用
     * （例如自检与旧代码），这个重载只用于「已经确定是暗牧」的路径。
     * 系数是乘法而不是加法：异端审判的定位是「把治疗整条转型成伤害增幅器」，
     * 1.0 → 1.5 一眼可算，比 +0.5 的写法更能表达「150%」。</p>
     */
    public static double healingTurnedIntoDamage(Set<String> learned, double wouldBeHeal) {
        double base = healingTurnedIntoDamage(wouldBeHeal);
        return has(learned, SkillNode.HERETIC_INQUISITION) ? base * HERETIC_INQUISITION_MULT : base;
    }

    /**
     * 某个节点是否「当前有效」——互斥脏数据按 {@link SkillTreeRules#normalise} 的口径取舍。
     *
     * <p>先 {@code contains} 快速判否（绝大多数调用都是「没学」），只有真的学过才走
     * {@code normalise}：那张表要按枚举顺序扫一遍全部节点，热路径上不能无条件付这个代价。</p>
     */
    private static boolean has(Set<String> learned, SkillNode node) {
        if (learned == null || learned.isEmpty() || node == null || !learned.contains(node.id())) {
            return false;
        }
        return SkillTreeRules.normalise(learned).contains(node.id());
    }
}
