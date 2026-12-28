package com.example.isekai_life.inventory;

import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.*;

public final class WorkMenus {
    public static final DeferredRegister<MenuType<?>> ALL=DeferredRegister.create(ForgeRegistries.MENU_TYPES,"isekai_life");
    public static final RegistryObject<MenuType<PotionPouchMenu>> POUCH=ALL.register("pouch",
            ()->IForgeMenuType.create((id,inv,b)->new PotionPouchMenu(id,inv,b.readInt(),b.readItem())));
    public static final RegistryObject<MenuType<SourceLoomMenu>> LOOM=ALL.register("source_loom",
            ()->IForgeMenuType.create((id,inv,b)->new SourceLoomMenu(id,inv,b.readBlockPos())));
    public static final RegistryObject<MenuType<BackpackMenu>> BACKPACK=ALL.register("backpack",
            ()->IForgeMenuType.create((id,inv,b)->new BackpackMenu(id,inv,b.readInt(),b.readItem(),b.readBoolean())));
}
