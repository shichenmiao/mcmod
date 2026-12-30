package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.npc.DeskPacket;
import net.minecraft.client.gui.GuiGraphics;

public class ArtisanOrderScreen extends ReceptionistScreen {
    public ArtisanOrderScreen(DeskPacket data){super(data);}
    protected void init(){
        w=Math.min(380,width-12);
        left=(width-w)/2;top=(height-214)/2;
        for (int i=0;i<data.rows().size();i++){
            String action=data.actions().get(i);
            button(left+10,top+45+i*20,w-20,data.rows().get(i),()->send(6,action));
        }
        button(left+10,top+188,66,"返回",()->send(0,""));
        button(left+w-76,top+188,66,"刷新",()->send(6,"artisan"));
    }
    protected void panel(GuiGraphics g){
        GuildUiTheme.frame(g,left,top,w,214);
        GuildUiTheme.card(g,left+6,top+6,w-12,35,GuildUiTheme.EDGE,0xff233e58,GuildUiTheme.INK);
        g.fill(left+12,top+167,left+w-12,top+168,GuildUiTheme.EDGE);
        g.drawString(font,"发布职业委托  /  NPC 代工",left+12,top+10,0xffdd98);
        g.drawString(font,font.plainSubstrByWidth(data.greeting(),w-24),left+12,top+27,0x8de8de);
        g.drawCenteredString(font,"点击下单即扣费 · 完成一次普通委托可提前领取",width/2,top+173,0xe7dec7);
    }
}
