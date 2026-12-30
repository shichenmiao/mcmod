package com.example.isekai_sins.client;

import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import com.example.isekai_sins.curios.sins.NineLivesCatTailHandler;
import com.example.isekai_sins.registry.SinItems;

public class NineLivesCatRenderer {
    public static void setup(){
        ItemProperties.register(SinItems.NINE_LIVES_CAT_TAIL.get(),ResourceLocation.tryParse("isekai_sins:lives"),
                (stack,level,entity,seed)->NineLivesCatTailHandler.lives(stack)/10f);
    }
}
