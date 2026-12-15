package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.GuildLabels;
import com.example.isekai_life.guild.companion.CompanionMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public class CompanionScreen extends AbstractContainerScreen<CompanionMenu> {
    private Button order;
    private static final String[] SLOTS={"主手","副手","靴","腿","胸","头","饰Ⅰ","饰Ⅱ","饰Ⅲ"};
    public CompanionScreen(CompanionMenu menu,Inventory inventory,Component name){
        super(menu,inventory,name);
        imageWidth=178;
        imageHeight=199;
    }
    @SubscribeEvent public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e){
        e.enqueueWork(()->net.minecraft.client.gui.screens.MenuScreens.register(CompanionMenu.TYPE.get(),CompanionScreen::new));
    }
    @Override protected void init(){
        super.init();
        order=addRenderableWidget(Button.builder(Component.literal("驻守"),b->send(0)).bounds(leftPos+65,topPos+52,45,18).build());
        addRenderableWidget(Button.builder(Component.literal("喂食 / 救援"),b->send(1)).bounds(leftPos+111,topPos+52,60,18).build());
    }
    private void send(int action){
        if(minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,action);
    }
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        int x=leftPos,y=topPos;
        g.fill(x,y,x+178,y+199,0xffbc955b);
        g.fill(x+1,y+1,x+177,y+198,0xff15202e);
        g.fillGradient(x+6,y+6,x+61,y+71,0xff263447,0xff426168);
        if(menu.companion!=null)InventoryScreen.renderEntityInInventoryFollowsMouse(g,x+33,y+67,29,x+33-mx,y+25-my,menu.companion);
        for(var slot:menu.slots)g.fill(x+slot.x-1,y+slot.y-1,x+slot.x+16,y+slot.y+16,slot.index<9?0xff705435:0xff344456);
        GuildRenderers.SegmentedBar.draw(g,x+66,y+45,102,menu.stat(0));
        g.fill(x+66,y+44,x+68,y+51,0xfff17469);
        g.fill(x+166,y+44,x+168,y+51,0xffffcd69);
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){
        g.drawString(font,font.plainSubstrByWidth(title.getString()+" · "+GuildLabels.label(menu.role),105),66,7,0xffffd386);
        g.drawString(font,"生命 "+menu.stat(1)+"/"+menu.stat(2)+"   ♥ "+menu.stat(0),66,20,0xffffc6b0);
        g.drawString(font,"攻击 "+menu.stat(3)+"  护甲 "+menu.stat(4),66,32,0xffd6f4ef);
        for(int i=0;i<9;i++)g.drawCenteredString(font,SLOTS[i],17+18*i,74,0xffebcb96);
        g.drawString(font,"背包",9,106,0xffb6d3d9);
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        renderBackground(g);
        order.setMessage(Component.literal(menu.stat(5)==0?"驻守":"同行"));
        super.render(g,x,y,partial);
        renderTooltip(g,x,y);
        if(x>=leftPos+66&&x<=leftPos+168&&y>=topPos+43&&y<=topPos+51)
            g.renderTooltip(font,Component.literal("好感 0 离队 · 100 可留守"),x,y);
    }
}
