package com.example.isekai_life.item;

import com.example.isekai_life.registry.ModItems;
import com.example.isekai_life.guild.Guild;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid="isekai_life")
public final class ItemGuildBlade extends SwordItem {
    public ItemGuildBlade() { super(Tiers.DIAMOND,3,-2.4f,new Properties().durability(1800)); }
    @Override public boolean isValidRepairItem(ItemStack s,ItemStack material) {
        return material.is(ModItems.FORGE_STEEL_INGOT.get()) || super.isValidRepairItem(s,material);
    }

    @SubscribeEvent public static void bonus(LivingHurtEvent e) {
        if (!(e.getSource().getDirectEntity() instanceof ServerPlayer p) || !p.getMainHandItem().is(ModItems.GUILD_BLADE.get())) return;
        var d=Guild.person(p);
        String target=ForgeRegistries.ENTITY_TYPES.getKey(e.getEntity().getType()).toString();
        for (String group:new String[]{"orders","dispatch"}) {
            var jobs=d.getCompound(group);
            for (var key:jobs.getAllKeys()) {
                var j=jobs.getCompound(key);
                boolean order=group.equals("orders");
                if ((order?"ACTIVE":"AWAY").equals(j.getString("state")) &&
                        target.equals(j.getString(order?"target":"huntTarget"))) {
                    e.setAmount(e.getAmount()*1.15f);
                    return;
                }
            }
        }
    }
}
