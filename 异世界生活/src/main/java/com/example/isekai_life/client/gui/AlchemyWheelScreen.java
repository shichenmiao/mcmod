package com.example.isekai_life.client.gui;

import com.example.isekai_life.client.WorkshopKeys;
import com.example.isekai_life.item.ItemPotionPouch;
import com.example.isekai_life.network.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import java.util.List;

public class AlchemyWheelScreen extends Screen {
    private List<ItemStack> doses;
    private int count,selected=-1;
    private boolean sent;
    public AlchemyWheelScreen(){super(Component.literal("药水袋"));}
    AlchemyWheelScreen(List<ItemStack> sample){this(); doses=sample;}
    protected void init(){
        if(doses==null) doses=ItemPotionPouch.read(ItemPotionPouch.equipped(minecraft.player));
        count=Math.min(doses.size(),8);
    }
    public boolean isPauseScreen(){return false;}
    public void render(GuiGraphics g,int mx,int my,float delta){
        int x=width/2,y=height/2,r=Math.min(74,height/3);
        double step=2*Math.PI/count;
        selected=Math.hypot(mx-x,my-y)<18?-1:Math.floorMod((int)Math.round(Math.atan2(mx-x,y-my)/step),count);
        for(int i=-r-23;i<=r+23;i++){
            int a=(int)Math.sqrt((r+23)*(r+23)-i*i);
            g.fill(x-a,y+i,x+a,y+i+1,0xb010172c);
        }
        for(int i=0;i<count;i++){
            int a=x+(int)(r*Math.sin(i*step)),b=y-(int)(r*Math.cos(i*step));
            g.fill(a-15,b-15,a+15,b+15,i==selected?0xffffce77:0xff62869b);
            g.fill(a-14,b-14,a+14,b+14,i==selected?0xff6a4932:0xff172538);
            g.renderItem(doses.get(i),a-8,b-8);
            g.renderItemDecorations(font,doses.get(i),a-8,b-8);
        }
        g.drawCenteredString(font,selected<0?"移至中心取消":doses.get(selected).isEmpty()?"空":doses.get(selected).getHoverName().getString(),x,y-4,0xffe3ad);
        if (selected>=0 && !doses.get(selected).isEmpty()) g.renderTooltip(font,doses.get(selected),mx,my);
    }
    private boolean choose(){
        if(!sent && selected>=0 && !doses.get(selected).isEmpty()) NetworkHandler.sendToServer(new C2SUsePouchSlotPacket(selected));
        sent=true;
        onClose();
        return true;
    }
    public boolean mouseReleased(double x,double y,int button){return button==0 || WorkshopKeys.WHEEL.matchesMouse(button)?choose():super.mouseReleased(x,y,button);}
    public boolean keyReleased(int code,int scan,int mods){
        return WorkshopKeys.WHEEL.matches(code,scan)?choose():super.keyReleased(code,scan,mods);
    }
}
