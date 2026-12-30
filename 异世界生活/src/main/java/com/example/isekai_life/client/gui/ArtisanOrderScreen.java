package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.npc.DeskPacket;
import net.minecraft.client.gui.GuiGraphics;
import static com.example.isekai_life.client.gui.GuildUiTheme.*;

public class ArtisanOrderScreen extends ReceptionistScreen {
    public ArtisanOrderScreen(DeskPacket data){super(data);}
    void orders(){
        button(left+w-114,top+8,50,"返回",()->send(0,""));
        button(left+w-61,top+8,54,"刷新",()->send(6,"artisan"));
        viewport(top+45);
        for(int i=0;i<pairedRows();i++){
            String key=cmd(i);
            String[] fields=row(i).split("   | · ",2);
            String verb=key.equals("artisan claim")?"领取":key.equals("artisan")?"刷新":"下单";
            entry(fields[0],fields.length>1?fields[1]:"",verb,key,row(i));
        }
        footer="下单即扣费 · 完成一次普通委托可提前领取";
    }
    void heading(GuiGraphics g){
        line(g,"发布职业委托  /  NPC 代工",left+10,top+13,w-130,GOLD);
        line(g,data.greeting(),left+10,top+31,w-20,TEAL);
        hint(left+8,top+28,w-16,15,data.greeting());
    }
}
