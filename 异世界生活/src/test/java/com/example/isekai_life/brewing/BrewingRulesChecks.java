package com.example.isekai_life.brewing;

import com.example.isekai_life.profession.AlchemistRules;

import java.util.Locale;

/**
 * 炼药规则与炼药师熟练度的纯数学断言。
 *
 * <h2>这组断言为什么值得写</h2>
 * 炼药锅的判定全是「几个整数比大小」，而它们错了都<b>不会崩</b>，只会在实机上表现为
 * 玩家莫名其妙投不进去、或者投进去白扣材料：
 * <ul>
 *   <li><b>容量算错</b>：一种药力剂能投五剂材料，多效果药水直接变成免费；</li>
 *   <li><b>阶段判定写反</b>：先投药效剂再补药力剂，容量就成了可以事后追平的资源；</li>
 *   <li><b>拒绝原因指错</b>：明明容量满了却提示「先投药力剂」，玩家会去补一颗然后被同样的提示卡住；</li>
 *   <li><b>产量曲线边界错</b>：Lv3 少一瓶或多一瓶，玩家算不出要练到几级。</li>
 * </ul>
 *
 * <p>本版的关键变化：容量按<b>药力剂种类数</b>算（同一种只能投一次），天赋再给固定加成。
 * 所以这里所有容量断言都带第三个参数 {@code talentBonus}。</p>
 *
 * <p>本类不碰 Minecraft：{@link BrewingRules} 与 {@link AlchemistRules} 都没有 import 任何 MC 类，
 * 所以能挂在 {@code gradlew selfCheck} 上跑（本工程路径含中文，Gradle test worker 起不来）。</p>
 */
public final class BrewingRulesChecks {

    private static int failures;
    private static int total;

    private BrewingRulesChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkCapacity();
        checkStageOrder();
        checkCapacityLimit();
        checkRejectKeys();
        checkBrewGate();
        checkEnhanceClassification();
        checkModifiers();
        checkDisplayLevel();
        checkYield();
        checkAlchemistLevels();
        checkAlchemistXp();

