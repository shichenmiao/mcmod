package com.example.isekai_life.brewing;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 滞留型成装药水。
 *
 * <p>原版 {@link LingeringPotionItem} 自己会在 tooltip 里加一行「滞留药水」，
 * 我们只在其后补炼药人档案；效果/颜色与另外两种容器共用同一套 NBT。</p>
 */
public class ItemBrewedLingeringPotion extends LingeringPotionItem {

    public ItemBrewedLingeringPotion(Properties properties) {
        super(properties);
    }

    @Override
    public String getDescriptionId(ItemStack stack) {
        return this.getDescriptionId();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        ItemBrewedPotion.appendBrewerInfo(stack, tooltip);
    }
}
