package com.example.isekai_life.brewing;

import com.example.isekai_life.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 永效炼金戒指：stacksTo(1)、Rarity.RARE。
 *
 * <p>效果 ID 存在物品 NBT {@code "isekai:ring_effect"} 中，只接受白名单里的原版效果
 * （{@link #WHITELIST}），按固定 Lv.I（amplifier 0）赋予。</p>
 *
 * <p>事件监听每 20 tick 检查玩家是否佩戴/携带该戒指：主副手、物品栏、装备栏，
 * 以及装了 Curios 时的饰品槽（反射读取，避免引入 Curios 的编译期依赖）。</p>
 */
@Mod.EventBusSubscriber(modid = "isekai_life")
public class ItemAlchemyRing extends Item {

    /** 戒指效果 ID 的 NBT 键。 */
    public static final String TAG_RING_EFFECT = "isekai:ring_effect";

    /** Lv.I 对应的 amplifier。 */
    public static final int LEVEL_I_AMPLIFIER = 0;

    /** 每次施加时长 40 tick：每 20 tick 刷新一次，留足余量避免闪烁。 */
    private static final int EFFECT_DURATION_TICKS = 40;

    /** 白名单效果 path（均为原版效果，统一按 Lv.I 赋予）。 */
    public static final Set<String> WHITELIST = Set.of(
            "speed", "haste", "strength", "regeneration", "resistance",
            "fire_resistance", "night_vision", "water_breathing", "invisibility",
            "luck", "slow_falling", "jump_boost", "absorption", "health_boost",
            "saturation", "dolphins_grace", "conduit_power");

    public ItemAlchemyRing(Properties properties) {
        super(properties);
    }

    /** 读取戒指存的原始效果 ID；缺失或为空返回 {@code null}。 */
    @Nullable
    public static String getStoredEffectId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_RING_EFFECT)) {
            return null;
        }
        String raw = tag.getString(TAG_RING_EFFECT);
        return raw.isBlank() ? null : raw;
    }

    /**
     * 写入白名单内的效果 ID（接受 {@code "speed"} 或 {@code "minecraft:speed"}）。
     * 不在白名单或无法解析时拒绝写入并返回 false。
     */
    public static boolean setStoredEffect(ItemStack stack, String effectId) {
        String normalized = normalizeWhitelisted(effectId);
        if (stack == null || normalized == null) {
            return false;
        }
        stack.getOrCreateTag().putString(TAG_RING_EFFECT, normalized);
        return true;
    }

    /** 把原始 ID 规范成 {@code "minecraft:<path>"}；不在白名单返回 null。 */
    @Nullable
    private static String normalizeWhitelisted(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String id = raw.trim().toLowerCase(Locale.ROOT);
        if (!id.contains(":")) {
            id = "minecraft:" + id;
        }
        if (!id.startsWith("minecraft:")) {
            return null;
        }
        String path = id.substring("minecraft:".length());
        return WHITELIST.contains(path) ? id : null;
    }

    /** 解析成实际效果对象；不在白名单或注册表查不到时返回 null。 */
    @Nullable
    public static MobEffect resolveEffect(String raw) {
        String normalized = normalizeWhitelisted(raw);
        if (normalized == null) {
            return null;
        }
        ResourceLocation key = ResourceLocation.tryParse(normalized);
        return key == null ? null : BuiltInRegistries.MOB_EFFECT.get(key);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Player player = event.player;
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (player.tickCount % 20 != 0) {
            return;
        }
        applyActiveRingEffects(player);
    }

    /** 检查并赋予玩家当前携带的全部戒指效果（每 20 tick 刷新）。 */
    public static void applyActiveRingEffects(Player player) {
        if (player == null) {
            return;
        }
        applyFromStack(player, player.getMainHandItem());
        applyFromStack(player, player.getOffhandItem());
        for (ItemStack stack : player.getInventory().items) {
            applyFromStack(player, stack);
        }
        for (ItemStack stack : player.getInventory().armor) {
            applyFromStack(player, stack);
        }
        forEachCuriosRing(player, stack -> applyFromStack(player, stack));
    }

    private static void applyFromStack(Player player, ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.is(ModItems.ALCHEMY_RING.get())) {
            return;
        }
        MobEffect effect = resolveEffect(getStoredEffectId(stack));
        if (effect == null) {
            return;
        }
        MobEffectInstance current = player.getEffect(effect);
        // 不覆盖更高等级或更久的外部同效果
        if (current != null && (current.getAmplifier() > LEVEL_I_AMPLIFIER
                || current.getDuration() > EFFECT_DURATION_TICKS + 10)) {
            return;
        }
        player.addEffect(new MobEffectInstance(effect, EFFECT_DURATION_TICKS,
                LEVEL_I_AMPLIFIER, false, false, true));
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        MobEffect effect = resolveEffect(getStoredEffectId(stack));
        if (effect == null) {
            tooltip.add(Component.translatable("isekai.ring_effect.none").withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(Component.translatable("isekai.ring_effect.label", effect.getDisplayName())
                    .withStyle(ChatFormatting.AQUA));
        }
    }

    /** 反射遍历 Curios 饰品槽里佩戴的戒指（未装 Curios 或接口不匹配时静默跳过）。 */
    private static void forEachCuriosRing(Player player, Consumer<ItemStack> consumer) {
        if (!ModList.get().isLoaded("curios")) {
            return;
        }
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Object inventoryOptional = api.getMethod("getCuriosInventory", LivingEntity.class)
                    .invoke(null, player);
            if (!(inventoryOptional instanceof LazyOptional<?> lazy) || !lazy.isPresent()) {
                return;
            }
            Object handler = lazy.orElse(null);
            if (handler == null) {
                return;
            }
            Class<?> handlerIface = Class.forName(
                    "top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            Map<?, ?> curios = (Map<?, ?>) handlerIface.getMethod("getCurios").invoke(handler);
            if (curios == null) {
                return;
            }
            Class<?> stacksHandlerIface = Class.forName(
                    "top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler");
            Class<?> dynamicIface = Class.forName(
                    "top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler");
            Method getStacks = stacksHandlerIface.getMethod("getStacks");
            Method getSlots = dynamicIface.getMethod("getSlots");
            Method getStackInSlot = dynamicIface.getMethod("getStackInSlot", int.class);
            for (Object entry : curios.values()) {
                Object stacks = getStacks.invoke(entry);
                if (stacks == null) {
                    continue;
                }
                int slots = (int) getSlots.invoke(stacks);
                for (int i = 0; i < slots; i++) {
                    Object slotStack = getStackInSlot.invoke(stacks, i);
                    if (slotStack instanceof ItemStack ringStack && !ringStack.isEmpty()
                            && ringStack.is(ModItems.ALCHEMY_RING.get())) {
                        consumer.accept(ringStack);
                    }
                }
            }
        } catch (Throwable ignored) {
            // Curios 未装 / 版本接口变化：物品栏与装备栏的主路径仍然有效
        }
    }
}
