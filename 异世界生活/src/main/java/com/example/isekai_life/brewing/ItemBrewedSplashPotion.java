package com.example.isekai_life.brewing;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SplashPotionItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 喷溅型成装药水。
 *
 * <p>只做三件事：换成原版 {@link SplashPotionItem} 的「砸出去」行为、给物品一个正常名字、
 * 把炼药人 tooltip 补上。效果与颜色仍然读 {@code CustomPotionEffects}／{@code CustomPotionColor}，
 * 所以和普通成装药水是同一套数据，只是容器不同。</p>
 */
public class ItemBrewedSplashPotion extends SplashPotionItem {

    public ItemBrewedSplashPotion(Properties properties) {
        super(properties);
    }

    /** 同 {@link ItemBrewedPotion}：避免物品名变成 {@code .effect.empty} 那串 key。 */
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
