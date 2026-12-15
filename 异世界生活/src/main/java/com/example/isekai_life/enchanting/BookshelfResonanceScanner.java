package com.example.isekai_life.enchanting;

import com.example.isekai_life.item.ItemInscriptionTome;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

public record BookshelfResonanceScanner(int count, Map<String,Integer> levels) {
    public static BookshelfResonanceScanner scan(Level level, BlockPos table) {
        int count = 0;
        Map<String,Integer> levels = new HashMap<>();
        for (int x=-2; x<=2; x++) for (int z=-2; z<=2; z++) for (int y=0; y<=1; y++) {
            if (Math.max(Math.abs(x),Math.abs(z)) != 2) continue;
            var pos = table.offset(x,y,z);
            if (!level.hasChunkAt(pos) || !level.isEmptyBlock(table.offset(x/2,y,z/2))) continue;
            var state = level.getBlockState(pos);
            if (!state.is(Blocks.CHISELED_BOOKSHELF) && state.getEnchantPowerBonus(level,pos) <= 0) continue;
            count++;
            if (level.getBlockEntity(pos) instanceof Container books) {
                for (int i=0; i<books.getContainerSize(); i++) {
                    var book = books.getItem(i);
                    if (book.getItem() instanceof ItemInscriptionTome)
                        for (var a : WeaponAffixHelper.free(book)) levels.merge(a.affixId(), a.level(), Math::max);
                }
            }
        }
        return new BookshelfResonanceScanner(count, levels);
    }
}
