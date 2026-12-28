package com.example.isekai_life.backpack;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 行囊通用功能插件物品（5 款共用）。
 */
public class ItemBackpackPlugin extends Item {

    private final BackpackPluginType type;

    public ItemBackpackPlugin(BackpackPluginType type) {
        super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
        this.type = type;
    }

    public BackpackPluginType type() {
        return this.type;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        lines.add(Component.translatable("isekai.backpack.tooltip.plugin_tag")
                .withStyle(ChatFormatting.DARK_AQUA));
    }
}
