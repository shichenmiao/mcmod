package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 游侠 P2-2 的断言套餐：<b>零 Minecraft 依赖</b>，由 {@code selfCheck} 直接跑 main。
 *
 * <h2>为什么不并进 {@code SchoolChecks}</h2>
 * 那边管「旧的两枚流派根 + 弓类识别」，这边管「P2-2 的两条流派后端 + 通用树弓箭线」。
 * 本任务卡只允许改三个文件，所以入口先独立成 {@link #run()}，由总自检统一挂载。
 *
 * <h2>每条断言对应什么事故</h2>
 * <ul>
 *   <li><b>致命专注 8 秒 / 未学 5 秒</b>：如果调用点直接抄 {@code LETHAL_FOCUS_BUFF_TICKS}，
 *       没学节点的人也会吃 8 秒——极限流的爆伤窗口凭空翻倍，这是最难在真机上发现的类型；</li>
 *   <li><b>鹰眼 20 格封顶 35%</b>：漏了 {@code Math.min} 会让远距离射击无限放大，
 *       玩家站在 100 格外一箭秒 Boss；</li>
 *   <li><b>死眼对 Boss 封顶「攻击力 × 5」</b>：不封顶就是「按缺失生命 15%」线性爆炸，
 *       对 500 血的 Boss 一箭追加 75 点，配合极限流 ×2 直接越设计血量；</li>
 *   <li><b>狩猎 7 层 / 电流 5 层</b>：阈值写反（5/7）会让两条线的引爆节奏互换；</li>
 *   <li><b>疾风 5 箭 ×0.60</b>：箭数写错会让「扇形」变成一条线；伤害系数漏乘就是白送 5 倍输出；</li>
 *   <li><b>16 个节点的前置 / 互斥</b>：互斥组名写错 → 玩家能同时点「鹰眼穿刺」和「抵近射击」，
 *       两套极限流加成叠在一起；</li>
 *   <li><b>5 个陷阱枚举</b>：{@code byOrdinal} 越界不回退会让一次右键变成掉线。</li>
 * </ul>
 *
 * <h2>为什么这里不测 RangerHandler</h2>
 * 那个类引用 {@code ServerPlayer} / {@code AbstractArrow} / {@code MobEffectInstance} 等 MC 类，
 * 加载即失败。它的逻辑靠「数值全部下沉到 {@link RangerEffects}」来保证可测——
 * 这也是本工程一贯的口径（狂战士 / 刺客 / 剑士都是同一个套路）。
 */
public final class RangerP2Checks {

    private static final double EPS = 1.0E-6D;

    private static int total;
    private static int failures;

    private RangerP2Checks() {
    }

    /** @return 失败条数，0 表示全绿。 */
    public static int run() {
        total = 0;
        failures = 0;

        System.out.println("=== 异世界生活 · 游侠 P2-2 · 极限流 / 迅捷流 / 通用树弓箭线 自检 ===");

        checkLethalFocus();
        checkHawkeye();
        checkDeadeye();
        checkPointBlank();
        checkGaleVolley();
        checkRangedDraw();
        checkSwiftReloadAndHunting();
        checkVoltArrow();
        checkStormResonance();
        checkCommonTree();
        checkNodeRecognition();
        checkNodes();
        checkNodeRules();
        checkTrapTypes();
        checkTrapContract();
        checkLegacyCompatibility();

        System.out.println("----------------------------------------");
        if (failures == 0) {
            System.out.println("RANGERP2CHECK OK: " + total + " 条断言全部通过");
            return 0;
        }
        System.out.println(String.format(Locale.ROOT,
                "RANGERP2CHECK FAILED: %d / %d 条断言失败", failures, total));
        return failures;
    }

    // ==================================================================
    // 极限流 · 致命专注
    // ==================================================================

    private static void checkLethalFocus() {
        Set<String> extreme = learned(SkillNode.RANGER_EXTREME.id());
        Set<String> focused = learned(SkillNode.RANGER_EXTREME.id(), SkillNode.LETHAL_FOCUS.id());

        check("致命专注增伤窗口常量 = 160 tick（8 秒）",
                RangerEffects.LETHAL_FOCUS_BUFF_TICKS == 160,
                String.valueOf(RangerEffects.LETHAL_FOCUS_BUFF_TICKS));
        check("未学致命专注：增伤窗口仍是基准 100 tick（5 秒）",
                RangerEffects.dodgeBuffDurationTicks(extreme) == 100,
                String.valueOf(RangerEffects.dodgeBuffDurationTicks(extreme)));
        check("学了致命专注：增伤窗口延长到 160 tick（8 秒）",
                RangerEffects.dodgeBuffDurationTicks(focused) == 160,
                String.valueOf(RangerEffects.dodgeBuffDurationTicks(focused)));
        check("空集合（脏数据）时增伤窗口回落到 100 tick",
                RangerEffects.dodgeBuffDurationTicks(learned()) == 100,
                String.valueOf(RangerEffects.dodgeBuffDurationTicks(learned())));
        check("null 集合安全（不炸）",
                RangerEffects.dodgeBuffDurationTicks(null) == 100,
                String.valueOf(RangerEffects.dodgeBuffDurationTicks(null)));

        check("致命专注暴击额外增伤 +25%",
                close(RangerEffects.LETHAL_FOCUS_CRIT_BONUS, 0.25D),
                String.valueOf(RangerEffects.LETHAL_FOCUS_CRIT_BONUS));
        check("暴击箭加成：10 → 12.5",
                close(RangerEffects.lethalFocusCritBonus(10.0D), 12.5D),
                String.valueOf(RangerEffects.lethalFocusCritBonus(10.0D)));
        check("暴击箭加成：负数按 0 处理",
                close(RangerEffects.lethalFocusCritBonus(-10.0D), 0.0D),
                String.valueOf(RangerEffects.lethalFocusCritBonus(-10.0D)));
    }

    // ==================================================================
    // 极限流 A 线 · 鹰眼穿刺
    // ==================================================================

    private static void checkHawkeye() {
        check("鹰眼穿刺封顶距离 = 20 格",
                close(RangerEffects.HAWKEYE_MAX_DIST, 20.0D),
                String.valueOf(RangerEffects.HAWKEYE_MAX_DIST));
        check("鹰眼穿刺距离增伤上限 +35%",
                close(RangerEffects.HAWKEYE_DIST_BONUS_MAX, 0.35D),
                String.valueOf(RangerEffects.HAWKEYE_DIST_BONUS_MAX));
        check("鹰眼穿刺无视 60% 护甲",
                close(RangerEffects.HAWKEYE_ARMOR_IGNORE, 0.60D),
                String.valueOf(RangerEffects.HAWKEYE_ARMOR_IGNORE));
        check("鹰眼穿刺满蓄力门槛 0.90",
                close(RangerEffects.HAWKEYE_FULL_DRAW_POWER, 0.90D),
                String.valueOf(RangerEffects.HAWKEYE_FULL_DRAW_POWER));

        check("距离增伤：0 格 → 0",
                close(RangerEffects.hawkeyeDistanceBonus(0.0D), 0.0D),
                String.valueOf(RangerEffects.hawkeyeDistanceBonus(0.0D)));
        check("距离增伤：10 格 → +17.5%（线性中段）",
                close(RangerEffects.hawkeyeDistanceBonus(10.0D), 0.175D),
                String.valueOf(RangerEffects.hawkeyeDistanceBonus(10.0D)));
        check("距离增伤：20 格 → +35%（正好封顶）",
                close(RangerEffects.hawkeyeDistanceBonus(20.0D), 0.35D),
                String.valueOf(RangerEffects.hawkeyeDistanceBonus(20.0D)));
        check("距离增伤：40 格仍只 +35%（封顶，不会继续涨）",
                close(RangerEffects.hawkeyeDistanceBonus(40.0D), 0.35D),
                String.valueOf(RangerEffects.hawkeyeDistanceBonus(40.0D)));
        check("距离增伤：负距离按 0 处理",
                close(RangerEffects.hawkeyeDistanceBonus(-5.0D), 0.0D),
                String.valueOf(RangerEffects.hawkeyeDistanceBonus(-5.0D)));
        check("距离增伤：NaN 安全回 0",
                close(RangerEffects.hawkeyeDistanceBonus(Double.NaN), 0.0D),
                String.valueOf(RangerEffects.hawkeyeDistanceBonus(Double.NaN)));

        check("破甲穿透：10 伤 / 20 护甲 → 10 × 20 × 0.04 × 0.6 = 4.8",
                close(RangerEffects.hawkeyeArmorPierce(10.0D, 20.0D), 4.8D),
                String.valueOf(RangerEffects.hawkeyeArmorPierce(10.0D, 20.0D)));
        check("破甲穿透：0 护甲 → 0（轻甲不吃这层收益）",
                close(RangerEffects.hawkeyeArmorPierce(10.0D, 0.0D), 0.0D),
                String.valueOf(RangerEffects.hawkeyeArmorPierce(10.0D, 0.0D)));
        check("破甲穿透：负伤 / 负护甲都不产生负伤害",
                close(RangerEffects.hawkeyeArmorPierce(-10.0D, -20.0D), 0.0D),
                String.valueOf(RangerEffects.hawkeyeArmorPierce(-10.0D, -20.0D)));
        check("破甲系数与剑士同口径（每点护甲 4%）",
                close(RangerEffects.ARMOR_PER_POINT_REDUCTION, 0.04D),
                String.valueOf(RangerEffects.ARMOR_PER_POINT_REDUCTION));
    }

    // ==================================================================
    // 极限流 A 线终端 · 致命一箭
    // ==================================================================

    private static void checkDeadeye() {
        check("致命一箭缺失生命系数 0.15",
                close(RangerEffects.DEADEYE_MISSING_HP_RATIO, 0.15D),
                String.valueOf(RangerEffects.DEADEYE_MISSING_HP_RATIO));
        check("致命一箭窗口 120 tick（6 秒）",
                RangerEffects.DEADEYE_WINDOW_TICKS == 120,
                String.valueOf(RangerEffects.DEADEYE_WINDOW_TICKS));
        check("致命一箭冷却 500 tick（25 秒）",
                RangerEffects.DEADEYE_COOLDOWN_TICKS == 500,
                String.valueOf(RangerEffects.DEADEYE_COOLDOWN_TICKS));
        check("致命一箭必暴击 ×1.5",
                close(RangerEffects.DEADEYE_CRIT_MULT, 1.50D),
                String.valueOf(RangerEffects.DEADEYE_CRIT_MULT));
        check("暴击伤害：10 → 15",
                close(RangerEffects.deadeyeCritDamage(10.0D), 15.0D),
                String.valueOf(RangerEffects.deadeyeCritDamage(10.0D)));

        check("追加伤害：缺 100 血 / 普通怪 → 15",
                close(RangerEffects.deadeyeBonusDamage(100.0D, 20.0D, false, 5.0D), 15.0D),
                String.valueOf(RangerEffects.deadeyeBonusDamage(100.0D, 20.0D, false, 5.0D)));
        check("追加伤害：缺 1000 血 / 普通怪 → 150（普通怪不封顶）",
                close(RangerEffects.deadeyeBonusDamage(1000.0D, 20.0D, false, 5.0D), 150.0D),
                String.valueOf(RangerEffects.deadeyeBonusDamage(1000.0D, 20.0D, false, 5.0D)));
        check("追加伤害：缺 1000 血 / Boss → 封顶到 攻击力 20 × 5 = 100",
                close(RangerEffects.deadeyeBonusDamage(1000.0D, 20.0D, true, 5.0D), 100.0D),
                String.valueOf(RangerEffects.deadeyeBonusDamage(1000.0D, 20.0D, true, 5.0D)));
        check("追加伤害：缺 100 血 / Boss 未触及封顶 → 仍是 15",
                close(RangerEffects.deadeyeBonusDamage(100.0D, 20.0D, true, 5.0D), 15.0D),
                String.valueOf(RangerEffects.deadeyeBonusDamage(100.0D, 20.0D, true, 5.0D)));
        check("追加伤害：攻击力 0 时 Boss 封顶为 0（压掉百分比伤害）",
                close(RangerEffects.deadeyeBonusDamage(1000.0D, 0.0D, true, 5.0D), 0.0D),
                String.valueOf(RangerEffects.deadeyeBonusDamage(1000.0D, 0.0D, true, 5.0D)));
        check("追加伤害：缺失生命为负 → 0",
                close(RangerEffects.deadeyeBonusDamage(-1.0D, 20.0D, false, 5.0D), 0.0D),
                String.valueOf(RangerEffects.deadeyeBonusDamage(-1.0D, 20.0D, false, 5.0D)));
        check("追加伤害：NaN 缺失生命 → 0（不会把 NaN 带进血量）",
                close(RangerEffects.deadeyeBonusDamage(Double.NaN, 20.0D, false, 5.0D), 0.0D),
                String.valueOf(RangerEffects.deadeyeBonusDamage(Double.NaN, 20.0D, false, 5.0D)));
        check("默认 Boss 封顶倍率仍是 ×5（与 BossDamageRules 同源）",
                close(BossDamageRules.DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT, 5.0D),
                String.valueOf(BossDamageRules.DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT));
    }

    // ==================================================================
    // 极限流 B 线 · 抵近射击
    // ==================================================================

    private static void checkPointBlank() {
        check("抵近射击半径 8 格",
                close(RangerEffects.POINT_BLANK_RADIUS, 8.0D),
                String.valueOf(RangerEffects.POINT_BLANK_RADIUS));
        check("抵近射击增伤 +30%",
                close(RangerEffects.POINT_BLANK_DMG_BONUS, 0.30D),
                String.valueOf(RangerEffects.POINT_BLANK_DMG_BONUS));
        check("抵近射击拉弓加成 0.40",
                close(RangerEffects.POINT_BLANK_DRAW_BONUS, 0.40D),
                String.valueOf(RangerEffects.POINT_BLANK_DRAW_BONUS));
        check("贴脸增伤：10 → 13",
                close(RangerEffects.pointBlankDamage(10.0D), 13.0D),
                String.valueOf(RangerEffects.pointBlankDamage(10.0D)));
        check("贴脸增伤：负数按 0",
                close(RangerEffects.pointBlankDamage(-10.0D), 0.0D),
                String.valueOf(RangerEffects.pointBlankDamage(-10.0D)));
        check("贴脸判定：8 格整仍在范围内",
                RangerEffects.withinPointBlank(8.0D), "边界被排除");
        check("贴脸判定：8.01 格不算",
                !RangerEffects.withinPointBlank(8.01D), "阈值放宽了");
        check("贴脸判定：0 格（重叠）算贴脸",
                RangerEffects.withinPointBlank(0.0D), "贴脸被漏掉");
        check("贴脸判定：NaN 不算（安全）",
                !RangerEffects.withinPointBlank(Double.NaN), "NaN 被判成贴脸");
    }

    // ==================================================================
    // 极限流 B 线终端 · 疾风齐射
    // ==================================================================

    private static void checkGaleVolley() {
        check("疾风齐射一次 5 支箭",
                RangerEffects.GALE_VOLLEY_COUNT == 5,
                String.valueOf(RangerEffects.GALE_VOLLEY_COUNT));
        check("疾风齐射每支 0.60 倍基础伤害",
                close(RangerEffects.GALE_VOLLEY_DMG_RATIO, 0.60D),
                String.valueOf(RangerEffects.GALE_VOLLEY_DMG_RATIO));
        check("疾风齐射冷却 500 tick（25 秒）",
                RangerEffects.GALE_VOLLEY_COOLDOWN_TICKS == 500,
                String.valueOf(RangerEffects.GALE_VOLLEY_COOLDOWN_TICKS));
        check("齐射单箭伤害：原版 baseDamage 2.0 → 1.2",
                close(RangerEffects.galeVolleyDamage(2.0D), 1.2D),
                String.valueOf(RangerEffects.galeVolleyDamage(2.0D)));
        check("齐射单箭伤害：10 → 6.0",
                close(RangerEffects.galeVolleyDamage(10.0D), 6.0D),
                String.valueOf(RangerEffects.galeVolleyDamage(10.0D)));
        check("齐射单箭伤害：负数按 0",
                close(RangerEffects.galeVolleyDamage(-10.0D), 0.0D),
                String.valueOf(RangerEffects.galeVolleyDamage(-10.0D)));
        check("齐射扇形偏转角 10°（5 支 = ±20° 扇面）",
                close(RangerEffects.GALE_VOLLEY_SPREAD_DEG, 10.0D),
                String.valueOf(RangerEffects.GALE_VOLLEY_SPREAD_DEG));
    }

    // ==================================================================
    // 迅捷流 · 迅捷装填 + 狩猎标记线
    // ==================================================================

    private static void checkRangedDraw() {
        double base = RangerEffects.RANGED_BASE_ATTACK;
        check("Ranged base", base == 8.0D && RangerEffects.huntingDetonateDamage(base) == 16.0D
                && RangerEffects.voltDetonateDamage(base) == 8.0D
                && RangerEffects.deadeyeBonusDamage(10000, base, true,
                        BossDamageRules.DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT) == 40.0D, String.valueOf(base));
        String point = SkillNode.POINT_BLANK_SHOT.id();
        String swift = SkillNode.SWIFT_RELOAD.id();
        check("Draw bonus", RangerEffects.drawSpeedBonus(Set.of()) == 0
                && RangerEffects.drawSpeedBonus(Set.of(point)) == 0.4D
                && RangerEffects.drawSpeedBonus(Set.of(swift)) == 0.5D
                && RangerEffects.drawSpeedBonus(Set.of(point, swift)) == 0.5D, "max bonus");
        check("Draw bounds", RangerEffects.extraDrawAdvanceTicks(-1, 0.5D) == 0
                && RangerEffects.extraDrawAdvanceTicks(0, 0.5D) == 0
                && RangerEffects.extraDrawAdvanceTicks(2, 0) == 0
                && RangerEffects.extraDrawAdvanceTicks(2, -0.5D) == 0, "invalid input");
        for (double bonus : new double[]{0.4D, 0.5D}) {
            int total = 0;
            int progress = 0;
            for (int tick = 0; tick <= 100; tick++) {
                int step = RangerEffects.extraDrawAdvanceTicks(tick, bonus);
                total += step;
                int advance = RangerEffects.drawAdvanceForProgress(progress, bonus);
                check("Draw step", step == advance && total == (int) Math.floor(tick * bonus),
                        "bonus=" + bonus + " tick=" + tick + " total=" + total);
                progress += 1 + advance;
            }
        }
    }

    private static void checkSwiftReloadAndHunting() {
        check("迅捷装填拉弓加成 0.50",
                close(RangerEffects.SWIFT_RELOAD_DRAW_BONUS, 0.50D),
                String.valueOf(RangerEffects.SWIFT_RELOAD_DRAW_BONUS));

        check("狩猎标记阈值 7 层",
                RangerEffects.HUNTING_MARK_TRIGGER == 7,
                String.valueOf(RangerEffects.HUNTING_MARK_TRIGGER));
        check("狩猎引爆半径 5 格",
                close(RangerEffects.HUNTING_DETONATE_RADIUS, 5.0D),
                String.valueOf(RangerEffects.HUNTING_DETONATE_RADIUS));
        check("狩猎引爆伤害 = 攻击力 × 2",
                close(RangerEffects.HUNTING_DETONATE_MULT, 2.0D),
                String.valueOf(RangerEffects.HUNTING_DETONATE_MULT));
        check("狩猎引爆伤害：10 → 20",
                close(RangerEffects.huntingDetonateDamage(10.0D), 20.0D),
                String.valueOf(RangerEffects.huntingDetonateDamage(10.0D)));
        check("狩猎引爆伤害：负数按 0",
                close(RangerEffects.huntingDetonateDamage(-10.0D), 0.0D),
                String.valueOf(RangerEffects.huntingDetonateDamage(-10.0D)));

        check("猎杀过载回血 10% 最大生命",
                close(RangerEffects.HUNTING_OVERLOAD_HEAL_RATIO, 0.10D),
                String.valueOf(RangerEffects.HUNTING_OVERLOAD_HEAL_RATIO));
        check("猎杀过载回血：20 血 → 2",
                close(RangerEffects.huntingOverloadHeal(20.0D), 2.0D),
                String.valueOf(RangerEffects.huntingOverloadHeal(20.0D)));
        check("猎杀过载回血：负数按 0",
                close(RangerEffects.huntingOverloadHeal(-20.0D), 0.0D),
                String.valueOf(RangerEffects.huntingOverloadHeal(-20.0D)));
        check("猎杀过载加速 +25%",
                close(RangerEffects.HUNTING_OVERLOAD_SPD_BONUS, 0.25D),
                String.valueOf(RangerEffects.HUNTING_OVERLOAD_SPD_BONUS));
        check("猎杀过载加速持续 60 tick（3 秒）",
                RangerEffects.HUNTING_OVERLOAD_SPD_TICKS == 60,
                String.valueOf(RangerEffects.HUNTING_OVERLOAD_SPD_TICKS));
        check("狩猎标记记忆 600 tick（30 秒）",
                RangerEffects.HUNTING_MARK_MEMORY_TICKS == 600,
                String.valueOf(RangerEffects.HUNTING_MARK_MEMORY_TICKS));
    }

    // ==================================================================
    // 迅捷流 B 线 · 伏特箭
    // ==================================================================

    private static void checkVoltArrow() {
        check("电流标记阈值 5 层",
                RangerEffects.VOLT_MARK_TRIGGER == 5,
                String.valueOf(RangerEffects.VOLT_MARK_TRIGGER));
        check("电流引爆伤害 = 攻击力 × 1",
                close(RangerEffects.VOLT_DETONATE_MULT, 1.0D),
                String.valueOf(RangerEffects.VOLT_DETONATE_MULT));
        check("电流引爆伤害：10 → 10",
                close(RangerEffects.voltDetonateDamage(10.0D), 10.0D),
                String.valueOf(RangerEffects.voltDetonateDamage(10.0D)));
        check("电流引爆伤害：负数按 0",
                close(RangerEffects.voltDetonateDamage(-10.0D), 0.0D),
                String.valueOf(RangerEffects.voltDetonateDamage(-10.0D)));
        check("麻痹持续 40 tick（2 秒）",
                RangerEffects.VOLT_PARALYZE_TICKS == 40,
                String.valueOf(RangerEffects.VOLT_PARALYZE_TICKS));
        check("麻痹是缓慢 V（amplifier 4）",
                RangerEffects.VOLT_PARALYZE_SLOW_AMPLIFIER == 4,
                String.valueOf(RangerEffects.VOLT_PARALYZE_SLOW_AMPLIFIER));
        check("电流连锁半径 5 格",
                close(RangerEffects.VOLT_CHAIN_RADIUS, 5.0D),
                String.valueOf(RangerEffects.VOLT_CHAIN_RADIUS));
        check("麻痹免疫冷却 600 tick（30 秒）",
                RangerEffects.VOLT_IMMUNITY_TICKS == 600,
                String.valueOf(RangerEffects.VOLT_IMMUNITY_TICKS));
    }

    // ==================================================================
    // 迅捷流 B 线终端 · 风暴共鸣
    // ==================================================================

    private static void checkStormResonance() {
        check("风暴共鸣暴击概率 30%",
                close(RangerEffects.STORM_RESONANCE_CRIT_CHANCE, 0.30D),
                String.valueOf(RangerEffects.STORM_RESONANCE_CRIT_CHANCE));
        check("风暴共鸣暴击倍率 ×1.5（与死眼同档）",
                close(RangerEffects.STORM_RESONANCE_CRIT_MULT, 1.50D),
                String.valueOf(RangerEffects.STORM_RESONANCE_CRIT_MULT));
    }

    // ==================================================================
    // 通用树 · 弓箭线
    // ==================================================================

    private static void checkCommonTree() {
        check("箭袋整备返还概率 25%",
                close(RangerEffects.QUIVER_SAVE_CHANCE, 0.25D),
                String.valueOf(RangerEffects.QUIVER_SAVE_CHANCE));
        check("箭袋整备箭速 +20%",
                close(RangerEffects.QUIVER_ARROW_SPEED_BONUS, 0.20D),
                String.valueOf(RangerEffects.QUIVER_ARROW_SPEED_BONUS));
        check("箭速倍率 = 1.20 倍",
                close(RangerEffects.quiverSpeedMultiplier(), 1.20D),
                String.valueOf(RangerEffects.quiverSpeedMultiplier()));

        check("灵巧翻滚免疫弹射物 30 tick（1.5 秒）",
                RangerEffects.ACROBATIC_PROJ_IMMUNE_TICKS == 30,
                String.valueOf(RangerEffects.ACROBATIC_PROJ_IMMUNE_TICKS));

        check("屏息瞄准需保持 20 tick（1 秒）",
                RangerEffects.STEADY_AIM_HOLD_TICKS == 20,
                String.valueOf(RangerEffects.STEADY_AIM_HOLD_TICKS));
        check("屏息瞄准增伤 +15%",
                close(RangerEffects.STEADY_AIM_DMG_BONUS, 0.15D),
                String.valueOf(RangerEffects.STEADY_AIM_DMG_BONUS));
        check("屏息增伤：10 → 11.5",
                close(RangerEffects.steadyAimDamage(10.0D), 11.5D),
                String.valueOf(RangerEffects.steadyAimDamage(10.0D)));
        check("屏息增伤：负数按 0",
                close(RangerEffects.steadyAimDamage(-10.0D), 0.0D),
                String.valueOf(RangerEffects.steadyAimDamage(-10.0D)));
        check("屏息「静止」速度阈值 0.02（潜行 0.03 不算静止）",
                close(RangerEffects.STEADY_AIM_MOVE_EPSILON, 0.02D),
                String.valueOf(RangerEffects.STEADY_AIM_MOVE_EPSILON));

        check("后跃距离 4 格",
                close(RangerEffects.BACKSTEP_DIST, 4.0D),
                String.valueOf(RangerEffects.BACKSTEP_DIST));
        check("后跃那一箭 0.80 倍伤害",
                close(RangerEffects.BACKSTEP_ARROW_DMG_RATIO, 0.80D),
                String.valueOf(RangerEffects.BACKSTEP_ARROW_DMG_RATIO));
        check("后跃撤步冷却 240 tick（12 秒）",
                RangerEffects.BACKSTEP_COOLDOWN_TICKS == 240,
                String.valueOf(RangerEffects.BACKSTEP_COOLDOWN_TICKS));
        check("后跃箭伤害：baseDamage 2.0 → 1.6",
                close(RangerEffects.backstepArrowDamage(2.0D), 1.6D),
                String.valueOf(RangerEffects.backstepArrowDamage(2.0D)));
        check("后跃箭伤害：10 → 8",
                close(RangerEffects.backstepArrowDamage(10.0D), 8.0D),
                String.valueOf(RangerEffects.backstepArrowDamage(10.0D)));
        check("后跃箭减速持续 60 tick（3 秒）",
                RangerEffects.BACKSTEP_SLOW_TICKS == 60,
                String.valueOf(RangerEffects.BACKSTEP_SLOW_TICKS));
        check("后跃箭减速为缓慢 II（amplifier 1）",
                RangerEffects.BACKSTEP_SLOW_AMPLIFIER == 1,
                String.valueOf(RangerEffects.BACKSTEP_SLOW_AMPLIFIER));
    }

    // ==================================================================
    // 16 个新节点的识别（has* 系列）
    // ==================================================================

    private static void checkNodeRecognition() {
        check("识别：致命专注", RangerEffects.hasLethalFocus(
                learned(SkillNode.LETHAL_FOCUS.id())), "没认出来");
        check("识别：鹰眼穿刺", RangerEffects.hasHawkeyePierce(
                learned(SkillNode.HAWKEYE_PIERCE.id())), "没认出来");
        check("识别：致命一箭", RangerEffects.hasDeadeyeShot(
                learned(SkillNode.DEADEYE_SHOT.id())), "没认出来");
        check("识别：抵近射击", RangerEffects.hasPointBlankShot(
                learned(SkillNode.POINT_BLANK_SHOT.id())), "没认出来");
        check("识别：疾风齐射", RangerEffects.hasGaleVolley(
                learned(SkillNode.GALE_VOLLEY.id())), "没认出来");
        check("识别：迅捷装填", RangerEffects.hasSwiftReload(
                learned(SkillNode.SWIFT_RELOAD.id())), "没认出来");
        check("识别：箭矢爆破", RangerEffects.hasArrowDetonation(
                learned(SkillNode.ARROW_DETONATION.id())), "没认出来");
        check("识别：猎杀过载", RangerEffects.hasHuntingOverload(
                learned(SkillNode.HUNTING_OVERLOAD.id())), "没认出来");
        check("识别：伏特箭", RangerEffects.hasVoltArrow(
                learned(SkillNode.VOLT_ARROW.id())), "没认出来");
        check("识别：风暴共鸣", RangerEffects.hasStormResonance(
                learned(SkillNode.STORM_RESONANCE.id())), "没认出来");
        check("识别：箭袋整备", RangerEffects.hasQuiverConservation(
                learned(SkillNode.QUIVER_CONSERVATION.id())), "没认出来");
        check("识别：灵巧翻滚", RangerEffects.hasAcrobaticEvade(
                learned(SkillNode.ACROBATIC_EVADE.id())), "没认出来");
        check("识别：屏息瞄准", RangerEffects.hasSteadyAim(
                learned(SkillNode.STEADY_AIM.id())), "没认出来");
        check("识别：后跃撤步射击", RangerEffects.hasBackstepShot(
                learned(SkillNode.BACKSTEP_SHOT.id())), "没认出来");
        check("识别：陷阱大师", RangerEffects.hasTrapMaster(
                learned(SkillNode.TRAP_MASTER.id())), "没认出来");
        check("识别：野兽契约", RangerEffects.hasBeastPact(
                learned(SkillNode.BEAST_PACT.id())), "没认出来");

        check("狩猎线：学过箭矢爆破即启用",
                RangerEffects.hasHuntingLine(learned(SkillNode.ARROW_DETONATION.id())), "没启用");
        check("狩猎线：只剩终端（猎杀过载）也启用（脏存档兜底）",
                RangerEffects.hasHuntingLine(learned(SkillNode.HUNTING_OVERLOAD.id())), "没启用");
        check("狩猎线：只学伏特箭不启用",
                !RangerEffects.hasHuntingLine(learned(SkillNode.VOLT_ARROW.id())), "误判成启用");
        check("电流线：学过伏特箭即启用",
                RangerEffects.hasVoltLine(learned(SkillNode.VOLT_ARROW.id())), "没启用");
        check("电流线：只剩终端（风暴共鸣）也启用",
                RangerEffects.hasVoltLine(learned(SkillNode.STORM_RESONANCE.id())), "没启用");
        check("电流线：只学箭矢爆破不启用",
                !RangerEffects.hasVoltLine(learned(SkillNode.ARROW_DETONATION.id())), "误判成启用");
        check("null 集合对所有 has* 都安全返回 false",
                !RangerEffects.hasLethalFocus(null) && !RangerEffects.hasHawkeyePierce(null)
                        && !RangerEffects.hasDeadeyeShot(null) && !RangerEffects.hasPointBlankShot(null)
                        && !RangerEffects.hasGaleVolley(null) && !RangerEffects.hasQuiverConservation(null)
                        && !RangerEffects.hasAcrobaticEvade(null) && !RangerEffects.hasSteadyAim(null)
                        && !RangerEffects.hasBackstepShot(null), "null 炸了或误判");
    }

    // ==================================================================
    // 16 个新节点的数据（id / 职业 / 坐标 / 前置 / 互斥）
    // ==================================================================

    private static void checkNodes() {
        checkNode(SkillNode.LETHAL_FOCUS, "lethal_focus", "ranger_extreme", null, 1, 0, null);
        checkNode(SkillNode.HAWKEYE_PIERCE, "hawkeye_pierce", "lethal_focus",
                "ranger_extreme_branch", 2, 0, null);
        checkNode(SkillNode.DEADEYE_SHOT, "deadeye_shot", "hawkeye_pierce", null, 3, 0, null);
        checkNode(SkillNode.POINT_BLANK_SHOT, "point_blank_shot", "lethal_focus",
                "ranger_extreme_branch", 2, 1, null);
        checkNode(SkillNode.GALE_VOLLEY, "gale_volley", "point_blank_shot", null, 3, 1, null);
        checkNode(SkillNode.SWIFT_RELOAD, "swift_reload", "ranger_swift", null, 1, 2, null);
        checkNode(SkillNode.ARROW_DETONATION, "arrow_detonation", "swift_reload",
                "ranger_swift_branch", 2, 2, null);
        checkNode(SkillNode.HUNTING_OVERLOAD, "hunting_overload", "arrow_detonation", null, 3, 2, null);
        checkNode(SkillNode.VOLT_ARROW, "volt_arrow", "swift_reload",
                "ranger_swift_branch", 2, 3, null);
        checkNode(SkillNode.STORM_RESONANCE, "storm_resonance", "volt_arrow", null, 3, 3, null);
        checkNode(SkillNode.QUIVER_CONSERVATION, "quiver_conservation", null, null, 0, 5, null);
        checkNode(SkillNode.ACROBATIC_EVADE, "acrobatic_evade", "quiver_conservation",
                "ranger_common_branch", 1, 4, null);
        checkNode(SkillNode.STEADY_AIM, "steady_aim", "quiver_conservation",
                "ranger_common_branch", 1, 6, null);
        checkNode(SkillNode.BACKSTEP_SHOT, "backstep_shot", "acrobatic_evade", null, 2, 5, "steady_aim");
        checkNode(SkillNode.TRAP_MASTER, "trap_master", "quiver_conservation", null, 1, 7, null);
        checkNode(SkillNode.BEAST_PACT, "beast_pact", "trap_master", null, 2, 7, null);

        check("游侠树共 3 个根（极限 / 迅捷 / 箭袋整备）",
                SkillTreeRules.rootsOf(BloodOath.RANGER).size() == 3,
                String.valueOf(SkillTreeRules.rootsOf(BloodOath.RANGER).size()));
        check("游侠树根配置合法（≤3 根、通用根 ≤1）",
                SkillTreeRules.hasValidRoots(BloodOath.RANGER), "根配置违规");
        check("游侠树恰好 18 个节点（2 老 + 16 新）",
                SkillNode.tree(BloodOath.RANGER).length == 18,
                String.valueOf(SkillNode.tree(BloodOath.RANGER).length));
    }

    private static void checkNode(SkillNode node, String expectedId, String requiredId,
                                  String exclusiveGroup, int column, int row,
                                  String alternateRequiredId) {
        check("节点 id 稳定：" + expectedId,
                expectedId.equals(node.id()), String.valueOf(node.id()));
        check("节点属于游侠：" + expectedId,
                node.job() == BloodOath.RANGER, String.valueOf(node.job()));
        check("节点坐标：" + expectedId + " = (" + column + "," + row + ")",
                node.column() == column && node.row() == row,
                node.column() + "," + node.row());
        check("节点前置：" + expectedId + " ← " + requiredId,
                requiredId == null ? node.requiredId() == null : requiredId.equals(node.requiredId()),
                String.valueOf(node.requiredId()));
        check("节点互斥组：" + expectedId + " = " + exclusiveGroup,
                exclusiveGroup == null ? node.exclusiveGroup() == null
                        : exclusiveGroup.equals(node.exclusiveGroup()),
                String.valueOf(node.exclusiveGroup()));
        boolean alternateOk = alternateRequiredId == null
                ? !node.hasAlternatePrerequisite()
                : (node.hasAlternatePrerequisite()
                && alternateRequiredId.equals(node.alternateRequired().id()));
        check("节点备选前置：" + expectedId + " = " + alternateRequiredId, alternateOk,
                node.hasAlternatePrerequisite() ? node.alternateRequired().id() : "null");
    }

    // ==================================================================
    // 规则判定（前置 / 互斥 / 根）
    // ==================================================================

    private static void checkNodeRules() {
        BloodOath job = BloodOath.RANGER;

        check("规则：没学致命专注时鹰眼穿刺不能学",
                SkillTreeRules.canLearn(SkillNode.HAWKEYE_PIERCE, job, learned(), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：学了致命专注后鹰眼穿刺可学",
                SkillTreeRules.canLearn(SkillNode.HAWKEYE_PIERCE, job,
                        learned(SkillNode.LETHAL_FOCUS.id()), 2).ok(), "被拒");
        check("规则：学了鹰眼穿刺后抵近射击被互斥",
                SkillTreeRules.canLearn(SkillNode.POINT_BLANK_SHOT, job,
                        learned(SkillNode.LETHAL_FOCUS.id(),
                                SkillNode.HAWKEYE_PIERCE.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：学了抵近射击后鹰眼穿刺被互斥",
                SkillTreeRules.canLearn(SkillNode.HAWKEYE_PIERCE, job,
                        learned(SkillNode.LETHAL_FOCUS.id(),
                                SkillNode.POINT_BLANK_SHOT.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：致命一箭不能跳过鹰眼穿刺",
                SkillTreeRules.canLearn(SkillNode.DEADEYE_SHOT, job,
                        learned(SkillNode.LETHAL_FOCUS.id()), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：疾风齐射不能跳过抵近射击",
                SkillTreeRules.canLearn(SkillNode.GALE_VOLLEY, job,
                        learned(SkillNode.LETHAL_FOCUS.id()), 9).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦");
        check("规则：学了迅捷装填后箭矢爆破可学",
                SkillTreeRules.canLearn(SkillNode.ARROW_DETONATION, job,
                        learned(SkillNode.SWIFT_RELOAD.id()), 2).ok(), "被拒");
        check("规则：箭矢爆破与伏特箭互斥",
                SkillTreeRules.canLearn(SkillNode.VOLT_ARROW, job,
                        learned(SkillNode.SWIFT_RELOAD.id(),
                                SkillNode.ARROW_DETONATION.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：伏特箭与箭矢爆破反向也互斥",
                SkillTreeRules.canLearn(SkillNode.ARROW_DETONATION, job,
                        learned(SkillNode.SWIFT_RELOAD.id(),
                                SkillNode.VOLT_ARROW.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：杂技闪避与稳定瞄准互斥",
                SkillTreeRules.canLearn(SkillNode.STEADY_AIM, job,
                        learned(SkillNode.QUIVER_CONSERVATION.id(),
                                SkillNode.ACROBATIC_EVADE.id()), 9).failure()
                        == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT, "没拦");
        check("规则：后跃射击有备选前置（杂技闪避 或 稳定瞄准）",
                SkillNode.BACKSTEP_SHOT.hasAlternatePrerequisite()
                        && "steady_aim".equals(SkillNode.BACKSTEP_SHOT.alternateRequired().id()),
                "备选前置丢了");
        check("规则：学了稳定瞄准后后跃射击可学（走备选前置）",
                SkillTreeRules.canLearn(SkillNode.BACKSTEP_SHOT, job,
                        learned(SkillNode.QUIVER_CONSERVATION.id(),
                                SkillNode.STEADY_AIM.id()), 2).ok(), "被拒");
        check("规则：陷阱大师不进互斥组（可与杂技闪避并存）",
                SkillNode.TRAP_MASTER.exclusiveGroup() == null,
                String.valueOf(SkillNode.TRAP_MASTER.exclusiveGroup()));
        check("规则：学了杂技闪避后陷阱大师仍可学",
                SkillTreeRules.canLearn(SkillNode.TRAP_MASTER, job,
                        learned(SkillNode.QUIVER_CONSERVATION.id(),
                                SkillNode.ACROBATIC_EVADE.id()), 2).ok(), "被拒");
        check("规则：通用树与两条流派都不互斥（学极限流后仍可点箭袋整备）",
                SkillTreeRules.canLearn(SkillNode.QUIVER_CONSERVATION, job,
                        learned(SkillNode.RANGER_EXTREME.id()), 2).ok(), "被拒");
        check("规则：点数不足时最后才报 NOT_ENOUGH_POINTS",
                SkillTreeRules.canLearn(SkillNode.QUIVER_CONSERVATION, job, learned(), 0).failure()
                        == SkillTreeRules.Failure.NOT_ENOUGH_POINTS, "顺序变了");
    }

    // ==================================================================
    // 陷阱枚举（5 种）
    // ==================================================================

    private static void checkTrapContract() {
        check("陷阱独立伤害基数", RangerTrapHandler.TRAP_BASE_DAMAGE == 8.0F, "expected 8.0");
        for (String lang : new String[]{"zh_cn", "en_us"}) {
            String path = "/assets/isekai_life/lang/" + lang + ".json";
            try (var stream = RangerP2Checks.class.getResourceAsStream(path)) {
                if (stream == null) {
                    check(lang, false, path);
                    continue;
                }
                var json = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(
                        stream, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                String mismatch = "isekai.message.ranger_weapon_mismatch";
                check(lang + " " + mismatch, json.has(mismatch) && !json.get(mismatch).getAsString().isBlank(), path);
                for (String suffix : new String[]{"selected", "cooldown", "deployed", "need_ground"}) {
                    String key = "isekai.message.ranger_trap_" + suffix;
                    String value = json.has(key) ? json.get(key).getAsString() : "";
                    int expected = suffix.equals("need_ground") ? 0 : 1;
                    check(lang + " " + key, !value.isBlank() && value.split("%s", -1).length == expected + 1, value);
                }
            } catch (java.io.IOException e) {
                check(lang, false, e.toString());
            }
        }
    }

    private static void checkTrapTypes() {
        check("陷阱共 5 种", RangerTrapType.count() == 5,
                String.valueOf(RangerTrapType.count()));
        check("陷阱枚举：捕兽夹 bear_trap",
                RangerTrapType.byId("bear_trap") == RangerTrapType.BEAR_TRAP, "没认出来");
        check("陷阱枚举：震荡陷阱 concussion_trap",
                RangerTrapType.byId("concussion_trap") == RangerTrapType.CONCUSSION_TRAP, "没认出来");
        check("陷阱枚举：荆棘毒刺 thorn_venom_trap",
                RangerTrapType.byId("thorn_venom_trap") == RangerTrapType.THORN_VENOM_TRAP, "没认出来");
        check("陷阱枚举：狩猎陷阱 hunting_trap",
                RangerTrapType.byId("hunting_trap") == RangerTrapType.HUNTING_TRAP, "没认出来");
        check("陷阱枚举：误导陷阱 misdirect_trap",
                RangerTrapType.byId("misdirect_trap") == RangerTrapType.MISDIRECT_TRAP, "没认出来");
        check("陷阱序号：第 0 个是捕兽夹",
                RangerTrapType.byOrdinal(0) == RangerTrapType.BEAR_TRAP, "顺序漂了");
        check("陷阱序号：第 4 个是误导陷阱",
                RangerTrapType.byOrdinal(4) == RangerTrapType.MISDIRECT_TRAP, "顺序漂了");
        check("陷阱序号越界（5）回退到捕兽夹（脏包不掉线）",
                RangerTrapType.byOrdinal(5) == RangerTrapType.BEAR_TRAP, "没回退");
        check("陷阱序号负数（-1）回退到捕兽夹",
                RangerTrapType.byOrdinal(-1) == RangerTrapType.BEAR_TRAP, "没回退");
        check("陷阱未知 id 返回 null（不抛异常）",
                RangerTrapType.byId("no_such_trap") == null, "抛了或误判");
        check("陷阱翻译键格式 isekai.trap.<id>",
                "isekai.trap.bear_trap".equals(RangerTrapType.BEAR_TRAP.nameKey()),
                RangerTrapType.BEAR_TRAP.nameKey());
        check("陷阱贴图路径格式 textures/gui/trap_<id>.png",
                "textures/gui/trap_bear_trap.png".equals(RangerTrapType.BEAR_TRAP.iconPath()),
                RangerTrapType.BEAR_TRAP.iconPath());
    }

    // ==================================================================
    // 旧口径兼容（SchoolChecks 依赖，P2-2 不允许破坏）
    // ==================================================================

    private static void checkLegacyCompatibility() {
        Set<String> none = learned();
        Set<String> extreme = learned(SkillNode.RANGER_EXTREME.id());
        Set<String> swift = learned(SkillNode.RANGER_SWIFT.id());

        check("旧：流派判定仍正确（无 / 极限 / 迅捷）",
                RangerEffects.school(none) == RangerEffects.School.NONE
                        && RangerEffects.school(extreme) == RangerEffects.School.EXTREME
                        && RangerEffects.school(swift) == RangerEffects.School.SWIFT, "流派判定被改坏");
        check("旧：护甲效率仍是 0 / 0.60 / 1.0",
                close(RangerEffects.armorEfficiency(extreme), 0.0D)
                        && close(RangerEffects.armorEfficiency(swift), 0.60D)
                        && close(RangerEffects.armorEfficiency(none), 1.0D), "护甲效率被改坏");
        check("旧：受伤 / 输出倍率仍是 ×2 / ×2 / ×1",
                close(RangerEffects.damageTakenMultiplier(extreme), 2.0D)
                        && close(RangerEffects.damageDealtMultiplier(extreme), 2.0D)
                        && close(RangerEffects.damageDealtMultiplier(swift), 1.0D), "倍率被改坏");
        check("旧：增伤基准倍率仍是 1.5 / 2.0",
                close(RangerEffects.dodgeBuffMultiplier(false), 1.5D)
                        && close(RangerEffects.dodgeBuffMultiplier(true), 2.0D), "增伤倍率被改坏");
        check("旧：额外箭仍是 0 / 1 / 2",
                RangerEffects.extraArrows(extreme, true) == 0
                        && RangerEffects.extraArrows(swift, false) == 1
                        && RangerEffects.extraArrows(swift, true) == 2, "额外箭数被改坏");
        check("旧：额外箭合并仍取较大值并封顶 2",
                RangerEffects.mergeExtraArrows(1, 2) == 2
                        && RangerEffects.mergeExtraArrows(2, 3) == 2, "合并规则被改坏");
        check("旧：增伤过期后回到 ×1.0",
                close(RangerEffects.activeBuffMultiplier(extreme, true, 201L, 200L), 1.0D),
                "过期判定被改坏");
        check("旧：截止刻合并仍取较晚者",
                RangerEffects.buffUntilAfter(200L, 100L, 150L) == 200L
                        && RangerEffects.buffUntilAfter(50L, 100L, 150L) == 150L, "截止刻被改坏");
        check("旧：窗口仍 10 / 20 tick（基准 / 迅捷翻倍）",
                RangerEffects.dodgeWindowTicks(none) == 10
                        && RangerEffects.dodgeWindowTicks(swift) == 20, "窗口被改坏");
        check("旧：基准增伤时长常量仍是 100（P2-2 只新增 160，不改旧值）",
                RangerEffects.DODGE_BUFF_DURATION_TICKS == 100,
                String.valueOf(RangerEffects.DODGE_BUFF_DURATION_TICKS));
        check("旧：额外箭硬上限仍是 2",
                RangerEffects.MAX_EXTRA_ARROWS == 2,
                String.valueOf(RangerEffects.MAX_EXTRA_ARROWS));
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
