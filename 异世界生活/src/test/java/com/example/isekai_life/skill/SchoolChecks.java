package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 三个新职业流派的自检：数值口径、互斥、前置、弓类识别。
 *
 * <p>和 {@code AssassinChecks} 一样，全部是纯逻辑断言——不碰 Minecraft 类，
 * 所以能挂在 {@code gradlew selfCheck} 上（本工程路径含中文，Gradle test worker 起不来）。
 * 这些数值在游戏里各要造一次状态才能看到，写成断言一秒验证。</p>
 */
public final class SchoolChecks {

    private static int failures;
    private static int total;

    private SchoolChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkJobsAvailable();
        checkRanger();
        checkPriest();
        checkSwordsman();
        checkBowDetection();

        System.out.println(String.format(Locale.ROOT,
                "SCHOOLCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------

    private static void checkJobsAvailable() {
        check("剑士可以刻印（有盾卫流派节点）", BloodOath.SWORDSMAN.isAvailable(), "仍不可刻印");
        check("牧师可以刻印（有治愈/伤害流派节点）", BloodOath.PRIEST.isAvailable(), "仍不可刻印");
        check("游侠可以刻印（有极限/迅捷流派节点）", BloodOath.RANGER.isAvailable(), "仍不可刻印");
        check("魔法师可以刻印（有魔符铭刻/定位魔符节点）", BloodOath.MAGICIAN.isAvailable(), "仍不可刻印");
        check("可刻印职业共 6 条", BloodOath.selectable().length == 6,
                String.valueOf(BloodOath.selectable().length));
    }

    // ------------------------------------------------------------------
    // 游侠
    // ------------------------------------------------------------------
    private static void checkRanger() {
        BloodOath job = BloodOath.RANGER;
        check("游侠两个流派同属互斥组",
                SkillNode.RANGER_EXTREME.exclusiveGroup() != null
                        && SkillNode.RANGER_EXTREME.exclusiveGroup()
                        .equals(SkillNode.RANGER_SWIFT.exclusiveGroup()),
                SkillNode.RANGER_EXTREME.exclusiveGroup() + " / " + SkillNode.RANGER_SWIFT.exclusiveGroup());
        check("游侠两个流派都是根节点（没有前置）",
                SkillNode.RANGER_EXTREME.requiredId() == null
                        && SkillNode.RANGER_SWIFT.requiredId() == null, "有前置");
        check("学了极限流派后迅捷流派被互斥",
                SkillTreeRules.canLearn(SkillNode.RANGER_SWIFT, job,
                        learned("ranger_extreme"), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("学了迅捷流派后极限流派被互斥",
                SkillTreeRules.canLearn(SkillNode.RANGER_EXTREME, job,
                        learned("ranger_swift"), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("两个流派都学过（脏数据）时归一到极限流派",
                RangerEffects.school(learned("ranger_extreme", "ranger_swift")) == RangerEffects.School.EXTREME,
                String.valueOf(RangerEffects.school(learned("ranger_extreme", "ranger_swift"))));

        Set<String> none = learned();
        Set<String> extreme = learned("ranger_extreme");
        Set<String> swift = learned("ranger_swift");

        check("未学流派：护甲效率 100%",
                close(RangerEffects.armorEfficiency(none), 1.0D),
                String.valueOf(RangerEffects.armorEfficiency(none)));
        check("极限流派：护甲效率 0（不享受护甲加成）",
                close(RangerEffects.armorEfficiency(extreme), 0.0D),
                String.valueOf(RangerEffects.armorEfficiency(extreme)));
        check("迅捷流派：护甲效率 0.60",
                close(RangerEffects.armorEfficiency(swift), 0.60D),
                String.valueOf(RangerEffects.armorEfficiency(swift)));
        check("极限流派：受到伤害 ×2",
                close(RangerEffects.damageTakenMultiplier(extreme), 2.0D),
                String.valueOf(RangerEffects.damageTakenMultiplier(extreme)));
        check("迅捷流派：受到伤害不受影响",
                close(RangerEffects.damageTakenMultiplier(swift), 1.0D),
                String.valueOf(RangerEffects.damageTakenMultiplier(swift)));
        check("极限流派：造成伤害 ×2（攻击伤害 +100%）",
                close(RangerEffects.damageDealtMultiplier(extreme), 2.0D),
                String.valueOf(RangerEffects.damageDealtMultiplier(extreme)));
        check("迅捷流派：造成伤害不受影响",
                close(RangerEffects.damageDealtMultiplier(swift), 1.0D),
                String.valueOf(RangerEffects.damageDealtMultiplier(swift)));

        check("基准闪避窗口 10 tick（0.5 秒）", RangerEffects.dodgeWindowTicks(none) == 10,
                String.valueOf(RangerEffects.dodgeWindowTicks(none)));
        check("迅捷流派：闪避窗口翻倍到 20 tick", RangerEffects.dodgeWindowTicks(swift) == 20,
                String.valueOf(RangerEffects.dodgeWindowTicks(swift)));
        check("基准完美闪避窗口 6 tick（0.3 秒）", RangerEffects.perfectWindowTicks(none) == 6,
                String.valueOf(RangerEffects.perfectWindowTicks(none)));
        check("迅捷流派：完美闪避窗口翻倍到 12 tick", RangerEffects.perfectWindowTicks(swift) == 12,
                String.valueOf(RangerEffects.perfectWindowTicks(swift)));
        check("极限流派：窗口不翻倍", RangerEffects.perfectWindowTicks(extreme) == 6,
                String.valueOf(RangerEffects.perfectWindowTicks(extreme)));
        check("窗口边界：第 12 tick 仍算完美（迅捷）",
                RangerEffects.withinPerfectWindow(swift, 12), "边界被排除");
        check("窗口边界：第 13 tick 不算完美（迅捷）",
                !RangerEffects.withinPerfectWindow(swift, 13), "边界放宽了");

        check("普通闪避增伤 ×1.5", close(RangerEffects.dodgeBuffMultiplier(false), 1.5D),
                String.valueOf(RangerEffects.dodgeBuffMultiplier(false)));
        check("完美闪避增伤 ×2.0", close(RangerEffects.dodgeBuffMultiplier(true), 2.0D),
                String.valueOf(RangerEffects.dodgeBuffMultiplier(true)));
        check("极限流派：增伤有效期内 ×1.5（普通）",
                close(RangerEffects.activeBuffMultiplier(extreme, false, 100L, 200L), 1.5D),
                String.valueOf(RangerEffects.activeBuffMultiplier(extreme, false, 100L, 200L)));
        check("极限流派：增伤有效期内 ×2.0（完美）",
                close(RangerEffects.activeBuffMultiplier(extreme, true, 100L, 200L), 2.0D),
                String.valueOf(RangerEffects.activeBuffMultiplier(extreme, true, 100L, 200L)));
        check("极限流派：超过截止刻后回到 ×1.0",
                close(RangerEffects.activeBuffMultiplier(extreme, true, 201L, 200L), 1.0D),
                String.valueOf(RangerEffects.activeBuffMultiplier(extreme, true, 201L, 200L)));
        check("迅捷流派：没有闪避增伤（收益在额外箭上）",
                close(RangerEffects.activeBuffMultiplier(swift, true, 100L, 200L), 1.0D),
                String.valueOf(RangerEffects.activeBuffMultiplier(swift, true, 100L, 200L)));

        check("极限流派：不给额外箭", RangerEffects.extraArrows(extreme, true) == 0,
                String.valueOf(RangerEffects.extraArrows(extreme, true)));
        check("迅捷流派：普通闪避多 1 箭", RangerEffects.extraArrows(swift, false) == 1,
                String.valueOf(RangerEffects.extraArrows(swift, false)));
        check("迅捷流派：完美闪避多 2 箭", RangerEffects.extraArrows(swift, true) == 2,
                String.valueOf(RangerEffects.extraArrows(swift, true)));
        check("额外箭取较大值而不是相加（1 + 2 → 2）",
                RangerEffects.mergeExtraArrows(1, 2) == 2, String.valueOf(RangerEffects.mergeExtraArrows(1, 2)));
        check("额外箭有硬上限 2", RangerEffects.mergeExtraArrows(2, 2) == 2,
                String.valueOf(RangerEffects.mergeExtraArrows(2, 2)));
        check("额外箭数不会为负", RangerEffects.mergeExtraArrows(0, -3) == 0,
                String.valueOf(RangerEffects.mergeExtraArrows(0, -3)));

        // 增伤档位合并（这组是「完美过一次就永远 2 倍」那个 bug 的护栏）
        check("普通闪避不会把完美档降级",
                RangerEffects.buffBecomesPerfect(true, true, false), "完美档被普通闪避覆盖了");
        check("完美闪避把普通档升级",
                RangerEffects.buffBecomesPerfect(false, true, true), "没升级");
        check("旧增伤已过期时不能继承它的完美档",
                !RangerEffects.buffBecomesPerfect(true, false, false), "过期档位被继承");
        check("旧增伤未过期时取较晚的截止刻",
                RangerEffects.buffUntilAfter(200L, 100L, 150L) == 200L,
                String.valueOf(RangerEffects.buffUntilAfter(200L, 100L, 150L)));
        check("旧增伤已过期时只取新的截止刻",
                RangerEffects.buffUntilAfter(50L, 100L, 150L) == 150L,
                String.valueOf(RangerEffects.buffUntilAfter(50L, 100L, 150L)));
    }

    // ------------------------------------------------------------------
    // 牧师
    // ------------------------------------------------------------------
    private static void checkPriest() {
        BloodOath job = BloodOath.PRIEST;
        check("牧师两个流派同属互斥组",
                SkillNode.PRIEST_HEALING.exclusiveGroup() != null
                        && SkillNode.PRIEST_HEALING.exclusiveGroup()
                        .equals(SkillNode.PRIEST_DAMAGE.exclusiveGroup()),
                String.valueOf(SkillNode.PRIEST_HEALING.exclusiveGroup()));
        check("学了治愈流派后伤害流派被互斥",
                SkillTreeRules.canLearn(SkillNode.PRIEST_DAMAGE, job,
                        learned("priest_healing"), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("学了伤害流派后治愈流派被互斥",
                SkillTreeRules.canLearn(SkillNode.PRIEST_HEALING, job,
                        learned("priest_damage"), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");

        Set<String> healing = learned("priest_healing");
        Set<String> damage = learned("priest_damage");

        check("未学流派：治疗量不变",
                close(PriestEffects.healedAmount(learned(), 4.0D), 4.0D),
                String.valueOf(PriestEffects.healedAmount(learned(), 4.0D)));
        check("治愈流派：治疗 +50%（4 → 6）",
                close(PriestEffects.healedAmount(healing, 4.0D), 6.0D),
                String.valueOf(PriestEffects.healedAmount(healing, 4.0D)));
        check("伤害流派：治疗量不改（它把治疗改成扣血，不走这条路）",
                close(PriestEffects.healedAmount(damage, 4.0D), 4.0D),
                String.valueOf(PriestEffects.healedAmount(damage, 4.0D)));
        check("治愈流派：伤害法术 −80%（10 → 2）",
                close(PriestEffects.spellDamage(healing, 10.0D), 2.0D),
                String.valueOf(PriestEffects.spellDamage(healing, 10.0D)));
        check("伤害流派：伤害法术不打折",
                close(PriestEffects.spellDamage(damage, 10.0D), 10.0D),
                String.valueOf(PriestEffects.spellDamage(damage, 10.0D)));
        check("伤害流派：法术伤害的 50% 转队友治疗（10 → 5）",
                close(PriestEffects.teammateHeal(damage, 10.0D), 5.0D),
                String.valueOf(PriestEffects.teammateHeal(damage, 10.0D)));
        check("治愈流派：不给队友回血",
                close(PriestEffects.teammateHeal(healing, 10.0D), 0.0D),
                String.valueOf(PriestEffects.teammateHeal(healing, 10.0D)));
        check("伤害流派：治疗转伤害是等量（6 → 6）",
                close(PriestEffects.healingTurnedIntoDamage(6.0D), 6.0D),
                String.valueOf(PriestEffects.healingTurnedIntoDamage(6.0D)));
        check("伤害流派：负数治疗不会变成回血",
                close(PriestEffects.healingTurnedIntoDamage(-6.0D), 0.0D),
                String.valueOf(PriestEffects.healingTurnedIntoDamage(-6.0D)));
        check("治疗量公式与新生魔艺一致（4 + 2×1.5 = 7）",
                close(PriestEffects.baseHealAmount(4.0D, 2.0D, 1.5D), 7.0D),
                String.valueOf(PriestEffects.baseHealAmount(4.0D, 2.0D, 1.5D)));
        check("治疗部件识别：glyph_heal 是治疗",
                PriestEffects.isHealingGlyph("glyph_heal"), "没认出来");
        check("治疗部件识别：glyph_harm 不是治疗",
                !PriestEffects.isHealingGlyph("glyph_harm"), "误判");
        check("伤害法术识别：实现 IDamageEffect 且不是治疗",
                PriestEffects.isDamageSpell(true, false), "误判");
        check("治疗部件虽然也实现 IDamageEffect，但不算伤害法术",
                !PriestEffects.isDamageSpell(true, true), "误判");
    }

    // ------------------------------------------------------------------
    // 剑士
    // ------------------------------------------------------------------
    private static void checkSwordsman() {
        BloodOath job = BloodOath.SWORDSMAN;
        check("盾卫流派是根节点", SkillNode.SWORDSMAN_SHIELD_GUARD.requiredId() == null, "有前置");
        check("盾牌反击的前置是盾卫流派",
                "swordsman_shield_guard".equals(SkillNode.SWORDSMAN_SHIELD_COUNTER.requiredId()),
                String.valueOf(SkillNode.SWORDSMAN_SHIELD_COUNTER.requiredId()));
        // P2-1 起盾卫流派进互斥组 swordsman_root：与并列根「剑意」二选一（盾卫 vs 纯刃，两套持械姿态）。
        // ⚠ 互斥组名与 requiredId 无关——它仍是根节点（requiredId == null），
        //   只是「还没学另一个根」才有资格点它。
        check("盾卫流派在互斥组 swordsman_root（与剑意二选一）",
                "swordsman_root".equals(SkillNode.SWORDSMAN_SHIELD_GUARD.exclusiveGroup()),
                String.valueOf(SkillNode.SWORDSMAN_SHIELD_GUARD.exclusiveGroup()));
        check("盾牌反击没有互斥组",
                SkillNode.SWORDSMAN_SHIELD_COUNTER.exclusiveGroup() == null,
                String.valueOf(SkillNode.SWORDSMAN_SHIELD_COUNTER.exclusiveGroup()));
        check("两枚图标平行摆放：同一行、相邻两列",
                SkillNode.SWORDSMAN_SHIELD_GUARD.row() == SkillNode.SWORDSMAN_SHIELD_COUNTER.row()
                        && SkillNode.SWORDSMAN_SHIELD_COUNTER.column()
                        == SkillNode.SWORDSMAN_SHIELD_GUARD.column() + 1,
                SkillNode.SWORDSMAN_SHIELD_GUARD.column() + "," + SkillNode.SWORDSMAN_SHIELD_GUARD.row()
                        + " / " + SkillNode.SWORDSMAN_SHIELD_COUNTER.column() + ","
                        + SkillNode.SWORDSMAN_SHIELD_COUNTER.row());

        check("没学盾卫流派时盾牌反击未解锁",
                SkillTreeRules.canLearn(SkillNode.SWORDSMAN_SHIELD_COUNTER, job, learned(), 5).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("学了盾卫流派后盾牌反击可学（不互斥）",
                SkillTreeRules.canLearn(SkillNode.SWORDSMAN_SHIELD_COUNTER, job,
                        learned("swordsman_shield_guard"), 2).ok(), "被拒");
        check("两个都学过时互斥归一化不会丢掉任何一个",
                SkillTreeRules.normalise(
                        learned("swordsman_shield_guard", "swordsman_shield_counter")).size() == 2,
                String.valueOf(SkillTreeRules.normalise(
                        learned("swordsman_shield_guard", "swordsman_shield_counter"))));

        check("反击窗口：第 10 tick 仍算命中（0.5 秒边界）",
                SwordsmanEffects.withinCounterWindow(100L, 110L), "边界被排除");
        check("反击窗口：第 11 tick 作废",
                !SwordsmanEffects.withinCounterWindow(100L, 111L), "窗口放宽了");
        check("反击窗口：按下时刻早于受伤时刻不算",
                !SwordsmanEffects.withinCounterWindow(100L, 99L), "负延迟被接受");
        check("返还伤害为全额（6 → 6）",
                close(SwordsmanEffects.reflectedDamage(6.0D), 6.0D),
                String.valueOf(SwordsmanEffects.reflectedDamage(6.0D)));
        check("挑衅：目标不是你且敌对 → 抢",
                SwordsmanEffects.shouldTaunt(true, false), "没抢");
        check("挑衅：目标已经是你 → 不动",
                !SwordsmanEffects.shouldTaunt(true, true), "多此一举");
        check("挑衅：中立生物 → 不碰",
                !SwordsmanEffects.shouldTaunt(false, false), "把中立生物变成敌人");
        check("挑衅半径 16 格", close(SwordsmanEffects.TAUNT_RADIUS, 16.0D),
                String.valueOf(SwordsmanEffects.TAUNT_RADIUS));
        check("盾卫流派与反击都学过 → isActive",
                SwordsmanEffects.isActive(learned("swordsman_shield_guard", "swordsman_shield_counter")),
                "判成没生效");
        check("都没学 → 不生效", !SwordsmanEffects.isActive(learned()), "判成生效");
    }

    // ------------------------------------------------------------------
    // 弓类识别（P1nero 的弓与匠魂长弓）
    // ------------------------------------------------------------------
    private static void checkBowDetection() {
        check("原版弓算弓类", BowDodge.isBowLike("minecraft", "bow"), "没认出来");
        check("原版弩算弓类", BowDodge.isBowLike("minecraft", "crossbow"), "没认出来");
        check("匠魂长弓算弓类（tconstruct:longbow）",
                BowDodge.isBowLike("tconstruct", "longbow"), "没认出来");
        check("P1nero 的墨提斯算弓类（命名空间带 bow）",
                BowDodge.isBowLike("p1nero_bow", "mortis"), "没认出来");
        check("P1nero 的遗忘算弓类",
                BowDodge.isBowLike("p1nero_bow", "oblivionis"), "没认出来");
        check("碗不是弓（bowl 不能被 endsWith(bow) 误判）",
                !BowDodge.isBowLike("minecraft", "bowl"), "误判");
        check("石头不是弓", !BowDodge.isBowLike("minecraft", "stone"), "误判");
        check("完整 id 形式：tconstruct:longbow",
                BowDodge.isBowLike("tconstruct:longbow"), "没认出来");
        check("完整 id 形式：p1nero_bow:mortis",
                BowDodge.isBowLike("p1nero_bow:mortis"), "没认出来");
        check("完整 id 形式：minecraft:stone 不是弓",
                !BowDodge.isBowLike("minecraft:stone"), "误判");
        check("空 id 安全返回 false", !BowDodge.isBowLike(""), "炸了");

        // 射箭位移（墨提斯的漂移）
        check("墨提斯的射击动画算射箭位移",
                BowDodge.isShootDisplacement("p1nero_bow:biped/bow_auto1"), "没认出来");
        check("三连射的第三段也算",
                BowDodge.isShootDisplacement("p1nero_bow:biped/bow_auto3"), "没认出来");
        check("匠魂长弓的同名动画也算（不锁命名空间）",
                BowDodge.isShootDisplacement("epicfighttinkercompat:biped/bow_auto2"), "没认出来");
        check("EF 的普通闪避动画不算射箭位移",
                !BowDodge.isShootDisplacement("epicfight:biped/skill/roll_forward"), "误判");
        check("冲刺攻击不算射箭位移",
                !BowDodge.isShootDisplacement("p1nero_bow:biped/bow_dash_attack"), "误判");
        check("null 动画 id 安全返回 false", !BowDodge.isShootDisplacement(null), "炸了");
        check("位移 1.0 格刚好算漂移（阈值边界）", BowDodge.isDrift(1.0D), "边界被排除");
        check("位移 0.99 格不算漂移", !BowDodge.isDrift(0.99D), "阈值放宽了");
        check("位移被取消（0 格）不算漂移", !BowDodge.isDrift(0.0D), "取消键能刷收益");
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------
    private static Set<String> learned(String... ids) {
        return new LinkedHashSet<>(Arrays.asList(ids));
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-9D;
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
