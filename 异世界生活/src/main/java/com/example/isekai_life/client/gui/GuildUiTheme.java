package com.example.isekai_life.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

final class GuildUiTheme {
    static final int GOLD=0xffedca89, TEAL=0xff82eadc, EDGE=0xff907349, INK=0xff091222;
    private GuildUiTheme(){}

    static void card(GuiGraphics g,int x,int y,int w,int h,int edge,int light,int dark){
        g.fill(x,y,x+w,y+h,edge);
        g.fillGradient(x+1,y+1,x+w-1,y+h-1,light,dark);
    }

    static void jewels(GuiGraphics g,int x,int y,int w,int h,int color){
        for(int i=0;i<4;i++){
            int a=x+((i&1)==0?2:w-3), b=y+(i<2?2:h-3);
            g.fill(a-2,b,a+3,b+1,color);
            g.fill(a,b-2,a+1,b+3,color);
            g.fill(a-1,b-1,a+2,b+2,color);
            g.fill(a,b,a+1,b+1,0xfffff4c8);
        }
    }

    static void frame(GuiGraphics g,int x,int y,int w,int h){
        g.fill(x-2,y-2,x+w+2,y+h+3,0x99020409);
        card(g,x,y,w,h,EDGE,0xff152538,INK);
        card(g,x+2,y+2,w-4,h-4,0xff685a43,0xff192d49,0xff080e1b);
        g.fill(x+w/4,y+2,x+w*3/4,y+3,GOLD);
        jewels(g,x,y,w,h,GOLD);
    }

    static void slot(GuiGraphics g,int x,int y,int w,int h,boolean hot){
        card(g,x,y,w,h,hot?TEAL:0xff53657b,hot?0xff24485a:0xff050c17,hot?0xff367675:0xff14263b);
        g.fill(x+1,y+1,x+w-1,y+2,0x70000000);
    }

    static void meter(GuiGraphics g,int x,int y,int w,int value,boolean heart){
        int n=(w-4)*Math.max(0,Math.min(100,value))/100;
        card(g,x,y,w,8,EDGE,0xff030812,0xff1a2c42);
        if(n>0)g.fillGradient(x+2,y+2,x+2+n,y+6,heart?0xffffb7bd:TEAL,heart?0xffbb3858:0xff21736c);
    }

    enum Style { NORMAL, SELECTED, PRIMARY }

    static final class GoldButton extends Button {
        private final Style style;
        GoldButton(int x,int y,int w,String text,Style style,Runnable click){
            super(x,y,w,18,Component.literal(Minecraft.getInstance().font.plainSubstrByWidth(text,w-6)),
                    b->click.run(),DEFAULT_NARRATION);
            this.style=style;
            if(!text.equals(getMessage().getString()))setTooltip(Tooltip.create(Component.literal(text)));
        }
        @Override public void renderWidget(GuiGraphics g,int mx,int my,float dt){
            int x=getX(),y=getY(),w=getWidth();
            boolean hot=active&&isHoveredOrFocused(), tab=style==Style.SELECTED, primary=style==Style.PRIMARY;
            int rim=!active?0xff364252:hot?TEAL:tab||primary?GOLD:EDGE;
            int light=!active?0xff202938:tab?0xff996733:hot?0xff37617a:primary?0xff265760:0xff233e5d;
            int dark=!active?0xff121923:tab?0xff523217:primary?0xff102d37:INK;
            card(g,x,y,w,18,rim,light,dark);
            g.fill(x+2,y+1,x+w-2,y+2,hot?0x80ffffff:0x24ffffff);
            if(tab)g.fill(x+3,y+16,x+w-3,y+18,GOLD);
            g.drawCenteredString(Minecraft.getInstance().font,getMessage(),x+w/2,y+5,
                    !active?0xff8994a2:hot?0xffffffff:primary||tab?0xffffe1a1:0xffeee3ce);
        }
    }
}
