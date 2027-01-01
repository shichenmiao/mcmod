package com.hm.tachiaddon.gameasset;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.item.TachiItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * 独立创造物品栏「太刀附属」。
 *
 * <p>曾出现 {@code CreativeModeInventoryScreen:677 ArrayList.add(1, ...) IndexOutOfBounds}，
 * 原因是创造栏在某一页内容为空时，分页列表的 column 计算与实际元素数不一致。
 * 这里对 icon 与 displayItems 的每个元素都做空值防护，保证该 tab 永远不会是空内容。</p>
 */
public class AddonTabs {
    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Tachiaddon.MOD_ID);

    public static final RegistryObject<CreativeModeTab> TACHI_TAB = TABS.register("tachi",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.tachiaddon"))
                    .icon(() -> safeStack(TachiItems.S_IRON_TACHI.get()))
                    .displayItems((params, output) -> {
                        Tachiaddon.LOGGER.info("[tachiaddon] building creative tab contents");
                        accept(output, TachiItems.S_WOODEN_TACHI.get());
                        accept(output, TachiItems.S_STONE_TACHI.get());
                        accept(output, TachiItems.S_IRON_TACHI.get());
                        accept(output, TachiItems.S_GOLDEN_TACHI.get());
                        accept(output, TachiItems.S_DIAMOND_TACHI.get());
                        accept(output, TachiItems.S_NETHERITE_TACHI.get());
                        accept(output, TachiItems.ECLIPSE_SCYTHE.get());
                    })
                    .build());

    private static void accept(CreativeModeTab.Output output, Item item) {
        if (item != null) {
            output.accept(item);
        }
    }

    private static ItemStack safeStack(Item item) {
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }
}
