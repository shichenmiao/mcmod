package com.example.isekai_life.client.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

public final class GuildUiTheme {
    public static final int GOLD=0xffedca89, TEAL=0xff82eadc, EDGE=0xff907349, INK=0xff091222;
    private GuildUiTheme(){}

    public static void card(GuiGraphics g,int x,int y,int w,int h,int edge,int light,int dark){
        g.fill(x,y,x+w,y+h,edge);
        g.fillGradient(x+1,y+1,x+w-1,y+h-1,light,dark);
    }

    public static void jewels(GuiGraphics g,int x,int y,int w,int h,int color){
        for(int i=0;i<4;i++){
            int a=x+((i&1)==0?2:w-3), b=y+(i<2?2:h-3);
            g.fill(a-2,b,a+3,b+1,color);
            g.fill(a,b-2,a+1,b+3,color);
            g.fill(a-1,b-1,a+2,b+2,color);
            g.fill(a,b,a+1,b+1,0xfffff4c8);
        }
    }

    public static void frame(GuiGraphics g,int x,int y,int w,int h){
        g.fill(x-2,y-2,x+w+2,y+h+3,0x99020409);
        card(g,x,y,w,h,EDGE,0xff152538,INK);
        card(g,x+2,y+2,w-4,h-4,0xff685a43,0xff192d49,0xff080e1b);
        g.fill(x+w/4,y+2,x+w*3/4,y+3,GOLD);
        jewels(g,x,y,w,h,GOLD);
    }

    public static void slot(GuiGraphics g,int x,int y,int w,int h,boolean hot){
        card(g,x,y,w,h,hot?TEAL:0xff53657b,hot?0xff24485a:0xff050c17,hot?0xff367675:0xff14263b);
        g.fill(x+1,y+1,x+w-1,y+2,0x70000000);
    }

    public static void meter(GuiGraphics g,int x,int y,int w,int value,boolean heart){
        int n=(w-4)*Math.max(0,Math.min(100,value))/100;
        card(g,x,y,w,8,EDGE,0xff030812,0xff1a2c42);
        if(n>0)g.fillGradient(x+2,y+2,x+2+n,y+6,heart?0xffffb7bd:TEAL,heart?0xffbb3858:0xff21736c);
    }

    public enum Style { NORMAL, SELECTED, PRIMARY }

    public static final class GoldButton extends Button {
        private Style style;
        public void setStyle(Style style){this.style=style;}
        public GoldButton(int x,int y,int w,String text,Style style,Runnable click){
            super(x,y,w,18,Component.literal(Minecraft.getInstance().font.plainSubstrByWidth(text,w-6)),
                    b->click.run(),DEFAULT_NARRATION);
            this.style=style;
            if(!text.equals(getMessage().getString()))setTooltip(Tooltip.create(Component.literal(text)));
        }
        /** 可变高度版本：文字以 Component 传入（保留翻译键），高度由调用方决定。 */
        public GoldButton(int x,int y,int w,int h,Component text,Style style,Runnable click){
            super(x,y,w,h,text,b->click.run(),DEFAULT_NARRATION);
            this.style=style;
            if(Minecraft.getInstance().font.width(text.getString())>w-6)setTooltip(Tooltip.create(text));
        }
        @Override public void renderWidget(GuiGraphics g,int mx,int my,float dt){
            int x=getX(),y=getY(),w=getWidth(),h=getHeight();
            boolean hot=active&&isHoveredOrFocused(), tab=style==Style.SELECTED, primary=style==Style.PRIMARY;
            int rim=!active?0xff364252:hot?TEAL:tab||primary?GOLD:EDGE;
            int light=!active?0xff202938:tab?0xff996733:hot?0xff37617a:primary?0xff265760:0xff233e5d;
            int dark=!active?0xff121923:tab?0xff523217:primary?0xff102d37:INK;
            card(g,x,y,w,h,rim,light,dark);
            g.fill(x+2,y+1,x+w-2,y+2,hot?0x80ffffff:0x24ffffff);
            if(tab)g.fill(x+3,y+h-2,x+w-3,y+h,GOLD);
            g.drawCenteredString(Minecraft.getInstance().font,getMessage(),x+w/2,y+(h-8)/2,
                    !active?0xff8994a2:hot?0xffffffff:primary||tab?0xffffe1a1:0xffeee3ce);
        }
    }

