package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.RegistryObject;

/**
 * 创造模式物品栏分页。1.0 只有一件物品，但仍然单开一页：
 * 塞进原版「工具」页的话，1.1 加第二、第三件时会显得很挤，而且玩家找不到。
 */
public final class ModCreativeTabs {

    public static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, IsekaiLife.MOD_ID);

    public static final RegistryObject<CreativeModeTab> MAIN = TABS.register("main",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.isekai_life.main"))
                    // icon 的 lambda 在渲染时才执行，那时物品一定注册完了；写成常量会在构造期拿到 null
                    .icon(() -> new ItemStack(ModItems.ISEKAI_LEDGER.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.ISEKAI_LEDGER.get());
                        output.accept(ModItems.AETHER_CHISEL.get());
                        output.accept(ModItems.INSCRIPTION_TOME.get());
                        output.accept(ModItems.RUNE_GEM.get());
                        output.accept(ModItems.SKILL_POINT_SCROLL.get());
                        // 炼药一套：锅 + 勺 + 一瓶示例。示例药水给的是「夜视 3 分钟」，
                        // 让玩家在创造栏里就能看出这东西喝下去是什么样（没有炼药人，tooltip 不会多出那两行）。
                        output.accept(ModItems.BREWING_CAULDRON.get());
                        output.accept(ModItems.POTION_LADLE.get());
                        // P3-1：灵魂契约（游侠兽栏入口物品）。
                        output.accept(ModItems.SOUL_PACT_CONTRACT.get());
                        // P3-2：职业秘典。示例给一本「万能秘典」（未写 isekai:codex_id 时的默认值），
                        // 创造栏里拿到的任何一本都应当即能用——与 /give 的口径一致。
                        output.accept(ModItems.MASTERY_CODEX.get());
                        output.accept(ModItems.FORGE_STEEL_INGOT.get());
                        output.accept(ModItems.MONSTER_CORE.get());
                        output.accept(ModItems.RARE_CATALYST.get());
                        output.accept(ModItems.COPPER_COIN.get());
                        output.accept(ModItems.SILVER_COIN.get());
                        output.accept(ModItems.GOLD_COIN.get());
                        output.accept(ModItems.PLATINUM_COIN.get());
                        output.accept(ModItems.STARTER.get());
                        output.accept(ModItems.CORNERSTONE.get());
                        output.accept(ModItems.GUILD_BOARD.get());
                        output.accept(ModItems.GUILD_SCROLL.get());
                        output.accept(ModItems.GUILD_BLADE.get());
                        output.accept(ModItems.GUILD_CHARM.get());
                        output.accept(ModItems.UNIDENTIFIED_RELIC.get());
                        output.accept(ModItems.APPRAISAL_VOUCHER.get());
                        output.accept(com.example.isekai_life.brewing.ItemBrewedPotion.create(
                                java.util.List.of(new MobEffectInstance(MobEffects.NIGHT_VISION, 3600, 0)), null));
                        // 喷溅/滞留的示例：同一条夜视配方，只是容器不同——
                        // 玩家在创造栏里就能对上「火药 / 龙息」两步修饰的结果长什么样
                        output.accept(com.example.isekai_life.brewing.ItemBrewedPotion.create(
                                com.example.isekai_life.brewing.BrewedPotionType.SPLASH,
                                java.util.List.of(new MobEffectInstance(MobEffects.NIGHT_VISION, 3600, 0)), null));
                        output.accept(com.example.isekai_life.brewing.ItemBrewedPotion.create(
                                com.example.isekai_life.brewing.BrewedPotionType.LINGERING,
                                java.util.List.of(new MobEffectInstance(MobEffects.NIGHT_VISION, 3600, 0)), null));
                        // G-05：厨师 / 炼药 / 编织工 / 矿工 / 七宗罪饰品
                        output.accept(ModItems.FIELD_FEAST_CRATE.get());
                        output.accept(ModItems.OIL_JAR.get());
                        output.accept(ModItems.ALCHEMY_FLASK.get());
                        output.accept(ModItems.ELIXIR_VIAL.get());
                        output.accept(ModItems.MONSTER_GLAND.get());
                        output.accept(ModItems.CONCENTRATED_STABILIZER.get());
                        output.accept(ModItems.RING_BASE.get());
                        output.accept(ModItems.ALCHEMY_RING.get());
                        output.accept(ModItems.POTION_POUCH.get());
                        output.accept(ModItems.MAGE_THREAD.get());
                        output.accept(ModItems.ASTRAL_SILK.get());
                        output.accept(ModItems.SHADOW_WEAVE.get());
                        output.accept(ModItems.MEDICAL_BANDAGE_PACK.get());
                        output.accept(ModItems.SHADOW_CLOAK.get());
                        output.accept(ModItems.ASTRAL_CLOAK.get());
                        output.accept(ModItems.HEAVY_BATTLE_CLOAK.get());
                        output.accept(ModItems.GALE_QUIVER.get());
                        output.accept(ModItems.PROSPECTING_HAMMER.get());
                        output.accept(ModItems.DIRECTIONAL_DYNAMITE.get());
                        output.accept(ModItems.UNCUT_GEM_BLANK.get());
                        output.accept(ModItems.GROUND_MINERAL_POWDER.get());
                        output.accept(ModItems.QUENCHING_ORE_MARROW.get());
                        output.accept(ModItems.LEYLINE_MINERAL_SALT.get());
                        output.accept(ModItems.ENDLESS_HUNGER.get());
                        output.accept(ModItems.FURNACE_OF_WRATH.get());
                        output.accept(ModItems.GAMBLER_ABYSS.get());
                        output.accept(ModItems.NINE_LIVES_CAT_TAIL.get());
                        output.accept(ModItems.CROWN_OF_PERMAFROST.get());
                        output.accept(ModItems.BEWITCHING_VENOM.get());
                        output.accept(ModItems.TRUE_DELUSION.get());
                        output.accept(ModItems.SOURCE_LOOM.get());
                        // 七宗罪 Boss：暴怒 · 焚炉魔匠的掉落物与刷怪蛋
                        output.accept(ModItems.WRATH_HEART_EMBER.get());
                        output.accept(ModItems.WRATH_BOSS_SPAWN_EGG.get());
                        // 异世界行囊系统：10 款行囊 + 5 款功能插件 + 5 款专属挂件
                        output.accept(ModItems.COARSE_BACKPACK.get());
                        output.accept(ModItems.MAGEWEAVE_BACKPACK.get());
                        output.accept(ModItems.ASTRAL_BACKPACK.get());
                        output.accept(ModItems.DIMENSIONAL_BACKPACK.get());
                        output.accept(ModItems.MINER_BACKPACK.get());
                        output.accept(ModItems.ALCHEMIST_BACKPACK.get());
                        output.accept(ModItems.FORGESMITH_BACKPACK.get());
                        output.accept(ModItems.CHEF_BACKPACK.get());
                        output.accept(ModItems.RUNESMITH_BACKPACK.get());
                        output.accept(ModItems.WEAVER_BACKPACK.get());
                        output.accept(ModItems.PLUGIN_MAGNET.get());
                        output.accept(ModItems.PLUGIN_FILTER.get());
                        output.accept(ModItems.PLUGIN_REFILL.get());
                        output.accept(ModItems.PLUGIN_STACK.get());
                        output.accept(ModItems.PLUGIN_VOID.get());
                        output.accept(ModItems.CHARM_WIND_BELL.get());
                        output.accept(ModItems.CHARM_MINER_LANTERN.get());
                        output.accept(ModItems.CHARM_LUCKY_CAT_BELL.get());
                        output.accept(ModItems.CHARM_SENIOR_BADGE.get());
                        output.accept(ModItems.CHARM_FEATHER_CLASP.get());
                    })
                    .build());

    private ModCreativeTabs() {
    }

    public static void register(IEventBus bus) {
        TABS.register(bus);
    }
}
