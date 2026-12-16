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
import com.example.isekai_life.guild.dispatch.BountyRules;

public class GuildBoardScreen extends ReceptionistScreen {
    private GuildRenderers.ScrollCardList list;
    private int rate=100,slot=-1,right,span,crewStart;
    private boolean insured,picking;
    private final Set<String> crew=new LinkedHashSet<>();
    private final List<String> candidates;
    private Button submit;
    private boolean custom,hunt;
    private int amount=1,reward=100;
    private String query="";
    private EditBox search,bid;
    private record Target(ResourceLocation id,String name,Item icon) {}
    private final List<Target> catalog=new ArrayList<>();
    private List<Target> results=List.of();

    private int count() { return custom?results.size():data.rows().size(); }
    private ResourceLocation selectedId() { return results.get(list.selected).id(); }
    private int minimum() { return BountyRules.minimum(selectedId(),hunt,amount); }
    private int rate() { return custom?BountyRules.rate(reward,minimum()):rate; }

    private void filter(String s) {
        query=s;
        String key=s.trim().toLowerCase(Locale.ROOT);
        results=catalog.stream().filter(v->v.id.toString().contains(key)||v.name.toLowerCase(Locale.ROOT).contains(key)).toList();
        list.scroll=list.selected=0;
        changeAmount(0);
    }
    private void changeAmount(int delta) {
        if (results.isEmpty()) return;
        amount=Math.max(1,Math.min(BountyRules.limit(selectedId(),hunt),amount+delta));
        reward=minimum();
        if (bid!=null) bid.setValue(""+reward);
    }
    private void mode(boolean enabled,boolean monsters,String q) {
        custom=enabled;
        hunt=monsters;
        query=q;
        amount=1;
        list=null;
        picking=false;
        catalog.clear();
        if (custom) {
            for (var key:(hunt?ForgeRegistries.ENTITY_TYPES.getKeys():ForgeRegistries.ITEMS.getKeys())) {
                if (!BountyRules.allowed(key,hunt)) continue;
                if (hunt) {
                    var type=ForgeRegistries.ENTITY_TYPES.getValue(key);
                    var egg=SpawnEggItem.byId(type);
                    catalog.add(new Target(key,type.getDescription().getString(),egg==null?Items.IRON_SWORD:egg));
                } else {
                    var item=ForgeRegistries.ITEMS.getValue(key);
                    catalog.add(new Target(key,item.getDescription().getString(),item));
                }
            }
            catalog.sort(Comparator.comparing(v->v.id.toString()));
            list=new GuildRenderers.ScrollCardList(0,0,0,0,1);
            bid=null;
            filter(q);
        }
        rebuildWidgets();
    }
    private void controls(int split) {
        int x=left+7,n=split-7;
        button(x,top+28,n/2,custom?"预设悬赏":"§6预设悬赏",()->mode(false,false,""));
        button(x+n/2,top+28,n-n/2,custom?"§6自定义悬赏":"自定义悬赏",()->mode(true,false,""));
        if (!custom) return;
        button(x,top+48,n/2,hunt?"讨伐 ⇄":"采集 ⇄",()->mode(true,!hunt,""));
        button(x+n/2,top+48,n-n/2,"使用主手",()->{
            var hand=minecraft.player.getMainHandItem();
            var id=ForgeRegistries.ITEMS.getKey(hand.getItem());
            if (BountyRules.allowed(id,false)) {
                mode(true,false,id.toString());
                for (int i=0;i<results.size();i++) if (results.get(i).id().equals(id)) {
                    list.selected=i;
                    changeAmount(0);
                    break;
                }
            }
        });
        search=addRenderableWidget(new EditBox(font,x+2,top+69,n-4,15,Component.literal("搜索")));
        search.setMaxLength(160);
        search.setHint(Component.literal("名称 / 注册 ID"));
        search.setValue(query);
        search.setResponder(this::filter);
        if (picking) return;
        for (int i=0;i<4;i++) {
            int d=new int[]{-10,-1,1,10}[i];
            button(right+(i<2?i*33:span-66+(i-2)*33),top+29,32,(d>0?"+":"")+d,()->changeAmount(d));
        }
        bid=addRenderableWidget(new EditBox(font,right+span-76,top+52,74,15,Component.literal("赏金")));
        bid.setMaxLength(7);
        bid.setFilter(s->s.matches("[0-9]*"));
        bid.setValue(""+reward);
        bid.setResponder(s->reward=s.isEmpty()?0:Integer.parseInt(s));
    }
    GuildBoardScreen(DeskPacket packet){
        super(packet);
        candidates=packet.greeting().isEmpty()?List.of():Arrays.asList(packet.greeting().split(","));
    }
    private boolean posting(){return data.page()!=0;}
    private String[] offer(int i){return data.rows().get(i).split("[|]");}
    private ItemStack gear(){return slot<0||minecraft.player==null?ItemStack.EMPTY:minecraft.player.getInventory().getItem(slot);}
    private int price(){return (custom?reward:Integer.parseInt(offer(list.selected)[3])*rate/100)+(insured?data.outfit():0);}
    private void confirm(){
        if (count()==0 || (custom && (reward<minimum() || reward>1_000_000))) return;
        if(!posting()){send(0,data.actions().get(list.selected));return;}
        String prefix=custom?"publish_custom "+(hunt?"hunt ":"gather ")+selectedId()+" "+amount+" "+reward
                :"publish "+data.actions().get(list.selected)+" "+rate;
        send(data.page(),prefix+" "+slot+" "+(insured?1:0)+" "+(crew.isEmpty()?"-":String.join(",",crew)));
        submit.active=false;
    }
    protected void init(){
        w=Math.min(452,width-12);
        left=(width-w)/2;
        top=(height-228)/2;
        if(data.entity()==-1){
            button(left+7,top+6,w/3-6,"每日委托",()->send(0,""));
            button(left+5+w/3,top+6,w/3-6,"发布悬赏",()->send(1,""));
            button(left+3+2*w/3,top+6,w/3-10,"职业代工",()->send(6,"artisan"));
        }else button(left+7,top+6,100,"‹ 名册外派",()->send(4,""));
        int split=Math.min(w*42/100,w-183);
        right=left+split+4;span=w-split-11;
        int old=list==null?0:list.selected;
        int scroll=list==null?0:list.scroll;
        int offset=custom?88:posting()?49:31;
        list=new GuildRenderers.ScrollCardList(left+7,top+offset,split-7,221-offset,36);
        list.selected=old;
        list.scroll=scroll;
        if(posting()) controls(split);
        if(!custom && data.rows().isEmpty())return;
        if(posting()){
            if(picking){
                button(right,top+127,span, "不交付装备",()->{slot=-1;picking=false;rebuildWidgets();});
                button(right,top+150,span,"返回",()->{picking=false;rebuildWidgets();});
                return;
            }
            if(!custom) addRenderableWidget(new AbstractSliderButton(right,top+53,span,17,Component.literal("赏金 "+rate+"%"),(rate-100)/150d){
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
        if(list.wheel(x,y,delta,count()))return true;
        if(posting()&&x>=right&&y>=top+72&&y<top+106){
            crewStart=Math.max(0,Math.min(candidates.size()-3,crewStart-(int)Math.signum(delta)));
            rebuildWidgets();return true;
        }
        return super.mouseScrolled(x,y,delta);
    }
    public boolean mouseClicked(double x,double y,int b){
        if(b==0&&list.click(x,y,count())) { if(custom) changeAmount(0); return true; }
        if(picking&&b==0&&x>=right&&x<right+162&&y>=top+50&&y<top+122&&minecraft.player!=null){
            int i=(int)((x-right)/18)+9*(int)((y-top-50)/18);
            if(DispatchService.estimate(100,0,minecraft.player.getInventory().getItem(i))>40){
                slot=i;picking=false;rebuildWidgets();
            }
            return true;
        }
        return super.mouseClicked(x,y,b);
    }
    @Override public void render(GuiGraphics g,int x,int y,float dt) {
        super.render(g,x,y,dt);
        if (custom && list.contains(x,y)) {
            int i=(y-list.y+list.scroll)/list.row;
            if (i>=0 && i<results.size()) {
                var entry=results.get(i);
                g.renderComponentTooltip(font,List.of(Component.literal(entry.name()),Component.literal(entry.id().toString())),x,y);
            }
        }
    }

    protected void panel(GuiGraphics g){
        g.fill(left,top,left+w,top+228,0xffbc945e);
        g.fill(left+1,top+1,left+w-1,top+227,0xff152233);
        if(count()==0){
            if(submit!=null)submit.active=false;
            g.drawCenteredString(font,custom?"未找到匹配目标":"暂无可用委托",custom?left+(right-left)/2:width/2,top+100,0xffdb94);
            if (custom && submit!=null) submit.setMessage(Component.literal("请先选择目标"));
            return;
        }
        list.draw(g,count(),(i,y)->{
            int x=left+12;
            if(!posting()){
                g.drawString(font,font.plainSubstrByWidth(data.rows().get(i),right-x-10),x,y+6,0xffdd93);
                g.drawString(font,"委托 #"+(i+1),x,y+19,0x96cabb);return;
            }
            if (custom) {
                var entry=results.get(i);
                g.renderItem(new ItemStack(entry.icon()),x,y+7);
                g.drawString(font,font.plainSubstrByWidth(entry.name(),right-x-24),x+19,y+5,0xffdb91);
                g.drawString(font,font.plainSubstrByWidth(entry.id().toString(),right-x-24),x+19,y+19,0x9cddce);
                return;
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
        int base=custom?minimum():Integer.parseInt(offer(list.selected)[3]);
        if (custom) {
            g.drawCenteredString(font,"×"+amount,right+span/2,top+34,0xffdd91);
            g.drawString(font,"保底 "+base+" 铜",right,top+55,0xffdc90);
            submit.active=reward>=base && reward<=1_000_000;
        } else g.drawString(font,"保底 "+base+" · 推荐 "+base*3/2+" 铜",right,top+36,0xffdc90);
        g.drawString(font,candidates.isEmpty()?"雇佣小队 · 暂无可派同伴":"随队同伴 "+crew.size()+"/3"+(candidates.size()>3?" · 滚轮切换":""),right,top+74,0xbbe3dd);
        g.fill(right,top+108,right+18,top+126,0xff495870);
        if(slot>=0)g.renderItem(gear(),right+1,top+109);
        g.drawString(font,"医疗 10% · 抚恤 20%",right,top+151,0xffdbac);
        g.drawString(font,insured?"已保 · 全灭返还装备":"未保 · 全灭将损失装备",right,top+163,insured?0x95eac9:0xff9788);
        int chance=DispatchService.estimate(rate(),crew.size(),gear());
        GuildRenderers.SegmentedBar.draw(g,right,top+190,span,chance);
        g.drawString(font,"预估成功率 "+chance+"%",right,top+177,0xffffff);
        submit.setMessage(Component.literal("发布并扣款 "+price()+" 铜"));
    }
}
