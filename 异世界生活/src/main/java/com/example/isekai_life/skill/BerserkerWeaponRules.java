package com.example.isekai_life.skill;

import java.util.Locale;

/**
 * 狂战士「血液沸腾」的可用武器规则——<b>纯逻辑，不引用任何 Minecraft / EpicFight 类</b>。
 *
 * <h2>为什么单独抽一个类</h2>
 * 规则要同时被三处使用：服务端施放入口（最终判定）、客户端按键前预判、以及
 * {@code gradlew selfCheck} 的断言。前两处能碰 MC 类，断言不行（本工程路径含中文，
 * Gradle test worker 起不来，断言是零依赖 main）。所以把「怎么判」放在这里，
 * 把「怎么读到武器类别」留给 {@code compat.BerserkerArms}。这样断言能覆盖全部分支，
 * 不必进游戏试武器。
 *
 * <h2>规则（用户口径）</h2>
 * <ul>
 *   <li>主手<b>大剑</b>（EpicFight {@code WeaponCategories.GREATSWORD}）：允许；</li>
 *   <li><b>双持剑</b>：主手与副手都是 {@code SWORD} 才允许（与项目现有「双持匕首」同一判定形态）；</li>
 *   <li><b>单手斧</b>：{@code AXE} 且<b>副手必须空</b>（副手拿盾/别的任何东西都拒）；</li>
 *   <li><b>镰刀</b>：允许；</li>
 *   <li>其余（太刀 {@code TACHI}、长剑 {@code LONGSWORD}、匕首、矛、空手……）一律拒绝。</li>
 * </ul>
 *
 * <h2>镰刀为什么不用武器类别判</h2>
 * EpicFight 的 {@code CapabilityItem.WeaponCategories} 里<b>没有 SCYTHE</b>（1.20.1 / EF 20.14 实测：
 * {@code NOT_WEAPON, AXE, FIST, GREATSWORD, HOE, PICKAXE, SHOVEL, SWORD, UCHIGATANA, SPEAR,
 * TACHI, TRIDENT, LONGSWORD, DAGGER, SHIELD, RANGED}）。整合包里两把镰刀也没有独立类别：
 * <ul>
 *   <li>EpicFight Nightfall 的「赤月」{@code efn:crimson_moon} 把能力注册成 {@code LONGSWORD}；</li>
 *   <li>黎明之日的 {@code epicfight_dd:scythe} 注册在自己的能力预设里。</li>
 * </ul>
 * 用 {@code LONGSWORD} 当镰刀会把 EpicFight 本体的铁/钻石<b>长剑</b>（{@code iron_longsword} 等）
 * 一起放行，违反「其他武器一律不能释放」。所以镰刀这一档按<b>物品自身</b>认：
 * 类名或注册名里带 {@code scythe}（Nightfall 的物品类是 {@code ScytheItem}，
 * 黎明之日的注册名是 {@code epicfight_dd:scythe}）。这一档是唯一的「名字约定」，
 * 其余三档全部走 EpicFight 的武器类别。
 */
public final class BerserkerWeaponRules {

    /** 主手武器的种类（只保留规则关心的几档）。 */
    public enum Kind {
        /** 大剑：{@code GREATSWORD}。 */
        GREATSWORD,
        /** 单手剑：{@code SWORD}，只有「双手各一把」才算允许。 */
        SWORD,
        /** 单手斧：{@code AXE}，副手必须空。 */
        AXE,
        /** 镰刀：名字约定（见类注释），与类别无关。 */
        SCYTHE,
        /** 长剑：{@code LONGSWORD}，EpicFight 里是独立武器，<b>不是</b>镰刀。 */
        LONG_SWORD,
        /** 其它 EpicFight 武器（太刀、匕首、矛、三叉戟……）。 */
        OTHER,
        /** 空手 / 读不到类别。 */
        EMPTY
    }

    private BerserkerWeaponRules() {
    }

    /**
     * 把「EpicFight 武器类别名 + 物品自身线索」翻译成 {@link Kind}。
     *
     * @param categoryName EpicFight {@code CapabilityItem#getWeaponCategory()} 的枚举名，
     *                     例如 {@code "GREATSWORD"} / {@code "LONGSWORD"}；{@code null} 表示读不到（空手/非武器）
     * @param itemHint     物品的类名 + 注册名（任意大小写，建议小写拼接）；用来认镰刀。
     *                     {@code null} 视为没有线索
     * @return 武器种类；{@code categoryName} 为空且没有镰刀线索时返回 {@link Kind#EMPTY}
     */
    public static Kind kindOf(String categoryName, String itemHint) {
        // ⚠ 顺序要紧：镰刀必须先判。整合包里的镰刀注册成 LONGSWORD，
        //   若先按类别分支走，它会落到 LONG_SWORD 被拒——玩家的镰刀就成了「不能用」。
        String hint = itemHint == null ? "" : itemHint.toLowerCase(Locale.ROOT);
        if (hint.contains("scythe")) {
            return Kind.SCYTHE;
        }
        if (categoryName == null || categoryName.isBlank()) {
            return Kind.EMPTY;
        }
        return switch (categoryName.trim().toUpperCase(Locale.ROOT)) {
            case "GREATSWORD" -> Kind.GREATSWORD;
            case "SWORD" -> Kind.SWORD;
            case "AXE" -> Kind.AXE;
            case "LONGSWORD" -> Kind.LONG_SWORD;
            case "EMPTY" -> Kind.EMPTY;
            default -> Kind.OTHER;
        };
    }

    /**
     * 当前双手配置能不能放「血液沸腾」。
     *
     * @param main     主手种类
     * @param offEmpty 副手是否为空
     * @param off      副手种类（副手为空时可传 {@link Kind#EMPTY}）
     * @return {@code true} 表示允许施放
     */
    public static boolean allowsBloodBoiling(Kind main, boolean offEmpty, Kind off) {
        if (main == null) {
            return false;
        }
        return switch (main) {
            // 大剑、镰刀都是双手武器，规则没限制副手
            case GREATSWORD, SCYTHE -> true;
            // 双持剑：副手必须也是剑（副手拿盾/空手都不算双持）
            case SWORD -> !offEmpty && off == Kind.SWORD;
            // 单手斧：副手必须空——拿盾（SHIELD）或任何东西都拒
            case AXE -> offEmpty;
            default -> false;
        };
    }
}
