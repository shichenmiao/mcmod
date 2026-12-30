package com.example.isekai_life.client;

import com.example.isekai_life.client.gui.*;
import com.example.isekai_life.inventory.WorkMenus;
import com.example.isekai_life.network.*;
import com.example.isekai_life.registry.ModEntities;
import net.minecraft.client.*;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT)
public class WorkshopKeys {
    private static KeyMapping key(String name,int code){return new KeyMapping("key.isekai_life."+name,code,"key.categories.isekai_life");}
    public static final KeyMapping SIGHT=key("sight",GLFW.GLFW_KEY_N);
    public static final KeyMapping WHEEL=key("pouch",GLFW.GLFW_KEY_G);
    public static final KeyMapping BACKPACK=key("backpack",GLFW.GLFW_KEY_B);

    @Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static class Setup {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e){
            e.register(SIGHT);
            e.register(WHEEL);
            e.register(BACKPACK);
        }
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e){
            e.registerEntityRenderer(ModEntities.FLASK.get(),ThrownItemRenderer::new);
            e.registerEntityRenderer(ModEntities.DYNAMITE.get(),ThrownItemRenderer::new);
        }
        @SubscribeEvent public static void setup(FMLClientSetupEvent e){
            e.enqueueWork(()->{
                MenuScreens.register(WorkMenus.POUCH.get(),PotionPouchScreen::new);
                MenuScreens.register(WorkMenus.LOOM.get(),SourceLoomScreen::new);
                MenuScreens.register(WorkMenus.BACKPACK.get(),BackpackScreen::new);
            });
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if (e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null) return;
        if (mc.screen!=null) return;
        while (SIGHT.consumeClick()) NetworkHandler.sendToServer(new WorkshopActionPacket(2));
        while (BACKPACK.consumeClick()) NetworkHandler.sendToServer(new OpenBackpackPacket());
        if (WHEEL.consumeClick()){
            if (mc.player.isShiftKeyDown()) NetworkHandler.sendToServer(new C2SUsePouchSlotPacket(-1));
            else if (!com.example.isekai_life.item.ItemPotionPouch.equipped(mc.player).isEmpty()) mc.setScreen(new AlchemyWheelScreen());
        }
    }
}
