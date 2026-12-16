package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.brewing.BrewingCauldronBlock;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 方块注册。目前只有炼药锅一个。
 *
 * <p>⚠ 与物品同一个坑：1.20.1 没有 {@code DeferredRegister.Blocks} 便捷子类，
 * 必须用 {@code DeferredRegister.create(ForgeRegistries.BLOCKS, ...)} 基类。</p>
 *
 * <p>方块物品（BlockItem）注册在 {@link ModItems} 里，不在这里：一个 id 只能属于一个注册表，
 * 方块与它的物品是两个不同的注册表，放在一起写只会让人以为「注册了两次」。</p>
 */
public final class ModBlocks {

    public static final DeferredRegister<Block> BLOCKS =
            DeferredRegister.create(ForgeRegistries.BLOCKS, IsekaiLife.MOD_ID);

    public static final RegistryObject<Block> BREWING_CAULDRON = BLOCKS.register(
            "brewing_cauldron", BrewingCauldronBlock::new);

    public static final RegistryObject<Block> LAVA_CRUST=BLOCKS.register("lava_crust",()->new Block(
            Block.Properties.of().strength(-1,3600000).noLootTable()) {
        @Override public void tick(net.minecraft.world.level.block.state.BlockState s,net.minecraft.server.level.ServerLevel l,
                net.minecraft.core.BlockPos pos,net.minecraft.util.RandomSource random) {
            l.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.LAVA.defaultBlockState());
        }
    });
    public static final RegistryObject<Block> SOURCE_LOOM=BLOCKS.register("source_loom",com.example.isekai_life.weaving.SourceLoomBlock::new);
    public static final RegistryObject<Block> STONE_GUILD = BLOCKS.register("guild_cornerstone", com.example.isekai_life.guild.block.GuildCornerstoneBlock::new);
    public static final RegistryObject<Block> ANCHOR = BLOCKS.register("guild_module_anchor", () -> new Block(Block.Properties.of().strength(-1,3600000)));
    public static final RegistryObject<Block> DESK = BLOCKS.register("receptionist_anchor", () -> new Block(Block.Properties.of().strength(-1,3600000)));
    public static final RegistryObject<Block> BOARD = BLOCKS.register("guild_board", com.example.isekai_life.guild.block.GuildBoardBlock::new);
    private ModBlocks() {
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
    }
}
