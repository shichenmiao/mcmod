package com.example.isekai_life.guild.dispatch;

import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.*;
import net.minecraftforge.registries.ForgeRegistries;

public final class BountyRules {
    private static final Set<String> FORBIDDEN=Set.of("air","bedrock","barrier","light","command_block",
            "chain_command_block","repeating_command_block","command_block_minecart","structure_block",
            "structure_void","jigsaw","debug_stick","knowledge_book","spawner","end_portal_frame","budding_amethyst",
            "reinforced_deepslate","suspicious_sand","suspicious_gravel","petrified_oak_slab","bundle",
            "guild_module_anchor","receptionist_anchor","inscription_codex","inscription_grimoire","starter",
            "skill_point_scroll","mastery_codex","guild_cornerstone","isekai_ledger");

    public static boolean allowed(ResourceLocation key,boolean hunt) {
        if (key==null) return false;
        if (hunt) {
            if (!ForgeRegistries.ENTITY_TYPES.containsKey(key)) return false;
            var entity=ForgeRegistries.ENTITY_TYPES.getValue(key);
            return entity!=null && entity.getCategory()!=MobCategory.MISC && !key.getNamespace().equals("isekai_life")
                    && !Set.of("villager","wandering_trader","iron_golem","snow_golem","player","companion","receptionist").contains(key.getPath());
        }
        if (!ForgeRegistries.ITEMS.containsKey(key)) return false;
        var item=ForgeRegistries.ITEMS.getValue(key);
        return item!=null && item!=Items.AIR && !FORBIDDEN.contains(key.getPath()) && !(item instanceof SpawnEggItem)
                && !key.getPath().endsWith("_spawn_egg") && !(item instanceof com.example.isekai_life.guild.currency.IsekaiCurrency)
                && item.getMaxStackSize()>0;
    }

    public static int limit(ResourceLocation id,boolean hunt) {
        return hunt?32:Math.min(64,ForgeRegistries.ITEMS.getValue(id).getMaxStackSize());
    }

    public static int minimum(ResourceLocation id,boolean hunt,int count) {
        if (!hunt) return Math.max(100,25*count);
        return Math.max(DispatchService.bossLoot(id.toString())==null?150:1000,40*count);
    }

    public static int rate(int price,int floor) { return Math.min(375,price*100/floor); }

    public static int seconds(int floor,int count,int rate,boolean war) {
        int time=Math.max(45,90+count*4+floor/20-(rate-100)/4);
        return war?time*4/5:time;
    }
}
