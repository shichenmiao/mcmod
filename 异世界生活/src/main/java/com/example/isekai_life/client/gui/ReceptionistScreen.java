package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.npc.*;
import com.example.isekai_life.network.NetworkHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class ReceptionistScreen extends Screen {
    private static final String[] TABS={"登记交付","主线支线","考核钱庄","闲聊","名册外派"};
    private static final String[] MOODS={"normal","serious","surprised","smile","worried"};
    private DeskPacket data;
    private ResourceLocation previous,portrait;
    private int offset,ticks,left,top,w,capacity;
    private ReceptionistScreen(DeskPacket packet){super(Component.literal("冒险者协会"));data=packet;}
    public static ResourceLocation art(String id) {
        return ResourceLocation.fromNamespaceAndPath("isekai_life","textures/guild/"+id+".png");
    }
    public static void show(DeskPacket packet){
        var mc=Minecraft.getInstance();
        if(mc.screen instanceof ReceptionistScreen s&&s.data.entity()==packet.entity()){
            if(s.data.page()!=packet.page())s.offset=0;
            s.previous=s.portrait;
            s.data=packet;
            s.ticks=0;
            s.rebuildWidgets();
        }else mc.setScreen(new ReceptionistScreen(packet));
    }
    void send(int page,String action){NetworkHandler.sendToServer(new DeskPacket.Action(data.entity(),page,action));}
    void button(int x,int y,int width,String label,Runnable job){
        addRenderableWidget(Button.builder(Component.literal(font.plainSubstrByWidth(label,width-8)),b->job.run()).bounds(x,y,width,18).build());
    }
    protected void init(){
        w=Math.min(410,width-14);
        left=(width-w)/2;
        capacity=Math.max(1,Math.min(6,(height-126)/20));
        top=(height-120-capacity*20)/2;
        String mood=data.greeting().startsWith("你受伤")?"worried":MOODS[data.page()];
        portrait=art("outfit_lv"+data.outfit()+"_"+mood);
        if(minecraft.getResourceManager().getResource(portrait).isEmpty()) portrait=art("outfit_lv1_"+mood);
        String[] labels=data.entity()==-1?new String[]{"每日委托","发布悬赏"}:TABS;
        int col=(w-12)/labels.length;
        for(int i=0;i<labels.length;i++){
            int page=i;
            button(left+6+i*col,top+76,col-1,(page==data.page()?"§6":"")+labels[i],()->send(page,""));
        }
        offset=Math.min(offset,Math.max(0,data.rows().size()-capacity));
        for(int i=0;i<capacity&&i+offset<data.rows().size();i++){
            int row=i+offset;
            button(left+7,top+96+i*20,w-14,data.rows().get(row),()->send(data.page(),data.actions().get(row)));
        }
        int y=top+97+capacity*20;
        if(offset>0)button(left+7,y,55,"上一页",()->{offset=Math.max(0,offset-capacity);rebuildWidgets();});
        if(offset+capacity<data.rows().size())button(left+w-62,y,55,"下一页",()->{offset+=capacity;rebuildWidgets();});
        button(width/2-28,y,56,"离开",this::onClose);
    }
    public boolean isPauseScreen(){return false;}
    public void tick(){ticks++;}
    public void render(GuiGraphics g,int mx,int my,float partial){
        renderBackground(g);
        g.fill(left,top,left+w,top+120+capacity*20,0xffc49b64);
        g.fill(left+1,top+1,left+w-1,top+119+capacity*20,0xff192334);
        g.fill(left+6,top+6,left+w-6,top+73,0xff293951);
        if(previous!=null&&ticks<5)g.blit(previous,left+9,top+7,66,66,0,0,48,48,48,48);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.setColor(1,1,1,previous==null?1:Math.min(1,(ticks+partial)/5));
        g.blit(portrait,left+9,top+7,66,66,0,0,48,48,48,48);
        g.setColor(1,1,1,1);
        g.drawString(font,"莉雅  /  冒险者协会",left+84,top+17,0xffd383);
        g.drawWordWrap(font,Component.literal(data.greeting().substring(0,Math.min(ticks,data.greeting().length()))),left+84,top+36,w-98,0xffefdc);
        super.render(g,mx,my,partial);
    }
}
