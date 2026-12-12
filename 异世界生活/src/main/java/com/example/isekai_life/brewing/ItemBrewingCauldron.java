package com.example.isekai_life.brewing;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 炼药锅的方块物品。只为了三行 tooltip 存在。
 *
 * <h2>为什么值得单开一个类</h2>
 * 这套炉子的规则有四个前置条件（水、热源、投料顺序、魔药勺起锅），
 * 全都不写在物品上就只能靠玩家自己试。整合包里 60 多个模组，玩家没有耐心试——
 * 而 tooltip 是唯一「不用打开任何界面就能看到」的位置，JEI 也会原样显示。
 *
 * <p>逻辑一行都不在这里：右键行为在 {@link BrewingCauldronBlock#use}。</p>
 */
public class ItemBrewingCauldron extends BlockItem {

    public ItemBrewingCauldron(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        tooltip.add(Component.translatable("isekai.item.brewing_cauldron.tooltip.use")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("isekai.item.brewing_cauldron.tooltip.heat")
                .withStyle(ChatFormatting.DARK_AQUA));
        tooltip.add(Component.translatable("isekai.item.brewing_cauldron.tooltip.order")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
