package com.example.isekai_life.brewing;

import com.example.isekai_life.IsekaiLife;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 炼药锅的「热源」判定。
 *
 * <h2>为什么既查标签又查方块类</h2>
 * 标签（{@code #isekai_life:cauldron_heat_sources}）给整合包作者用：加一个模组的火盆、
 * 一个核反应堆的散热口，写一行 JSON 就行，不用等我们更新。
 * 但有两类热源<b>没法用标签表达</b>：
 * <ul>
 *   <li><b>熔炉</b>——只有「点着」的熔炉才是热源，标签是方块级的，不区分 blockstate；</li>
 *   <li><b>营火</b>——同一个方块熄灭后就不再发热。</li>
 * </ul>
 * 所以命中顺序是「标签 → 火方块 → 点着的营火 → 点着的熔炉」，前一条能命中就不再看后面。
 */
public final class CauldronHeat {

    /** 数据包可扩展的热源标签。 */
    public static final TagKey<Block> HEAT_SOURCES =
            TagKey.create(Registries.BLOCK, new ResourceLocation(IsekaiLife.MOD_ID, "cauldron_heat_sources"));

    private CauldronHeat() {
    }

    /** 锅下这一格是不是热源。{@code below} 是锅所在位置的下方。 */
    public static boolean isHeat(Level level, BlockPos below) {
        if (level == null || below == null || level.isOutsideBuildHeight(below)) {
            return false;
        }
        return isHeat(level.getBlockState(below));
    }

    public static boolean isHeat(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        if (state.is(HEAT_SOURCES)) {
            return true;
        }
        Block block = state.getBlock();
        // 火与灵魂火：BaseFireBlock 覆盖两者，也覆盖模组用同一个基类做的彩色火焰
        if (block instanceof BaseFireBlock) {
            return true;
        }
        if (block instanceof CampfireBlock && state.hasProperty(CampfireBlock.LIT)) {
            return state.getValue(CampfireBlock.LIT);
        }
        if (block instanceof AbstractFurnaceBlock && state.hasProperty(BlockStateProperties.LIT)) {
            return state.getValue(BlockStateProperties.LIT);
        }
        // 岩浆与岩浆块：直接按方块判，不必要求整合包写标签
        return block == Blocks.LAVA || block == Blocks.MAGMA_BLOCK || block == Blocks.LAVA_CAULDRON;
    }

    /** 给 {@code /isekai brewing status} 用的一行描述。 */
    public static String describe(BlockState state) {
        if (state == null || state.isAir()) {
            return "空气";
        }
        return state.getBlock().getName().getString() + (isHeat(state) ? "（热源）" : "（非热源）");
    }
}
