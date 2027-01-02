package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 剑士 P2-1 的断言套餐：<b>零 Minecraft 依赖</b>，由 {@code selfCheck} 直接跑 main。
 *
 * <h2>为什么不并进 {@code SchoolChecks}</h2>
 * 那边管「旧的两枚节点（盾卫 / 盾反）」，这边管「P2-1 的两条流派 + 通用树」。
 * 本任务卡只允许改四个文件，所以入口先独立成 {@link #run()}，由总自检统一挂载。
 *
 * <h2>每条断言对应什么事故</h2>
 * <ul>
 *   <li><b>护甲效率 130% / 80%</b>：写成「+1.30」会让任意护甲爆表（无敌），
 *       写成「0.30」会让盾卫倒扣护甲——两个方向都有人犯过；</li>
 *   <li><b>剑势上限 5 / 6</b>：断钢决斗的白嫖层数如果永远按 6 算，
 *       没学它的人也能吃满 6 层攻击力；</li>
 *   <li><b>衰减 8s / 12s</b>：写反 → 剑心通明反而让剑势掉得更快；</li>
 *   <li><b>荆棘盾击公式</b>：攻击力 × 0.8 + 护甲 × 0.4 是「坦也要能打」的核心，
 *       系数写反 → 盾卫的伤害随护甲暴涨；</li>
 *   <li><b>分担痛楚 40%</b>：多一格小数点就是「队友不掉血、剑士掉 4 倍」；</li>
 *   <li><b>互斥与前置</b>：互斥组名写错 → 玩家能同时点盾卫和剑势，两套护甲效率叠加。</li>
 * </ul>
 *
 * <h2>为什么这里不测 SwordsmanHandler</h2>
 * 那个类引用 {@code ServerPlayer} / {@code Attributes} 等 MC 类，加载即失败。
 * 它的逻辑靠「数值全部下沉到 {@link SwordsmanEffects}」来保证可测——这也是本工程
 * 一贯的口径（愤怒/刺客/游侠都是同一个套路）。
 */
public final class SwordsmanP2Checks {

    private static final double EPS = 1.0E-6D;

    private static int total;
    private static int failures;

    private SwordsmanP2Checks() {
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        total = 0;
        failures = 0;

        System.out.println("=== 异世界生活 · 剑士 P2-1 · 盾卫流 / 剑势流 / 通用树 自检 ===");

        checkFeedbackAndTiming();
        checkSchools();
        checkArmorEfficiency();
        checkShieldGuardTree();
        checkSharePain();
        checkThornShieldBash();
        checkBulwarkVow();
        checkImmovableFortress();
        checkBladeIntent();
        checkPreciseParry();
        checkSteelBreakerDuel();
        checkStanceBreakerThrust();
        checkPressAdvantage();
        checkBladeAftershock();
        checkCommonTree();
        checkNodeRules();
        checkLegacyCompatibility();

        System.out.println("----------------------------------------");
        if (failures == 0) {
            System.out.println("SWORDSMANP2CHECK OK: " + total + " 条断言全部通过");
            return 0;
        }
        System.out.println(String.format(Locale.ROOT,
                "SWORDSMANP2CHECK FAILED: %d / %d 条断言失败", failures, total));
        return failures;
    }

    // ==================================================================
    // 流派判定与归一口径
    // ==================================================================

    private static void checkFeedbackAndTiming() {
        check("冷却倍率四舍五入", SwordsmanEffects.cooldownTicks(101, 0.5D) == 51L, "101 × 0.5");
        check("冷却至少一刻", SwordsmanEffects.cooldownTicks(100, 0D) == 1L, "0 倍");
        check("延长冷却", SwordsmanEffects.cooldownTicks(100, 1.5D) == 150L, "1.5 倍");
        long limit = 4L * SwordsmanEffects.THRUST_PARRY_RECENT_TICKS;
        check("保留边界出手记录", !SwordsmanEffects.attackRecordExpired(10, 10 + limit), "4 倍窗口");
        check("清除过期出手记录", SwordsmanEffects.attackRecordExpired(10, 11 + limit), "超过 4 倍窗口");
        for (String lang : new String[]{"zh_cn", "en_us"}) {
            String path = "/assets/isekai_life/lang/" + lang + ".json";
            try (var stream = SwordsmanP2Checks.class.getResourceAsStream(path)) {
                if (stream == null) {
                    check("语言文件", false, path);
                    continue;
                }
                var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(
                        stream, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                for (String suffix : new String[]{"blade_aftershock_no_stacks", "bulwark_vow_started",
                        "immovable_fortress_started", "stance_breaker_ready", "blade_aftershock_started"}) {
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

    private static void checkSchools() {
        Set<String> none = learned();
        Set<String> shield = learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id());
        Set<String> blade = learned(SkillNode.SWORDSMAN_BLADE_INTENT.id());

        check("没学根节点 → School.NONE",
                SwordsmanEffects.school(none) == SwordsmanEffects.School.NONE,
                String.valueOf(SwordsmanEffects.school(none)));
        check("学了盾卫流派 → School.SHIELD_GUARD",
                SwordsmanEffects.school(shield) == SwordsmanEffects.School.SHIELD_GUARD,
                String.valueOf(SwordsmanEffects.school(shield)));
        check("学了剑意 → School.BLADE_INTENT",
                SwordsmanEffects.school(blade) == SwordsmanEffects.School.BLADE_INTENT,
                String.valueOf(SwordsmanEffects.school(blade)));
        check("盾卫流派与剑意同属互斥组 swordsman_root",
                SkillNode.SWORDSMAN_SHIELD_GUARD.exclusiveGroup() != null
                        && SkillNode.SWORDSMAN_SHIELD_GUARD.exclusiveGroup()
                        .equals(SkillNode.SWORDSMAN_BLADE_INTENT.exclusiveGroup()),
                String.valueOf(SkillNode.SWORDSMAN_SHIELD_GUARD.exclusiveGroup()));
        check("脏存档两个根都学过 → 归一成先学的盾卫",
                SwordsmanEffects.school(learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id(),
                        SkillNode.SWORDSMAN_BLADE_INTENT.id())) == SwordsmanEffects.School.SHIELD_GUARD,
                String.valueOf(SwordsmanEffects.school(learned(
                        SkillNode.SWORDSMAN_SHIELD_GUARD.id(), SkillNode.SWORDSMAN_BLADE_INTENT.id()))));
        check("isShieldSchool / isBladeSchool 互斥",
                SwordsmanEffects.isShieldSchool(shield) && !SwordsmanEffects.isBladeSchool(shield)
                        && SwordsmanEffects.isBladeSchool(blade) && !SwordsmanEffects.isShieldSchool(blade),
                "流派判定交叉");
        check("剑士树共 3 个根（盾卫 / 剑意 / 招架精通）",
                SkillTreeRules.rootsOf(BloodOath.SWORDSMAN).size() == 3,
                String.valueOf(SkillTreeRules.rootsOf(BloodOath.SWORDSMAN).size()));
        check("剑士树根节点配置合法（≤3 根、通用根 ≤1）",
                SkillTreeRules.hasValidRoots(BloodOath.SWORDSMAN), "根配置违规");
    }

    private static void checkArmorEfficiency() {
        check("盾卫护甲效率常量 = 1.30", close(SwordsmanEffects.SHIELD_GUARD_ARMOR_EFFICIENCY, 1.30D),
                String.valueOf(SwordsmanEffects.SHIELD_GUARD_ARMOR_EFFICIENCY));
        check("剑势护甲效率常量 = 0.80", close(SwordsmanEffects.BLADE_INTENT_ARMOR_EFFICIENCY, 0.80D),
                String.valueOf(SwordsmanEffects.BLADE_INTENT_ARMOR_EFFICIENCY));
        check("无流派：护甲效率 1.0",
                close(SwordsmanEffects.armorEfficiency(learned()), 1.0D),
                String.valueOf(SwordsmanEffects.armorEfficiency(learned())));
        check("盾卫流：护甲效率 130%",
                close(SwordsmanEffects.armorEfficiency(
                        learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id())), 1.30D),
                String.valueOf(SwordsmanEffects.armorEfficiency(
                        learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id()))));
        check("剑势流：护甲效率 80%",
                close(SwordsmanEffects.armorEfficiency(
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id())), 0.80D),
                String.valueOf(SwordsmanEffects.armorEfficiency(
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id()))));
        check("盾卫修饰器增量 = +0.30（MULTIPLY_TOTAL）",
                close(SwordsmanEffects.armorEfficiencyModifier(
                        learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id())), 0.30D),
                String.valueOf(SwordsmanEffects.armorEfficiencyModifier(
                        learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id()))));
        check("剑势修饰器增量 = −0.20（MULTIPLY_TOTAL）",
                close(SwordsmanEffects.armorEfficiencyModifier(
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id())), -0.20D),
                String.valueOf(SwordsmanEffects.armorEfficiencyModifier(
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id()))));
        check("脏存档两个根都学过时护甲效率仍是 130%（不会叠加）",
                close(SwordsmanEffects.armorEfficiency(learned(
                        SkillNode.SWORDSMAN_SHIELD_GUARD.id(),
                        SkillNode.SWORDSMAN_BLADE_INTENT.id())), 1.30D),
                String.valueOf(SwordsmanEffects.armorEfficiency(learned(
                        SkillNode.SWORDSMAN_SHIELD_GUARD.id(),
                        SkillNode.SWORDSMAN_BLADE_INTENT.id()))));
    }

    // ==================================================================
    // 盾卫流
    // ==================================================================

    private static void checkShieldGuardTree() {
        check("盾势上限 5 层", SwordsmanEffects.SHIELD_STANCE_MAX_STACKS == 5,
                String.valueOf(SwordsmanEffects.SHIELD_STANCE_MAX_STACKS));
        check("盾势持续 300 tick（15 秒）",
                SwordsmanEffects.SHIELD_STANCE_DURATION_TICKS == 300,
                String.valueOf(SwordsmanEffects.SHIELD_STANCE_DURATION_TICKS));
        check("举盾叠层间隔 40 tick（2 秒）",
                SwordsmanEffects.SHIELD_STANCE_GUARD_INTERVAL_TICKS == 40,
                String.valueOf(SwordsmanEffects.SHIELD_STANCE_GUARD_INTERVAL_TICKS));
        check("盾势叠层：4 + 1 = 5", SwordsmanEffects.shieldStacksAfterGain(4, 1) == 5,
                String.valueOf(SwordsmanEffects.shieldStacksAfterGain(4, 1)));
        check("盾势叠层封顶：5 + 3 = 5", SwordsmanEffects.shieldStacksAfterGain(5, 3) == 5,
                String.valueOf(SwordsmanEffects.shieldStacksAfterGain(5, 3)));
        check("盾势叠层不会为负：-2 + 1 = 1", SwordsmanEffects.shieldStacksAfterGain(-2, 1) == 1,
                String.valueOf(SwordsmanEffects.shieldStacksAfterGain(-2, 1)));

        check("基础反击窗口 10 tick（0.5 秒）",
                SwordsmanEffects.counterWindowTicks(learned()) == 10,
                String.valueOf(SwordsmanEffects.counterWindowTicks(learned())));
        check("重盾蓄能窗口 14 tick（0.7 秒）",
                SwordsmanEffects.counterWindowTicks(
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id())) == 14,
                String.valueOf(SwordsmanEffects.counterWindowTicks(
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id()))));
        check("重盾蓄能窗口边界：第 14 tick 仍算命中",
                SwordsmanEffects.withinCounterWindow(
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id()), 100L, 114L), "边界被排除");
        check("重盾蓄能窗口边界：第 15 tick 作废",
                !SwordsmanEffects.withinCounterWindow(
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id()), 100L, 115L), "窗口放宽了");
        check("基础窗口 + 重盾节点：14 tick 才作废（不会被 10t 提前截断）",
                SwordsmanEffects.withinCounterWindow(
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id()), 100L, 112L), "被基础窗口截断了");
        check("负延迟（按下早于受伤）不算",
                !SwordsmanEffects.withinCounterWindow(
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id()), 100L, 99L), "负延迟被接受");

        check("重盾蓄能：魔法 / 弹射物伤害减免 20%",
                close(SwordsmanEffects.HEAVY_SHIELD_MAGIC_RANGED_DR, 0.20D),
                String.valueOf(SwordsmanEffects.HEAVY_SHIELD_MAGIC_RANGED_DR));

        check("盾势 0 层时荆棘倍率 1.0（没学荆棘盾击）",
                close(SwordsmanEffects.counterDamageMultiplier(learned(), 5), 1.0D),
                String.valueOf(SwordsmanEffects.counterDamageMultiplier(learned(), 5)));
        check("学了荆棘盾击：0 层仍 1.0",
                close(SwordsmanEffects.counterDamageMultiplier(
                        learned(SkillNode.THORN_SHIELD_BASH.id()), 0), 1.0D),
                String.valueOf(SwordsmanEffects.counterDamageMultiplier(
                        learned(SkillNode.THORN_SHIELD_BASH.id()), 0)));
        check("学了荆棘盾击：5 层 → 1 + 5 × 0.25 = 2.25",
                close(SwordsmanEffects.counterDamageMultiplier(
                        learned(SkillNode.THORN_SHIELD_BASH.id()), 5), 2.25D),
                String.valueOf(SwordsmanEffects.counterDamageMultiplier(
                        learned(SkillNode.THORN_SHIELD_BASH.id()), 5)));
        check("荆棘倍率的层数钳到 5（9 层也只算 5）",
                close(SwordsmanEffects.counterDamageMultiplier(
                        learned(SkillNode.THORN_SHIELD_BASH.id()), 9), 2.25D),
                String.valueOf(SwordsmanEffects.counterDamageMultiplier(
                        learned(SkillNode.THORN_SHIELD_BASH.id()), 9)));
    }

    private static void checkSharePain() {
        check("分担痛楚半径 8 格", close(SwordsmanEffects.SHARE_PAIN_RADIUS, 8.0D),
                String.valueOf(SwordsmanEffects.SHARE_PAIN_RADIUS));
        check("分担痛楚比例 0.40", close(SwordsmanEffects.SHARE_PAIN_RATIO, 0.40D),
                String.valueOf(SwordsmanEffects.SHARE_PAIN_RATIO));
        check("分担伤害：10 点 → 剑士承接 4 点",
                close(SwordsmanEffects.sharePainDamage(10.0D), 4.0D),
                String.valueOf(SwordsmanEffects.sharePainDamage(10.0D)));
        check("分担伤害：负数按 0 处理",
                close(SwordsmanEffects.sharePainDamage(-10.0D), 0.0D),
                String.valueOf(SwordsmanEffects.sharePainDamage(-10.0D)));
        check("盾誓节点可被识别", SwordsmanEffects.hasSharePain(
                learned(SkillNode.SHARE_PAIN.id())), "没认出来");
    }

    private static void checkThornShieldBash() {
        check("荆棘盾击半径 4 格", close(SwordsmanEffects.THORN_BASH_RADIUS, 4.0D),
                String.valueOf(SwordsmanEffects.THORN_BASH_RADIUS));
        check("荆棘盾击攻击系数 0.8", close(SwordsmanEffects.THORN_BASH_ATK_RATIO, 0.80D),
                String.valueOf(SwordsmanEffects.THORN_BASH_ATK_RATIO));
        check("荆棘盾击护甲系数 0.4", close(SwordsmanEffects.THORN_BASH_ARMOR_RATIO, 0.40D),
                String.valueOf(SwordsmanEffects.THORN_BASH_ARMOR_RATIO));
        check("荆棘盾击防刷间隔 10 tick（0.5 秒）",
                SwordsmanEffects.THORN_BASH_INTERVAL_TICKS == 10,
                String.valueOf(SwordsmanEffects.THORN_BASH_INTERVAL_TICKS));
        check("每层盾势 +25% 盾反", close(SwordsmanEffects.THORN_COUNTER_PER_STACK_BONUS, 0.25D),
                String.valueOf(SwordsmanEffects.THORN_COUNTER_PER_STACK_BONUS));
        check("荆棘盾击公式：攻击 10 / 护甲 20 → 8 + 8 = 16",
                close(SwordsmanEffects.thornBashDamage(10.0D, 20.0D), 16.0D),
                String.valueOf(SwordsmanEffects.thornBashDamage(10.0D, 20.0D)));
        check("荆棘盾击公式：攻击 7.5 / 护甲 0 → 6.0",
                close(SwordsmanEffects.thornBashDamage(7.5D, 0.0D), 6.0D),
                String.valueOf(SwordsmanEffects.thornBashDamage(7.5D, 0.0D)));
        check("荆棘盾击公式：攻击 0 / 护甲 20 → 8.0（纯护甲项也生效）",
                close(SwordsmanEffects.thornBashDamage(0.0D, 20.0D), 8.0D),
                String.valueOf(SwordsmanEffects.thornBashDamage(0.0D, 20.0D)));
        check("荆棘盾击公式：负值不产生负伤害",
                close(SwordsmanEffects.thornBashDamage(-10.0D, -10.0D), 0.0D),
                String.valueOf(SwordsmanEffects.thornBashDamage(-10.0D, -10.0D)));
        check("荆棘盾击节点可被识别", SwordsmanEffects.hasThornShieldBash(
                learned(SkillNode.THORN_SHIELD_BASH.id())), "没认出来");
    }

    private static void checkBulwarkVow() {
        check("壁垒誓约持续 120 tick（6 秒）",
                SwordsmanEffects.BULWARK_VOW_DURATION_TICKS == 120,
                String.valueOf(SwordsmanEffects.BULWARK_VOW_DURATION_TICKS));
        check("壁垒誓约半径 8 格", close(SwordsmanEffects.BULWARK_VOW_RADIUS, 8.0D),
                String.valueOf(SwordsmanEffects.BULWARK_VOW_RADIUS));
        check("壁垒誓约友军减伤 30%", close(SwordsmanEffects.BULWARK_VOW_DR, 0.30D),
                String.valueOf(SwordsmanEffects.BULWARK_VOW_DR));
        check("壁垒誓约每层盾势 4 点吸收盾",
                close(SwordsmanEffects.BULWARK_VOW_SHIELD_PER_STACK, 4.0D),
                String.valueOf(SwordsmanEffects.BULWARK_VOW_SHIELD_PER_STACK));
        check("壁垒誓约扇形半径 3 格", close(SwordsmanEffects.BULWARK_VOW_FAN_RADIUS, 3.0D),
                String.valueOf(SwordsmanEffects.BULWARK_VOW_FAN_RADIUS));
        check("壁垒誓约冷却 900 tick（45 秒）",
                SwordsmanEffects.BULWARK_VOW_COOLDOWN_TICKS == 900,
                String.valueOf(SwordsmanEffects.BULWARK_VOW_COOLDOWN_TICKS));
        check("吸收盾：3 层 → 12 点", close(SwordsmanEffects.bulwarkShieldPerStack(3), 12.0D),
                String.valueOf(SwordsmanEffects.bulwarkShieldPerStack(3)));
        check("吸收盾：0 层 → 0 点", close(SwordsmanEffects.bulwarkShieldPerStack(0), 0.0D),
                String.valueOf(SwordsmanEffects.bulwarkShieldPerStack(0)));
        check("吸收盾：9 层钳到 5 层 → 20 点",
                close(SwordsmanEffects.bulwarkShieldPerStack(9), 20.0D),
                String.valueOf(SwordsmanEffects.bulwarkShieldPerStack(9)));
        check("光环减伤：光环内 10 点 → 7 点",
                close(SwordsmanEffects.afterBulwarkReduction(true, 10.0D), 7.0D),
                String.valueOf(SwordsmanEffects.afterBulwarkReduction(true, 10.0D)));
        check("光环减伤：光环外不减免",
                close(SwordsmanEffects.afterBulwarkReduction(false, 10.0D), 10.0D),
                String.valueOf(SwordsmanEffects.afterBulwarkReduction(false, 10.0D)));
        check("壁垒誓约节点可被识别", SwordsmanEffects.hasBulwarkVow(
                learned(SkillNode.BULWARK_VOW.id())), "没认出来");
    }

    private static void checkImmovableFortress() {
        check("不动要塞持续 160 tick（8 秒）",
                SwordsmanEffects.FORTRESS_DURATION_TICKS == 160,
                String.valueOf(SwordsmanEffects.FORTRESS_DURATION_TICKS));
        check("不动要塞护甲 +50%", close(SwordsmanEffects.FORTRESS_ARMOR_BONUS, 0.50D),
                String.valueOf(SwordsmanEffects.FORTRESS_ARMOR_BONUS));
        check("不动要塞破甲 50%", close(SwordsmanEffects.FORTRESS_ARMOR_IGNORE, 0.50D),
                String.valueOf(SwordsmanEffects.FORTRESS_ARMOR_IGNORE));
        check("不动要塞眩晕 30 tick（1.5 秒）",
                SwordsmanEffects.FORTRESS_STUN_TICKS == 30,
                String.valueOf(SwordsmanEffects.FORTRESS_STUN_TICKS));
        check("不动要塞冷却 800 tick（40 秒）",
                SwordsmanEffects.FORTRESS_COOLDOWN_TICKS == 800,
                String.valueOf(SwordsmanEffects.FORTRESS_COOLDOWN_TICKS));
        check("破甲额外伤害：盾反 100 / 护甲 20 → 100 × 20 × 0.04 × 0.5 = 40",
                close(SwordsmanEffects.fortressArmorPierce(100.0D, 20.0D), 40.0D),
                String.valueOf(SwordsmanEffects.fortressArmorPierce(100.0D, 20.0D)));
        check("破甲额外伤害：0 护甲 → 0",
                close(SwordsmanEffects.fortressArmorPierce(100.0D, 0.0D), 0.0D),
                String.valueOf(SwordsmanEffects.fortressArmorPierce(100.0D, 0.0D)));
        check("不动要塞节点可被识别", SwordsmanEffects.hasImmovableFortress(
                learned(SkillNode.IMMOVABLE_FORTRESS.id())), "没认出来");
    }

    // ==================================================================
    // 剑势 / 决斗流
    // ==================================================================

    private static void checkBladeIntent() {
        check("剑势基础上限 5", SwordsmanEffects.BLADE_INTENT_BASE_MAX == 5,
                String.valueOf(SwordsmanEffects.BLADE_INTENT_BASE_MAX));
        check("断钢决斗上限 6", SwordsmanEffects.BLADE_INTENT_DUEL_MAX == 6,
                String.valueOf(SwordsmanEffects.BLADE_INTENT_DUEL_MAX));
        check("每层 +4% 攻击力", close(SwordsmanEffects.BLADE_INTENT_ATK_PER_STACK, 0.04D),
                String.valueOf(SwordsmanEffects.BLADE_INTENT_ATK_PER_STACK));
        check("每层 +3% 移速", close(SwordsmanEffects.BLADE_INTENT_SPD_PER_STACK, 0.03D),
                String.valueOf(SwordsmanEffects.BLADE_INTENT_SPD_PER_STACK));
        check("基础衰减 160 tick（8 秒）",
                SwordsmanEffects.BLADE_INTENT_BASE_DECAY_TICKS == 160,
                String.valueOf(SwordsmanEffects.BLADE_INTENT_BASE_DECAY_TICKS));
        check("剑心通明衰减 240 tick（12 秒）",
                SwordsmanEffects.BLADE_INTENT_CLARITY_DECAY_TICKS == 240,
                String.valueOf(SwordsmanEffects.BLADE_INTENT_CLARITY_DECAY_TICKS));

        check("没学断钢决斗：上限 5",
                SwordsmanEffects.bladeIntentMaxStacks(learned()) == 5,
                String.valueOf(SwordsmanEffects.bladeIntentMaxStacks(learned())));
        check("学了断钢决斗：上限 6",
                SwordsmanEffects.bladeIntentMaxStacks(
                        learned(SkillNode.STEEL_BREAKER_DUEL.id())) == 6,
                String.valueOf(SwordsmanEffects.bladeIntentMaxStacks(
                        learned(SkillNode.STEEL_BREAKER_DUEL.id()))));
        check("没学剑心通明：衰减 160t",
                SwordsmanEffects.bladeIntentDecayTicks(learned()) == 160,
                String.valueOf(SwordsmanEffects.bladeIntentDecayTicks(learned())));
        check("学了剑心通明：衰减 240t",
                SwordsmanEffects.bladeIntentDecayTicks(
                        learned(SkillNode.SWORD_HEART_CLARITY.id())) == 240,
                String.valueOf(SwordsmanEffects.bladeIntentDecayTicks(
                        learned(SkillNode.SWORD_HEART_CLARITY.id()))));
        check("3 层剑势：攻击 +12%", close(SwordsmanEffects.bladeIntentAttackBonus(3), 0.12D),
                String.valueOf(SwordsmanEffects.bladeIntentAttackBonus(3)));
        check("3 层剑势：移速 +9%", close(SwordsmanEffects.bladeIntentSpeedBonus(3), 0.09D),
                String.valueOf(SwordsmanEffects.bladeIntentSpeedBonus(3)));
        check("攻击加成钳到 6 层：9 层 → +24%",
                close(SwordsmanEffects.bladeIntentAttackBonus(9), 0.24D),
                String.valueOf(SwordsmanEffects.bladeIntentAttackBonus(9)));
        check("移速加成钳到 6 层：9 层 → +18%",
                close(SwordsmanEffects.bladeIntentSpeedBonus(9), 0.18D),
                String.valueOf(SwordsmanEffects.bladeIntentSpeedBonus(9)));
        check("负层数按 0 处理", close(SwordsmanEffects.bladeIntentAttackBonus(-3), 0.0D),
                String.valueOf(SwordsmanEffects.bladeIntentAttackBonus(-3)));
        check("叠层封顶（基础 5）：4 + 3 = 5",
                SwordsmanEffects.bladeStacksAfterGain(learned(), 4, 3) == 5,
                String.valueOf(SwordsmanEffects.bladeStacksAfterGain(learned(), 4, 3)));
        check("叠层封顶（断钢 6）：4 + 3 = 6",
                SwordsmanEffects.bladeStacksAfterGain(
                        learned(SkillNode.STEEL_BREAKER_DUEL.id()), 4, 3) == 6,
                String.valueOf(SwordsmanEffects.bladeStacksAfterGain(
                        learned(SkillNode.STEEL_BREAKER_DUEL.id()), 4, 3)));
    }

    private static void checkPreciseParry() {
        check("精准拆招窗口 60 tick（3 秒）",
                SwordsmanEffects.PRECISE_PARRY_WINDOW_TICKS == 60,
                String.valueOf(SwordsmanEffects.PRECISE_PARRY_WINDOW_TICKS));
        check("精准拆招无视 40% 护甲",
                close(SwordsmanEffects.PRECISE_PARRY_ARMOR_IGNORE, 0.40D),
                String.valueOf(SwordsmanEffects.PRECISE_PARRY_ARMOR_IGNORE));
        check("精准拆招暴击 ×1.5",
                close(SwordsmanEffects.PRECISE_PARRY_CRIT_MULT, 1.50D),
                String.valueOf(SwordsmanEffects.PRECISE_PARRY_CRIT_MULT));
        check("暴击伤害：10 → 15",
                close(SwordsmanEffects.preciseParryCritDamage(10.0D), 15.0D),
                String.valueOf(SwordsmanEffects.preciseParryCritDamage(10.0D)));
        check("穿透补伤：10 × 20 护甲 × 0.04 × 0.4 = 3.2",
                close(SwordsmanEffects.preciseParryArmorPierce(10.0D, 20.0D), 3.2D),
                String.valueOf(SwordsmanEffects.preciseParryArmorPierce(10.0D, 20.0D)));
        check("穿透补伤：0 护甲 → 0",
                close(SwordsmanEffects.preciseParryArmorPierce(10.0D, 0.0D), 0.0D),
                String.valueOf(SwordsmanEffects.preciseParryArmorPierce(10.0D, 0.0D)));
        check("精准招架节点可被识别", SwordsmanEffects.hasPreciseParry(
                learned(SkillNode.PRECISE_PARRY.id())), "没认出来");
    }

    private static void checkSteelBreakerDuel() {
        check("断钢决斗同目标 +20%", close(SwordsmanEffects.DUEL_TARGET_BONUS, 0.20D),
                String.valueOf(SwordsmanEffects.DUEL_TARGET_BONUS));
        check("同一目标：10 → 12",
                close(SwordsmanEffects.duelTargetDamage(10.0D, true), 12.0D),
                String.valueOf(SwordsmanEffects.duelTargetDamage(10.0D, true)));
        check("换了目标：不加成",
                close(SwordsmanEffects.duelTargetDamage(10.0D, false), 10.0D),
                String.valueOf(SwordsmanEffects.duelTargetDamage(10.0D, false)));
        check("断钢决斗节点可被识别", SwordsmanEffects.hasSteelBreakerDuel(
                learned(SkillNode.STEEL_BREAKER_DUEL.id())), "没认出来");
    }

    private static void checkStanceBreakerThrust() {
        check("破势突刺窗口 80 tick（4 秒）",
                SwordsmanEffects.THRUST_WINDOW_TICKS == 80,
                String.valueOf(SwordsmanEffects.THRUST_WINDOW_TICKS));
        check("破势突刺 +50% 伤害", close(SwordsmanEffects.THRUST_DMG_BONUS, 0.50D),
                String.valueOf(SwordsmanEffects.THRUST_DMG_BONUS));
        check("破势突刺冷却 600 tick（30 秒）",
                SwordsmanEffects.THRUST_COOLDOWN_TICKS == 600,
                String.valueOf(SwordsmanEffects.THRUST_COOLDOWN_TICKS));
        check("强化伤害：10 → 15",
                close(SwordsmanEffects.thrustDamage(10.0D), 15.0D),
                String.valueOf(SwordsmanEffects.thrustDamage(10.0D)));
        check("强化伤害：负数按 0",
                close(SwordsmanEffects.thrustDamage(-10.0D), 0.0D),
                String.valueOf(SwordsmanEffects.thrustDamage(-10.0D)));
        check("碎盾冷却 100 tick",
                SwordsmanEffects.THRUST_SHIELD_BREAK_TICKS == 100,
                String.valueOf(SwordsmanEffects.THRUST_SHIELD_BREAK_TICKS));
        check("破势突刺节点可被识别", SwordsmanEffects.hasStanceBreakerThrust(
                learned(SkillNode.STANCE_BREAKER_THRUST.id())), "没认出来");
    }

    private static void checkPressAdvantage() {
        check("压迫优势回血 5%", close(SwordsmanEffects.PRESS_ADVANTAGE_HEAL_RATIO, 0.05D),
                String.valueOf(SwordsmanEffects.PRESS_ADVANTAGE_HEAL_RATIO));
        check("压迫优势满层攻速 +20%", close(SwordsmanEffects.PRESS_ADVANTAGE_FULL_ASPD, 0.20D),
                String.valueOf(SwordsmanEffects.PRESS_ADVANTAGE_FULL_ASPD));
        check("满层回血：20 血 → 1.0",
                close(SwordsmanEffects.pressAdvantageHeal(20.0D), 1.0D),
                String.valueOf(SwordsmanEffects.pressAdvantageHeal(20.0D)));
        check("压迫优势节点可被识别", SwordsmanEffects.hasPressAdvantage(
                learned(SkillNode.PRESS_ADVANTAGE.id())), "没认出来");
    }

    private static void checkBladeAftershock() {
        check("剑意余波持续 160 tick（8 秒）",
                SwordsmanEffects.AFTERSHOCK_DURATION_TICKS == 160,
                String.valueOf(SwordsmanEffects.AFTERSHOCK_DURATION_TICKS));
        check("剑意余波攻击力系数 30%", close(SwordsmanEffects.AFTERSHOCK_ATK_RATIO, 0.30D),
                String.valueOf(SwordsmanEffects.AFTERSHOCK_ATK_RATIO));
        check("剑意余波冷却 800 tick（40 秒）",
                SwordsmanEffects.AFTERSHOCK_COOLDOWN_TICKS == 800,
                String.valueOf(SwordsmanEffects.AFTERSHOCK_COOLDOWN_TICKS));
        check("余波斩击：攻击 10 → 3.0",
                close(SwordsmanEffects.aftershockBonusDamage(10.0D), 3.0D),
                String.valueOf(SwordsmanEffects.aftershockBonusDamage(10.0D)));
        check("余波斩击：负数按 0",
                close(SwordsmanEffects.aftershockBonusDamage(-10.0D), 0.0D),
                String.valueOf(SwordsmanEffects.aftershockBonusDamage(-10.0D)));
        check("剑意余波节点可被识别", SwordsmanEffects.hasBladeAftershock(
                learned(SkillNode.BLADE_AFTERSHOCK.id())), "没认出来");
    }

    // ==================================================================
    // 通用树
    // ==================================================================

    private static void checkCommonTree() {
        check("招架精通剑类 +10%", close(SwordsmanEffects.PARRY_MASTERY_SWORD_BONUS, 0.10D),
                String.valueOf(SwordsmanEffects.PARRY_MASTERY_SWORD_BONUS));
        check("招架精通：10 → 11（主手刃类）",
                close(SwordsmanEffects.parryMasteryDamage(true, 10.0D), 11.0D),
                String.valueOf(SwordsmanEffects.parryMasteryDamage(true, 10.0D)));
        check("招架精通：非刃类不加成",
                close(SwordsmanEffects.parryMasteryDamage(false, 10.0D), 10.0D),
                String.valueOf(SwordsmanEffects.parryMasteryDamage(false, 10.0D)));
        check("稳固架势击退抗性 +30%", close(SwordsmanEffects.STEADFAST_KB_RESIST, 0.30D),
                String.valueOf(SwordsmanEffects.STEADFAST_KB_RESIST));
        check("稳固架势减伤 15%", close(SwordsmanEffects.STEADFAST_DR, 0.15D),
                String.valueOf(SwordsmanEffects.STEADFAST_DR));
        check("稳固架势窗口 40 tick（2 秒）",
                SwordsmanEffects.STEADFAST_DR_TICKS == 40,
                String.valueOf(SwordsmanEffects.STEADFAST_DR_TICKS));
        check("稳固架势减伤：窗口内 10 → 8.5",
                close(SwordsmanEffects.afterSteadfastReduction(true, 10.0D), 8.5D),
                String.valueOf(SwordsmanEffects.afterSteadfastReduction(true, 10.0D)));
        check("稳固架势减伤：窗口外不减免",
                close(SwordsmanEffects.afterSteadfastReduction(false, 10.0D), 10.0D),
                String.valueOf(SwordsmanEffects.afterSteadfastReduction(false, 10.0D)));
        check("迅捷突进 +20% 伤害", close(SwordsmanEffects.SWIFT_LUNGE_BONUS, 0.20D),
                String.valueOf(SwordsmanEffects.SWIFT_LUNGE_BONUS));
        check("迅捷突进移速 +15%", close(SwordsmanEffects.SWIFT_LUNGE_SPD_BONUS, 0.15D),
                String.valueOf(SwordsmanEffects.SWIFT_LUNGE_SPD_BONUS));
        check("迅捷突进移速窗口 60 tick（3 秒）",
                SwordsmanEffects.SWIFT_LUNGE_SPD_TICKS == 60,
                String.valueOf(SwordsmanEffects.SWIFT_LUNGE_SPD_TICKS));
        check("迅捷突进增伤：窗口内 10 → 12",
                close(SwordsmanEffects.swiftLungeDamage(true, 10.0D), 12.0D),
                String.valueOf(SwordsmanEffects.swiftLungeDamage(true, 10.0D)));
        check("迅捷突进增伤：窗口外不加成",
                close(SwordsmanEffects.swiftLungeDamage(false, 10.0D), 10.0D),
                String.valueOf(SwordsmanEffects.swiftLungeDamage(false, 10.0D)));
        check("通用树节点可被识别（招架精通 / 坚定架势 / 迅捷突刺）",
                SwordsmanEffects.hasParryMastery(learned(SkillNode.PARRY_MASTERY.id()))
                        && SwordsmanEffects.hasSteadfastStance(learned(SkillNode.STEADFAST_STANCE.id()))
                        && SwordsmanEffects.hasSwiftLunge(learned(SkillNode.SWIFT_LUNGE.id())),
                "有节点没认出来");
        check("通用树根不绑流派武器（exclusiveGroup == null）",
                SkillNode.PARRY_MASTERY.exclusiveGroup() == null,
                String.valueOf(SkillNode.PARRY_MASTERY.exclusiveGroup()));
    }

    // ==================================================================
    // 15 个新节点的前置 / 互斥规则
    // ==================================================================

    private static void checkNodeRules() {
        BloodOath job = BloodOath.SWORDSMAN;

        // ---- 前置连线（15 条，逐条列出，改树时这里会立刻红）----
        check("前置：重盾冲锋 ← 盾牌反击",
                "swordsman_shield_counter".equals(SkillNode.HEAVY_SHIELD_CHARGE.requiredId()),
                String.valueOf(SkillNode.HEAVY_SHIELD_CHARGE.requiredId()));
        check("前置：盾誓 ← 重盾冲锋",
                "heavy_shield_charge".equals(SkillNode.SHARE_PAIN.requiredId()),
                String.valueOf(SkillNode.SHARE_PAIN.requiredId()));
        check("前置：壁垒誓约 ← 盾誓",
                "share_pain".equals(SkillNode.BULWARK_VOW.requiredId()),
                String.valueOf(SkillNode.BULWARK_VOW.requiredId()));
        check("前置：荆棘盾击 ← 重盾冲锋",
                "heavy_shield_charge".equals(SkillNode.THORN_SHIELD_BASH.requiredId()),
                String.valueOf(SkillNode.THORN_SHIELD_BASH.requiredId()));
        check("前置：不动要塞 ← 荆棘盾击",
                "thorn_shield_bash".equals(SkillNode.IMMOVABLE_FORTRESS.requiredId()),
                String.valueOf(SkillNode.IMMOVABLE_FORTRESS.requiredId()));
        check("前置：剑意是并列根（requiredId == null）",
                SkillNode.SWORDSMAN_BLADE_INTENT.requiredId() == null,
                String.valueOf(SkillNode.SWORDSMAN_BLADE_INTENT.requiredId()));
        check("前置：精准招架 ← 剑意",
                "swordsman_blade_intent".equals(SkillNode.PRECISE_PARRY.requiredId()),
                String.valueOf(SkillNode.PRECISE_PARRY.requiredId()));
        check("前置：剑心通明 ← 精准招架",
                "precise_parry".equals(SkillNode.SWORD_HEART_CLARITY.requiredId()),
                String.valueOf(SkillNode.SWORD_HEART_CLARITY.requiredId()));
        check("前置：断钢决斗 ← 剑心通明",
                "sword_heart_clarity".equals(SkillNode.STEEL_BREAKER_DUEL.requiredId()),
                String.valueOf(SkillNode.STEEL_BREAKER_DUEL.requiredId()));
        check("前置：破势突刺 ← 断钢决斗",
                "steel_breaker_duel".equals(SkillNode.STANCE_BREAKER_THRUST.requiredId()),
                String.valueOf(SkillNode.STANCE_BREAKER_THRUST.requiredId()));
        check("前置：压迫优势 ← 剑心通明",
                "sword_heart_clarity".equals(SkillNode.PRESS_ADVANTAGE.requiredId()),
                String.valueOf(SkillNode.PRESS_ADVANTAGE.requiredId()));
        check("前置：剑意余波 ← 压迫优势",
                "press_advantage".equals(SkillNode.BLADE_AFTERSHOCK.requiredId()),
                String.valueOf(SkillNode.BLADE_AFTERSHOCK.requiredId()));
        check("前置：招架精通是通用根（requiredId == null）",
                SkillNode.PARRY_MASTERY.requiredId() == null,
                String.valueOf(SkillNode.PARRY_MASTERY.requiredId()));
        check("前置：坚定架势 ← 招架精通",
                "parry_mastery".equals(SkillNode.STEADFAST_STANCE.requiredId()),
                String.valueOf(SkillNode.STEADFAST_STANCE.requiredId()));
        check("前置：迅捷突刺 ← 招架精通",
                "parry_mastery".equals(SkillNode.SWIFT_LUNGE.requiredId()),
                String.valueOf(SkillNode.SWIFT_LUNGE.requiredId()));

        // ---- 互斥组 ----
        check("互斥：盾卫线分支 swordsman_shield_branch",
                "swordsman_shield_branch".equals(SkillNode.SHARE_PAIN.exclusiveGroup())
                        && SkillNode.SHARE_PAIN.exclusiveGroup()
                        .equals(SkillNode.THORN_SHIELD_BASH.exclusiveGroup()),
                SkillNode.SHARE_PAIN.exclusiveGroup() + " / "
                        + SkillNode.THORN_SHIELD_BASH.exclusiveGroup());
        check("互斥：剑势线分支 swordsman_blade_branch",
                "swordsman_blade_branch".equals(SkillNode.STEEL_BREAKER_DUEL.exclusiveGroup())
                        && SkillNode.STEEL_BREAKER_DUEL.exclusiveGroup()
                        .equals(SkillNode.PRESS_ADVANTAGE.exclusiveGroup()),
                SkillNode.STEEL_BREAKER_DUEL.exclusiveGroup() + " / "
                        + SkillNode.PRESS_ADVANTAGE.exclusiveGroup());
        check("互斥：通用树分支 swordsman_common_branch",
                "swordsman_common_branch".equals(SkillNode.STEADFAST_STANCE.exclusiveGroup())
                        && SkillNode.STEADFAST_STANCE.exclusiveGroup()
                        .equals(SkillNode.SWIFT_LUNGE.exclusiveGroup()),
                SkillNode.STEADFAST_STANCE.exclusiveGroup() + " / "
                        + SkillNode.SWIFT_LUNGE.exclusiveGroup());
        check("互斥：两个盾卫终端不在互斥组（各自分支的终端）",
                SkillNode.BULWARK_VOW.exclusiveGroup() == null
                        && SkillNode.IMMOVABLE_FORTRESS.exclusiveGroup() == null,
                "终端被塞进互斥组了");
        check("互斥：两个剑势终端不在互斥组",
                SkillNode.STANCE_BREAKER_THRUST.exclusiveGroup() == null
                        && SkillNode.BLADE_AFTERSHOCK.exclusiveGroup() == null,
                "终端被塞进互斥组了");
        check("互斥：招架精通不属于任何互斥组",
                SkillNode.PARRY_MASTERY.exclusiveGroup() == null,
                String.valueOf(SkillNode.PARRY_MASTERY.exclusiveGroup()));

        // ---- 规则判定 ----
        check("规则：缺前置的盾誓不能学",
                SkillTreeRules.canLearn(SkillNode.SHARE_PAIN, job, learned(), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：学了重盾冲锋后盾誓可学",
                SkillTreeRules.canLearn(SkillNode.SHARE_PAIN, job,
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id()), 2).ok(), "被拒");
        check("规则：学了盾誓后荆棘盾击被互斥",
                SkillTreeRules.canLearn(SkillNode.THORN_SHIELD_BASH, job,
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id(),
                                SkillNode.SHARE_PAIN.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了荆棘盾击后盾誓被互斥",
                SkillTreeRules.canLearn(SkillNode.SHARE_PAIN, job,
                        learned(SkillNode.HEAVY_SHIELD_CHARGE.id(),
                                SkillNode.THORN_SHIELD_BASH.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：不动要塞不能跳过荆棘盾击（B 线终端）",
                SkillTreeRules.canLearn(SkillNode.IMMOVABLE_FORTRESS, job,
                        learned(SkillNode.SHARE_PAIN.id()), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：学了盾卫流派后剑意被互斥",
                SkillTreeRules.canLearn(SkillNode.SWORDSMAN_BLADE_INTENT, job,
                        learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了剑意后盾卫流派被互斥",
                SkillTreeRules.canLearn(SkillNode.SWORDSMAN_SHIELD_GUARD, job,
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了剑意后剑卫根不能再学（盾卫流整条锁死）",
                SkillTreeRules.canLearn(SkillNode.SWORDSMAN_SHIELD_GUARD, job,
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id(),
                                SkillNode.PRECISE_PARRY.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：剑势流学完主干后破势突刺可学",
                SkillTreeRules.canLearn(SkillNode.STANCE_BREAKER_THRUST, job,
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id(),
                                SkillNode.PRECISE_PARRY.id(),
                                SkillNode.SWORD_HEART_CLARITY.id(),
                                SkillNode.STEEL_BREAKER_DUEL.id()), 2).ok(), "被拒");
        check("规则：断钢决斗与压迫优势互斥",
                SkillTreeRules.canLearn(SkillNode.PRESS_ADVANTAGE, job,
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id(),
                                SkillNode.PRECISE_PARRY.id(),
                                SkillNode.SWORD_HEART_CLARITY.id(),
                                SkillNode.STEEL_BREAKER_DUEL.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：剑意余波不能跳过压迫优势",
                SkillTreeRules.canLearn(SkillNode.BLADE_AFTERSHOCK, job,
                        learned(SkillNode.STEEL_BREAKER_DUEL.id()), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：通用树与两条流派都不互斥（学剑意后仍可点招架精通）",
                SkillTreeRules.canLearn(SkillNode.PARRY_MASTERY, job,
                        learned(SkillNode.SWORDSMAN_BLADE_INTENT.id()), 2).ok(), "被拒");
        check("规则：坚定架势与迅捷突刺互斥",
                SkillTreeRules.canLearn(SkillNode.SWIFT_LUNGE, job,
                        learned(SkillNode.PARRY_MASTERY.id(),
                                SkillNode.STEADFAST_STANCE.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：点数不足时最后才报 NOT_ENOUGH_POINTS",
                SkillTreeRules.canLearn(SkillNode.PARRY_MASTERY, job, learned(), 0).failure()
                        == SkillTreeRules.Failure.NOT_ENOUGH_POINTS, "顺序变了");
        check("规则：盾势/剑势的通用树与盾卫流可共存（不互斥）",
                SkillTreeRules.canLearn(SkillNode.PARRY_MASTERY, job,
                        learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id()), 2).ok(), "被拒");
    }

    // ==================================================================
    // 旧口径兼容（SchoolChecks 依赖，P2-1 不允许破坏）
    // ==================================================================

    private static void checkLegacyCompatibility() {
        check("旧：反击窗口 10 tick 边界仍成立",
                SwordsmanEffects.withinCounterWindow(100L, 110L)
                        && !SwordsmanEffects.withinCounterWindow(100L, 111L), "旧窗口被改坏");
        check("旧：返还伤害仍为全额",
                close(SwordsmanEffects.reflectedDamage(6.0D), 6.0D),
                String.valueOf(SwordsmanEffects.reflectedDamage(6.0D)));
        check("旧：挑衅半径仍为 16 格", close(SwordsmanEffects.TAUNT_RADIUS, 16.0D),
                String.valueOf(SwordsmanEffects.TAUNT_RADIUS));
        check("旧：shouldTaunt 三条语义不变",
                SwordsmanEffects.shouldTaunt(true, false)
                        && !SwordsmanEffects.shouldTaunt(true, true)
                        && !SwordsmanEffects.shouldTaunt(false, false), "旧判定被改坏");
        check("旧：isActive 仍是「盾卫或盾反任一」",
                SwordsmanEffects.isActive(learned(SkillNode.SWORDSMAN_SHIELD_GUARD.id()))
                        && !SwordsmanEffects.isActive(learned()), "旧判定被改坏");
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
