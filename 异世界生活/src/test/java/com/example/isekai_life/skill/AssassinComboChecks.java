package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.util.Locale;
import java.util.Set;

/**
 * 连击流派 + 通用技能树规则层的自检。
 *
 * <p>与 {@code AssassinChecks} / {@code P0FoundationChecks} 同一条纪律：<b>零 MC 依赖</b>，
 * 不 new 玩家、不碰世界，只对着 {@link AssassinComboRules} 的纯函数与 {@link SkillNode}
 * 的纯数据断言。这样能挂在 {@code gradlew selfCheck} 上，改了数值忘记同步文案 / 自检时
 * 立刻红。</p>
 *
 * <h2>覆盖范围</h2>
 * <ul>
 *   <li>影点上限、每点攻/攻速加成、方案 A 分层掉点、脱战延迟（影流高点保护 + 技巧大师 +2 秒）；</li>
 *   <li>弱点割裂的每点 10%、封顶 50%、30 秒 / 20 秒的时长与冷却；</li>
 *   <li>背水影阵的 4 点阈值、1.5× 暴击、受伤 ×1.20 的代价；</li>
 *   <li>完美主义的 3 秒窗口、50% 破甲折算、影舞剩余冷却 -20%；</li>
 *   <li>影舞的 6 倍总倍率（本体 + 5 虚影）、1 秒保护期、50% 虚影减伤；</li>
 *   <li>影步处决的 {@code 1 + 0.6 × n}、8 格 / 0.6 秒无敌 / 30% 易伤；</li>
 *   <li>通用树的敏锐感知 / 影步·遁 / 伺机而动数值；</li>
 *   <li>节点前置与互斥：三根并列根、连击流 A/B 线互斥、通用树两分支互斥。</li>
 * </ul>
 */
public final class AssassinComboChecks {

    /** 浮点断言容差：所有数值都是 0.05 的整数倍，1e-9 足够。 */
    private static final double EPSILON = 1.0E-9D;

    private static int failures;
    private static int total;

    private AssassinComboChecks() {
    }

