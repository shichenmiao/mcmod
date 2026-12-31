package com.example.isekai_life.backpack;

import com.example.isekai_life.profession.Profession;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

/**
 * 异世界行囊系统零依赖自检集（由 {@code SelfCheck} 调用）。
 *
 * <p>覆盖：10 款行囊与 5 插件 5 挂件目录、127 字节安全扩容公式、6 大副职业专属被动开关、
 * 灵墨经验守恒、磁吸与挂件数值、20 张 16×16 贴图尺寸与唯一指纹、模型/配方/Curios 槽位/双语翻译完整性。</p>
 */
public final class BackpackChecks {

    private static int passed = 0;
    private static int failed = 0;

    private BackpackChecks() {
    }

    public static int run() {
        passed = 0;
        failed = 0;
        System.out.println("=== 异世界生活 · 异世界行囊系统 自检 ===");

        checkCatalogAndTiers();
        checkSlotLimitsAndByteSafety();
        checkProfessionAndCharmMath();
        checkResourcesAndTranslations();

        System.out.println("----------------------------------------");
        if (failed == 0) {
            System.out.println("BACKPACKCHECK OK: " + passed + " 条断言全部通过");
        } else {
            System.out.println("BACKPACKCHECK FAIL: 通过 " + passed + " 条，失败 " + failed + " 条");
        }
        return failed;
    }

    private static void checkCatalogAndTiers() {
        check(BackpackKind.values().length == 10, "共 10 款行囊规格");
        check(BackpackPluginType.values().length == 5, "共 5 款通用功能插件");
        check(BackpackCharmType.values().length == 5, "共 5 款行囊专属探索挂件");

        Set<String> ids = new HashSet<>();
        Set<Profession> coveredProfessions = EnumSet.noneOf(Profession.class);
        for (BackpackKind kind : BackpackKind.values()) {
            check(ids.add(kind.id()), "行囊 ID 唯一: " + kind.id());
            check(BackpackKind.byId(kind.id()) == kind, "BackpackKind.byId 往返一致: " + kind.id());
            check(kind.mainSlots() % 9 == 0 && kind.rows() >= 2 && kind.rows() <= 6,
                    "行囊主槽行数合法: " + kind.id());
            check(kind.pluginSlots() >= 1 && kind.pluginSlots() <= 4,
                    "行囊插件槽数合法: " + kind.id());
            check(kind.charmSlots() >= 0 && kind.charmSlots() <= 3,
                    "行囊挂扣槽数合法: " + kind.id());
            if (kind.isProfessionPack()) {
                coveredProfessions.add(kind.profession());
                check(kind.mainSlots() == 45, "副职业专属行囊统一 45 格: " + kind.id());
            }
        }
        for (Profession p : Profession.values()) {
            if (p.isReal()) {
                check(coveredProfessions.contains(p), "副职业拥有对应专属行囊: " + p.id());
            }
        }
        check(BackpackKind.COARSE.mainSlots() == 18 && BackpackKind.COARSE.charmSlots() == 0, "粗布行囊 18 格 0 挂扣");
        check(BackpackKind.MAGEWEAVE.mainSlots() == 27 && BackpackKind.MAGEWEAVE.charmSlots() == 1, "魔纹行囊 27 格 1 挂扣");
        check(BackpackKind.ASTRAL.mainSlots() == 36 && BackpackKind.ASTRAL.pluginSlots() == 3, "星辉行囊 36 格 3 插件");
        check(BackpackKind.DIMENSIONAL.mainSlots() == 54 && BackpackKind.DIMENSIONAL.pluginSlots() == 4, "次元行囊 54 格 4 插件");
        check(BackpackKind.WEAVER.charmSlots() == 3, "编织工行囊享 3 挂扣特权");
        check(BackpackKind.COARSE.loomNext() == BackpackKind.MAGEWEAVE
                        && BackpackKind.MAGEWEAVE.loomNext() == BackpackKind.ASTRAL
                        && BackpackKind.ASTRAL.loomNext() == null
                        && BackpackKind.DIMENSIONAL.loomNext() == null,
                "魔源织机升级链严格为 粗布 → 魔纹 → 星辉");

        for (BackpackPluginType pt : BackpackPluginType.values()) {
            check(ids.add(pt.id()), "插件 ID 不与其它行囊物品冲突: " + pt.id());
            check(BackpackPluginType.byId(pt.id()) == pt, "BackpackPluginType.byId 往返: " + pt.id());
        }
        for (BackpackCharmType ct : BackpackCharmType.values()) {
            check(ids.add(ct.id()), "挂件 ID 不与其它行囊物品冲突: " + ct.id());
            check(BackpackCharmType.byId(ct.id()) == ct, "BackpackCharmType.byId 往返: " + ct.id());
        }
    }

