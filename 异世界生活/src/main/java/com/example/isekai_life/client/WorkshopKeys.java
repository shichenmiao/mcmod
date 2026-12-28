package com.example.isekai_life.client;

import com.example.isekai_life.client.gui.*;
import com.example.isekai_life.client.renderer.MirageDecoyRenderer;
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
import net.minecraftforge.fml.*;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT)
public class WorkshopKeys {
    private static KeyMapping key(String name,int code){return new KeyMapping("key.isekai_life."+name,code,"key.categories.isekai_life");}
    private static final KeyMapping[] skills={key("head",GLFW.GLFW_KEY_J),key("mirage",GLFW.GLFW_KEY_K),key("sight",GLFW.GLFW_KEY_N)};
    public static final KeyMapping WHEEL=key("pouch",GLFW.GLFW_KEY_G);
    public static final KeyMapping BACKPACK=key("backpack",GLFW.GLFW_KEY_B);
    private static int dream;
    public static void hold(FrozenShotPacket packet) {
        var l=Minecraft.getInstance().level;
        if (l!=null && l.getEntity(packet.id()) instanceof net.minecraft.world.entity.projectile.Projectile shot) {
            shot.getPersistentData().putLong("isekai:shot_until",packet.until());
            shot.setPos(packet.x(),packet.y(),packet.z());
            shot.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        }
    }
    public static void dream(int ticks){dream=ticks;}

    @Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
    public static class Setup {
        @SubscribeEvent public static void keys(RegisterKeyMappingsEvent e){
            for (var k:skills) e.register(k);
            e.register(WHEEL);
            e.register(BACKPACK);
        }
        @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers e){
            e.registerEntityRenderer(ModEntities.MIRAGE.get(),MirageDecoyRenderer::new);
            e.registerEntityRenderer(ModEntities.FLASK.get(),ThrownItemRenderer::new);
            e.registerEntityRenderer(ModEntities.DYNAMITE.get(),ThrownItemRenderer::new);
        }
        @SubscribeEvent public static void setup(FMLClientSetupEvent e){
            e.enqueueWork(()->{
                MenuScreens.register(WorkMenus.POUCH.get(),PotionPouchScreen::new);
                MenuScreens.register(WorkMenus.LOOM.get(),SourceLoomScreen::new);
                MenuScreens.register(WorkMenus.BACKPACK.get(),BackpackScreen::new);
                NineLivesCatRenderer.setup();
                if (ModList.get().isLoaded("curios")) com.example.isekai_life.client.renderer.PermafrostCrownRenderer.install();
            });
        }
    }
    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e){
        if (e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null){dream=0;return;}
        if (dream>0 && !mc.isPaused()) dream--;
        if (mc.screen!=null) return;
        for (int i=0;i<skills.length;i++) while(skills[i].consumeClick()) NetworkHandler.sendToServer(new WorkshopActionPacket(i));
        while (BACKPACK.consumeClick()) NetworkHandler.sendToServer(new OpenBackpackPacket());
        if (WHEEL.consumeClick()){
            if (mc.player.isShiftKeyDown()) NetworkHandler.sendToServer(new C2SUsePouchSlotPacket(-1));
            else if (!com.example.isekai_life.item.ItemPotionPouch.equipped(mc.player).isEmpty()) mc.setScreen(new AlchemyWheelScreen());
        }
    }
    @SubscribeEvent public static void overlay(RenderGuiEvent.Post e){
        if (dream<=0) return;
        var g=e.getGuiGraphics();
        int w=g.guiWidth(),h=g.guiHeight();
        for(int i=0;i<24;i++){
            int c=((24-i)*4<<24)|0x9769ec;
            g.fill(i,i,w-i,i+1,c);g.fill(i,h-i-1,w-i,h-i,c);
            g.fill(i,i,i+1,h-i,c);g.fill(w-i-1,i,w-i,h-i,c);
        }
        for(int i=0;i<70;i++){
            int x=(i*139+dream/3)%w,y=i*71%18;
            if(i%2==0)y=h-1-y;
            g.fill(x-1,y,x+2,y+1,0x99ccffff);
            g.fill(x,y-1,x+1,y+2,0x99ffffff);
        }
    }
}