    private static void checkNoPointsMessage() {
        String key = "isekai.message.assassin_combo_no_points";
        for (String lang : new String[]{"zh_cn", "en_us"}) {
            String path = "/assets/isekai_life/lang/" + lang + ".json";
            try (var stream = AssassinComboChecks.class.getResourceAsStream(path)) {
                if (stream == null) {
                    check("语言文件", false, path);
                    continue;
                }
                var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(
                        stream, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                var value = json.get(key);
                check(lang + " " + key, value != null && value.isJsonPrimitive()
                        && value.getAsJsonPrimitive().isString() && !value.getAsString().isBlank(), path);
            } catch (java.io.IOException | com.google.gson.JsonParseException ex) {
                check("读取语言文件 " + path, false, ex.toString());
            }
        }
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkNoPointsMessage();
        checkShadowPoints();
        checkDecay();
        checkWeaknessCleave();
        checkBackwater();
        checkPerfectionism();
        checkShadowDance();
        checkShadowStep();
        checkCommonTree();
        checkNodes();

        System.out.println(String.format(Locale.ROOT,
                "ASSASSINCOMBCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 影点
    // ------------------------------------------------------------------

    private static void checkShadowPoints() {
        check("影点上限是 5", AssassinComboRules.MAX_SHADOW_POINTS == 5,
                String.valueOf(AssassinComboRules.MAX_SHADOW_POINTS));
        check("护甲效率是 80%", close(AssassinComboRules.COMBO_ARMOR_EFFICIENCY, 0.80D),
                String.valueOf(AssassinComboRules.COMBO_ARMOR_EFFICIENCY));
        check("每点攻击加成 5%", close(AssassinComboRules.SHADOW_POINT_ATTACK_BONUS, 0.05D),
                String.valueOf(AssassinComboRules.SHADOW_POINT_ATTACK_BONUS));
        check("每点攻速加成 5%", close(AssassinComboRules.SHADOW_POINT_SPEED_BONUS, 0.05D),
                String.valueOf(AssassinComboRules.SHADOW_POINT_SPEED_BONUS));

        check("5 点攻击加成 = +25%", close(AssassinComboRules.shadowPointAttackBonus(5), 0.25D),
                String.valueOf(AssassinComboRules.shadowPointAttackBonus(5)));
        check("5 点攻速加成 = +25%", close(AssassinComboRules.shadowPointSpeedBonus(5), 0.25D),
                String.valueOf(AssassinComboRules.shadowPointSpeedBonus(5)));
        check("攻击加成超过上限按 5 点算", close(AssassinComboRules.shadowPointAttackBonus(9), 0.25D),
                String.valueOf(AssassinComboRules.shadowPointAttackBonus(9)));
        check("负数影点不产生负加成", close(AssassinComboRules.shadowPointAttackBonus(-3), 0.0D),
                String.valueOf(AssassinComboRules.shadowPointAttackBonus(-3)));
        check("影点夹取：-1 → 0", AssassinComboRules.clampPoints(-1) == 0,
                String.valueOf(AssassinComboRules.clampPoints(-1)));
        check("影点夹取：9 → 5", AssassinComboRules.clampPoints(9) == 5,
                String.valueOf(AssassinComboRules.clampPoints(9)));
    }

    // ------------------------------------------------------------------
    // 方案 A：分层掉点与脱战延迟
    // ------------------------------------------------------------------

    private static void checkDecay() {
        check("5 点超时 → 4", AssassinComboRules.nextPointsOnDecay(5) == 4,
                String.valueOf(AssassinComboRules.nextPointsOnDecay(5)));
        check("4 点超时 → 3", AssassinComboRules.nextPointsOnDecay(4) == 3,
                String.valueOf(AssassinComboRules.nextPointsOnDecay(4)));
        check("3 点超时 → 2", AssassinComboRules.nextPointsOnDecay(3) == 2,
                String.valueOf(AssassinComboRules.nextPointsOnDecay(3)));
        check("2 点超时 → 1", AssassinComboRules.nextPointsOnDecay(2) == 1,
                String.valueOf(AssassinComboRules.nextPointsOnDecay(2)));
        check("1 点超时 → 0", AssassinComboRules.nextPointsOnDecay(1) == 0,
                String.valueOf(AssassinComboRules.nextPointsOnDecay(1)));
        check("0 点超时仍是 0（不会掉成负数）", AssassinComboRules.nextPointsOnDecay(0) == 0,
                String.valueOf(AssassinComboRules.nextPointsOnDecay(0)));
        check("脏数据 7 先夹到 5 再掉 → 4", AssassinComboRules.nextPointsOnDecay(7) == 4,
                String.valueOf(AssassinComboRules.nextPointsOnDecay(7)));

        check("基础脱战延迟 6 秒 = 120t",
                AssassinComboRules.decayDelayTicks(false, false, 3)
                        == AssassinComboRules.DECAY_BASE_TICKS,
                String.valueOf(AssassinComboRules.decayDelayTicks(false, false, 3)));
        check("技巧大师 +2 秒 = 160t",
                AssassinComboRules.decayDelayTicks(true, false, 3) == 160,
                String.valueOf(AssassinComboRules.decayDelayTicks(true, false, 3)));
        check("影流在 4 点时高点保护 10 秒 = 200t",
                AssassinComboRules.decayDelayTicks(false, true, 4)
                        == AssassinComboRules.DECAY_SHADOW_FLOW_TICKS,
                String.valueOf(AssassinComboRules.decayDelayTicks(false, true, 4)));
        check("影流在 5 点时同样是 200t",
                AssassinComboRules.decayDelayTicks(false, true, 5) == 200,
                String.valueOf(AssassinComboRules.decayDelayTicks(false, true, 5)));
        check("影流在 3 点时不保护，回落 120t",
                AssassinComboRules.decayDelayTicks(false, true, 3) == 120,
                String.valueOf(AssassinComboRules.decayDelayTicks(false, true, 3)));
        check("技巧大师 + 影流 5 点 = 240t",
                AssassinComboRules.decayDelayTicks(true, true, 5) == 240,
                String.valueOf(AssassinComboRules.decayDelayTicks(true, true, 5)));
    }

    // ------------------------------------------------------------------
    // 弱点割裂
    // ------------------------------------------------------------------

    private static void checkWeaknessCleave() {
        check("弱点割裂持续时间 30 秒 = 600t",
                AssassinComboRules.WEAKNESS_CLEAVE_DURATION_TICKS == 600,
                String.valueOf(AssassinComboRules.WEAKNESS_CLEAVE_DURATION_TICKS));
        check("弱点割裂冷却 20 秒 = 400t",
                AssassinComboRules.WEAKNESS_CLEAVE_COOLDOWN_TICKS == 400,
                String.valueOf(AssassinComboRules.WEAKNESS_CLEAVE_COOLDOWN_TICKS));
        check("弱点割裂锁定距离 6 格", close(AssassinComboRules.WEAKNESS_CLEAVE_RANGE, 6.0D),
                String.valueOf(AssassinComboRules.WEAKNESS_CLEAVE_RANGE));

        check("消耗 1 点 = +10%", close(AssassinComboRules.weaknessCleaveBonus(1), 0.10D),
                String.valueOf(AssassinComboRules.weaknessCleaveBonus(1)));
        check("消耗 3 点 = +30%", close(AssassinComboRules.weaknessCleaveBonus(3), 0.30D),
                String.valueOf(AssassinComboRules.weaknessCleaveBonus(3)));
        check("消耗 5 点 = +50%", close(AssassinComboRules.weaknessCleaveBonus(5), 0.50D),
                String.valueOf(AssassinComboRules.weaknessCleaveBonus(5)));
        check("消耗 9 点仍封顶 +50%", close(AssassinComboRules.weaknessCleaveBonus(9), 0.50D),
                String.valueOf(AssassinComboRules.weaknessCleaveBonus(9)));
        check("消耗 0 点 = +0%", close(AssassinComboRules.weaknessCleaveBonus(0), 0.0D),
                String.valueOf(AssassinComboRules.weaknessCleaveBonus(0)));
        check("5 点的最终倍率 = 1.5×", close(AssassinComboRules.weaknessCleaveMultiplier(5), 1.5D),
                String.valueOf(AssassinComboRules.weaknessCleaveMultiplier(5)));
    }

    // ------------------------------------------------------------------
    // 背水影阵
    // ------------------------------------------------------------------

    private static void checkBackwater() {
        Set<String> learned = Set.of(AssassinComboRules.NODE_BACKWATER_SHADOW_ARRAY);

        check("背水影阵阈值是 4 点", AssassinComboRules.BACKWATER_CRIT_THRESHOLD == 4,
                String.valueOf(AssassinComboRules.BACKWATER_CRIT_THRESHOLD));
        check("暴击倍率 1.5×", close(AssassinComboRules.BACKWATER_CRIT_MULT, 1.5D),
                String.valueOf(AssassinComboRules.BACKWATER_CRIT_MULT));
        check("4 点触发必暴击", AssassinComboRules.isBackwaterCrit(learned, 4), "4 点应为 true");
        check("5 点触发必暴击", AssassinComboRules.isBackwaterCrit(learned, 5), "5 点应为 true");
        check("3 点不触发", !AssassinComboRules.isBackwaterCrit(learned, 3), "3 点应为 false");
        check("没学背水影阵不触发", !AssassinComboRules.isBackwaterCrit(Set.of(), 5),
                "未学应为 false");
        check("用枚举名也认（调试/手写断言口径）",
                AssassinComboRules.isBackwaterCrit(Set.of("BACKWATER_SHADOW_ARRAY"), 4),
                "枚举名应被识别");

        check("触发时受伤 ×1.20", close(AssassinComboRules.backwaterTakenMultiplier(learned, 5), 1.20D),
                String.valueOf(AssassinComboRules.backwaterTakenMultiplier(learned, 5)));
        check("未触发时受伤 ×1.00",
                close(AssassinComboRules.backwaterTakenMultiplier(learned, 2), 1.0D),
                String.valueOf(AssassinComboRules.backwaterTakenMultiplier(learned, 2)));
    }

    // ------------------------------------------------------------------
    // 完美主义
    // ------------------------------------------------------------------

    private static void checkPerfectionism() {
        check("完美主义窗口 3 秒 = 60t",
                AssassinComboRules.PERFECTIONISM_WINDOW_TICKS == 60,
                String.valueOf(AssassinComboRules.PERFECTIONISM_WINDOW_TICKS));
        check("破甲比例 50%", close(AssassinComboRules.PERFECTIONISM_ARMOR_IGNORE, 0.50D),
                String.valueOf(AssassinComboRules.PERFECTIONISM_ARMOR_IGNORE));
        check("影舞冷却缩减比例 20%", close(AssassinComboRules.PERFECTIONISM_CD_REDUCE_RATIO, 0.20D),
                String.valueOf(AssassinComboRules.PERFECTIONISM_CD_REDUCE_RATIO));

        check("1200t 剩余冷却减 240t",
                AssassinComboRules.perfectionismCooldownReduction(1200L) == 240,
                String.valueOf(AssassinComboRules.perfectionismCooldownReduction(1200L)));
        check("1200t 剩 960t",
                AssassinComboRules.perfectionismReducedRemaining(1200L) == 960L,
                String.valueOf(AssassinComboRules.perfectionismReducedRemaining(1200L)));
        check("剩余 7t 时四舍五入减 1t",
                AssassinComboRules.perfectionismCooldownReduction(7L) == 1,
                String.valueOf(AssassinComboRules.perfectionismCooldownReduction(7L)));
        check("剩余 0t 不减", AssassinComboRules.perfectionismCooldownReduction(0L) == 0,
                String.valueOf(AssassinComboRules.perfectionismCooldownReduction(0L)));
        check("剩余负数不减", AssassinComboRules.perfectionismReducedRemaining(-5L) == 0L,
                String.valueOf(AssassinComboRules.perfectionismReducedRemaining(-5L)));
    }

    // ------------------------------------------------------------------
    // 影舞
    // ------------------------------------------------------------------

    private static void checkShadowDance() {
        check("影舞持续 10 秒 = 200t",
                AssassinComboRules.SHADOW_DANCE_DURATION_TICKS == 200,
                String.valueOf(AssassinComboRules.SHADOW_DANCE_DURATION_TICKS));
        check("影舞保护期 1 秒 = 20t",
                AssassinComboRules.SHADOW_DANCE_PROTECT_TICKS == 20,
                String.valueOf(AssassinComboRules.SHADOW_DANCE_PROTECT_TICKS));
        check("影舞冷却 60 秒 = 1200t",
                AssassinComboRules.SHADOW_DANCE_COOLDOWN_TICKS == 1200,
                String.valueOf(AssassinComboRules.SHADOW_DANCE_COOLDOWN_TICKS));
        check("虚影减伤 50%", close(AssassinComboRules.SHADOW_DANCE_MIRAGE_DR, 0.50D),
                String.valueOf(AssassinComboRules.SHADOW_DANCE_MIRAGE_DR));

        check("0 虚影总倍率 1×", close(AssassinComboRules.shadowDanceTotalMultiplier(0), 1.0D),
                String.valueOf(AssassinComboRules.shadowDanceTotalMultiplier(0)));
        check("1 虚影总倍率 2×", close(AssassinComboRules.shadowDanceTotalMultiplier(1), 2.0D),
                String.valueOf(AssassinComboRules.shadowDanceTotalMultiplier(1)));
        check("5 虚影总倍率 6×（本体 + 5 虚影）",
                close(AssassinComboRules.shadowDanceTotalMultiplier(5), 6.0D),
                String.valueOf(AssassinComboRules.shadowDanceTotalMultiplier(5)));
        check("超过 5 虚影仍按 5 算",
                close(AssassinComboRules.shadowDanceTotalMultiplier(9), 6.0D),
                String.valueOf(AssassinComboRules.shadowDanceTotalMultiplier(9)));
        check("负数虚影按 0 算",
                close(AssassinComboRules.shadowDanceTotalMultiplier(-2), 1.0D),
                String.valueOf(AssassinComboRules.shadowDanceTotalMultiplier(-2)));
    }

    // ------------------------------------------------------------------
    // 影步处决
    // ------------------------------------------------------------------

    private static void checkShadowStep() {
        check("影步射程 8 格", close(AssassinComboRules.SHADOW_STEP_RANGE, 8.0D),
                String.valueOf(AssassinComboRules.SHADOW_STEP_RANGE));
        check("影步无敌 0.6 秒 = 12t", AssassinComboRules.SHADOW_STEP_INVULN_TICKS == 12,
                String.valueOf(AssassinComboRules.SHADOW_STEP_INVULN_TICKS));
        check("影步易伤 30%", close(AssassinComboRules.SHADOW_STEP_VULN_BONUS, 0.30D),
                String.valueOf(AssassinComboRules.SHADOW_STEP_VULN_BONUS));
        check("影步易伤持续 10 秒 = 200t", AssassinComboRules.SHADOW_STEP_VULN_TICKS == 200,
                String.valueOf(AssassinComboRules.SHADOW_STEP_VULN_TICKS));
        check("影步冷却 45 秒 = 900t", AssassinComboRules.SHADOW_STEP_COOLDOWN_TICKS == 900,
                String.valueOf(AssassinComboRules.SHADOW_STEP_COOLDOWN_TICKS));

        check("0 点倍率 1.0×", close(AssassinComboRules.shadowStepDamageMultiplier(0), 1.0D),
                String.valueOf(AssassinComboRules.shadowStepDamageMultiplier(0)));
        check("1 点倍率 1.6×", close(AssassinComboRules.shadowStepDamageMultiplier(1), 1.6D),
                String.valueOf(AssassinComboRules.shadowStepDamageMultiplier(1)));
        check("3 点倍率 2.8×", close(AssassinComboRules.shadowStepDamageMultiplier(3), 2.8D),
                String.valueOf(AssassinComboRules.shadowStepDamageMultiplier(3)));
        check("5 点倍率 4.0×", close(AssassinComboRules.shadowStepDamageMultiplier(5), 4.0D),
                String.valueOf(AssassinComboRules.shadowStepDamageMultiplier(5)));
        check("超过 5 点仍按 4.0×", close(AssassinComboRules.shadowStepDamageMultiplier(9), 4.0D),
                String.valueOf(AssassinComboRules.shadowStepDamageMultiplier(9)));
        check("影步易伤倍率 1.30×", close(AssassinComboRules.shadowStepVulnerabilityMultiplier(), 1.30D),
                String.valueOf(AssassinComboRules.shadowStepVulnerabilityMultiplier()));
    }

    // ------------------------------------------------------------------
    // 通用树
    // ------------------------------------------------------------------

    private static void checkCommonTree() {
        check("敏锐感知背后 +15%", close(AssassinComboRules.KEEN_SENSES_BACK_BONUS, 0.15D),
                String.valueOf(AssassinComboRules.KEEN_SENSES_BACK_BONUS));
        check("敏锐感知窗口 +25%", close(AssassinComboRules.KEEN_SENSES_WINDOW_BONUS, 0.25D),
                String.valueOf(AssassinComboRules.KEEN_SENSES_WINDOW_BONUS));
        check("背后判定 → +15%", close(AssassinComboRules.keenSensesBonus(true), 0.15D),
                String.valueOf(AssassinComboRules.keenSensesBonus(true)));
        check("非背后 → +0%", close(AssassinComboRules.keenSensesBonus(false), 0.0D),
                String.valueOf(AssassinComboRules.keenSensesBonus(false)));

        check("影步·遁冷却 180 秒 = 3600t",
                AssassinComboRules.SHADOW_STEP_ESCAPE_COOLDOWN_TICKS == 3600,
                String.valueOf(AssassinComboRules.SHADOW_STEP_ESCAPE_COOLDOWN_TICKS));
        check("影步·遁后退 5 格", close(AssassinComboRules.SHADOW_STEP_ESCAPE_BACK_DIST, 5.0D),
                String.valueOf(AssassinComboRules.SHADOW_STEP_ESCAPE_BACK_DIST));
        check("影步·遁隐身/无敌 2 秒 = 40t",
                AssassinComboRules.SHADOW_STEP_ESCAPE_DURATION_TICKS == 40,
                String.valueOf(AssassinComboRules.SHADOW_STEP_ESCAPE_DURATION_TICKS));

        check("伺机而动 +20%", close(AssassinComboRules.OPPORTUNIST_BONUS, 0.20D),
                String.valueOf(AssassinComboRules.OPPORTUNIST_BONUS));
        check("伺机而动击杀加速 4 秒 = 80t",
                AssassinComboRules.OPPORTUNIST_SPEED_TICKS == 80,
                String.valueOf(AssassinComboRules.OPPORTUNIST_SPEED_TICKS));
        check("伺机而动满足条件 1.2×",
                close(AssassinComboRules.opportunistMultiplier(true), 1.2D),
                String.valueOf(AssassinComboRules.opportunistMultiplier(true)));
        check("伺机而动不满足条件 1.0×",
                close(AssassinComboRules.opportunistMultiplier(false), 1.0D),
                String.valueOf(AssassinComboRules.opportunistMultiplier(false)));

        check("影流回血 5%", close(AssassinComboRules.SHADOW_FLOW_HEAL_RATIO, 0.05D),
                String.valueOf(AssassinComboRules.SHADOW_FLOW_HEAL_RATIO));
    }

    // ------------------------------------------------------------------
    // 节点前置 / 互斥 / 规则层
    // ------------------------------------------------------------------

    private static void checkNodes() {
        // 规则层里的字符串 id 必须和 SkillNode 完全一致（手抄漂移的防线）
        check("规则层 shadow_master id 与节点一致",
                AssassinComboRules.NODE_SHADOW_MASTER.equals(SkillNode.SHADOW_MASTER.id()),
                AssassinComboRules.NODE_SHADOW_MASTER + " vs " + SkillNode.SHADOW_MASTER.id());
        check("规则层 tech_master id 与节点一致",
                AssassinComboRules.NODE_TECH_MASTER.equals(SkillNode.TECH_MASTER.id()),
                AssassinComboRules.NODE_TECH_MASTER);
        check("规则层 weakness_cleave id 与节点一致",
                AssassinComboRules.NODE_WEAKNESS_CLEAVE.equals(SkillNode.WEAKNESS_CLEAVE.id()),
                AssassinComboRules.NODE_WEAKNESS_CLEAVE);
        check("规则层 backwater_shadow_array id 与节点一致",
                AssassinComboRules.NODE_BACKWATER_SHADOW_ARRAY.equals(SkillNode.BACKWATER_SHADOW_ARRAY.id()),
                AssassinComboRules.NODE_BACKWATER_SHADOW_ARRAY);
        check("规则层 perfectionism id 与节点一致",
                AssassinComboRules.NODE_PERFECTIONISM.equals(SkillNode.PERFECTIONISM.id()),
                AssassinComboRules.NODE_PERFECTIONISM);
        check("规则层 shadow_dance id 与节点一致",
                AssassinComboRules.NODE_SHADOW_DANCE.equals(SkillNode.SHADOW_DANCE.id()),
                AssassinComboRules.NODE_SHADOW_DANCE);
        check("规则层 shadow_flow id 与节点一致",
                AssassinComboRules.NODE_SHADOW_FLOW.equals(SkillNode.SHADOW_FLOW.id()),
                AssassinComboRules.NODE_SHADOW_FLOW);
        check("规则层 shadow_step_execution id 与节点一致",
                AssassinComboRules.NODE_SHADOW_STEP_EXECUTION.equals(SkillNode.SHADOW_STEP_EXECUTION.id()),
                AssassinComboRules.NODE_SHADOW_STEP_EXECUTION);
        check("规则层 keen_senses id 与节点一致",
                AssassinComboRules.NODE_KEEN_SENSES.equals(SkillNode.KEEN_SENSES.id()),
                AssassinComboRules.NODE_KEEN_SENSES);
        check("规则层 shadow_step_escape id 与节点一致",
                AssassinComboRules.NODE_SHADOW_STEP_ESCAPE.equals(SkillNode.SHADOW_STEP_ESCAPE.id()),
                AssassinComboRules.NODE_SHADOW_STEP_ESCAPE);
        check("规则层 opportunist id 与节点一致",
                AssassinComboRules.NODE_OPPORTUNIST.equals(SkillNode.OPPORTUNIST.id()),
                AssassinComboRules.NODE_OPPORTUNIST);

        // 连击流主链
        check("影子大师是并列根（无前置、assassin_root 互斥组）",
                SkillNode.SHADOW_MASTER.requiredId() == null
                        && "assassin_root".equals(SkillNode.SHADOW_MASTER.exclusiveGroup()),
                String.valueOf(SkillNode.SHADOW_MASTER.exclusiveGroup()));
        check("技巧大师前置影子大师",
                "shadow_master".equals(SkillNode.TECH_MASTER.requiredId()),
                String.valueOf(SkillNode.TECH_MASTER.requiredId()));
        check("弱点割裂前置技巧大师",
                "tech_master".equals(SkillNode.WEAKNESS_CLEAVE.requiredId()),
                String.valueOf(SkillNode.WEAKNESS_CLEAVE.requiredId()));

        // A 线：背水影阵 → 完美主义 → 影舞
        check("背水影阵前置弱点割裂",
                "weakness_cleave".equals(SkillNode.BACKWATER_SHADOW_ARRAY.requiredId()),
                String.valueOf(SkillNode.BACKWATER_SHADOW_ARRAY.requiredId()));
        check("背水影阵属于 assassin_combo_branch",
                "assassin_combo_branch".equals(SkillNode.BACKWATER_SHADOW_ARRAY.exclusiveGroup()),
                String.valueOf(SkillNode.BACKWATER_SHADOW_ARRAY.exclusiveGroup()));
        check("完美主义前置背水影阵",
                "backwater_shadow_array".equals(SkillNode.PERFECTIONISM.requiredId()),
                String.valueOf(SkillNode.PERFECTIONISM.requiredId()));
        check("影舞前置完美主义",
                "perfectionism".equals(SkillNode.SHADOW_DANCE.requiredId()),
                String.valueOf(SkillNode.SHADOW_DANCE.requiredId()));

        // B 线：影流 → 影步处决
        check("影流前置弱点割裂",
                "weakness_cleave".equals(SkillNode.SHADOW_FLOW.requiredId()),
                String.valueOf(SkillNode.SHADOW_FLOW.requiredId()));
        check("影流与背水影阵同一互斥组",
                "assassin_combo_branch".equals(SkillNode.SHADOW_FLOW.exclusiveGroup()),
                String.valueOf(SkillNode.SHADOW_FLOW.exclusiveGroup()));
        check("影步处决前置影流",
                "shadow_flow".equals(SkillNode.SHADOW_STEP_EXECUTION.requiredId()),
                String.valueOf(SkillNode.SHADOW_STEP_EXECUTION.requiredId()));

        // 通用树：敏锐感知为并列根；两个分支互斥
        check("敏锐感知是并列根（无前置、无互斥组）",
                SkillNode.KEEN_SENSES.requiredId() == null
                        && SkillNode.KEEN_SENSES.exclusiveGroup() == null,
                String.valueOf(SkillNode.KEEN_SENSES.exclusiveGroup()));
        check("影步·遁前置敏锐感知",
                "keen_senses".equals(SkillNode.SHADOW_STEP_ESCAPE.requiredId()),
                String.valueOf(SkillNode.SHADOW_STEP_ESCAPE.requiredId()));
        check("伺机而动前置敏锐感知",
                "keen_senses".equals(SkillNode.OPPORTUNIST.requiredId()),
                String.valueOf(SkillNode.OPPORTUNIST.requiredId()));
        check("影步·遁与伺机而动同一互斥组",
                "assassin_common_branch".equals(SkillNode.SHADOW_STEP_ESCAPE.exclusiveGroup())
                        && "assassin_common_branch".equals(SkillNode.OPPORTUNIST.exclusiveGroup()),
                SkillNode.SHADOW_STEP_ESCAPE.exclusiveGroup() + " / "
                        + SkillNode.OPPORTUNIST.exclusiveGroup());
        check("11 个节点都属于刺客",
                SkillNode.SHADOW_MASTER.job() == BloodOath.ASSASSIN
                        && SkillNode.TECH_MASTER.job() == BloodOath.ASSASSIN
                        && SkillNode.WEAKNESS_CLEAVE.job() == BloodOath.ASSASSIN
                        && SkillNode.BACKWATER_SHADOW_ARRAY.job() == BloodOath.ASSASSIN
                        && SkillNode.PERFECTIONISM.job() == BloodOath.ASSASSIN
                        && SkillNode.SHADOW_DANCE.job() == BloodOath.ASSASSIN
                        && SkillNode.SHADOW_FLOW.job() == BloodOath.ASSASSIN
                        && SkillNode.SHADOW_STEP_EXECUTION.job() == BloodOath.ASSASSIN
                        && SkillNode.KEEN_SENSES.job() == BloodOath.ASSASSIN
                        && SkillNode.SHADOW_STEP_ESCAPE.job() == BloodOath.ASSASSIN
                        && SkillNode.OPPORTUNIST.job() == BloodOath.ASSASSIN,
                "存在非刺客节点");

        // 规则层联动：能不能学
        check("影子大师可学（并列根，空记录）",
                SkillTreeRules.canLearn(SkillNode.SHADOW_MASTER, BloodOath.ASSASSIN, Set.of(), 1).ok(),
                "应为可学");
        check("敏锐感知可学（通用树并列根）",
                SkillTreeRules.canLearn(SkillNode.KEEN_SENSES, BloodOath.ASSASSIN, Set.of(), 1).ok(),
                "应为可学");
        check("技巧大师缺前置 → MISSING_PREREQUISITE",
                SkillTreeRules.canLearn(SkillNode.TECH_MASTER, BloodOath.ASSASSIN, Set.of(), 1)
                        .failure() == SkillTreeRules.Failure.MISSING_PREREQUISITE,
                "实际 " + SkillTreeRules.canLearn(SkillNode.TECH_MASTER, BloodOath.ASSASSIN, Set.of(), 1));
        check("技巧大师有前置后可学",
                SkillTreeRules.canLearn(SkillNode.TECH_MASTER, BloodOath.ASSASSIN,
                        Set.of("shadow_master"), 1).ok(),
                "应为可学");
        check("已学影流时不能再学背水影阵 → EXCLUSIVE_CONFLICT",
                SkillTreeRules.canLearn(SkillNode.BACKWATER_SHADOW_ARRAY, BloodOath.ASSASSIN,
                        Set.of("weakness_cleave", "shadow_flow"), 1)
                        .failure() == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT,
                "实际 " + SkillTreeRules.canLearn(SkillNode.BACKWATER_SHADOW_ARRAY, BloodOath.ASSASSIN,
                        Set.of("weakness_cleave", "shadow_flow"), 1));
        check("影舞缺完美主义前置 → MISSING_PREREQUISITE",
                SkillTreeRules.canLearn(SkillNode.SHADOW_DANCE, BloodOath.ASSASSIN,
                        Set.of("backwater_shadow_array"), 1)
                        .failure() == SkillTreeRules.Failure.MISSING_PREREQUISITE,
                "实际 " + SkillTreeRules.canLearn(SkillNode.SHADOW_DANCE, BloodOath.ASSASSIN,
                        Set.of("backwater_shadow_array"), 1));
        check("影步·遁有敏锐感知后可学",
                SkillTreeRules.canLearn(SkillNode.SHADOW_STEP_ESCAPE, BloodOath.ASSASSIN,
                        Set.of("keen_senses"), 1).ok(),
                "应为可学");
        check("已学影步·遁时不能再学伺机而动 → EXCLUSIVE_CONFLICT",
                SkillTreeRules.canLearn(SkillNode.OPPORTUNIST, BloodOath.ASSASSIN,
                        Set.of("keen_senses", "shadow_step_escape"), 1)
                        .failure() == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT,
                "实际 " + SkillTreeRules.canLearn(SkillNode.OPPORTUNIST, BloodOath.ASSASSIN,
                        Set.of("keen_senses", "shadow_step_escape"), 1));
    }

    // ------------------------------------------------------------------
    // 断言辅助
    // ------------------------------------------------------------------

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) <= EPSILON;
    }

    private static void check(String name, boolean condition, String detail) {
        total++;
        if (!condition) {
            failures++;
            System.out.println("  [FAIL] " + name + " —— " + detail);
        }
    }
}
