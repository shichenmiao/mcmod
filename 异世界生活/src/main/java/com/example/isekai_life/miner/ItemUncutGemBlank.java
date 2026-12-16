package com.example.isekai_life.miner;

import com.example.isekai_life.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * 未雕琢的原石胚（矿工副职业产物）。
 *
 * <p>NBT：{@code "isekai:gem_quality"} 取 {@code common / fine / flawless}，
 * {@code "isekai:gem_affinity"} 存宝石灵性（任意字符串）；tooltip 显示品质与灵性。</p>
 */
public class ItemUncutGemBlank extends Item {

    public static final String TAG_QUALITY = "isekai:gem_quality";
    public static final String TAG_AFFINITY = "isekai:gem_affinity";

    public static final String QUALITY_COMMON = "common";
    public static final String QUALITY_FINE = "fine";
    public static final String QUALITY_FLAWLESS = "flawless";

    public ItemUncutGemBlank(Properties properties) {
        super(properties);
    }

    /** 造一颗带品质与灵性的原石胚。 */
    public static ItemStack create(String quality, String affinity) {
        ItemStack stack = new ItemStack(ModItems.UNCUT_GEM_BLANK.get());
        setQuality(stack, quality);
        setAffinity(stack, affinity);
        return stack;
    }

    /** 读品质；缺失或非法值一律回落到 {@code common}。 */
    public static String getQuality(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return QUALITY_COMMON;
        }
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains(TAG_QUALITY)) {
            return QUALITY_COMMON;
        }
        String raw = tag.getString(TAG_QUALITY).toLowerCase(Locale.ROOT);
        return QUALITY_FINE.equals(raw) || QUALITY_FLAWLESS.equals(raw) ? raw : QUALITY_COMMON;
    }

    /** 写品质；非法值回落到 {@code common}。 */
    public static void setQuality(ItemStack stack, String quality) {
        if (stack == null) {
            return;
        }
        String normalized = quality == null ? QUALITY_COMMON : quality.toLowerCase(Locale.ROOT);
        if (!QUALITY_COMMON.equals(normalized) && !QUALITY_FINE.equals(normalized)
                && !QUALITY_FLAWLESS.equals(normalized)) {
            normalized = QUALITY_COMMON;
        }
        stack.getOrCreateTag().putString(TAG_QUALITY, normalized);
    }

    /** 读灵性（缺失时返回空串）。 */
    public static String getAffinity(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "";
        }
        CompoundTag tag = stack.getTag();
        return tag == null ? "" : tag.getString(TAG_AFFINITY);
    }

    /** 写灵性（空串/空白忽略）。 */
    public static void setAffinity(ItemStack stack, String affinity) {
        if (stack == null || affinity == null || affinity.isBlank()) {
            return;
        }
        stack.getOrCreateTag().putString(TAG_AFFINITY, affinity);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        String quality = getQuality(stack);
        ChatFormatting color = QUALITY_FLAWLESS.equals(quality) ? ChatFormatting.GOLD
                : QUALITY_FINE.equals(quality) ? ChatFormatting.AQUA : ChatFormatting.GRAY;
        tooltip.add(Component.translatable("isekai.gem.quality",
                        Component.translatable("isekai.gem.quality." + quality))
                .withStyle(color));
        String affinity = getAffinity(stack);
        if (!affinity.isBlank()) {
            tooltip.add(Component.translatable("isekai.gem.affinity", Component.literal(affinity))
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        }
    }
}
