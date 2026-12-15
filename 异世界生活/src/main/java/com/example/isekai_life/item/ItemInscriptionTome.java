package com.example.isekai_life.item;

import net.minecraft.world.item.Item;

public final class ItemInscriptionTome extends Item {
    public final int capacity;
    public ItemInscriptionTome(int capacity) {
        super(new Properties().stacksTo(1));
        this.capacity = capacity;
    }
}
