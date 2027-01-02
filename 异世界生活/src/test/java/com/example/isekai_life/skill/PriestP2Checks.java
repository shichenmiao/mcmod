package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 牧师 P2-3 的断言套餐：<b>零 Minecraft 依赖</b>，由 {@code selfCheck} 直接跑 main。
 *
 * <h2>为什么不并进 {@code SchoolChecks}</h2>
 * 那边管「旧的两枚流派根 + 治疗强化 + 弓类识别」，这边管「P2-3 的光牧后端 / 暗牧后端 /
 * 通用树 + 14 个新节点的前置与互斥」。本任务卡只允许改三个文件，所以入口先独立成
 * {@link #run()}，由总自检统一挂载。
 *
 * <h2>每条断言对应什么事故</h2>
 * <ul>
 *   <li><b>护甲 50%</b>：数值写成 {@code +0.50}（而不是效率 0.50 → 修饰器 −0.50）会让牧师
 *       比剑士还硬，这是最容易在代码评审里滑过去的一类符号错误；</li>
 *   <li><b>亡灵 +50% 圣光伤</b>：漏掉「亡灵豁免」时，治愈流派的伤害被 −80% 压到 1/5，
 *       光牧在亡灵副本里完全打不动——而这正是这条设计要救的场；</li>
 *   <li><b>圣盾 25% 上限</b>：若把上限写成「单次增量上限」，连续几发治疗能叠出超过 25% 的金色血条，
 *       治疗循环直接变成无限护盾；</li>
 *   <li><b>诅咒 5 层 1.5/跳 + 领域翻倍</b>：层数不夹会 8 层 = 12/跳；领域若把「伤害」翻倍
 *       而不是「跳频」翻倍，暗牧单体直接超模；</li>
 *   <li><b>异端审判 150% / 狂热献祭 +45%</b>：这两个是暗牧的爆发上限，写反成 1.05 / 0.45
 *       就是「读起来对、打出来没伤害」的典型；</li>
 *   <li><b>14 个节点的前置 / 互斥</b>：互斥组名写错 → 玩家能同时点「圣盾」与「光辉祝福」，
 *       两条光牧后端叠在一起；前置写错 → 跳过中间节点直取终端。</li>
 * </ul>
 *
 * <h2>为什么这里不测 PriestHandler</h2>
 * 那个类引用 {@code ServerPlayer} / {@code MobEffectInstance} / {@code AABB} 等 MC 类，
 * 加载即失败。它的逻辑靠「数值全部下沉到 {@link PriestEffects}」来保证可测——
 * 这也是本工程一贯的口径（狂战士 / 刺客 / 剑士 / 游侠都是同一个套路）。
 */
public final class PriestP2Checks {

    private static final double EPS = 1.0E-6D;

    private static int total;
    private static int failures;

    private PriestP2Checks() {
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        total = 0;
        failures = 0;
        checkCastRules();

        System.out.println("=== 异世界生活 · 牧师 P2-3 · 光牧 / 暗牧 / 通用树 自检 ===");

        checkCommonCost();
        checkHolyBackend();
        checkDarkBackend();
        checkCommonTree();
        checkArmorEfficiency();
        checkSpellDamageAgainst();
        checkHolyAegisShield();
        checkHealRadius();
        checkDarkMultiplier();
        checkManaCost();
        checkCurseDamage();
        checkHereticConversion();
        checkLegacyCompatibility();
        checkNodes();
        checkNodeRules();

        System.out.println("----------------------------------------");
        if (failures == 0) {
            System.out.println("PRIESTP2CHECK OK: " + total + " 条断言全部通过");
            return 0;
        }
        System.out.println(String.format(Locale.ROOT,
                "PRIESTP2CHECK FAILED: %d / %d 条断言失败", failures, total));
        return failures;
    }

    // ==================================================================
    // 常量：全职业共通代价 + 光牧
    // ==================================================================

    private static void checkCommonCost() {
        check("牧师护甲效率常量 = 0.50（学了任意流派只发挥一半）",
                close(PriestEffects.PRIEST_ARMOR_EFFICIENCY, 0.50D),
                String.valueOf(PriestEffects.PRIEST_ARMOR_EFFICIENCY));
        check("亡灵圣光伤害倍率 = 1.50（+50%）",
                close(PriestEffects.UNDEAD_HOLY_DAMAGE_MULT, 1.50D),
                String.valueOf(PriestEffects.UNDEAD_HOLY_DAMAGE_MULT));
    }

    private static void checkHolyBackend() {
        check("圣恩：半径加成 3.0 格",
                close(PriestEffects.SACRED_GRACE_RADIUS_BONUS, 3.0D),
                String.valueOf(PriestEffects.SACRED_GRACE_RADIUS_BONUS));
        check("圣恩：增益 100 tick（5 秒）",
                PriestEffects.SACRED_GRACE_BUFF_TICKS == 100,
                String.valueOf(PriestEffects.SACRED_GRACE_BUFF_TICKS));

        check("圣盾：吸收盾上限比例 0.25（25% 最大生命）",
                close(PriestEffects.HOLY_AEGIS_SHIELD_CAP_RATIO, 0.25D),
                String.valueOf(PriestEffects.HOLY_AEGIS_SHIELD_CAP_RATIO));
        check("圣盾：持续 300 tick（15 秒）",
                PriestEffects.HOLY_AEGIS_DURATION_TICKS == 300,
                String.valueOf(PriestEffects.HOLY_AEGIS_DURATION_TICKS));

        check("神圣干预：半径 10 格",
                close(PriestEffects.DIVINE_INTERVENTION_RADIUS, 10.0D),
                String.valueOf(PriestEffects.DIVINE_INTERVENTION_RADIUS));
        check("神圣干预：持续 80 tick（4 秒）",
                PriestEffects.DIVINE_INTERVENTION_TICKS == 80,
                String.valueOf(PriestEffects.DIVINE_INTERVENTION_TICKS));
        check("神圣干预：减伤 50%",
                close(PriestEffects.DIVINE_INTERVENTION_DR, 0.50D),
                String.valueOf(PriestEffects.DIVINE_INTERVENTION_DR));
        check("神圣干预：冷却 1200 tick（60 秒）",
                PriestEffects.DIVINE_INTERVENTION_CD_TICKS == 1200,
                String.valueOf(PriestEffects.DIVINE_INTERVENTION_CD_TICKS));

        check("光辉祝福：最多净化 2 个负面",
                PriestEffects.RADIANT_BLESSING_CLEANSE_MAX == 2,
                String.valueOf(PriestEffects.RADIANT_BLESSING_CLEANSE_MAX));
        check("光辉祝福：增益 160 tick（8 秒）",
                PriestEffects.RADIANT_BLESSING_BUFF_TICKS == 160,
                String.valueOf(PriestEffects.RADIANT_BLESSING_BUFF_TICKS));

        check("圣光洗礼：友军半径 12 格",
                close(PriestEffects.HOLY_BAPTISM_RADIUS, 12.0D),
                String.valueOf(PriestEffects.HOLY_BAPTISM_RADIUS));
        check("圣光洗礼：回复已损生命的 40%",
                close(PriestEffects.HOLY_BAPTISM_HEAL_MISSING_RATIO, 0.40D),
                String.valueOf(PriestEffects.HOLY_BAPTISM_HEAL_MISSING_RATIO));
        check("圣光洗礼：敌人半径 8 格",
                close(PriestEffects.HOLY_BAPTISM_ENEMY_RADIUS, 8.0D),
                String.valueOf(PriestEffects.HOLY_BAPTISM_ENEMY_RADIUS));
        check("圣光洗礼：失明 60 tick（3 秒）",
                PriestEffects.HOLY_BAPTISM_BLIND_TICKS == 60,
                String.valueOf(PriestEffects.HOLY_BAPTISM_BLIND_TICKS));
        check("圣光洗礼：冷却 1100 tick（55 秒）",
                PriestEffects.HOLY_BAPTISM_CD_TICKS == 1100,
                String.valueOf(PriestEffects.HOLY_BAPTISM_CD_TICKS));
    }

    // ==================================================================
    // 常量：暗牧
    // ==================================================================

    private static void checkDarkBackend() {
        check("狂信之血：25% 自愈 / +15% 伤害 / −15% 魔耗",
                close(PriestEffects.ZEALOUS_SELF_LIFESTEAL, 0.25D)
                        && close(PriestEffects.ZEALOUS_DMG_BONUS, 0.15D)
                        && close(PriestEffects.ZEALOUS_MANA_REDUCE, 0.15D),
                PriestEffects.ZEALOUS_SELF_LIFESTEAL + " / " + PriestEffects.ZEALOUS_DMG_BONUS
                        + " / " + PriestEffects.ZEALOUS_MANA_REDUCE);

        check("痛楚诅咒：上限 5 层 / 8 秒 / 每层 1.5",
                PriestEffects.CURSE_MAX_STACKS == 5
                        && PriestEffects.CURSE_DURATION_TICKS == 160
                        && close(PriestEffects.CURSE_DMG_PER_STACK, 1.5D),
                PriestEffects.CURSE_MAX_STACKS + " / " + PriestEffects.CURSE_DURATION_TICKS
                        + " / " + PriestEffects.CURSE_DMG_PER_STACK);
        check("痛楚诅咒：域外 20 tick 一跳、域内 10 tick 一跳（翻频）",
                PriestEffects.CURSE_BASE_INTERVAL_TICKS == 20
                        && PriestEffects.CURSE_DOMAIN_INTERVAL_TICKS == 10,
                PriestEffects.CURSE_BASE_INTERVAL_TICKS + " / "
                        + PriestEffects.CURSE_DOMAIN_INTERVAL_TICKS);
        check("痛楚诅咒：域内跳频是域外的 2 倍（不是伤害 2 倍）",
                PriestEffects.CURSE_BASE_INTERVAL_TICKS
                        == PriestEffects.CURSE_DOMAIN_INTERVAL_TICKS * 2,
                "跳频关系被改坏");

        check("亵渎烙印：易伤 15% / 传染半径 5 格 / 最多 2 个",
                close(PriestEffects.PROFANE_BRAND_VULN, 0.15D)
                        && close(PriestEffects.PROFANE_BRAND_SPREAD_RADIUS, 5.0D)
                        && PriestEffects.PROFANE_BRAND_SPREAD_MAX == 2,
                PriestEffects.PROFANE_BRAND_VULN + " / " + PriestEffects.PROFANE_BRAND_SPREAD_RADIUS
                        + " / " + PriestEffects.PROFANE_BRAND_SPREAD_MAX);

        check("绝望领域：半径 8 格 / 8 秒 / 全来源 +30% / 50 秒 CD",
                close(PriestEffects.DOMAIN_DESPAIR_RADIUS, 8.0D)
                        && PriestEffects.DOMAIN_DESPAIR_TICKS == 160
                        && close(PriestEffects.DOMAIN_DESPAIR_ALL_DMG_BONUS, 0.30D)
                        && PriestEffects.DOMAIN_DESPAIR_CD_TICKS == 1000,
                PriestEffects.DOMAIN_DESPAIR_RADIUS + " / " + PriestEffects.DOMAIN_DESPAIR_TICKS
                        + " / " + PriestEffects.DOMAIN_DESPAIR_ALL_DMG_BONUS
                        + " / " + PriestEffects.DOMAIN_DESPAIR_CD_TICKS);

        check("异端审判：治疗转伤害 ×1.50 / 易伤 30% / 8 秒",
                close(PriestEffects.HERETIC_INQUISITION_MULT, 1.50D)
                        && close(PriestEffects.HERETIC_VULN_BONUS, 0.30D)
                        && PriestEffects.HERETIC_VULN_TICKS == 160,
                PriestEffects.HERETIC_INQUISITION_MULT + " / " + PriestEffects.HERETIC_VULN_BONUS
                        + " / " + PriestEffects.HERETIC_VULN_TICKS);

        check("狂热献祭：20% 当前血 / 8 秒 / +45% 伤害 / 25% 易伤 / 45 秒 CD",
                close(PriestEffects.FANATIC_SACRIFICE_HP_COST, 0.20D)
                        && PriestEffects.FANATIC_SACRIFICE_TICKS == 160
                        && close(PriestEffects.FANATIC_SACRIFICE_DMG_BONUS, 0.45D)
                        && close(PriestEffects.FANATIC_SACRIFICE_VULN, 0.25D)
                        && PriestEffects.FANATIC_SACRIFICE_CD_TICKS == 900,
                PriestEffects.FANATIC_SACRIFICE_HP_COST + " / "
                        + PriestEffects.FANATIC_SACRIFICE_TICKS + " / "
                        + PriestEffects.FANATIC_SACRIFICE_DMG_BONUS + " / "
                        + PriestEffects.FANATIC_SACRIFICE_VULN + " / "
                        + PriestEffects.FANATIC_SACRIFICE_CD_TICKS);
    }

    // ==================================================================
    // 常量：通用树
    // ==================================================================

    private static void checkCommonTree() {
        check("法力虔诚：上限 +25% / 回复 +20%",
                close(PriestEffects.MANA_DEVOTION_MAX_BONUS, 0.25D)
                        && close(PriestEffects.MANA_DEVOTION_REGEN_BONUS, 0.20D),
                PriestEffects.MANA_DEVOTION_MAX_BONUS + " / "
                        + PriestEffects.MANA_DEVOTION_REGEN_BONUS);
        check("殉道决心：阈值 40% / 减耗 30%",
                close(PriestEffects.MARTYR_HP_THRESHOLD, 0.40D)
                        && close(PriestEffects.MARTYR_MANA_REDUCE, 0.30D),
                PriestEffects.MARTYR_HP_THRESHOLD + " / " + PriestEffects.MARTYR_MANA_REDUCE);
        check("共鸣咏唱：半径 +25% / 伤害 +10%",
                close(PriestEffects.RESONANCE_RADIUS_BONUS, 0.25D)
                        && close(PriestEffects.RESONANCE_DMG_BONUS, 0.10D),
                PriestEffects.RESONANCE_RADIUS_BONUS + " / " + PriestEffects.RESONANCE_DMG_BONUS);
    }

    // ==================================================================
    // 纯函数：护甲效率
    // ==================================================================

    private static void checkArmorEfficiency() {
        check("无流派：护甲效率 1.0（不吃惩罚）",
                close(PriestEffects.armorEfficiency(learned()), 1.0D),
                String.valueOf(PriestEffects.armorEfficiency(learned())));
        check("治愈流派：护甲效率 0.50",
                close(PriestEffects.armorEfficiency(learned(SkillNode.PRIEST_HEALING.id())), 0.50D),
                String.valueOf(PriestEffects.armorEfficiency(learned(SkillNode.PRIEST_HEALING.id()))));
        check("伤害流派：护甲效率 0.50",
                close(PriestEffects.armorEfficiency(learned(SkillNode.PRIEST_DAMAGE.id())), 0.50D),
                String.valueOf(PriestEffects.armorEfficiency(learned(SkillNode.PRIEST_DAMAGE.id()))));
        check("null 集合安全：护甲效率回落 1.0",
                close(PriestEffects.armorEfficiency(null), 1.0D),
                String.valueOf(PriestEffects.armorEfficiency(null)));
        check("只学后端节点（没学流派根）：护甲效率仍是 1.0",
                close(PriestEffects.armorEfficiency(learned(SkillNode.SACRED_GRACE.id())), 1.0D),
                String.valueOf(PriestEffects.armorEfficiency(learned(SkillNode.SACRED_GRACE.id()))));
    }

    // ==================================================================
    // 纯函数：对亡灵的圣光伤害
    // ==================================================================

    private static void checkSpellDamageAgainst() {
        Set<String> healing = learned(SkillNode.PRIEST_HEALING.id());
        Set<String> damage = learned(SkillNode.PRIEST_DAMAGE.id());

        check("治愈流派打亡灵：10 → 15（豁免 −80% 且 +50%）",
                close(PriestEffects.spellDamageAgainst(healing, 10.0D, true), 15.0D),
                String.valueOf(PriestEffects.spellDamageAgainst(healing, 10.0D, true)));
        check("治愈流派打普通目标：10 → 2（仍是 −80%）",
                close(PriestEffects.spellDamageAgainst(healing, 10.0D, false), 2.0D),
                String.valueOf(PriestEffects.spellDamageAgainst(healing, 10.0D, false)));
        check("伤害流派打亡灵：原样 10（不享圣光加成）",
                close(PriestEffects.spellDamageAgainst(damage, 10.0D, true), 10.0D),
                String.valueOf(PriestEffects.spellDamageAgainst(damage, 10.0D, true)));
        check("无流派打亡灵：原样 10",
                close(PriestEffects.spellDamageAgainst(learned(), 10.0D, true), 10.0D),
                String.valueOf(PriestEffects.spellDamageAgainst(learned(), 10.0D, true)));
        check("负数伤害原样返回（不放大）",
                close(PriestEffects.spellDamageAgainst(healing, -5.0D, true), -5.0D),
                String.valueOf(PriestEffects.spellDamageAgainst(healing, -5.0D, true)));
        check("0 伤害仍是 0",
                close(PriestEffects.spellDamageAgainst(healing, 0.0D, true), 0.0D),
                String.valueOf(PriestEffects.spellDamageAgainst(healing, 0.0D, true)));
        check("null 集合打亡灵：原样返回",
                close(PriestEffects.spellDamageAgainst(null, 10.0D, true), 10.0D),
                String.valueOf(PriestEffects.spellDamageAgainst(null, 10.0D, true)));
    }

    // ==================================================================
    // 纯函数：圣光庇护（吸收盾）
    // ==================================================================

    private static void checkHolyAegisShield() {
        Set<String> aegis = learned(SkillNode.PRIEST_HEALING.id(),
                SkillNode.SACRED_GRACE.id(), SkillNode.HOLY_AEGIS.id());

        // maxHealth 20 → 上限 5
        check("圣盾：满血被治 10 → 溢出 10 但封顶 5",
                close(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 20.0F, 20.0F, 0.0D), 5.0D),
                String.valueOf(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 20.0F, 20.0F, 0.0D)));
        check("圣盾：18/20 被治 10 → 溢出 8 封顶 5",
                close(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 18.0F, 20.0F, 0.0D), 5.0D),
                String.valueOf(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 18.0F, 20.0F, 0.0D)));
        check("圣盾：15/20 被治 4 → 没有溢出，给 0",
                close(PriestEffects.holyAegisShieldGain(aegis, 4.0D, 15.0F, 20.0F, 0.0D), 0.0D),
                String.valueOf(PriestEffects.holyAegisShieldGain(aegis, 4.0D, 15.0F, 20.0F, 0.0D)));
        check("圣盾：已有 4 点盾（上限 5）→ 只补 1",
                close(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 18.0F, 20.0F, 4.0D), 1.0D),
                String.valueOf(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 18.0F, 20.0F, 4.0D)));
        check("圣盾：已有 5 点盾（满）→ 不给",
                close(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 18.0F, 20.0F, 5.0D), 0.0D),
                String.valueOf(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 18.0F, 20.0F, 5.0D)));
        check("圣盾：溢出量小于剩余空间时按溢出量给（18/20 治 6 → 4 溢出封顶 5，0 盾时 4）",
                close(PriestEffects.holyAegisShieldGain(aegis, 6.0D, 18.0F, 20.0F, 0.0D), 4.0D),
                String.valueOf(PriestEffects.holyAegisShieldGain(aegis, 6.0D, 18.0F, 20.0F, 0.0D)));
        check("圣盾：没学节点 → 0",
                close(PriestEffects.holyAegisShieldGain(
                        learned(SkillNode.PRIEST_HEALING.id()), 10.0D, 20.0F, 20.0F, 0.0D), 0.0D),
                "未学也给了盾");
        check("圣盾：治疗量 0 → 0",
                close(PriestEffects.holyAegisShieldGain(aegis, 0.0D, 20.0F, 20.0F, 0.0D), 0.0D),
                "0 治疗给了盾");
        check("圣盾：maxHealth 0（脏数据）→ 0，不炸",
                close(PriestEffects.holyAegisShieldGain(aegis, 10.0D, 20.0F, 0.0F, 0.0D), 0.0D),
                "脏数据没兜住");
    }

    // ==================================================================
    // 纯函数：治疗半径
    // ==================================================================

    private static void checkHealRadius() {
        check("半径：无天赋 8 格",
                close(PriestEffects.healRadius(learned()), 8.0D),
                String.valueOf(PriestEffects.healRadius(learned())));
        check("半径：圣恩 8 + 3 = 11 格",
                close(PriestEffects.healRadius(learned(SkillNode.SACRED_GRACE.id())), 11.0D),
                String.valueOf(PriestEffects.healRadius(learned(SkillNode.SACRED_GRACE.id()))));
        check("半径：共鸣咏唱 8 × 1.25 = 10 格",
                close(PriestEffects.healRadius(learned(SkillNode.RESONANCE_CHANT.id())), 10.0D),
                String.valueOf(PriestEffects.healRadius(learned(SkillNode.RESONANCE_CHANT.id()))));
        check("半径：圣恩 + 共鸣 = (8 + 3) × 1.25 = 13.75 格（先加后乘）",
                close(PriestEffects.healRadius(learned(SkillNode.SACRED_GRACE.id(),
                        SkillNode.RESONANCE_CHANT.id())), 13.75D),
                String.valueOf(PriestEffects.healRadius(learned(SkillNode.SACRED_GRACE.id(),
                        SkillNode.RESONANCE_CHANT.id()))));
        check("半径：null 集合安全 → 8",
                close(PriestEffects.healRadius(null), 8.0D),
                String.valueOf(PriestEffects.healRadius(null)));
    }

    // ==================================================================
    // 纯函数：暗牧增伤
    // ==================================================================

    private static void checkDarkMultiplier() {
        check("暗牧倍率：无天赋 ×1.00",
                close(PriestEffects.darkSpellDamageMultiplier(learned(), false), 1.0D),
                String.valueOf(PriestEffects.darkSpellDamageMultiplier(learned(), false)));
        check("暗牧倍率：狂信之血 ×1.15",
                close(PriestEffects.darkSpellDamageMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id()), false), 1.15D),
                String.valueOf(PriestEffects.darkSpellDamageMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id()), false)));
        check("暗牧倍率：狂信之血 + 狂热献祭 ×1.60",
                close(PriestEffects.darkSpellDamageMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id()), true), 1.60D),
                String.valueOf(PriestEffects.darkSpellDamageMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id()), true)));
        check("暗牧倍率：狂信 + 共鸣 + 狂热 ×1.70（加法不是乘法）",
                close(PriestEffects.darkSpellDamageMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id(), SkillNode.RESONANCE_CHANT.id()), true),
                        1.70D),
                String.valueOf(PriestEffects.darkSpellDamageMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id(), SkillNode.RESONANCE_CHANT.id()), true)));
        check("暗牧倍率：只有共鸣 ×1.10",
                close(PriestEffects.darkSpellDamageMultiplier(
                        learned(SkillNode.RESONANCE_CHANT.id()), false), 1.10D),
                String.valueOf(PriestEffects.darkSpellDamageMultiplier(
                        learned(SkillNode.RESONANCE_CHANT.id()), false)));
        check("暗牧倍率：只开狂热（没学狂信之血）×1.45",
                close(PriestEffects.darkSpellDamageMultiplier(learned(), true), 1.45D),
                String.valueOf(PriestEffects.darkSpellDamageMultiplier(learned(), true)));
    }

    // ==================================================================
    // 纯函数：法力消耗
    // ==================================================================

    private static void checkManaCost() {
        check("魔耗：无天赋 ×1.00",
                close(PriestEffects.manaCostMultiplier(learned(), 20.0F, 20.0F), 1.0D),
                String.valueOf(PriestEffects.manaCostMultiplier(learned(), 20.0F, 20.0F)));
        check("魔耗：狂信之血 ×0.85",
                close(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id()), 20.0F, 20.0F), 0.85D),
                String.valueOf(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id()), 20.0F, 20.0F)));
        check("魔耗：殉道决心在 30% 血时 ×0.70",
                close(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.MARTYR_RESOLVE.id()), 6.0F, 20.0F), 0.70D),
                String.valueOf(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.MARTYR_RESOLVE.id()), 6.0F, 20.0F)));
        check("魔耗：殉道决心满血时不减耗",
                close(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.MARTYR_RESOLVE.id()), 20.0F, 20.0F), 1.0D),
                String.valueOf(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.MARTYR_RESOLVE.id()), 20.0F, 20.0F)));
        check("魔耗：正好 40% 血不触发（严格小于）",
                close(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.MARTYR_RESOLVE.id()), 8.0F, 20.0F), 1.0D),
                String.valueOf(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.MARTYR_RESOLVE.id()), 8.0F, 20.0F)));
        check("魔耗：狂信 + 殉道（残血）×0.55",
                close(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id(), SkillNode.MARTYR_RESOLVE.id()),
                        4.0F, 20.0F), 0.55D),
                String.valueOf(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id(), SkillNode.MARTYR_RESOLVE.id()),
                        4.0F, 20.0F)));
        check("魔耗：maxHp 0（脏数据）不触发殉道，只算狂信 ×0.85",
                close(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id(), SkillNode.MARTYR_RESOLVE.id()),
                        0.0F, 0.0F), 0.85D),
                String.valueOf(PriestEffects.manaCostMultiplier(
                        learned(SkillNode.ZEALOUS_BLOOD.id(), SkillNode.MARTYR_RESOLVE.id()),
                        0.0F, 0.0F)));
    }

    // ==================================================================
    // 纯函数：诅咒跳伤
    // ==================================================================

    private static void checkCurseDamage() {
        check("诅咒跳伤：0 层 = 0",
                close(PriestEffects.curseTickDamage(0), 0.0D),
                String.valueOf(PriestEffects.curseTickDamage(0)));
        check("诅咒跳伤：1 层 = 1.5",
                close(PriestEffects.curseTickDamage(1), 1.5D),
                String.valueOf(PriestEffects.curseTickDamage(1)));
        check("诅咒跳伤：3 层 = 4.5",
                close(PriestEffects.curseTickDamage(3), 4.5D),
                String.valueOf(PriestEffects.curseTickDamage(3)));
        check("诅咒跳伤：5 层 = 7.5（满层）",
                close(PriestEffects.curseTickDamage(5), 7.5D),
                String.valueOf(PriestEffects.curseTickDamage(5)));
        check("诅咒跳伤：6 层夹到 5 层 = 7.5（不超模）",
                close(PriestEffects.curseTickDamage(6), 7.5D),
                String.valueOf(PriestEffects.curseTickDamage(6)));
        check("诅咒跳伤：负数层夹到 0",
                close(PriestEffects.curseTickDamage(-3), 0.0D),
                String.valueOf(PriestEffects.curseTickDamage(-3)));
        check("诅咒跳伤：99 层仍夹到 7.5",
                close(PriestEffects.curseTickDamage(99), 7.5D),
                String.valueOf(PriestEffects.curseTickDamage(99)));
    }

    // ==================================================================
    // 纯函数：治疗转伤害（异端审判）
    // ==================================================================

    private static void checkHereticConversion() {
        check("治疗转伤害：无天赋 10 → 10（等量）",
                close(PriestEffects.healingTurnedIntoDamage(10.0D), 10.0D),
                String.valueOf(PriestEffects.healingTurnedIntoDamage(10.0D)));
        check("治疗转伤害：单参版本对负数归零",
                close(PriestEffects.healingTurnedIntoDamage(-4.0D), 0.0D),
                String.valueOf(PriestEffects.healingTurnedIntoDamage(-4.0D)));
        check("治疗转伤害：无异端审判 10 → 10",
                close(PriestEffects.healingTurnedIntoDamage(
                        learned(SkillNode.PRIEST_DAMAGE.id()), 10.0D), 10.0D),
                String.valueOf(PriestEffects.healingTurnedIntoDamage(
                        learned(SkillNode.PRIEST_DAMAGE.id()), 10.0D)));
        check("治疗转伤害：异端审判 10 → 15（×150%）",
                close(PriestEffects.healingTurnedIntoDamage(
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.HERETIC_INQUISITION.id()),
                        10.0D), 15.0D),
                String.valueOf(PriestEffects.healingTurnedIntoDamage(
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.HERETIC_INQUISITION.id()),
                        10.0D)));
        check("治疗转伤害：异端审判对负数仍是 0",
                close(PriestEffects.healingTurnedIntoDamage(
                        learned(SkillNode.HERETIC_INQUISITION.id()), -10.0D), 0.0D),
                String.valueOf(PriestEffects.healingTurnedIntoDamage(
                        learned(SkillNode.HERETIC_INQUISITION.id()), -10.0D)));
    }

    // ==================================================================
    // 旧口径兼容（SchoolChecks 依赖，P2-3 不允许破坏）
    // ==================================================================

    private static void checkLegacyCompatibility() {
        Set<String> none = learned();
        Set<String> healing = learned(SkillNode.PRIEST_HEALING.id());
        Set<String> damage = learned(SkillNode.PRIEST_DAMAGE.id());

        check("旧：流派判定仍是 无 / 治愈 / 伤害",
                PriestEffects.school(none) == PriestEffects.School.NONE
                        && PriestEffects.school(healing) == PriestEffects.School.HEALING
                        && PriestEffects.school(damage) == PriestEffects.School.DAMAGE,
                "流派判定被改坏");
        check("旧：治疗倍率常量仍是 1.5",
                close(PriestEffects.HEAL_POWER_MULTIPLIER, 1.5D),
                String.valueOf(PriestEffects.HEAL_POWER_MULTIPLIER));
        check("旧：治愈减伤倍率仍是 0.2",
                close(PriestEffects.HEAL_PATH_DAMAGE_MULTIPLIER, 0.2D),
                String.valueOf(PriestEffects.HEAL_PATH_DAMAGE_MULTIPLIER));
        check("旧：队友治疗比例仍是 50%、半径 8 格",
                close(PriestEffects.DAMAGE_SHARE_TO_TEAMMATES, 0.5D)
                        && close(PriestEffects.TEAMMATE_RADIUS, 8.0D),
                "旧常量被改坏");
        check("旧：spellDamage 治愈 10 → 2",
                close(PriestEffects.spellDamage(healing, 10.0D), 2.0D),
                String.valueOf(PriestEffects.spellDamage(healing, 10.0D)));
        check("旧：healedAmount 治愈 10 → 15",
                close(PriestEffects.healedAmount(healing, 10.0D), 15.0D),
                String.valueOf(PriestEffects.healedAmount(healing, 10.0D)));
        check("旧：teammateHeal 伤害 20 → 10",
                close(PriestEffects.teammateHeal(damage, 20.0D), 10.0D),
                String.valueOf(PriestEffects.teammateHeal(damage, 20.0D)));
        check("旧：teammateHeal 治愈流派不打折（返回 0）",
                close(PriestEffects.teammateHeal(healing, 20.0D), 0.0D),
                String.valueOf(PriestEffects.teammateHeal(healing, 20.0D)));
        check("旧：baseHealAmount(5, 10, 0.5) = 10",
                close(PriestEffects.baseHealAmount(5.0D, 10.0D, 0.5D), 10.0D),
                String.valueOf(PriestEffects.baseHealAmount(5.0D, 10.0D, 0.5D)));
        check("旧：baseHealAmount 负数归零",
                close(PriestEffects.baseHealAmount(-5.0D, 0.0D, 0.0D), 0.0D),
                String.valueOf(PriestEffects.baseHealAmount(-5.0D, 0.0D, 0.0D)));
        check("旧：isHealingGlyph 只认 glyph_heal",
                PriestEffects.isHealingGlyph("glyph_heal")
                        && !PriestEffects.isHealingGlyph("glyph_break")
                        && !PriestEffects.isHealingGlyph(null),
                "治疗部件识别被改坏");
        check("旧：isDamageSpell 排除治疗部件",
                PriestEffects.isDamageSpell(true, false)
                        && !PriestEffects.isDamageSpell(true, true)
                        && !PriestEffects.isDamageSpell(false, false),
                "伤害部件识别被改坏");
        check("旧：healedAmountForHealingSchool 负数归零",
                close(PriestEffects.healedAmountForHealingSchool(-3.0D), 0.0D),
                String.valueOf(PriestEffects.healedAmountForHealingSchool(-3.0D)));
    }

    // ==================================================================
    // 14 个新节点：归属 / 坐标 / 前置 / 互斥
    // ==================================================================

    private static void checkNodes() {
        BloodOath job = BloodOath.PRIEST;
        int count = SkillNode.tree(job).length;
        check("牧师树共 16 个节点（2 个流派根 + 14 个 P2-3 节点）",
                count == 16, String.valueOf(count));

        check("14 个新节点都属于牧师：圣恩",
                SkillNode.SACRED_GRACE.job() == job, String.valueOf(SkillNode.SACRED_GRACE.job()));
        check("14 个新节点都属于牧师：圣盾",
                SkillNode.HOLY_AEGIS.job() == job, String.valueOf(SkillNode.HOLY_AEGIS.job()));
        check("14 个新节点都属于牧师：神圣干预",
                SkillNode.DIVINE_INTERVENTION.job() == job,
                String.valueOf(SkillNode.DIVINE_INTERVENTION.job()));
        check("14 个新节点都属于牧师：光辉祝福",
                SkillNode.RADIANT_BLESSING.job() == job,
                String.valueOf(SkillNode.RADIANT_BLESSING.job()));
        check("14 个新节点都属于牧师：圣光洗礼",
                SkillNode.HOLY_BAPTISM.job() == job, String.valueOf(SkillNode.HOLY_BAPTISM.job()));
        check("14 个新节点都属于牧师：狂信之血",
                SkillNode.ZEALOUS_BLOOD.job() == job, String.valueOf(SkillNode.ZEALOUS_BLOOD.job()));
        check("14 个新节点都属于牧师：痛苦诅咒",
                SkillNode.CURSE_OF_AGONY.job() == job, String.valueOf(SkillNode.CURSE_OF_AGONY.job()));
        check("14 个新节点都属于牧师：亵渎烙印",
                SkillNode.PROFANE_BRAND.job() == job, String.valueOf(SkillNode.PROFANE_BRAND.job()));
        check("14 个新节点都属于牧师：绝望领域",
                SkillNode.DOMAIN_OF_DESPAIR.job() == job,
                String.valueOf(SkillNode.DOMAIN_OF_DESPAIR.job()));
        check("14 个新节点都属于牧师：异端审判",
                SkillNode.HERETIC_INQUISITION.job() == job,
                String.valueOf(SkillNode.HERETIC_INQUISITION.job()));
        check("14 个新节点都属于牧师：狂热献祭",
                SkillNode.FANATIC_SACRIFICE.job() == job,
                String.valueOf(SkillNode.FANATIC_SACRIFICE.job()));
        check("14 个新节点都属于牧师：法力虔诚",
                SkillNode.MANA_DEVOTION.job() == job, String.valueOf(SkillNode.MANA_DEVOTION.job()));
        check("14 个新节点都属于牧师：殉道决心",
                SkillNode.MARTYR_RESOLVE.job() == job, String.valueOf(SkillNode.MARTYR_RESOLVE.job()));
        check("14 个新节点都属于牧师：共鸣咏唱",
                SkillNode.RESONANCE_CHANT.job() == job,
                String.valueOf(SkillNode.RESONANCE_CHANT.job()));

        // ---- 光牧五格的前置 ----
        check("前置：圣恩 ← 治愈流派",
                "priest_healing".equals(SkillNode.SACRED_GRACE.requiredId()),
                String.valueOf(SkillNode.SACRED_GRACE.requiredId()));
        check("前置：圣盾 ← 圣恩",
                "sacred_grace".equals(SkillNode.HOLY_AEGIS.requiredId()),
                String.valueOf(SkillNode.HOLY_AEGIS.requiredId()));
        check("前置：神圣干预 ← 圣盾",
                "holy_aegis".equals(SkillNode.DIVINE_INTERVENTION.requiredId()),
                String.valueOf(SkillNode.DIVINE_INTERVENTION.requiredId()));
        check("前置：光辉祝福 ← 圣恩",
                "sacred_grace".equals(SkillNode.RADIANT_BLESSING.requiredId()),
                String.valueOf(SkillNode.RADIANT_BLESSING.requiredId()));
        check("前置：圣光洗礼 ← 光辉祝福",
                "radiant_blessing".equals(SkillNode.HOLY_BAPTISM.requiredId()),
                String.valueOf(SkillNode.HOLY_BAPTISM.requiredId()));

        // ---- 暗牧六格的前置 ----
        check("前置：狂信之血 ← 伤害流派",
                "priest_damage".equals(SkillNode.ZEALOUS_BLOOD.requiredId()),
                String.valueOf(SkillNode.ZEALOUS_BLOOD.requiredId()));
        check("前置：痛苦诅咒 ← 狂信之血",
                "zealous_blood".equals(SkillNode.CURSE_OF_AGONY.requiredId()),
                String.valueOf(SkillNode.CURSE_OF_AGONY.requiredId()));
        check("前置：亵渎烙印 ← 痛苦诅咒",
                "curse_of_agony".equals(SkillNode.PROFANE_BRAND.requiredId()),
                String.valueOf(SkillNode.PROFANE_BRAND.requiredId()));
        check("前置：绝望领域 ← 亵渎烙印",
                "profane_brand".equals(SkillNode.DOMAIN_OF_DESPAIR.requiredId()),
                String.valueOf(SkillNode.DOMAIN_OF_DESPAIR.requiredId()));
        check("前置：异端审判 ← 狂信之血",
                "zealous_blood".equals(SkillNode.HERETIC_INQUISITION.requiredId()),
                String.valueOf(SkillNode.HERETIC_INQUISITION.requiredId()));
        check("前置：狂热献祭 ← 异端审判",
                "heretic_inquisition".equals(SkillNode.FANATIC_SACRIFICE.requiredId()),
                String.valueOf(SkillNode.FANATIC_SACRIFICE.requiredId()));

        // ---- 通用树三格 ----
        check("前置：法力虔诚是根（没有前置）",
                SkillNode.MANA_DEVOTION.requiredId() == null,
                String.valueOf(SkillNode.MANA_DEVOTION.requiredId()));
        check("前置：殉道决心 ← 法力虔诚",
                "mana_devotion".equals(SkillNode.MARTYR_RESOLVE.requiredId()),
                String.valueOf(SkillNode.MARTYR_RESOLVE.requiredId()));
        check("前置：共鸣咏唱 ← 法力虔诚",
                "mana_devotion".equals(SkillNode.RESONANCE_CHANT.requiredId()),
                String.valueOf(SkillNode.RESONANCE_CHANT.requiredId()));

        // ---- 互斥组 ----
        check("互斥：圣盾与光辉祝福同属 priest_healing_branch",
                "priest_healing_branch".equals(SkillNode.HOLY_AEGIS.exclusiveGroup())
                        && SkillNode.HOLY_AEGIS.exclusiveGroup()
                        .equals(SkillNode.RADIANT_BLESSING.exclusiveGroup()),
                SkillNode.HOLY_AEGIS.exclusiveGroup() + " / "
                        + SkillNode.RADIANT_BLESSING.exclusiveGroup());
        check("互斥：痛苦诅咒与异端审判同属 priest_damage_branch",
                "priest_damage_branch".equals(SkillNode.CURSE_OF_AGONY.exclusiveGroup())
                        && SkillNode.CURSE_OF_AGONY.exclusiveGroup()
                        .equals(SkillNode.HERETIC_INQUISITION.exclusiveGroup()),
                SkillNode.CURSE_OF_AGONY.exclusiveGroup() + " / "
                        + SkillNode.HERETIC_INQUISITION.exclusiveGroup());
        check("互斥：殉道决心与共鸣咏唱同属 priest_common_branch",
                "priest_common_branch".equals(SkillNode.MARTYR_RESOLVE.exclusiveGroup())
                        && SkillNode.MARTYR_RESOLVE.exclusiveGroup()
                        .equals(SkillNode.RESONANCE_CHANT.exclusiveGroup()),
                SkillNode.MARTYR_RESOLVE.exclusiveGroup() + " / "
                        + SkillNode.RESONANCE_CHANT.exclusiveGroup());
        check("互斥：圣恩不进互斥组（两条光牧后端共用的前置）",
                SkillNode.SACRED_GRACE.exclusiveGroup() == null,
                String.valueOf(SkillNode.SACRED_GRACE.exclusiveGroup()));
        check("互斥：狂信之血不进互斥组",
                SkillNode.ZEALOUS_BLOOD.exclusiveGroup() == null,
                String.valueOf(SkillNode.ZEALOUS_BLOOD.exclusiveGroup()));
        check("互斥：亵渎烙印不进互斥组（痛苦诅咒线的中段）",
                SkillNode.PROFANE_BRAND.exclusiveGroup() == null,
                String.valueOf(SkillNode.PROFANE_BRAND.exclusiveGroup()));
        check("互斥：法力虔诚是通用根，不进互斥组",
                SkillNode.MANA_DEVOTION.exclusiveGroup() == null,
                String.valueOf(SkillNode.MANA_DEVOTION.exclusiveGroup()));

        // ---- 三根校验 ----
        int roots = 0;
        for (SkillNode node : SkillNode.tree(job)) {
            if (node.requiredId() == null) {
                roots++;
            }
        }
        check("牧师树根数 = 3（治愈 / 伤害 / 法力虔诚）",
                roots == 3, String.valueOf(roots));
        check("牧师树根数合法（不超过 MAX_ROOTS_PER_JOB、通用根最多 1 个）",
                SkillTreeRules.hasValidRoots(job), "根配置违规");
    }

    // ==================================================================
    // 14 个节点的可学规则（前置 + 互斥的实际判定）
    // ==================================================================

    private static void checkNodeRules() {
        BloodOath job = BloodOath.PRIEST;

        check("规则：没学治愈流派时圣恩不可学（缺前置）",
                SkillTreeRules.canLearn(SkillNode.SACRED_GRACE, job, learned(), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：学了治愈流派 + 圣恩后圣盾可学",
                SkillTreeRules.canLearn(SkillNode.HOLY_AEGIS, job,
                        learned(SkillNode.PRIEST_HEALING.id(), SkillNode.SACRED_GRACE.id()), 2).ok(),
                "被拒");
        check("规则：学了圣盾后光辉祝福被互斥",
                SkillTreeRules.canLearn(SkillNode.RADIANT_BLESSING, job,
                        learned(SkillNode.PRIEST_HEALING.id(), SkillNode.SACRED_GRACE.id(),
                                SkillNode.HOLY_AEGIS.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了光辉祝福后圣盾被互斥（反向）",
                SkillTreeRules.canLearn(SkillNode.HOLY_AEGIS, job,
                        learned(SkillNode.PRIEST_HEALING.id(), SkillNode.SACRED_GRACE.id(),
                                SkillNode.RADIANT_BLESSING.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：圣恩在但没学圣盾时神圣干预不可学（不能跳前置）",
                SkillTreeRules.canLearn(SkillNode.DIVINE_INTERVENTION, job,
                        learned(SkillNode.PRIEST_HEALING.id(), SkillNode.SACRED_GRACE.id()), 9)
                        .failure() == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：圣盾 → 神圣干预可学",
                SkillTreeRules.canLearn(SkillNode.DIVINE_INTERVENTION, job,
                        learned(SkillNode.PRIEST_HEALING.id(), SkillNode.SACRED_GRACE.id(),
                                SkillNode.HOLY_AEGIS.id()), 1).ok(), "被拒");
        check("规则：光辉祝福 → 圣光洗礼可学",
                SkillTreeRules.canLearn(SkillNode.HOLY_BAPTISM, job,
                        learned(SkillNode.PRIEST_HEALING.id(), SkillNode.SACRED_GRACE.id(),
                                SkillNode.RADIANT_BLESSING.id()), 1).ok(), "被拒");

        check("规则：学了伤害流派 + 狂信之血后痛苦诅咒可学",
                SkillTreeRules.canLearn(SkillNode.CURSE_OF_AGONY, job,
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.ZEALOUS_BLOOD.id()), 1).ok(),
                "被拒");
        check("规则：学了痛苦诅咒后异端审判被互斥",
                SkillTreeRules.canLearn(SkillNode.HERETIC_INQUISITION, job,
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.ZEALOUS_BLOOD.id(),
                                SkillNode.CURSE_OF_AGONY.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了异端审判后痛苦诅咒被互斥（反向）",
                SkillTreeRules.canLearn(SkillNode.CURSE_OF_AGONY, job,
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.ZEALOUS_BLOOD.id(),
                                SkillNode.HERETIC_INQUISITION.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：没学痛苦诅咒时亵渎烙印不可学",
                SkillTreeRules.canLearn(SkillNode.PROFANE_BRAND, job,
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.ZEALOUS_BLOOD.id()), 9)
                        .failure() == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：痛苦诅咒 → 亵渎烙印可学",
                SkillTreeRules.canLearn(SkillNode.PROFANE_BRAND, job,
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.ZEALOUS_BLOOD.id(),
                                SkillNode.CURSE_OF_AGONY.id()), 1).ok(), "被拒");
        check("规则：亵渎烙印 → 绝望领域可学",
                SkillTreeRules.canLearn(SkillNode.DOMAIN_OF_DESPAIR, job,
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.ZEALOUS_BLOOD.id(),
                                SkillNode.CURSE_OF_AGONY.id(), SkillNode.PROFANE_BRAND.id()), 1).ok(),
                "被拒");
        check("规则：异端审判 → 狂热献祭可学",
                SkillTreeRules.canLearn(SkillNode.FANATIC_SACRIFICE, job,
                        learned(SkillNode.PRIEST_DAMAGE.id(), SkillNode.ZEALOUS_BLOOD.id(),
                                SkillNode.HERETIC_INQUISITION.id()), 1).ok(), "被拒");

        check("规则：通用树与两条流派都不互斥（学治愈流派后法力虔诚仍可学）",
                SkillTreeRules.canLearn(SkillNode.MANA_DEVOTION, job,
                        learned(SkillNode.PRIEST_HEALING.id()), 2).ok(), "被拒");
        check("规则：通用树与暗牧也不互斥",
                SkillTreeRules.canLearn(SkillNode.MANA_DEVOTION, job,
                        learned(SkillNode.PRIEST_DAMAGE.id()), 2).ok(), "被拒");
        check("规则：法力虔诚 → 殉道决心可学",
                SkillTreeRules.canLearn(SkillNode.MARTYR_RESOLVE, job,
                        learned(SkillNode.MANA_DEVOTION.id()), 1).ok(), "被拒");
        check("规则：学了殉道决心后共鸣咏唱被互斥",
                SkillTreeRules.canLearn(SkillNode.RESONANCE_CHANT, job,
                        learned(SkillNode.MANA_DEVOTION.id(), SkillNode.MARTYR_RESOLVE.id()), 9)
                        .failure() == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了共鸣咏唱后殉道决心被互斥（反向）",
                SkillTreeRules.canLearn(SkillNode.MARTYR_RESOLVE, job,
                        learned(SkillNode.MANA_DEVOTION.id(), SkillNode.RESONANCE_CHANT.id()), 9)
                        .failure() == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：点数不足时最后才报 NOT_ENOUGH_POINTS",
                SkillTreeRules.canLearn(SkillNode.MANA_DEVOTION, job, learned(), 0).failure()
                        == SkillTreeRules.Failure.NOT_ENOUGH_POINTS, "顺序变了");
        check("规则：已学过的节点报 ALREADY_LEARNED",
                SkillTreeRules.canLearn(SkillNode.MANA_DEVOTION, job,
                        learned(SkillNode.MANA_DEVOTION.id()), 9).failure()
                        == SkillTreeRules.Failure.ALREADY_LEARNED, "没拦");
    }

    // ==================================================================
    // 工具
    // ==================================================================

    private static Set<String> learned(String... ids) {
        return new LinkedHashSet<>(Arrays.asList(ids));
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < EPS;
    }

    private static void checkCastRules() {
        check("冷却下限", PriestEffects.cooldownTicks(100, 0D) == 1L, "0x");
        check("缩短并四舍五入", PriestEffects.cooldownTicks(101, 0.5D) == 51L, "0.5x");
        check("延长冷却", PriestEffects.cooldownTicks(100, 1.5D) == 150L, "1.5x");
        for (String lang : new String[]{"zh_cn", "en_us"}) {
            String path = "/assets/isekai_life/lang/" + lang + ".json";
            try (var stream = PriestP2Checks.class.getResourceAsStream(path)) {
                if (stream == null) {
                    check("语言文件", false, path);
                    continue;
                }
                var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(
                        stream, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                for (String suffix : new String[]{"divine_intervention_cast",
                        "holy_baptism_cast",
                        "domain_of_despair_cast",
                        "fanatic_sacrifice_cast"}) {
                    String key = "isekai.message." + suffix;
                    var value = json.get(key);
                    check(lang + " " + key, value != null && value.isJsonPrimitive()
                            && value.getAsJsonPrimitive().isString() && !value.getAsString().isBlank(), path);
                }
            } catch (java.io.IOException | com.google.gson.JsonParseException ex) {
                check("读取语言文件 " + path, false, ex.toString());
            }
        }
    }

    private static void check(String name, boolean ok, String detail) {
        total++;
        if (!ok) {
            failures++;
            System.out.println("  [FAIL] " + name + "  [" + detail + "]");
        } else {
            System.out.println("  [PASS] " + name);
        }
    }
}
