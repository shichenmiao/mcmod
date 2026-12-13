package com.example.isekai_life.glyph;

import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.SkillNode;
import com.example.isekai_life.skill.SkillTreeRules;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 魔符体系自检：目录命名、施放准入、与技能树的解锁联动、资源与翻译。
 *
 * <h2>这一组为什么变短了</h2>
 * 0.7.0 时定位魔符自带一套「待触发」（时间线、状态机、挂载准入、宽限重试），那一组断言有 117 条。
 * 0.8.0 把延迟交还给原生的延时魔符之后，这些规则连同数据结构一起删除，对应的断言也一并删掉——
 * 断言跟着实现走，不跟着历史走，否则它会开始保护已经不存在的设计。
 *
 * <h2>现在还剩什么值得钉住</h2>
 * <ul>
 *   <li>本地化键必须与新生魔艺的 {@code getLocalizationKey()} 同构，否则法术书显示原始 key；</li>
 *   <li>准入顺序必须是「职业 → 天赋」，反了会给非魔法师提示一个他永远学不到的节点；</li>
 *   <li>{@code unlockNodeId} 必须真实存在、属于魔法师、挂在根下面且能学；</li>
 *   <li>魔符物品的模型/贴图必须齐（缺了是紫黑方块，只有进游戏才看得见）；</li>
 *   <li>旧的「待触发」文案与数据结构不能悄悄长回来。</li>
 * </ul>
 */
public final class GlyphChecks {

    private static final String ASSET_ROOT = "/assets/isekai_life/";
    private static final String LOCATE_ID = "isekai_life:glyph_locate";

    private static int failures;
    private static int total;

    private GlyphChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkCatalog();
        checkRules();
        checkUnlockChain();
        checkItemAssets();
        checkLang();
        checkNoLeftovers();