    private static void checkSlotLimitsAndByteSafety() {
        check(BackpackRules.sortedStacksFit(18, 18), "整理恰好装满时允许写回");
        check(!BackpackRules.sortedStacksFit(19, 18), "加成失效后拆堆超容量禁止截断写回");
        check(BackpackRules.MAX_EXPANDED_STACK_SIZE == 127,
                "单格上限严格封顶 127（兼容 1.20.1 FriendlyByteBuf#writeByte 有符号正字节）");

        // 普通包 + 无扩容 vs 有扩容
        check(BackpackRules.effectiveSlotLimit(BackpackKind.COARSE, false, false, 64, false, false, false, false, false) == 64,
                "无扩容插件时普通材料上限 64");
        check(BackpackRules.effectiveSlotLimit(BackpackKind.COARSE, false, true, 64, false, false, false, false, false) == 127,
                "有扩容插件时 64 堆叠材料上限钳制到 127");
        check(BackpackRules.effectiveSlotLimit(BackpackKind.COARSE, false, true, 16, false, false, false, false, false) == 32,
                "有扩容插件时 16 堆叠材料上限翻倍到 32");
        check(BackpackRules.effectiveSlotLimit(BackpackKind.DIMENSIONAL, false, true, 1, false, false, false, false, false) == 1,
                "扩容插件绝不将不可堆叠武器/工具变成可堆叠");

        // 炼药师专属包：只有修习炼药师才允许药水叠 8 瓶
        check(BackpackRules.effectiveSlotLimit(BackpackKind.ALCHEMIST, true, false, 1, true, false, false, false, false) == 8,
                "炼药师激活恒温炼金箱时药剂可叠 8 瓶");
        check(BackpackRules.effectiveSlotLimit(BackpackKind.ALCHEMIST, false, true, 1, true, false, false, false, false) == 1,
                "非炼药师背负恒温炼金箱时药剂仍为 1 瓶");

        // 厨师专属包：野战盛宴箱 16 个、普通食物翻倍
        check(BackpackRules.effectiveSlotLimit(BackpackKind.CHEF, true, false, 4, false, false, false, true, false) == 16,
                "厨师激活食盒时野战盛宴箱可叠 16 个");
        check(BackpackRules.effectiveSlotLimit(BackpackKind.CHEF, false, false, 4, false, false, false, true, false) == 4,
                "非厨师背负食盒时野战盛宴箱保持 4 个");
        check(BackpackRules.effectiveSlotLimit(BackpackKind.CHEF, true, false, 64, false, false, true, false, false) == 127,
                "厨师激活食盒时普通食物翻倍至 127");

        // 锻造师 & 铭文师专属叠放
        check(BackpackRules.effectiveSlotLimit(BackpackKind.FORGESMITH, true, false, 64, false, true, false, false, false) == 127,
                "锻造师激活军械匣时金属锭与矿块翻倍至 127");
        check(BackpackRules.effectiveSlotLimit(BackpackKind.RUNESMITH, true, false, 64, false, false, false, false, true) == 127,
                "铭文师激活铭文匣时符文宝石翻倍至 127");
    }

