package com.example.isekai_life.profession;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 锻造师副职业的规则、天赋、印记上限与资源断言。
 *
 * <h2>为什么这些必须写成断言</h2>
 * 这一批的错法全部是「不报错、但玩家觉得坏了」：
 * <ul>
 *   <li><b>曲线接错职业</b>：锻造师套上炼药师的曲线，显示 4 级却按 1 级给收益；</li>
 *   <li><b>点数不够点满</b>：5 节点 7 点，Lv8 必须刚好花完，多一点少一点都说明费用写错了；</li>
 *   <li><b>天赋 id 跨职业重名</b>：存档存裸 id，重名会让反查命中别的树的节点；</li>
 *   <li><b>印记上限台阶错位</b>：Lv3 还是 1 级印记，玩家会以为升级没生效；</li>
 *   <li><b>图标/翻译缺失</b>：界面是紫黑格子和一串 key，只有进游戏才看得见。</li>
 * </ul>
 *
 * <p>本类不碰 Minecraft（规则与天赋都是纯 Java；图标与翻译走 classpath 读文件），
 * 所以能挂在 {@code gradlew selfCheck} 上跑。</p>
 */
public final class ForgesmithChecks {

    private static final String ASSET_ROOT = "/assets/isekai_life/";
    private static final String LANG_PATH = ASSET_ROOT + "lang/zh_cn.json";
    private static final int ICON_SIZE = 32;

    private static int failures;
    private static int total;

    private ForgesmithChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkProfessionGate();
        checkStructure();
        checkCurve();
        checkPoints();
        checkLearnStates();
        checkForgetCascade();
        checkBonuses();
        checkMarkCap();
        checkCrossProfessionIds();
        checkLayout();
        checkAssets();

