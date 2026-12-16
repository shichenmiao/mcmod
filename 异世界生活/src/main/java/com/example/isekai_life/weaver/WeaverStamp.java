package com.example.isekai_life.weaver;

import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 编织工印记 NBT 工具：根键 {@code "isekai:weaver"}，保存
 * {@code weaver_uuid / weaver_name / weaver_level / tier}。
 *
 * <p>与 {@code BrewerStamp} 同一套写法：字段是制作当时的<b>快照</b>，不是对玩家的活引用；
 * 任何字段缺失/损坏都返回 {@code Optional.empty()} 或 {@code null}，绝不抛异常把 tooltip 崩掉。</p>
 */
public record WeaverStamp(UUID weaverId, String weaverName, int weaverLevel, int tier) {

    /** NBT 根键（compound）。 */
    public static final String TAG = "isekai:weaver";
    private static final String KEY_UUID = "weaver_uuid";
    private static final String KEY_NAME = "weaver_name";
    private static final String KEY_LEVEL = "weaver_level";
    private static final String KEY_TIER = "tier";

    /** 从玩家身上拍一份快照。{@code weaverLevel} 至少为 1，{@code tier} 至少为 0。 */
    public static WeaverStamp of(Player player, int weaverLevel, int tier) {
        return new WeaverStamp(
                player.getUUID(),
                player.getGameProfile().getName(),
                Math.max(1, weaverLevel),
                Math.max(0, tier));
    }

    /** 写进 compound，调用方负责 {@code stack.getOrCreateTag().put(TAG, save())}。 */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY_UUID, this.weaverId.toString());
        tag.putString(KEY_NAME, this.weaverName);
        tag.putInt(KEY_LEVEL, this.weaverLevel);
        tag.putInt(KEY_TIER, this.tier);
        return tag;
    }

    /** 把印记直接写进物品的 {@code isekai:weaver} 根键。 */
    public static void write(ItemStack stack, WeaverStamp stamp) {
        if (stack == null || stamp == null) {
            return;
        }
        stack.getOrCreateTag().put(TAG, stamp.save());
    }

    /** 从物品读印记；缺失/损坏返回空。 */
    public static Optional<WeaverStamp> read(ItemStack stack) {
        if (stack == null) {
            return Optional.empty();
        }
        CompoundTag root = stack.getTagElement(TAG);
        return root == null ? Optional.empty() : Optional.ofNullable(fromTag(root));
    }

    /** 从已经取出的 compound 读；缺失/损坏返回 {@code null}，绝不抛异常。 */
    public static WeaverStamp fromTag(CompoundTag root) {
        if (root == null) {
            return null;
        }
        UUID id;
        try {
            id = UUID.fromString(root.getString(KEY_UUID));
        } catch (IllegalArgumentException e) {
            return null;
        }
        return new WeaverStamp(
                id,
                root.getString(KEY_NAME),
                Math.max(1, root.getInt(KEY_LEVEL)),
                Math.max(0, root.getInt(KEY_TIER)));
    }

    /** 「编织工：名字」这一行。 */
    public Component weaverLine() {
        return Component.translatable("isekai.weaver.stamp.weaver", this.weaverName);
    }

    /** 「编织等级：N」这一行。 */
    public Component levelLine() {
        return Component.translatable("isekai.weaver.stamp.level", this.weaverLevel);
    }

    /** 「织阶：N」这一行。 */
    public Component tierLine() {
        return Component.translatable("isekai.weaver.stamp.tier", this.tier);
    }

    /** 物品 tooltip 辅助：有印记就画三行，没有就画一行灰字。 */
    public static void appendTooltip(ItemStack stack, List<Component> tooltip) {
        read(stack).ifPresentOrElse(stamp -> {
            tooltip.add(Component.empty());
            tooltip.add(stamp.weaverLine().copy().withStyle(ChatFormatting.LIGHT_PURPLE));
            tooltip.add(stamp.levelLine().copy().withStyle(ChatFormatting.AQUA));
            tooltip.add(stamp.tierLine().copy().withStyle(ChatFormatting.GRAY));
            int buffer=stack.getTagElement(TAG).getInt("source_buffer");
            if (buffer>0) tooltip.add(Component.literal("魔源缓冲 "+buffer).withStyle(ChatFormatting.AQUA));
        }, () -> tooltip.add(Component.translatable("isekai.weaver.stamp.none")
                .withStyle(ChatFormatting.DARK_GRAY)));
    }
}
