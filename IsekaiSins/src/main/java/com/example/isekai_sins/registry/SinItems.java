package com.example.isekai_sins.registry;

import com.example.isekai_sins.IsekaiSins;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * DLC 物品注册：七宗罪饰品 7 件 + 暴怒 Boss 掉落物与刷怪蛋。
 */
public final class SinItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, IsekaiSins.MOD_ID);

    public static final RegistryObject<Item> ENDLESS_HUNGER = ITEMS.register("endless_hunger",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> FURNACE_OF_WRATH = ITEMS.register("furnace_of_wrath",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> GAMBLER_ABYSS = ITEMS.register("gambler_abyss",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> NINE_LIVES_CAT_TAIL = ITEMS.register("nine_lives_cat_tail",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> CROWN_OF_PERMAFROST = ITEMS.register("crown_of_permafrost",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> BEWITCHING_VENOM = ITEMS.register("bewitching_venom",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    public static final RegistryObject<Item> TRUE_DELUSION = ITEMS.register("true_delusion",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 暴怒 · 焚炉魔匠首杀掉落：焚心余烬。 */
    public static final RegistryObject<Item> WRATH_HEART_EMBER = ITEMS.register("wrath_heart_ember",
            () -> new Item(new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)));

    /** 刷怪蛋：暴怒 · 焚炉魔匠。 */
    public static final RegistryObject<Item> WRATH_BOSS_SPAWN_EGG = ITEMS.register("wrath_boss_spawn_egg",
            () -> new ForgeSpawnEggItem(SinEntities.WRATH_BOSS, 0x3B1814, 0xFF5511, new Item.Properties()));

    private SinItems() {
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}