        System.out.println(String.format(Locale.ROOT,
                "BREWCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 容量
    // ------------------------------------------------------------------

    private static void checkCapacity() {
        check("没有药力剂就没有容量", BrewingRules.capacity(0, 4, 0) == 0,
                String.valueOf(BrewingRules.capacity(0, 4, 0)));
        check("1 种药力剂 × 4 = 容量 4", BrewingRules.capacity(1, 4, 0) == 4,
                String.valueOf(BrewingRules.capacity(1, 4, 0)));
        check("3 种药力剂 × 4 = 容量 12", BrewingRules.capacity(3, 4, 0) == 12,
                String.valueOf(BrewingRules.capacity(3, 4, 0)));
        check("超过 4 种按 4 种算（硬上限）", BrewingRules.capacity(9, 4, 0) == 16,
                String.valueOf(BrewingRules.capacity(9, 4, 0)));
        check("负数按 0 报", BrewingRules.capacity(-3, 4, 0) == 0,
                String.valueOf(BrewingRules.capacity(-3, 4, 0)));
        check("每种容量下限 1（配置写成 0 也不会除零）", BrewingRules.capacity(2, 0, 0) == 2,
                String.valueOf(BrewingRules.capacity(2, 0, 0)));
        check("天赋加成直接加在总数上", BrewingRules.capacity(1, 4, 2) == 6,
                String.valueOf(BrewingRules.capacity(1, 4, 2)));

        check("占用 = 药效 + 增强", BrewingRules.used(2, 1) == 3, String.valueOf(BrewingRules.used(2, 1)));
        check("剩余容量 = 容量 - 占用", BrewingRules.remaining(6, 1, 1) == 4,
                String.valueOf(BrewingRules.remaining(6, 1, 1)));
        check("占用超过容量时剩余按 0 报（不返回负数）",
                BrewingRules.remaining(2, 3, 0) == 0,
                String.valueOf(BrewingRules.remaining(2, 3, 0)));
    }

    // ------------------------------------------------------------------
    // 阶段顺序
    // ------------------------------------------------------------------

    private static void checkStageOrder() {
        check("空锅可以投药力剂",
                BrewingRules.canInsert(BrewingStage.POWER, 0, 0, 0, 0, 4), "");

        check("有药力剂后可以投药效剂",
                BrewingRules.canInsert(BrewingStage.EFFECT, 1, 0, 0, 4, 4), "");
        check("没有药力剂时不能投药效剂",
                !BrewingRules.canInsert(BrewingStage.EFFECT, 0, 0, 0, 0, 4), "");

        check("投过药效剂之后不能再补药力剂（容量不能事后追平）",
                !BrewingRules.canInsert(BrewingStage.POWER, 1, 1, 0, 4, 4), "");
        check("投过增强剂之后也不能再补药力剂",
                !BrewingRules.canInsert(BrewingStage.POWER, 1, 1, 1, 4, 4), "");

        check("有药效剂后可以投增强剂",
                BrewingRules.canInsert(BrewingStage.ENHANCE, 1, 1, 0, 4, 4), "");
        check("没有药效剂时不能投增强剂（没有东西可强化）",
                !BrewingRules.canInsert(BrewingStage.ENHANCE, 1, 0, 0, 4, 4), "");

        // 设计承诺：1 种药力剂（4 容量）够「2 药效 + 2 增强」
        check("4 容量够投 2 药效 + 2 增强",
                BrewingRules.canInsert(BrewingStage.ENHANCE, 1, 2, 1, 4, 4), "");
        check("4 容量不够投 3 药效 + 2 增强",
                !BrewingRules.canInsert(BrewingStage.ENHANCE, 1, 3, 1, 4, 4), "");
    }

    // ------------------------------------------------------------------
    // 上限
    // ------------------------------------------------------------------

    private static void checkCapacityLimit() {
        check("药力剂种类到 4 就不能再加",
                !BrewingRules.canInsert(BrewingStage.POWER,
                        BrewingRules.MAX_POWER_AGENTS, 0, 0, 16, 4), "");
        check("3 种药力剂时还能加第 4 种",
                BrewingRules.canInsert(BrewingStage.POWER,
                        BrewingRules.MAX_POWER_AGENTS - 1, 0, 0, 12, 4), "");
        check("药效剂到上限就不能再加",
                !BrewingRules.canInsert(BrewingStage.EFFECT, 4, BrewingRules.MAX_EFFECT_AGENTS, 0, 16, 4), "");
        check("容量够时第 4 条药效仍然可以投",
                BrewingRules.canInsert(BrewingStage.EFFECT, 4,
                        BrewingRules.MAX_EFFECT_AGENTS - 1, 0, 16, 4), "");
        check("容量满了之后增强剂也投不进",
                !BrewingRules.canInsert(BrewingStage.ENHANCE, 1, 2, 2, 4, 4), "");
        check("天赋 +1 药效上限后第 5 条可以投",
                BrewingRules.canInsert(BrewingStage.EFFECT, 2, 4, 0, 8, 5), "");
    }

    // ------------------------------------------------------------------
    // 拒绝原因
    // ------------------------------------------------------------------

    private static void checkRejectKeys() {
        check("能投时没有拒绝原因",
                BrewingRules.rejectKey(BrewingStage.EFFECT, 1, 0, 0, 4, 4) == null, "");
        check("没有药力剂 → need_power",
                "isekai.message.brewing.need_power".equals(
                        BrewingRules.rejectKey(BrewingStage.EFFECT, 0, 0, 0, 0, 4)),
                String.valueOf(BrewingRules.rejectKey(BrewingStage.EFFECT, 0, 0, 0, 0, 4)));
        check("没有药效剂 → need_effect",
                "isekai.message.brewing.need_effect".equals(
                        BrewingRules.rejectKey(BrewingStage.ENHANCE, 1, 0, 0, 4, 4)),
                String.valueOf(BrewingRules.rejectKey(BrewingStage.ENHANCE, 1, 0, 0, 4, 4)));
        // 占用已满但药效条数没到上限：这时必须报容量，而不是报「药效到上限」——
        // 否则玩家会以为「少一条效果就能投」，实际是容量问题
        check("占用满但药效没到上限 → capacity_full",
                "isekai.message.brewing.capacity_full".equals(
                        BrewingRules.rejectKey(BrewingStage.EFFECT, 1, 2, 2, 4, 4)),
                String.valueOf(BrewingRules.rejectKey(BrewingStage.EFFECT, 1, 2, 2, 4, 4)));
        check("药力剂到顶 → power_limit",
                "isekai.message.brewing.power_limit".equals(
                        BrewingRules.rejectKey(BrewingStage.POWER,
                                BrewingRules.MAX_POWER_AGENTS, 0, 0, 16, 4)),
                String.valueOf(BrewingRules.rejectKey(BrewingStage.POWER,
                        BrewingRules.MAX_POWER_AGENTS, 0, 0, 16, 4)));
        check("药效阶段已过 → stage_closed_power",
                "isekai.message.brewing.stage_closed_power".equals(
                        BrewingRules.rejectKey(BrewingStage.POWER, 1, 1, 0, 4, 4)),
                String.valueOf(BrewingRules.rejectKey(BrewingStage.POWER, 1, 1, 0, 4, 4)));
        check("药效到上限 → effect_limit",
                "isekai.message.brewing.effect_limit".equals(
                        BrewingRules.rejectKey(BrewingStage.EFFECT, 4,
                                BrewingRules.MAX_EFFECT_AGENTS, 0, 16, 4)),
                String.valueOf(BrewingRules.rejectKey(BrewingStage.EFFECT, 4,
                        BrewingRules.MAX_EFFECT_AGENTS, 0, 16, 4)));
    }

    // ------------------------------------------------------------------
    // 起锅门槛
    // ------------------------------------------------------------------

    private static void checkBrewGate() {
        check("空锅不能起锅", !BrewingRules.canBrew(0, 0), "");
        check("只有药力剂不能起锅（会得到一瓶白水）", !BrewingRules.canBrew(1, 0), "");
        check("只有药效剂不能起锅（没有容量）", !BrewingRules.canBrew(0, 1), "");
        check("1 药力 + 1 药效可以起锅", BrewingRules.canBrew(1, 1), "");
    }

    /**
     * 增强剂语义反推（{@link BrewingRules#classifyEnhance}）。
     *
     * <p>这一组是 2026-11-25 那次线上问题的回归测试：原版「强效」药水在等级 +1 的同时
     * <b>时长减半</b>（力量 3:00 I → 1:30 II），旧实现要求「只变等级、时长不变」，
     * 于是萤石粉在扫描时被判成「不是增强剂」，玩家投进去只得到「不能投入炼药锅」。</p>
     */
    private static void checkEnhanceClassification() {
        check("萤石：等级 +1 且时长减半 → 强化（本次修复的核心）",
                BrewingRules.classifyEnhance(0, 3600, 1, 1800) == BrewingRules.EnhanceKind.AMPLIFY,
                String.valueOf(BrewingRules.classifyEnhance(0, 3600, 1, 1800)));
        check("萤石（恢复类）：等级 +1、时长减半 → 强化",
                BrewingRules.classifyEnhance(0, 900, 1, 450) == BrewingRules.EnhanceKind.AMPLIFY,
                String.valueOf(BrewingRules.classifyEnhance(0, 900, 1, 450)));
        check("红石：等级不变、时长变长 → 延长",
                BrewingRules.classifyEnhance(0, 3600, 0, 9600) == BrewingRules.EnhanceKind.EXTEND,
                String.valueOf(BrewingRules.classifyEnhance(0, 3600, 0, 9600)));
        check("等级与时长都没变 → 不是增强剂（喷溅/滞留）",
                BrewingRules.classifyEnhance(0, 3600, 0, 3600) == null,
                String.valueOf(BrewingRules.classifyEnhance(0, 3600, 0, 3600)));
        check("等级下降 → 不是增强剂",
                BrewingRules.classifyEnhance(1, 1800, 0, 3600) == null,
                String.valueOf(BrewingRules.classifyEnhance(1, 1800, 0, 3600)));
        check("只缩短时长 → 不是增强剂",
                BrewingRules.classifyEnhance(0, 3600, 0, 1800) == null,
                String.valueOf(BrewingRules.classifyEnhance(0, 3600, 0, 1800)));
        check("强化优先于延长（两者同时满足时按强化）",
                BrewingRules.classifyEnhance(0, 100, 1, 200) == BrewingRules.EnhanceKind.AMPLIFY,
                String.valueOf(BrewingRules.classifyEnhance(0, 100, 1, 200)));
    }

    /**
     * 修饰剂（火药 / 龙息 / 发酵蜘蛛眼）的规则。
     *
     * <p>三条硬规则：占容量、药力剂阶段在投修饰剂后关闭、龙息必须先有喷溅。
     * 第三条是原版语义（龙息只对喷溅药水有配方），提前拦住比「投进去了、装出来还是普通瓶」好。</p>
     */
    private static void checkModifiers() {
        check("火药可以直接投（不需要任何前置）",
                BrewingRules.canApplyModifier(BrewingRules.ModifierKind.SPLASH), "");
        check("龙息可以直接投（一锅多效果里不必先投火药）",
                BrewingRules.canApplyModifier(BrewingRules.ModifierKind.LINGERING), "");
        check("转化剂（发酵蜘蛛眼）可以直接投",
                BrewingRules.canApplyModifier(BrewingRules.ModifierKind.CORRUPT), "");
        check("未知修饰剂不能投", !BrewingRules.canApplyModifier(null), "");
        check("已修习修饰剂不会因为「没有喷溅」被拒",
                BrewingRules.canApplyModifier(BrewingRules.ModifierKind.LINGERING), "");

        check("修饰剂占一格容量（used 三参）",
                BrewingRules.used(1, 0, 1) == 2, String.valueOf(BrewingRules.used(1, 0, 1)));
        check("修饰剂占用之后容量满则药效剂投不进",
                !BrewingRules.canInsert(BrewingStage.EFFECT, 1, 1, 0, 1, 2, 4), "");
        check("修饰剂占用之后容量满则增强剂投不进",
                !BrewingRules.canInsert(BrewingStage.ENHANCE, 1, 1, 0, 1, 2, 4), "");
        check("投了修饰剂之后不能再补药力剂",
                !BrewingRules.canInsert(BrewingStage.POWER, 1, 0, 0, 1, 4, 4), "");
        check("有药效之后修饰剂可以投（第三阶段）",
                BrewingRules.canInsert(BrewingStage.MODIFIER, 1, 1, 0, 0, 4, 4), "");
        check("没有药效时修饰剂投不进",
                !BrewingRules.canInsert(BrewingStage.MODIFIER, 1, 0, 0, 0, 4, 4), "");
    }

    /**
     * 水面档位：一桶水 = 3 档；总瓶数超过 3 时每瓶「等量」降低（按比例），向上取整。
     */
    private static void checkDisplayLevel() {
        check("3 瓶锅装 0 瓶 → 满水", BrewingRules.displayLevel(3, 0) == 3,
                String.valueOf(BrewingRules.displayLevel(3, 0)));
        check("3 瓶锅装 1 瓶 → 2 档", BrewingRules.displayLevel(3, 1) == 2,
                String.valueOf(BrewingRules.displayLevel(3, 1)));
        check("3 瓶锅装 2 瓶 → 1 档", BrewingRules.displayLevel(3, 2) == 1,
                String.valueOf(BrewingRules.displayLevel(3, 2)));
        check("3 瓶锅装完 → 0 档", BrewingRules.displayLevel(3, 3) == 0,
                String.valueOf(BrewingRules.displayLevel(3, 3)));

        check("6 瓶锅装 0 瓶 → 满水", BrewingRules.displayLevel(6, 0) == 3,
                String.valueOf(BrewingRules.displayLevel(6, 0)));
        check("6 瓶锅装 3 瓶 → 2 档（每瓶半档）", BrewingRules.displayLevel(6, 3) == 2,
                String.valueOf(BrewingRules.displayLevel(6, 3)));
        check("6 瓶锅装 5 瓶 → 至少 1 档（不出现显示空了还能舀）", BrewingRules.displayLevel(6, 5) == 1,
                String.valueOf(BrewingRules.displayLevel(6, 5)));
        check("6 瓶锅装完 → 0 档", BrewingRules.displayLevel(6, 6) == 0,
                String.valueOf(BrewingRules.displayLevel(6, 6)));

        check("5 瓶锅装 4 瓶 → 至少 1 档", BrewingRules.displayLevel(5, 4) == 1,
                String.valueOf(BrewingRules.displayLevel(5, 4)));
        check("超量服用（served > servings）按 0 报", BrewingRules.displayLevel(3, 9) == 0,
                String.valueOf(BrewingRules.displayLevel(3, 9)));
        check("负的已装数按 0 处理（= 满水，不会算出负水位）", BrewingRules.displayLevel(3, -2) == 3,
                String.valueOf(BrewingRules.displayLevel(3, -2)));
    }

    private static void checkYield() {
        check("Lv1 一锅 3 瓶（与原版酿造台一致）", BrewingRules.potionsPerBrew(1, 0) == 3,
                String.valueOf(BrewingRules.potionsPerBrew(1, 0)));
        check("Lv2 仍是 3 瓶（升级的回报从 Lv3 开始）", BrewingRules.potionsPerBrew(2, 0) == 3,
                String.valueOf(BrewingRules.potionsPerBrew(2, 0)));
        check("Lv3 起 4 瓶", BrewingRules.potionsPerBrew(3, 0) == 4,
                String.valueOf(BrewingRules.potionsPerBrew(3, 0)));
        check("Lv5 仍是 4 瓶", BrewingRules.potionsPerBrew(5, 0) == 4,
                String.valueOf(BrewingRules.potionsPerBrew(5, 0)));
        check("Lv6 起 5 瓶", BrewingRules.potionsPerBrew(6, 0) == 5,
                String.valueOf(BrewingRules.potionsPerBrew(6, 0)));
        check("满级 5 瓶封顶", BrewingRules.potionsPerBrew(99, 0) == 5,
                String.valueOf(BrewingRules.potionsPerBrew(99, 0)));
        check("「一锅双成」天赋 +1 瓶", BrewingRules.potionsPerBrew(1, 1) == 4,
                String.valueOf(BrewingRules.potionsPerBrew(1, 1)));
        check("天赋与等级叠加", BrewingRules.potionsPerBrew(6, 1) == 6,
                String.valueOf(BrewingRules.potionsPerBrew(6, 1)));
    }

    // ------------------------------------------------------------------
    // 炼药师熟练度
    // ------------------------------------------------------------------

    private static void checkAlchemistLevels() {
        check("0 经验是 Lv1", AlchemistRules.levelForXp(0) == 1,
                String.valueOf(AlchemistRules.levelForXp(0)));
        check("119 经验仍是 Lv1", AlchemistRules.levelForXp(119) == 1,
                String.valueOf(AlchemistRules.levelForXp(119)));
        check("120 经验升到 Lv2", AlchemistRules.levelForXp(120) == 2,
                String.valueOf(AlchemistRules.levelForXp(120)));
        check("320 经验升到 Lv3", AlchemistRules.levelForXp(320) == 3,
                String.valueOf(AlchemistRules.levelForXp(320)));
        check("溢出经验不会越级（4800 正好 Lv9）", AlchemistRules.levelForXp(4800) == 9,
                String.valueOf(AlchemistRules.levelForXp(4800)));
        check("超过满级所需仍是最高级", AlchemistRules.levelForXp(999999) == AlchemistRules.maxLevel(),
                String.valueOf(AlchemistRules.levelForXp(999999)));
        check("负数经验按 Lv1", AlchemistRules.levelForXp(-50) == 1,
                String.valueOf(AlchemistRules.levelForXp(-50)));

        check("Lv1 距下一级 120", AlchemistRules.xpToNextLevel(0) == 120,
                String.valueOf(AlchemistRules.xpToNextLevel(0)));
        check("Lv2 距下一级 200", AlchemistRules.xpToNextLevel(120) == 200,
                String.valueOf(AlchemistRules.xpToNextLevel(120)));
        check("满级距下一级 0", AlchemistRules.xpToNextLevel(4800) == 0,
                String.valueOf(AlchemistRules.xpToNextLevel(4800)));

        check("Lv1 区间下限 0", AlchemistRules.levelFloorXp(1) == 0,
                String.valueOf(AlchemistRules.levelFloorXp(1)));
        check("Lv2 区间下限 120", AlchemistRules.levelFloorXp(2) == 120,
                String.valueOf(AlchemistRules.levelFloorXp(2)));
        check("Lv2 区间上限 320", AlchemistRules.levelCeilXp(2) == 320,
                String.valueOf(AlchemistRules.levelCeilXp(2)));
        check("满级区间上下限相等（界面据此画满条）",
                AlchemistRules.levelCeilXp(AlchemistRules.maxLevel())
                        == AlchemistRules.levelFloorXp(AlchemistRules.maxLevel()), "");
    }

    private static void checkAlchemistXp() {
        check("单效果炼制 = 8 + 4 = 12 点", AlchemistRules.xpForBrew(1, 0) == 12,
                String.valueOf(AlchemistRules.xpForBrew(1, 0)));
        check("双效果 + 1 增强 = 8 + 8 + 3 = 19 点", AlchemistRules.xpForBrew(2, 1) == 19,
                String.valueOf(AlchemistRules.xpForBrew(2, 1)));
        check("三效果 + 2 增强 = 8 + 12 + 6 = 26 点", AlchemistRules.xpForBrew(3, 2) == 26,
                String.valueOf(AlchemistRules.xpForBrew(3, 2)));
        check("负数按 0 处理（不会倒扣）", AlchemistRules.xpForBrew(-1, -1) == 8,
                String.valueOf(AlchemistRules.xpForBrew(-1, -1)));

        check("满级后加经验仍是满级", AlchemistRules.levelAfter(4800, 999) == 9,
                String.valueOf(AlchemistRules.levelAfter(4800, 999)));
        check("差 1 点到 Lv2 时加 1 点刚好升",
                AlchemistRules.levelAfter(119, 1) == 2,
                String.valueOf(AlchemistRules.levelAfter(119, 1)));
        check("差 2 点到 Lv2 时加 1 点不升",
                AlchemistRules.levelAfter(118, 1) == 1,
                String.valueOf(AlchemistRules.levelAfter(118, 1)));

        // 十次单效果炼制刚好升到 Lv2：这是「第一次做多效果药水之前就能看到等级动一下」的承诺
        int xp = 0;
        for (int i = 0; i < 10; i++) {
            xp += AlchemistRules.xpForBrew(1, 0);
        }
        check("10 次单效果炼制升到 Lv2", AlchemistRules.levelForXp(xp) == 2,
                xp + " xp -> Lv" + AlchemistRules.levelForXp(xp));
    }

    // ------------------------------------------------------------------

    private static void check(String name, boolean ok, String detail) {
        total++;
        if (!ok) {
            failures++;
            System.out.println("  FAIL " + name + (detail.isEmpty() ? "" : "  ← " + detail));
        }
    }
}
