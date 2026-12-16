package com.example.isekai_life.client.gui;

import com.example.isekai_life.inventory.PotionPouchMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.client.gui.GuiGraphics;

public class PotionPouchScreen extends WorkshopScreen<PotionPouchMenu> {
    public PotionPouchScreen(PotionPouchMenu menu,Inventory inv,Component title){super(menu,inv,title);}
    protected void renderLabels(GuiGraphics g,int x,int y){
        super.renderLabels(g,x,y);
        g.drawString(font,menu.count+" 格",145,6,0xffda94);
        if (menu.count<18) g.drawCenteredString(font,"前 "+Math.min(menu.count,8)+" 格用于快捷轮盘",94,68,0x82c9c2);
    }
}
