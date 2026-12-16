package com.example.isekai_life.client.gui;

import com.example.isekai_life.inventory.SourceLoomMenu;
import com.example.isekai_life.weaving.SourceLoomBlockEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;

public class SourceLoomScreen extends WorkshopScreen<SourceLoomMenu> {
    public SourceLoomScreen(SourceLoomMenu menu,Inventory inv,Component title){super(menu,inv,title);}
    private Button alternate,start;
    protected void init(){
        super.init();
        start=addRenderableWidget(Button.builder(Component.literal("织造"),b->minecraft.gameMode.handleInventoryButtonClick(menu.containerId,0))
                .bounds(leftPos+118,topPos+59,57,18).build());
        alternate=addRenderableWidget(Button.builder(Component.empty(),b->minecraft.gameMode.handleInventoryButtonClick(menu.containerId,1))
                .bounds(leftPos+9,topPos+59,103,18).build());
    }
    protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        super.renderBg(g,partial,mx,my);
        var input=menu.getSlot(0).getItem();
        var alt=SourceLoomBlockEntity.alternate(input);
        var out=SourceLoomBlockEntity.result(input);
        boolean idle=menu.data.get(1)==0 && !menu.getSlot(2).hasItem();
        start.active=idle && !out.isEmpty();
        alternate.visible=idle && !alt.isEmpty();
        if (alternate.visible) alternate.setMessage(alt.getHoverName());
        start.setMessage(alternate.visible?out.getHoverName():Component.literal("织造"));
    }
    protected void renderLabels(GuiGraphics g,int x,int y){
        super.renderLabels(g,x,y);
        boolean ars=com.example.isekai_life.profession.ProfessionModGate.hasArsNouveau();
        g.drawString(font,ars?"原料  魔源罐 · 6 格内":"原料  青金石",15,23,0xb4cfdd);
        g.drawString(font,"成品",151,23,0xb4cfdd);
        g.fill(76,39,143,47,0xff0b1423);
        g.fill(77,40,77+menu.data.get(0)*65/100,46,0xff4ae4ce);
        int state=menu.data.get(1);
        var out=SourceLoomBlockEntity.result(menu.getSlot(0).getItem());
        String hint=state==2?(ars?"周围魔源不足":"放入青金石"):state==1?"织造中 "+menu.data.get(0)+"%":out.isEmpty()?"放入线、织物或药水袋":out.getHoverName().getString();
        if (!alternate.visible) g.drawString(font,font.plainSubstrByWidth(hint,103),11,64,0xffda94);
    }
}
