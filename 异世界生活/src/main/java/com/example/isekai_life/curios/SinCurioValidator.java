package com.example.isekai_life.curios;

import net.minecraft.world.item.ItemStack;
import static com.example.isekai_life.registry.ModItems.*;

public final class SinCurioValidator {
    public static boolean head(ItemStack s) { return s.is(TRUE_DELUSION.get()) || s.is(CROWN_OF_PERMAFROST.get()); }
    public static boolean unique(ItemStack s) {
        return head(s) || s.is(ENDLESS_HUNGER.get()) || s.is(FURNACE_OF_WRATH.get()) ||
                s.is(GAMBLER_ABYSS.get()) || s.is(BEWITCHING_VENOM.get()) || s.is(NINE_LIVES_CAT_TAIL.get())
                || s.is(POTION_POUCH.get());
    }
    public static boolean conflicts(ItemStack a,ItemStack b) { return a.is(b.getItem()) || head(a)&&head(b); }
}
