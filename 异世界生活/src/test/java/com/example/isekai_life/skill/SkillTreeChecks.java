package com.example.isekai_life.skill;

import com.example.isekai_life.berserker.BerserkerMath;
import com.example.isekai_life.oath.BloodOath;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 技能树自检：结构、互斥、点数、效果、图标与翻译覆盖。
 *
 * <h2>为什么要这么多断言</h2>
 * 技能树最容易坏的地方都不是「画不出来」，而是<b>数据自相矛盾</b>：
 * <ul>
 *   <li>前置写错 id → 那个节点永远学不了，但界面照常画；</li>
 *   <li>互斥组里只有一个节点 → 玩家点完发现「互斥」根本没生效；</li>
 *   <li>两个节点摆在同一格 → 界面上叠在一起，看起来像图标渲染错了；</li>
 *   <li>加了节点忘了翻译 / 忘了画图标 → 界面显示原始 key 与黑块；</li>
 *   <li>点数预算与「一条线的总花费」不一致 → 要么永远点不满，要么随手点满。</li>
 * </ul>
 * 这些全部是纯数据判断，不碰 Minecraft 类，所以能挂在 {@code gradlew selfCheck} 上
 * （本工程路径含中文，Gradle test worker 起不来，见 README 6.3）。
 */
public final class SkillTreeChecks {

    private static final int ICON_SIZE = 32;
    private static final String ASSET_ROOT = "/assets/isekai_life/";

    private static int failures;
    private static int total;

    private SkillTreeChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkTreeShape();
        checkBloodDemon();
        checkForget();
        checkIconAndLangAssets();
        checkLearningRules();
        checkEffects();
        checkBudget();

