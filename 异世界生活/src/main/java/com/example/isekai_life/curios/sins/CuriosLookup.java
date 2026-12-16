package com.example.isekai_life.curios.sins;

import com.example.isekai_life.registry.ModEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;

/**
 * 七宗罪饰品的软依赖佩戴检测。
 *
 * <p>刻意<b>不</b>编译期引用 Curios 的任何类型：Curios 整条路径都走
 * {@code ModList#isLoaded} + 反射。没装 Curios、Curios API 变动或反射失败时，
 * 静默退回「玩家背包前 9 格 + 副手」的兜底检查，保证单装本模组也能测试饰品效果，
 * 且永不抛出 {@link NoClassDefFoundError}。</p>
 */
public final class CuriosLookup {

    private static final String CURIOS_MOD_ID = "curios";
    private static final String CURIOS_API_CLASS = "top.theillusivec4.curios.api.CuriosApi";
    private static final String CURIOS_HANDLER_CLASS =
            "top.theillusivec4.curios.api.type.capability.ICuriosItemHandler";

    private CuriosLookup() {
    }

    /** 是否佩戴指定饰品：先查 Curios 装备栏，再兜底查快捷栏前 9 格与副手。 */
    public static boolean isWearing(LivingEntity entity, Item item) {
        if (entity == null || item == null) {
            return false;
        }
        if (isWearingCurios(entity, item)) {
            return true;
        }
        if (entity instanceof Player player) {
            // 兜底：未装 Curios（或 Curios 调用失败）时，把快捷栏 0~8 + 副手当作装备栏
            for (int slot = 0; slot < 9; slot++) {
                if (player.getInventory().getItem(slot).is(item)) {
                    return true;
                }
            }
            return player.getOffhandItem().is(item);
        }
        return false;
    }

    /**
     * 按 {@code isekai_life:<itemId>} 查佩戴，方便其他模块解耦调用
     * （调用方不需要引用具体的 RegistryObject）。
     */
    public static boolean isWearingById(LivingEntity entity, String itemId) {
        if (entity == null || itemId == null || itemId.isEmpty()) {
            return false;
        }
        ResourceLocation id;
        try {
            id = new ResourceLocation("isekai_life", itemId);
        } catch (Exception invalidId) {
            return false;
        }
        Item item = ForgeRegistries.ITEMS.getValue(id);
        return item != null && isWearing(entity, item);
    }

    /** 是否处于【盛宴】药水效果下（暴食饰品的联动效果）。 */
    public static boolean hasFeastEffect(LivingEntity entity) {
        return entity != null && entity.hasEffect(ModEffects.FEAST.get());
    }

    /**
     * 反射扫描 Curios 装备栏。任何一步失败都当作「没找到」，交给调用方走背包兜底。
     * 这里只直接引用 Forge 自带类型（LazyOptional / IItemHandler），不触碰 Curios 类。
     */
    private static boolean isWearingCurios(LivingEntity entity, Item item) {
        if (!ModList.get().isLoaded(CURIOS_MOD_ID)) {
            return false;
        }
        try {
            Class<?> apiClass = Class.forName(CURIOS_API_CLASS);
            Method getInventory = apiClass.getMethod("getCuriosInventory", LivingEntity.class);
            Object lazyOptional = getInventory.invoke(null, entity);
            if (!(lazyOptional instanceof LazyOptional<?> optional) || !optional.isPresent()) {
                return false;
            }
            Object handler = optional.resolve();
            if (handler == null) {
                return false;
            }
            Class<?> handlerInterface = Class.forName(CURIOS_HANDLER_CLASS);
            Object equipped = handlerInterface.getMethod("getEquippedCurios").invoke(handler);
            if (equipped instanceof IItemHandler itemHandler) {
                for (int slot = 0; slot < itemHandler.getSlots(); slot++) {
                    if (itemHandler.getStackInSlot(slot).is(item)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
            // 软依赖：Curios 缺失、API 变动或反射访问失败时静默回退到背包兜底
        }
        return false;
    }
}
