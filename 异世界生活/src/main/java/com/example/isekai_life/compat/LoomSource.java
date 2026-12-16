package com.example.isekai_life.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import com.hollingsworth.arsnouveau.common.block.tile.SourceJarTile;

public final class LoomSource {
    public static boolean draw(Level level,BlockPos origin,int cost) {
        for (BlockPos pos:BlockPos.withinManhattan(origin,6,6,6)) {
            if (pos.distSqr(origin)<=36 && level.hasChunkAt(pos)
                    && level.getBlockEntity(pos) instanceof SourceJarTile jar && jar.getSource()>=cost) {
                jar.removeSource(cost);
                jar.setChanged();
                return true;
            }
        }
        return false;
    }
}
