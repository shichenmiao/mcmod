package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.npc.DeskPacket;
import com.example.isekai_life.guild.GuildLabels;
import com.example.isekai_life.guild.dispatch.DispatchService;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

public class GuildBoardScreen extends ReceptionistScreen {
    private GuildRenderers.ScrollCardList list;
    private int rate=100,slot=-1,right,span,crewStart;
    private boolean insured,picking;
    private final Set<String> crew=new LinkedHashSet<>();
    private final List<String> candidates;
    private Button submit;
    GuildBoardScreen(DeskPacket packet){
        super(packet);
        candidates=packet.greeting().isEmpty()?List.of():Arrays.asList(packet.greeting().split(","));
    }
    private boolean posting(){return data.page()!=0;}
    private String[] offer(int i){return data.rows().get(i).split("[|]");}
    private ItemStack gear(){return slot<0||minecraft.player==null?ItemStack.EMPTY:minecraft.player.getInventory().getItem(slot);}
    private int price(){return Integer.parseInt(offer(list.selected)[3])*rate/100+(insured?data.outfit():0);}
    private void confirm(){
        if(!posting()){send(0,data.actions().get(list.selected));return;}
        send(data.page(),"publish "+data.actions().get(list.selected)+" "+rate+" "+slot+" "+(insured?1:0)+" "+(crew.isEmpty()?"-":String.join(",",crew)));
        submit.active=false;
    }
    protected void init(){
        w=Math.min(452,width-12);
        left=(width-w)/2;
        top=(height-228)/2;
        if(data.entity()==-1){
            button(left+7,top+6,w/2-8,"每日委托",()->send(0,""));
            button(width/2+1,top+6,w/2-8,"发布悬赏",()->send(1,""));
        }else button(left+7,top+6,100,"‹ 名册外派",()->send(4,""));
        int split=Math.min(w*42/100,w-183);
        right=left+split+4;span=w-split-11;
        int old=list==null?0:list.selected;
        int scroll=list==null?0:list.scroll;
        list=new GuildRenderers.ScrollCardList(left+7,top+31,split-7,190,36);
        list.selected=old;
        list.scroll=scroll;
        if(data.rows().isEmpty())return;
        if(posting()){
            if(picking){
                button(right,top+127,span, "不交付装备",()->{slot=-1;picking=false;rebuildWidgets();});
                button(right,top+150,span,"返回",()->{picking=false;rebuildWidgets();});
                return;
            }
            addRenderableWidget(new AbstractSliderButton(right,top+53,span,17,Component.literal("赏金 "+rate+"%"),(rate-100)/150d){
                protected void updateMessage(){setMessage(Component.literal("赏金 "+rate+"%"));}
                protected void applyValue(){rate=100+(int)Math.round(value*150);}
            });
            for(int i=0;i<3&&crewStart+i<candidates.size();i++){
                String id=candidates.get(crewStart+i);
                int n=span/3;
                button(right+i*n,top+86,n-1,(crew.contains(id)?"§a☑":"☐")+GuildLabels.label(id),()->{
                    if(!crew.remove(id)&&crew.size()<3)crew.add(id);
                    rebuildWidgets();
                });
            }
            button(right+21,top+108,span-21,slot<0?"选择装备或补给":"更换整组补给",()->{picking=true;rebuildWidgets();});
            button(right,top+129,span,(insured?"§a☑ ":"☐ ")+"回收保险 "+data.outfit()+" 铜",()->{insured=!insured;rebuildWidgets();});
        }
        submit=addRenderableWidget(Button.builder(Component.empty(),b->confirm()).bounds(right,top+200,span,19).build());
    }
    public boolean mouseScrolled(double x,double y,double delta){
        if(list.wheel(x,y,delta,data.rows().size()))return true;
        if(posting()&&x>=right&&y>=top+72&&y<top+106){
            crewStart=Math.max(0,Math.min(candidates.size()-3,crewStart-(int)Math.signum(delta)));
            rebuildWidgets();return true;
        }
        return super.mouseScrolled(x,y,delta);
    }
    public boolean mouseClicked(double x,double y,int b){
        if(b==0&&list.click(x,y,data.rows().size()))return true;
        if(picking&&b==0&&x>=right&&x<right+162&&y>=top+50&&y<top+122&&minecraft.player!=null){
            int i=(int)((x-right)/18)+9*(int)((y-top-50)/18);
            if(DispatchService.estimate(100,0,minecraft.player.getInventory().getItem(i))>40){
                slot=i;picking=false;rebuildWidgets();
            }
            return true;
        }
        return super.mouseClicked(x,y,b);
    }
    protected void panel(GuiGraphics g){
        g.fill(left,top,left+w,top+228,0xffbc945e);
        g.fill(left+1,top+1,left+w-1,top+227,0xff152233);
        if(data.rows().isEmpty()){
            g.drawCenteredString(font,"暂无可用委托",width/2,top+100,0xffdb94);return;
        }
        list.draw(g,data.rows().size(),(i,y)->{
            int x=left+12;
            if(!posting()){
                g.drawString(font,font.plainSubstrByWidth(data.rows().get(i),right-x-10),x,y+6,0xffdd93);
                g.drawString(font,"委托 #"+(i+1),x,y+19,0x96cabb);return;
            }
            var a=offer(i);
            var icon=ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(a[1]));
            if(icon==null||icon==Items.AIR){
                var entity=ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(a[1]));
                icon=entity==null?null:SpawnEggItem.byId(entity);
                if(icon==null)icon=Items.IRON_SWORD;
            }
            g.renderItem(new ItemStack(icon),x,y+8);
            GuildRenderers.RankBadge.draw(g,right-23,y+8,a[2]);
            g.drawString(font,font.plainSubstrByWidth(GuildLabels.label(data.actions().get(i)),right-x-43),x+19,y+5,0xffdb91);
            g.drawString(font,a[0]+" · "+a[4]+"秒",x+19,y+19,0x9cddce);
        });
        if(!posting()){
            g.drawString(font,"委托详情",right,top+38,0xffda80);
            g.drawWordWrap(font,Component.literal(data.rows().get(list.selected)),right,top+61,span,0xffffff);
            g.drawString(font,"摘取后请到前台盖章",right,top+172,0xbbdacb);
            submit.setMessage(Component.literal("确认摘取"));return;
        }
        if(picking){
            g.drawString(font,"选择整组 · 装备、食物或药水",right,top+33,0xffdd99);
            if(minecraft.player!=null)for(int i=0;i<36;i++){
                int x=right+i%9*18,y=top+50+i/9*18;
                var s=minecraft.player.getInventory().getItem(i);
                g.fill(x,y,x+17,y+17,DispatchService.estimate(100,0,s)>40?0xff467368:0xff2a394b);
                g.renderItem(s,x,y);g.renderItemDecorations(font,s,x,y);
            }
            return;
        }
        int base=Integer.parseInt(offer(list.selected)[3]);
        g.drawString(font,"保底 "+base+" · 推荐 "+base*3/2+" 铜",right,top+36,0xffdc90);
        g.drawString(font,candidates.isEmpty()?"雇佣小队 · 暂无可派同伴":"随队同伴 "+crew.size()+"/3"+(candidates.size()>3?" · 滚轮切换":""),right,top+74,0xbbe3dd);
        g.fill(right,top+108,right+18,top+126,0xff495870);
        if(slot>=0)g.renderItem(gear(),right+1,top+109);
        g.drawString(font,"医疗 10% · 抚恤 20%",right,top+151,0xffdbac);
        g.drawString(font,insured?"已保 · 全灭返还装备":"未保 · 全灭将损失装备",right,top+163,insured?0x95eac9:0xff9788);
        int chance=DispatchService.estimate(rate,crew.size(),gear());
        GuildRenderers.SegmentedBar.draw(g,right,top+190,span,chance);
        g.drawString(font,"预估成功率 "+chance+"%",right,top+177,0xffffff);
        submit.setMessage(Component.literal("发布并扣款 "+price()+" 铜"));
    }
}
