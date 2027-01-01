package com.hm.tachiaddon.item;

import com.hm.tachiaddon.Tachiaddon;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 6 把强化太刀，材质与等级完全照抄 cdmoveset 的 CDAddonItems。
 *
 * <p>注意 cdmoveset 自身的等级映射是非线性的（木太刀用 STONE、石太刀用 IRON、铁太刀用 DIAMOND），
 * 这里原样保留，保证"复制出来"的属性与原件一致。</p>
 */
public class TachiItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, Tachiaddon.MOD_ID);

    public static final RegistryObject<Item> S_WOODEN_TACHI =
            ITEMS.register("s_wooden_tachi", () -> new TachiItem(new Item.Properties(), Tiers.STONE));
    public static final RegistryObject<Item> S_STONE_TACHI =
            ITEMS.register("s_stone_tachi", () -> new TachiItem(new Item.Properties(), Tiers.IRON));
    public static final RegistryObject<Item> S_IRON_TACHI =
            ITEMS.register("s_iron_tachi", () -> new TachiItem(new Item.Properties(), Tiers.DIAMOND));
    public static final RegistryObject<Item> S_GOLDEN_TACHI =
            ITEMS.register("s_golden_tachi", () -> new TachiItem(new Item.Properties(), Tiers.GOLD));
    public static final RegistryObject<Item> S_DIAMOND_TACHI =
            ITEMS.register("s_diamond_tachi", () -> new TachiItem(new Item.Properties(), Tiers.DIAMOND));
    public static final RegistryObject<Item> S_NETHERITE_TACHI =
            ITEMS.register("s_netherite_tachi", () -> new TachiItem(new Item.Properties().fireResistant(), Tiers.NETHERITE));

    /** 融合镰刀「蚀月死镰」：复用 WOM 弑神镰刀普攻+大风车 与 EpicFight-Extra 镰刀抓取派生。 */
    public static final RegistryObject<Item> ECLIPSE_SCYTHE =
            ITEMS.register("eclipse_scythe", () -> new SwordItem(Tiers.NETHERITE, 5, -2.5F, new Item.Properties().fireResistant()));
}
