package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.GuildLabels;
import com.example.isekai_life.guild.companion.CompanionMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.Items;
import static com.example.isekai_life.client.gui.GuildUiTheme.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public class CompanionScreen extends AbstractContainerScreen<CompanionMenu> {
    private static final String[] MARKS={"主","副","靴","腿","胸","头","饰Ⅰ","饰Ⅱ","饰Ⅲ"};
    private static final String[] HINTS={"主手槽","副手槽","足部槽","腿部槽","胸甲槽","头盔槽",
        "饰品槽 Ⅰ","饰品槽 Ⅱ","饰品槽 Ⅲ"};
    private static final int RED=0xffff8086, PINK=0xffffaabc;
    private GoldButton order,care;

    public CompanionScreen(CompanionMenu menu,Inventory inventory,Component name){
        super(menu,inventory,name);
        imageWidth=264;
        imageHeight=220;
    }
    @SubscribeEvent public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e){
        e.enqueueWork(()->net.minecraft.client.gui.screens.MenuScreens.register(CompanionMenu.TYPE.get(),CompanionScreen::new));
    }
    @Override protected void init(){
        super.init();
        order=addRenderableWidget(new GoldButton(leftPos+136,topPos+98,59,"切换驻守",Style.NORMAL,()->send(0)));
        care=addRenderableWidget(new GoldButton(leftPos+197,topPos+98,59,"喂食牛排",Style.NORMAL,()->send(1)));
        updateButtons();
    }
    private void send(int action){
        if(minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,action);
    }
    private void updateButtons(){
        boolean down=menu.stat(6)==1;
        order.setMessage(Component.literal(menu.stat(5)==0?"切换驻守":"切换同行"));
        care.setMessage(Component.literal(down?"紧急救援":"喂食牛排"));
        care.setStyle(down?Style.PRIMARY:Style.NORMAL);
        care.active=down||menu.slots.subList(9,45).stream().anyMatch(s->s.getItem().is(Items.COOKED_BEEF));
    }
    private void header(GuiGraphics g,int x,int y){
        int state=menu.stat(6)==1?3:menu.stat(7)==1?4:menu.stat(5);
        String status=switch(state){
            case 1 -> "原地驻守";
            case 2 -> "居家劳作";
            case 3 -> "倒地待援";
            case 4 -> "休养中";
            default -> "同行中";
        };
        int tint=switch(state){case 0 -> GREEN; case 2 -> BLUE; case 3 -> RED; default -> GOLD;};
        line(g,title.getString(),x+10,y+10,72,GOLD);
        chip(g,x+85,y+5,47,font.plainSubstrByWidth(GuildLabels.label(menu.role),41),BLUE,false);
        chip(g,x+135,y+5,48,status,tint,false);
        if(!menu.trait.isBlank())chip(g,x+187,y+5,69,font.plainSubstrByWidth("特性 · "+menu.trait,63),TEAL,false);
    }
    private void preview(GuiGraphics g,int x,int y,int mx,int my){
        card(g,x,y,62,84,EDGE,INK,INK);
        card(g,x+2,y+2,58,80,0xff436680,0xff14243d,0xff346275);
        g.fillGradient(x+6,y+73,x+56,y+80,0xff19283a,INK);
        g.fill(x+11,y+73,x+51,y+74,TEAL);
        if(menu.companion!=null&&!menu.companion.isRemoved()){
            g.enableScissor(x+3,y+3,x+59,y+81);
            try{
                InventoryScreen.renderEntityInInventoryFollowsMouse(g,x+31,y+74,31,x+31-mx,y+34-my,menu.companion);
            }finally{g.disableScissor();}
        }else{
            g.drawCenteredString(font,"暂无预览",x+31,y+37,MUTED);
        }
        jewels(g,x,y,62,84,GOLD);
    }
    private void profile(GuiGraphics g,int x,int y){
        int hp=menu.stat(1),max=menu.stat(2),bond=menu.stat(0);
        boolean down=menu.stat(6)==1;
        boolean danger=down||hp*4<=max;
        card(g,x,y,120,24,danger?RED:0xff38766c,0xff193749,INK);
        line(g,down?"濒死倒地 · 请及时救援":"生命  "+hp+" / "+max,x+5,y+3,110,danger?RED:GREEN);
        int percent=Math.min(100,Math.max(0,hp*100/Math.max(1,max)));
        meter(g,x+4,y+14,112,percent,false);
        if(danger)g.fillGradient(x+6,y+16,x+6+108*percent/100,y+20,RED,0xffa11c38);
        card(g,x,y+26,120,24,0xff804960,0xff352940,INK);
        line(g,"♥ 好感  "+bond+" / 100",x+5,y+29,110,PINK);
        meter(g,x+4,y+40,112,bond,true);
        card(g,x,y+52,59,17,EDGE,0xff3a3440,INK);
        card(g,x+61,y+52,59,17,0xff456985,0xff1c3953,INK);
        line(g,"攻击力 "+menu.stat(3),x+4,y+56,52,GOLD);
        line(g,"护甲值 "+menu.stat(4),x+65,y+56,52,BLUE);
    }
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        int x=leftPos,y=topPos;
        frame(g,x,y,imageWidth,imageHeight);
        header(g,x,y);
        card(g,x+6,y+26,128,90,0xff425773,0xff101e32,INK);
        preview(g,x+29,y+29,mx,my);
        profile(g,x+136,y+27);
        g.fill(x+10,y+122,x+254,y+123,EDGE);
        card(g,x+46,y+127,170,84,EDGE,INK,0xff182c42);
        g.fill(x+50,y+186,x+212,y+187,EDGE);
        g.drawCenteredString(font,"背包",x+26,y+151,MUTED);
        g.drawCenteredString(font,"快捷栏",x+26,y+194,GOLD);
        for(var s:menu.slots){
            int a=x+s.x-1,b=y+s.y-1;
            boolean hot=mx>=a&&mx<a+18&&my>=b&&my<b+18;
            slot(g,a,b,18,18,hot);
            if(s.index<9&&!s.hasItem())
                g.drawCenteredString(font,MARKS[s.index],a+9,b+5,hot?TEAL:0xb2b7c9db);
        }
    }
    @Override protected void renderLabels(GuiGraphics g,int mx,int my){
        // The nameplate and inventory captions are drawn with their panels.
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial){
        renderBackground(g);
        updateButtons();
        super.render(g,x,y,partial);
        renderTooltip(g,x,y);
        String tip=null;
        if(hoveredSlot!=null&&hoveredSlot.index<9&&!hoveredSlot.hasItem()){
            int i=hoveredSlot.index;
            tip=HINTS[i];
            if(i==0&&"lancer".equals(menu.role))tip+=" · 枪兵仅限长枪/三叉戟";
            if(i>=6)tip+=" · 支持护符与饰品";
        }else if(isHovering(136,53,120,24,x,y)){
            tip="好感 0 离队 · 100 可安排居家留守";
        }else if(!care.active&&care.isHovered()){
            tip="背包中需要熟牛排（恢复 8 生命并提高好感）";
        }else if(order.isHovered()&&menu.stat(5)==2){
            tip="结束居家劳作，切换为同行";
        }
        if(tip!=null)g.renderTooltip(font,Component.literal(tip),x,y);
    }
}
