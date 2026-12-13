package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.BerserkerWeaponRules.Kind;
import com.example.isekai_life.skill.KeySlotRouter.Action;
import com.example.isekai_life.skill.KeySlotRouter.Slot;
import com.example.isekai_life.skill.WeaponRules.WeaponKind;
import com.example.isekai_life.skill.WeaponRules.WeaponProfile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * P0 基础层自检：三根技能树、武器门禁、友军过滤、Boss 封顶、技能点经济。
 *
 * <h2>为什么这五组断言必须存在</h2>
 * 它们全都是「纯数据 / 纯函数」判定，坏掉的方式却都是玩家能立刻摸到的：
 * <ul>
 *   <li><b>三根校验</b>：多一个并列根 → 点数预算翻倍，玩家把两条流派都点满；</li>
 *   <li><b>武器门禁</b>：某档写错一个 {@code ==} → 弓能带盾、法术书能配盾，流派设定形同虚设；</li>
 *   <li><b>友军过滤</b>：漏掉宠物 → 玩家的狗被自己的 AOE 打死；</li>
 *   <li><b>Boss 封顶</b>：钳制方向写反 → 百分比伤害重新变成「无视 Boss 血量」；</li>
 *   <li><b>技能点经济</b>：增量算错 → 升级重复发点，或已发的点被倒扣。</li>
 * </ul>
 * 这些都不需要进游戏试，所以全部挂在 {@code gradlew selfCheck} 上（走零 MC 依赖的 main）。
 *
 * <p>⚠ 与 {@code SkillTreeChecks} 分工：那边管「树画得对不对」（坐标、互斥、图标、翻译），
 * 这边管「P0 这三根/门禁/经济的新规则对不对」。两边都碰 {@link SkillNode} 但断言不重叠。</p>
 */
public final class P0FoundationChecks {

    private static int failures;
    private static int total;

    private P0FoundationChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkRoots();
        checkWeaponKinds();
        checkWeaponProfiles();
        checkBloodRuleAgreement();
        checkProfileMapping();
        checkShieldForbidden();
        checkSlotRouter();
        checkNoLegacyKey();
        checkTeamRules();
        checkBossDamageRules();
        checkSkillPointEconomy();