        System.out.println(String.format(Locale.ROOT,
                "SKILLCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 结构
    // ------------------------------------------------------------------
    private static void checkTreeShape() {
        SkillNode[] berserker = SkillNode.tree(BloodOath.BERSERKER);
        // P1-2 起狂战士是「承伤流 9 + 血魔流 8 + 通用树 5」= 22 格：
        //   承伤流补了 痛苦壁垒 / 浴血狂骨 / 爆血 / 暴食之血；
        //   血魔流补了 猩红共鸣 / 猩红冲击波（血液沸腾的互斥分支）；
        //   通用树（鲜血渴望 → 痛苦狂热 → 背水一战 / 破釜沉舟 → 血债血偿）5 格全新。
        check("狂战士技能树有 22 个节点", berserker.length == 22, "实际 " + berserker.length);

        // 行号被通用树的「困兽之怒 [2,6]」推到 6：row 0..6 共 7 行。
        // 以后再加一格（row 7）而忘了改视口时，这两组断言会先后红，不会出现「树变高了但没人测拖动」。
        int maxCol = 0;
        int maxRow = 0;
        for (SkillNode node : berserker) {
            maxCol = Math.max(maxCol, node.column());
            maxRow = Math.max(maxRow, node.row());
        }
        check("狂战士树占 6 列 7 行（maxCol=5 / maxRow=6）",
                maxCol == 5 && maxRow == 6, "实际 maxCol=" + maxCol + " maxRow=" + maxRow);

        // 当前版本起五个职业都有节点（游侠 / 牧师 / 剑士各补了首个流派根）
        for (BloodOath job : BloodOath.catalog()) {
            check("[" + job.id() + "] 有可学的技能节点",
                    SkillNode.tree(job).length >= 1,
                    "实际 " + SkillNode.tree(job).length + " 个");
        }
        // P2-2 起游侠与剑士 / 狂战士 / 刺客同形：3 根 = 2 个互斥流派根（极限流派 / 迅捷流派）
        // + 1 个通用根（箭袋整备，exclusiveGroup == null，两条流派都能点）。
        // 通用树的后跳射击 / 陷阱大师 / 灵兽契约都挂在这个根下面，所以根必须是 3 而不是 2。
        check("游侠树有 3 个根（极限 / 迅捷 / 箭袋整备）",
                countRoots(BloodOath.RANGER) == 3, "实际 " + countRoots(BloodOath.RANGER) + " 个");
        // P2-3 起牧师也长到「3 根 = 2 互斥流派根 + 1 通用根」：
        //   治愈流派（priest_healing）/ 伤害流派（priest_damage）由 priest_school 互斥，
        //   法力虔诚（mana_devotion）是两条流派都能点的通用根（exclusiveGroup == null）。
        check("牧师树有 3 个并列根（治愈 / 伤害 / 法力虔诚）",
                countRoots(BloodOath.PRIEST) == 3, "实际 " + countRoots(BloodOath.PRIEST) + " 个");
        // P2-1 起剑士与刺客 / 狂战士同形：3 根 = 2 个互斥流派根（盾卫流派 / 剑意）+ 1 个通用根（剑术根基）。
        // 节点数 17 = 原有 2（盾卫流派 + 盾牌反击）+ P2-1 新增 15
        //（盾卫后端 5：重盾蓄能 / 分担痛楚 / 壁垒誓约 / 荆棘盾击 / 不动要塞；
        //  剑势线 7：剑意 / 精准拆招 / 剑心澄明 / 断钢决斗 / 破势突刺 / 乘胜追击 / 剑意余波；
        //  通用树 3：剑术根基 / 稳固架势 / 迅捷突进）。
        check("剑士树有 3 个根（盾卫流派 / 剑意 / 剑术根基）",
                countRoots(BloodOath.SWORDSMAN) == 3, "实际 " + countRoots(BloodOath.SWORDSMAN) + " 个");
        check("剑士树恰好 17 个节点（2 个旧节点 + P2-1 的 15 个）",
                SkillNode.tree(BloodOath.SWORDSMAN).length == 17,
                "实际 " + SkillNode.tree(BloodOath.SWORDSMAN).length + " 个");

        // 魔法师：P2-3 起是「魔符后端 5 + 魔纹剑士流 6 + 通用树 3 + 旧的 2 格」= 15 格。
        //   魔符后端：定位魔符（旧）→ 连锁魔符 / 过载魔符 → 奥术矩阵 / 奇点坍缩；
        //   魔纹剑士：元素涌流（并列根）→ 魔纹共鸣 → 魔纹连斩 / 魔纹过载 → 奥术剑暴 / 魔剑裁决；
        //   通用树：奥术流转（通用根）→ 法力屏障 / 快速咏唱。
        check("魔法师树恰好 15 个节点（旧 2 格 + P2-3 的 13 格）",
                SkillNode.tree(BloodOath.MAGICIAN).length == 15,
                "实际 " + SkillNode.tree(BloodOath.MAGICIAN).length + " 个");
        check("魔法师树有 3 个根（魔符铭刻 / 元素涌流 / 奥术流转）",
                countRoots(BloodOath.MAGICIAN) == 3, "实际 " + countRoots(BloodOath.MAGICIAN) + " 个");
        check("魔法师根节点没有前置",
                SkillNode.MAGICIAN_GLYPH_INSCRIPTION.requiredId() == null,
                String.valueOf(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.requiredId()));
        check("定位魔符的前置是魔符铭刻",
                SkillNode.MAGICIAN_GLYPH_LOCATE.required() == SkillNode.MAGICIAN_GLYPH_INSCRIPTION,
                String.valueOf(SkillNode.MAGICIAN_GLYPH_LOCATE.requiredId()));
        check("魔法师两个节点同排并列（row 相同、col 递增）",
                SkillNode.MAGICIAN_GLYPH_INSCRIPTION.row() == SkillNode.MAGICIAN_GLYPH_LOCATE.row()
                        && SkillNode.MAGICIAN_GLYPH_INSCRIPTION.column() < SkillNode.MAGICIAN_GLYPH_LOCATE.column(),
                SkillNode.MAGICIAN_GLYPH_INSCRIPTION.column() + "," + SkillNode.MAGICIAN_GLYPH_INSCRIPTION.row()
                        + " -> "
                        + SkillNode.MAGICIAN_GLYPH_LOCATE.column() + "," + SkillNode.MAGICIAN_GLYPH_LOCATE.row());

        Set<String> ids = new HashSet<>();
        for (SkillNode node : SkillNode.values()) {
            ids.add(node.id());
        }
        check("技能节点 id 唯一", ids.size() == SkillNode.values().length,
                SkillNode.values().length + " 个节点 / " + ids.size() + " 个 id");

        // 每个职业的非空树：至少有一个根；
        // 狂战士是「三个并列根」（无惧痛苦 / 血魔之怒 / 鲜血渴望），刺客也是三个
        // （暗杀专家 / 影子大师 / 敏锐感知），与 MAX_ROOTS_PER_JOB = 3 对齐。
        for (BloodOath job : BloodOath.catalog()) {
            SkillNode[] nodes = SkillNode.tree(job);
            if (nodes.length == 0) {
                continue;
            }
            int roots = countRoots(job);
            check("[" + job.id() + "] 至少有一个根节点", roots >= 1, "实际 " + roots + " 个");
        }
        check("狂战士有三个并列根（无惧痛苦 / 血魔之怒 / 鲜血渴望）",
                countRoots(BloodOath.BERSERKER) == 3, "实际 " + countRoots(BloodOath.BERSERKER) + " 个");
        check("默认选中的根是「无惧痛苦」",
                SkillNode.root(BloodOath.BERSERKER) == SkillNode.UNBREAKABLE,
                String.valueOf(SkillNode.root(BloodOath.BERSERKER)));

        // 前置必须存在、不能自成环、列号必须递增（布局是从左到右的树）
        Set<String> cells = new HashSet<>();
        for (SkillNode node : berserker) {
            String tag = "[" + node.id() + "]";
            check(tag + "花费至少 1 点", node.cost() >= 1, "实际 " + node.cost());
            check(tag + "翻译键结构正确", node.nameKey().equals("isekai.skill." + node.id())
                    && node.descKey().equals(node.nameKey() + ".desc"), node.nameKey());
            check(tag + "图标路径正确",
                    node.iconPath().equals("textures/gui/skill_" + node.id() + ".png"), node.iconPath());

            cells.add(node.column() + "," + node.row());
            check(tag + "布局格子不与他人重叠", cells.size() == countCellsSoFar(berserker, node),
                    "格子 " + node.column() + "," + node.row());

            SkillNode parent = node.required();
            if (node.requiredId() != null) {
                check(tag + "前置节点存在", parent != null, "找不到 " + node.requiredId());
                if (parent != null) {
                    check(tag + "排在它的前置右边", parent.column() < node.column(),
                            parent.column() + " -> " + node.column());
                }
            }
            check(tag + "前置链无环", !hasCycle(node), "前置链回到自己");
        }

        // 互斥组：至少两个成员；成员之间不能是祖先/后代（那会互相锁死）
        Set<String> groups = new HashSet<>();
        for (SkillNode node : berserker) {
            if (node.exclusiveGroup() != null) {
                groups.add(node.exclusiveGroup());
            }
        }
        check("至少有一个互斥组", !groups.isEmpty(), "实际 " + groups.size() + " 个");
        for (String group : groups) {
            List<SkillNode> members = new ArrayList<>();
            for (SkillNode node : berserker) {
                if (group.equals(node.exclusiveGroup())) {
                    members.add(node);
                }
            }
            check("互斥组 " + group + " 至少 2 个成员", members.size() >= 2, "实际 " + members.size());
            for (SkillNode a : members) {
                for (SkillNode b : members) {
                    if (a != b) {
                        check("互斥组 " + group + " 的 " + a.id() + " 与 " + b.id() + " 不互为前置",
                                !isAncestor(a, b) && !isAncestor(b, a), "互为前置会锁死");
                    }
                }
            }
        }
    }

    /**
     * 一棵树里有几个根（{@code requiredId == null}）。
     *
     * <p>狂战士是 3：无惧痛苦（承伤流根）+ 血魔之怒（血魔流根）+ 鲜血渴望（通用树根）。
     * 前两个同属互斥组 {@code berserker_root}，第三个是「两条流派都能点」的通用根。
     * 这正是 {@code SkillTreeRules.MAX_ROOTS_PER_JOB = 3} 的真实形状。
     * </p>
     */
    private static int countRoots(BloodOath job) {
        int roots = 0;
        for (SkillNode node : SkillNode.tree(job)) {
            if (node.requiredId() == null) {
                roots++;
            }
        }
        return roots;
    }

    /** 用来判断「当前节点之前有没有别的节点已经占了这一格」。 */
    private static int countCellsSoFar(SkillNode[] nodes, SkillNode target) {        Set<String> seen = new HashSet<>();
        for (SkillNode node : nodes) {
            seen.add(node.column() + "," + node.row());
            if (node == target) {
                return seen.size();
            }
        }
        return -1;
    }

    private static boolean hasCycle(SkillNode start) {
        Set<String> seen = new HashSet<>();
        SkillNode cursor = start;
        while (cursor != null) {
            if (!seen.add(cursor.id())) {
                return true;
            }
            cursor = cursor.required();
        }
        return false;
    }

    private static boolean isAncestor(SkillNode candidate, SkillNode node) {
        SkillNode cursor = node.required();
        while (cursor != null) {
            if (cursor == candidate) {
                return true;
            }
            cursor = cursor.required();
        }
        return false;
    }

    // ------------------------------------------------------------------
    // 血魔之怒（并列根：与「无惧痛苦」互斥）
    // ------------------------------------------------------------------
    private static void checkBloodDemon() {
        SkillNode demon = SkillNode.BLOOD_DEMON_WRATH;
        SkillNode root = SkillNode.UNBREAKABLE;
        BloodOath job = BloodOath.BERSERKER;

        check("血魔之怒存在且属于狂战士", demon.job() == job, String.valueOf(demon.job()));
        check("血魔之怒花费 1 点", demon.cost() == 1, "实际 " + demon.cost());
        check("血魔之怒没有前置（并列根）", demon.requiredId() == null,
                String.valueOf(demon.requiredId()));

        // 平行布局：同列（同一层级）、不同行（并列而不重叠）
        check("血魔之怒与无惧痛苦同列（同一层级）",
                demon.column() == root.column(),
                demon.column() + " vs " + root.column());
        check("血魔之怒与无惧痛苦不同行（视觉并列）",
                demon.row() != root.row(), demon.row() + " vs " + root.row());

        // 互斥组：两者必须同组，否则「只能选一个」在数据层就不成立
        check("血魔之怒与无惧痛苦同属互斥组",
                demon.exclusiveGroup() != null
                        && demon.exclusiveGroup().equals(root.exclusiveGroup()),
                demon.exclusiveGroup() + " vs " + root.exclusiveGroup());

        // 数值：40% 护甲效率 / 50% 伤害转生命
        check("护甲效率常量 = 0.40", close(SkillEffects.BLOOD_DEMON_ARMOR_EFFICIENCY, 0.40D),
                String.valueOf(SkillEffects.BLOOD_DEMON_ARMOR_EFFICIENCY));
        check("伤害转生命常量 = 0.50", close(SkillEffects.BLOOD_DEMON_DAMAGE_TO_HEALTH, 0.50D),
                String.valueOf(SkillEffects.BLOOD_DEMON_DAMAGE_TO_HEALTH));
        check("40% 效率 → MULTIPLY_TOTAL -0.60",
                close(BerserkerMath.armorEfficiencyModifier(0.40D), -0.60D),
                String.valueOf(BerserkerMath.armorEfficiencyModifier(0.40D)));
        check("0% 效率（换血形态）→ MULTIPLY_TOTAL -1.00",
                close(BerserkerMath.armorEfficiencyModifier(0.0D), -1.0D),
                String.valueOf(BerserkerMath.armorEfficiencyModifier(0.0D)));
        check("血魔之怒形态护甲效率 = 0.40",
                close(SkillEffects.armorEfficiency(learned("blood_demon_wrath")), 0.40D),
                String.valueOf(SkillEffects.armorEfficiency(learned("blood_demon_wrath"))));
        check("血魔之怒形态伤害转生命 = 0.50",
                close(SkillEffects.damageToHealthRatio(learned("blood_demon_wrath")), 0.50D),
                String.valueOf(SkillEffects.damageToHealthRatio(learned("blood_demon_wrath"))));
        check("换血形态不吸血",
                close(SkillEffects.damageToHealthRatio(learned("unbreakable")), 0.0D), "有吸血");

        // 形态判定
        check("未学任何根 → 形态 NONE", SkillEffects.mode(learned()) == SkillEffects.Mode.NONE,
                String.valueOf(SkillEffects.mode(learned())));
        check("学无惧痛苦 → 形态 护甲换血",
                SkillEffects.mode(learned("unbreakable")) == SkillEffects.Mode.ARMOR_TO_POOL, "形态错");
        check("学血魔之怒 → 形态 血魔之怒",
                SkillEffects.mode(learned("blood_demon_wrath")) == SkillEffects.Mode.BLOOD_DEMON, "形态错");

        // 互斥双向（数据层判定，不是界面置灰）
        check("学了无惧痛苦后血魔之怒被互斥",
                SkillTreeRules.canLearn(demon, job, learned("unbreakable"), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("学了血魔之怒后无惧痛苦被互斥",
                SkillTreeRules.canLearn(root, job, learned("blood_demon_wrath"), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");

        // 与既有分支的联动：无惧痛苦被互斥 → 血之淬炼/铁皮因前置缺失全部不可学
        check("学了血魔之怒后血之淬炼不可学（前置缺失）",
                SkillTreeRules.canLearn(SkillNode.BLOOD_TEMPERING, job,
                        learned("blood_demon_wrath"), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("学了血魔之怒后铁皮不可学（前置缺失）",
                SkillTreeRules.canLearn(SkillNode.IRONHIDE, job,
                        learned("blood_demon_wrath"), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");

        // 脏数据：两个根都学过时必须稳定落到换血形态，不能两套效果同时开
        check("两个根的脏数据只保留一个形态",
                SkillEffects.mode(learned("unbreakable", "blood_demon_wrath"))
                        == SkillEffects.Mode.ARMOR_TO_POOL, "形态不确定");
    }

    // ------------------------------------------------------------------
    // 遗忘（含级联与退点）
    // ------------------------------------------------------------------
    private static void checkForget() {
        BloodOath job = BloodOath.BERSERKER;
        SkillNode root = SkillNode.UNBREAKABLE;
        SkillNode demon = SkillNode.BLOOD_DEMON_WRATH;

        // ① 互斥与「缺前置」在界面上必须同态（数据层仍各自区分）
        SkillTreeRules.Check exclusive = SkillTreeRules.canLearn(demon, job, learned("unbreakable"), 3);
        SkillTreeRules.Check missing = SkillTreeRules.canLearn(SkillNode.PAIN_FEAST, job, learned(), 3);
        check("互斥仍由数据层判定（没有被界面吞掉）",
                exclusive.failure() == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT,
                String.valueOf(exclusive.failure()));
        check("缺前置由数据层判定",
                missing.failure() == SkillTreeRules.Failure.MISSING_PREREQUISITE,
                String.valueOf(missing.failure()));
        check("互斥与缺前置的界面状态相同（都是未解锁）",
                SkillTreeRules.displayState(exclusive, false) == SkillTreeRules.DisplayState.LOCKED
                        && SkillTreeRules.displayState(missing, false) == SkillTreeRules.DisplayState.LOCKED,
                SkillTreeRules.displayState(exclusive, false) + " / "
                        + SkillTreeRules.displayState(missing, false));
        check("已学节点在界面状态里是已学",
                SkillTreeRules.displayState(exclusive, true) == SkillTreeRules.DisplayState.LEARNED,
                "错了");

        // ② 遗忘单个节点：退还 1 点
        SkillTreeRules.ForgetPlan single = SkillTreeRules.forgetPlan(demon, learned("blood_demon_wrath"));
        check("遗忘单个节点退还 1 点",
                single.nodes().size() == 1 && single.refund() == 1,
                single.nodes().size() + " 个 / " + single.refund() + " 点");
        check("没学过的节点遗忘计划为空",
                SkillTreeRules.forgetPlan(root, learned()).isEmpty(), "计划不为空");

        // ③ 级联：沿前置连线递归
        SkillTreeRules.ForgetPlan cascade = SkillTreeRules.forgetPlan(
                root, learned("unbreakable", "blood_tempering"));
        check("遗忘根节点级联遗忘它的分支（2 个 / 2 点）",
                cascade.nodes().size() == 2 && cascade.refund() == 2,
                cascade.nodes().size() + " 个 / " + cascade.refund() + " 点");
        check("级联计划包含根与分支",
                cascade.nodes().contains(root) && cascade.nodes().contains(SkillNode.BLOOD_TEMPERING),
                String.valueOf(cascade.nodes()));

        SkillTreeRules.ForgetPlan deep = SkillTreeRules.forgetPlan(
                root, learned("unbreakable", "ironhide", "second_wind"));
        check("级联一直走到孙节点（3 个 / 3 点）",
                deep.nodes().size() == 3 && deep.refund() == 3,
                deep.nodes().size() + " 个 / " + deep.refund() + " 点");

        SkillTreeRules.ForgetPlan leafOnly = SkillTreeRules.forgetPlan(
                SkillNode.PAIN_FEAST, learned("unbreakable", "blood_tempering", "pain_feast"));
        check("遗忘终端只退它自己（1 个 / 1 点），不动上游",
                leafOnly.nodes().size() == 1 && leafOnly.refund() == 1,
                leafOnly.nodes().size() + " 个 / " + leafOnly.refund() + " 点");

        // ④ 不误伤：只沿连线，不碰互斥兄弟与无关节点
        check("级联不会带上并列根「血魔之怒」",
                !cascade.nodes().contains(demon), "误伤了血魔之怒");
        // 血魔流在「血之狂宴」之后分叉：B1 爆发真伤线（血液沸腾 → 生命养料）
        // 与 B2 血盾坦战线（猩红共鸣 → 猩红冲击波）互斥。所以血魔之怒的下游是 7 个：
        //   代偿 → 残影 → 狂宴 → 沸腾 → 养料（B1）
        //                  └→ 共鸣 → 冲击波（B2）
        check("descendants(血魔之怒) 是 7 个下游（B1 三节 + B2 两节 + 代偿 / 残影）",
                SkillTreeRules.descendants(demon).size() == 7
                        && SkillTreeRules.descendants(demon).contains(SkillNode.BLOOD_COMPENSATION)
                        && SkillTreeRules.descendants(demon).contains(SkillNode.CRIMSON_AFTERIMAGE)
                        && SkillTreeRules.descendants(demon).contains(SkillNode.BLOOD_FEAST)
                        && SkillTreeRules.descendants(demon).contains(SkillNode.BLOOD_BOILING)
                        && SkillTreeRules.descendants(demon).contains(SkillNode.LIFE_NOURISHMENT)
                        && SkillTreeRules.descendants(demon).contains(SkillNode.CRIMSON_RESONANCE)
                        && SkillTreeRules.descendants(demon).contains(SkillNode.CRIMSON_SHOCKWAVE),
                String.valueOf(SkillTreeRules.descendants(demon)));

        // 这里只学了 B1 线（血魔之怒 + 5 个下游，共 6 个）：遗忘血魔之怒必须连带退回后面五点。
        // B2 线的猩红共鸣 / 猩红冲击波没有学，所以不进计划——级联只收「已学」的节点。
        SkillTreeRules.ForgetPlan demonCascade = SkillTreeRules.forgetPlan(
                demon, learned("blood_demon_wrath", "blood_compensation",
                        "crimson_afterimage", "blood_feast", "blood_boiling", "life_nourishment"));
        check("遗忘血魔之怒级联 6 个节点 / 退 6 点",
                demonCascade.nodes().size() == 6 && demonCascade.refund() == 6,
                demonCascade.nodes().size() + " 个 / " + demonCascade.refund() + " 点");
        check("级联包含鲜血代偿、猩红残影、血之狂宴、血液沸腾与生命养料",
                demonCascade.nodes().contains(SkillNode.BLOOD_COMPENSATION)
                        && demonCascade.nodes().contains(SkillNode.CRIMSON_AFTERIMAGE)
                        && demonCascade.nodes().contains(SkillNode.BLOOD_FEAST)
                        && demonCascade.nodes().contains(SkillNode.BLOOD_BOILING)
                        && demonCascade.nodes().contains(SkillNode.LIFE_NOURISHMENT),
                String.valueOf(demonCascade.nodes()));
        // 承伤流：两条互斥数值线（淬炼→盛宴 / 铁皮→二次呼吸）在「痛苦壁垒 [3,1]」处汇入主干，
        // 再分叉成 浴血狂骨 [4,0] / 爆血 [4,2]，最后一起汇到暴食之血 [5,1]。
        // 所以无惧痛苦的下游是 8 个，且「二选一前置」的两条边都要能被递归到。
        check("descendants(无惧痛苦) 是 8 个下游（含痛苦壁垒 / 浴血狂骨 / 爆血 / 暴食之血）",
                SkillTreeRules.descendants(root).size() == 8
                        && SkillTreeRules.descendants(root).contains(SkillNode.PAIN_BARRIER)
                        && SkillTreeRules.descendants(root).contains(SkillNode.BLOOD_BONE)
                        && SkillTreeRules.descendants(root).contains(SkillNode.BLOOD_BURST)
                        && SkillTreeRules.descendants(root).contains(SkillNode.GLUTTONOUS_BLOOD),
                String.valueOf(SkillTreeRules.descendants(root).size()));
        check("遗忘分支不会连带遗忘根节点",
                !SkillTreeRules.forgetPlan(SkillNode.BLOOD_TEMPERING,
                        learned("unbreakable", "blood_tempering")).nodes().contains(root), "误伤了根");

        // ⑤ 遗忘后效果失效（形态回落、护甲恢复、不再吸血）
        Set<String> afterForget = minus(learned("blood_demon_wrath"), single.nodes());
        check("遗忘血魔之怒后形态回落到 NONE",
                SkillEffects.mode(afterForget) == SkillEffects.Mode.NONE,
                String.valueOf(SkillEffects.mode(afterForget)));
        check("遗忘后护甲效率回到 100%",
                close(SkillEffects.armorEfficiency(afterForget), 1.0D),
                String.valueOf(SkillEffects.armorEfficiency(afterForget)));
        check("遗忘后不再吸血",
                close(SkillEffects.damageToHealthRatio(afterForget), 0.0D), "还在吸");
        Set<String> afterRootForget = minus(learned("unbreakable", "ironhide"), deep.nodes());
        check("遗忘无惧痛苦后不再有额外血量池形态",
                SkillEffects.mode(afterRootForget) == SkillEffects.Mode.NONE,
                String.valueOf(SkillEffects.mode(afterRootForget)));

        // ⑥ 遗忘后互斥组解锁，可以改选另一分支
        check("遗忘血魔之怒后无惧痛苦恢复可学",
                SkillTreeRules.canLearn(root, job, afterForget, 3).ok(), "仍不可学");

        // ⑦ 翻译覆盖（遗忘按钮 / 提示 / 级联 / 互斥说明）
        String zh = readText(ASSET_ROOT + "lang/zh_cn.json");
        String en = readText(ASSET_ROOT + "lang/en_us.json");
        String[] keys = {
                "isekai.screen.skill.forget",
                "isekai.screen.skill.forget_confirm",
                "isekai.screen.skill.forget_confirm_hint",
                "isekai.screen.skill.exclusive_hint",
                "isekai.message.skill_forgotten",
                "isekai.message.skill_forgotten_cascade",
                "isekai.message.skill_forget_not_learned"
        };
        for (String key : keys) {
            check("中文翻译覆盖 " + key, zh != null && zh.contains("\"" + key + "\":"), "zh 缺");
            check("英文语言文件也写中文 " + key, en != null && en.contains("\"" + key + "\":"), "en 缺");
        }
    }

    /** 从已学集合里移除一批节点（模拟遗忘后的状态）。 */
    private static Set<String> minus(Set<String> learned, List<SkillNode> nodes) {
        Set<String> copy = new LinkedHashSet<>(learned);
        for (SkillNode node : nodes) {
            copy.remove(node.id());
        }
        return copy;
    }

    // ------------------------------------------------------------------
    // 图标与翻译
    // ------------------------------------------------------------------
    private static void checkIconAndLangAssets() {
        String zh = readText(ASSET_ROOT + "lang/zh_cn.json");
        String en = readText(ASSET_ROOT + "lang/en_us.json");
        check("中文语言文件可读", zh != null && !zh.isEmpty(), String.valueOf(zh == null));
        check("英文语言文件可读", en != null && !en.isEmpty(), String.valueOf(en == null));

        Set<Integer> fingerprints = new HashSet<>();
        for (SkillNode node : SkillNode.values()) {
            String tag = "[" + node.id() + "]";
            byte[] png = readBytes(ASSET_ROOT + node.iconPath());
            if (png == null) {
                check(tag + "技能图标存在", false, "找不到 " + ASSET_ROOT + node.iconPath());
                continue;
            }
            check(tag + "技能图标存在", true, png.length + " 字节");
            int[] size = pngSize(png);
            check(tag + "技能图标 32x32",
                    size != null && size[0] == ICON_SIZE && size[1] == ICON_SIZE,
                    size == null ? "不是 PNG" : size[0] + "x" + size[1]);
            fingerprints.add(Arrays.hashCode(png));

            // 界面恒中文：两个语言文件里都必须有这条翻译，否则英文客户端会露出原始 key
            if (zh != null) {
                check(tag + "中文名已翻译", zh.contains("\"" + node.nameKey() + "\":"), node.nameKey());
                check(tag + "中文简介已翻译", zh.contains("\"" + node.descKey() + "\":"), node.descKey());
            }
            if (en != null) {
                check(tag + "英文语言文件也写中文（界面恒中文）",
                        en.contains("\"" + node.nameKey() + "\":"), node.nameKey());
            }
        }
        check("技能图标互不相同",
                fingerprints.size() == SkillNode.values().length,
                fingerprints.size() + " 张不同 / " + SkillNode.values().length + " 个节点");

        // ---- 药水效果图标（mob_effect）----
        // 1.20.1 的 HUD 按 18×18 绘制；缺文件就会画紫黑 missing texture。
        // 这里把「加了新效果却忘记配图标」挡在构建期——比进游戏看 HUD 可靠。
        //
        // P1 新增 7 个：刺客的 弱点割裂 / 影舞；狂战士的 痛苦壁垒 / 爆血无敌 /
        // 暴食之血 / 猩红虚弱 / 血债血偿。清单是「全部已注册效果」的镜像——
        // 只加效果不加图标，这条会先红，而不是等玩家在 HUD 上看到紫黑格。
        // P2-1 再补剑士 4 个：壁垒誓约 / 不动要塞 / 破势突刺 / 剑意余波。
        // P2-2 再补游侠 4 个：致命一箭就绪 / 狩猎标记 / 电流麻痹 / 狩猎陷阱易伤。
        // P2-3 再补牧师与魔法师 7 个：神圣干预 / 痛楚诅咒 / 绝望领域 / 狂热献祭 /
        //   奥术矩阵 / 奥术剑暴 / 奥术回流。
        // 清单仍然刻意是「全部已注册效果」的手抄镜像：只加效果不加图标，这条会先红，
        // 而不是等玩家在 HUD 上看到紫黑格。
        for (String effectId : new String[]{
                "omen", "omen_vulnerability", "blood_feast", "blood_boiling",
                "weakness_cleave", "shadow_dance", "pain_barrier", "blood_burst_invuln",
                "gluttonous_blood", "crimson_weakness", "blood_for_blood",
                "bulwark_vow", "immovable_fortress", "stance_breaker_thrust", "blade_aftershock",
                "deadeye_ready", "hunting_mark", "volt_paralyze", "hunting_trap_vuln",
                "divine_intervention", "curse_of_agony", "domain_of_despair",
                "fanatic_sacrifice", "arcane_matrix", "arcane_sword_storm", "arcane_flow"}) {
            String path = ASSET_ROOT + "textures/mob_effect/" + effectId + ".png";
            byte[] png = readBytes(path);
            check("[" + effectId + "] 效果图标存在（缺了会显示紫黑格）", png != null, path);
            if (png != null) {
                int[] size = pngSize(png);
                check("[" + effectId + "] 效果图标 18x18",
                        size != null && size[0] == 18 && size[1] == 18,
                        size == null ? "不是 PNG" : size[0] + "x" + size[1]);
            }
        }
    }

    // ------------------------------------------------------------------
    // 学习规则
    // ------------------------------------------------------------------
    private static void checkLearningRules() {
        BloodOath job = BloodOath.BERSERKER;
        Set<String> none = learned();

        check("空手时学根节点：点数够 → 可学",
                SkillTreeRules.canLearn(SkillNode.UNBREAKABLE, job, none, 3).ok(), "被拒");
        check("点数 0 学根节点 → 点数不足",
                SkillTreeRules.canLearn(SkillNode.UNBREAKABLE, job, none, 0).failure()
                        == SkillTreeRules.Failure.NOT_ENOUGH_POINTS, "没报点数不足");
        check("点数刚好等于花费 → 可学",
                SkillTreeRules.canLearn(SkillNode.UNBREAKABLE, job, none, 1).ok(), "被拒");

        SkillTreeRules.Check missing = SkillTreeRules.canLearn(SkillNode.PAIN_FEAST, job, none, 5);
        check("没学前置学终端 → 未解锁",
                missing.failure() == SkillTreeRules.Failure.MISSING_PREREQUISITE
                        && missing.other() == SkillNode.BLOOD_TEMPERING,
                String.valueOf(missing.failure()));

        check("没学根节点学分支 → 未解锁",
                SkillTreeRules.canLearn(SkillNode.IRONHIDE, job, none, 5).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");

        Set<String> rootOnly = learned("unbreakable");
        check("学了根之后分支一可学",
                SkillTreeRules.canLearn(SkillNode.IRONHIDE, job, rootOnly, 2).ok(), "被拒");
        check("学了根之后分支二也可学",
                SkillTreeRules.canLearn(SkillNode.BLOOD_TEMPERING, job, rootOnly, 2).ok(), "被拒");

        SkillTreeRules.Check exclusive = SkillTreeRules.canLearn(
                SkillNode.BLOOD_TEMPERING, job, learned("unbreakable", "ironhide"), 3);
        check("学了铁皮之后血之淬炼被互斥拦下",
                exclusive.failure() == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT
                        && exclusive.other() == SkillNode.IRONHIDE,
                String.valueOf(exclusive.failure()));
        check("学了血之淬炼之后铁皮被互斥拦下",
                SkillTreeRules.canLearn(SkillNode.IRONHIDE, job,
                        learned("unbreakable", "blood_tempering"), 3).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");

        check("重复学同一个节点 → 已学",
                SkillTreeRules.canLearn(SkillNode.UNBREAKABLE, job, rootOnly, 3).failure()
                        == SkillTreeRules.Failure.ALREADY_LEARNED, "没拦");

        // 互斥判定要排在点数之前：两个原因同时成立时，先告诉玩家「路已经选了」
        check("互斥优先于点数不足",
                SkillTreeRules.canLearn(SkillNode.BLOOD_TEMPERING, job,
                        learned("unbreakable", "ironhide"), 0).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "顺序错了");

        check("别的职业的技能节点一律拒绝（职业不匹配）",
                SkillTreeRules.canLearn(SkillNode.UNBREAKABLE, BloodOath.SWORDSMAN, none, 99).failure()
                        == SkillTreeRules.Failure.WRONG_JOB, "没拦");
        check("null 节点安全拒绝",
                SkillTreeRules.canLearn(null, job, none, 99).failure()
                        == SkillTreeRules.Failure.WRONG_JOB, "没拦");

        // 脏存档：同组两个都学过时，效果层只能认一个
        Set<String> dirty = learned("unbreakable", "blood_tempering", "ironhide");
        check("互斥脏数据归一化后只保留一个分支",
                SkillTreeRules.normalise(dirty).size() == 2
                        && SkillTreeRules.normalise(dirty).contains("unbreakable")
                        && SkillTreeRules.normalise(dirty).contains("blood_tempering"),
                String.valueOf(SkillTreeRules.normalise(dirty)));

        // 鲜血代偿挂在血魔之怒下面：无惧痛苦分支的人天然学不到它
        check("学了血魔之怒后鲜血代偿可学",
                SkillTreeRules.canLearn(SkillNode.BLOOD_COMPENSATION, job,
                        learned("blood_demon_wrath"), 2).ok(), "被拒");
        check("没学血魔之怒时鲜血代偿未解锁",
                SkillTreeRules.canLearn(SkillNode.BLOOD_COMPENSATION, job,
                        learned("unbreakable"), 5).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");

        // 血魔流派第二层：猩红残影挂在鲜血代偿下面
        check("学了鲜血代偿后猩红残影可学",
                SkillTreeRules.canLearn(SkillNode.CRIMSON_AFTERIMAGE, job,
                        learned("blood_demon_wrath", "blood_compensation"), 2).ok(), "被拒");
        check("没学鲜血代偿时猩红残影未解锁",
                SkillTreeRules.canLearn(SkillNode.CRIMSON_AFTERIMAGE, job,
                        learned("blood_demon_wrath"), 5).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");

        // 血魔流派第三层：血之狂宴挂在猩红残影下面
        check("学了猩红残影后血之狂宴可学",
                SkillTreeRules.canLearn(SkillNode.BLOOD_FEAST, job,
                        learned("blood_demon_wrath", "blood_compensation", "crimson_afterimage"), 2).ok(),
                "被拒");
        check("没学猩红残影时血之狂宴未解锁",
                SkillTreeRules.canLearn(SkillNode.BLOOD_FEAST, job,
                        learned("blood_demon_wrath", "blood_compensation"), 5).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");

        // 血魔流派第四层：血液沸腾挂在血之狂宴下面
        check("学了血之狂宴后血液沸腾可学",
                SkillTreeRules.canLearn(SkillNode.BLOOD_BOILING, job,
                        learned("blood_demon_wrath", "blood_compensation", "crimson_afterimage",
                                "blood_feast"), 2).ok(), "被拒");
        check("没学血之狂宴时血液沸腾未解锁",
                SkillTreeRules.canLearn(SkillNode.BLOOD_BOILING, job,
                        learned("blood_demon_wrath", "crimson_afterimage"), 5).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");

        // 血魔流派第五层：生命养料（被动，击杀回血）挂在血液沸腾下面
        Set<String> upToBoiling = learned("blood_demon_wrath", "blood_compensation",
                "crimson_afterimage", "blood_feast", "blood_boiling");
        check("学了血液沸腾后生命养料可学",
                SkillTreeRules.canLearn(SkillNode.LIFE_NOURISHMENT, job, upToBoiling, 1).ok(), "被拒");
        SkillTreeRules.Check noBoiling = SkillTreeRules.canLearn(
                SkillNode.LIFE_NOURISHMENT, job, learned("blood_demon_wrath", "blood_compensation",
                        "crimson_afterimage", "blood_feast"), 5);
        check("没学血液沸腾时生命养料的缺失前置就是血液沸腾",
                noBoiling.failure() == SkillTreeRules.Failure.MISSING_PREREQUISITE
                        && noBoiling.other() == SkillNode.BLOOD_BOILING,
                String.valueOf(noBoiling.failure()) + " / " + noBoiling.other());
        check("学了生命养料之后再点一次 → 已学",
                SkillTreeRules.canLearn(SkillNode.LIFE_NOURISHMENT, job,
                        learned("blood_demon_wrath", "blood_compensation", "crimson_afterimage",
                                "blood_feast", "blood_boiling", "life_nourishment"), 5).failure()
                        == SkillTreeRules.Failure.ALREADY_LEARNED, "没拦");
        check("前置齐了但点数 0 → 生命养料报点数不足",
                SkillTreeRules.canLearn(SkillNode.LIFE_NOURISHMENT, job, upToBoiling, 0).failure()
                        == SkillTreeRules.Failure.NOT_ENOUGH_POINTS, "没报点数不足");
    }

    // ------------------------------------------------------------------
    // 效果
    // ------------------------------------------------------------------
    private static void checkEffects() {
        check("什么都没学 → 单位元修正",
                SkillEffects.modifiers(learned()).equals(SkillEffects.Modifiers.NONE),
                String.valueOf(SkillEffects.modifiers(learned())));
        check("只学根节点 → 无修正（根只是开关）",
                SkillEffects.modifiers(learned("unbreakable")).equals(SkillEffects.Modifiers.NONE),
                String.valueOf(SkillEffects.modifiers(learned("unbreakable"))));

        SkillEffects.Modifiers ironhide = SkillEffects.modifiers(learned("unbreakable", "ironhide"));
        check("铁皮 → 池上限 ×1.10",
                close(ironhide.poolCapMultiplier(), 1.10D) && close(ironhide.perHitCapBonus(), 0.0D),
                String.valueOf(ironhide));

        SkillEffects.Modifiers stacked = SkillEffects.modifiers(
                learned("unbreakable", "ironhide", "second_wind"));
        check("铁皮 + 二次呼吸 → 池上限 ×1.21（叠乘）",
                close(stacked.poolCapMultiplier(), 1.21D), String.valueOf(stacked));

        SkillEffects.Modifiers temper = SkillEffects.modifiers(
                learned("unbreakable", "blood_tempering"));
        check("血之淬炼 → 单次回填上限 +0.05",
                close(temper.perHitCapBonus(), 0.05D), String.valueOf(temper));

        SkillEffects.Modifiers feast = SkillEffects.modifiers(
                learned("unbreakable", "blood_tempering", "pain_feast"));
        check("痛觉盛宴 → 回填系数 ×1.10",
                close(feast.recoveryMultiplier(), 1.10D), String.valueOf(feast));

        check("未学根节点时效果不生效", !SkillEffects.hasRoot(learned("ironhide")), "判成了生效");
        check("学了根节点时效果生效", SkillEffects.hasRoot(learned("unbreakable")), "判成了不生效");

        // ---- 鲜血代偿（血魔流派第一层）----
        // 口径：吸血倍率 = 1 + 已损失生命比例，满血 1.0 / 半血 1.5 / 残血 2.0
        Set<String> demonOnly = learned("blood_demon_wrath");
        check("鲜血代偿：没学它时倍率恒 1.0",
                close(SkillEffects.bloodCompensationMultiplier(demonOnly, 0.0F, 20.0F), 1.0D),
                String.valueOf(SkillEffects.bloodCompensationMultiplier(demonOnly, 0.0F, 20.0F)));

        Set<String> demonComp = learned("blood_demon_wrath", "blood_compensation");
        check("鲜血代偿：满血 ×1.0",
                close(SkillEffects.bloodCompensationMultiplier(demonComp, 20.0F, 20.0F), 1.0D), "满血");
        check("鲜血代偿：半血 ×1.5",
                close(SkillEffects.bloodCompensationMultiplier(demonComp, 10.0F, 20.0F), 1.5D), "半血");
        check("鲜血代偿：残血 ×2.0（翻倍）",
                close(SkillEffects.bloodCompensationMultiplier(demonComp, 0.0F, 20.0F), 2.0D), "残血");
        check("鲜血代偿：血量超过上限时倍率不跌破 1.0",
                close(SkillEffects.bloodCompensationMultiplier(demonComp, 30.0F, 20.0F), 1.0D), "超上限");
        check("鲜血代偿：换血形态下不生效（脏存档）",
                close(SkillEffects.bloodCompensationMultiplier(
                        learned("unbreakable", "blood_compensation"), 0.0F, 20.0F), 1.0D), "换血形态");
        check("鲜血代偿：没学血魔之怒时不生效",
                close(SkillEffects.bloodCompensationMultiplier(
                        learned("blood_compensation"), 0.0F, 20.0F), 1.0D), "缺前置");

        // 实际吸血口径 = 基础 50% × 倍率
        double residualAtLowHp = SkillEffects.damageToHealthRatio(demonComp)
                * SkillEffects.bloodCompensationMultiplier(demonComp, 0.0F, 20.0F);
        check("鲜血代偿：残血时吸血回到「伤害的 100%」", close(residualAtLowHp, 1.0D),
                String.valueOf(residualAtLowHp));
        double halfHealth = SkillEffects.damageToHealthRatio(demonComp)
                * SkillEffects.bloodCompensationMultiplier(demonComp, 10.0F, 20.0F);
        check("鲜血代偿：半血时吸血「伤害的 75%」", close(halfHealth, 0.75D), String.valueOf(halfHealth));
        double fullHealth = SkillEffects.damageToHealthRatio(demonComp)
                * SkillEffects.bloodCompensationMultiplier(demonComp, 20.0F, 20.0F);
        check("鲜血代偿：满血时吸血仍是「伤害的 50%」", close(fullHealth, 0.5D), String.valueOf(fullHealth));

        // ---- 猩红残影（血盾）----
        // 口径：溢出 = 治疗量 − 缺口，上限 = 最大生命 × 30%
        Set<String> demonShield = learned("blood_demon_wrath", "blood_compensation", "crimson_afterimage");
        check("猩红残影：盾上限 = 最大生命 30%（20 → 6）",
                close(SkillEffects.crimsonShieldCap(20.0F), 6.0D),
                String.valueOf(SkillEffects.crimsonShieldCap(20.0F)));
        check("猩红残影：满血吸血全部转盾",
                close(SkillEffects.crimsonShieldGain(demonShield, 4.0D, 20.0F, 20.0F, 0.0D), 4.0D), "满血");
        check("猩红残影：掉血时先补血、不产生盾",
                close(SkillEffects.crimsonShieldGain(demonShield, 4.0D, 10.0F, 20.0F, 0.0D), 0.0D), "半血");
        check("猩红残影：治疗量超过缺口时只转超出部分（缺 4 治 6 → 盾 2）",
                close(SkillEffects.crimsonShieldGain(demonShield, 6.0D, 16.0F, 20.0F, 0.0D), 2.0D), "溢出 2");
        check("猩红残影：接近满盾时只补剩余空间（盾 5 上限 6 → 只加 1）",
                close(SkillEffects.crimsonShieldGain(demonShield, 4.0D, 20.0F, 20.0F, 5.0D), 1.0D), "剩 1 空间");
        check("猩红残影：盾满后不再增加",
                close(SkillEffects.crimsonShieldGain(demonShield, 4.0D, 20.0F, 20.0F, 6.0D), 0.0D), "已满");
        check("猩红残影：没学它时不产生盾",
                close(SkillEffects.crimsonShieldGain(
                        learned("blood_demon_wrath", "blood_compensation"), 4.0D, 20.0F, 20.0F, 0.0D), 0.0D),
                "未学");
        check("猩红残影：换血形态下不产生盾（脏存档）",
                close(SkillEffects.crimsonShieldGain(
                        learned("unbreakable", "crimson_afterimage"), 4.0D, 20.0F, 20.0F, 0.0D), 0.0D),
                "换血形态");

        // ---- 血之狂宴（A 档：每秒 2 点 / 回血 50% / 10 秒 / 冷却 60 秒）----
        Set<String> feastLearned = learned("blood_demon_wrath", "blood_compensation",
                "crimson_afterimage", "blood_feast");
        check("血之狂宴：单次伤害 2 点", close(SkillEffects.bloodFeastDamage(), 2.0D),
                String.valueOf(SkillEffects.bloodFeastDamage()));
        check("血之狂宴：10 秒共 20 点/目标", close(SkillEffects.bloodFeastTotalDamage(), 20.0D),
                String.valueOf(SkillEffects.bloodFeastTotalDamage()));
        check("血之狂宴：持续 10 秒（200 tick）", SkillEffects.BLOOD_FEAST_DURATION_TICKS == 200,
                String.valueOf(SkillEffects.BLOOD_FEAST_DURATION_TICKS));
        check("血之狂宴：作用半径 5 格", close(SkillEffects.BLOOD_FEAST_RADIUS, 5.0D),
                String.valueOf(SkillEffects.BLOOD_FEAST_RADIUS));
        check("血之狂宴：冷却 60 秒（1200 tick）", SkillEffects.BLOOD_FEAST_COOLDOWN_TICKS == 1200,
                String.valueOf(SkillEffects.BLOOD_FEAST_COOLDOWN_TICKS));

        // 结算次数：按「剩余时长的整点」触发，200 → 20 恰好 10 次
        check("血之狂宴：200 tick 内结算 10 次", SkillEffects.bloodFeastSettlements(200) == 10,
                String.valueOf(SkillEffects.bloodFeastSettlements(200)));
        check("血之狂宴：非整点不结算（199 tick 只有 9 次整点）",
                SkillEffects.bloodFeastSettlements(199) == 9,
                String.valueOf(SkillEffects.bloodFeastSettlements(199)));
        check("血之狂宴：效果结束（0 tick）不再结算", SkillEffects.bloodFeastSettlements(0) == 0,
                String.valueOf(SkillEffects.bloodFeastSettlements(0)));

        // 回血口径 = 实际伤害 × 50% × 鲜血代偿倍率
        check("血之狂宴：满血时 2 点伤害回 1 点",
                close(SkillEffects.bloodFeastHeal(feastLearned, 2.0D, 20.0F, 20.0F), 1.0D),
                String.valueOf(SkillEffects.bloodFeastHeal(feastLearned, 2.0D, 20.0F, 20.0F)));
        check("血之狂宴：残血时 2 点伤害回 2 点（吃鲜血代偿 ×2）",
                close(SkillEffects.bloodFeastHeal(feastLearned, 2.0D, 0.0F, 20.0F), 2.0D),
                String.valueOf(SkillEffects.bloodFeastHeal(feastLearned, 2.0D, 0.0F, 20.0F)));
        check("血之狂宴：没学时回血为 0",
                close(SkillEffects.bloodFeastHeal(learned("blood_demon_wrath"), 2.0D, 20.0F, 20.0F), 0.0D),
                "未学");

        // ---- 血液沸腾（30 秒吸血转真实伤害 / 冷却 60 秒且状态结束后才计时）----
        Set<String> boiling = learned("blood_demon_wrath", "blood_compensation",
                "crimson_afterimage", "blood_feast", "blood_boiling");
        check("血液沸腾：持续 30 秒（600 tick）", SkillEffects.BLOOD_BOILING_DURATION_TICKS == 600,
                String.valueOf(SkillEffects.BLOOD_BOILING_DURATION_TICKS));
        check("血液沸腾：冷却 60 秒（1200 tick）", SkillEffects.BLOOD_BOILING_COOLDOWN_TICKS == 1200,
                String.valueOf(SkillEffects.BLOOD_BOILING_COOLDOWN_TICKS));
        check("血液沸腾：吸血量等额转真实伤害（按原始吸血量）",
                close(SkillEffects.bloodBoilingTrueDamage(boiling, 4.5D), 4.5D),
                String.valueOf(SkillEffects.bloodBoilingTrueDamage(boiling, 4.5D)));
        check("血液沸腾：没学时转换量为 0",
                close(SkillEffects.bloodBoilingTrueDamage(learned("blood_demon_wrath"), 4.5D), 0.0D),
                "未学");
        check("血液沸腾：吸血为 0 时转换量也是 0",
                close(SkillEffects.bloodBoilingTrueDamage(boiling, 0.0D), 0.0D),
                "零吸血");
        check("血液沸腾：学没学它由节点决定",
                SkillEffects.hasBloodBoiling(boiling) && !SkillEffects.hasBloodBoiling(learned("blood_demon_wrath")),
                "判定错");

        // ---- 生命养料（血魔流第五层，被动：沸腾期间击杀回 5% 最大生命）----
        // 口径：以「最大生命」为基数，且不走血魔之怒的 50% 与鲜血代偿倍率——
        // 所以 20 点血条回 1 点、40 点回 2 点，而不是按已损失生命浮动。
        check("生命养料：每次击杀回 5% 最大生命（常量 = 0.05）",
                close(SkillEffects.LIFE_NOURISHMENT_HEAL_RATIO, 0.05D),
                String.valueOf(SkillEffects.LIFE_NOURISHMENT_HEAL_RATIO));
        check("生命养料：20 点血条回 1 点",
                close(SkillEffects.lifeNourishmentHeal(20.0F), 1.0D),
                String.valueOf(SkillEffects.lifeNourishmentHeal(20.0F)));
        check("生命养料：40 点血条回 2 点",
                close(SkillEffects.lifeNourishmentHeal(40.0F), 2.0D),
                String.valueOf(SkillEffects.lifeNourishmentHeal(40.0F)));
        check("生命养料：24 点血条回 1.2 点（不取整，避免血量高时翻倍误差）",
                close(SkillEffects.lifeNourishmentHeal(24.0F), 1.2D),
                String.valueOf(SkillEffects.lifeNourishmentHeal(24.0F)));
        check("生命养料：最大生命非法（0）时不给治疗",
                close(SkillEffects.lifeNourishmentHeal(0.0F), 0.0D),
                String.valueOf(SkillEffects.lifeNourishmentHeal(0.0F)));
        check("生命养料：最大生命为负时不给治疗",
                close(SkillEffects.lifeNourishmentHeal(-4.0F), 0.0D),
                String.valueOf(SkillEffects.lifeNourishmentHeal(-4.0F)));
        check("生命养料：学了才生效 / 没学不生效 / null 集合不炸",
                SkillEffects.hasLifeNourishment(
                        learned("blood_demon_wrath", "blood_compensation", "crimson_afterimage",
                                "blood_feast", "blood_boiling", "life_nourishment"))
                        && !SkillEffects.hasLifeNourishment(boiling)
                        && !SkillEffects.hasLifeNourishment(null),
                "判定错");

        // ---- 魔法师：魔符铭刻的法术伤害倍率 ----
        check("魔法师：没学魔符铭刻时倍率 1.0（不影响）",
                close(MagicianEffects.spellDamageMultiplier(learned()), 1.0D),
                String.valueOf(MagicianEffects.spellDamageMultiplier(learned())));
        check("魔法师：学了魔符铭刻后倍率 1.10",
                close(MagicianEffects.spellDamageMultiplier(learned("magician_glyph_inscription")), 1.10D),
                String.valueOf(MagicianEffects.spellDamageMultiplier(learned("magician_glyph_inscription"))));
        check("魔法师：10 点法术伤害放大成 11 点",
                close(MagicianEffects.spellDamage(learned("magician_glyph_inscription"), 10.0F), 11.0D),
                String.valueOf(MagicianEffects.spellDamage(learned("magician_glyph_inscription"), 10.0F)));
        check("魔法师：没学时伤害原样返回",
                close(MagicianEffects.spellDamage(learned(), 10.0F), 10.0D),
                String.valueOf(MagicianEffects.spellDamage(learned(), 10.0F)));
        check("魔法师：0 伤害不被放大（不留浮点噪声）",
                MagicianEffects.spellDamage(learned("magician_glyph_inscription"), 0.0F) == 0.0F,
                String.valueOf(MagicianEffects.spellDamage(learned("magician_glyph_inscription"), 0.0F)));
        check("魔法师：只学了定位魔符（没学根）同样不放大",
                close(MagicianEffects.spellDamageMultiplier(learned("magician_glyph_locate")), 1.0D),
                String.valueOf(MagicianEffects.spellDamageMultiplier(learned("magician_glyph_locate"))));
    }

    // ------------------------------------------------------------------
    // 点数预算
    // ------------------------------------------------------------------
    private static void checkBudget() {
        int path = SkillNode.UNBREAKABLE.cost()
                + SkillNode.IRONHIDE.cost()
                + SkillNode.SECOND_WIND.cost();
        check("一条完整分支的花费等于默认技能点（" + SkillTreeRules.DEFAULT_TREE_POINTS + "）",
                path == SkillTreeRules.DEFAULT_TREE_POINTS, "实际 " + path);

        int nodes = SkillNode.values().length;
        check("节点数多于默认点数（必须做取舍）",
                nodes > SkillTreeRules.DEFAULT_TREE_POINTS, nodes + " 个节点");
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

    private static byte[] readBytes(String resourcePath) {
        try (InputStream in = SkillTreeChecks.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    private static String readText(String resourcePath) {
        byte[] bytes = readBytes(resourcePath);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    /** 手读 PNG IHDR 宽高（偏移 16 / 20，大端），避免引入 java.desktop 的 ImageIO。 */
    private static int[] pngSize(byte[] data) {
        if (data == null || data.length < 24) {
            return null;
        }
        if ((data[0] & 0xFF) != 0x89 || data[1] != 'P' || data[2] != 'N' || data[3] != 'G') {
            return null;
        }
        return new int[]{readInt(data, 16), readInt(data, 20)};
    }

    private static int readInt(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24)
                | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8)
                | (data[offset + 3] & 0xFF);
    }
}