        System.out.println(String.format(Locale.ROOT,
                "GLYPHCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 目录：命名必须与新生魔艺的 getLocalizationKey() 同构
    // ------------------------------------------------------------------
    private static void checkCatalog() {
        IsekaiGlyph locate = IsekaiGlyph.LOCATE;
        check("定位魔符 id = locate", "locate".equals(locate.id()), locate.id());
        check("注册路径带 glyph_ 前缀", "glyph_locate".equals(locate.registryPath()), locate.registryPath());
        check("注册名 = isekai_life:glyph_locate",
                LOCATE_ID.equals(locate.registryName()), locate.registryName());
        check("名称键 = isekai_life.glyph_name.glyph_locate",
                "isekai_life.glyph_name.glyph_locate".equals(locate.nameKey()), locate.nameKey());
        check("描述键 = isekai_life.glyph_desc.glyph_locate",
                "isekai_life.glyph_desc.glyph_locate".equals(locate.descKey()), locate.descKey());
        check("魔力消耗为正", locate.manaCost() > 0, String.valueOf(locate.manaCost()));

        check("byId 接受短 id", IsekaiGlyph.byId("locate") == locate, "locate");
        check("byId 接受注册路径", IsekaiGlyph.byId("glyph_locate") == locate, "glyph_locate");
        check("byId 拒绝未知 id", IsekaiGlyph.byId("glyph_nope") == null, "glyph_nope");
        check("byId 拒绝 null", IsekaiGlyph.byId(null) == null, "null");

        for (IsekaiGlyph glyph : IsekaiGlyph.values()) {
            check("[" + glyph.id() + "] 配了解锁节点", glyph.unlockNodeId() != null
                    && !glyph.unlockNodeId().isEmpty(), String.valueOf(glyph.unlockNodeId()));
        }
    }

    // ------------------------------------------------------------------
    // 施放准入：职业 → 天赋，顺序不能反
    // ------------------------------------------------------------------
    private static void checkRules() {
        IsekaiGlyph locate = IsekaiGlyph.LOCATE;
        String unlock = locate.unlockNodeId();

        check("没有血誓 → WRONG_JOB",
                GlyphRules.canCast(BloodOath.NONE, learned(), locate) == GlyphRules.Failure.WRONG_JOB,
                "没拦职业");
        check("狂战士学了同名节点也不能用（职业不对）",
                GlyphRules.canCast(BloodOath.BERSERKER, learned(unlock), locate)
                        == GlyphRules.Failure.WRONG_JOB, "没拦职业");
        check("魔法师没学解锁节点 → NOT_UNLOCKED",
                GlyphRules.canCast(BloodOath.MAGICIAN, learned(), locate)
                        == GlyphRules.Failure.NOT_UNLOCKED, "没拦天赋");
        check("魔法师只学了根节点 → NOT_UNLOCKED",
                GlyphRules.canCast(BloodOath.MAGICIAN,
                        learned(SkillNode.MAGICIAN_GLYPH_INSCRIPTION.id()), locate)
                        == GlyphRules.Failure.NOT_UNLOCKED, "只学根就能用");
        check("魔法师学了解锁节点 → NONE",
                GlyphRules.canCast(BloodOath.MAGICIAN, learned(unlock), locate)
                        == GlyphRules.Failure.NONE, "被错误拒绝");
        check("null 魔符 → NOT_UNLOCKED（不抛 NPE）",
                GlyphRules.canCast(BloodOath.MAGICIAN, learned(unlock), null)
                        == GlyphRules.Failure.NOT_UNLOCKED, "null 魔符");

        check("未解锁时 unlockedGlyphs 为空",
                GlyphRules.unlockedGlyphs(BloodOath.MAGICIAN, learned()).isEmpty(), "非空");
        check("解锁后 unlockedGlyphs 含定位魔符",
                GlyphRules.unlockedGlyphs(BloodOath.MAGICIAN, learned(unlock)).contains(locate), "不含");
        check("非魔法师的 unlockedGlyphs 恒为空",
                GlyphRules.unlockedGlyphs(BloodOath.PRIEST, learned(unlock)).isEmpty(), "非空");
        check("learned 为 null 时 unlockedGlyphs 为空",
                GlyphRules.unlockedGlyphs(BloodOath.MAGICIAN, null).isEmpty(), "非空");

        check("isMagician 认魔法师", GlyphRules.isMagician(BloodOath.MAGICIAN), "false");
        check("isMagician 不认牧师", !GlyphRules.isMagician(BloodOath.PRIEST), "true");
    }

    // ------------------------------------------------------------------
    // 与技能树的联动
    // ------------------------------------------------------------------
    private static void checkUnlockChain() {
        for (IsekaiGlyph glyph : IsekaiGlyph.values()) {
            String tag = "[" + glyph.id() + "] ";
            SkillNode node = SkillNode.byId(glyph.unlockNodeId());
            check(tag + "解锁节点存在", node != null, glyph.unlockNodeId());
            if (node == null) {
                continue;
            }
            check(tag + "解锁节点属于魔法师", node.job() == BloodOath.MAGICIAN, String.valueOf(node.job()));

            SkillNode prerequisite = node.required();
            check(tag + "解锁节点有前置（挂在根下面）", prerequisite != null,
                    String.valueOf(node.requiredId()));
            if (prerequisite != null) {
                check(tag + "前置是魔法师的根节点",
                        prerequisite.job() == BloodOath.MAGICIAN && prerequisite.requiredId() == null,
                        prerequisite.id());
                check(tag + "根节点没学时解锁节点不可学（前置缺失）",
                        SkillTreeRules.canLearn(node, BloodOath.MAGICIAN, learned(), 9).failure()
                                == SkillTreeRules.Failure.MISSING_PREREQUISITE, "没拦前置");
                check(tag + "学了根节点后解锁节点可学",
                        SkillTreeRules.canLearn(node, BloodOath.MAGICIAN,
                                learned(prerequisite.id()), 1).ok(), "被拒");
                check(tag + "别的职业不能学这个节点",
                        SkillTreeRules.canLearn(node, BloodOath.RANGER,
                                learned(prerequisite.id()), 9).failure()
                                == SkillTreeRules.Failure.WRONG_JOB, "没拦职业");
            }
        }

        SkillNode[] tree = SkillNode.tree(BloodOath.MAGICIAN);
        Set<SkillNode> treeNodes = new LinkedHashSet<>(Arrays.asList(tree));
        // P2-3 起魔法师长到 15 个节点（3 根 + 魔符后端 + 魔纹剑士流 + 通用树），
        // 所以不再用「1 + 魔符数」硬编码节点总数——那个等式的前提是「树里只有根 + 魔符」，
        // 一旦加分支 / 加魔纹剑士就必然假红。改成钉住真正该成立的两件事：
        //   ① 魔符铭刻（魔符体系的门禁根）在树里；
        //   ② 每个自有魔符的解锁节点都在树里。
        check("魔法师树包含「魔符铭刻」根",
                treeNodes.contains(SkillNode.MAGICIAN_GLYPH_INSCRIPTION),
                String.valueOf(SkillNode.MAGICIAN_GLYPH_INSCRIPTION));
        for (IsekaiGlyph glyph : IsekaiGlyph.values()) {
            SkillNode unlockNode = SkillNode.byId(glyph.unlockNodeId());
            check("[" + glyph.id() + "] 解锁节点在魔法师树里",
                    unlockNode != null && treeNodes.contains(unlockNode),
                    glyph.unlockNodeId());
        }
        check("魔法师树至少有根 + 每个魔符的解锁节点",
                tree.length >= IsekaiGlyph.values().length + 1,
                tree.length + " 个节点 / " + IsekaiGlyph.values().length + " 个魔符");
        check("魔法师树有 3 个根（魔符铭刻 / 元素涌流 / 奥术流转）",
                countRoots(BloodOath.MAGICIAN) == 3,
                "实际 " + countRoots(BloodOath.MAGICIAN) + " 个");
        check("魔法师根节点是「魔符铭刻」",
                SkillNode.root(BloodOath.MAGICIAN) == SkillNode.MAGICIAN_GLYPH_INSCRIPTION,
                String.valueOf(SkillNode.root(BloodOath.MAGICIAN)));
    }

    // ------------------------------------------------------------------
    // 魔符物品的模型与贴图
    // ------------------------------------------------------------------
    private static void checkItemAssets() {
        IsekaiGlyph glyph = IsekaiGlyph.LOCATE;
        String modelPath = ASSET_ROOT + "models/item/" + glyph.registryPath() + ".json";
        String model = readText(modelPath);
        check("魔符物品模型存在", model != null, modelPath);
        if (model != null) {
            check("模型 parent 是 item/generated",
                    model.contains("\"parent\": \"minecraft:item/generated\""), model);
            check("模型 layer0 指向本模组贴图",
                    model.contains("\"" + IsekaiGlyph.NAMESPACE + ":item/" + glyph.registryPath() + "\""),
                    model);
        }

        byte[] png = readBytes(ASSET_ROOT + "textures/item/" + glyph.registryPath() + ".png");
        check("魔符物品贴图存在", png != null, "textures/item/" + glyph.registryPath() + ".png");
        if (png != null) {
            int[] size = pngSize(png);
            check("魔符物品贴图 16x16",
                    size != null && size[0] == 16 && size[1] == 16,
                    size == null ? "不是 PNG" : size[0] + "x" + size[1]);
        }
    }

    // ------------------------------------------------------------------
    // 翻译：两个语言文件都必须有（界面恒中文）
    // ------------------------------------------------------------------
    private static void checkLang() {
        String zh = readText(ASSET_ROOT + "lang/zh_cn.json");
        String en = readText(ASSET_ROOT + "lang/en_us.json");
        check("中文语言文件可读", zh != null && !zh.isEmpty(), String.valueOf(zh == null));
        check("英文语言文件可读", en != null && !en.isEmpty(), String.valueOf(en == null));

        for (IsekaiGlyph glyph : IsekaiGlyph.values()) {
            check("[" + glyph.id() + "] 魔符名已翻译（zh）",
                    zh != null && zh.contains("\"" + glyph.nameKey() + "\":"), glyph.nameKey());
            check("[" + glyph.id() + "] 魔符描述已翻译（zh）",
                    zh != null && zh.contains("\"" + glyph.descKey() + "\":"), glyph.descKey());
            check("[" + glyph.id() + "] 英文语言文件也写中文",
                    en != null && en.contains("\"" + glyph.nameKey() + "\":"), glyph.nameKey());
        }

        for (String key : new String[]{
                "isekai.oath.magician",
                "isekai.oath.magician.role",
                "isekai.oath.magician.desc",
                "isekai.skill.magician_glyph_inscription",
                "isekai.skill.magician_glyph_inscription.desc",
                "isekai.skill.magician_glyph_locate",
                "isekai.skill.magician_glyph_locate.desc",
                "isekai.message.glyph_wrong_job",
                "isekai.message.glyph_locked",
                "isekai.message.glyph_retarget"}) {
            check("[lang] " + key + " 存在", zh != null && zh.contains("\"" + key + "\":"), key);
        }

        // 魔符描述必须讲清「不延迟、延迟请用延时魔符」，否则玩家会以为它自己会延时
        check("[lang] 魔符描述提到延时魔符",
                zh != null && zh.contains("延时魔符"), "描述里没提延时");

        // 0.9.0：定位从「效果」改成「增强」。这两条钉住「描述必须说清它现在是增强、
        // 以及它与四种原生施法方式各自怎么联动」——否则玩家在法术书里只会看到「定位」
        // 两个字，不知道它必须紧跟在施法方式后面才有意义。
        String descLine = langLine(zh, IsekaiGlyph.LOCATE.descKey());
        check("[lang] 魔符描述讲清它是「增强」", descLine.contains("增强"), descLine);
        check("[lang] 魔符描述覆盖足下 / 自身 / 弹射物 / 接触 四种联动",
                descLine.contains("足下") && descLine.contains("自身")
                        && descLine.contains("弹射物") && descLine.contains("接触"), descLine);

        // 锚点提示：这三条是 actionbar 反馈。缺一条的表现是「施法有反应但玩家不知道为什么
        // 没打到想去的地方」——只影响体验，自检替人盯住键名同步。
        for (String key : new String[]{
                "isekai.message.glyph_anchor_set",
                "isekai.message.glyph_anchor_missing",
                "isekai.message.glyph_anchor_wrong_dim"}) {
            check("[lang] " + key + " 存在（zh）", zh != null && zh.contains("\"" + key + "\":"), key);
            check("[lang] " + key + " 存在（en）", en != null && en.contains("\"" + key + "\":"), key);
        }
    }

    // ------------------------------------------------------------------
    // 旧实现的残留：结构类与文案都不该长回来
    // ------------------------------------------------------------------
    private static void checkNoLeftovers() {
        check("旧的待触发数据结构已删除（GlyphTrigger）",
                !classExists("com.example.isekai_life.glyph.GlyphTrigger"), "类还在");
        check("旧的执行器接口已删除（GlyphTriggerRunner）",
                !classExists("com.example.isekai_life.glyph.GlyphTriggerRunner"), "接口还在");

        String zh = readText(ASSET_ROOT + "lang/zh_cn.json");
        for (String dead : new String[]{
                "isekai.message.glyph_armed",
                "isekai.message.glyph_fired",
                "isekai.message.glyph_expired",
                "isekai.message.glyph_locate_recorded"}) {
            check("[lang] 旧文案已删除：" + dead,
                    zh != null && !zh.contains("\"" + dead + "\":"), dead);
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------
    private static boolean classExists(String name) {
        try {
            Class.forName(name, false, GlyphChecks.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    private static int countRoots(BloodOath job) {
        int roots = 0;
        for (SkillNode node : SkillNode.tree(job)) {
            if (node.requiredId() == null) {
                roots++;
            }
        }
        return roots;
    }

    private static Set<String> learned(String... ids) {
        return new LinkedHashSet<>(Arrays.asList(ids));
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

    private static String readText(String resourcePath) {
        byte[] data = readBytes(resourcePath);
        return data == null ? null : new String(data, StandardCharsets.UTF_8);
    }

    /**
     * 取出某个翻译键所在的那一行。
     *
     * <p>本工程的 lang 是「一键一行」格式，所以按键定位到行、再对行做包含判断，
     * 比解析 JSON 更省事（自检是零依赖的纯 Java main，没有 gson）。</p>
     */
    private static String langLine(String lang, String key) {
        if (lang == null || key == null) {
            return "";
        }
        String needle = "\"" + key + "\":";
        for (String line : lang.split("\n")) {
            if (line.contains(needle)) {
                return line;
            }
        }
        return "";
    }

    private static byte[] readBytes(String resourcePath) {
        try (InputStream in = GlyphChecks.class.getResourceAsStream(resourcePath)) {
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

    /** 从 PNG 头读宽高（宽在偏移 16、高在 20，大端）。 */
    private static int[] pngSize(byte[] data) {
        if (data == null || data.length < 24) {
            return null;
        }
        if ((data[0] & 0xFF) != 0x89 || data[1] != 'P' || data[2] != 'N' || data[3] != 'G') {
            return null;
        }
        int width = ((data[16] & 0xFF) << 24) | ((data[17] & 0xFF) << 16)
                | ((data[18] & 0xFF) << 8) | (data[19] & 0xFF);
        int height = ((data[20] & 0xFF) << 24) | ((data[21] & 0xFF) << 16)
                | ((data[22] & 0xFF) << 8) | (data[23] & 0xFF);
        return new int[]{width, height};
    }
}
