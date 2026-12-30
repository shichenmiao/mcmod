package com.example.isekai_life.curios.sins;

import com.example.isekai_life.curios.*;
import com.example.isekai_life.registry.ModEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

public final class CuriosLookup {
    public static ItemStack worn(LivingEntity e,Item item) {
        if (e==null || item==null || item==Items.AIR) return ItemStack.EMPTY;
        if (ModList.get().isLoaded("curios")) return CuriosSlotRegistry.find(e,item);
        // Standalone mode mirrors the original hotbar fallback. First headpiece wins.
        if (e instanceof Player p) {
            boolean head=SinCurioValidator.head(item.getDefaultInstance());
            for (int i=0;i<=9;i++) {
                var s=i==9?p.getOffhandItem():p.getInventory().getItem(i);
                if (s.is(item)) return s;
                if (head && SinCurioValidator.head(s)) break;
            }
        }
        return ItemStack.EMPTY;
    }
    public static boolean isWearing(LivingEntity e,Item item) { return !worn(e,item).isEmpty(); }
    public static boolean isWearingById(LivingEntity e,String id) {
        if (id==null) return false;
        var key=ResourceLocation.tryParse("isekai_life:"+id);
        return key!=null && isWearingById(e,key);
    }
    public static boolean isWearingById(LivingEntity e,ResourceLocation key) {
        return key!=null && isWearing(e,ForgeRegistries.ITEMS.getValue(key));
    }
    public static boolean hasFeastEffect(LivingEntity e) { return e!=null && e.hasEffect(ModEffects.FEAST.get()); }
}
