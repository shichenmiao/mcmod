package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.brewing.BrewingCauldronBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 方块实体注册。
 *
 * <p>{@code build(null)} 的那个 {@code null} 是 DataFixer 的类型：新方块不需要给老存档做数据升级，
 * 传 null 即可（原版自己注册方块实体时也大量这么写）。</p>
 */
public final class ModBlockEntities {

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, IsekaiLife.MOD_ID);

    public static final RegistryObject<BlockEntityType<BrewingCauldronBlockEntity>> BREWING_CAULDRON =
            BLOCK_ENTITIES.register("brewing_cauldron",
                    () -> BlockEntityType.Builder.of(BrewingCauldronBlockEntity::new,
                            ModBlocks.BREWING_CAULDRON.get()).build(null));

    private ModBlockEntities() {
    }

    public static final RegistryObject<BlockEntityType<com.example.isekai_life.weaving.SourceLoomBlockEntity>> LOOM=
            BLOCK_ENTITIES.register("source_loom",()->BlockEntityType.Builder.of(
                    com.example.isekai_life.weaving.SourceLoomBlockEntity::new,ModBlocks.SOURCE_LOOM.get()).build(null));

    public static void register(IEventBus bus) {
        BLOCK_ENTITIES.register(bus);
    }
}
