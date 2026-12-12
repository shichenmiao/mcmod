package com.hm.tachiaddon.item;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Tier;
import yesman.epicfight.world.item.WeaponItem;

/**
 * 强化太刀物品类。
 *
 * <p>逐字对应 cdmoveset 的 net.corruptdog.cdm.world.item.items.TachiItem：
 * 攻击力 +4、攻速 -2.8，材质由构造参数决定。</p>
 */
public class TachiItem extends WeaponItem {
    public TachiItem(Item.Properties properties, Tier tier) {
        super(tier, 4, -2.8F, properties);
    }
}
