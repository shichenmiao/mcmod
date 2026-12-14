package com.example.isekai_life.compat;

import com.example.isekai_life.skill.SkillNode;
import com.example.isekai_life.skill.WeaponRules;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * 把「玩家双手拿的是什么」翻译成 {@link WeaponRules.WeaponKind}，并按
 * {@link WeaponRules.WeaponProfile} 判定能不能用——规则全在 {@code WeaponRules}（纯逻辑，
 * 可被 selfCheck 钉住），这里只做 MC 侧的读取与降级。
 *
 * <h2>为什么反射（与 BerserkerArms 同款）</h2>
 * 本模组对 EpicFight 保持<b>零编译期依赖</b>：只读两个公开方法
 * {@code LivingEntityPatch#getHoldingItemCapability(InteractionHand)} 与
 * {@code CapabilityItem#getWeaponCategory()}，EF 升级时本模组 jar 不用重编。
 * 探测失败后每 {@value #RETRY_INTERVAL_MS} 毫秒重试一次（永久缓存失败会让
 * 「先开游戏后装 EF」变成必须重启的隐形坑）。
 *
 * <h2>比 BerserkerArms 多做的一件事：原版回退</h2>
 * 武器门禁覆盖全部 12 个流派，纯 EF 口径在两种情况下会误伤：
 * <ul>
 *   <li><b>没装 EF</b>：任何武器都读不到类别，门禁等于全禁（或全放，取决于降级方向），
 *       而原版的剑 / 斧 / 弓 / 弩 / 箭 / 盾本来就能靠 {@code instanceof} 准确识别；</li>
 *   <li><b>装了 EF 但读不到类别</b>（patch 还没挂上、自定义物品没注册能力）：原版类型仍可信。</li>
 * </ul>
 * 所以读取顺序是「EF 类别 → 原版物品类型 → 物品名字线索 → OTHER」，四条兜底才落到「认不出」。
 *
 * <h2>客户端宽松 / 服务端严格</h2>
 * 与 {@link BerserkerArms} 相反的方向 <b>不</b>复用：这里是「读不到」才降级，
 * 客户端放行（预判不该吃按键）、服务端在 EF 装着时判否（否则门禁静默失效）。
 * 能读到 {@link WeaponRules.WeaponKind#OTHER} 时两端都按「不认识的武器」保守拒绝。
 */
public final class WeaponGate {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/arms/weapon_gate");

    private static final String CAPABILITIES_CLASS = "yesman.epicfight.world.capabilities.EpicFightCapabilities";
    private static final String PATCH_CLASS = "yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch";
    private static final String CAPABILITY_ITEM_CLASS = "yesman.epicfight.world.capabilities.item.CapabilityItem";
    private static final String EPICFIGHT_MOD_ID = "epicfight";

    /** 探测失败后隔多久再试（毫秒）。 */
    private static final long RETRY_INTERVAL_MS = 5000L;

    private static boolean available;
    private static long lastProbeAt;
    private static String reason = "尚未探测";

    private static Class<?> patchClass;
    private static Method getEntityPatch;
    private static Method getHoldingItemCapability;
    private static Method getWeaponCategory;

    private WeaponGate() {
    }

    /**
     * 读某只手上武器的种类。
     *
     * <p>返回值<b>不会是 {@code null}</b>：空手 → {@link WeaponRules.WeaponKind#EMPTY}；
     * 有东西但认不出 → {@link WeaponRules.WeaponKind#OTHER}。两者语义不同，调用方不能合并
     * （空副手是合法配置，不明物品应按拒绝处理）。</p>
     */
    public static WeaponRules.WeaponKind readKind(Player player, InteractionHand hand) {
        if (player == null || hand == null) {
            return WeaponRules.WeaponKind.EMPTY;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty()) {
            // 空手必须在最前面：否则会落到 OTHER，让「双手武器该空副手」的规则永远不成立
            return WeaponRules.WeaponKind.EMPTY;
        }
        String hint = itemHint(stack);

        // 1) EpicFight 武器类别（可能读不到：没装 EF / patch 未挂 / 物品没注册能力）
        try {
            probe();
            if (available) {
                String category = readCategory(player, hand);
                WeaponRules.WeaponKind byCategory = WeaponRules.kindOf(category, hint);
                if (byCategory != WeaponRules.WeaponKind.EMPTY
                        && byCategory != WeaponRules.WeaponKind.OTHER) {
                    return byCategory;
                }
            }
        } catch (Throwable error) {
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            LOGGER.debug("[weapon-gate] 读 EpicFight 类别失败，改用原版回退: {}", reason);
        }

        // 2) 原版物品类型 + 名字线索（没装 EF 时这是唯一可信来源）
        return vanillaKind(stack, hint);
    }

    /**
     * 这名玩家当前的双手配置是否符合该流派档位。
     *
     * @param authoritative {@code true} = 服务端最终判定（读不到就拒绝）；
     *                      {@code false} = 客户端预判（读不到就放行，交给服务端）
     */
    public static boolean allows(Player player, WeaponRules.WeaponProfile profile, boolean authoritative) {
        if (profile == null || profile == WeaponRules.WeaponProfile.NONE) {
            // 不限武器的节点不触发任何读取，避免给每次左键都加一次反射开销
            return true;
        }
        if (player == null) {
            return !authoritative;
        }
        try {
            WeaponRules.WeaponKind main = readKind(player, InteractionHand.MAIN_HAND);
            ItemStack offStack = player.getItemInHand(InteractionHand.OFF_HAND);
            boolean offEmpty = offStack.isEmpty();
            WeaponRules.WeaponKind off = WeaponRules.WeaponKind.EMPTY;
            if (!offEmpty) {
                off = readKind(player, InteractionHand.OFF_HAND);
            }
            // 禁盾档的兜底：无论主手怎么配，任意手拿盾都拒（规则表以后改错也不会漏盾）
            if (WeaponRules.isShieldForbidden(profile)
                    && (main == WeaponRules.WeaponKind.SHIELD || off == WeaponRules.WeaponKind.SHIELD)) {
                return false;
            }
            return WeaponRules.allows(profile, main, offEmpty, off);
        } catch (Throwable error) {
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            return degrade(authoritative, "读武器类别抛异常（" + reason + "）");
        }
    }

    /** 按节点判定（节点 → 档位的映射在 {@link WeaponRules#profileOf(SkillNode)}）。 */
    public static boolean allowsForNode(Player player, SkillNode node, boolean authoritative) {
        return allows(player, WeaponRules.profileOf(node), authoritative);
    }

    /**
     * 被门禁挡下时给玩家的反馈：ActionBar 一句话，不刷聊天框。
     *
     * <p>为什么要给反馈：门禁发生在「按键之后、动作之前」，没有提示时玩家只会觉得
     * 「按键没反应」，然后反复按——那比直接拒绝更糟。</p>
     */
    public static void notifyBlocked(Player player, WeaponRules.WeaponProfile profile) {
        if (player == null) {
            return;
        }
        player.displayClientMessage(Component.translatable("isekai.message.weapon_gate_blocked"), true);
        LOGGER.debug("[weapon-gate] blocked profile={}", profile);
    }

    /**
     * 读不到时的降级：客户端放行、服务端在「EF 装着」时判否。
     *
     * @return {@code true} = 本次按「不限制」处理
     */
    private static boolean degrade(boolean authoritative, String why) {
        if (!authoritative) {
            return true;
        }
        boolean epicFightLoaded = ModList.get() != null && ModList.get().isLoaded(EPICFIGHT_MOD_ID);
        if (!epicFightLoaded) {
            // 没装 EF：原版回退已经尽力，仍然读不到就没有可依据的武器分类
            return true;
        }
        LOGGER.warn("[weapon-gate] 服务端武器判定降级为拒绝：{}（EF 已加载，门禁不能静默失效）", why);
        return false;
    }

    /**
     * 原版物品类型回退。即使没装 EpicFight 也能准确识别原版武器 / 盾牌 / 箭。
     *
     * <p>顺序：名字线索 → 原版类型。名字线索在前是因为它更具体（例如整合包里的自定义匕首
     * 若同时是 {@code SwordItem}，按名字应判 DAGGER 而不是 SWORD）。</p>
     */
    private static WeaponRules.WeaponKind vanillaKind(ItemStack stack, String hint) {
        WeaponRules.WeaponKind byHint = WeaponRules.kindOf(null, hint);
        if (byHint != WeaponRules.WeaponKind.EMPTY) {
            // 名字线索命中 scythe / spell_book / staff / shield / crossbow / bow / arrow / rapier / tachi / dagger
            return byHint;
        }
        Item item = stack.getItem();
        if (item instanceof ShieldItem) {
            return WeaponRules.WeaponKind.SHIELD;
        }
        // 弩必须早于弓：两者都 extends ProjectileWeaponItem，互不为子类，顺序错了弩会落成弓
        if (item instanceof CrossbowItem) {
            return WeaponRules.WeaponKind.CROSSBOW;
        }
        if (item instanceof BowItem) {
            return WeaponRules.WeaponKind.BOW;
        }
        if (item instanceof ArrowItem) {
            return WeaponRules.WeaponKind.ARROW;
        }
        if (item instanceof SwordItem) {
            return WeaponRules.WeaponKind.SWORD;
        }
        if (item instanceof AxeItem) {
            return WeaponRules.WeaponKind.AXE;
        }
        return WeaponRules.WeaponKind.OTHER;
    }

    /** EF {@code getWeaponCategory()} 的枚举名；读不到返回 {@code null}。 */
    public static boolean isSpear(Player player, InteractionHand hand) {
        probe();
        if (!available) return player.getItemInHand(hand).is(net.minecraft.world.item.Items.TRIDENT);
        try { return "SPEAR".equalsIgnoreCase(readCategory(player,hand)); }
        catch (Exception | LinkageError ignored) { return false; }
    }

    private static String readCategory(Player player, InteractionHand hand) throws Exception {
        Object patch = getEntityPatch.invoke(null, player, patchClass);
        if (patch == null) {
            return null;
        }
        Object capability = getHoldingItemCapability.invoke(patch, hand);
        if (capability == null) {
            return null;
        }
        Object category = getWeaponCategory.invoke(capability);
        if (category == null) {
            return null;
        }
        if (category instanceof Enum<?> constant) {
            // EpicFight 的 WeaponCategories 与各附属的自定义类别都是枚举；name() 就是 GREATSWORD 这类
            return constant.name();
        }
        return String.valueOf(category);
    }

    /** 物品线索：类名 + 注册名（与 BerserkerArms 同款口径，镰刀 / 法术书靠它认）。 */
    private static String itemHint(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return stack.getItem().getClass().getName() + " "
                + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    /**
     * 探测一次；失败后可重试（间隔 {@link #RETRY_INTERVAL_MS}）。
     *
     * <p>⚠ 坑（BerserkerArms 上踩过）：探测一次就永久缓存失败，会让「先开游戏后装 EF」
     * 或 EF 热重载之后门禁永远不可用，只能重启客户端。</p>
     */
    private static synchronized void probe() {
        if (available) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastProbeAt < RETRY_INTERVAL_MS) {
            return;
        }
        lastProbeAt = now;
        try {
            Class<?> capabilities = Class.forName(CAPABILITIES_CLASS);
            patchClass = Class.forName(PATCH_CLASS);
            Class<?> capabilityItem = Class.forName(CAPABILITY_ITEM_CLASS);

            getEntityPatch = capabilities.getMethod("getEntityPatch",
                    net.minecraft.world.entity.Entity.class, Class.class);
            getHoldingItemCapability = patchClass.getMethod("getHoldingItemCapability", InteractionHand.class);
            getWeaponCategory = capabilityItem.getMethod("getWeaponCategory");

            available = true;
            reason = "可用";
            LOGGER.info("[weapon-gate] 武器门禁已就绪（EpicFight 武器类别 + 原版物品回退）");
        } catch (Throwable error) {
            available = false;
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            LOGGER.info("[weapon-gate] 武器类别暂不可用（{} 秒后重试，期间走原版回退）: {}",
                    RETRY_INTERVAL_MS / 1000L, reason);
        }
    }

    /** 诊断行（命令/日志用）。 */
    public static String statusLine() {
        probe();
        return available ? "可用" : ("不可用（" + reason + "，会自动重试；已启用原版物品回退）");
    }
}
