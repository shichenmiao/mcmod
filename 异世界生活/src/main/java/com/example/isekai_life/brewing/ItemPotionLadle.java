package com.example.isekai_life.brewing;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 「魔药勺」——起锅用的工具。
 *
 * <h2>为什么它自己没有任何 {@code useOn}</h2>
 * 全部交互在 {@link BrewingCauldronBlock#use} 里判（理由见 {@link BrewingService} 的类注释）。
 * 这里只有一个耐久度和两句 tooltip。耐久上限 128 的用意是给「批量炼药」一点成本：
 * 一锅 3 瓶、128 次起锅就是 384 瓶，正常玩家一个存档也用不完，但也不会让「无限起锅」变成默认。
 *
 * <p>做成可损坏物品而不是消耗品：勺子丢了会让玩家以为模组坏了，
 * 而「耐久见底」是玩家熟悉的语言，且合成一次就够。</p>
 */
public class ItemPotionLadle extends Item {

    public ItemPotionLadle(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        tooltip.add(Component.translatable("isekai.item.potion_ladle.tooltip.use")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("isekai.item.potion_ladle.tooltip.order")
                .withStyle(ChatFormatting.DARK_AQUA));
    }
}
