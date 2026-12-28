package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.item.ItemIsekaiLedger;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 物品注册。1.0 只有一件：冒险者凭证。
 *
 * <p>⚠ 坑：这里刻意<b>不用</b> {@code DeferredRegister.Items} —— 那个便捷子类是后续 Forge 版本
 * 才加的，1.20.1 的 Forge 47.x 里根本没有，编译期直接 "cannot find symbol"。
 * 基类 {@code DeferredRegister.create(IForgeRegistry, namespace)} 在所有 1.19+ 版本都好用。</p>
 */
public final class ModItems {

    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, IsekaiLife.MOD_ID);

    public static final RegistryObject<Item> AETHER_CHISEL = ITEMS.register("aether_chisel",
            () -> new com.example.isekai_life.item.ItemAetherChisel());
    public static final RegistryObject<Item> INSCRIPTION_TOME = ITEMS.register("inscription_tome",
            () -> new com.example.isekai_life.item.ItemInscriptionTome(6, false));
    public static final RegistryObject<Item> INSCRIPTION_CODEX = ITEMS.register("inscription_codex",
            () -> new com.example.isekai_life.item.ItemInscriptionTome(4, true));
    public static final RegistryObject<Item> INSCRIPTION_GRIMOIRE = ITEMS.register("inscription_grimoire",
            () -> new com.example.isekai_life.item.ItemInscriptionTome(8, true));
    public static final RegistryObject<Item> RUNE_GEM = ITEMS.register("rune_gem",
            () -> new com.example.isekai_life.item.ItemRuneGem());
    public static final RegistryObject<Item> ISEKAI_LEDGER = ITEMS.register("isekai_ledger",
            () -> new ItemIsekaiLedger(new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.UNCOMMON)));

    /**
     * 技能点卷轴：右键 +1 技能树点。
     *
     * <p>可堆叠（16）：它是消耗品，不是道具。稀有度 RARE 让它在背包里显眼，
     * 也符合「这是要攒着用的资源」的定位。</p>
     */
    public static final RegistryObject<Item> SKILL_POINT_SCROLL = ITEMS.register("skill_point_scroll",
            () -> new com.example.isekai_life.item.ItemSkillPointScroll(new Item.Properties()
                    .stacksTo(16)
                    .rarity(Rarity.RARE)));

    /**
     * 炼药锅的方块物品。
     *
     * <p>⚠ 注册顺序：方块注册表先于物品结算，所以这里在 supplier 里取
     * {@code ModBlocks.BREWING_CAULDRON.get()} 是安全的；反过来（方块引用物品）才危险。</p>
     */
    public static final RegistryObject<Item> BREWING_CAULDRON = ITEMS.register("brewing_cauldron",
            () -> new com.example.isekai_life.brewing.ItemBrewingCauldron(
                    ModBlocks.BREWING_CAULDRON.get(), new Item.Properties()));

    /** 魔药勺：起锅工具，带耐久（128）。 */
    public static final RegistryObject<Item> POTION_LADLE = ITEMS.register("potion_ladle",
            () -> new com.example.isekai_life.brewing.ItemPotionLadle(new Item.Properties()
                    .stacksTo(1)
                    .durability(128)));

    /**
     * 成装魔药：炼药锅的产物。不可堆叠（原版药水同理），稀有度依效果由代码写 NBT 决定，
     * 这里给 COMMON —— 稀有度是物品级的，多效果药水靠 tooltip 说话。
     */
    public static final RegistryObject<Item> BREWED_POTION = ITEMS.register("brewed_potion",
            () -> new com.example.isekai_life.brewing.ItemBrewedPotion(new Item.Properties()
                    .stacksTo(1)));

    /**
     * 喷溅型成装药水：投火药后的产物。
     *
     * <p>必须自成一种物品：喷溅/饮用的行为由<b>物品类</b>决定（{@code SplashPotionItem#use}
     * 会扔出投掷物），NBT 换不了。效果与炼药人档案仍与普通成装药水共用同一套 NBT 结构。</p>
     */
    public static final RegistryObject<Item> BREWED_SPLASH_POTION = ITEMS.register("brewed_splash_potion",
            () -> new com.example.isekai_life.brewing.ItemBrewedSplashPotion(new Item.Properties()
                    .stacksTo(1)));

    /** 滞留型成装药水：在喷溅药水上再投龙息的产物。 */
    public static final RegistryObject<Item> BREWED_LINGERING_POTION = ITEMS.register("brewed_lingering_potion",
            () -> new com.example.isekai_life.brewing.ItemBrewedLingeringPotion(new Item.Properties()
                    .stacksTo(1)));

    /**
     * 异界精钢锭：锻造师副职业的专属材料（D4）。
     *
     * <p>它在匠魂体系里同时是两样东西：{@code forge:ingots} 标签的一员（所以能当淬火印记的材料费），
     * 以及匠魂材料 {@code isekai_life:forge_steel} 的「素材物品」（
     * {@code data/tconstruct/recipes/tools/materials/forge_steel/ingot.json} 把它映射成 1 单位材料）。
     * 熔炼成 {@code isekai_life:molten_forge_steel} 之后，匠魂的
     * {@code table_casting_material} 系配方会自动把它铸成任意部件——不需要为每个部件写配方。</p>
     *
     * <p>稀有度 RARE、可堆叠 64：它是中后期材料，不该像铁锭那样随处可见。</p>
     */
    public static final RegistryObject<Item> COPPER_COIN = ITEMS.register("copper_coin", () -> new com.example.isekai_life.guild.currency.IsekaiCurrency(1));
    public static final RegistryObject<Item> SILVER_COIN = ITEMS.register("silver_coin", () -> new com.example.isekai_life.guild.currency.IsekaiCurrency(100));
    public static final RegistryObject<Item> GOLD_COIN = ITEMS.register("gold_coin", () -> new com.example.isekai_life.guild.currency.IsekaiCurrency(10000));
    public static final RegistryObject<Item> PLATINUM_COIN = ITEMS.register("platinum_coin", () -> new com.example.isekai_life.guild.currency.IsekaiCurrency(1000000));
    public static final RegistryObject<Item> STARTER = ITEMS.register("starter", () -> new com.example.isekai_life.guild.currency.IsekaiCurrency(500));
    public static final RegistryObject<Item> UNIDENTIFIED_RELIC = ITEMS.register("unidentified_relic", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> APPRAISAL_VOUCHER = ITEMS.register("appraisal_voucher", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> GUILD_CHARM = ITEMS.register("guild_charm", com.example.isekai_life.item.ItemGuildCharm::new);
    public static final RegistryObject<Item> GUILD_BLADE = ITEMS.register("guild_blade", () -> new com.example.isekai_life.item.ItemGuildBlade());
    public static final RegistryObject<Item> MONSTER_CORE = ITEMS.register("monster_core", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> RARE_CATALYST = ITEMS.register("rare_catalyst", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> GUILD_SCROLL = ITEMS.register("guild_scroll",com.example.isekai_life.guild.dormitory.DormitoryService.Scroll::new);
    public static final RegistryObject<Item> GUILD_BOARD = ITEMS.register("guild_board", () -> new net.minecraft.world.item.BlockItem(ModBlocks.BOARD.get(), new Item.Properties()));
    public static final RegistryObject<Item> CORNERSTONE = ITEMS.register("guild_cornerstone", com.example.isekai_life.guild.block.GuildCornerstoneBlock.StoneItem::new);
    public static final RegistryObject<Item> FORGE_STEEL_INGOT = ITEMS.register("forge_steel_ingot",
            () -> new Item(new Item.Properties().rarity(Rarity.RARE)));

    /**
     * 灵魂契约（P3-1）：游侠把野兽收进兽栏的入口物品。
     *
     * <p>可堆叠（16）：它是消耗品，收一只野兽用一张。稀有度 EPIC：这是游侠二期的主线道具，
     * 不该和普通材料同色。</p>
     */
    public static final RegistryObject<Item> SOUL_PACT_CONTRACT = ITEMS.register("soul_pact_contract",
            () -> new com.example.isekai_life.item.ItemSoulPactContract(new Item.Properties()
                    .stacksTo(16)
                    .rarity(Rarity.EPIC)));

    /**
     * 职业秘典（P3-2）：绕过 Boss 进度、直接用印记解锁终极技能的第二条路。
     *
     * <p>单一物品 + {@code isekai:codex_id} NBT —— 不为 16 个终极节点各注册一个物品，
     * 掉落实体/任务奖励只需要 {@code ItemMasteryCodex.createWithId(...)}。
     * 同样可堆叠 16、稀有度 EPIC。</p>
     */
    public static final RegistryObject<Item> MASTERY_CODEX = ITEMS.register("mastery_codex",
            () -> new com.example.isekai_life.item.ItemMasteryCodex(new Item.Properties()
                    .stacksTo(16)
                    .rarity(Rarity.EPIC)));

    // ==================================================================
    // G-05：全物品注册（厨师 / 炼药 / 编织工 / 矿工 / 七宗罪饰品）
    // ==================================================================

    /** 厨师：野战盛宴箱。 */
    public static final RegistryObject<Item> FIELD_FEAST_CRATE = ITEMS.register("field_feast_crate",
            () -> new com.example.isekai_life.cooking.ItemFieldFeastCrate(new Item.Properties()
                    .stacksTo(4)
                    .rarity(Rarity.UNCOMMON)));

    /** 炼药：油膏罐（刃油容器，支持 CustomPotionEffects NBT）。 */
    public static final RegistryObject<Item> OIL_JAR = ITEMS.register("oil_jar",
            () -> new com.example.isekai_life.brewing.ItemOilJar(new Item.Properties().stacksTo(1)));

    /** 炼药：炼金弹壳（右键投出的投弹容器）。 */
    public static final RegistryObject<Item> ALCHEMY_FLASK = ITEMS.register("alchemy_flask",
            () -> new com.example.isekai_life.brewing.ItemAlchemyFlask(new Item.Properties().stacksTo(16)));

    /** 炼药：秘药水晶瓶（继承 ItemBrewedPotion，饮用更快、堆叠 1）。 */
    public static final RegistryObject<Item> ELIXIR_VIAL = ITEMS.register("elixir_vial",
            () -> new com.example.isekai_life.brewing.ItemElixirVial(new Item.Properties().stacksTo(1)));

    /** 炼药：魔物灵腺（稀有材料）。 */
    public static final RegistryObject<Item> MONSTER_GLAND = ITEMS.register("monster_gland",
            () -> new com.example.isekai_life.brewing.ItemMonsterGland(new Item.Properties()
                    .rarity(Rarity.RARE)));

    /** 炼药：凝萃稳定剂（稀有材料）。 */
    public static final RegistryObject<Item> CONCENTRATED_STABILIZER = ITEMS.register("concentrated_stabilizer",
            () -> new com.example.isekai_life.brewing.ItemConcentratedStabilizer(new Item.Properties()
                    .rarity(Rarity.RARE)));

    /** 炼药：星纹戒指底座。 */
    public static final RegistryObject<Item> RING_BASE = ITEMS.register("ring_base",
            () -> new com.example.isekai_life.brewing.ItemRingBase(new Item.Properties()));

    /** 炼药：永效炼金戒指（stacksTo 1、Rare，NBT 存 isekai:ring_effect）。 */
    public static final RegistryObject<Item> ALCHEMY_RING = ITEMS.register("alchemy_ring",
            () -> new com.example.isekai_life.brewing.ItemAlchemyRing(new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.RARE)));

    /** 炼药：药水袋（预留简单物品，供配方引用）。 */
    public static final RegistryObject<Item> POTION_POUCH = ITEMS.register("potion_pouch",
            com.example.isekai_life.item.ItemPotionPouch::new);

    /** 编织工：法师之线。 */
    public static final RegistryObject<Item> MAGE_THREAD = ITEMS.register("mage_thread",
            () -> new Item(new Item.Properties()));

    /** 编织工：星界丝。 */
    public static final RegistryObject<Item> ASTRAL_SILK = ITEMS.register("astral_silk",
            () -> new Item(new Item.Properties()));

    /** 编织工：影织布。 */
    public static final RegistryObject<Item> SHADOW_WEAVE = ITEMS.register("shadow_weave",
            () -> new Item(new Item.Properties()));

    /** 编织工：医疗绷带包。 */
    public static final RegistryObject<Item> MEDICAL_BANDAGE_PACK = ITEMS.register("medical_bandage_pack",
            () -> new Item(new Item.Properties()));

    /** 编织工：暗影披风（Curios 饰品，stacksTo 1 / durability 384 / Rare）。 */
    public static final RegistryObject<Item> SHADOW_CLOAK = ITEMS.register("shadow_cloak",
            () -> new com.example.isekai_life.weaver.ItemWeaverCurio(
                    com.example.isekai_life.weaver.ItemWeaverCurio.Kind.SHADOW_CLOAK,
                    new Item.Properties().stacksTo(1).durability(384).rarity(Rarity.RARE)));

    /** 编织工：星界披风（Curios 饰品）。 */
    public static final RegistryObject<Item> ASTRAL_CLOAK = ITEMS.register("astral_cloak",
            () -> new com.example.isekai_life.weaver.ItemWeaverCurio(
                    com.example.isekai_life.weaver.ItemWeaverCurio.Kind.ASTRAL_CLOAK,
                    new Item.Properties().stacksTo(1).durability(384).rarity(Rarity.RARE)));

    /** 编织工：重装战披风（Curios 饰品）。 */
    public static final RegistryObject<Item> HEAVY_BATTLE_CLOAK = ITEMS.register("heavy_battle_cloak",
            () -> new com.example.isekai_life.weaver.ItemWeaverCurio(
                    com.example.isekai_life.weaver.ItemWeaverCurio.Kind.HEAVY_BATTLE_CLOAK,
                    new Item.Properties().stacksTo(1).durability(384).rarity(Rarity.RARE)));

    /** 编织工：疾风箭袋（Curios 饰品）。 */
    public static final RegistryObject<Item> GALE_QUIVER = ITEMS.register("gale_quiver",
            () -> new com.example.isekai_life.weaver.ItemWeaverCurio(
                    com.example.isekai_life.weaver.ItemWeaverCurio.Kind.GALE_QUIVER,
                    new Item.Properties().stacksTo(1).durability(384).rarity(Rarity.RARE)));

    /** 矿工：勘探锤（stacksTo 1、durability 250）。 */
    public static final RegistryObject<Item> PROSPECTING_HAMMER = ITEMS.register("prospecting_hammer",
            () -> new com.example.isekai_life.miner.ItemProspectingHammer(new Item.Properties()
                    .stacksTo(1)
                    .durability(250)));

    /** 矿工：定向雷管（stacksTo 16）。 */
    public static final RegistryObject<Item> DIRECTIONAL_DYNAMITE = ITEMS.register("directional_dynamite",
            () -> new com.example.isekai_life.miner.ItemDirectionalDynamite(new Item.Properties()
                    .stacksTo(16)));

    /** 矿工：未雕琢的原石胚（NBT isekai:gem_quality / isekai:gem_affinity）。 */
    public static final RegistryObject<Item> UNCUT_GEM_BLANK = ITEMS.register("uncut_gem_blank",
            () -> new com.example.isekai_life.miner.ItemUncutGemBlank(new Item.Properties()));

    /** 矿工：研磨矿粉。 */
    public static final RegistryObject<Item> GROUND_MINERAL_POWDER = ITEMS.register("ground_mineral_powder",
            () -> new Item(new Item.Properties()));

    /** 矿工：淬火矿髓。 */
    public static final RegistryObject<Item> QUENCHING_ORE_MARROW = ITEMS.register("quenching_ore_marrow",
            () -> new Item(new Item.Properties()));

    /** 矿工：地脉矿盐。 */
    public static final RegistryObject<Item> LEYLINE_MINERAL_SALT = ITEMS.register("leyline_mineral_salt",
            () -> new Item(new Item.Properties()));

    /** 七宗罪饰品：无尽的饥饿（供阶段四 Handler 使用）。 */
    public static final RegistryObject<Item> ENDLESS_HUNGER = ITEMS.register("endless_hunger",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 七宗罪饰品：暴怒熔炉（供阶段四 Handler 使用）。 */
    public static final RegistryObject<Item> FURNACE_OF_WRATH = ITEMS.register("furnace_of_wrath",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    /** 七宗罪饰品：赌徒深渊（供阶段四 Handler 使用）。 */
    public static final RegistryObject<Item> GAMBLER_ABYSS = ITEMS.register("gambler_abyss",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));

    private ModItems() {
    }

    public static final RegistryObject<Item> NINE_LIVES_CAT_TAIL = ITEMS.register("nine_lives_cat_tail",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final RegistryObject<Item> CROWN_OF_PERMAFROST = ITEMS.register("crown_of_permafrost",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final RegistryObject<Item> BEWITCHING_VENOM = ITEMS.register("bewitching_venom",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final RegistryObject<Item> TRUE_DELUSION = ITEMS.register("true_delusion",
            () -> new Item(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final RegistryObject<Item> SOURCE_LOOM = ITEMS.register("source_loom",
            () -> new net.minecraft.world.item.BlockItem(ModBlocks.SOURCE_LOOM.get(), new Item.Properties()));

    /** 暴怒 · 焚炉魔匠首杀掉落：焚心余烬。 */
    public static final RegistryObject<Item> WRATH_HEART_EMBER = ITEMS.register("wrath_heart_ember",
            () -> new Item(new Item.Properties().stacksTo(16).rarity(Rarity.EPIC)));

    /** 刷怪蛋：暴怒 · 焚炉魔匠。 */
    public static final RegistryObject<Item> WRATH_BOSS_SPAWN_EGG = ITEMS.register("wrath_boss_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.WRATH_BOSS, 0x3B1814, 0xFF5511, new Item.Properties()));

    // ==================================================================
    // 异世界行囊系统（10 款行囊 + 5 款功能插件 + 5 款行囊专属挂件）
    // ==================================================================

    public static final RegistryObject<Item> COARSE_BACKPACK = ITEMS.register("coarse_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.COARSE));
    public static final RegistryObject<Item> MAGEWEAVE_BACKPACK = ITEMS.register("mageweave_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.MAGEWEAVE));
    public static final RegistryObject<Item> ASTRAL_BACKPACK = ITEMS.register("astral_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.ASTRAL));
    public static final RegistryObject<Item> DIMENSIONAL_BACKPACK = ITEMS.register("dimensional_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.DIMENSIONAL));
    public static final RegistryObject<Item> MINER_BACKPACK = ITEMS.register("miner_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.MINER));
    public static final RegistryObject<Item> ALCHEMIST_BACKPACK = ITEMS.register("alchemist_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.ALCHEMIST));
    public static final RegistryObject<Item> FORGESMITH_BACKPACK = ITEMS.register("forgesmith_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.FORGESMITH));
    public static final RegistryObject<Item> CHEF_BACKPACK = ITEMS.register("chef_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.CHEF));
    public static final RegistryObject<Item> RUNESMITH_BACKPACK = ITEMS.register("runesmith_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.RUNESMITH));
    public static final RegistryObject<Item> WEAVER_BACKPACK = ITEMS.register("weaver_backpack",
            () -> new com.example.isekai_life.backpack.ItemBackpack(com.example.isekai_life.backpack.BackpackKind.WEAVER));

    public static final RegistryObject<Item> PLUGIN_MAGNET = ITEMS.register("plugin_magnet",
            () -> new com.example.isekai_life.backpack.ItemBackpackPlugin(com.example.isekai_life.backpack.BackpackPluginType.MAGNET));
    public static final RegistryObject<Item> PLUGIN_FILTER = ITEMS.register("plugin_filter",
            () -> new com.example.isekai_life.backpack.ItemBackpackPlugin(com.example.isekai_life.backpack.BackpackPluginType.FILTER));
    public static final RegistryObject<Item> PLUGIN_REFILL = ITEMS.register("plugin_refill",
            () -> new com.example.isekai_life.backpack.ItemBackpackPlugin(com.example.isekai_life.backpack.BackpackPluginType.REFILL));
    public static final RegistryObject<Item> PLUGIN_STACK = ITEMS.register("plugin_stack",
            () -> new com.example.isekai_life.backpack.ItemBackpackPlugin(com.example.isekai_life.backpack.BackpackPluginType.STACK));
    public static final RegistryObject<Item> PLUGIN_VOID = ITEMS.register("plugin_void",
            () -> new com.example.isekai_life.backpack.ItemBackpackPlugin(com.example.isekai_life.backpack.BackpackPluginType.VOID));

    public static final RegistryObject<Item> CHARM_WIND_BELL = ITEMS.register("charm_wind_bell",
            () -> new com.example.isekai_life.backpack.ItemBackpackCharm(com.example.isekai_life.backpack.BackpackCharmType.WIND_BELL));
    public static final RegistryObject<Item> CHARM_MINER_LANTERN = ITEMS.register("charm_miner_lantern",
            () -> new com.example.isekai_life.backpack.ItemBackpackCharm(com.example.isekai_life.backpack.BackpackCharmType.MINER_LANTERN));
    public static final RegistryObject<Item> CHARM_LUCKY_CAT_BELL = ITEMS.register("charm_lucky_cat_bell",
            () -> new com.example.isekai_life.backpack.ItemBackpackCharm(com.example.isekai_life.backpack.BackpackCharmType.LUCKY_CAT_BELL));
    public static final RegistryObject<Item> CHARM_SENIOR_BADGE = ITEMS.register("charm_senior_badge",
            () -> new com.example.isekai_life.backpack.ItemBackpackCharm(com.example.isekai_life.backpack.BackpackCharmType.SENIOR_BADGE));
    public static final RegistryObject<Item> CHARM_FEATHER_CLASP = ITEMS.register("charm_feather_clasp",
            () -> new com.example.isekai_life.backpack.ItemBackpackCharm(com.example.isekai_life.backpack.BackpackCharmType.FEATHER_CLASP));

    public static Item backpackItem(com.example.isekai_life.backpack.BackpackKind kind) {
        return switch (kind) {
            case COARSE -> COARSE_BACKPACK.get();
            case MAGEWEAVE -> MAGEWEAVE_BACKPACK.get();
            case ASTRAL -> ASTRAL_BACKPACK.get();
            case DIMENSIONAL -> DIMENSIONAL_BACKPACK.get();
            case MINER -> MINER_BACKPACK.get();
            case ALCHEMIST -> ALCHEMIST_BACKPACK.get();
            case FORGESMITH -> FORGESMITH_BACKPACK.get();
            case CHEF -> CHEF_BACKPACK.get();
            case RUNESMITH -> RUNESMITH_BACKPACK.get();
            case WEAVER -> WEAVER_BACKPACK.get();
        };
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}
