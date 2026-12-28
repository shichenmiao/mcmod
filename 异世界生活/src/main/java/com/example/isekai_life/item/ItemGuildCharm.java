package com.example.isekai_life.item;

import com.example.isekai_life.registry.ModItems;
import java.util.UUID;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.Item;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="isekai_life")
public final class ItemGuildCharm extends Item {
    public ItemGuildCharm() { super(new Properties().stacksTo(1)); }
    private static final AttributeModifier ARMOR=new AttributeModifier(
            UUID.fromString("0a8c9ab4-a1ee-44d1-b467-f905215e7b5f"),"Guild charm",1,AttributeModifier.Operation.ADDITION);

    @SubscribeEvent public static void update(TickEvent.PlayerTickEvent e) {
        var p=e.player;
        if (e.phase!=TickEvent.Phase.END || p.level().isClientSide || p.tickCount%10!=0) return;
        var attr=p.getAttribute(Attributes.ARMOR);
        if (attr==null) return;
        var pack=com.example.isekai_life.backpack.ItemBackpack.equipped(p);
        boolean held=p.getOffhandItem().is(ModItems.GUILD_CHARM.get()) ||
                p.getInventory().items.stream().anyMatch(s->s.is(ModItems.GUILD_CHARM.get())) ||
                (!pack.isEmpty() && com.example.isekai_life.backpack.BackpackData.hasCharmItem(pack,ModItems.GUILD_CHARM.get()));
        if (held && !attr.hasModifier(ARMOR)) attr.addTransientModifier(ARMOR);
        if (!held && attr.hasModifier(ARMOR)) attr.removeModifier(ARMOR);
    }
}
