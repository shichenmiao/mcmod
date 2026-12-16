package com.example.isekai_life.profession;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 炼药师天赋树的结构、点数、级联遗忘、加成汇总与资源断言。
 *
 * <h2>为什么这些必须写成断言</h2>
 * 天赋的错法都很安静，玩家只会觉得「点了没反应 / 白花点」：
 * <ul>
 *   <li><b>点数算错</b>：升到 Lv9 点不满全树，或者 Lv2 就够点满；</li>
 *   <li><b>遗忘不级联</b>：退掉根节点之后，后继还挂在「已学」里，加成继续生效；</li>
 *   <li><b>加成汇总重复计数</b>：同一个节点既算时长又算经验，实际效果和 tooltip 不符；</li>
 *   <li><b>图标/翻译缺失</b>：界面上是一张紫黑格子和一串 key——只有进游戏才看得见，那时已经打包发布了。</li>
 * </ul>
 *
 * <p>本类不碰 Minecraft（天赋枚举与规则都是纯 Java），图标与翻译走 classpath 读文件，
 * 所以能挂在 {@code gradlew selfCheck} 上跑。</p>
 */
public final class AlchemistTalentChecks {

    private static final String ASSET_ROOT = "/assets/isekai_life/";
    private static final String LANG_PATH = ASSET_ROOT + "lang/zh_cn.json";

    private static int failures;
    private static int total;

    private AlchemistTalentChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkStructure();
        checkPoints();
        checkLearnStates();
        checkForgetCascade();
        checkBonuses();
        checkAssets();

