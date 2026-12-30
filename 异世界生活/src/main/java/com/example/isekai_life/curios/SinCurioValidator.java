package com.example.isekai_life.curios;

import com.example.isekai_life.registry.ModItems;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;

public final class SinCurioValidator {
    private static final CopyOnWriteArrayList<Supplier<? extends Item>> HEADS =
            new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Supplier<? extends Item>> UNIQUES =
            new CopyOnWriteArrayList<>();

    public static void registerHead(Supplier<? extends Item> item) {
        if (item != null) {
            HEADS.add(item);
        }
    }

    public static void registerUnique(Supplier<? extends Item> item) {
        if (item != null) {
            UNIQUES.add(item);
        }
    }

    public static boolean head(ItemStack s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (Supplier<? extends Item> supplier : HEADS) {
            Item item = supplier.get();
            if (item != null && s.is(item)) {
                return true;
            }
        }
        return false;
    }

    public static boolean unique(ItemStack s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        if (head(s) || s.is(ModItems.POTION_POUCH.get())) {
            return true;
        }
        for (Supplier<? extends Item> supplier : UNIQUES) {
            Item item = supplier.get();
            if (item != null && s.is(item)) {
                return true;
            }
        }
        return false;
    }

    public static boolean conflicts(ItemStack a, ItemStack b) {
        return a.is(b.getItem()) || (head(a) && head(b));
    }
}
