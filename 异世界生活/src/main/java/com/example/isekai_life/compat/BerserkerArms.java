package com.example.isekai_life.compat;

import com.example.isekai_life.skill.BerserkerWeaponRules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * 把「玩家双手拿的是什么」翻译成 {@link BerserkerWeaponRules.Kind}，判定口径全在
 * {@link BerserkerWeaponRules}（纯逻辑，可被 selfCheck 钉住）。
 *
 * <h2>为什么要反射</h2>
 * 与 {@code AssassinArms} 同一个理由：本模组对 EpicFight 保持<b>零编译期依赖</b>，
 * 只读两个公开方法 {@code LivingEntityPatch#getHoldingItemCapability(InteractionHand)}
 * 与 {@code CapabilityItem#getWeaponCategory()}，EF 升级时本模组 jar 不需要重编。
 *
 * <h2>客户端宽松 / 服务端严格</h2>
 * 同一个 {@link #allowsBloodBoiling(Player, boolean)} 被两端调用，但<b>降级方向相反</b>：
 * <ul>
 *   <li><b>客户端</b>（{@code authoritative=false}）：读不到就<b>放行</b>。预判只是提前给提示，
 *       不该因为本地 patch 还没挂上就把按键吃掉——真正的判定在服务端。</li>
 *   <li><b>服务端</b>（{@code authoritative=true}）：EpicFight 已加载却读不到类别时<b>判否</b>并记 WARN。
 *       否则反射一失败，武器限制就静默失效，任何人拿太刀也能放——这等于没做限制。</li>
 *   <li>EpicFight 根本没装：两端都放行（没有武器分类可判，技能本身也不依赖 EF）。</li>
 * </ul>
 *
 * <p>⚠ 与 {@code AssassinArms} 的差异是有意的：刺客那边读不到判否（宁可隐身进不去），
 * 这里客户端要宽松，因为「按了没反应」比「发出去被服务端拒」更难排查。</p>
 */
public final class BerserkerArms {

    // 与 AssassinArms 分开的 logger：两边都会打 [arms] 前缀，日志里分不清是谁在报
    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/arms/berserker");

    private static final String CAPABILITIES_CLASS = "yesman.epicfight.world.capabilities.EpicFightCapabilities";
    private static final String PATCH_CLASS = "yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch";
    private static final String CAPABILITY_ITEM_CLASS = "yesman.epicfight.world.capabilities.item.CapabilityItem";
    private static final String EPICFIGHT_MOD_ID = "epicfight";

    /** 探测失败后隔多久再试（毫秒）。永久缓存会让「装好 EF 后必须重启」变成隐形的坑。 */
    private static final long RETRY_INTERVAL_MS = 5000L;

    private static boolean available;
    private static long lastProbeAt;
    private static String reason = "尚未探测";

    private static Class<?> patchClass;
    private static Method getEntityPatch;
    private static Method getHoldingItemCapability;
    private static Method getWeaponCategory;

    private BerserkerArms() {
    }

    /** 客户端口径：读不到就放行。 */
    public static boolean allowsBloodBoiling(Player player) {
        return allowsBloodBoiling(player, false);
    }

    /**
     * 这名玩家当前的双手配置能否施放「血液沸腾」。
     *
     * @param authoritative {@code true} = 服务端最终判定（读不到就拒绝）；
     *                      {@code false} = 客户端预判（读不到就放行，交给服务端）
     */
    public static boolean allowsBloodBoiling(Player player, boolean authoritative) {
        probe();
        if (player == null) {
            return !authoritative;
        }
        if (!available) {
            return degrade(authoritative, "武器类别读取失败（" + reason + "）");
        }
        try {
            BerserkerWeaponRules.Kind main = readKind(player, InteractionHand.MAIN_HAND);
            if (main == null) {
                return degrade(authoritative, "读不到主手武器类别");
            }
            ItemStack offHand = player.getItemInHand(InteractionHand.OFF_HAND);
            boolean offEmpty = offHand.isEmpty();
            BerserkerWeaponRules.Kind off = BerserkerWeaponRules.Kind.EMPTY;
            if (!offEmpty) {
                BerserkerWeaponRules.Kind read = readKind(player, InteractionHand.OFF_HAND);
                off = read == null ? BerserkerWeaponRules.Kind.OTHER : read;
            }
            return BerserkerWeaponRules.allowsBloodBoiling(main, offEmpty, off);
        } catch (Throwable error) {
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            return degrade(authoritative, "读武器类别抛异常（" + reason + "）");
        }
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
            // 没装 EF：没有武器分类可判，放行（与改动前行为一致）
            return true;
        }
        LOGGER.warn("[arms] 服务端武器判定降级为拒绝：{}（EF 已加载，限制不能静默失效）", why);
        return false;
    }

    /** 读某只手武器的种类；读不到返回 {@code null}（与「空手」区分开）。 */
    private static BerserkerWeaponRules.Kind readKind(Player player, InteractionHand hand) throws Exception {
        Object patch = getEntityPatch.invoke(null, player, patchClass);
        if (patch == null) {
            return null;
        }
        Object capability = getHoldingItemCapability.invoke(patch, hand);
        if (capability == null) {
            return null;
        }
        Object category = getWeaponCategory.invoke(capability);
        String categoryName;
        if (category == null) {
            categoryName = null;
        } else if (category instanceof Enum<?> constant) {
            // EpicFight 的 WeaponCategories 与各附属的自定义类别都是枚举；name() 就是 GREATSWORD/LONGSWORD 这类
            categoryName = constant.name();
        } else {
            categoryName = String.valueOf(category);
        }
        return BerserkerWeaponRules.kindOf(categoryName, itemHint(player.getItemInHand(hand)));
    }

    /**
     * 物品线索：类名 + 注册名。
     *
     * <p>镰刀没有独立武器类别（见 {@link BerserkerWeaponRules} 的类注释），靠这两个字符串认：
     * Nightfall 的物品类叫 {@code ScytheItem}，黎明之日的注册名是 {@code epicfight_dd:scythe}。</p>
     */
    private static String itemHint(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        return stack.getItem().getClass().getName() + " "
                + BuiltInRegistries.ITEM.getKey(stack.getItem());
    }

    /**
     * 探测一次；失败后可重试（间隔 {@link #RETRY_INTERVAL_MS}）。
     *
     * <p>⚠ 以前是「探测一次就永久缓存失败」，结果是：先开游戏后装 EF / EF 热重载之后，
     * 武器判定永远不可用，只能重启客户端。</p>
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
            LOGGER.info("[arms] 狂战士武器判定入口已就绪（EpicFight 武器类别 + 物品线索）");
        } catch (Throwable error) {
            available = false;
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            LOGGER.info("[arms] 武器类别暂不可用（{} 秒后重试）: {}", RETRY_INTERVAL_MS / 1000L, reason);
        }
    }

    public static String statusLine() {
        probe();
        return available ? "可用" : ("不可用（" + reason + "，会自动重试）");
    }
}