    private static void checkProfessionAndCharmMath() {
        // 副职业匹配规则
        check(BackpackRules.isProfessionPassiveActive(BackpackKind.MINER, Profession.MINER), "矿工匹配勘探工程包");
        check(!BackpackRules.isProfessionPassiveActive(BackpackKind.MINER, Profession.CHEF), "厨师不激活矿工工程包被动");
        check(!BackpackRules.isProfessionPassiveActive(BackpackKind.MINER, Profession.NONE), "无副职业不激活专属被动");
        check(!BackpackRules.isProfessionPassiveActive(BackpackKind.DIMENSIONAL, Profession.MINER), "次元大背包无副职业被动");

        // 磁吸半径
        check(BackpackRules.effectiveMagnetRadius(BackpackKind.ASTRAL, false, true, false, false) == 5.0D,
                "常规磁吸插件半径 5 格");
        check(BackpackRules.effectiveMagnetRadius(BackpackKind.ASTRAL, false, true, true, false) == 0.0D,
                "按住 Shift 潜行时磁吸立即暂停");
        check(BackpackRules.effectiveMagnetRadius(BackpackKind.MINER, true, false, false, true) == 10.0D,
                "矿工包在矿瞳期间磁吸半径翻倍至 10 格");
        check(BackpackRules.effectiveMagnetRadius(BackpackKind.MINER, false, false, false, true) == 0.0D,
                "非矿工背矿工包不享矿瞳磁吸");

        // 铭文匣灵墨经验守恒与封顶
        int[] split10 = BackpackRules.splitRunesmithXp(10, 0);
        check(split10[0] == 3 && split10[1] == 7, "10 点经验球分流 3 点入匣、7 点归玩家");
        int[] splitCap = BackpackRules.splitRunesmithXp(50, 1390);
        check(splitCap[0] == 5 && splitCap[1] == 45, "灵墨储槽接近 1395 上限时只吸满剩余 5 点，余量归玩家");
        int[] splitFull = BackpackRules.splitRunesmithXp(20, BackpackRules.MAX_STORED_XP);
        check(splitFull[0] == 0 && splitFull[1] == 20, "灵墨储槽满 1395 后不再截留经验");

        // 挂件与过滤模式
        check(BackpackRules.applySeniorBadgeBonus(100, true) == 110, "公会资深铭牌委托奖励 +10%");
        check(BackpackRules.applySeniorBadgeBonus(100, false) == 100, "未佩戴资深铭牌奖励不变");
        check(Math.abs(BackpackRules.applyFeatherFallDamage(20.0F, true) - 15.0F) < 1e-4F, "羽落缓降扣减免 25% 摔落伤害");
        check(BackpackRules.scaleChefStampDuration(1000, true) == 1200, "厨师食盒延长印记料理增益 20%");
        check(BackpackRules.nextFilterMode(0) == 1
                && BackpackRules.nextFilterMode(1) == 2
                && BackpackRules.nextFilterMode(2) == 0, "过滤模式三档循环切换");
    }

    private static void checkResourcesAndTranslations() {
        Path res = Path.of("src/main/resources");
        if (!Files.isDirectory(res)) {
            res = Path.of("异世界生活/src/main/resources");
        }
        check(Files.isDirectory(res), "定位到 src/main/resources 目录");
        if (!Files.isDirectory(res)) {
            return;
        }

        String[] allIds = new String[20];
        int idx = 0;
        for (BackpackKind k : BackpackKind.values()) allIds[idx++] = k.id();
        for (BackpackPluginType p : BackpackPluginType.values()) allIds[idx++] = p.id();
        for (BackpackCharmType c : BackpackCharmType.values()) allIds[idx++] = c.id();

        try {
            String zh = Files.readString(res.resolve("assets/isekai_life/lang/zh_cn.json"), StandardCharsets.UTF_8);
            String en = Files.readString(res.resolve("assets/isekai_life/lang/en_us.json"), StandardCharsets.UTF_8);

            Set<String> hashes = new HashSet<>();
            for (String id : allIds) {
                Path png = res.resolve("assets/isekai_life/textures/item/" + id + ".png");
                Path model = res.resolve("assets/isekai_life/models/item/" + id + ".json");
                check(Files.isRegularFile(png), "存在物品贴图: " + id + ".png");
                check(Files.isRegularFile(model), "存在物品模型: " + id + ".json");
                if (Files.isRegularFile(png)) {
                    BufferedImage img = ImageIO.read(png.toFile());
                    int expectedSize = id.endsWith("_backpack") ? 32 : 16;
                    check(img != null && img.getWidth() == expectedSize && img.getHeight() == expectedSize,
                            "贴图严格 " + expectedSize + "×" + expectedSize + ": " + id + ".png");
                    byte[] raw = Files.readAllBytes(png);
                    String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw));
                    check(hashes.add(sha), "贴图字节指纹唯一（无复用贴图）: " + id + ".png");
                }
                check(zh.contains("\"item.isekai_life." + id + "\"")
                                && zh.contains("\"tooltip.isekai_life." + id + "\"")
                                && zh.contains("\"tooltip.isekai_life." + id + ".usage\""),
                        "zh_cn 覆盖名称与双段说明: " + id);
                check(en.contains("\"item.isekai_life." + id + "\"")
                                && en.contains("\"tooltip.isekai_life." + id + "\"")
                                && en.contains("\"tooltip.isekai_life." + id + ".usage\""),
                        "en_us 覆盖名称与双段说明: " + id);
            }

