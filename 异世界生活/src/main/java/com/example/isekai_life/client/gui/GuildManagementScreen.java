package com.example.isekai_life.client.gui;
import com.example.isekai_life.guild.npc.DeskPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

public class GuildManagementScreen extends ReceptionistScreen {
    String filter="";
    int start;
    record Entry(ItemStack item,int count){}
    List<Entry> items=new ArrayList<>();
    List<Integer> recipes=new ArrayList<>();
    GuildManagementScreen(DeskPacket packet){super(packet);}
    void search(String value){
        filter=value;
        start=0;
        items.clear();recipes.clear();
        for(int i=0;i<data.rows().size();i++){
            String label=data.rows().get(i),cmd=data.actions().get(i);
            if(cmd.startsWith("craft ")){
                if((label+cmd).contains(filter))recipes.add(i);
            }else if(label.matches("[^ ]+ [0-9]+")){
                String[] a=label.split(" ");
                var item=ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(a[0]));
                if(item==null)continue;
                var stack=new ItemStack(item);
                if((label+stack.getHoverName().getString()).contains(filter))items.add(new Entry(stack,Integer.parseInt(a[1])));
            }
        }
    }
    protected void init(){
        super.init();
        if(data.page()!=3)return;
        clearWidgets();
        top=(height-210)/2;
        button(left+8,top+7,50,"‹ 管理",()->send(0,""));
        var box=addRenderableWidget(new EditBox(font,left+66,top+8,w-80,16,Component.literal("检索")));
        box.setHint(Component.literal("搜索物品或配方"));
        box.setValue(filter);
        box.setResponder(this::search);
        search(filter);
        button(left+8,top+184,50,"上一页",()->start=Math.max(0,start-1));
        button(left+w-58,top+184,50,"下一页",()->{if((start+1)*54<items.size()||(start+1)*6<recipes.size())start++;});
    }
    public boolean mouseClicked(double x,double y,int b){
        if(data.page()==3&&x>=left+183&&x<left+w-6&&y>=top+48&&y<top+174){
            int i=start*6+(int)((y-top-48)/21);
            if(i<recipes.size())send(3,data.actions().get(recipes.get(i)));
            return true;
        }
        return super.mouseClicked(x,y,b);
    }
    protected void panel(GuiGraphics g){
        if(data.page()!=3){super.panel(g);return;}
        GuildUiTheme.frame(g,left,top,w,210);
        GuildUiTheme.slot(g,left+63,top+6,w-74,20,false);
        g.fill(left+176,top+31,left+177,top+175,GuildUiTheme.EDGE);
        g.drawString(font,"全库 · "+items.size()+" 种",left+9,top+33,0xffd383);
        g.drawString(font,"快捷合成 · "+recipes.size(),left+183,top+33,0xffd383);
        for(int i=0;i<54;i++){
            int x=left+9+i%9*18,y=top+48+i/9*21;
            GuildUiTheme.slot(g,x-1,y-1,18,20,mouseX>=x&&mouseX<x+17&&mouseY>=y&&mouseY<y+20);
            if(start*54+i>=items.size())continue;
            var entry=items.get(start*54+i);
            g.renderItem(entry.item,x,y);
            g.renderItemDecorations(font,entry.item,x,y+3,""+entry.count);
        }
        for(int i=0;i<6&&start*6+i<recipes.size();i++){
            int y=top+48+i*21;
            boolean hot=mouseX>=left+183&&mouseX<left+w-6&&mouseY>=y&&mouseY<y+21;
            GuildUiTheme.card(g,left+183,y,w-189,19,hot?GuildUiTheme.TEAL:GuildUiTheme.EDGE,
                    hot?0xff346264:0xff203754,GuildUiTheme.INK);
            g.drawString(font,font.plainSubstrByWidth("＋ "+data.rows().get(recipes.get(start*6+i)),w-196),left+186,y+5,0xffffff);
        }
        g.drawCenteredString(font,"第 "+(start+1)+" 页",width/2,top+189,0xffffff);
    }
}
