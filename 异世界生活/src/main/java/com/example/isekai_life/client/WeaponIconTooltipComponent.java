package com.example.isekai_life.client;

import com.example.isekai_life.skill.WeaponRules;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 技能树「流派根节点」悬浮框里的<b>武器图标行</b>——把某个 {@link WeaponRules.WeaponProfile}
 * 收哪些武器画成一排 16×16 物品图标；禁盾档在末尾追加一个盾牌并叠红色 {@code ×}。
 *
 * <h2>为什么做成 TooltipComponent 而不是直接画字符串</h2>
 * 原版 tooltip 的背景框尺寸由 {@link ClientTooltipComponent#getWidth(Font)} /
 * {@link ClientTooltipComponent#getHeight()} 决定，再按这两个值画底色。自己往屏幕上硬画图标，
 * 要么底色框不含图标（图标悬在框外），要么得自己重算整套 tooltip 排版（换行、偏移、
 * 屏幕边缘翻转）。走 Forge 的注册表让原版排版器接管背景与定位，本类只回答「多宽多高、画什么」。
 *
 * <h2>注册链</h2>
 * <pre>
 * SkillTreeScreen#render
 *   → graphics.renderTooltip(font, lines, Optional.of(WeaponIconTooltipComponent.of(...)), x, y)
 *   → 原版按 Data.class 查工厂（ClientModEvents#onRegisterTooltipComponents 注册的）
 *   → new WeaponIconTooltipComponent(data).renderImage(...)
 * </pre>
 * 注册事件是 MOD 总线事件，必须写在 {@code Dist.CLIENT} 限定的类里（{@code ClientModEvents}），
 * 否则专用服务端会 NoClassDefFoundError。
 *
 * <h2>为什么图标要「查得到就用外部模组的，查不到就回退原版」</h2>
 * 整合包里镰刀来自 {@code epicfight_dd:scythe}、法术书来自 {@code ars_nouveau:novice_spell_book}，
 * 但它们都不在本模组的编译期依赖里（玩家可能没装、或换了版本改了注册名）。
 * 所以一律走 {@link BuiltInRegistries#ITEM} 按注册名探测，<b>探测失败就退回原版占位物</b>
 * （铁锄 / 书）。tooltip 是纯展示，任何情况下都不该让渲染抛异常把整个技能树界面打黑。
 */
public final class WeaponIconTooltipComponent implements ClientTooltipComponent {

    /** 单个图标边长（原版物品槽尺寸）。 */
    public static final int ICON_SIZE = 16;
    /** 图标步进：16px 图标 + 2px 间隔（任务卡口径的 18px）。 */
    public static final int ICON_STEP = 18;
    /** 行高：16px 图标上下各留 2px，与 tooltip 文字行对齐。 */
    private static final int HEIGHT = 20;
    /** 禁盾角标的红色。 */
    private static final int FORBIDDEN_RED = 0xFFFF3B30;

    /** 回退用的盾牌栈（禁盾角标固定画它，与 profile 列表无关）。 */
    private static final ItemStack SHIELD_ICON = new ItemStack(Items.SHIELD);

    /**
     * 每个档位的图标只构建一次（首次打开技能树时查注册表）。
     *
     * <p>工具提示每帧都会重建 Data，不缓存的话等于每帧做 2~3 次注册表查找；
     * 更重要的是外部模组的注册名探测结果不会在游戏运行中变化，缓存没有失效风险。</p>
     */
    private static final Map<WeaponRules.WeaponProfile, List<ItemStack>> ICON_CACHE =
            new EnumMap<>(WeaponRules.WeaponProfile.class);

    private final Data data;

    /**
     * 由 Forge 的工厂表调用（{@code ClientModEvents#onRegisterTooltipComponents} 注册的方法引用）。
     *
     * <p>必须是 {@code public}：方法引用在<b>另一个类</b>（ClientModEvents）里求值，
     * 同包也不行——private 构造器会让 {@code WeaponIconTooltipComponent::new} 编译失败。</p>
     */
    public WeaponIconTooltipComponent(Data data) {
        this.data = data == null ? of(WeaponRules.WeaponProfile.NONE, false) : data;
    }

    /**
     * 悬浮框的载荷：档位 + 当前是否适配 + 是否禁盾 + 图标列表。
     *
     * <p>实现 {@link TooltipComponent}（空标记接口）是为了让原版 tooltip 管线能把它
     * 和文字行一起排版；真正的绘制在 {@link WeaponIconTooltipComponent#renderImage}。</p>
     *
     * @param profile         流派档位（{@code null} 归一为 {@link WeaponRules.WeaponProfile#NONE}）
     * @param matched         当前手持配置是否适配该档位（决定文字行的颜色，图标行本身不区分）
     * @param shieldForbidden 该档位是否禁盾（为真时末尾画盾牌 + 红叉）
     * @param icons           代表性武器图标，按绘制顺序
     */
    public record Data(WeaponRules.WeaponProfile profile, boolean matched, boolean shieldForbidden,
                       List<ItemStack> icons) implements TooltipComponent {

        public Data {
            // 防御性拷贝：调用方可能在别处复用/修改这个 list
            icons = icons == null ? List.of() : List.copyOf(icons);
            profile = profile == null ? WeaponRules.WeaponProfile.NONE : profile;
        }
    }

    /**
     * 为一个档位构造悬浮框载荷。
     *
     * @param profile 档位；{@code null} 视为不限武器
     * @param matched 当前手持是否适配（由 {@code WeaponGate.allows(player, profile, false)} 实时得出）
     */
    public static Data of(WeaponRules.WeaponProfile profile, boolean matched) {
        WeaponRules.WeaponProfile normalized =
                profile == null ? WeaponRules.WeaponProfile.NONE : profile;
        return new Data(normalized, matched, WeaponRules.isShieldForbidden(normalized),
                iconsOf(normalized));
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    /**
     * 图标行总宽。
     *
     * <p>减掉最后一个图标的 2px 间隔：tooltip 底色框按这个宽度画，多算 2px 会在右侧留一条空带。</p>
     */
    @Override
    public int getWidth(Font font) {
        int count = this.iconCount();
        return count == 0 ? 0 : count * ICON_STEP - (ICON_STEP - ICON_SIZE);
    }

    @Override
    public void renderImage(Font font, int x, int y, GuiGraphics graphics) {
        List<ItemStack> icons = this.data.icons();
        for (int i = 0; i < icons.size(); i++) {
            // renderFakeItem 画的是「GUI 里的物品」，自带 16×16 与光照，不需要自己建渲染上下文
            graphics.renderFakeItem(icons.get(i), x + i * ICON_STEP, y);
        }
        if (!this.data.shieldForbidden()) {
            return;
        }
        int shieldX = x + icons.size() * ICON_STEP;
        graphics.renderFakeItem(SHIELD_ICON, shieldX, y);
        drawForbiddenCross(graphics, shieldX, y);
    }

    /** 图标总数（含禁盾时追加的那一个）。 */
    private int iconCount() {
        return this.data.icons().size() + (this.data.shieldForbidden() ? 1 : 0);
    }

    /**
     * 在盾牌图标<b>右上角</b>叠一个红色 {@code ×}。
     *
     * <p>为什么画在右上而不是正中：盾牌本身要能看清（玩家得知道「这个档位本来想让你拿盾」），
     * 正中画叉会把盾挡住，看起来像「禁止使用这个盾」，而规则是「这个流派不许持盾」。
     * 右上角是小角标，既表意又不遮主体。</p>
     *
     * <p>用 1×1 的 {@code fill} 逐像素描两条对角线（工具提示里没有「画线」原语），
     * 中心取图标右侧 {@value #CROSS_DX}px、顶部 {@value #CROSS_DY}px，半径 {@value #CROSS_RADIUS}px，
     * 全部落在 16×16 图标范围内（不越界盖到别的图标）。</p>
     */
    private static void drawForbiddenCross(GuiGraphics graphics, int iconX, int iconY) {
        int centerX = iconX + CROSS_DX;
        int centerY = iconY + CROSS_DY;
        for (int d = -CROSS_RADIUS; d <= CROSS_RADIUS; d++) {
            graphics.fill(centerX + d, centerY + d, centerX + d + 1, centerY + d + 1, FORBIDDEN_RED);
            graphics.fill(centerX + d, centerY - d, centerX + d + 1, centerY - d + 1, FORBIDDEN_RED);
        }
    }

    /** 红叉中心相对图标左上的 X 偏移（右上角）。 */
    private static final int CROSS_DX = 12;
    /** 红叉中心相对图标左上的 Y 偏移。 */
    private static final int CROSS_DY = 4;
    /** 红叉笔划过的一半半径（像素）。 */
    private static final int CROSS_RADIUS = 3;

    /**
     * 档位 → 图标列表（惰性构建并缓存）。
     *
     * <p>{@link WeaponRules.WeaponProfile#NONE} 返回空表：不限武器的节点不该出现「适配武器」悬浮框，
     * 调用方（技能树界面）本来也不会为它调用本方法，这里兜底成空表而不是抛异常。</p>
     */
    private static List<ItemStack> iconsOf(WeaponRules.WeaponProfile profile) {
        List<ItemStack> cached = ICON_CACHE.get(profile);
        if (cached != null) {
            return cached;
        }
        List<ItemStack> built = buildIcons(profile);
        ICON_CACHE.put(profile, built);
        return built;
    }

    private static List<ItemStack> buildIcons(WeaponRules.WeaponProfile profile) {
        // 外部模组注册名探测只做一次（静态字段），失败就是原版占位物
        ItemStack scythe = lookupOr("epicfight_dd:scythe", Items.IRON_HOE);
        ItemStack spellBook = lookupOr("ars_nouveau:novice_spell_book", Items.BOOK);
        return switch (profile) {
            case NONE -> List.of();
            // 承伤流 / 血魔流：大剑、镰刀、单手斧（两档收的武器集合相同，区别在副手规则）
            case BERSERKER_TANK, BERSERKER_BLOOD -> List.of(
                    stack(Items.NETHERITE_SWORD), copy(scythe), stack(Items.DIAMOND_AXE));
            // 潜行：匕首（原版没有独立匕首，用单手剑占位）
            case ASSASSIN_STEALTH -> List.of(stack(Items.DIAMOND_SWORD));
            // 双持连击：两把单手剑
            case ASSASSIN_COMBO -> List.of(stack(Items.DIAMOND_SWORD), stack(Items.DIAMOND_SWORD));
            // 盾卫：剑 + 盾（这是唯一「盾是正例」的档位，所以不叠加禁盾角标）
            case SWORDSMAN_SHIELD -> List.of(stack(Items.DIAMOND_SWORD), stack(Items.SHIELD));
            // 纯刃：大剑 / 单手剑，禁盾
            case SWORDSMAN_BLADE -> List.of(stack(Items.NETHERITE_SWORD), stack(Items.DIAMOND_SWORD));
            // 游侠两派：弓 + 弩
            case RANGER_EXTREME, RANGER_SWIFT -> List.of(stack(Items.BOW), stack(Items.CROSSBOW));
            // 牧师两派：法术书 + 法杖
            case PRIEST_HEALING, PRIEST_DAMAGE -> List.of(copy(spellBook), stack(Items.BLAZE_ROD));
            // 魔符：法术书 + 法杖
            case MAGICIAN_GLYPH -> List.of(copy(spellBook), stack(Items.BLAZE_ROD));
            // 魔剑士：剑 + 法术书
            case MAGICIAN_SPELLBLADE -> List.of(stack(Items.DIAMOND_SWORD), copy(spellBook));
        };
    }

    /**
     * 按注册名找外部模组的物品，找不到就回退原版物品——<b>绝不抛异常</b>。
     *
     * <p>{@code null} / {@code minecraft:air} 都要当成「没找到」：注册表对未知 id 在不同版本上
     * 可能返回 null、可能返回 AIR，两种都得回退。</p>
     */
    private static ItemStack lookupOr(String itemId, Item fallback) {
        try {
            Item item = BuiltInRegistries.ITEM.get(new ResourceLocation(itemId));
            if (item != null && item != Items.AIR) {
                return new ItemStack(item);
            }
        } catch (Throwable ignored) {
            // 注册名非法 / 注册表尚未冻结 / 外部模组没装：一律回退，tooltip 不能因此崩
        }
        return new ItemStack(fallback);
    }

    private static ItemStack stack(Item item) {
        return new ItemStack(item);
    }

    /** ItemStack 有 count 等可变状态，共享实例容易被下游改脏；图标列表里一律给新实例。 */
    private static ItemStack copy(ItemStack stack) {
        return stack.copy();
    }
}