            // Curios 独立 pack 槽与白名单标签校验
            Path packSlot = res.resolve("data/isekai_life/curios/slots/pack.json");
            Path playerSlots = res.resolve("data/isekai_life/curios/entities/player.json");
            Path packTag = res.resolve("data/curios/tags/items/pack.json");
            Path hangableTag = res.resolve("data/isekai_life/tags/items/backpack_hangable.json");

            check(Files.isRegularFile(packSlot), "存在独立 Curios 行囊槽定义 pack.json");
            String playerJson = Files.readString(playerSlots, StandardCharsets.UTF_8);
            check(playerJson.contains("\"pack\"") && playerJson.contains("\"back\""),
                    "player.json 同时保留 back 披风槽与独立 pack 行囊槽");

            String packTagJson = Files.readString(packTag, StandardCharsets.UTF_8);
            for (BackpackKind k : BackpackKind.values()) {
                check(packTagJson.contains("isekai_life:" + k.id()), "pack 槽标签收录行囊: " + k.id());
            }

            String hangableJson = Files.readString(hangableTag, StandardCharsets.UTF_8);
            check(hangableJson.contains("isekai_life:alchemy_ring")
                            && hangableJson.contains("isekai_life:guild_charm"),
                    "挂扣白名单兼容永效炼金戒指与旅人护符");
            check(!hangableJson.contains("crown_of_permafrost")
                            && !hangableJson.contains("true_delusion")
                            && !hangableJson.contains("gambler_abyss")
                            && !hangableJson.contains("endless_hunger"),
                    "挂扣白名单严格排除七宗罪核心饰品");

            // 7 条终极分支无损升级配方校验
            BackpackKind[] upgradedKinds = {
                    BackpackKind.DIMENSIONAL, BackpackKind.MINER, BackpackKind.ALCHEMIST,
                    BackpackKind.FORGESMITH, BackpackKind.CHEF, BackpackKind.RUNESMITH, BackpackKind.WEAVER
            };
            for (BackpackKind uk : upgradedKinds) {
                Path recipe = res.resolve("data/isekai_life/recipes/" + uk.id() + ".json");
                check(Files.isRegularFile(recipe), "存在进阶配方: " + uk.id() + ".json");
                if (Files.isRegularFile(recipe)) {
                    String rj = Files.readString(recipe, StandardCharsets.UTF_8);
                    check(rj.contains("isekai_life:backpack_upgrade") && rj.contains("isekai_life:astral_backpack"),
                            "进阶配方走无损升级序列化器并基于星辉行囊: " + uk.id());
                }
            }
        } catch (IOException | java.security.NoSuchAlgorithmException e) {
            check(false, "读取资源文件无异常: " + e.getMessage());
        }
    }

    private static void check(boolean condition, String label) {
        if (condition) {
            passed++;
        } else {
            failed++;
            System.out.println("  [FAIL] " + label);
        }
    }
}
