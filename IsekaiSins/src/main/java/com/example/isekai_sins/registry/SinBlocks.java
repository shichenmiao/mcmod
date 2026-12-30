package com.example.isekai_sins.registry;

import com.example.isekai_sins.IsekaiSins;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * DLC 方块注册：黑曜石薄壳（与原 ModBlocks.LAVA_CRUST 逻辑一致）。
 */
public final class SinBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, IsekaiSins.MOD_ID);

    public static final RegistryObject<Block> LAVA_CRUST = BLOCKS.register("lava_crust", () -> new Block(
            Block.Properties.of().strength(-1, 3600000).noLootTable()) {
        @Override
        public void tick(net.minecraft.world.level.block.state.BlockState s,
                         net.minecraft.server.level.ServerLevel l,
                         net.minecraft.core.BlockPos pos,
                         net.minecraft.util.RandomSource random) {
            l.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState());
        }
    });

    private SinBlocks() {
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
    }
}
