package com.example.isekai_life.client;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import com.example.isekai_life.curios.sins.NineLivesCatTailHandler;
import com.example.isekai_life.registry.ModItems;

public class NineLivesCatRenderer {
    public static void setup(){
        ItemProperties.register(ModItems.NINE_LIVES_CAT_TAIL.get(),ResourceLocation.tryParse("isekai_life:lives"),
                (stack,level,entity,seed)->NineLivesCatTailHandler.lives(stack)/10f);
    }
}