        System.out.println(String.format(Locale.ROOT,
                "FORGECHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 职业目录（缺匠魂时隐藏）
    // ------------------------------------------------------------------

    private static void checkProfessionGate() {
        // 裸 JVM 默认「全部算在装」：目录里应当有 2 条真正的职业
        ProfessionModGate.reset();
        check("匠魂在装时副职业目录含锻造师",
                contains(Profession.catalog(), Profession.FORGESMITH), ids(Profession.catalog()));
        check("匠魂在装时目录包含铭文师且长度为 6", Profession.catalog().length == 6 && contains(Profession.catalog(), Profession.RUNESMITH),
                String.valueOf(Profession.catalog().length));
        check("锻造师可修习", Profession.FORGESMITH.isAvailable(),
                String.valueOf(Profession.FORGESMITH.isAvailable()));

        // 模拟匠魂缺失
        ProfessionModGate.install(id -> !"tconstruct".equals(id));
        check("缺匠魂时目录不含锻造师",
                !contains(Profession.catalog(), Profession.FORGESMITH), ids(Profession.catalog()));
        check("缺匠魂时锻造师不可修习", !Profession.FORGESMITH.isAvailable(),
                String.valueOf(Profession.FORGESMITH.isAvailable()));
        check("缺匠魂时锻造师被标记为隐藏", Profession.FORGESMITH.isHidden(),
                String.valueOf(Profession.FORGESMITH.isHidden()));
        check("缺匠魂时炼药师仍然可用", Profession.ALCHEMIST.isAvailable(),
                String.valueOf(Profession.ALCHEMIST.isAvailable()));
        // 复位，避免影响后面的断言与同进程内的其它检查
        ProfessionModGate.reset();
    }

    // ------------------------------------------------------------------
    // 结构
    // ------------------------------------------------------------------

    private static void checkStructure() {
        ForgesmithTalent[] all = ForgesmithTalent.catalog();
        check("天赋树 5 个节点", all.length == 5, String.valueOf(all.length));

        int roots = 0;
        Set<String> ids = new HashSet<>();
        for (ForgesmithTalent talent : all) {
            if (talent.requiredId() == null) {
                roots++;
            }
            check("id 唯一：" + talent.id(), ids.add(talent.id()), talent.id());
            check("id 带 forge_ 前缀：" + talent.id(), talent.id().startsWith("forge_"), talent.id());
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
                check("前置必须存在：" + talent.id(),
                        ForgesmithTalent.byId(talent.requiredId()) != null, talent.requiredId());
            }
        }
        check("恰好一个根节点", roots == 1, String.valueOf(roots));
    }

    // ------------------------------------------------------------------
    // 曲线
    // ------------------------------------------------------------------

    private static void checkCurve() {
        check("最高 9 级", ForgesmithRules.maxLevel() == 9,
                String.valueOf(ForgesmithRules.maxLevel()));
        check("0 经验是 Lv1", ForgesmithRules.levelForXp(0) == 1,
                String.valueOf(ForgesmithRules.levelForXp(0)));
        check("负经验也按 Lv1", ForgesmithRules.levelForXp(-50) == 1,
                String.valueOf(ForgesmithRules.levelForXp(-50)));
        check("满级经验对应 Lv9", ForgesmithRules.levelForXp(4800) == 9,
                String.valueOf(ForgesmithRules.levelForXp(4800)));
        check("差一点不满级", ForgesmithRules.levelForXp(4799) == 8,
                String.valueOf(ForgesmithRules.levelForXp(4799)));

        // 每一级的 floor <= xp < ceil，且 ceil 恰好是下一级的 floor
        for (int level = 1; level <= ForgesmithRules.maxLevel(); level++) {
            int floor = ForgesmithRules.levelFloorXp(level);
            int ceil = ForgesmithRules.levelCeilXp(level);
            check("Lv" + level + " 的进度区间不自相矛盾", floor <= ceil, floor + ".." + ceil);
            if (level < ForgesmithRules.maxLevel()) {
                check("Lv" + level + " 的上限等于 Lv" + (level + 1) + " 的下限",
                        ceil == ForgesmithRules.levelFloorXp(level + 1), ceil + " vs "
                                + ForgesmithRules.levelFloorXp(level + 1));
            } else {
                check("满级上限等于下限", floor == ceil, floor + ".." + ceil);
            }
            // 等级判定必须落在自己的区间里
            check("Lv" + level + " 的 floor 反查回本级",
                    ForgesmithRules.levelForXp(floor) == level,
                    floor + " -> " + ForgesmithRules.levelForXp(floor));
        }

        // 与炼药师同形：这是「换职业成本可比」的前提
        check("曲线与炼药师同长", ForgesmithRules.maxLevel() == AlchemistRules.maxLevel(),
                ForgesmithRules.maxLevel() + " vs " + AlchemistRules.maxLevel());
        check("满级经验与炼药师一致",
                ForgesmithRules.levelFloorXp(9) == AlchemistRules.levelFloorXp(9),
                ForgesmithRules.levelFloorXp(9) + " vs " + AlchemistRules.levelFloorXp(9));
    }

    // ------------------------------------------------------------------
    // 点数
    // ------------------------------------------------------------------

    private static void checkPoints() {
        List<ProfessionTalent> catalog = TalentCatalog.of(Profession.FORGESMITH);
        int totalCost = 0;
        for (ProfessionTalent talent : catalog) {
            totalCost += talent.cost();
        }
        check("全树总费用 7 点", totalCost == 7, String.valueOf(totalCost));
        check("Lv1 没有天赋点", TalentRules.earnedPoints(1) == 0,
                String.valueOf(TalentRules.earnedPoints(1)));
        check("Lv8 恰好点满", TalentRules.earnedPoints(8) == totalCost,
                TalentRules.earnedPoints(8) + " vs " + totalCost);
        check("Lv7 点不满", TalentRules.earnedPoints(7) < totalCost,
                TalentRules.earnedPoints(7) + " vs " + totalCost);
    }

    // ------------------------------------------------------------------
    // 学习态
    // ------------------------------------------------------------------

    private static void checkLearnStates() {
        List<ProfessionTalent> catalog = TalentCatalog.of(Profession.FORGESMITH);
        ForgesmithTalent root = ForgesmithTalent.APPRENTICE;
        ForgesmithTalent heart = ForgesmithTalent.HEART;

        check("Lv1 学不了根节点（没有点）",
                TalentRules.canLearn(root, 1, catalog, Set.of()).state() == TalentRules.State.NO_POINTS,
                String.valueOf(TalentRules.canLearn(root, 1, catalog, Set.of()).state()));
        check("Lv2 可以学根节点",
                TalentRules.canLearn(root, 2, catalog, Set.of()).learnable(), "");
        check("没学前置时炉心通明是锁定态",
                TalentRules.canLearn(heart, 9, catalog, Set.of()).state() == TalentRules.State.LOCKED,
                String.valueOf(TalentRules.canLearn(heart, 9, catalog, Set.of()).state()));

        Set<String> withRoot = new LinkedHashSet<>();
        withRoot.add(root.id());
        check("学过根节点后已学态正确",
                TalentRules.canLearn(root, 9, catalog, withRoot).state() == TalentRules.State.LEARNED,
                String.valueOf(TalentRules.canLearn(root, 9, catalog, withRoot).state()));

        // 炉心通明的前置是「节薪」，所以要先把节薪也学了才轮得到「点数不够」
        Set<String> withFuel = new LinkedHashSet<>(withRoot);
        withFuel.add(ForgesmithTalent.FUEL.id());
        check("前置齐了点不够时是 NO_POINTS",
                TalentRules.canLearn(heart, 4, catalog, withFuel).state() == TalentRules.State.NO_POINTS,
                String.valueOf(TalentRules.canLearn(heart, 4, catalog, withFuel).state()));
        check("Lv5 点数够时炉心通明可学",
                TalentRules.canLearn(heart, 5, catalog, withFuel).learnable(),
                String.valueOf(TalentRules.canLearn(heart, 5, catalog, withFuel).state()));

        // 脏 id 不吞点数
        Set<String> dirty = new LinkedHashSet<>(withRoot);
        dirty.add("tconstruct:not_a_talent");
        check("认不出来的 id 不计点数",
                TalentRules.spent(catalog, dirty) == TalentRules.spent(catalog, withRoot),
                TalentRules.spent(catalog, dirty) + " vs " + TalentRules.spent(catalog, withRoot));
    }

    // ------------------------------------------------------------------
    // 级联遗忘
    // ------------------------------------------------------------------

    private static void checkForgetCascade() {
        List<ProfessionTalent> catalog = TalentCatalog.of(Profession.FORGESMITH);
        Set<String> learned = new LinkedHashSet<>();
        learned.add(ForgesmithTalent.APPRENTICE.id());
        learned.add(ForgesmithTalent.FUEL.id());
        learned.add(ForgesmithTalent.HEART.id());

        List<ProfessionTalent> plan = TalentRules.forgetPlan(ForgesmithTalent.FUEL, catalog, learned);
        check("遗忘节薪会连带炉心通明", plan.size() == 2, String.valueOf(plan.size()));
        check("退款等于两个节点的费用", TalentRules.refund(plan)
                        == ForgesmithTalent.FUEL.cost() + ForgesmithTalent.HEART.cost(),
                String.valueOf(TalentRules.refund(plan)));
        check("没学过的节点遗忘计划为空",
                TalentRules.forgetPlan(ForgesmithTalent.MULTI, catalog, learned).isEmpty(), "");
    }

    // ------------------------------------------------------------------
    // 加成
    // ------------------------------------------------------------------

    private static void checkBonuses() {
        Set<String> none = Set.of();
        Set<String> full = Set.of(
                ForgesmithTalent.APPRENTICE.id(), ForgesmithTalent.FUEL.id(),
                ForgesmithTalent.HEART.id(), ForgesmithTalent.PATTERN.id(),
                ForgesmithTalent.MULTI.id());

        check("Lv1 无天赋时没有燃料节省", ForgesmithRules.fuelSavingPct(1, none) == 0,
                String.valueOf(ForgesmithRules.fuelSavingPct(1, none)));
        check("Lv9 基础燃料节省 20", ForgesmithRules.baseFuelSavingPct(9) == 20,
                String.valueOf(ForgesmithRules.baseFuelSavingPct(9)));
        check("Lv9 满天赋 20+20=40 被压到上限 35",
                ForgesmithRules.fuelSavingPct(9, full) == ForgesmithRules.FUEL_SAVING_CAP,
                String.valueOf(ForgesmithRules.fuelSavingPct(9, full)));
        check("燃料节省永不超过上限",
                ForgesmithRules.fuelSavingPct(99, full) <= ForgesmithRules.FUEL_SAVING_CAP,
                String.valueOf(ForgesmithRules.fuelSavingPct(99, full)));

        check("Lv1 无天赋无冷却缩减", ForgesmithRules.coolingPct(1, none) == 0,
                String.valueOf(ForgesmithRules.coolingPct(1, none)));
        check("学徒之手给 10% 冷却缩减", ForgesmithRules.coolingPct(1, Set.of("forge_apprentice")) == 10,
                String.valueOf(ForgesmithRules.coolingPct(1, Set.of("forge_apprentice"))));
        check("冷却缩减不超过上限",
                ForgesmithRules.coolingPct(9, full) <= ForgesmithRules.COOLING_CAP,
                String.valueOf(ForgesmithRules.coolingPct(9, full)));

        check("出液量 Lv6 起 10", ForgesmithRules.fluidPct(6, none) == 10,
                String.valueOf(ForgesmithRules.fluidPct(6, none)));
        check("出液量 Lv9 是 15", ForgesmithRules.fluidPct(9, none) == 15,
                String.valueOf(ForgesmithRules.fluidPct(9, none)));

        check("炉心通明给 25% 铸造熟练度",
                Math.abs(ForgesmithRules.xpMultiplier(Set.of("forge_heart")) - 1.25D) < 1e-9,
                String.valueOf(ForgesmithRules.xpMultiplier(Set.of("forge_heart"))));
        check("模具巧用 25% 概率", Math.abs(ForgesmithRules.patternSaveChance(Set.of("forge_pattern"))
                - 0.25D) < 1e-9, String.valueOf(ForgesmithRules.patternSaveChance(Set.of("forge_pattern"))));
        check("一模多铸 20% 概率", Math.abs(ForgesmithRules.extraCastChance(Set.of("forge_multi"))
                - 0.20D) < 1e-9, String.valueOf(ForgesmithRules.extraCastChance(Set.of("forge_multi"))));
        check("概率上限不超过 1", ForgesmithRules.extraCastChance(full) <= 1.0D,
                String.valueOf(ForgesmithRules.extraCastChance(full)));

        check("铸造经验随 tier 递增",
                ForgesmithRules.xpForCast(3) > ForgesmithRules.xpForCast(1),
                ForgesmithRules.xpForCast(3) + " vs " + ForgesmithRules.xpForCast(1));
        check("铸造经验非负", ForgesmithRules.xpForCast(-5) >= 0,
                String.valueOf(ForgesmithRules.xpForCast(-5)));
    }

    // ------------------------------------------------------------------
    // 印记上限
    // ------------------------------------------------------------------

    private static void checkMarkCap() {
        check("Lv1 印记 1 级", ForgesmithRules.markLevelCap(1) == 1,
                String.valueOf(ForgesmithRules.markLevelCap(1)));
        check("Lv2 印记 1 级", ForgesmithRules.markLevelCap(2) == 1,
                String.valueOf(ForgesmithRules.markLevelCap(2)));
        check("Lv3 印记 2 级", ForgesmithRules.markLevelCap(3) == 2,
                String.valueOf(ForgesmithRules.markLevelCap(3)));
        check("Lv6 印记 3 级", ForgesmithRules.markLevelCap(6) == 3,
                String.valueOf(ForgesmithRules.markLevelCap(6)));
        check("Lv9 印记 4 级", ForgesmithRules.markLevelCap(9) == 4,
                String.valueOf(ForgesmithRules.markLevelCap(9)));
        check("印记等级单调不减",
                ForgesmithRules.markLevelCap(9) >= ForgesmithRules.markLevelCap(1), "");

        // 印记加成必须单调，且只影响耐久/挖掘（这两条是「不碰战斗数值」的可执行版本）
        check("印记耐久加成随等级递增",
                ForgesmithRules.markDurabilityPct(4) > ForgesmithRules.markDurabilityPct(1), "");
        check("印记挖掘加成随等级递增",
                ForgesmithRules.markMiningPct(4) > ForgesmithRules.markMiningPct(1), "");
        check("印记 4 级耐久 +8%", ForgesmithRules.markDurabilityPct(4) == 8,
                String.valueOf(ForgesmithRules.markDurabilityPct(4)));
        check("印记不碎概率不超过 1", ForgesmithRules.markSaveChance(4) <= 1.0D,
                String.valueOf(ForgesmithRules.markSaveChance(4)));
        check("印记材料费为 2 个锭", ForgesmithRules.MARK_COST_INGOTS == 2,
                String.valueOf(ForgesmithRules.MARK_COST_INGOTS));
    }

    // ------------------------------------------------------------------
    // 跨职业 id 唯一
    // ------------------------------------------------------------------

    private static void checkCrossProfessionIds() {
        Set<String> seen = new HashSet<>();
        for (Profession profession : Profession.values()) {
            for (ProfessionTalent talent : TalentCatalog.of(profession)) {
                check("天赋 id 全局唯一：" + talent.id(), seen.add(talent.id()), talent.id());
            }
        }
        // 「带职业反查」必须挡住跨树学习
        check("锻造师的 id 在炼药师目录里查不到",
                TalentCatalog.byId(Profession.ALCHEMIST, ForgesmithTalent.APPRENTICE.id()) == null, "");
        check("炼药师的 id 在锻造师目录里查不到",
                TalentCatalog.byId(Profession.FORGESMITH, AlchemistTalent.ROOT.id()) == null, "");
    }

    // ------------------------------------------------------------------
    // 面板布局（这次踩过的坑）
    // ------------------------------------------------------------------

    /**
     * 淬火按钮不得压住描述文字。
     *
     * <h2>为什么值得写死</h2>
     * 上一版把按钮放在 {@code y=124}，而描述从 {@code y=128} 起按整行宽排版到 {@code x=328}——
     * 按钮正好盖住描述第一行。这个错编译能过、自检原本也发现不了，只有进游戏才看得见。
     * 现在坐标集中在 {@link PanelLayout}，这里对「谁和谁不相交」下断言。
     */
    private static void checkLayout() {
        int[] quench = PanelLayout.quenchRect();
        int[] detail = PanelLayout.detailRect();
        int[] hint = PanelLayout.hintRect();

        check("淬火按钮完整落在面板内", PanelLayout.insidePanel(quench), rect(quench));
        check("淬火按钮不压描述区", !PanelLayout.overlaps(quench, detail),
                rect(quench) + " vs " + rect(detail));
        check("淬火按钮不压提示行", !PanelLayout.overlaps(quench, hint),
                rect(quench) + " vs " + rect(hint));

        // 底部三个按钮的实际位置（与 ProfessionScreen#init 一致）
        int[][] row = {
                PanelLayout.buttonRect(12, 96),
                PanelLayout.buttonRect(116, 96),
                PanelLayout.buttonRect(220, 72)
        };
        for (int i = 0; i < row.length; i++) {
            check("底部按钮 " + i + " 完整落在面板内", PanelLayout.insidePanel(row[i]), rect(row[i]));
            check("淬火按钮不压底部按钮 " + i, !PanelLayout.overlaps(quench, row[i]),
                    rect(quench) + " vs " + rect(row[i]));
        }

        check("描述区不与卡片区重叠",
                PanelLayout.CARD_TOP + PanelLayout.CARD_HEIGHT <= PanelLayout.DETAIL_TOP,
                (PanelLayout.CARD_TOP + PanelLayout.CARD_HEIGHT) + " vs " + PanelLayout.DETAIL_TOP);
        check("提示行在淬火按钮之上", PanelLayout.HINT_Y + 10 <= PanelLayout.QUENCH_Y,
                (PanelLayout.HINT_Y + 10) + " vs " + PanelLayout.QUENCH_Y);
        check("淬火按钮在底部按钮行之上",
                PanelLayout.QUENCH_Y + PanelLayout.QUENCH_H <= PanelLayout.BUTTON_ROW_Y,
                (PanelLayout.QUENCH_Y + PanelLayout.QUENCH_H) + " vs " + PanelLayout.BUTTON_ROW_Y);
    }

    private static String rect(int[] r) {
        return "(" + r[0] + "," + r[1] + " " + r[2] + "x" + r[3] + ")";
    }

    // ------------------------------------------------------------------
    // 资源
    // ------------------------------------------------------------------

    private static void checkAssets() {
        String lang = read(LANG_PATH);

        check("副职业图标存在", exists(ASSET_ROOT + Profession.FORGESMITH.iconPath()), "");
        check("副职业图标 32x32", size(ASSET_ROOT + Profession.FORGESMITH.iconPath()) == ICON_SIZE,
                String.valueOf(size(ASSET_ROOT + Profession.FORGESMITH.iconPath())));

        for (ForgesmithTalent talent : ForgesmithTalent.catalog()) {
            String path = ASSET_ROOT + talent.iconPath();
            check("天赋图标存在：" + talent.id(), exists(path), path);
            check("天赋图标 32x32：" + talent.id(), size(path) == ICON_SIZE,
                    String.valueOf(size(path)));
            check("天赋翻译存在：" + talent.nameKey(),
                    lang.contains("\"" + talent.nameKey() + "\""), talent.nameKey());
            check("天赋描述存在：" + talent.descKey(),
                    lang.contains("\"" + talent.descKey() + "\""), talent.descKey());
        }

        check("职业名翻译存在", lang.contains("\"" + Profession.FORGESMITH.nameKey() + "\""), "");
        check("职业定位翻译存在", lang.contains("\"" + Profession.FORGESMITH.roleKey() + "\""), "");
        check("职业描述翻译存在", lang.contains("\"" + Profession.FORGESMITH.descKey() + "\""), "");
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private static boolean contains(Profession[] professions, Profession target) {
        for (Profession profession : professions) {
            if (profession == target) {
                return true;
            }
        }
        return false;
    }

    private static String ids(Profession[] professions) {
        StringBuilder builder = new StringBuilder();
        for (Profession profession : professions) {
            if (builder.length() > 0) {
                builder.append(',');
            }
            builder.append(profession.id());
        }
        return builder.toString();
    }

    private static String read(String path) {
        try (InputStream in = ForgesmithChecks.class.getResourceAsStream(path)) {
            if (in == null) {
                return "";
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    private static boolean exists(String path) {
        try (InputStream in = ForgesmithChecks.class.getResourceAsStream(path)) {
            return in != null;
        } catch (IOException e) {
            return false;
        }
    }

    /** 读 PNG 的 IHDR 宽高（字节 16..23）。读不到按 -1 报，让断言失败得明确。 */
    private static int size(String path) {
        try (InputStream in = ForgesmithChecks.class.getResourceAsStream(path)) {
            if (in == null) {
                return -1;
            }
            byte[] head = in.readNBytes(24);
            if (head.length < 24) {
                return -1;
            }
            int width = ((head[16] & 0xFF) << 24) | ((head[17] & 0xFF) << 16)
                    | ((head[18] & 0xFF) << 8) | (head[19] & 0xFF);
            int height = ((head[20] & 0xFF) << 24) | ((head[21] & 0xFF) << 16)
                    | ((head[22] & 0xFF) << 8) | (head[23] & 0xFF);
            return width == height ? width : -1;
        } catch (IOException e) {
            return -1;
        }
    }

    private static void check(String name, boolean ok, String detail) {
        total++;
        if (!ok) {
            failures++;
            System.out.println("  [FAIL] " + name + (detail.isEmpty() ? "" : "  → " + detail));
        }
    }
}
