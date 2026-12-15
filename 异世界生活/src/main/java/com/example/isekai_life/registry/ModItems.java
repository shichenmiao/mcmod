package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.item.ItemIsekaiLedger;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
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
            () -> new com.example.isekai_life.item.ItemInscriptionTome(2));
    public static final RegistryObject<Item> INSCRIPTION_CODEX = ITEMS.register("inscription_codex",
            () -> new com.example.isekai_life.item.ItemInscriptionTome(4));
    public static final RegistryObject<Item> INSCRIPTION_GRIMOIRE = ITEMS.register("inscription_grimoire",
            () -> new com.example.isekai_life.item.ItemInscriptionTome(8));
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
    public static final RegistryObject<Item> GUILD_CHARM = ITEMS.register("guild_charm", () -> new Item(new Item.Properties()));
    public static final RegistryObject<Item> GUILD_BLADE = ITEMS.register("guild_blade", () -> new net.minecraft.world.item.SwordItem(net.minecraft.world.item.Tiers.DIAMOND,3,-2.4f,new Item.Properties()));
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

    private ModItems() {
    }

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
    }
}
