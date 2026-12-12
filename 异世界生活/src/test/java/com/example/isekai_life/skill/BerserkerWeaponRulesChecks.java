package com.example.isekai_life.skill;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 「血液沸腾」武器限制的断言：规则表 + 武器类别解析 + 提示文案覆盖。
 *
 * <h2>为什么这组要单独成类</h2>
 * 武器限制的真机验证很贵——要凑齐大剑、双剑、斧、盾、镰刀、太刀六种配置，还要在 EpicFight
 * 战斗模式里一把一把按侧键4。而它真正会坏的地方全是「数据/规则」：类别名拼错、镰刀被
 * LONGSWORD 分支先吃掉、斧头忘了看副手、提示键漏翻译。这些都能用纯函数钉死。
 *
 * <p>本类只碰 {@link BerserkerWeaponRules}（不 import 任何 Minecraft 类），所以能挂在
 * {@code gradlew selfCheck} 上跑。</p>
 */
public final class BerserkerWeaponRulesChecks {

    private static final String ASSET_ROOT = "/assets/isekai_life/";

    private static int failures;
    private static int total;

    private BerserkerWeaponRulesChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkCategoryParsing();
        checkScytheWins();
        checkAllowedLoadouts();
        checkRejectedLoadouts();
        checkMessageAssets();