        System.out.println(String.format(Locale.ROOT,
                "P0CHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 三根技能树
    // ------------------------------------------------------------------

    private static void checkRoots() {
        check("MAX_ROOTS_PER_JOB = 3（2 互斥根 + 1 通用根）",
                SkillTreeRules.MAX_ROOTS_PER_JOB == 3, "实际 " + SkillTreeRules.MAX_ROOTS_PER_JOB);
        check("rootsOf(null) 返回空表而不是 null",
                SkillTreeRules.rootsOf(null) != null && SkillTreeRules.rootsOf(null).isEmpty(),
                "实际 " + SkillTreeRules.rootsOf(null));
        check("无血誓（NONE）没有技能树",
                SkillTreeRules.rootsOf(BloodOath.NONE).isEmpty(),
                "实际 " + SkillTreeRules.rootsOf(BloodOath.NONE).size() + " 个根");
        check("NONE 的空树也算合法（筹备中不算违规）",
                SkillTreeRules.hasValidRoots(BloodOath.NONE), "hasValidRoots 为假");

        for (BloodOath job : BloodOath.values()) {
            if (job == BloodOath.NONE) {
                continue;
            }
            List<SkillNode> roots = SkillTreeRules.rootsOf(job);
            check(job.id() + "：有根节点", !roots.isEmpty(), "根数 " + roots.size());
            check(job.id() + "：根数不超过上限",
                    roots.size() <= SkillTreeRules.MAX_ROOTS_PER_JOB,
                    "根数 " + roots.size() + " > " + SkillTreeRules.MAX_ROOTS_PER_JOB);
            check(job.id() + "：hasValidRoots 通过", SkillTreeRules.hasValidRoots(job),
                    roots.size() + " 个根，通用根 "
                            + genericRoots(roots) + " 个");
            check(job.id() + "：通用根（互斥组为 null）最多 1 个",
                    genericRoots(roots) <= 1, "实际 " + genericRoots(roots) + " 个");
            for (SkillNode root : roots) {
                check(job.id() + "/" + root.id() + "：归属正确且确为根",
                        root.job() == job && root.requiredId() == null,
                        "job=" + root.job().id() + " requiredId=" + root.requiredId());
            }
        }

        // 具体数量：对着当前树的真实形状钉死，改结构时会立刻红
        // P1 起狂战士与刺客都长到了「3 根 = 2 互斥流派根 + 1 通用根」的满编形态：
        //   狂战士 无惧痛苦 / 血魔之怒 / 鲜血渴望；刺客 暗杀专家 / 影子大师 / 敏锐感知。
        check("狂战士 3 根（无惧痛苦 + 血魔之怒 + 鲜血渴望）",
                SkillTreeRules.rootsOf(BloodOath.BERSERKER).size() == 3,
                "实际 " + SkillTreeRules.rootsOf(BloodOath.BERSERKER).size());
        check("刺客 3 根（暗杀专家 + 影子大师 + 敏锐感知）",
                SkillTreeRules.rootsOf(BloodOath.ASSASSIN).size() == 3,
                "实际 " + SkillTreeRules.rootsOf(BloodOath.ASSASSIN).size());
        // P2-1 起剑士也长到「3 根 = 2 互斥流派根 + 1 通用根」：
        //   盾卫流派（swordsman_shield_guard）/ 剑意（swordsman_blade_intent）同属 swordsman_root 二选一，
        //   剑术根基（parry_mastery）是两条流派都能点的通用根（exclusiveGroup == null）。
        check("剑士 3 根（盾卫流派 + 剑意 + 剑术根基）",
                SkillTreeRules.rootsOf(BloodOath.SWORDSMAN).size() == 3,
                "实际 " + SkillTreeRules.rootsOf(BloodOath.SWORDSMAN).size());
        // P2-2 起游侠也长到「3 根 = 2 互斥流派根 + 1 通用根」：
        //   极限流派（ranger_extreme）/ 迅捷流派（ranger_swift）同属 ranger_school 二选一，
        //   箭袋整备（quiver_conservation）是两条流派都能点的通用根（exclusiveGroup == null）。
        check("游侠 3 根（极限 + 迅捷 + 箭袋整备）",
                SkillTreeRules.rootsOf(BloodOath.RANGER).size() == 3,
                "实际 " + SkillTreeRules.rootsOf(BloodOath.RANGER).size());
        // P2-3 起牧师同样长到「3 根 = 2 互斥流派根 + 1 通用根」：
        //   治愈流派（priest_healing）/ 伤害流派（priest_damage）由 priest_school 二选一，
        //   法力虔诚（mana_devotion）是两条流派都能点的通用根（exclusiveGroup == null）。
        check("牧师 3 根（治愈 + 伤害 + 法力虔诚）",
                SkillTreeRules.rootsOf(BloodOath.PRIEST).size() == 3,
                "实际 " + SkillTreeRules.rootsOf(BloodOath.PRIEST).size());
        // P2-3 起魔法师也长到 3 根：
        //   魔符铭刻（magician_glyph_inscription）/ 元素涌流（magician_elemental_surge）由
        //   magician_root 二选一，奥术流转（arcane_flow）是两条流派都能点的通用根。
        check("魔法师 3 根（魔符铭刻 + 元素涌流 + 奥术流转）",
                SkillTreeRules.rootsOf(BloodOath.MAGICIAN).size() == 3,
                "实际 " + SkillTreeRules.rootsOf(BloodOath.MAGICIAN).size());

        // rootsOf 必须与「requiredId == null」的枚举扫描结果完全一致（不能是手抄清单）
        for (BloodOath job : BloodOath.values()) {
            int expected = 0;
            for (SkillNode node : SkillNode.values()) {
                if (node.job() == job && node.requiredId() == null) {
                    expected++;
                }
            }
            check(job.id() + "：rootsOf 覆盖全部无前置节点",
                    SkillTreeRules.rootsOf(job).size() == expected,
                    "rootsOf=" + SkillTreeRules.rootsOf(job).size() + " 枚举扫描=" + expected);
        }
    }

    private static int genericRoots(List<SkillNode> roots) {
        int generic = 0;
        for (SkillNode root : roots) {
            if (root.exclusiveGroup() == null) {
                generic++;
            }
        }
        return generic;
    }

    // ------------------------------------------------------------------
    // 武器种类识别
    // ------------------------------------------------------------------

    private static void checkWeaponKinds() {
        // ---- 名字线索优先：顺序错了就是「弩变弓」「镰刀变长剑」「碗变武器」----
        eq("scythe → SCYTHE", WeaponRules.kindOf(null, "epicfight_dd:scythe"), WeaponKind.SCYTHE);
        eq("镰刀名字优先于 LONGSWORD 类别",
                WeaponRules.kindOf("LONGSWORD", "x.ScytheItem efn:crimson_moon"), WeaponKind.SCYTHE);
        eq("spell_book → SPELL_BOOK", WeaponRules.kindOf(null, "x:spell_book"), WeaponKind.SPELL_BOOK);
        eq("spellbook（无下划线）→ SPELL_BOOK",
                WeaponRules.kindOf(null, "x.ItemSpellbook"), WeaponKind.SPELL_BOOK);
        eq("wand → STAFF", WeaponRules.kindOf(null, "x:wand"), WeaponKind.STAFF);
        eq("staff → STAFF", WeaponRules.kindOf(null, "x:CasterStaff"), WeaponKind.STAFF);
        eq("casting_wand → STAFF", WeaponRules.kindOf(null, "x:casting_wand"), WeaponKind.STAFF);
        eq("shield → SHIELD", WeaponRules.kindOf(null, "minecraft:shield"), WeaponKind.SHIELD);
        eq("crossbow → CROSSBOW", WeaponRules.kindOf(null, "minecraft:crossbow"), WeaponKind.CROSSBOW);
        eq("bow → BOW", WeaponRules.kindOf(null, "minecraft:bow"), WeaponKind.BOW);
        // ⚠ 关键反例：碗含 bow，绝不能被当成弓
        eq("bowl 不是弓", WeaponRules.kindOf(null, "minecraft:bowl"), WeaponKind.EMPTY);
        eq("arrow → ARROW", WeaponRules.kindOf(null, "minecraft:arrow"), WeaponKind.ARROW);
        eq("rapier → RAPIER", WeaponRules.kindOf(null, "x:RapierItem"), WeaponKind.RAPIER);
        eq("tachi → TACHI", WeaponRules.kindOf(null, "x:TachiItem"), WeaponKind.TACHI);
        eq("uchigatana → UCHIGATANA", WeaponRules.kindOf(null, "x:uchigatana"), WeaponKind.UCHIGATANA);
        eq("katana → UCHIGATANA", WeaponRules.kindOf(null, "x:Katana"), WeaponKind.UCHIGATANA);
        eq("dagger → DAGGER", WeaponRules.kindOf(null, "x:DaggerItem"), WeaponKind.DAGGER);
        eq("线索大小写不敏感", WeaponRules.kindOf(null, "X.SCYTHE"), WeaponKind.SCYTHE);

        // ---- EpicFight 类别 ----
        eq("GREATSWORD", WeaponRules.kindOf("GREATSWORD", null), WeaponKind.GREATSWORD);
        eq("小写 greatsword", WeaponRules.kindOf("greatsword", null), WeaponKind.GREATSWORD);
        eq("带空白 SWORD", WeaponRules.kindOf(" SWORD ", null), WeaponKind.SWORD);
        eq("LONGSWORD", WeaponRules.kindOf("LONGSWORD", null), WeaponKind.LONGSWORD);
        eq("TACHI", WeaponRules.kindOf("TACHI", null), WeaponKind.TACHI);
        eq("UCHIGATANA", WeaponRules.kindOf("UCHIGATANA", null), WeaponKind.UCHIGATANA);
        eq("RAPIER", WeaponRules.kindOf("RAPIER", null), WeaponKind.RAPIER);
        eq("DAGGER", WeaponRules.kindOf("DAGGER", null), WeaponKind.DAGGER);
        eq("AXE", WeaponRules.kindOf("AXE", null), WeaponKind.AXE);
        eq("SHIELD", WeaponRules.kindOf("SHIELD", null), WeaponKind.SHIELD);
        eq("RANGED 无线索 → BOW", WeaponRules.kindOf("RANGED", null), WeaponKind.BOW);
        eq("RANGED + 弩线索 → CROSSBOW",
                WeaponRules.kindOf("RANGED", "minecraft:crossbow"), WeaponKind.CROSSBOW);
        eq("EF 的 EMPTY 类别 → EMPTY", WeaponRules.kindOf("EMPTY", null), WeaponKind.EMPTY);
        eq("空类别 → EMPTY", WeaponRules.kindOf(null, null), WeaponKind.EMPTY);
        eq("空白类别 → EMPTY", WeaponRules.kindOf("   ", null), WeaponKind.EMPTY);
        eq("未知名词类别 → OTHER", WeaponRules.kindOf("SPEAR", null), WeaponKind.OTHER);
        eq("未知类别且无线索 → OTHER", WeaponRules.kindOf("TRIDENT", "x:trident"), WeaponKind.OTHER);
    }

    // ------------------------------------------------------------------
    // 12 个流派的门禁正反例
    // ------------------------------------------------------------------

    private static void checkWeaponProfiles() {
        // ---- NONE：不限武器 ----
        allow("NONE：空手也算允许", WeaponProfile.NONE, WeaponKind.EMPTY, true, WeaponKind.EMPTY, true);
        allow("NONE：法杖 + 盾也允许", WeaponProfile.NONE, WeaponKind.STAFF, false, WeaponKind.SHIELD, true);
        allow("null 档位等同 NONE", null, WeaponKind.GREATSWORD, false, WeaponKind.SHIELD, true);
        check("BerserkerTank：主手读不到（null）→ 拒绝",
                !WeaponRules.allows(WeaponProfile.BERSERKER_TANK, null, true, WeaponKind.EMPTY),
                "null 主手被放行");

        // ---- 狂战士 · 承伤流 ----
        allow("承伤流：大剑 + 空副手", WeaponProfile.BERSERKER_TANK,
                WeaponKind.GREATSWORD, true, WeaponKind.EMPTY, true);
        allow("承伤流：大剑 + 盾", WeaponProfile.BERSERKER_TANK,
                WeaponKind.GREATSWORD, false, WeaponKind.SHIELD, true);
        allow("承伤流：大剑 + 匕首（副手非法）", WeaponProfile.BERSERKER_TANK,
                WeaponKind.GREATSWORD, false, WeaponKind.DAGGER, false);
        allow("承伤流：双持剑", WeaponProfile.BERSERKER_TANK,
                WeaponKind.SWORD, false, WeaponKind.SWORD, true);
        allow("承伤流：单手剑 + 空", WeaponProfile.BERSERKER_TANK,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, true);
        allow("承伤流：单手剑 + 盾", WeaponProfile.BERSERKER_TANK,
                WeaponKind.SWORD, false, WeaponKind.SHIELD, true);
        allow("承伤流：单手斧 + 空", WeaponProfile.BERSERKER_TANK,
                WeaponKind.AXE, true, WeaponKind.EMPTY, true);
        allow("承伤流：单手斧 + 剑（副手非法）", WeaponProfile.BERSERKER_TANK,
                WeaponKind.AXE, false, WeaponKind.SWORD, false);
        allow("承伤流：镰刀 + 空", WeaponProfile.BERSERKER_TANK,
                WeaponKind.SCYTHE, true, WeaponKind.EMPTY, true);
        allow("承伤流：弓（非本流武器）", WeaponProfile.BERSERKER_TANK,
                WeaponKind.BOW, true, WeaponKind.EMPTY, false);

        // ---- 狂战士 · 血魔流（P0-1 修正后：与 BerserkerWeaponRules 同口径）----
        allow("血魔流：大剑 + 空", WeaponProfile.BERSERKER_BLOOD,
                WeaponKind.GREATSWORD, true, WeaponKind.EMPTY, true);
        // 大剑 / 镰刀是双手武器，规则层不判副手；「禁盾」由 isShieldForbidden 在 WeaponGate 层兜底。
        // 这里刻意钉成「规则层允许」——两处都判盾会造出两个真值源，改一处忘另一处就漏。
        allow("血魔流：大剑 + 盾（规则层放行，禁盾由 isShieldForbidden 兜底）",
                WeaponProfile.BERSERKER_BLOOD,
                WeaponKind.GREATSWORD, false, WeaponKind.SHIELD, true);
        allow("血魔流：镰刀 + 空", WeaponProfile.BERSERKER_BLOOD,
                WeaponKind.SCYTHE, true, WeaponKind.EMPTY, true);
        // P0-1 的修正点：旧口径把 SWORD 退化成「单剑+空手」，与 BerserkerWeaponRules 的双持剑冲突
        allow("血魔流：双持剑（P0-1 修正：允许）", WeaponProfile.BERSERKER_BLOOD,
                WeaponKind.SWORD, false, WeaponKind.SWORD, true);
        allow("血魔流：单手剑 + 空（不是双持，拒）", WeaponProfile.BERSERKER_BLOOD,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);
        allow("血魔流：单手斧 + 空", WeaponProfile.BERSERKER_BLOOD,
                WeaponKind.AXE, true, WeaponKind.EMPTY, true);
        allow("血魔流：单手斧 + 盾（副手必须空）", WeaponProfile.BERSERKER_BLOOD,
                WeaponKind.AXE, false, WeaponKind.SHIELD, false);
        allow("血魔流：弓（非本流武器）", WeaponProfile.BERSERKER_BLOOD,
                WeaponKind.BOW, true, WeaponKind.EMPTY, false);

        // ---- 刺客 · 潜行 ----
        allow("潜行：匕首 + 空", WeaponProfile.ASSASSIN_STEALTH,
                WeaponKind.DAGGER, true, WeaponKind.EMPTY, true);
        allow("潜行：双持匕首", WeaponProfile.ASSASSIN_STEALTH,
                WeaponKind.DAGGER, false, WeaponKind.DAGGER, true);
        allow("潜行：匕首 + 剑", WeaponProfile.ASSASSIN_STEALTH,
                WeaponKind.DAGGER, false, WeaponKind.SWORD, false);
        allow("潜行：单手剑（主手非匕首）", WeaponProfile.ASSASSIN_STEALTH,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);

        // ---- 刺客 · 双持连击 ----
        allow("双持连击：剑 + 剑", WeaponProfile.ASSASSIN_COMBO,
                WeaponKind.SWORD, false, WeaponKind.SWORD, true);
        allow("双持连击：剑 + 空（不是双持）", WeaponProfile.ASSASSIN_COMBO,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);
        allow("双持连击：长剑 + 剑（不认长剑）", WeaponProfile.ASSASSIN_COMBO,
                WeaponKind.LONGSWORD, false, WeaponKind.SWORD, false);

        // ---- 剑士 · 盾卫 ----
        allow("盾卫：剑 + 盾", WeaponProfile.SWORDSMAN_SHIELD,
                WeaponKind.SWORD, false, WeaponKind.SHIELD, true);
        allow("盾卫：长剑 + 盾", WeaponProfile.SWORDSMAN_SHIELD,
                WeaponKind.LONGSWORD, false, WeaponKind.SHIELD, true);
        allow("盾卫：剑 + 空（缺盾）", WeaponProfile.SWORDSMAN_SHIELD,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);
        allow("盾卫：剑 + 剑（缺盾）", WeaponProfile.SWORDSMAN_SHIELD,
                WeaponKind.SWORD, false, WeaponKind.SWORD, false);
        allow("盾卫：太刀 + 盾（主手不合）", WeaponProfile.SWORDSMAN_SHIELD,
                WeaponKind.TACHI, false, WeaponKind.SHIELD, false);

        // ---- 剑士 · 纯刃 ----
        allow("纯刃：剑 + 空", WeaponProfile.SWORDSMAN_BLADE,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, true);
        allow("纯刃：大剑 + 空", WeaponProfile.SWORDSMAN_BLADE,
                WeaponKind.GREATSWORD, true, WeaponKind.EMPTY, true);
        allow("纯刃：刺剑 + 法术书（只要不是盾）", WeaponProfile.SWORDSMAN_BLADE,
                WeaponKind.RAPIER, false, WeaponKind.SPELL_BOOK, true);
        allow("纯刃：剑 + 盾（禁盾）", WeaponProfile.SWORDSMAN_BLADE,
                WeaponKind.SWORD, false, WeaponKind.SHIELD, false);
        allow("纯刃：弓（非刃类）", WeaponProfile.SWORDSMAN_BLADE,
                WeaponKind.BOW, true, WeaponKind.EMPTY, false);

        // ---- 游侠 · 极限 ----
        allow("极限：弓 + 空", WeaponProfile.RANGER_EXTREME,
                WeaponKind.BOW, true, WeaponKind.EMPTY, true);
        allow("极限：弩 + 箭", WeaponProfile.RANGER_EXTREME,
                WeaponKind.CROSSBOW, false, WeaponKind.ARROW, true);
        allow("极限：弓 + 盾（禁盾）", WeaponProfile.RANGER_EXTREME,
                WeaponKind.BOW, false, WeaponKind.SHIELD, false);
        allow("极限：弓 + 剑", WeaponProfile.RANGER_EXTREME,
                WeaponKind.BOW, false, WeaponKind.SWORD, false);
        allow("极限：大剑（不是远程）", WeaponProfile.RANGER_EXTREME,
                WeaponKind.GREATSWORD, true, WeaponKind.EMPTY, false);

        // ---- 游侠 · 迅捷 ----
        allow("迅捷：弓 + 空", WeaponProfile.RANGER_SWIFT,
                WeaponKind.BOW, true, WeaponKind.EMPTY, true);
        allow("迅捷：弩 + 箭", WeaponProfile.RANGER_SWIFT,
                WeaponKind.CROSSBOW, false, WeaponKind.ARROW, true);
        allow("迅捷：弓 + 盾（禁盾）", WeaponProfile.RANGER_SWIFT,
                WeaponKind.BOW, false, WeaponKind.SHIELD, false);
        allow("迅捷：单手剑（禁重型）", WeaponProfile.RANGER_SWIFT,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);

        // ---- 牧师 · 治愈 ----
        allow("治愈：法术书 + 空", WeaponProfile.PRIEST_HEALING,
                WeaponKind.SPELL_BOOK, true, WeaponKind.EMPTY, true);
        allow("治愈：法杖 + 剑", WeaponProfile.PRIEST_HEALING,
                WeaponKind.STAFF, false, WeaponKind.SWORD, true);
        allow("治愈：法术书 + 盾（禁盾）", WeaponProfile.PRIEST_HEALING,
                WeaponKind.SPELL_BOOK, false, WeaponKind.SHIELD, false);
        allow("治愈：剑 + 空（主手非施法物）", WeaponProfile.PRIEST_HEALING,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);

        // ---- 牧师 · 伤害 ----
        allow("伤害：法术书 + 空", WeaponProfile.PRIEST_DAMAGE,
                WeaponKind.SPELL_BOOK, true, WeaponKind.EMPTY, true);
        allow("伤害：剑 + 法术书（近战施法）", WeaponProfile.PRIEST_DAMAGE,
                WeaponKind.SWORD, false, WeaponKind.SPELL_BOOK, true);
        allow("伤害：镰刀 + 法术书", WeaponProfile.PRIEST_DAMAGE,
                WeaponKind.SCYTHE, false, WeaponKind.SPELL_BOOK, true);
        allow("伤害：法术书 + 盾（禁盾）", WeaponProfile.PRIEST_DAMAGE,
                WeaponKind.SPELL_BOOK, false, WeaponKind.SHIELD, false);
        allow("伤害：剑 + 空（缺法术书）", WeaponProfile.PRIEST_DAMAGE,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);
        allow("伤害：剑 + 剑", WeaponProfile.PRIEST_DAMAGE,
                WeaponKind.SWORD, false, WeaponKind.SWORD, false);

        // ---- 魔法师 · 魔符 ----
        allow("魔符：法术书 + 空", WeaponProfile.MAGICIAN_GLYPH,
                WeaponKind.SPELL_BOOK, true, WeaponKind.EMPTY, true);
        allow("魔符：法杖 + 箭", WeaponProfile.MAGICIAN_GLYPH,
                WeaponKind.STAFF, false, WeaponKind.ARROW, true);
        allow("魔符：法术书 + 盾（禁盾）", WeaponProfile.MAGICIAN_GLYPH,
                WeaponKind.SPELL_BOOK, false, WeaponKind.SHIELD, false);
        allow("魔符：剑 + 空（主手非施法物）", WeaponProfile.MAGICIAN_GLYPH,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);

        // ---- 魔法师 · 魔剑士 ----
        allow("魔剑士：剑 + 法术书", WeaponProfile.MAGICIAN_SPELLBLADE,
                WeaponKind.SWORD, false, WeaponKind.SPELL_BOOK, true);
        allow("魔剑士：长剑 + 法术书", WeaponProfile.MAGICIAN_SPELLBLADE,
                WeaponKind.LONGSWORD, false, WeaponKind.SPELL_BOOK, true);
        allow("魔剑士：太刀 + 法术书", WeaponProfile.MAGICIAN_SPELLBLADE,
                WeaponKind.TACHI, false, WeaponKind.SPELL_BOOK, true);
        allow("魔剑士：打刀 + 法术书", WeaponProfile.MAGICIAN_SPELLBLADE,
                WeaponKind.UCHIGATANA, false, WeaponKind.SPELL_BOOK, true);
        allow("魔剑士：刺剑 + 法术书（不在档位）", WeaponProfile.MAGICIAN_SPELLBLADE,
                WeaponKind.RAPIER, false, WeaponKind.SPELL_BOOK, false);
        allow("魔剑士：剑 + 空（缺法术书）", WeaponProfile.MAGICIAN_SPELLBLADE,
                WeaponKind.SWORD, true, WeaponKind.EMPTY, false);
        allow("魔剑士：剑 + 盾", WeaponProfile.MAGICIAN_SPELLBLADE,
                WeaponKind.SWORD, false, WeaponKind.SHIELD, false);
    }

    // ------------------------------------------------------------------
    // 血魔流：两份实现必须同口径（P0-1 的 bug 正是它们分叉了）
    // ------------------------------------------------------------------

    /**
     * 同一套武器规则有两份实现：{@link WeaponRules}（门禁用）与
     * {@link BerserkerWeaponRules}（血液沸腾的实际施放判定）。P0-1 的 bug 正是两份分叉：
     * 一边说「双持剑允许」，另一边把 SWORD 退化成了「单剑 + 空手」。
     * 这里逐条比对同一批配置，谁单方面改口径就立刻红。
     */
    private static void checkBloodRuleAgreement() {
        agree("大剑 + 空", WeaponKind.GREATSWORD, true, WeaponKind.EMPTY);
        agree("大剑 + 盾", WeaponKind.GREATSWORD, false, WeaponKind.SHIELD);
        agree("大剑 + 匕首", WeaponKind.GREATSWORD, false, WeaponKind.DAGGER);
        agree("镰刀 + 空", WeaponKind.SCYTHE, true, WeaponKind.EMPTY);
        agree("双持剑", WeaponKind.SWORD, false, WeaponKind.SWORD);
        agree("单剑 + 空", WeaponKind.SWORD, true, WeaponKind.EMPTY);
        agree("单剑 + 盾", WeaponKind.SWORD, false, WeaponKind.SHIELD);
        agree("单手斧 + 空", WeaponKind.AXE, true, WeaponKind.EMPTY);
        agree("单手斧 + 盾", WeaponKind.AXE, false, WeaponKind.SHIELD);
        agree("弓", WeaponKind.BOW, true, WeaponKind.EMPTY);
    }

    /** 把门禁侧的种类映射成血液沸腾侧的种类（只映射后者认识的四档 + EMPTY，其余一律 OTHER）。 */
    private static Kind toBerserkerKind(WeaponKind kind) {
        return switch (kind) {
            case GREATSWORD -> Kind.GREATSWORD;
            case SWORD -> Kind.SWORD;
            case AXE -> Kind.AXE;
            case SCYTHE -> Kind.SCYTHE;
            case EMPTY -> Kind.EMPTY;
            default -> Kind.OTHER;
        };
    }

    private static void agree(String name, WeaponKind main, boolean offEmpty, WeaponKind off) {
        boolean gate = WeaponRules.allows(WeaponProfile.BERSERKER_BLOOD, main, offEmpty, off);
        boolean boiling = BerserkerWeaponRules.allowsBloodBoiling(
                toBerserkerKind(main), offEmpty, toBerserkerKind(off));
        check("血魔流口径一致：" + name, gate == boiling,
                "门禁=" + gate + "，血液沸腾=" + boiling);
    }

    // ------------------------------------------------------------------
    // P0-2：5 槽位按键分流（KeySlotRouter）
    // ------------------------------------------------------------------

    /**
     * 按键分流的正反例。
     *
     * <p>为什么这些必须进 selfCheck：分流表错一格的后果全是「玩家摸不到功能」或
     * 「两个功能互相污染」，而且都不会让编译失败——只有真机按一遍才发现。纯函数表是
     * 唯一能在零依赖环境里把 5 个槽位 × 多职业 × 已学/未学全部钉死的地方。</p>
     */
    private static void checkSlotRouter() {
        Set<String> allAssassin = Set.of(SkillNode.BLINK_STRIKE.id(),
                SkillNode.EXTREME_SLASH.id(), SkillNode.DEATH_OMEN.id());
        Set<String> none = Set.of();

        // ⚠ 防回归哨兵：剑士侧键4 必须恒为 NONE（TachiAddon 用侧键4 纳刀）。
        // 这条即使「剑士学了全部刺客技能」也必须成立——归属只看血誓，不看技能。
        route("剑士 SLOT1_SIDE4 恒为 NONE（保护 TachiAddon 太刀纳刀）",
                Slot.SLOT1_SIDE4, BloodOath.SWORDSMAN, Set.of("blink_strike"),
                Action.NONE);

        route("刺客 SLOT1_SIDE4 → 切换影子形态", Slot.SLOT1_SIDE4, BloodOath.ASSASSIN,
                none, Action.SHADOW_TOGGLE);
        route("狂战士 SLOT1_SIDE4 → 血液沸腾", Slot.SLOT1_SIDE4, BloodOath.BERSERKER,
                none, Action.BLOOD_BOILING);

        route("刺客已学瞬影杀：SLOT2 → 瞬影杀", Slot.SLOT2_SIDE4_LEFT, BloodOath.ASSASSIN,
                allAssassin, Action.BLINK_STRIKE);
        route("刺客未学瞬影杀：SLOT2 → NONE（放行 EF 冲刺攻击）", Slot.SLOT2_SIDE4_LEFT,
                BloodOath.ASSASSIN, none, Action.NONE);
        route("刺客已学极限切割：SLOT3 → 极限切割", Slot.SLOT3_SIDE4_RIGHT,
                BloodOath.ASSASSIN, allAssassin, Action.EXTREME_SLASH);
        route("刺客已学死兆：SLOT4 → 死兆", Slot.SLOT4_SIDE5, BloodOath.ASSASSIN,
                allAssassin, Action.DEATH_OMEN);
        route("刺客 SLOT5_V → 暗影斗篷", Slot.SLOT5_V, BloodOath.ASSASSIN, none,
                Action.SHADOW_CLOAK);
        route("狂战士已学血之狂宴：SLOT5_V → 狂宴", Slot.SLOT5_V, BloodOath.BERSERKER,
                Set.of(SkillNode.BLOOD_FEAST.id()), Action.BLOOD_FEAST);
        route("狂战士未学狂宴：SLOT5_V → NONE（不再误发暗影斗篷）", Slot.SLOT5_V,
                BloodOath.BERSERKER, none, Action.NONE);
        route("无血誓：全部 NONE", Slot.SLOT1_SIDE4, BloodOath.NONE, allAssassin, Action.NONE);
        route("null 血誓：NONE", Slot.SLOT1_SIDE4, null, allAssassin, Action.NONE);
        route("null 槽位：NONE", null, BloodOath.ASSASSIN, allAssassin, Action.NONE);
        // 剑士 V 键（P2-1）：只学了刺客技能时仍无归属 → 放行给原版。
        // 剑士本人四条大招的正向路由断言在 checkSlotRouter 末尾。
        route("剑士未学任何 V 键大招时 SLOT5_V → NONE（放行）", Slot.SLOT5_V,
                BloodOath.SWORDSMAN, allAssassin, Action.NONE);

        // ---- P1：连击流 / 承伤流 / 血魔 B2 的新槽位映射 ----
        // 这些分支的判定顺序带语义（先影舞再影步处决、血爆先于痛觉壁垒），
        // 顺序写反不会编译失败，只会让玩家按出来的技能不是他点的那条——所以逐条钉住。
        route("刺客连击流（已学影子大师）：SLOT1_SIDE4 → NONE（连击流没有影子形态）",
                Slot.SLOT1_SIDE4, BloodOath.ASSASSIN,
                Set.of(SkillNode.SHADOW_MASTER.id(), SkillNode.WEAKNESS_CLEAVE.id()),
                Action.NONE);
        route("刺客连击流：SLOT2 → 影舞", Slot.SLOT2_SIDE4_LEFT, BloodOath.ASSASSIN,
                Set.of(SkillNode.SHADOW_MASTER.id(), SkillNode.SHADOW_DANCE.id()),
                Action.SHADOW_DANCE);
        route("刺客连击流：SLOT2 → 影步处决", Slot.SLOT2_SIDE4_LEFT, BloodOath.ASSASSIN,
                Set.of(SkillNode.SHADOW_MASTER.id(), SkillNode.SHADOW_STEP_EXECUTION.id()),
                Action.SHADOW_STEP_EXECUTION);
        route("刺客 SLOT2 优先级：影舞 > 影步处决 > 瞬影杀",
                Slot.SLOT2_SIDE4_LEFT, BloodOath.ASSASSIN,
                Set.of(SkillNode.SHADOW_DANCE.id(), SkillNode.SHADOW_STEP_EXECUTION.id(),
                        SkillNode.BLINK_STRIKE.id()),
                Action.SHADOW_DANCE);
        route("刺客学过弱点割裂：SLOT5_V → 弱点割裂（不再发暗影斗篷）",
                Slot.SLOT5_V, BloodOath.ASSASSIN, Set.of(SkillNode.WEAKNESS_CLEAVE.id()),
                Action.WEAKNESS_CLEAVE);
        route("狂战士承伤流（已学无惧痛苦）：SLOT1_SIDE4 → NONE（单按侧键4 无动作）",
                Slot.SLOT1_SIDE4, BloodOath.BERSERKER, Set.of(SkillNode.UNBREAKABLE.id()),
                Action.NONE);
        route("狂战士血魔 B2（已学猩红冲击波）：SLOT1_SIDE4 → 猩红冲击波",
                Slot.SLOT1_SIDE4, BloodOath.BERSERKER,
                Set.of(SkillNode.CRIMSON_SHOCKWAVE.id()), Action.CRIMSON_SHOCKWAVE);
        route("狂战士承伤流：SLOT3 → 暴食之血", Slot.SLOT3_SIDE4_RIGHT, BloodOath.BERSERKER,
                Set.of(SkillNode.GLUTTONOUS_BLOOD.id()), Action.GLUTTONOUS_BLOOD);
        route("狂战士 SLOT5_V 优先级：血爆 > 痛觉壁垒 > 血之狂宴",
                Slot.SLOT5_V, BloodOath.BERSERKER,
                Set.of(SkillNode.BLOOD_BURST.id(), SkillNode.PAIN_BARRIER.id(),
                        SkillNode.BLOOD_FEAST.id()),
                Action.BLOOD_BURST);
        route("狂战士 SLOT5_V：没有血爆时痛觉壁垒优先于血之狂宴",
                Slot.SLOT5_V, BloodOath.BERSERKER,
                Set.of(SkillNode.PAIN_BARRIER.id(), SkillNode.BLOOD_FEAST.id()),
                Action.PAIN_BARRIER);
        // 剑士侧键4 的哨兵在「学了连击流全部节点」时也必须成立——归属只看血誓
        route("剑士即使学过影子大师 / 影舞，SLOT1_SIDE4 仍为 NONE",
                Slot.SLOT1_SIDE4, BloodOath.SWORDSMAN,
                Set.of(SkillNode.SHADOW_MASTER.id(), SkillNode.SHADOW_DANCE.id()),
                Action.NONE);

        // ---- P2-1：剑士 4 个 V 键大招 ----
        // 盾卫线（壁垒誓约 / 不动要塞）与剑势线（破势突刺 / 剑意余波）因 swordsman_root 互斥
        // 在正常流程下不会并存；但通用树让两条线都能点，所以优先级必须显式钉住——
        // 「互斥」是数据层约定，路由层不能把它当保证（与刺客连击流同一条纪律）。
        route("剑士盾卫流：SLOT5_V → 壁垒誓约", Slot.SLOT5_V, BloodOath.SWORDSMAN,
                Set.of(SkillNode.BULWARK_VOW.id()), Action.BULWARK_VOW);
        route("剑士盾卫流：SLOT5_V → 不动要塞", Slot.SLOT5_V, BloodOath.SWORDSMAN,
                Set.of(SkillNode.IMMOVABLE_FORTRESS.id()), Action.IMMOVABLE_FORTRESS);
        route("剑士剑势流：SLOT5_V → 破势突刺", Slot.SLOT5_V, BloodOath.SWORDSMAN,
                Set.of(SkillNode.STANCE_BREAKER_THRUST.id()), Action.STANCE_BREAKER_THRUST);
        route("剑士剑势流：SLOT5_V → 剑意余波", Slot.SLOT5_V, BloodOath.SWORDSMAN,
                Set.of(SkillNode.BLADE_AFTERSHOCK.id()), Action.BLADE_AFTERSHOCK);
        route("剑士 SLOT5_V 优先级：壁垒誓约 > 不动要塞 > 破势突刺 > 剑意余波",
                Slot.SLOT5_V, BloodOath.SWORDSMAN,
                Set.of(SkillNode.BULWARK_VOW.id(), SkillNode.IMMOVABLE_FORTRESS.id(),
                        SkillNode.STANCE_BREAKER_THRUST.id(), SkillNode.BLADE_AFTERSHOCK.id()),
                Action.BULWARK_VOW);
        route("剑士 SLOT5_V：剑势线两个终端同时学过时破势突刺优先",
                Slot.SLOT5_V, BloodOath.SWORDSMAN,
                Set.of(SkillNode.STANCE_BREAKER_THRUST.id(), SkillNode.BLADE_AFTERSHOCK.id()),
                Action.STANCE_BREAKER_THRUST);
        // ⚠ 哨兵：学了全部剑士大招之后，侧键4 仍然必须放行给 TachiAddon 的纳刀。
        // 这条与上面「学刺客技能」那条同类，但覆盖的是剑士自己的节点——最能暴露路由写歪。
        route("剑士学过全部 V 键大招后，SLOT1_SIDE4 仍为 NONE",
                Slot.SLOT1_SIDE4, BloodOath.SWORDSMAN,
                Set.of(SkillNode.BULWARK_VOW.id(), SkillNode.IMMOVABLE_FORTRESS.id(),
                        SkillNode.STANCE_BREAKER_THRUST.id(), SkillNode.BLADE_AFTERSHOCK.id()),
                Action.NONE);

        // ---- P2-2：游侠 4 个动作 ----
        // 死眼一击 / 疾风齐射同属 ranger_extreme_branch 互斥，正常流程下不会并存；
        // 但「互斥」是数据层约定，路由层不能把它当保证（与刺客连击流、剑士 V 键同一条纪律），
        // 所以优先级必须显式钉住，顺序写反只会让玩家按出来的技能不是他点的那条。
        route("游侠极限流：SLOT5_V → 死眼一击", Slot.SLOT5_V, BloodOath.RANGER,
                Set.of(SkillNode.DEADEYE_SHOT.id()), Action.DEADEYE_SHOT);
        route("游侠极限流：SLOT5_V → 疾风齐射", Slot.SLOT5_V, BloodOath.RANGER,
                Set.of(SkillNode.GALE_VOLLEY.id()), Action.GALE_VOLLEY);
        route("游侠 SLOT5_V 优先级：死眼一击 > 疾风齐射", Slot.SLOT5_V, BloodOath.RANGER,
                Set.of(SkillNode.DEADEYE_SHOT.id(), SkillNode.GALE_VOLLEY.id()),
                Action.DEADEYE_SHOT);
        route("游侠未学 V 键终端：SLOT5_V → NONE（不误吃 V 键）", Slot.SLOT5_V,
                BloodOath.RANGER, Set.of(SkillNode.QUIVER_CONSERVATION.id()), Action.NONE);
        route("游侠已学后跃撤步射击：SLOT3 → 后跃撤步射击", Slot.SLOT3_SIDE4_RIGHT,
                BloodOath.RANGER, Set.of(SkillNode.BACKSTEP_SHOT.id()), Action.BACKSTEP_SHOT);
        route("游侠未学后跃撤步射击：SLOT3 → NONE（右键保持原版交互）",
                Slot.SLOT3_SIDE4_RIGHT, BloodOath.RANGER,
                Set.of(SkillNode.QUIVER_CONSERVATION.id()), Action.NONE);
        route("游侠已学陷阱大师：SLOT4 → 布置陷阱", Slot.SLOT4_SIDE5, BloodOath.RANGER,
                Set.of(SkillNode.TRAP_MASTER.id()), Action.TRAP_DEPLOY);
        route("游侠未学陷阱大师：SLOT4 → NONE（侧键5 不归本模组）", Slot.SLOT4_SIDE5,
                BloodOath.RANGER, Set.of(SkillNode.QUIVER_CONSERVATION.id()), Action.NONE);
        // 游侠侧键4 单击 / 侧键4 + 左键都没有动作：侧键4 在游侠身上只作为「组合键前缀」，
        // 单按必须放行，否则 Epic Fight 的冲刺攻击与其它模组的侧键功能会被吃掉。
        route("游侠 SLOT1_SIDE4 → NONE（单按无动作，放行）", Slot.SLOT1_SIDE4,
                BloodOath.RANGER,
                Set.of(SkillNode.BACKSTEP_SHOT.id(), SkillNode.TRAP_MASTER.id()), Action.NONE);
        route("游侠 SLOT2_SIDE4_LEFT → NONE（不吃左键）", Slot.SLOT2_SIDE4_LEFT,
                BloodOath.RANGER,
                Set.of(SkillNode.BACKSTEP_SHOT.id(), SkillNode.TRAP_MASTER.id()), Action.NONE);

        // ---- P2-3：牧师 4 个 V 键终端 ----
        // 神圣干预 / 圣光洗礼属光牧互斥组 priest_healing_branch，绝望领域 / 狂热献祭属暗牧
        // priest_damage_branch，两条流派又由 priest_school 互斥——正常流程最多命中一个。
        // 但「互斥」是数据层约定，路由层不能把它当保证（与剑士 / 游侠 V 段同一条纪律），
        // 所以每个终端单独钉一次，再钉一次全学过的优先级。
        route("牧师光牧 A 线：SLOT5_V → 神圣干预", Slot.SLOT5_V, BloodOath.PRIEST,
                Set.of(SkillNode.DIVINE_INTERVENTION.id()), Action.DIVINE_INTERVENTION);
        route("牧师光牧 B 线：SLOT5_V → 圣光洗礼", Slot.SLOT5_V, BloodOath.PRIEST,
                Set.of(SkillNode.HOLY_BAPTISM.id()), Action.HOLY_BAPTISM);
        route("牧师暗牧 A 线：SLOT5_V → 绝望领域", Slot.SLOT5_V, BloodOath.PRIEST,
                Set.of(SkillNode.DOMAIN_OF_DESPAIR.id()), Action.DOMAIN_OF_DESPAIR);
        route("牧师暗牧 B 线：SLOT5_V → 狂热献祭", Slot.SLOT5_V, BloodOath.PRIEST,
                Set.of(SkillNode.FANATIC_SACRIFICE.id()), Action.FANATIC_SACRIFICE);
        route("牧师 SLOT5_V 优先级：神圣干预 > 圣光洗礼 > 绝望领域 > 狂热献祭",
                Slot.SLOT5_V, BloodOath.PRIEST,
                Set.of(SkillNode.DIVINE_INTERVENTION.id(), SkillNode.HOLY_BAPTISM.id(),
                        SkillNode.DOMAIN_OF_DESPAIR.id(), SkillNode.FANATIC_SACRIFICE.id()),
                Action.DIVINE_INTERVENTION);
        route("牧师未学 V 键终端：SLOT5_V → NONE（不误吃 V 键）", Slot.SLOT5_V,
                BloodOath.PRIEST, Set.of(SkillNode.MANA_DEVOTION.id()), Action.NONE);
        // 牧师的侧键4 三种语义都没有归属：单按 / +左键 / +右键都必须放行，
        // 否则会和其它模组（以及 Epic Fight 的冲刺攻击）抢键。
        route("牧师 SLOT1_SIDE4 → NONE（单按无动作，放行）", Slot.SLOT1_SIDE4,
                BloodOath.PRIEST, Set.of(SkillNode.SACRED_GRACE.id()), Action.NONE);
        route("牧师 SLOT2_SIDE4_LEFT → NONE（不吃左键）", Slot.SLOT2_SIDE4_LEFT,
                BloodOath.PRIEST, Set.of(SkillNode.SACRED_GRACE.id()), Action.NONE);
        route("牧师 SLOT3_SIDE4_RIGHT → NONE（右键保持原版交互）", Slot.SLOT3_SIDE4_RIGHT,
                BloodOath.PRIEST, Set.of(SkillNode.SACRED_GRACE.id()), Action.NONE);

        // ---- P2-3：魔法师 4 个 V 键终端 + 2 个侧键4 组合 ----
        // 奥术矩阵 / 奇点坍缩属魔符流（magician_glyph_branch 互斥），奥术剑暴 / 魔剑裁决属
        // 魔剑士流（magician_spellblade_branch 互斥），两条流派又由 magician_root 互斥。
        // 后两个动作的主通道是「侧键4 + 左键」，但路由表同时给了 V 键兜底，两条都要钉。
        route("魔法师魔符 A 线：SLOT5_V → 奥术矩阵", Slot.SLOT5_V, BloodOath.MAGICIAN,
                Set.of(SkillNode.ARCANE_MATRIX.id()), Action.ARCANE_MATRIX);
        route("魔法师魔符 B 线：SLOT5_V → 奇点坍缩", Slot.SLOT5_V, BloodOath.MAGICIAN,
                Set.of(SkillNode.SINGULARITY_COLLAPSE.id()), Action.SINGULARITY_COLLAPSE);
        route("魔法师魔剑士 A 线：SLOT5_V → 奥术剑暴", Slot.SLOT5_V, BloodOath.MAGICIAN,
                Set.of(SkillNode.ARCANE_SWORD_STORM.id()), Action.ARCANE_SWORD_STORM);
        route("魔法师魔剑士 B 线：SLOT5_V → 魔剑裁决", Slot.SLOT5_V, BloodOath.MAGICIAN,
                Set.of(SkillNode.SPELLBLADE_JUDGMENT.id()), Action.SPELLBLADE_JUDGMENT);
        route("魔法师 SLOT5_V 优先级：奥术矩阵 > 奇点坍缩 > 奥术剑暴 > 魔剑裁决",
                Slot.SLOT5_V, BloodOath.MAGICIAN,
                Set.of(SkillNode.ARCANE_MATRIX.id(), SkillNode.SINGULARITY_COLLAPSE.id(),
                        SkillNode.ARCANE_SWORD_STORM.id(), SkillNode.SPELLBLADE_JUDGMENT.id()),
                Action.ARCANE_MATRIX);
        route("魔法师未学 V 键终端：SLOT5_V → NONE（不误吃 V 键）", Slot.SLOT5_V,
                BloodOath.MAGICIAN, Set.of(SkillNode.ARCANE_FLOW.id()), Action.NONE);
        route("魔法师魔剑士 A 线：SLOT2 → 奥术剑暴", Slot.SLOT2_SIDE4_LEFT,
                BloodOath.MAGICIAN, Set.of(SkillNode.ARCANE_SWORD_STORM.id()),
                Action.ARCANE_SWORD_STORM);
        route("魔法师魔剑士 B 线：SLOT2 → 魔剑裁决", Slot.SLOT2_SIDE4_LEFT,
                BloodOath.MAGICIAN, Set.of(SkillNode.SPELLBLADE_JUDGMENT.id()),
                Action.SPELLBLADE_JUDGMENT);
        route("魔法师 SLOT2 优先级：奥术剑暴 > 魔剑裁决", Slot.SLOT2_SIDE4_LEFT,
                BloodOath.MAGICIAN,
                Set.of(SkillNode.ARCANE_SWORD_STORM.id(), SkillNode.SPELLBLADE_JUDGMENT.id()),
                Action.ARCANE_SWORD_STORM);
        route("魔法师只学魔符流：SLOT2 → NONE（放行 EF 冲刺攻击）", Slot.SLOT2_SIDE4_LEFT,
                BloodOath.MAGICIAN, Set.of(SkillNode.ARCANE_MATRIX.id()), Action.NONE);
        // 魔法师的单按侧键4 与侧键4+右键同样没有归属：必须放行，
        // 否则会吃掉 Epic Fight 的冲刺攻击与右键的箱子 / 喂食 / 交易。
        route("魔法师 SLOT1_SIDE4 → NONE（单按无动作，放行）", Slot.SLOT1_SIDE4,
                BloodOath.MAGICIAN, Set.of(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id()), Action.NONE);
        route("魔法师 SLOT3_SIDE4_RIGHT → NONE（右键保持原版交互）",
                Slot.SLOT3_SIDE4_RIGHT, BloodOath.MAGICIAN,
                Set.of(SkillNode.ARCANE_SWORD_STORM.id()), Action.NONE);
    }

    // ------------------------------------------------------------------
    // P0-2：G 键彻底退场（源码扫描哨兵）
    // ------------------------------------------------------------------

    /**
     * 只扫源码文本，不跑游戏。
     *
     * <p>G 键的 bug 表现是「按一下同时触发两件事」：它不会让编译失败、也不会让任何纯函数
     * 断言变红，只有玩家能感觉到。所以直接在源码层面钉住——按键层与事件层都不许再出现
     * G 键的键码常量，且事件层必须真的接了路由表（纯函数全绿但没人调用等于白做）。</p>
     */
    private static void checkNoLegacyKey() {
        String keys = readSource("src/main/java/com/example/isekai_life/client/ClientKeys.java");
        String events = readSource("src/main/java/com/example/isekai_life/client/ClientForgeEvents.java");
        // ⚠ 前提：selfCheck 由 Gradle 在工程根目录运行（`gradlew selfCheck` 的默认工作目录）
        check("ClientKeys.java 可读（selfCheck 需在工程根目录运行）", keys != null, "读不到");
        check("ClientForgeEvents.java 可读", events != null, "读不到");
        if (keys != null) {
            check("ClientKeys 不再绑 G 键的键码常量",
                    !keys.contains("GLFW_KEY_G"), "又绑回去了 → 按 G 会同时触发两件事");
        }
        if (events != null) {
            check("ClientForgeEvents 不再引用 G 键的键码常量",
                    !events.contains("GLFW_KEY_G"), "又引用了 G 键");
            check("ClientForgeEvents 真的接了 KeySlotRouter.route（不是纯函数孤岛）",
                    events.contains("KeySlotRouter.route"), "没接上 → 按键还是老写法");
        }
    }

    /** 读工程内源码文本；读不到返回 null（断言会把它当成失败并提示路径前提）。 */
    private static String readSource(String relativePath) {
        try {
            return Files.readString(Path.of(relativePath), StandardCharsets.UTF_8);
        } catch (Exception error) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 节点 → 档位
    // ------------------------------------------------------------------

    private static void checkProfileMapping() {
        map("UNBREAKABLE → 承伤流", SkillNode.UNBREAKABLE, WeaponProfile.BERSERKER_TANK);
        map("BLOOD_DEMON_WRATH → 血魔流", SkillNode.BLOOD_DEMON_WRATH, WeaponProfile.BERSERKER_BLOOD);
        map("BLOOD_BOILING → 血魔流", SkillNode.BLOOD_BOILING, WeaponProfile.BERSERKER_BLOOD);
        map("ASSASSINATION_EXPERT → 潜行", SkillNode.ASSASSINATION_EXPERT, WeaponProfile.ASSASSIN_STEALTH);
        map("SWORDSMAN_SHIELD_GUARD → 盾卫", SkillNode.SWORDSMAN_SHIELD_GUARD, WeaponProfile.SWORDSMAN_SHIELD);
        map("SWORDSMAN_SHIELD_COUNTER → 盾卫",
                SkillNode.SWORDSMAN_SHIELD_COUNTER, WeaponProfile.SWORDSMAN_SHIELD);
        map("RANGER_EXTREME → 极限", SkillNode.RANGER_EXTREME, WeaponProfile.RANGER_EXTREME);
        map("RANGER_SWIFT → 迅捷", SkillNode.RANGER_SWIFT, WeaponProfile.RANGER_SWIFT);
        map("PRIEST_HEALING → 治愈", SkillNode.PRIEST_HEALING, WeaponProfile.PRIEST_HEALING);
        map("PRIEST_DAMAGE → 伤害", SkillNode.PRIEST_DAMAGE, WeaponProfile.PRIEST_DAMAGE);
        map("MAGICIAN_GLYPH_INSCRIPTION → 魔符",
                SkillNode.MAGICIAN_GLYPH_INSCRIPTION, WeaponProfile.MAGICIAN_GLYPH);
        map("MAGICIAN_GLYPH_LOCATE → 魔符", SkillNode.MAGICIAN_GLYPH_LOCATE, WeaponProfile.MAGICIAN_GLYPH);
        // ---- P1：狂战士承伤流的后端三节点 ----
        // 痛苦壁垒 / 爆血 / 暴食之血都改写了战斗形态（换血盾、清空池爆发、受伤转治疗），
        // 所以必须和根「无惧痛苦」挂同一档；只给根挂档会出现「学了壁垒反而能用匕首」的倒退。
        map("PAIN_BARRIER → 承伤流", SkillNode.PAIN_BARRIER, WeaponProfile.BERSERKER_TANK);
        map("BLOOD_BURST → 承伤流", SkillNode.BLOOD_BURST, WeaponProfile.BERSERKER_TANK);
        map("GLUTTONOUS_BLOOD → 承伤流", SkillNode.GLUTTONOUS_BLOOD, WeaponProfile.BERSERKER_TANK);
        // 血魔流 B2 的终端必须与 B1（血液沸腾）同档：两条分支互斥，
        // 若只给 B1 挂档，选了 B2 的玩家会突然失去武器门禁——这是最容易漏的一处。
        map("CRIMSON_SHOCKWAVE → 血魔流", SkillNode.CRIMSON_SHOCKWAVE, WeaponProfile.BERSERKER_BLOOD);

        // ---- P1：刺客连击流的并列根 + 三个改写攻击形态的节点 ----
        map("SHADOW_MASTER → 双持连击", SkillNode.SHADOW_MASTER, WeaponProfile.ASSASSIN_COMBO);
        map("WEAKNESS_CLEAVE → 双持连击", SkillNode.WEAKNESS_CLEAVE, WeaponProfile.ASSASSIN_COMBO);
        map("SHADOW_DANCE → 双持连击", SkillNode.SHADOW_DANCE, WeaponProfile.ASSASSIN_COMBO);
        map("SHADOW_STEP_EXECUTION → 双持连击",
                SkillNode.SHADOW_STEP_EXECUTION, WeaponProfile.ASSASSIN_COMBO);

        // ---- P1：两棵通用树的根 ----
        // 通用树对两条流派都开放，所以绝不能挂任何一派的门禁；挂了就等于强行二选一。
        map("BLOOD_THIRST → 不限（通用根）", SkillNode.BLOOD_THIRST, WeaponProfile.NONE);
        map("KEEN_SENSES → 不限（通用根）", SkillNode.KEEN_SENSES, WeaponProfile.NONE);

        // ---- P2-1：剑士盾卫流后端 ----
        // 两个终端改写持械姿态（壁垒誓约的领域、不动要塞的格挡规则），必须与根同档；
        // 中间节点（重盾蓄能 / 分担痛楚 / 荆棘盾击）保持 NONE：始终是剑 + 盾，不改变姿态。
        map("BULWARK_VOW → 盾卫", SkillNode.BULWARK_VOW, WeaponProfile.SWORDSMAN_SHIELD);
        map("IMMOVABLE_FORTRESS → 盾卫", SkillNode.IMMOVABLE_FORTRESS, WeaponProfile.SWORDSMAN_SHIELD);
        // ---- P2-1：剑士剑势流 ----
        // 剑意是剑势流并列根（放弃盾牌），两个终端也改写攻击形态 → 三者都挂纯刃档。
        map("SWORDSMAN_BLADE_INTENT → 纯刃", SkillNode.SWORDSMAN_BLADE_INTENT,
                WeaponProfile.SWORDSMAN_BLADE);
        map("STANCE_BREAKER_THRUST → 纯刃", SkillNode.STANCE_BREAKER_THRUST,
                WeaponProfile.SWORDSMAN_BLADE);
        map("BLADE_AFTERSHOCK → 纯刃", SkillNode.BLADE_AFTERSHOCK, WeaponProfile.SWORDSMAN_BLADE);
        // 中间节点与通用树：不额外限制武器（与铁皮 / 鲜血代偿同一条口径）
        map("HEAVY_SHIELD_CHARGE → 不限", SkillNode.HEAVY_SHIELD_CHARGE, WeaponProfile.NONE);
        map("SHARE_PAIN → 不限", SkillNode.SHARE_PAIN, WeaponProfile.NONE);
        map("THORN_SHIELD_BASH → 不限", SkillNode.THORN_SHIELD_BASH, WeaponProfile.NONE);
        map("PRECISE_PARRY → 不限", SkillNode.PRECISE_PARRY, WeaponProfile.NONE);
        map("SWORD_HEART_CLARITY → 不限", SkillNode.SWORD_HEART_CLARITY, WeaponProfile.NONE);
        map("STEEL_BREAKER_DUEL → 不限", SkillNode.STEEL_BREAKER_DUEL, WeaponProfile.NONE);
        map("PRESS_ADVANTAGE → 不限", SkillNode.PRESS_ADVANTAGE, WeaponProfile.NONE);
        map("PARRY_MASTERY → 不限（通用根）", SkillNode.PARRY_MASTERY, WeaponProfile.NONE);
        map("STEADFAST_STANCE → 不限", SkillNode.STEADFAST_STANCE, WeaponProfile.NONE);
        map("SWIFT_LUNGE → 不限（通用终端）", SkillNode.SWIFT_LUNGE, WeaponProfile.NONE);

        // ---- P2-2：游侠极限流的两个终端必须与根同档 ----
        // 死眼一击与疾风齐射同属互斥组 ranger_extreme_branch，若只给其中一个挂档，
        // 选了另一条分支的玩家会突然失去武器门禁——与血魔流 B2 终端（猩红冲击波）完全同一个坑。
        map("DEADEYE_SHOT → 极限", SkillNode.DEADEYE_SHOT, WeaponProfile.RANGER_EXTREME);
        map("GALE_VOLLEY → 极限", SkillNode.GALE_VOLLEY, WeaponProfile.RANGER_EXTREME);
        // 迅捷流的两个终端按用户口径不单独挂档：仍由根 RANGER_SWIFT 的档位覆盖，
        // 中间节点不重复限武器（与「铁皮 / 鲜血代偿」同一条口径）。
        map("HUNTING_OVERLOAD → 不限（由迅捷根覆盖）", SkillNode.HUNTING_OVERLOAD, WeaponProfile.NONE);
        map("STORM_RESONANCE → 不限（由迅捷根覆盖）", SkillNode.STORM_RESONANCE, WeaponProfile.NONE);
        // 游侠通用树（人与自然）两条流派都能点，绝不能挂任何一派的门禁：
        // 挂了就会变成「学了个陷阱反而不能用弓」的倒退。
        map("QUIVER_CONSERVATION → 不限（通用根）", SkillNode.QUIVER_CONSERVATION, WeaponProfile.NONE);
        map("ACROBATIC_EVADE → 不限", SkillNode.ACROBATIC_EVADE, WeaponProfile.NONE);
        map("STEADY_AIM → 不限", SkillNode.STEADY_AIM, WeaponProfile.NONE);
        map("BACKSTEP_SHOT → 不限（通用终端）", SkillNode.BACKSTEP_SHOT, WeaponProfile.NONE);
        map("TRAP_MASTER → 不限", SkillNode.TRAP_MASTER, WeaponProfile.NONE);
        map("BEAST_PACT → 不限", SkillNode.BEAST_PACT, WeaponProfile.NONE);

        // ---- P2-3：牧师 / 魔法师的流派档位 ----
        // 与「血魔流 B2 终端」「游侠极限流终端」完全同一个坑：终端必须与根同档，
        // 只给根挂档会让「学了神圣干预 / 奥术法阵的人武器门禁突然放开」。
        map("DIVINE_INTERVENTION → 治愈", SkillNode.DIVINE_INTERVENTION, WeaponProfile.PRIEST_HEALING);
        map("HOLY_BAPTISM → 治愈", SkillNode.HOLY_BAPTISM, WeaponProfile.PRIEST_HEALING);
        map("DOMAIN_OF_DESPAIR → 伤害", SkillNode.DOMAIN_OF_DESPAIR, WeaponProfile.PRIEST_DAMAGE);
        map("FANATIC_SACRIFICE → 伤害", SkillNode.FANATIC_SACRIFICE, WeaponProfile.PRIEST_DAMAGE);
        map("ARCANE_MATRIX → 魔符", SkillNode.ARCANE_MATRIX, WeaponProfile.MAGICIAN_GLYPH);
        map("SINGULARITY_COLLAPSE → 魔符",
                SkillNode.SINGULARITY_COLLAPSE, WeaponProfile.MAGICIAN_GLYPH);
        map("MAGICIAN_ELEMENTAL_SURGE → 魔剑士",
                SkillNode.MAGICIAN_ELEMENTAL_SURGE, WeaponProfile.MAGICIAN_SPELLBLADE);
        map("ARCANE_SWORD_STORM → 魔剑士",
                SkillNode.ARCANE_SWORD_STORM, WeaponProfile.MAGICIAN_SPELLBLADE);
        map("SPELLBLADE_JUDGMENT → 魔剑士",
                SkillNode.SPELLBLADE_JUDGMENT, WeaponProfile.MAGICIAN_SPELLBLADE);
        // 中间节点与通用树一律不额外限武器：它们不改变持械姿态（始终是法术书 / 法杖，
        // 或魔剑士的「主手刃 + 副手法术书」），挂档会造成「学了圣恩反而不能用法术书」的倒退
        // ——与铁皮、鲜血代偿、游侠通用树同一条口径。
        map("SACRED_GRACE → 不限", SkillNode.SACRED_GRACE, WeaponProfile.NONE);
        map("HOLY_AEGIS → 不限", SkillNode.HOLY_AEGIS, WeaponProfile.NONE);
        map("RADIANT_BLESSING → 不限", SkillNode.RADIANT_BLESSING, WeaponProfile.NONE);
        map("ZEALOUS_BLOOD → 不限", SkillNode.ZEALOUS_BLOOD, WeaponProfile.NONE);
        map("CURSE_OF_AGONY → 不限", SkillNode.CURSE_OF_AGONY, WeaponProfile.NONE);
        map("PROFANE_BRAND → 不限", SkillNode.PROFANE_BRAND, WeaponProfile.NONE);
        map("HERETIC_INQUISITION → 不限", SkillNode.HERETIC_INQUISITION, WeaponProfile.NONE);
        map("MANA_DEVOTION → 不限（通用根）", SkillNode.MANA_DEVOTION, WeaponProfile.NONE);
        map("MARTYR_RESOLVE → 不限", SkillNode.MARTYR_RESOLVE, WeaponProfile.NONE);
        map("RESONANCE_CHANT → 不限", SkillNode.RESONANCE_CHANT, WeaponProfile.NONE);
        map("CHAIN_GLYPH → 不限", SkillNode.CHAIN_GLYPH, WeaponProfile.NONE);
        map("OVERLOAD_GLYPH → 不限", SkillNode.OVERLOAD_GLYPH, WeaponProfile.NONE);
        map("RUNE_RESONANCE → 不限", SkillNode.RUNE_RESONANCE, WeaponProfile.NONE);
        map("RUNE_FLURRY → 不限", SkillNode.RUNE_FLURRY, WeaponProfile.NONE);
        map("RUNE_OVERLOAD → 不限", SkillNode.RUNE_OVERLOAD, WeaponProfile.NONE);
        map("ARCANE_FLOW → 不限（通用根）", SkillNode.ARCANE_FLOW, WeaponProfile.NONE);
        map("MANA_BARRIER → 不限", SkillNode.MANA_BARRIER, WeaponProfile.NONE);
        map("QUICK_CASTING → 不限", SkillNode.QUICK_CASTING, WeaponProfile.NONE);

        map("null 节点 → 不限", null, WeaponProfile.NONE);

        // 同一条线上的中间节点不额外限制武器（学了下层不该反过来禁用上层武器）
        map("BLOOD_TEMPERING → 不限", SkillNode.BLOOD_TEMPERING, WeaponProfile.NONE);
        map("IRONHIDE → 不限", SkillNode.IRONHIDE, WeaponProfile.NONE);
        map("PAIN_FEAST → 不限", SkillNode.PAIN_FEAST, WeaponProfile.NONE);
        map("SHADOW_INSTINCT → 不限", SkillNode.SHADOW_INSTINCT, WeaponProfile.NONE);
        map("EXTREME_SLASH → 不限", SkillNode.EXTREME_SLASH, WeaponProfile.NONE);
        // P1 的中间节点与通用树终端同样不额外限制武器（与铁皮 / 鲜血代偿同一条口径）
        map("BLOOD_BONE → 不限", SkillNode.BLOOD_BONE, WeaponProfile.NONE);
        map("CRIMSON_RESONANCE → 不限", SkillNode.CRIMSON_RESONANCE, WeaponProfile.NONE);
        map("PAIN_FRENZY → 不限", SkillNode.PAIN_FRENZY, WeaponProfile.NONE);
        map("LAST_STAND → 不限", SkillNode.LAST_STAND, WeaponProfile.NONE);
        map("DESPERATE_FURY → 不限", SkillNode.DESPERATE_FURY, WeaponProfile.NONE);
        map("BLOOD_FOR_BLOOD → 不限（通用终端）", SkillNode.BLOOD_FOR_BLOOD, WeaponProfile.NONE);
        map("TECH_MASTER → 不限", SkillNode.TECH_MASTER, WeaponProfile.NONE);
        map("BACKWATER_SHADOW_ARRAY → 不限", SkillNode.BACKWATER_SHADOW_ARRAY, WeaponProfile.NONE);
        map("PERFECTIONISM → 不限", SkillNode.PERFECTIONISM, WeaponProfile.NONE);
        map("SHADOW_FLOW → 不限", SkillNode.SHADOW_FLOW, WeaponProfile.NONE);
        map("SHADOW_STEP_ESCAPE → 不限", SkillNode.SHADOW_STEP_ESCAPE, WeaponProfile.NONE);
        map("OPPORTUNIST → 不限", SkillNode.OPPORTUNIST, WeaponProfile.NONE);

        // 全量覆盖：每个节点都能算出一个非 null 档位（防以后加节点时漏写分支）
        for (SkillNode node : SkillNode.values()) {
            check("节点 " + node.id() + " 有确定的档位",
                    WeaponRules.profileOf(node) != null, "返回 null");
        }
    }

    // ------------------------------------------------------------------
    // 禁盾表
    // ------------------------------------------------------------------

    private static void checkShieldForbidden() {
        WeaponProfile[] forbidden = {
                WeaponProfile.BERSERKER_BLOOD,
                WeaponProfile.SWORDSMAN_BLADE,
                WeaponProfile.RANGER_EXTREME,
                WeaponProfile.RANGER_SWIFT,
                WeaponProfile.PRIEST_HEALING,
                WeaponProfile.PRIEST_DAMAGE,
                WeaponProfile.MAGICIAN_GLYPH,
                WeaponProfile.MAGICIAN_SPELLBLADE};
        for (WeaponProfile profile : forbidden) {
            check(profile + "：禁盾", WeaponRules.isShieldForbidden(profile), "判定为不禁盾");
        }
        // 允许持盾的四个：承伤流明确允许盾，盾卫流派靠盾吃饭，刺客两派没写禁盾
        WeaponProfile[] shieldOk = {
                WeaponProfile.NONE,
                WeaponProfile.BERSERKER_TANK,
                WeaponProfile.ASSASSIN_STEALTH,
                WeaponProfile.ASSASSIN_COMBO,
                WeaponProfile.SWORDSMAN_SHIELD};
        for (WeaponProfile profile : shieldOk) {
            check(profile + "：不禁盾", !WeaponRules.isShieldForbidden(profile), "被误判为禁盾");
        }
        check("isShieldForbidden(null) = false", !WeaponRules.isShieldForbidden(null), "null 被判禁盾");
    }

    // ------------------------------------------------------------------
    // 友军过滤
    // ------------------------------------------------------------------

    private static void checkTeamRules() {
        check("自己是友军", TeamRules.isFriendly(true, false, false, false), "判为敌");
        check("同队是友军", TeamRules.isFriendly(false, true, false, false), "判为敌");
        check("自己的宠物是友军", TeamRules.isFriendly(false, false, true, false), "判为敌");
        check("友方 NPC 是友军", TeamRules.isFriendly(false, false, false, true), "判为敌");
        check("陌生人不是友军", !TeamRules.isFriendly(false, false, false, false), "判为友");
        check("多项同时成立仍是友军", TeamRules.isFriendly(false, true, true, true), "判为敌");

        check("敌对渠道不打自己", !TeamRules.canAffectAsEnemy(true, false, false, false), "打了自己");
        check("敌对渠道不打同队", !TeamRules.canAffectAsEnemy(false, true, false, false), "打了队友");
        check("敌对渠道不打宠物", !TeamRules.canAffectAsEnemy(false, false, true, false), "打了宠物");
        check("敌对渠道不打友方 NPC", !TeamRules.canAffectAsEnemy(false, false, false, true), "打了友方 NPC");
        check("敌对渠道可以打陌生人", TeamRules.canAffectAsEnemy(false, false, false, false), "没打陌生人");

        check("友方渠道治疗自己", TeamRules.canAffectAsAlly(true, false, false, false), "没治疗自己");
        check("友方渠道治疗同队", TeamRules.canAffectAsAlly(false, true, false, false), "没治疗队友");
        check("友方渠道治疗宠物", TeamRules.canAffectAsAlly(false, false, true, false), "没治疗宠物");
        check("友方渠道治疗友方 NPC", TeamRules.canAffectAsAlly(false, false, false, true), "没治疗 NPC");
        check("友方渠道不作用于陌生人", !TeamRules.canAffectAsAlly(false, false, false, false), "治疗了敌人");

        // 两个渠道对「自己」的方向不同：敌对拒绝、友方允许。这是它们不能简单互补的证据。
        check("自己：敌对拒绝 / 友方允许",
                !TeamRules.canAffectAsEnemy(true, false, false, false)
                        && TeamRules.canAffectAsAlly(true, false, false, false),
                "两渠道对自己方向一致（说明有一边写错了）");
    }

    // ------------------------------------------------------------------
    // Boss 百分比封顶
    // ------------------------------------------------------------------

    private static void checkBossDamageRules() {
        dbl("默认倍率 = 5.0", BossDamageRules.DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT, 5.0D);

        dbl("Boss：超限被压到 攻击力×5",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, true, 5.0D, 0.0D), 50.0D);
        dbl("Boss：未超限保持原值",
                BossDamageRules.clampPercentDamage(20.0D, 10.0D, true, 5.0D, 0.0D), 20.0D);
        dbl("Boss：恰好等于上限不变",
                BossDamageRules.clampPercentDamage(50.0D, 10.0D, true, 5.0D, 0.0D), 50.0D);
        dbl("非 Boss：不按攻击力压",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, false, 5.0D, 0.0D), 100.0D);
        dbl("Boss：硬顶生效",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, true, 5.0D, 30.0D), 30.0D);
        dbl("非 Boss：硬顶也生效",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, false, 5.0D, 30.0D), 30.0D);
        dbl("硬顶 0 = 不设",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, false, 5.0D, 0.0D), 100.0D);
        dbl("硬顶为负 = 不设",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, true, 5.0D, -1.0D), 50.0D);
        dbl("负伤害归零",
                BossDamageRules.clampPercentDamage(-5.0D, 10.0D, true, 5.0D, 0.0D), 0.0D);
        dbl("零伤害保持 0",
                BossDamageRules.clampPercentDamage(0.0D, 10.0D, true, 5.0D, 0.0D), 0.0D);
        dbl("NaN 归零",
                BossDamageRules.clampPercentDamage(Double.NaN, 10.0D, true, 5.0D, 0.0D), 0.0D);
        dbl("Infinity 归零",
                BossDamageRules.clampPercentDamage(Double.POSITIVE_INFINITY, 10.0D, true, 5.0D, 0.0D), 0.0D);
        dbl("攻击力 0 → 封顶为 0",
                BossDamageRules.clampPercentDamage(100.0D, 0.0D, true, 5.0D, 0.0D), 0.0D);
        dbl("攻击力为负 → 封顶为 0",
                BossDamageRules.clampPercentDamage(100.0D, -3.0D, true, 5.0D, 0.0D), 0.0D);
        dbl("非法倍率回退默认 5.0",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, true, 0.0D, 0.0D), 50.0D);
        dbl("负倍率回退默认 5.0",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, true, -2.0D, 0.0D), 50.0D);
        dbl("NaN 倍率回退默认再受硬顶",
                BossDamageRules.clampPercentDamage(100.0D, 10.0D, true, Double.NaN, 20.0D), 20.0D);
        dbl("小数场景：0.4 伤害未超 0.5 上限",
                BossDamageRules.clampPercentDamage(0.4D, 0.1D, true, 5.0D, 0.0D), 0.4D);
        dbl("小数场景：1.0 被压到 0.5",
                BossDamageRules.clampPercentDamage(1.0D, 0.1D, true, 5.0D, 0.0D), 0.5D);
    }

    // ------------------------------------------------------------------
    // 技能点经济
    // ------------------------------------------------------------------

    private static void checkSkillPointEconomy() {
        check("里程碑是三档", SkillPointEconomy.MILESTONE_LEVELS.length == 3,
                "实际 " + SkillPointEconomy.MILESTONE_LEVELS.length);
        check("里程碑为 15 / 30 / 45",
                SkillPointEconomy.MILESTONE_LEVELS[0] == 15
                        && SkillPointEconomy.MILESTONE_LEVELS[1] == 30
                        && SkillPointEconomy.MILESTONE_LEVELS[2] == 45,
                "实际 {" + SkillPointEconomy.MILESTONE_LEVELS[0] + ", "
                        + SkillPointEconomy.MILESTONE_LEVELS[1] + ", "
                        + SkillPointEconomy.MILESTONE_LEVELS[2] + "}");
        check("默认里程碑上限 3", SkillPointEconomy.DEFAULT_MAX_MILESTONE_POINTS == 3,
                "实际 " + SkillPointEconomy.DEFAULT_MAX_MILESTONE_POINTS);
        check("默认卷轴上限 3", SkillPointEconomy.DEFAULT_MAX_SCROLL_POINTS == 3,
                "实际 " + SkillPointEconomy.DEFAULT_MAX_SCROLL_POINTS);

        // ---- 里程碑增量 ----
        gain("14 级：不到 15，0 点", 14, 0, 3, 0);
        gain("15 级：到第一个里程碑，1 点", 15, 0, 3, 1);
        gain("15 级且已发 1 点：不重复发", 15, 1, 3, 0);
        gain("30 级：两个里程碑，2 点", 30, 0, 3, 2);
        gain("30 级且已发 1 点：补 1 点", 30, 1, 3, 1);
        gain("45 级：三个里程碑，3 点", 45, 0, 3, 3);
        gain("45 级且已发 3 点：不重复发", 45, 3, 3, 0);
        gain("60 级：封顶 3 点", 60, 0, 3, 3);
        gain("60 级但上限配置为 1：只发 1 点", 60, 0, 1, 1);
        gain("上限配置为 0：一点都不发", 60, 0, 0, 0);
        gain("已发 5 点（超发）：不倒退", 60, 5, 3, 0);
        gain("负等级：0 点", -5, 0, 3, 0);
        gain("负的已发数按 0 处理", 15, -2, 3, 1);
        gain("幂等：算完再算一次仍为 0", 45, 3, 3, 0);

        // ---- 卷轴上限 ----
        check("卷轴：第 1 次可用", SkillPointEconomy.canUseScroll(0, 3, false), "被拒");
        check("卷轴：第 3 次仍可用", SkillPointEconomy.canUseScroll(2, 3, false), "被拒");
        check("卷轴：第 4 次被拒（已达上限）", !SkillPointEconomy.canUseScroll(3, 3, false), "被放行");
        check("卷轴：超出上限仍被拒", !SkillPointEconomy.canUseScroll(99, 3, false), "被放行");
        check("卷轴：上限 0 时非创造被拒", !SkillPointEconomy.canUseScroll(0, 0, false), "被放行");
        check("卷轴：创造模式无视上限", SkillPointEconomy.canUseScroll(99, 3, true), "被拒");
        check("卷轴：创造模式 + 上限 0 也可用", SkillPointEconomy.canUseScroll(0, 0, true), "被拒");
        check("卷轴：负数已用次数按 0 处理", SkillPointEconomy.canUseScroll(-5, 3, false), "被拒");
    }

    // ------------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------------

    private static void gain(String name, int level, int granted, int max, int expected) {
        int actual = SkillPointEconomy.milestoneGain(level, granted, max);
        check(name, actual == expected, "期望 " + expected + "，实际 " + actual);
    }

    private static void route(String name, Slot slot, BloodOath oath, Set<String> learned,
                              Action expected) {
        Action actual = KeySlotRouter.route(slot, oath, learned);
        check(name, actual == expected, "期望 " + expected + "，实际 " + actual);
    }

    private static void eq(String name, WeaponKind actual, WeaponKind expected) {
        check(name, actual == expected, "期望 " + expected + "，实际 " + actual);
    }

    private static void map(String name, SkillNode node, WeaponProfile expected) {
        WeaponProfile actual = WeaponRules.profileOf(node);
        check(name, actual == expected, "期望 " + expected + "，实际 " + actual);
    }

    private static void allow(String name, WeaponProfile profile, WeaponKind main,
                              boolean offEmpty, WeaponKind off, boolean expected) {
        boolean actual = WeaponRules.allows(profile, main, offEmpty, off);
        check(name, actual == expected,
                "期望" + (expected ? "允许" : "拒绝") + "，实际" + (actual ? "允许" : "拒绝")
                        + "（main=" + main + ", off=" + (offEmpty ? "空" : String.valueOf(off)) + "）");
    }

    private static void dbl(String name, double actual, double expected) {
        check(name, near(actual, expected), "期望 " + expected + "，实际 " + actual);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1.0E-9D;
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
