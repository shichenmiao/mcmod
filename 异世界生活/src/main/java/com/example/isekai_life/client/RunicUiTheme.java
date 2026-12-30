package com.example.isekai_life.client;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.inventory.Slot;
import java.util.List;

final class RunicUiTheme {
    static final int GOLD=0xffedca89, TEAL=0xff82eadc, INK=0xff402b1e, PALE=0xffeee3ce,
            BRASS=0xffba935f, RIM=0xff485e73, NIGHT=0xff101925, BLUE=0xff263953, VIOLET=0xffdaabff;
    final GuiGraphics g;
    final Font font;
    final int x,y;
    final int pulse=(int)(165+65*Math.sin(Util.getMillis()*.004));

    RunicUiTheme(GuiGraphics g,Font font,int x,int y) {
        this.g=g;
        this.font=font;
        this.x=x;
        this.y=y;
    }

    static boolean inside(double x,double y,int a,int b,int w,int h) {
        return x>=a && y>=b && x<a+w && y<b+h;
    }

    boolean over(int a,int b,int w,int h) { return inside(x,y,a,b,w,h); }

    static int tint(int color,int opacity) { return (color&0xffffff)|(opacity<<24); }

    void label(String s,int a,int b,int w,int color,boolean center) {
        float scale=Mth.clamp((float)w/Math.max(1,font.width(s)),.72f,1f);
        String fit=font.plainSubstrByWidth(s,(int)(w/scale));
        g.pose().pushPose();
        g.pose().translate(a+(center?(int)((w-font.width(fit)*scale)/2):0),b,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,fit,0,0,color,false);
        g.pose().popPose();
    }

    void mid(String s,int a,int b,int w,int color) { label(s,a,b,w,color,true); }

    void panel(int a,int b,int w,int h,int edge,int top,int bottom) {
        g.fillGradient(a+1,b+1,a+w-1,b+h-1,top,bottom);
        g.renderOutline(a,b,w,h,edge);
        g.fill(a+2,b+1,a+w-2,b+2,0x22ffffff);
    }

    void diamond(int a,int b,int radius,int color) {
        for (int i=-radius;i<=radius;i++) {
            int half=radius-Math.abs(i);
            g.fill(a-half,b+i,a+half+1,b+i+1,color);
        }
    }

    void glow(int a,int b,int radius,int color) {
        for (int i=radius;i>0;i-=2) diamond(a,b,i,tint(color,150/radius));
    }

    void highlight(int a,int b,int w,int h,int color) {
        g.renderOutline(a-1,b-1,w+2,h+2,tint(color,80));
        g.renderOutline(a,b,w,h,tint(color,pulse));
        g.fill(a+1,b+1,a+w-1,b+h-1,tint(color,35));
    }

    void frame(int w,int h,List<Slot> slots,String... icons) {
        panel(0,0,w,h,BRASS,0xff111824,0xff1a293e);
        g.renderOutline(2,2,w-4,h-4,0xff6b5945);
        for (int a:new int[]{4,w-5}) for (int b:new int[]{4,h-5}) {
            diamond(a,b,3,BRASS);
            diamond(a,b,1,GOLD);
        }
        Slot first=slots.get(icons.length);
        panel(first.x-4,first.y-4,168,80,RIM,0xff080e17,NIGHT);
        g.fill(first.x,first.y+55,first.x+160,first.y+56,0xff796245);
        for (int i=0;i<slots.size();i++) {
            Slot slot=slots.get(i);
            int a=slot.x,b=slot.y;
            boolean input=i<icons.length;
            if (input) panel(a-3,b-3,22,22,BRASS,BLUE,NIGHT);
            g.fillGradient(a-1,b-1,a+17,b+17,0xff070d16,0xff506077);
            g.fillGradient(a,b,a+16,b+16,0xff0c121d,0xff1c2a3a);
            if (input && !slot.hasItem()) mid(icons[i],a,b+4,16,0x998cbac5);
            if (over(a-1,b-1,18,18)) highlight(a-1,b-1,18,18,TEAL);
        }
    }

    void paper(int a,int b,int w,int h,boolean bound) {
        panel(a,b,w,h,0xff865734,0xfff6dfab,0xffc99e62);
        g.renderOutline(a+2,b+2,w-4,h-4,0x886e4326);
        for (int j=0;j<h-8;j+=4) {
            int start=a+4+(j*17%(w-24));
            g.fill(start,b+4+j,start+15,b+5+j,0x10734320);
        }
        if (bound) {
            g.fill(a+2,b+1,a+6,b+h-1,0xff925e36);
            for (int j=9;j<h-3;j+=15) panel(a-1,b+j,8,4,INK,GOLD,BRASS);
        } else for (int v:new int[]{b-1,b+h-4}) {
            panel(a-2,v,w+4,5,INK,GOLD,0xff946036);
            for (int u:new int[]{a,a+w-3}) g.fill(u,v,u+3,v+5,0xff916237);
        }
    }

    void bar(int a,int b,int w,int h,double current,double gain) {
        panel(a,b,w,h,0xff546479,0xff070d18,NIGHT);
        int end=a+1+(int)((w-2)*Mth.clamp(current/100,0,1));
        int next=a+1+(int)((w-2)*Mth.clamp((current+gain)/100,0,1));
        if (next>end) g.fillGradient(end,b+1,next,b+h-1,tint(GOLD,pulse),0xffb47632);
        if (end>a+1) g.fillGradient(a+1,b+1,end,b+h-1,TEAL,0xff177e80);
    }

    void scroll(int a,int b,int h,int offset,int rows,int count) {
        if (count<=rows) return;
        int size=Math.max(7,h*rows/count),v=b+(h-size)*offset/(count-rows);
        g.fill(a,b,a+3,b+h,0xff443728);
        g.fillGradient(a,v,a+3,v+size,GOLD,BRASS);
    }

    boolean button(String title,int a,int b,int w,int h,boolean enabled) {
        boolean hover=over(a,b,w,h),hot=enabled && hover;
        panel(a,b,w,h,!enabled?0xff404855:hot?GOLD:BRASS,!enabled?0xff2b3240:hot?0xff675235:BLUE,NIGHT);
        if (hot) highlight(a,b,w,h,GOLD);
        mid(title,a+4,b+(h-8)/2,w-8,!enabled?0xff98a0aa:hot?0xffffebbf:GOLD);
        return hover;
    }

    boolean card(int a,int b,int w,String title,String status) {
        panel(a,b,w,64,RIM,BLUE,NIGHT);
        mid(title,a+3,b+7,w-6,GOLD);
        g.fill(a+5,b+20,a+w-5,b+21,0xff806948);
        diamond(a+w/2,b+20,2,BRASS);
        mid(status,a+3,b+28,w-6,TEAL);
        return button("?",a+w/2-8,b+42,16,16,true);
    }
}
