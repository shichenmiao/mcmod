package com.example.isekai_life.compat;

import com.example.isekai_life.skill.AssassinRules;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * 刺客的可用武器判定：只认「单持匕首」与「双持匕首」。
 *
 * <h2>判定口径</h2>
 * <ul>
 *   <li><b>主手必须是匕首</b> —— 走 Epic Fight 的武器分类（{@code WeaponCategory.DAGGER}），
 *       而不是按物品类名/注册名猜。这样只要是 EF 认作匕首的武器（原版附属、重生、其它整合包里的匕首）
 *       都自动覆盖，不用维护白名单；</li>
 *   <li><b>副手只能空着或者也是匕首</b> —— 副手拿盾/剑/斧一律不放行（「双持匕首」指两把匕首）；</li>
 *   <li>空手、剑、斧、锤、弓……都不是 DAGGER，天然被拒。</li>
 * </ul>
 *
 * <h2>为什么用反射</h2>
 * 本模组与 Epic Fight 之间一直保持零编译期依赖（EF 升级时 jar 不用重编）。
 * 这里只读两个公开方法：{@code LivingEntityPatch#getHoldingItemCapability(InteractionHand)} 与
 * {@code CapabilityItem#getWeaponCategory()}，拿不到就降级成「放行」——宁可让武器限制失效，
 * 也不能因为反射失败把刺客整个职业锁死。
 */
public final class AssassinArms {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/arms");

    private static final String CAPABILITIES_CLASS = "yesman.epicfight.world.capabilities.EpicFightCapabilities";
    private static final String PATCH_CLASS = "yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch";
    private static final String CAPABILITY_ITEM_CLASS = "yesman.epicfight.world.capabilities.item.CapabilityItem";
    // ⚠ 坑：DAGGER 不在接口 WeaponCategory 上，而在它的枚举实现
    // CapabilityItem$WeaponCategories（javap 核对过：DAGGER 是 public static final 字段）。
    // 按接口去找字段会 NoSuchFieldException，然后整条武器限制降级成「放行」。
    private static final String WEAPON_CATEGORY_CLASS =
            "yesman.epicfight.world.capabilities.item.CapabilityItem$WeaponCategories";

    private static boolean probed;
    private static boolean available;
    private static String reason = "尚未探测";

    private static Method getEntityPatch;
    private static Method getHoldingItemCapability;
    private static Method getWeaponCategory;
    private static Object daggerCategory;

    private AssassinArms() {
    }

    /**
     * 这名玩家当前是否满足刺客的武器要求。
     *
     * <p>反射不可用（没装 EF / EF 改签名）时返回 {@code true}：武器限制是附加约束，
     * 探测失败时的正确行为是「不限制」，而不是把职业锁死。</p>
     */
    public static boolean isAllowed(ServerPlayer player) {
        probe();
        if (!available) {
            return true;
        }
        boolean mainDagger = isDagger(player, InteractionHand.MAIN_HAND);
        ItemStack offHand = player.getItemInHand(InteractionHand.OFF_HAND);
        boolean offEmpty = offHand.isEmpty();
        boolean offDagger = !offEmpty && isDagger(player, InteractionHand.OFF_HAND);
        return AssassinRules.allowsDaggerLoadout(mainDagger, offEmpty, offDagger);
    }

    private static boolean isDagger(ServerPlayer player, InteractionHand hand) {
        try {
            Object patch = getEntityPatch.invoke(null, player, Class.forName(PATCH_CLASS));
            if (patch == null) {
                return false;
            }
            Object capability = getHoldingItemCapability.invoke(patch, hand);
            if (capability == null) {
                return false;
            }
            Object category = getWeaponCategory.invoke(capability);
            return category != null && category.equals(daggerCategory);
        } catch (Throwable error) {
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            LOGGER.warn("[arms] 读取武器分类失败，本次按「非匕首」处理: {}", reason);
            return false;
        }
    }

    /** 探测一次（幂等）。 */
    private static synchronized void probe() {
        if (probed) {
            return;
        }
        probed = true;
        try {
            Class<?> capabilities = Class.forName(CAPABILITIES_CLASS);
            Class<?> patch = Class.forName(PATCH_CLASS);
            Class<?> capabilityItem = Class.forName(CAPABILITY_ITEM_CLASS);

            getEntityPatch = capabilities.getMethod("getEntityPatch",
                    net.minecraft.world.entity.Entity.class, Class.class);
            getHoldingItemCapability = patch.getMethod("getHoldingItemCapability", InteractionHand.class);
            getWeaponCategory = capabilityItem.getMethod("getWeaponCategory");

            Class<?> weaponCategory = Class.forName(WEAPON_CATEGORY_CLASS);
            daggerCategory = weaponCategory.getField("DAGGER").get(null);

            available = true;
            reason = "可用";
            LOGGER.info("[arms] 武器分类入口已就绪：匕首 = {}.DAGGER", WEAPON_CATEGORY_CLASS);
        } catch (Throwable error) {
            available = false;
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            LOGGER.info("[arms] 武器分类不可用（武器限制将不生效）: {}", reason);
        }
    }

    public static String statusLine() {
        probe();
        return available ? "可用" : ("不可用（" + reason + "）");
    }

    /**
     * 供 selfCheck 钉住「DAGGER 在枚举实现上」这个坑。
     *
     * <p>接口 {@code WeaponCategory} 上<b>没有</b> {@code DAGGER} 字段（javap 核对：
     * 它只有 {@code ENUM_MANAGER}）。写成接口名 → {@code NoSuchFieldException} →
     * {@code available=false} → 武器限制整条静默降级成「放行」，真机上表现为「拿剑也能隐身」，
     * 而日志里只有一行 INFO。所以把类名暴露出来给断言读。</p>
     */
    public static String weaponCategoriesClassName() {
        return WEAPON_CATEGORY_CLASS;
    }
}
