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
 * 行囊专属探索挂件物品（5 款共用，亦可放入普通护符槽或行囊挂扣槽）。
 */
public class ItemBackpackCharm extends Item {

    private final BackpackCharmType type;

    public ItemBackpackCharm(BackpackCharmType type) {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
        this.type = type;
    }

    public BackpackCharmType type() {
        return this.type;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        lines.add(Component.translatable("isekai.backpack.tooltip.charm_tag")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