        System.out.println(String.format(Locale.ROOT,
                "WEAPONCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 1. EpicFight 武器类别 → Kind
    // ------------------------------------------------------------------
    private static void checkCategoryParsing() {
        check("大剑 GREATSWORD 解析正确",
                BerserkerWeaponRules.kindOf("GREATSWORD", "net.minecraft.world.item.SwordItem minecraft:iron_sword")
                        == BerserkerWeaponRules.Kind.GREATSWORD, "错");
        check("单手剑 SWORD 解析正确",
                BerserkerWeaponRules.kindOf("SWORD", "minecraft:diamond_sword")
                        == BerserkerWeaponRules.Kind.SWORD, "错");
        check("斧 AXE 解析正确",
                BerserkerWeaponRules.kindOf("AXE", "minecraft:iron_axe")
                        == BerserkerWeaponRules.Kind.AXE, "错");
        check("长剑 LONGSWORD 单独成档（不是镰刀）",
                BerserkerWeaponRules.kindOf("LONGSWORD", "minecraft:iron_longsword")
                        == BerserkerWeaponRules.Kind.LONG_SWORD, "错");
        check("太刀 TACHI 落到 OTHER（不能释放）",
                BerserkerWeaponRules.kindOf("TACHI", "tachiaddon:katana")
                        == BerserkerWeaponRules.Kind.OTHER, "错");
        check("匕首 DAGGER 落到 OTHER",
                BerserkerWeaponRules.kindOf("DAGGER", "minecraft:iron_sword")
                        == BerserkerWeaponRules.Kind.OTHER, "错");
        check("盾 SHIELD 主手 → OTHER（盾也不能放）",
                BerserkerWeaponRules.kindOf("SHIELD", "minecraft:shield")
                        == BerserkerWeaponRules.Kind.OTHER, "错");
        check("远程 RANGED → OTHER",
                BerserkerWeaponRules.kindOf("RANGED", "minecraft:bow")
                        == BerserkerWeaponRules.Kind.OTHER, "错");
        check("UCHIGATANA → OTHER",
                BerserkerWeaponRules.kindOf("UCHIGATANA", "kubejs:uchigatana")
                        == BerserkerWeaponRules.Kind.OTHER, "错");
        check("矛 SPEAR → OTHER",
                BerserkerWeaponRules.kindOf("SPEAR", "minecraft:trident")
                        == BerserkerWeaponRules.Kind.OTHER, "错");
        check("非武器 NOT_WEAPON 落到 OTHER",
                BerserkerWeaponRules.kindOf("NOT_WEAPON", "minecraft:stick")
                        == BerserkerWeaponRules.Kind.OTHER, "错");
        check("类别名大小写不敏感",
                BerserkerWeaponRules.kindOf("greatsword", "x")
                        == BerserkerWeaponRules.Kind.GREATSWORD, "错");
        check("类别 null → EMPTY（空手）",
                BerserkerWeaponRules.kindOf(null, null) == BerserkerWeaponRules.Kind.EMPTY, "错");
        check("类别空串 → EMPTY",
                BerserkerWeaponRules.kindOf("  ", "minecraft:air")
                        == BerserkerWeaponRules.Kind.EMPTY, "错");
    }

    // ------------------------------------------------------------------
    // 2. 镰刀：必须在类别分支之前判掉
    // ------------------------------------------------------------------
    private static void checkScytheWins() {
        // EpicFight Nightfall 的「赤月」：能力注册成 LONGSWORD，但物品类是 ScytheItem
        check("Nightfall 镰刀（LONGSWORD + ScytheItem）识别为镰刀",
                BerserkerWeaponRules.kindOf("LONGSWORD",
                        "com.hm.efn.item.custom.ScytheItem efn:crimson_moon")
                        == BerserkerWeaponRules.Kind.SCYTHE, "被 LONGSWORD 分支吃掉了");
        // 黎明之日的镰刀：注册名自带 scythe
        check("黎明之日镰刀（注册名含 scythe）识别为镰刀",
                BerserkerWeaponRules.kindOf("LONGSWORD", "net.minecraft.world.item.SwordItem epicfight_dd:scythe")
                        == BerserkerWeaponRules.Kind.SCYTHE, "没认出来");
        check("镰刀线索大小写不敏感（SCYTHE 大写也认）",
                BerserkerWeaponRules.kindOf("SWORD", "SomeMod.SCYTHE_ITEM")
                        == BerserkerWeaponRules.Kind.SCYTHE, "没认出来");
        check("普通长剑不会被误认成镰刀",
                BerserkerWeaponRules.kindOf("LONGSWORD", "net.minecraft.world.item.SwordItem minecraft:golden_longsword")
                        == BerserkerWeaponRules.Kind.LONG_SWORD, "误认成镰刀了");
    }

    // ------------------------------------------------------------------
    // 3. 允许的四种配置
    // ------------------------------------------------------------------
    private static void checkAllowedLoadouts() {
        check("[大剑] 主手大剑 + 副手空 → 允许",
                BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.GREATSWORD, true, BerserkerWeaponRules.Kind.EMPTY), "被拒");
        check("[大剑] 主手大剑 + 副手拿盾 → 仍允许（规则只限制了斧）",
                BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.GREATSWORD, false, BerserkerWeaponRules.Kind.OTHER), "被拒");
        check("[双持剑] 主手剑 + 副手剑 → 允许",
                BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.SWORD, false, BerserkerWeaponRules.Kind.SWORD), "被拒");
        check("[单手斧] 主手斧 + 副手空 → 允许",
                BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.AXE, true, BerserkerWeaponRules.Kind.EMPTY), "被拒");
        check("[镰刀] 主手镰刀 + 副手空 → 允许",
                BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.SCYTHE, true, BerserkerWeaponRules.Kind.EMPTY), "被拒");
        check("[镰刀] 主手镰刀 + 副手拿东西 → 允许（规则只限制了斧）",
                BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.SCYTHE, false, BerserkerWeaponRules.Kind.OTHER), "被拒");
    }

    // ------------------------------------------------------------------
    // 4. 拒绝的配置
    // ------------------------------------------------------------------
    private static void checkRejectedLoadouts() {
        check("[单手斧 + 盾] 副手拿盾 → 拒绝",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.AXE, false, BerserkerWeaponRules.Kind.OTHER), "放行了");
        check("[单手斧 + 副手剑] 副手拿剑 → 拒绝",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.AXE, false, BerserkerWeaponRules.Kind.SWORD), "放行了");
        check("[单剑] 主手剑 + 副手空 → 拒绝（必须双持）",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.SWORD, true, BerserkerWeaponRules.Kind.EMPTY), "放行了");
        check("[剑 + 匕首] 副手不是剑 → 拒绝",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.SWORD, false, BerserkerWeaponRules.Kind.OTHER), "放行了");
        check("[太刀] 拒绝",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.OTHER, true, BerserkerWeaponRules.Kind.EMPTY), "放行了");
        check("[长剑] 拒绝（LONGSWORD 不等于镰刀）",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.LONG_SWORD, true, BerserkerWeaponRules.Kind.EMPTY), "放行了");
        check("[空手] 拒绝",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.EMPTY, true, BerserkerWeaponRules.Kind.EMPTY), "放行了");
        check("主手种类 null → 拒绝（防御脏数据）",
                !BerserkerWeaponRules.allowsBloodBoiling(null, true, BerserkerWeaponRules.Kind.EMPTY), "放行了");

        // ---- 组合边界：副手拿的四类东西 ----
        check("[剑 + 副手镰刀] 副手不是剑 → 拒绝",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.SWORD, false, BerserkerWeaponRules.Kind.SCYTHE), "放行了");
        check("[剑 + 副手大剑] 副手不是剑 → 拒绝",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.SWORD, false, BerserkerWeaponRules.Kind.GREATSWORD), "放行了");
        check("[空手 + 副手有物] 拒绝（主手才是判定对象）",
                !BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.EMPTY, false, BerserkerWeaponRules.Kind.SWORD), "放行了");
        // 盾走真实解析：EpicFight 的 SHIELD 类别 → kindOf 得到 OTHER，再交给规则表
        BerserkerWeaponRules.Kind shieldByCategory =
                BerserkerWeaponRules.kindOf("SHIELD", "net.minecraft.world.item.ShieldItem minecraft:shield");
        check("[斧 + 盾] 盾按 EpicFight 的 SHIELD 类别解析（→OTHER）后被拒绝",
                shieldByCategory == BerserkerWeaponRules.Kind.OTHER
                        && !BerserkerWeaponRules.allowsBloodBoiling(
                                BerserkerWeaponRules.Kind.AXE, false, shieldByCategory),
                String.valueOf(shieldByCategory));
        // 脏输入语义：offEmpty 是权威。副手真空时即使调用方把 off 传成剑也按"空手"算，
        // 这条钉住排序，避免以后有人把判断改成"先看 off 再看 offEmpty"。
        check("[斧 + 脏输入] offEmpty=true 时忽略 off 参数（副手为空优先）",
                BerserkerWeaponRules.allowsBloodBoiling(
                        BerserkerWeaponRules.Kind.AXE, true, BerserkerWeaponRules.Kind.SWORD), "语义被改了");
    }

    // ------------------------------------------------------------------
    // 5. 提示文案（缺了会在 actionbar 露出原始 key）
    // ------------------------------------------------------------------
    private static void checkMessageAssets() {
        String zh = readText(ASSET_ROOT + "lang/zh_cn.json");
        String en = readText(ASSET_ROOT + "lang/en_us.json");
        String key = "isekai.message.blood_boiling_weapon";
        check("中文语言文件有武器限制提示 " + key,
                zh != null && zh.contains("\"" + key + "\":"), "zh 缺");
        check("英文语言文件也写中文 " + key,
                en != null && en.contains("\"" + key + "\":"), "en 缺");
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------
    private static boolean check(String name, boolean ok, String detail) {
        total++;
        if (!ok) {
            failures++;
            System.out.println("  [FAIL] " + name + "  [" + detail + "]");
        } else {
            System.out.println("  [PASS] " + name);
        }
        return ok;
    }

    private static String readText(String resourcePath) {
        try (InputStream in = BerserkerWeaponRulesChecks.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }
}
