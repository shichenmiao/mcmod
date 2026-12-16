package com.example.isekai_life.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

abstract class WorkshopScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    WorkshopScreen(T menu,Inventory inv,Component title){
        super(menu,inv,title);
        imageWidth=188;imageHeight=180;inventoryLabelY=83;inventoryLabelX=14;
    }
    protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        int x=leftPos,y=topPos;
        g.fill(x,y,x+188,y+180,0xffba935f);
        g.fill(x+1,y+1,x+187,y+179,0xff152336);
        g.fill(x+2,y+2,x+186,y+19,0xff263953);
        for(var slot:menu.slots){
            int a=x+slot.x,b=y+slot.y;
            g.fill(a-1,b-1,a+17,b+17,0xff537080);
            g.fill(a,b,a+16,b+16,0xff0b1423);
        }
    }
    protected void renderLabels(GuiGraphics g,int x,int y){
        g.drawString(font,title,10,6,0xffda94);
        g.drawString(font,playerInventoryTitle,14,83,0xb4cfdd);
    }
    public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g);
        super.render(g,mx,my,partial);
        renderTooltip(g,mx,my);
    }
}
