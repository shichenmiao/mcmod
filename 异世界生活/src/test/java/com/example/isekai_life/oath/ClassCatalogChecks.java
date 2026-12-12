package com.example.isekai_life.oath;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 职业目录自检：{@link BloodOath} 的六条职业 + 六张独立图标。
 *
 * <h2>为什么这几条值得写成断言</h2>
 * 职业界面最容易出现的不是渲染错误，而是<b>数据与资源悄悄错位</b>：
 * <ul>
 *   <li>加了职业却忘了画图标 → 界面上是一个黑方块，只有进游戏才看得见；</li>
 *   <li>六个职业共用一张图 → 玩家分不清谁是谁，代码里却完全「正常」；</li>
 *   <li>把「筹备中」的职业改成可刻印（或反过来） → 按钮亮了但服务端拒绝，玩家以为卡了；</li>
 *   <li>图标尺寸不是 32x32 → {@code blit} 只画出一角，dev 环境看着像「贴图坏了」。</li>
 * </ul>
 *
 * <p>这几条都是纯数据判断，不碰 Minecraft 类，所以能挂在 {@code gradlew selfCheck} 上
 * （本工程路径含中文，Gradle test worker 起不来，见 README 第 6.3 节）。</p>
 */
public final class ClassCatalogChecks {

    /** 界面上卡片的顺序就是枚举顺序，这里钉死，改顺序必须同步改预期。 */
    private static final String EXPECTED_ORDER = "berserker,swordsman,assassin,priest,ranger,magician";

    /** 图标必须正好 32x32：{@code BloodOathScreen} 按 32 像素 blit，尺寸不对会只画出一角。 */
    private static final int ICON_SIZE = 32;

    private static final String ICON_PREFIX = "textures/gui/class_";
    private static final String ASSET_ROOT = "/assets/isekai_life/";

    private static int failures;
    private static int total;

    private ClassCatalogChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        BloodOath[] catalog = BloodOath.catalog();
        List<String> ids = new ArrayList<>();
        for (BloodOath oath : catalog) {
            ids.add(oath.id());
        }

        check("职业目录恰好 6 条", catalog.length == 6, "实际 " + catalog.length + " 条");
        check("职业顺序与界面预期一致",
                EXPECTED_ORDER.equals(String.join(",", ids)),
                "实际 " + String.join(",", ids));

        // id 唯一：id 是存档字段，重复会让 byId 永远命中第一个
        Set<String> uniqueIds = new HashSet<>(ids);
        check("职业 id 唯一", uniqueIds.size() == ids.size(),
                ids.size() + " 条里只有 " + uniqueIds.size() + " 个不同 id");

        // 只有狂战士可刻印
        BloodOath[] selectable = BloodOath.selectable();
        List<String> selectableIds = new ArrayList<>();
        for (BloodOath oath : selectable) {
            selectableIds.add(oath.id());
        }
        // 当前版本起六条血誓都可以刻印（含本轮新增的魔法师）
        check("可刻印职业恰好 6 条（全部血誓都已开放）",
                selectable.length == 6, "实际 " + selectableIds);
        check("可刻印职业的顺序与目录一致",
                EXPECTED_ORDER.equals(String.join(",", selectableIds)),
                "实际 " + String.join(",", selectableIds));

        // NONE 不参与界面，也不该有图标
        check("NONE 没有图标路径", BloodOath.NONE.iconPath() == null,
                String.valueOf(BloodOath.NONE.iconPath()));
        check("NONE 不在职业目录里",
                !Arrays.asList(catalog).contains(BloodOath.NONE), "目录里混入了 NONE");

        // 每个职业：key 结构、图标路径、图标资源
        Set<Integer> iconFingerprints = new HashSet<>();
        for (BloodOath oath : catalog) {
            String id = oath.id();
            String tag = "[" + id + "] ";

            check(tag + "nameKey 结构正确",
                    ("isekai.oath." + id).equals(oath.nameKey()),
                    "实际 " + oath.nameKey());
            check(tag + "descKey 结构正确",
                    (oath.nameKey() + ".desc").equals(oath.descKey()),
                    "实际 " + oath.descKey());
            check(tag + "roleKey 结构正确",
                    (oath.nameKey() + ".role").equals(oath.roleKey()),
                    "实际 " + oath.roleKey());

            String iconPath = oath.iconPath();
            check(tag + "图标路径正确",
                    iconPath != null
                            && iconPath.equals(ICON_PREFIX + id + ".png")
                            && !iconPath.contains(".."),
                    "实际 " + iconPath);

            byte[] png = readAsset(ASSET_ROOT + iconPath);
            if (png == null) {
                check(tag + "图标资源存在", false, "classpath 找不到 " + ASSET_ROOT + iconPath);
                continue;
            }
            check(tag + "图标资源存在", true, png.length + " 字节");

            int[] size = pngSize(png);
            check(tag + "图标尺寸 32x32",
                    size != null && size[0] == ICON_SIZE && size[1] == ICON_SIZE,
                    size == null ? "不是合法 PNG" : size[0] + "x" + size[1]);

            iconFingerprints.add(Arrays.hashCode(png));
        }

        // 「每个职业必须有各自独立的图标」——字节指纹相同的两张图就是同一张图
        check("六张职业图标互不相同",
                iconFingerprints.size() == catalog.length,
                iconFingerprints.size() + " 张不同 / " + catalog.length + " 条职业");

        System.out.println(String.format(Locale.ROOT,
                "CLASSCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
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

    private static byte[] readAsset(String resourcePath) {
        try (InputStream in = ClassCatalogChecks.class.getResourceAsStream(resourcePath)) {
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

    /**
     * 从 PNG 头里读宽高。
     *
     * <p>PNG 布局：8 字节签名 + 4 字节块长度 + "IHDR" + 4 字节宽 + 4 字节高。
     * 所以宽在偏移 16，高在偏移 20，大端。为了不引入 ImageIO（那是 java.desktop，
     * 在部分精简运行时里没有），这里手读 8 个字节。</p>
     */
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