        System.out.println(String.format(Locale.ROOT,
                "TALENTCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 结构
    // ------------------------------------------------------------------

    private static void checkStructure() {
        AlchemistTalent[] all = AlchemistTalent.catalog();
        check("天赋树非空", all.length > 0, String.valueOf(all.length));
        check("首期 5 个节点", all.length == 5, String.valueOf(all.length));

        int roots = 0;
        Set<String> ids = new HashSet<>();
        for (AlchemistTalent talent : all) {
            if (talent.requiredId() == null) {
                roots++;
            }
            check("id 唯一：" + talent.id(), ids.add(talent.id()), talent.id());
            check("id 与翻译键/图标名一致：" + talent.id(),
                    talent.nameKey().equals("isekai.talent." + talent.id())
                            && talent.iconPath().equals("textures/gui/talent_" + talent.id() + ".png"),
                    talent.nameKey() + " / " + talent.iconPath());
            check("费用为正：" + talent.id(), talent.cost() > 0, String.valueOf(talent.cost()));
            check("列在 0..2：" + talent.id(), talent.column() >= 0 && talent.column() <= 2,
                    String.valueOf(talent.column()));
            check("行在 0..2：" + talent.id(), talent.row() >= 0 && talent.row() <= 2,
                    String.valueOf(talent.row()));
            if (talent.requiredId() != null) {
                check("前置存在：" + talent.id(), AlchemistTalent.byId(talent.requiredId()) != null,
                        talent.requiredId());
                check("前置不是自己：" + talent.id(), !talent.id().equals(talent.requiredId()),
                        talent.requiredId());
            }
        }
        check("有且只有一个根节点", roots == 1, String.valueOf(roots));

        // 位置不能重叠：两个节点画在同一个格子里，界面会互相盖住
        Set<String> cells = new HashSet<>();
        for (AlchemistTalent talent : all) {
            check("格子不重复：" + talent.id(),
                    cells.add(talent.column() + "," + talent.row()),
                    talent.column() + "," + talent.row());
        }

        int totalCost = 0;
        for (AlchemistTalent talent : all) {
            totalCost += talent.cost();
        }
        check("全树总花费 7 点", totalCost == 7, String.valueOf(totalCost));
        check("满级（Lv9）点数刚好够点满全树",
                AlchemistTalentRules.earnedPoints(AlchemistRules.maxLevel()) >= totalCost,
                AlchemistTalentRules.earnedPoints(AlchemistRules.maxLevel()) + " / " + totalCost);
        check("Lv8 就能点满（给一级余量）",
                AlchemistTalentRules.earnedPoints(8) >= totalCost,
                AlchemistTalentRules.earnedPoints(8) + " / " + totalCost);
    }

    // ------------------------------------------------------------------
    // 点数
    // ------------------------------------------------------------------

    private static void checkPoints() {
        check("Lv1 没有天赋点", AlchemistTalentRules.earnedPoints(1) == 0,
                String.valueOf(AlchemistTalentRules.earnedPoints(1)));
        check("Lv2 给 1 点", AlchemistTalentRules.earnedPoints(2) == 1,
                String.valueOf(AlchemistTalentRules.earnedPoints(2)));
        check("Lv5 给 4 点", AlchemistTalentRules.earnedPoints(5) == 4,
                String.valueOf(AlchemistTalentRules.earnedPoints(5)));
        check("负等级按 0 点", AlchemistTalentRules.earnedPoints(-3) == 0,
                String.valueOf(AlchemistTalentRules.earnedPoints(-3)));

        Set<String> learned = new LinkedHashSet<>();
        learned.add(AlchemistTalent.ROOT.id());
        check("已花点数 = 已学节点费用之和", AlchemistTalentRules.spent(learned) == 1,
                String.valueOf(AlchemistTalentRules.spent(learned)));
        check("可用点数 = 累计 - 已花", AlchemistTalentRules.availablePoints(3, learned) == 1,
                String.valueOf(AlchemistTalentRules.availablePoints(3, learned)));
        check("点数不会被花成负数", AlchemistTalentRules.availablePoints(1, learned) == 0,
                String.valueOf(AlchemistTalentRules.availablePoints(1, learned)));

        learned.add("not_a_talent");
        check("脏 id 不吞点数（认不出来的不计费）",
                AlchemistTalentRules.spent(learned) == 1,
                String.valueOf(AlchemistTalentRules.spent(learned)));
    }

    // ------------------------------------------------------------------
    // 学习判定
    // ------------------------------------------------------------------

    private static void checkLearnStates() {
        Set<String> empty = new LinkedHashSet<>();

        check("Lv1 学根节点：点数不足",
                AlchemistTalentRules.canLearn(AlchemistTalent.ROOT, 1, empty).state()
                        == AlchemistTalentRules.State.NO_POINTS,
                AlchemistTalentRules.canLearn(AlchemistTalent.ROOT, 1, empty).state().name());
        check("Lv2 学根节点：可学",
                AlchemistTalentRules.canLearn(AlchemistTalent.ROOT, 2, empty).learnable(), "");
        check("没学前置就想学子节点：锁住",
                AlchemistTalentRules.canLearn(AlchemistTalent.SWIFT_BREW, 9, empty).state()
                        == AlchemistTalentRules.State.LOCKED,
                AlchemistTalentRules.canLearn(AlchemistTalent.SWIFT_BREW, 9, empty).state().name());

        Set<String> rootOnly = new LinkedHashSet<>();
        rootOnly.add(AlchemistTalent.ROOT.id());
        check("学了根节点后子节点可学（点数够）",
                AlchemistTalentRules.canLearn(AlchemistTalent.SWIFT_BREW, 3, rootOnly).learnable(), "");
        check("点数不够时子节点不可学",
                AlchemistTalentRules.canLearn(AlchemistTalent.SWIFT_BREW, 2, rootOnly).state()
                        == AlchemistTalentRules.State.NO_POINTS,
                AlchemistTalentRules.canLearn(AlchemistTalent.SWIFT_BREW, 2, rootOnly).state().name());
        check("已学过 → 已学",
                AlchemistTalentRules.canLearn(AlchemistTalent.ROOT, 9, rootOnly).state()
                        == AlchemistTalentRules.State.LEARNED, "");
        check("未知节点不会崩", !AlchemistTalentRules.canLearn(null, 9, rootOnly).learnable(), "");
    }

    // ------------------------------------------------------------------
    // 遗忘级联
    // ------------------------------------------------------------------

    private static void checkForgetCascade() {
        Set<String> learned = new LinkedHashSet<>();
        learned.add(AlchemistTalent.ROOT.id());
        learned.add(AlchemistTalent.SWIFT_BREW.id());
        learned.add(AlchemistTalent.PHARMA_ASCENSION.id());
        learned.add(AlchemistTalent.BLADE_COATING.id());

        List<AlchemistTalent> plan = AlchemistTalentRules.forgetPlan(AlchemistTalent.ROOT, learned);
        check("遗忘根节点连带 4 个节点（自己 + 两条支线）", plan.size() == 4, String.valueOf(plan.size()));
        check("退款 = 1+1+2+1 = 5", AlchemistTalentRules.refund(plan) == 5,
                String.valueOf(AlchemistTalentRules.refund(plan)));

        List<AlchemistTalent> leafPlan = AlchemistTalentRules.forgetPlan(AlchemistTalent.BLADE_COATING, learned);
        check("遗忘叶子只退自己（+1）", leafPlan.size() == 1 && AlchemistTalentRules.refund(leafPlan) == 1,
                leafPlan.size() + " / " + AlchemistTalentRules.refund(leafPlan));

        List<AlchemistTalent> none = AlchemistTalentRules.forgetPlan(AlchemistTalent.VENOM_TEMPER, learned);
        check("没学过的节点遗忘计划为空", none.isEmpty(), String.valueOf(none.size()));

        // 级联之后的集合必须满足「后继 ⇒ 前置」
        Set<String> after = new LinkedHashSet<>(learned);
        for (AlchemistTalent talent : plan) {
            after.remove(talent.id());
        }
        check("级联遗忘后不再有孤立的后继", after.isEmpty(), after.toString());
    }

    // ------------------------------------------------------------------
    // 加成汇总
    // ------------------------------------------------------------------

    private static void checkBonuses() {
        Set<String> empty = new LinkedHashSet<>();
        check("没学天赋时没有容量加成", AlchemistTalentRules.capacityBonus(empty) == 0, "");
        check("向后兼容：没学天赋时时长倍率是 1.0", AlchemistTalentRules.durationMultiplier(empty) == 1.0D, "");
        check("向后兼容：没学天赋时经验倍率是 1.0", AlchemistTalentRules.xpMultiplier(empty) == 1.0D, "");
        check("没学天赋时没有产量加成", AlchemistTalentRules.yieldBonus(empty) == 0, "");
        check("没学天赋时没有药效上限加成", AlchemistTalentRules.effectLimitBonus(empty) == 0, "");
        check("没学天赋时饮速加成为 0", AlchemistTalentRules.drinkSpeedBonus(empty) == 0.0D, "");
        check("没学天赋时刃油倍率是 1.0", AlchemistTalentRules.oilChargesMultiplier(empty) == 1.0D, "");
        check("没学天赋时刃油层数是 1", AlchemistTalentRules.maxOilLayers(empty) == 1, "");
        check("没学天赋时不解锁稳定剂与刃油",
                !AlchemistTalentRules.unlocksStabilizerAndOil(empty), "");

        Set<String> rootOnly = new LinkedHashSet<>();
        rootOnly.add(AlchemistTalent.ROOT.id());
        check("本草初识：容量 +2", AlchemistTalentRules.capacityBonus(rootOnly) == 2,
                String.valueOf(AlchemistTalentRules.capacityBonus(rootOnly)));
        check("本草初识：解锁稳定剂与刃油配方",
                AlchemistTalentRules.unlocksStabilizerAndOil(rootOnly), "");
        check("本草初识：尚未解锁秘药水晶瓶",
                !AlchemistTalentRules.unlocksElixirVial(rootOnly), "");

        Set<String> upper = new LinkedHashSet<>();
        upper.add(AlchemistTalent.ROOT.id());
        upper.add(AlchemistTalent.SWIFT_BREW.id());
        upper.add(AlchemistTalent.PHARMA_ASCENSION.id());
        check("疾饮调配：饮速 +25%",
                Math.abs(AlchemistTalentRules.drinkSpeedBonus(upper) - 0.25D) < 1e-9,
                String.valueOf(AlchemistTalentRules.drinkSpeedBonus(upper)));
        check("疾饮调配：解锁秘药水晶瓶",
                AlchemistTalentRules.unlocksElixirVial(upper), "");
        check("药理升华：正面效果等级 +1",
                AlchemistTalentRules.positiveAmplifierBonus(upper) == 1,
                String.valueOf(AlchemistTalentRules.positiveAmplifierBonus(upper)));
        check("药理升华：稀释惩罚减半",
                AlchemistTalentRules.dilutionHalved(upper), "");
        check("向后兼容：新树无时长节点，时长倍率仍为 1.0",
                Math.abs(AlchemistTalentRules.durationMultiplier(upper) - 1.0D) < 1e-9,
                String.valueOf(AlchemistTalentRules.durationMultiplier(upper)));
        check("向后兼容：新树无经验节点，经验倍率仍为 1.0",
                Math.abs(AlchemistTalentRules.xpMultiplier(upper) - 1.0D) < 1e-9,
                String.valueOf(AlchemistTalentRules.xpMultiplier(upper)));

        Set<String> lower = new LinkedHashSet<>();
        lower.add(AlchemistTalent.ROOT.id());
        lower.add(AlchemistTalent.BLADE_COATING.id());
        check("锋镝浸油：刃油次数 ×1.4",
                Math.abs(AlchemistTalentRules.oilChargesMultiplier(lower) - 1.4D) < 1e-9,
                String.valueOf(AlchemistTalentRules.oilChargesMultiplier(lower)));
        check("锋镝浸油：允许注入负面/转化效果",
                AlchemistTalentRules.allowNegativeOil(lower), "");
        check("锋镝浸油：刃油层数仍为 1",
                AlchemistTalentRules.maxOilLayers(lower) == 1,
                String.valueOf(AlchemistTalentRules.maxOilLayers(lower)));
        check("锋镝浸油：尚未免疫稀释",
                !AlchemistTalentRules.oilImmuneDilution(lower), "");

        Set<String> venom = new LinkedHashSet<>(lower);
        venom.add(AlchemistTalent.VENOM_TEMPER.id());
        check("百炼毒淬：熬制刃油免疫稀释",
                AlchemistTalentRules.oilImmuneDilution(venom), "");
        check("百炼毒淬：可同时涂 2 层不同刃油",
                AlchemistTalentRules.maxOilLayers(venom) == 2,
                String.valueOf(AlchemistTalentRules.maxOilLayers(venom)));
        check("百炼毒淬：完美格挡/重击双倍油效",
                AlchemistTalentRules.doubleOilOnParryOrCrit(venom), "");
    }

    // ------------------------------------------------------------------
    // 资源
    // ------------------------------------------------------------------

    private static void checkAssets() {
        String lang = readText(LANG_PATH);
        check("中文语言文件可读", lang != null && !lang.isEmpty(), LANG_PATH);

        Set<Integer> sizes = new HashSet<>();
        for (AlchemistTalent talent : AlchemistTalent.catalog()) {
            byte[] png = readBytes(ASSET_ROOT + talent.iconPath());
            check("图标存在：" + talent.id(), png != null, talent.iconPath());
            if (png == null) {
                continue;
            }
            check("图标是 PNG：" + talent.id(),
                    png.length > 8 && (png[0] & 0xFF) == 0x89 && png[1] == 'P',
                    "len=" + png.length);
            int width = readInt(png, 16);
            int height = readInt(png, 20);
            // 主职业图标统一 32×32；天赋复用同一套绘制，尺寸必须一致，否则卡片里会一大一小
            check("图标 32×32：" + talent.id(), width == 32 && height == 32, width + "×" + height);
            sizes.add(png.length);
        }
        check("五个天赋图标互不相同", sizes.size() == AlchemistTalent.catalog().length,
                sizes.size() + " 张不同");

        for (AlchemistTalent talent : AlchemistTalent.catalog()) {
            check("翻译存在：" + talent.nameKey(),
                    lang != null && lang.contains("\"" + talent.nameKey() + "\""), talent.nameKey());
            check("描述存在：" + talent.descKey(),
                    lang != null && lang.contains("\"" + talent.descKey() + "\""), talent.descKey());
        }
        for (String stateKey : new String[]{"learned", "available", "locked", "no_points"}) {
            String key = "isekai.screen.talent.state." + stateKey;
            check("状态翻译存在：" + key, lang != null && lang.contains("\"" + key + "\""), key);
        }

        List<String> missing = new ArrayList<>();
        for (String id : new String[]{"learned", "locked", "no_points", "unknown"}) {
            String key = "isekai.talent.reason." + id;
            if (lang == null || !lang.contains("\"" + key + "\"")) {
                missing.add(key);
            }
        }
        check("拒绝原因翻译齐全", missing.isEmpty(), missing.toString());
    }

    // ------------------------------------------------------------------

    private static byte[] readBytes(String resourcePath) {
        try (InputStream in = AlchemistTalentChecks.class.getResourceAsStream(resourcePath)) {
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

    private static int readInt(byte[] data, int offset) {
        if (data == null || data.length < offset + 4) {
            return -1;
        }
        return ((data[offset] & 0xFF) << 24) | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8) | (data[offset + 3] & 0xFF);
    }

    private static void check(String name, boolean ok, String detail) {
        total++;
        if (!ok) {
            failures++;
            System.out.println("  FAIL " + name + (detail.isEmpty() ? "" : "  ← " + detail));
        }
    }
}
