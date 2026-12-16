package com.example.isekai_life.cooking;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/**
 * 一份料理的「厨师档案」，存在物品自己的 NBT 里（根 tag {@code "isekai:chef"}）。
 *
 * <p>存的是制作当时的快照（厨师 UUID、名字、等级、盛宴等级、是否附带饱和度），
 * 这样料理离开厨师本人后仍然能回答「这是谁、几级做的」。</p>
 */
public final class ChefStamp {

    /** NBT 根键（compound）。 */
    public static final String TAG = "isekai:chef";

    private static final String KEY_UUID = "chef_uuid";
    private static final String KEY_NAME = "chef_name";
    private static final String KEY_LEVEL = "chef_level";
    private static final String KEY_FEAST = "feast_level";
    private static final String KEY_SATURATION = "has_saturation";

    private ChefStamp() {
    }

    public record Stamp(UUID chefUuid, String chefName, int chefLevel, int feastLevel, boolean hasSaturation) {
    }

    /** 把快照写进物品 NBT。 */
    public static void write(ItemStack stack, Player player, int chefLevel, int feastLevel, boolean hasSaturation) {
        if (stack == null || stack.isEmpty() || player == null) {
            return;
        }
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY_UUID, player.getUUID().toString());
        tag.putString(KEY_NAME, player.getGameProfile().getName());
        tag.putInt(KEY_LEVEL, Math.max(1, chefLevel));
        tag.putInt(KEY_FEAST, Math.max(1, Math.min(4, feastLevel)));
        tag.putBoolean(KEY_SATURATION, hasSaturation);
        stack.getOrCreateTag().put(TAG, tag);
    }

    /** 从物品读档案；缺失或损坏返回 {@code null}，绝不抛异常。 */
    public static Stamp read(ItemStack stack) {
        if (stack == null) {
            return null;
        }
        CompoundTag root = stack.getTagElement(TAG);
        if (root == null) {
            return null;
        }
        UUID id;
        try {
            id = UUID.fromString(root.getString(KEY_UUID));
        } catch (IllegalArgumentException e) {
            return null;
        }
        return new Stamp(
                id,
                root.getString(KEY_NAME),
                Math.max(1, root.getInt(KEY_LEVEL)),
                Math.max(1, Math.min(4, root.getInt(KEY_FEAST))),
                root.getBoolean(KEY_SATURATION));
    }

    public static boolean has(ItemStack stack) {
        return read(stack) != null;
    }

    /** 追加 tooltip 行；没有印记时什么也不做。 */
    public static void appendTooltip(ItemStack stack, List<Component> tooltip) {
        Stamp stamp = read(stack);
        if (stamp == null) {
            return;
        }
        tooltip.add(Component.empty());
        tooltip.add(Component.literal("厨师：" + stamp.chefName() + " · Lv." + stamp.chefLevel())
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("盛宴等级：" + stamp.feastLevel())
                .withStyle(ChatFormatting.YELLOW));
        if (stamp.hasSaturation()) {
            tooltip.add(Component.literal("刀工火候：额外恢复 2 点饱和度")
                    .withStyle(ChatFormatting.GREEN));
        }
    }
}
