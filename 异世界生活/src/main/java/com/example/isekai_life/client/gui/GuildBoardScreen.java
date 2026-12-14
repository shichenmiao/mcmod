package com.example.isekai_life.client.gui;
import com.example.isekai_life.guild.npc.DeskPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

public class GuildBoardScreen extends ReceptionistScreen {
    int target,rate=100;
    int pendingRow=-1;
    boolean expanded;
    String taken="",expected,previousLabel;
    GuildBoardScreen(DeskPacket packet){super(packet);}
    protected void init(){
        if(pendingRow>=0){
            var before=expected;
            if(before!=null&&!data.actions().contains(before))taken=previousLabel;
            pendingRow=-1;
        }
        w=Math.min(420,width-16);
        left=(width-w)/2;
        top=(height-208)/2;
        button(left+12,top+12,w/2-14,"每日委托",()->send(0,""));
        button(width/2+1,top+12,w/2-14,"发布悬赏",()->send(1,""));
        if(data.page()==0){
            for(int i=0;i<data.rows().size();i++){
                int j=i;
                button(left+12+(i%2)*(w/2-6),top+40+(i/2)*34,w/2-18,data.rows().get(i),()->{
                    pendingRow=j; expected=data.actions().get(j);previousLabel=data.rows().get(j);
                    send(0,data.actions().get(j));
                });
            }
        }else{
            var choices=data.actions().stream().map(s->s.split(" ")[1]).distinct().toList();
            target=Math.min(target,choices.size()-1);
            String id=choices.get(target);
            button(left+20,top+42,w-40,"目标   "+com.example.isekai_life.guild.GuildLabels.label(id)+"  ▼",()->{expanded=!expanded;rebuildWidgets();});
            if(expanded){
                for(int i=0;i<choices.size();i++){
                    int n=i;
                    button(left+20,top+62+i*19,w-40,com.example.isekai_life.guild.GuildLabels.label(choices.get(i)),()->{target=n;expanded=false;rebuildWidgets();});
                }
            }else{
                addRenderableWidget(new AbstractSliderButton(left+20,top+83,w-40,20,Component.literal("赏金 "+rate+"%"),(rate-100)/150d){
                    protected void updateMessage(){setMessage(Component.literal("赏金 "+rate+"% · 托管 "+rate*(id.contains(":")?10:2)+" 铜"));}
                    protected void applyValue(){rate=100+(int)Math.round(value*150);}
                });
                button(left+20,top+123,w-40,"托管并发布",()->send(1,"post "+id+" "+rate));
            }
        }
    }
    protected void panel(GuiGraphics g){
        g.fill(left,top,left+w,top+208,0xff462d23);
        g.fill(left+5,top+5,left+w-5,top+203,0xff996639);
        for(int i=0;i<100;i++){
            int x=left+6+i*73%(w-15),y=top+6+i*37%190;
            g.fill(x,y,x+3,y+2,0x55462016);
        }
        if(data.page()==0){
            for(int i=0;i<data.rows().size();i++){
                int x=left+10+(i%2)*(w/2-6),y=top+36+(i/2)*34;
                g.fill(x,y,x+w/2-14,y+26,0xffffe6ac);
                g.fill(x+4,y-1,x+8,y+3,0xffb2382d);
            }
            g.drawString(font,taken.isEmpty()?"摘取后请到前台盖章":"§c【已揭榜】 §f"+taken,left+12,top+183,0xffefdc);
        }
    }
}