    public static final int GREEN=0xff89efba, BLUE=0xff89c8ed, MUTED=0xffabc1ce, PAPER=0xfff4e9d4;
    public static void line(GuiGraphics g,String text,int x,int y,int width,int color){
        if(width<=0)return;
        var font=Minecraft.getInstance().font;
        String shown=font.width(text)<=width?text:font.plainSubstrByWidth(text,Math.max(0,width-7))+"…";
        g.drawString(font,shown,x,y,color);
    }
    /** 1px 古金细分隔线：主体暗金，中段亮金。 */
    public static void divider(GuiGraphics g,int x,int y,int w){
        if(w<=0)return;
        g.fill(x,y,x+w,y+1,0x88c49b64);
        int a=x+w/3, b=x+w*2/3;
        if(b>a)g.fill(a,y,b,y+1,0xccf0cf8e);
    }
    /** 金色小标题 + 右侧细横线，用于手账分区。 */
    public static void sectionTitle(GuiGraphics g,int x,int y,int w,String title){
        if(w<=0)return;
        var font=Minecraft.getInstance().font;
        g.drawString(font,title,x,y,GOLD,false);
        int tx=x+font.width(title)+5;
        if(tx<x+w)divider(g,tx,y+4,x+w-tx);
    }
    public static void chip(GuiGraphics g,int x,int y,int width,String title,int color,boolean hot){
        int shade=color==GREEN?0xff205846:color==GOLD?0xff694625:color==MUTED?0xff304153:0xff224561;
        card(g,x,y,width,18,hot?0xfffaf1cf:color,hot?0xff407583:shade,INK);
        g.drawCenteredString(Minecraft.getInstance().font,title,x+width/2,y+5,hot?PAPER:color);
    }

    // Positions are in content pixels. Painting and picking use the same scroll offset.
    static final class Flow {
        interface Painter { void draw(GuiGraphics g,int x,int y,int width,boolean hot); }
        record Tile(int x,int y,int w,int h,String hint,Painter paint){}
        record Hit(int x,int y,int w,int h,Runnable click){}
        final java.util.List<Tile> tiles=new java.util.ArrayList<>();
        final java.util.List<Hit> hits=new java.util.ArrayList<>();
        final int x,y,w,h;
        int end,scroll;
        double target;
        long last;
        Flow(int x,int y,int width,int height){
            this.x=x+3;this.y=y+3;w=width-10;h=Math.max(1,height-6);
        }
        int add(int height,String hint,Painter paint){
            int a=end;
            tiles.add(new Tile(0,a,w,height,hint,paint));
            end+=height+3;
            return a;
        }
        void action(int dx,int dy,int width,String label,int tint,Runnable job){
            hits.add(new Hit(dx,dy,width,18,job));
            tiles.add(new Tile(dx,dy,width,18,"",(g,a,b,d,hot)->chip(g,a,b,d,label,tint,hot)));
        }
        int limit(){return Math.max(0,end-3-h);}
        void restore(int value){scroll=Math.max(0,Math.min(limit(),value));target=scroll;}
        boolean inside(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
        boolean wheel(double a,double b,double delta){
            if(a<x-3||a>=x+w+7||b<y-3||b>=y+h+3||limit()==0)return false;
            target=Math.max(0,Math.min(limit(),target-delta*28));
            return true;
        }
        boolean click(double a,double b){
            if(!inside(a,b))return false;
            a-=x;b+=scroll-y;
            for(var r:hits)if(a>=r.x&&a<r.x+r.w&&b>=r.y&&b<r.y+r.h){
                Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK,1.0f));
                r.click.run();
                return true;
            }
            return false;
        }
        String draw(GuiGraphics g,int mx,int my){
            long now=net.minecraft.Util.getMillis();
            double k=1-Math.exp(-(now-last)/55.0);
            last=now;
            if(scroll!=Math.round(target)){
                int step=(int)Math.round((target-scroll)*k);
                scroll+=step==0?Integer.signum((int)Math.round(target)-scroll):step;
            }
            slot(g,x-3,y-3,w+10,h+6,false);
            String tip="";
            g.enableScissor(x,y,x+w,y+h);
            try{
                for(var t:tiles){
                    int a=x+t.x,b=y+t.y-scroll;
                    if(b>=y+h||b+t.h<=y)continue;
                    boolean over=inside(mx,my)&&mx>=a&&mx<a+t.w&&my>=b&&my<b+t.h;
                    t.paint.draw(g,a,b,t.w,over);
                    if(over&&!t.hint.isBlank())tip=t.hint;
                }
            }finally{g.disableScissor();}
            if(limit()>0){
                int a=x+w+2,len=Math.min(h,Math.max(9,h*h/(end-3))),b=y+(h-len)*scroll/limit();
                g.fill(a,y,a+3,y+h,0xff423b32);
                g.fillGradient(a,b,a+3,b+len,GOLD,EDGE);
                g.fill(a,b,a+3,b+1,PAPER);
            }
            return tip;
        }
    }
}
