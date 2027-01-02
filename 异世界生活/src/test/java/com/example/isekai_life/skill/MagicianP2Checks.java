package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 魔法师 P2-3 的断言套餐：<b>零 Minecraft 依赖</b>，由 {@code selfCheck} 直接跑 main。
 *
 * <h2>为什么不并进 {@code GlyphChecks}</h2>
 * 那边管「定位魔符的目录 / 准入 / 与技能树解锁联动」，这边管「两条流派 + 通用树 + 13 个新节点」。
 * 本任务卡只允许改四个文件，所以入口先独立成 {@link #run()}，由总自检统一挂载。
 *
 * <h2>每条断言对应什么事故</h2>
 * <ul>
 *   <li><b>护甲效率 80% / 100%</b>：写成「+0.80」会让魔纹剑士的护甲翻倍（无敌），
 *       写成「0.20」会让它几乎裸奔——两个方向都有人犯过；</li>
 *   <li><b>连锁衰减 85 / 70 / 55</b>：写成「每跳固定 85%」会让三次弹射白嫖 45% 伤害；
 *       写成递减到负数会让第 3 跳给目标回血；</li>
 *   <li><b>三档内置 CD 60 / 10 / 100</b>：风暴期间若仍是 60t，一条命只能触发 3 次，
 *       「爆发窗口」名不副实；过载档若仍是 60t，双魔纹会让期望收益直接翻倍；</li>
 *   <li><b>法力屏障公式</b>：漏掉「魔力下限 20%」会把玩家抽干；漏掉 30% 上限会让高蓝玩家无敌；</li>
 *   <li><b>互斥与前置</b>：互斥组名写错 → 玩家能同时点连锁与过载，或魔符与魔剑士双修，
 *       两套乘区叠加；<b>这是本卡最容易漏的一处</b>。</li>
 * </ul>
 *
 * <h2>为什么这里不测 {@code MagicianHandler}</h2>
 * 那个类引用 {@code ServerPlayer} / {@code Attributes} / {@code LivingHurtEvent} 等 MC 类，加载即失败。
 * 它的逻辑靠「数值全部下沉到 {@link MagicianEffects}」来保证可测——这也是本工程一贯的口径。
 */
public final class MagicianP2Checks {

    private static final double EPS = 1.0E-6D;

    private static int total;
    private static int failures;

    private MagicianP2Checks() {
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        total = 0;
        failures = 0;
        checkCastRules();

        System.out.println("=== 异世界生活 · 魔法师 P2-3 · 秘法魔符 / 魔纹剑士 / 通用树 自检 ===");

        checkSchools();
        checkArmorEfficiency();
        checkChain();
        checkArcaneMatrix();
        checkOverloadAndSingularity();
        checkSpellbladeIcd();
        checkEnchantersSword();
        checkSpellbladeNumbers();
        checkCommonTree();
        checkManaBarrier();
        checkNodeRules();
        checkLegacyCompatibility();

        System.out.println("----------------------------------------");
        if (failures == 0) {
            System.out.println("MAGICIANP2CHECK OK: " + total + " 条断言全部通过");
            return 0;
        }
        System.out.println(String.format(Locale.ROOT,
                "MAGICIANP2CHECK FAILED: %d / %d 条断言失败", failures, total));
        return failures;
    }

    // ==================================================================
    // 流派判定与归一口径
    // ==================================================================

    private static void checkSchools() {
        Set<String> none = learned();
        Set<String> glyph = learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id());
        Set<String> blade = learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id());

        check("没学根节点 → School.NONE",
                MagicianEffects.school(none) == MagicianEffects.School.NONE,
                String.valueOf(MagicianEffects.school(none)));
        check("学了魔符铭刻 → School.GLYPH",
                MagicianEffects.school(glyph) == MagicianEffects.School.GLYPH,
                String.valueOf(MagicianEffects.school(glyph)));
        check("学了元素涌流 → School.SPELLBLADE",
                MagicianEffects.school(blade) == MagicianEffects.School.SPELLBLADE,
                String.valueOf(MagicianEffects.school(blade)));
        check("魔符铭刻与元素涌流同属互斥组 magician_root",
                SkillNode.MAGICIAN_GLYPH_INSCRIPTION.exclusiveGroup() != null
                        && SkillNode.MAGICIAN_GLYPH_INSCRIPTION.exclusiveGroup()
                        .equals(SkillNode.MAGICIAN_ELEMENTAL_SURGE.exclusiveGroup()),
                String.valueOf(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.exclusiveGroup()));
        check("脏存档两个根都学过 → 归一成先学的魔符流",
                MagicianEffects.school(learned(
                        SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id(),
                        SkillNode.MAGICIAN_ELEMENTAL_SURGE.id())) == MagicianEffects.School.GLYPH,
                String.valueOf(MagicianEffects.school(learned(
                        SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id(),
                        SkillNode.MAGICIAN_ELEMENTAL_SURGE.id()))));
        check("isGlyphSchool / isSpellbladeSchool 互斥",
                MagicianEffects.isGlyphSchool(glyph) && !MagicianEffects.isSpellbladeSchool(glyph)
                        && MagicianEffects.isSpellbladeSchool(blade)
                        && !MagicianEffects.isGlyphSchool(blade),
                "流派判定交叉");
        check("hasInscription 只认根节点", MagicianEffects.hasInscription(glyph)
                && !MagicianEffects.hasInscription(blade), "根节点识别错了");
        check("hasElementalSurge 只认并列根", MagicianEffects.hasElementalSurge(blade)
                && !MagicianEffects.hasElementalSurge(glyph), "并列根识别错了");
        check("魔法师树共 3 个根（魔符铭刻 / 元素涌流 / 奥术流转）",
                SkillTreeRules.rootsOf(BloodOath.MAGICIAN).size() == 3,
                String.valueOf(SkillTreeRules.rootsOf(BloodOath.MAGICIAN).size()));
        check("魔法师树根节点配置合法（≤3 根、通用根 ≤1）",
                SkillTreeRules.hasValidRoots(BloodOath.MAGICIAN), "根配置违规");
    }

    private static void checkArmorEfficiency() {
        check("魔纹剑士护甲效率常量 = 0.80",
                close(MagicianEffects.SPELLBLADE_ARMOR_EFFICIENCY, 0.80D),
                String.valueOf(MagicianEffects.SPELLBLADE_ARMOR_EFFICIENCY));
        check("无流派：护甲效率 1.0",
                close(MagicianEffects.armorEfficiency(learned()), 1.0D),
                String.valueOf(MagicianEffects.armorEfficiency(learned())));
        check("秘法魔符流：护甲效率 1.0（不因点根节点变脆）",
                close(MagicianEffects.armorEfficiency(
                        learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id())), 1.0D),
                String.valueOf(MagicianEffects.armorEfficiency(
                        learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id()))));
        check("魔纹剑士流：护甲效率 80%",
                close(MagicianEffects.armorEfficiency(
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id())), 0.80D),
                String.valueOf(MagicianEffects.armorEfficiency(
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id()))));
        check("脏存档两个根都学过时护甲效率仍是 100%（不叠加）",
                close(MagicianEffects.armorEfficiency(learned(
                        SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id(),
                        SkillNode.MAGICIAN_ELEMENTAL_SURGE.id())), 1.0D),
                String.valueOf(MagicianEffects.armorEfficiency(learned(
                        SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id(),
                        SkillNode.MAGICIAN_ELEMENTAL_SURGE.id()))));
    }

    // ==================================================================
    // 秘法魔符：连锁 / 奥术法阵
    // ==================================================================

    private static void checkChain() {
        check("连锁最多 3 个目标", MagicianEffects.CHAIN_MAX_TARGETS == 3,
                String.valueOf(MagicianEffects.CHAIN_MAX_TARGETS));
        check("连锁搜索半径 6 格", close(MagicianEffects.CHAIN_RADIUS, 6.0D),
                String.valueOf(MagicianEffects.CHAIN_RADIUS));
        check("每跳衰减 15%", close(MagicianEffects.CHAIN_DECAY_PER_BOUNCE, 0.15D),
                String.valueOf(MagicianEffects.CHAIN_DECAY_PER_BOUNCE));

        check("第 1 次弹射：100 → 85",
                close(MagicianEffects.chainDamage(100.0D, 1), 85.0D),
                String.valueOf(MagicianEffects.chainDamage(100.0D, 1)));
        check("第 2 次弹射：100 → 70",
                close(MagicianEffects.chainDamage(100.0D, 2), 70.0D),
                String.valueOf(MagicianEffects.chainDamage(100.0D, 2)));
        check("第 3 次弹射：100 → 55",
                close(MagicianEffects.chainDamage(100.0D, 3), 55.0D),
                String.valueOf(MagicianEffects.chainDamage(100.0D, 3)));
        check("bounceIndex = 0 钳到第 1 次（85）",
                close(MagicianEffects.chainDamage(100.0D, 0), 85.0D),
                String.valueOf(MagicianEffects.chainDamage(100.0D, 0)));
        check("bounceIndex = 9 钳到第 3 次（55）",
                close(MagicianEffects.chainDamage(100.0D, 9), 55.0D),
                String.valueOf(MagicianEffects.chainDamage(100.0D, 9)));
        check("基础伤害 0 → 弹射 0",
                close(MagicianEffects.chainDamage(0.0D, 1), 0.0D),
                String.valueOf(MagicianEffects.chainDamage(0.0D, 1)));
        check("负基础伤害不产生治疗",
                close(MagicianEffects.chainDamage(-10.0D, 1), 0.0D),
                String.valueOf(MagicianEffects.chainDamage(-10.0D, 1)));
        check("连锁铭文节点可被识别",
                MagicianEffects.hasChainGlyph(learned(SkillNode.CHAIN_GLYPH.id())), "没认出来");
    }

    private static void checkArcaneMatrix() {
        check("奥术法阵连爆 3 次", MagicianEffects.ARCANE_MATRIX_BURSTS == 3,
                String.valueOf(MagicianEffects.ARCANE_MATRIX_BURSTS));
        check("奥术法阵间隔 16t（0.8 秒）", MagicianEffects.ARCANE_MATRIX_INTERVAL_TICKS == 16,
                String.valueOf(MagicianEffects.ARCANE_MATRIX_INTERVAL_TICKS));
        check("奥术法阵伤害比例 60%", close(MagicianEffects.ARCANE_MATRIX_POWER_RATIO, 0.60D),
                String.valueOf(MagicianEffects.ARCANE_MATRIX_POWER_RATIO));
        check("奥术法阵冷却 900t（45 秒）", MagicianEffects.ARCANE_MATRIX_CD_TICKS == 900,
                String.valueOf(MagicianEffects.ARCANE_MATRIX_CD_TICKS));

        check("法阵单次爆炸：100 → 60（未过载）",
                close(MagicianEffects.arcaneMatrixDamage(100.0D, false), 60.0D),
                String.valueOf(MagicianEffects.arcaneMatrixDamage(100.0D, false)));
        check("法阵单次爆炸：100 → 96（过载 ×1.60）",
                close(MagicianEffects.arcaneMatrixDamage(100.0D, true), 96.0D),
                String.valueOf(MagicianEffects.arcaneMatrixDamage(100.0D, true)));
        check("法阵爆炸：0 伤害 → 0",
                close(MagicianEffects.arcaneMatrixDamage(0.0D, true), 0.0D),
                String.valueOf(MagicianEffects.arcaneMatrixDamage(0.0D, true)));
        check("法阵爆炸：负伤害 → 0",
                close(MagicianEffects.arcaneMatrixDamage(-10.0D, true), 0.0D),
                String.valueOf(MagicianEffects.arcaneMatrixDamage(-10.0D, true)));
        check("奥术法阵节点可被识别",
                MagicianEffects.hasArcaneMatrix(learned(SkillNode.ARCANE_MATRIX.id())), "没认出来");
    }

    private static void checkOverloadAndSingularity() {
        check("过载铭文：法术伤害 +60%",
                close(MagicianEffects.OVERLOAD_GLYPH_DMG_BONUS, 0.60D),
                String.valueOf(MagicianEffects.OVERLOAD_GLYPH_DMG_BONUS));
        check("过载铭文：范围 +50%",
                close(MagicianEffects.OVERLOAD_GLYPH_RADIUS_BONUS, 0.50D),
                String.valueOf(MagicianEffects.OVERLOAD_GLYPH_RADIUS_BONUS));
        check("奇点持续 60t（3 秒）", MagicianEffects.SINGULARITY_DURATION_TICKS == 60,
                String.valueOf(MagicianEffects.SINGULARITY_DURATION_TICKS));
        check("奇点半径 8 格", close(MagicianEffects.SINGULARITY_RADIUS, 8.0D),
                String.valueOf(MagicianEffects.SINGULARITY_RADIUS));
        check("奇点引爆 +25%", close(MagicianEffects.SINGULARITY_DETONATE_BONUS, 0.25D),
                String.valueOf(MagicianEffects.SINGULARITY_DETONATE_BONUS));
        check("奇点冷却 900t（45 秒）", MagicianEffects.SINGULARITY_CD_TICKS == 900,
                String.valueOf(MagicianEffects.SINGULARITY_CD_TICKS));

        check("奇点半径：未过载 8 格",
                close(MagicianEffects.singularityRadius(false), 8.0D),
                String.valueOf(MagicianEffects.singularityRadius(false)));
        check("奇点半径：过载 8 × 1.5 = 12",
                close(MagicianEffects.singularityRadius(true), 12.0D),
                String.valueOf(MagicianEffects.singularityRadius(true)));
        check("奇点伤害：10 → 12.5（引爆 +25%）",
                close(MagicianEffects.singularityDamage(10.0D, false), 12.5D),
                String.valueOf(MagicianEffects.singularityDamage(10.0D, false)));
        check("奇点伤害：10 → 20（引爆 ×1.25，过载 ×1.60）",
                close(MagicianEffects.singularityDamage(10.0D, true), 20.0D),
                String.valueOf(MagicianEffects.singularityDamage(10.0D, true)));
        check("奇点伤害：0 → 0",
                close(MagicianEffects.singularityDamage(0.0D, true), 0.0D),
                String.valueOf(MagicianEffects.singularityDamage(0.0D, true)));
        check("过载铭文节点可被识别",
                MagicianEffects.hasOverloadGlyph(learned(SkillNode.OVERLOAD_GLYPH.id())), "没认出来");
        check("奇点坍缩节点可被识别",
                MagicianEffects.hasSingularityCollapse(
                        learned(SkillNode.SINGULARITY_COLLAPSE.id())), "没认出来");
    }

    // ==================================================================
    // 魔纹剑士
    // ==================================================================

    private static void checkSpellbladeIcd() {
        check("基础内置 CD 60t（3 秒）", MagicianEffects.SPELLBLADE_BASE_ICD_TICKS == 60,
                String.valueOf(MagicianEffects.SPELLBLADE_BASE_ICD_TICKS));
        check("风暴内置 CD 10t（0.5 秒）", MagicianEffects.SPELLBLADE_STORM_ICD_TICKS == 10,
                String.valueOf(MagicianEffects.SPELLBLADE_STORM_ICD_TICKS));
        check("过载内置 CD 100t（5 秒）", MagicianEffects.SPELLBLADE_OVERLOAD_ICD_TICKS == 100,
                String.valueOf(MagicianEffects.SPELLBLADE_OVERLOAD_ICD_TICKS));

        check("第 1 档：普通剑士 60t",
                MagicianEffects.spellbladeIcdTicks(learned(), false) == 60,
                String.valueOf(MagicianEffects.spellbladeIcdTicks(learned(), false)));
        check("第 2 档：风暴期间 10t",
                MagicianEffects.spellbladeIcdTicks(learned(), true) == 10,
                String.valueOf(MagicianEffects.spellbladeIcdTicks(learned(), true)));
        check("第 3 档：学过符文过载 100t",
                MagicianEffects.spellbladeIcdTicks(
                        learned(SkillNode.RUNE_OVERLOAD.id()), false) == 100,
                String.valueOf(MagicianEffects.spellbladeIcdTicks(
                        learned(SkillNode.RUNE_OVERLOAD.id()), false)));
        check("风暴优先于过载：过载 + 风暴 = 10t（不是 100t）",
                MagicianEffects.spellbladeIcdTicks(
                        learned(SkillNode.RUNE_OVERLOAD.id()), true) == 10,
                String.valueOf(MagicianEffects.spellbladeIcdTicks(
                        learned(SkillNode.RUNE_OVERLOAD.id()), true)));
    }

    private static void checkEnchantersSword() {
        check("附魔师之剑加成 +15%",
                close(MagicianEffects.ENCHANTERS_SWORD_BONUS, 0.15D),
                String.valueOf(MagicianEffects.ENCHANTERS_SWORD_BONUS));
        check("识别 ars_nouveau:enchanters_sword",
                MagicianEffects.isEnchantersSword("ars_nouveau:enchanters_sword"), "没认出来");
        check("识别 minecraft:enchanters_sword",
                MagicianEffects.isEnchantersSword("minecraft:enchanters_sword"), "没认出来");
        check("大小写不敏感（ENCHANTERS_SWORD）",
                MagicianEffects.isEnchantersSword("ENCHANTERS_SWORD"), "没认出来");
        check("null → false", !MagicianEffects.isEnchantersSword(null), "空值被当成附魔师之剑");
        check("空串 → false", !MagicianEffects.isEnchantersSword(""), "空串被认成附魔师之剑");
        check("普通剑 → false",
                !MagicianEffects.isEnchantersSword("minecraft:diamond_sword"), "误判");
        check("只含 sword 不够（不是 enchanters_sword）→ false",
                !MagicianEffects.isEnchantersSword("minecraft:iron_sword"), "误判");
    }

    private static void checkSpellbladeNumbers() {
        check("触发回蓝 5%", close(MagicianEffects.SPELLBLADE_MANA_RESTORE_RATIO, 0.05D),
                String.valueOf(MagicianEffects.SPELLBLADE_MANA_RESTORE_RATIO));
        check("低魔力阈值 10%", close(MagicianEffects.SPELLBLADE_LOW_MANA_THRESHOLD, 0.10D),
                String.valueOf(MagicianEffects.SPELLBLADE_LOW_MANA_THRESHOLD));
        check("低魔力物理惩罚 15%", close(MagicianEffects.SPELLBLADE_LOW_MANA_PHYS_PENALTY, 0.15D),
                String.valueOf(MagicianEffects.SPELLBLADE_LOW_MANA_PHYS_PENALTY));

        check("回蓝：最大 100 → 5",
                close(MagicianEffects.spellbladeManaRestore(100.0D), 5.0D),
                String.valueOf(MagicianEffects.spellbladeManaRestore(100.0D)));
        check("回蓝：负上限按 0",
                close(MagicianEffects.spellbladeManaRestore(-10.0D), 0.0D),
                String.valueOf(MagicianEffects.spellbladeManaRestore(-10.0D)));
        check("低魔力判定：9 / 100 = true",
                MagicianEffects.isLowMana(9.0D, 100.0D), "9% 没被判成低魔力");
        check("低魔力判定：10 / 100 = false（阈值是「小于 10%」）",
                !MagicianEffects.isLowMana(10.0D, 100.0D), "10% 被误判成低魔力");
        check("低魔力判定：0 上限 = false",
                !MagicianEffects.isLowMana(0.0D, 0.0D), "零上限被当成低魔力");
        check("低魔力物理伤：100 → 85",
                close(MagicianEffects.lowManaPhysicalDamage(100.0D, true), 85.0D),
                String.valueOf(MagicianEffects.lowManaPhysicalDamage(100.0D, true)));
        check("魔力充足物理伤：100 → 100",
                close(MagicianEffects.lowManaPhysicalDamage(100.0D, false), 100.0D),
                String.valueOf(MagicianEffects.lowManaPhysicalDamage(100.0D, false)));
        check("负物理伤不产生治疗",
                close(MagicianEffects.lowManaPhysicalDamage(-10.0D, true), 0.0D),
                String.valueOf(MagicianEffects.lowManaPhysicalDamage(-10.0D, true)));

        check("符文共鸣：法术 +25%", close(MagicianEffects.RUNE_RESONANCE_SPELL_BONUS, 0.25D),
                String.valueOf(MagicianEffects.RUNE_RESONANCE_SPELL_BONUS));
        check("符文共鸣：耗蓝 −20%", close(MagicianEffects.RUNE_RESONANCE_MANA_REDUCE, 0.20D),
                String.valueOf(MagicianEffects.RUNE_RESONANCE_MANA_REDUCE));
        check("符文共鸣：物理追加 50% 法伤",
                close(MagicianEffects.RUNE_RESONANCE_PHYS_FROM_SPELL, 0.50D),
                String.valueOf(MagicianEffects.RUNE_RESONANCE_PHYS_FROM_SPELL));
        check("符文疾风：3 连击", MagicianEffects.RUNE_FLURRY_HITS == 3,
                String.valueOf(MagicianEffects.RUNE_FLURRY_HITS));
        check("符文疾风：攻速 +20%", close(MagicianEffects.RUNE_FLURRY_ASPD_BONUS, 0.20D),
                String.valueOf(MagicianEffects.RUNE_FLURRY_ASPD_BONUS));
        check("剑刃风暴持续 200t（10 秒）", MagicianEffects.SWORD_STORM_DURATION_TICKS == 200,
                String.valueOf(MagicianEffects.SWORD_STORM_DURATION_TICKS));
        check("剑刃风暴射程 6 格", close(MagicianEffects.SWORD_STORM_RANGE, 6.0D),
                String.valueOf(MagicianEffects.SWORD_STORM_RANGE));
        check("剑刃风暴冷却 900t（45 秒）", MagicianEffects.SWORD_STORM_CD_TICKS == 900,
                String.valueOf(MagicianEffects.SWORD_STORM_CD_TICKS));
        check("符文过载：剑击 +60%", close(MagicianEffects.RUNE_OVERLOAD_POWER_BONUS, 0.60D),
                String.valueOf(MagicianEffects.RUNE_OVERLOAD_POWER_BONUS));
        check("符文过载：暴击 ×1.50", close(MagicianEffects.RUNE_OVERLOAD_CRIT_MULT, 1.50D),
                String.valueOf(MagicianEffects.RUNE_OVERLOAD_CRIT_MULT));
        check("咒剑裁决：扣 30% 最大魔力",
                close(MagicianEffects.JUDGMENT_MANA_COST_RATIO, 0.30D),
                String.valueOf(MagicianEffects.JUDGMENT_MANA_COST_RATIO));
        check("咒剑裁决：5 格扇形", close(MagicianEffects.JUDGMENT_RANGE, 5.0D),
                String.valueOf(MagicianEffects.JUDGMENT_RANGE));
        check("咒剑裁决：麻痹 40t（2 秒）", MagicianEffects.JUDGMENT_PARALYZE_TICKS == 40,
                String.valueOf(MagicianEffects.JUDGMENT_PARALYZE_TICKS));
        check("咒剑裁决：冷却 800t（40 秒）", MagicianEffects.JUDGMENT_CD_TICKS == 800,
                String.valueOf(MagicianEffects.JUDGMENT_CD_TICKS));

        check("咒剑裁决魔力：最大 100 → 30",
                close(MagicianEffects.judgmentManaCost(100.0D), 30.0D),
                String.valueOf(MagicianEffects.judgmentManaCost(100.0D)));
        check("咒剑裁决魔力：负上限按 0",
                close(MagicianEffects.judgmentManaCost(-10.0D), 0.0D),
                String.valueOf(MagicianEffects.judgmentManaCost(-10.0D)));

        check("剑士法术倍率：白板 1.0",
                close(MagicianEffects.spellbladeSpellMultiplier(learned(), false), 1.0D),
                String.valueOf(MagicianEffects.spellbladeSpellMultiplier(learned(), false)));
        check("剑士法术倍率：附魔师之剑 = 1.15",
                close(MagicianEffects.spellbladeSpellMultiplier(learned(), true), 1.15D),
                String.valueOf(MagicianEffects.spellbladeSpellMultiplier(learned(), true)));
        check("剑士法术倍率：符文共鸣 = 1.25",
                close(MagicianEffects.spellbladeSpellMultiplier(
                        learned(SkillNode.RUNE_RESONANCE.id()), false), 1.25D),
                String.valueOf(MagicianEffects.spellbladeSpellMultiplier(
                        learned(SkillNode.RUNE_RESONANCE.id()), false)));
        check("剑士法术倍率：符文过载 = 1.60",
                close(MagicianEffects.spellbladeSpellMultiplier(
                        learned(SkillNode.RUNE_OVERLOAD.id()), false), 1.60D),
                String.valueOf(MagicianEffects.spellbladeSpellMultiplier(
                        learned(SkillNode.RUNE_OVERLOAD.id()), false)));
        check("剑士法术倍率：附魔师 + 共鸣 + 过载 = 2.00（相加，不相乘）",
                close(MagicianEffects.spellbladeSpellMultiplier(
                        learned(SkillNode.RUNE_RESONANCE.id(), SkillNode.RUNE_OVERLOAD.id()),
                        true), 2.00D),
                String.valueOf(MagicianEffects.spellbladeSpellMultiplier(
                        learned(SkillNode.RUNE_RESONANCE.id(), SkillNode.RUNE_OVERLOAD.id()),
                        true)));

        check("符文共鸣耗蓝：100 → 80",
                close(MagicianEffects.runeResonanceManaCost(100.0D,
                        learned(SkillNode.RUNE_RESONANCE.id())), 80.0D),
                String.valueOf(MagicianEffects.runeResonanceManaCost(100.0D,
                        learned(SkillNode.RUNE_RESONANCE.id()))));
        check("没学符文共鸣：耗蓝原样",
                close(MagicianEffects.runeResonanceManaCost(100.0D, learned()), 100.0D),
                String.valueOf(MagicianEffects.runeResonanceManaCost(100.0D, learned())));

        check("魔纹剑士节点识别（共鸣 / 疾风 / 风暴 / 过载 / 裁决）",
                MagicianEffects.hasRuneResonance(learned(SkillNode.RUNE_RESONANCE.id()))
                        && MagicianEffects.hasRuneFlurry(learned(SkillNode.RUNE_FLURRY.id()))
                        && MagicianEffects.hasSwordStorm(learned(SkillNode.ARCANE_SWORD_STORM.id()))
                        && MagicianEffects.hasRuneOverload(learned(SkillNode.RUNE_OVERLOAD.id()))
                        && MagicianEffects.hasJudgment(learned(SkillNode.SPELLBLADE_JUDGMENT.id())),
                "有节点没认出来");
    }

    // ==================================================================
    // 通用树
    // ==================================================================

    private static void checkCommonTree() {
        check("奥术流转持续 60t（3 秒）", MagicianEffects.ARCANE_FLOW_TICKS == 60,
                String.valueOf(MagicianEffects.ARCANE_FLOW_TICKS));
        check("奥术流转法伤 +10%", close(MagicianEffects.ARCANE_FLOW_DMG_BONUS, 0.10D),
                String.valueOf(MagicianEffects.ARCANE_FLOW_DMG_BONUS));
        check("奥术流转倍率：激活 1.10",
                close(MagicianEffects.arcaneFlowDamageMultiplier(true), 1.10D),
                String.valueOf(MagicianEffects.arcaneFlowDamageMultiplier(true)));
        check("奥术流转倍率：未激活 1.0",
                close(MagicianEffects.arcaneFlowDamageMultiplier(false), 1.0D),
                String.valueOf(MagicianEffects.arcaneFlowDamageMultiplier(false)));

        check("法力屏障上限 30%", close(MagicianEffects.MANA_BARRIER_MAX_REDUCE, 0.30D),
                String.valueOf(MagicianEffects.MANA_BARRIER_MAX_REDUCE));
        check("法力屏障每点伤害 10 魔力",
                close(MagicianEffects.MANA_BARRIER_MANA_PER_DMG, 10.0D),
                String.valueOf(MagicianEffects.MANA_BARRIER_MANA_PER_DMG));
        check("法力屏障魔力下限 20%",
                close(MagicianEffects.MANA_BARRIER_MIN_MANA_RATIO, 0.20D),
                String.valueOf(MagicianEffects.MANA_BARRIER_MIN_MANA_RATIO));

        check("快速咏唱耗蓝 −15%", close(MagicianEffects.QUICK_CASTING_MANA_REDUCE, 0.15D),
                String.valueOf(MagicianEffects.QUICK_CASTING_MANA_REDUCE));
        check("快速咏唱移速 40t（2 秒）", MagicianEffects.QUICK_CASTING_SPD_TICKS == 40,
                String.valueOf(MagicianEffects.QUICK_CASTING_SPD_TICKS));
        check("快速咏唱耗蓝：100 → 85",
                close(MagicianEffects.quickCastingManaCost(100.0D, true), 85.0D),
                String.valueOf(MagicianEffects.quickCastingManaCost(100.0D, true)));
        check("快速咏唱未激活：耗蓝原样",
                close(MagicianEffects.quickCastingManaCost(100.0D, false), 100.0D),
                String.valueOf(MagicianEffects.quickCastingManaCost(100.0D, false)));

        check("通用树节点识别（奥术流转 / 法力屏障 / 快速咏唱）",
                MagicianEffects.hasArcaneFlow(learned(SkillNode.ARCANE_FLOW.id()))
                        && MagicianEffects.hasManaBarrier(learned(SkillNode.MANA_BARRIER.id()))
                        && MagicianEffects.hasQuickCasting(learned(SkillNode.QUICK_CASTING.id())),
                "有节点没认出来");
        check("通用树根不绑流派（exclusiveGroup == null）",
                SkillNode.ARCANE_FLOW.exclusiveGroup() == null,
                String.valueOf(SkillNode.ARCANE_FLOW.exclusiveGroup()));
    }

    // ==================================================================
    // 法力屏障：减免与耗蓝公式
    // ==================================================================

    private static void checkManaBarrier() {
        // ---- 正常结算：30% 上限生效 ----
        MagicianEffects.BarrierResult full = MagicianEffects.manaBarrierMitigation(100.0D, 1000.0D, 1000.0D);
        check("满蓝：100 伤害挡 30", close(full.blockedDamage(), 30.0D),
                String.valueOf(full.blockedDamage()));
        check("满蓝：挡 30 点消耗 3 魔力", close(full.manaSpent(), 3.0D),
                String.valueOf(full.manaSpent()));

        // ---- 魔力封顶：只剩 25（下限 20）→ 可用 5 → 能挡 50，但 30% 上限先到 ----
        MagicianEffects.BarrierResult cappedByRatio =
                MagicianEffects.manaBarrierMitigation(100.0D, 25.0D, 100.0D);
        check("低蓝（25 / 100）：仍挡 30（30% 上限先到）",
                close(cappedByRatio.blockedDamage(), 30.0D),
                String.valueOf(cappedByRatio.blockedDamage()));
        check("低蓝（25 / 100）：消耗 3 魔力",
                close(cappedByRatio.manaSpent(), 3.0D),
                String.valueOf(cappedByRatio.manaSpent()));

        // ---- 魔力真的封顶：只剩 20.5（下限 20）→ 可用 0.5 → 只能挡 5 ----
        MagicianEffects.BarrierResult cappedByMana =
                MagicianEffects.manaBarrierMitigation(100.0D, 20.5D, 100.0D);
        check("魔力封顶（20.5 / 100）：只挡 5",
                close(cappedByMana.blockedDamage(), 5.0D),
                String.valueOf(cappedByMana.blockedDamage()));
        check("魔力封顶（20.5 / 100）：消耗 0.5 魔力",
                close(cappedByMana.manaSpent(), 0.5D),
                String.valueOf(cappedByMana.manaSpent()));

        // ---- 20% 下限：刚好等于下限也不生效 ----
        check("魔力恰好在 20% 下限：不生效",
                close(MagicianEffects.manaBarrierMitigation(100.0D, 20.0D, 100.0D).blockedDamage(), 0.0D),
                String.valueOf(MagicianEffects.manaBarrierMitigation(100.0D, 20.0D, 100.0D)
                        .blockedDamage()));
        check("魔力低于 20% 下限：不生效",
                close(MagicianEffects.manaBarrierMitigation(100.0D, 19.9D, 100.0D).blockedDamage(), 0.0D),
                String.valueOf(MagicianEffects.manaBarrierMitigation(100.0D, 19.9D, 100.0D)
                        .blockedDamage()));

        // ---- 小伤害：按比例挡 30%，耗蓝不足 1 点 ----
        MagicianEffects.BarrierResult small = MagicianEffects.manaBarrierMitigation(10.0D, 1000.0D, 1000.0D);
        check("小伤害（10）：挡 3", close(small.blockedDamage(), 3.0D),
                String.valueOf(small.blockedDamage()));
        check("小伤害（10）：消耗 0.3 魔力", close(small.manaSpent(), 0.3D),
                String.valueOf(small.manaSpent()));

        // ---- 边界：伤害 <= 0 / 魔力 <= 0 / 上限 <= 0 ----
        check("负伤害：不结算",
                close(MagicianEffects.manaBarrierMitigation(-10.0D, 1000.0D, 1000.0D).blockedDamage(), 0.0D),
                "负伤害被结算了");
        check("0 伤害：不结算",
                close(MagicianEffects.manaBarrierMitigation(0.0D, 1000.0D, 1000.0D).blockedDamage(), 0.0D),
                "0 伤害被结算了");
        check("0 魔力：不结算",
                close(MagicianEffects.manaBarrierMitigation(100.0D, 0.0D, 1000.0D).blockedDamage(), 0.0D),
                "0 魔力被结算了");
        check("0 上限：不结算",
                close(MagicianEffects.manaBarrierMitigation(100.0D, 1000.0D, 0.0D).blockedDamage(), 0.0D),
                "0 上限被结算了");

        // ---- 不变量：不会挡超过伤害的 30%，不会把魔力抽到下限以下 ----
        boolean invariants = true;
        for (double damage : new double[]{1.0D, 7.5D, 33.0D, 100.0D, 250.0D}) {
            for (double current : new double[]{0.0D, 5.0D, 20.0D, 21.0D, 50.0D, 100.0D, 1000.0D}) {
                MagicianEffects.BarrierResult result =
                        MagicianEffects.manaBarrierMitigation(damage, current, 100.0D);
                if (result.blockedDamage() > damage * 0.30D + EPS) {
                    invariants = false;
                }
                if (result.manaSpent() > Math.max(0.0D, current - 20.0D) + EPS) {
                    invariants = false;
                }
                if (result.blockedDamage() < 0.0D || result.manaSpent() < 0.0D) {
                    invariants = false;
                }
            }
        }
        check("不变量：挡伤 ≤ 30%、耗蓝 ≤ 可用魔力、两者非负", invariants, "公式越界");
    }

    // ==================================================================
    // 13 个新节点的前置 / 互斥规则
    // ==================================================================

    private static void checkNodeRules() {
        BloodOath job = BloodOath.MAGICIAN;

        // ---- 13 个节点必须都属于魔法师树（漏一个就说明追加位置/职业写错了）----
        SkillNode[] p2Nodes = {
                SkillNode.CHAIN_GLYPH,
                SkillNode.ARCANE_MATRIX,
                SkillNode.OVERLOAD_GLYPH,
                SkillNode.SINGULARITY_COLLAPSE,
                SkillNode.MAGICIAN_ELEMENTAL_SURGE,
                SkillNode.RUNE_RESONANCE,
                SkillNode.RUNE_FLURRY,
                SkillNode.ARCANE_SWORD_STORM,
                SkillNode.RUNE_OVERLOAD,
                SkillNode.SPELLBLADE_JUDGMENT,
                SkillNode.ARCANE_FLOW,
                SkillNode.MANA_BARRIER,
                SkillNode.QUICK_CASTING
        };
        check("P2-3 共 13 个新节点", p2Nodes.length == 13,
                String.valueOf(p2Nodes.length));
        boolean allMagician = true;
        for (SkillNode node : p2Nodes) {
            if (node.job() != BloodOath.MAGICIAN || SkillNode.byId(node.id()) != node) {
                allMagician = false;
                break;
            }
        }
        check("13 个节点都属于魔法师树且能按 id 反查", allMagician, "有节点归属/反查错误");

        // ---- 前置连线（13 条，逐条列出，改树时这里会立刻红）----
        check("前置：连锁铭文 ← 定位魔符",
                "magician_glyph_locate".equals(SkillNode.CHAIN_GLYPH.requiredId()),
                String.valueOf(SkillNode.CHAIN_GLYPH.requiredId()));
        check("前置：奥术法阵 ← 连锁铭文",
                "chain_glyph".equals(SkillNode.ARCANE_MATRIX.requiredId()),
                String.valueOf(SkillNode.ARCANE_MATRIX.requiredId()));
        check("前置：过载铭文 ← 定位魔符",
                "magician_glyph_locate".equals(SkillNode.OVERLOAD_GLYPH.requiredId()),
                String.valueOf(SkillNode.OVERLOAD_GLYPH.requiredId()));
        check("前置：奇点坍缩 ← 过载铭文",
                "overload_glyph".equals(SkillNode.SINGULARITY_COLLAPSE.requiredId()),
                String.valueOf(SkillNode.SINGULARITY_COLLAPSE.requiredId()));
        check("前置：元素涌流是并列根（requiredId == null）",
                SkillNode.MAGICIAN_ELEMENTAL_SURGE.requiredId() == null,
                String.valueOf(SkillNode.MAGICIAN_ELEMENTAL_SURGE.requiredId()));
        check("前置：符文共鸣 ← 元素涌流",
                "magician_elemental_surge".equals(SkillNode.RUNE_RESONANCE.requiredId()),
                String.valueOf(SkillNode.RUNE_RESONANCE.requiredId()));
        check("前置：符文疾风 ← 符文共鸣",
                "rune_resonance".equals(SkillNode.RUNE_FLURRY.requiredId()),
                String.valueOf(SkillNode.RUNE_FLURRY.requiredId()));
        check("前置：剑刃风暴 ← 符文疾风",
                "rune_flurry".equals(SkillNode.ARCANE_SWORD_STORM.requiredId()),
                String.valueOf(SkillNode.ARCANE_SWORD_STORM.requiredId()));
        check("前置：符文过载 ← 符文共鸣",
                "rune_resonance".equals(SkillNode.RUNE_OVERLOAD.requiredId()),
                String.valueOf(SkillNode.RUNE_OVERLOAD.requiredId()));
        check("前置：咒剑裁决 ← 符文过载",
                "rune_overload".equals(SkillNode.SPELLBLADE_JUDGMENT.requiredId()),
                String.valueOf(SkillNode.SPELLBLADE_JUDGMENT.requiredId()));
        check("前置：奥术流转是通用根（requiredId == null）",
                SkillNode.ARCANE_FLOW.requiredId() == null,
                String.valueOf(SkillNode.ARCANE_FLOW.requiredId()));
        check("前置：法力屏障 ← 奥术流转",
                "arcane_flow".equals(SkillNode.MANA_BARRIER.requiredId()),
                String.valueOf(SkillNode.MANA_BARRIER.requiredId()));
        check("前置：快速咏唱 ← 奥术流转",
                "arcane_flow".equals(SkillNode.QUICK_CASTING.requiredId()),
                String.valueOf(SkillNode.QUICK_CASTING.requiredId()));

        // ---- 互斥组 ----
        check("互斥：两个根 magician_root（魔符铭刻 / 元素涌流）",
                "magician_root".equals(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.exclusiveGroup())
                        && SkillNode.MAGICIAN_GLYPH_INSCRIPTION.exclusiveGroup()
                        .equals(SkillNode.MAGICIAN_ELEMENTAL_SURGE.exclusiveGroup()),
                SkillNode.MAGICIAN_GLYPH_INSCRIPTION.exclusiveGroup() + " / "
                        + SkillNode.MAGICIAN_ELEMENTAL_SURGE.exclusiveGroup());
        check("互斥：魔符分支 magician_glyph_branch（连锁 / 过载）",
                "magician_glyph_branch".equals(SkillNode.CHAIN_GLYPH.exclusiveGroup())
                        && SkillNode.CHAIN_GLYPH.exclusiveGroup()
                        .equals(SkillNode.OVERLOAD_GLYPH.exclusiveGroup()),
                SkillNode.CHAIN_GLYPH.exclusiveGroup() + " / "
                        + SkillNode.OVERLOAD_GLYPH.exclusiveGroup());
        check("互斥：魔剑士分支 magician_spellblade_branch（疾风 / 过载）",
                "magician_spellblade_branch".equals(SkillNode.RUNE_FLURRY.exclusiveGroup())
                        && SkillNode.RUNE_FLURRY.exclusiveGroup()
                        .equals(SkillNode.RUNE_OVERLOAD.exclusiveGroup()),
                SkillNode.RUNE_FLURRY.exclusiveGroup() + " / "
                        + SkillNode.RUNE_OVERLOAD.exclusiveGroup());
        check("互斥：通用树分支 magician_common_branch（屏障 / 快速咏唱）",
                "magician_common_branch".equals(SkillNode.MANA_BARRIER.exclusiveGroup())
                        && SkillNode.MANA_BARRIER.exclusiveGroup()
                        .equals(SkillNode.QUICK_CASTING.exclusiveGroup()),
                SkillNode.MANA_BARRIER.exclusiveGroup() + " / "
                        + SkillNode.QUICK_CASTING.exclusiveGroup());
        check("互斥：四个终端不在互斥组（各自分支的终端）",
                SkillNode.ARCANE_MATRIX.exclusiveGroup() == null
                        && SkillNode.SINGULARITY_COLLAPSE.exclusiveGroup() == null
                        && SkillNode.ARCANE_SWORD_STORM.exclusiveGroup() == null
                        && SkillNode.SPELLBLADE_JUDGMENT.exclusiveGroup() == null,
                "终端被塞进互斥组了");
        check("互斥：奥术流转不属于任何互斥组",
                SkillNode.ARCANE_FLOW.exclusiveGroup() == null,
                String.valueOf(SkillNode.ARCANE_FLOW.exclusiveGroup()));

        // ---- 规则判定 ----
        check("规则：缺前置的连锁铭文不能学",
                SkillTreeRules.canLearn(SkillNode.CHAIN_GLYPH, job, learned(), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：学了定位魔符后连锁铭文可学",
                SkillTreeRules.canLearn(SkillNode.CHAIN_GLYPH, job,
                        learned(SkillNode.MAGICIAN_GLYPH_LOCATE.id()), 2).ok(), "被拒");
        check("规则：学了连锁铭文后过载铭文被互斥",
                SkillTreeRules.canLearn(SkillNode.OVERLOAD_GLYPH, job,
                        learned(SkillNode.MAGICIAN_GLYPH_LOCATE.id(),
                                SkillNode.CHAIN_GLYPH.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了过载铭文后连锁铭文被互斥",
                SkillTreeRules.canLearn(SkillNode.CHAIN_GLYPH, job,
                        learned(SkillNode.MAGICIAN_GLYPH_LOCATE.id(),
                                SkillNode.OVERLOAD_GLYPH.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：奥术法阵不能跳过连锁铭文",
                SkillTreeRules.canLearn(SkillNode.ARCANE_MATRIX, job,
                        learned(SkillNode.MAGICIAN_GLYPH_LOCATE.id()), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：奇点坍缩不能跳过过载铭文（B 线终端）",
                SkillTreeRules.canLearn(SkillNode.SINGULARITY_COLLAPSE, job,
                        learned(SkillNode.MAGICIAN_GLYPH_LOCATE.id(),
                                SkillNode.CHAIN_GLYPH.id(),
                                SkillNode.ARCANE_MATRIX.id()), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：学了魔符铭刻后元素涌流被互斥",
                SkillTreeRules.canLearn(SkillNode.MAGICIAN_ELEMENTAL_SURGE, job,
                        learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了元素涌流后魔符铭刻被互斥",
                SkillTreeRules.canLearn(SkillNode.MAGICIAN_GLYPH_INSCRIPTION, job,
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了元素涌流后符文共鸣可学",
                SkillTreeRules.canLearn(SkillNode.RUNE_RESONANCE, job,
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id()), 2).ok(), "被拒");
        check("规则：学了符文疾风后符文过载被互斥",
                SkillTreeRules.canLearn(SkillNode.RUNE_OVERLOAD, job,
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id(),
                                SkillNode.RUNE_RESONANCE.id(),
                                SkillNode.RUNE_FLURRY.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了符文过载后符文疾风被互斥",
                SkillTreeRules.canLearn(SkillNode.RUNE_FLURRY, job,
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id(),
                                SkillNode.RUNE_RESONANCE.id(),
                                SkillNode.RUNE_OVERLOAD.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：剑刃风暴不能跳过符文疾风",
                SkillTreeRules.canLearn(SkillNode.ARCANE_SWORD_STORM, job,
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id(),
                                SkillNode.RUNE_RESONANCE.id()), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：咒剑裁决不能跳过符文过载",
                SkillTreeRules.canLearn(SkillNode.SPELLBLADE_JUDGMENT, job,
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id(),
                                SkillNode.RUNE_RESONANCE.id()), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：通用树根与两条流派都不互斥（学了元素涌流后仍可点奥术流转）",
                SkillTreeRules.canLearn(SkillNode.ARCANE_FLOW, job,
                        learned(SkillNode.MAGICIAN_ELEMENTAL_SURGE.id()), 2).ok(), "被拒");
        check("规则：法力屏障与快速咏唱互斥",
                SkillTreeRules.canLearn(SkillNode.QUICK_CASTING, job,
                        learned(SkillNode.ARCANE_FLOW.id(),
                                SkillNode.MANA_BARRIER.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：法力屏障不能跳过奥术流转",
                SkillTreeRules.canLearn(SkillNode.MANA_BARRIER, job, learned(), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：点数不足时最后才报 NOT_ENOUGH_POINTS",
                SkillTreeRules.canLearn(SkillNode.ARCANE_FLOW, job, learned(), 0).failure()
                        == SkillTreeRules.Failure.NOT_ENOUGH_POINTS, "顺序变了");
    }

    // ==================================================================
    // 旧口径兼容（GlyphChecks / 0.x 依赖，P2-3 不允许破坏）
    // ==================================================================

    private static void checkLegacyCompatibility() {
        check("旧：魔符铭刻法伤倍率仍是 1.10",
                close(MagicianEffects.SPELL_DAMAGE_MULTIPLIER, 1.10D),
                String.valueOf(MagicianEffects.SPELL_DAMAGE_MULTIPLIER));
        check("旧：没学铭刻时 spellDamageMultiplier = 1.0",
                close(MagicianEffects.spellDamageMultiplier(learned()), 1.0D),
                String.valueOf(MagicianEffects.spellDamageMultiplier(learned())));
        check("旧：学了铭刻时 spellDamageMultiplier = 1.10",
                close(MagicianEffects.spellDamageMultiplier(
                        learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id())), 1.10D),
                String.valueOf(MagicianEffects.spellDamageMultiplier(
                        learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id()))));
        check("旧：spellDamage(10) = 11",
                close(MagicianEffects.spellDamage(
                        learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id()), 10.0F), 11.0D),
                String.valueOf(MagicianEffects.spellDamage(
                        learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id()), 10.0F)));
        check("旧：spellDamage(0) 原样返回 0",
                close(MagicianEffects.spellDamage(learned(), 0.0F), 0.0D),
                String.valueOf(MagicianEffects.spellDamage(learned(), 0.0F)));
        check("旧：hasInscription 对空集合返回 false",
                !MagicianEffects.hasInscription(null), "空值被当成已学");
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
        check("奇点法术基准", MagicianEffects.SPELL_BASE_ATTACK == 8.0D, "8.0");
        check("冷却下限", MagicianEffects.cooldownTicks(100, 0D) == 1L, "0x");
        check("缩短并四舍五入", MagicianEffects.cooldownTicks(101, 0.5D) == 51L, "0.5x");
        check("延长冷却", MagicianEffects.cooldownTicks(100, 1.5D) == 150L, "1.5x");
        for (String lang : new String[]{"zh_cn", "en_us"}) {
            String path = "/assets/isekai_life/lang/" + lang + ".json";
            try (var stream = MagicianP2Checks.class.getResourceAsStream(path)) {
                if (stream == null) {
                    check("语言文件", false, path);
                    continue;
                }
                var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(
                        stream, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                for (String suffix : new String[]{"arcane_matrix_ready",
                        "singularity_collapse_cast",
                        "arcane_sword_storm_cast",
                        "spellblade_judgment_cast"}) {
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
