package com.example.isekai_sins.registry;

import com.example.isekai_sins.IsekaiSins;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * DLC 独立创造模式分页：放入全部 9 件 DLC 物品。
 */
public final class SinCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, IsekaiSins.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.isekai_sins.main"))
                    .icon(() -> new ItemStack(SinItems.WRATH_HEART_EMBER.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(SinItems.CROWN_OF_PERMAFROST.get());
                        output.accept(SinItems.TRUE_DELUSION.get());
                        output.accept(SinItems.ENDLESS_HUNGER.get());
                        output.accept(SinItems.FURNACE_OF_WRATH.get());
                        output.accept(SinItems.GAMBLER_ABYSS.get());
                        output.accept(SinItems.BEWITCHING_VENOM.get());
                        output.accept(SinItems.NINE_LIVES_CAT_TAIL.get());
                        output.accept(SinItems.WRATH_HEART_EMBER.get());
                        output.accept(SinItems.WRATH_BOSS_SPAWN_EGG.get());
                    })
                    .build());

    private SinCreativeTabs() {
    }

    public static void register(IEventBus bus) {
        TABS.register(bus);
    }
}
