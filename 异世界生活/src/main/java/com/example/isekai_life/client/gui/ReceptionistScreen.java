package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.npc.*;
import com.example.isekai_life.network.NetworkHandler;
import net.minecraft.client.gui.GuiGraphics;
import static com.example.isekai_life.client.gui.GuildUiTheme.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public class ReceptionistScreen extends Screen {
    private static final String[] TABS={"登记交付","主线支线","考核钱庄","闲聊","名册外派"};
    private static final String[] MOODS={"normal","serious","surprised","smile","worried"};
    protected DeskPacket data;
    private ResourceLocation previous,portrait;
    protected int offset,ticks,left,top,w,capacity;
    protected ReceptionistScreen(DeskPacket packet){super(Component.literal("冒险者协会"));data=packet;}
    public static ResourceLocation art(String id) {
        return ResourceLocation.fromNamespaceAndPath("isekai_life","textures/guild/"+id+".png");
    }
    public static void show(DeskPacket packet){
        var mc=Minecraft.getInstance();
        if(packet.entity()>0&&(packet.page()==0||packet.page()==1)){
            NetworkHandler.sendToServer(new com.example.isekai_life.network.RequestProfilePacket());
        }
        if(packet.page()==6){mc.setScreen(new ArtisanOrderScreen(packet));return;}
        if(packet.entity()==-1||packet.page()==5){
            mc.setScreen(new GuildBoardScreen(packet));
            return;
        }
        if(mc.screen instanceof ReceptionistScreen s&&!(s instanceof GuildBoardScreen)&&!(s instanceof ArtisanOrderScreen)&&s.data.entity()==packet.entity()){
            if(s.data.page()!=packet.page())s.offset=0;
            s.pending="";
            s.dragged=-1;
            s.previous=s.portrait;
            s.data=packet;
            s.ticks=0;
            s.rebuildWidgets();
        }else mc.setScreen(packet.entity()==-1?new GuildBoardScreen(packet):packet.entity()==-2?new GuildManagementScreen(packet):new ReceptionistScreen(packet));
    }
    void send(int page,String action){NetworkHandler.sendToServer(new DeskPacket.Action(data.entity(),page,action));}
    void button(int x,int y,int width,String label,Runnable job){
        boolean selected=label.startsWith("§6");
        addRenderableWidget(new GoldButton(x,y,width,selected?label.substring(2):label,
                selected?Style.SELECTED:label.equals("确认")?Style.PRIMARY:Style.NORMAL,job));
    }
    protected int mouseX,mouseY;
    private float frameTime;
    protected void init(){
        w=Math.min(438,width-14);
        left=(width-w)/2;
        extra=data.entity()>0&&height>=280&&width>=340?62:0;
        capacity=Math.max(1,Math.min(6,(height-126-extra)/20));
        top=(height-120-extra-capacity*20)/2;
        bank=null;
        checklist=null;
        if(data.entity()>0&&data.page()==2){
            top=(height-214)/2;
            int col=(w-12)/5;
            for(int i=0;i<5;i++){
                int page=i;
                button(left+6+i*col,top+5,col-1,(i==2?"§6":"")+TABS[i],()->send(page,""));
            }
            bank=new GuildRenderers.CoinAmountInput(left+7,top+29,w-14,cmd->send(2,cmd),b->addRenderableWidget(b));
            int advance=data.actions().indexOf("advance");
            if(advance>=0){
                checklist=new GuildRenderers.RequirementChecklist(new String[]{data.rows().get(advance)});
                checklist.bind(addRenderableWidget(new GoldButton(left+8,top+190,88,"申请晋升",Style.PRIMARY,()->send(2,"advance"))));
            }
            button(left+w-69,top+190,60,"离开",this::onClose);
            return;
        }
        if(!pending.isEmpty()){
            button(left+12,top+extra+96,90,"返回",()->{pending="";dragged=-1;rebuildWidgets();});
            String[] details=data.rows().get(data.actions().indexOf(pending)).split("[|]");
            if(details.length>1){
                checklist=new GuildRenderers.RequirementChecklist(java.util.Arrays.copyOfRange(details,1,details.length));
                checklist.bind(addRenderableWidget(new GoldButton(left+w-102,top+extra+96,90,"确认施工",Style.PRIMARY,()->{
                    var cmd=pending;pending="";send(data.page(),cmd);
                })));
            }else if(!pending.startsWith("supply "))button(left+w-102,top+extra+96,90,"确认",()->{
                String cmd=pending;pending="";send(data.page(),cmd);
            });
            return;
        }
        String mood=data.greeting().startsWith("你受伤")?"worried":MOODS[data.page()];
        portrait=face(data.outfit(),mood);
        if(minecraft.getResourceManager().getResource(portrait).isEmpty()) portrait=face(1,mood);
        String[] labels=data.entity()==-1?new String[]{"每日委托","发布悬赏"}:TABS;
        if(data.entity()==-2)labels=new String[]{"建设","槽位","商户设施","仓库","居家"};
        int col=(w-12)/labels.length;
        for(int i=0;i<labels.length;i++){
            int page=i;
            button(left+6+i*col,top+extra+76,col-1,(page==data.page()?"§6":"")+labels[i],()->send(page,""));
        }
        offset=Math.min(offset,Math.max(0,data.rows().size()-capacity));
        for(int i=0;i<capacity&&i+offset<data.rows().size();i++){
            int row=i+offset;
            String cmd=data.actions().get(row);
            int pad=cmd.startsWith("slot ")||cmd.equals("roster")?20:0;
            String label=data.rows().get(row).split("[|]")[0];
            if(cmd.equals("roster")){
                String id=label.split(" ")[0];
                label=com.example.isekai_life.guild.GuildLabels.label(id)+label.substring(id.length());
            }
            button(left+7+pad,top+extra+96+i*20,w-14-pad,label,()->select(cmd));
        }
        int y=top+extra+97+capacity*20;
        if(offset>0)button(left+7,y,55,"上一页",()->{offset=Math.max(0,offset-capacity);rebuildWidgets();});
        if(offset+capacity<data.rows().size())button(left+w-62,y,55,"下一页",()->{offset+=capacity;rebuildWidgets();});
        button(width/2-28,y,56,"离开",this::onClose);
    }
    private GuildRenderers.CoinAmountInput bank;
    private GuildRenderers.RequirementChecklist checklist;
    private String pending="";
    private int dragged=-1;
    private int extra;
    private long jobRefresh;
    private static ResourceLocation face(int lv,String mood){
        return ResourceLocation.fromNamespaceAndPath("isekai_life","textures/gui/portraits/receptionist/outfit_lv"+lv+"/"+mood+".png");
    }
    void select(String cmd){
        if(cmd.equals("publish")){send(5,"");return;}
        if(cmd.equals("quests")){send(1,"");return;}
        if(cmd.equals("hall")||cmd.equals("dorm")||cmd.equals("respec")||cmd.equals("cancel")||cmd.equals("clear")||cmd.startsWith("sidequest ")||cmd.startsWith("slot ")||cmd.startsWith("dismiss ")||cmd.startsWith("supply ")){
            pending=cmd;
            rebuildWidgets();
        }else send(data.page(),cmd);
    }
    public boolean mouseClicked(double x,double y,int b){
        if(pending.startsWith("supply ")&&x>=left+9&&x<left+171&&y>=top+8&&y<top+80){
            dragged=(int)((y-top-8)/18)*9+(int)((x-left-9)/18);
            return true;
        }
        return super.mouseClicked(x,y,b);
    }
    public boolean mouseReleased(double x,double y,int b){
        if(dragged>=0){
            if(pending.startsWith("supply ")&&x>=left+180&&x<left+w-6&&y>=top+6&&y<top+80){
                String id=pending.substring(7);
                pending="";
                send(4,"drop "+id+" "+dragged);
            }
            dragged=-1;
            return true;
        }
        return super.mouseReleased(x,y,b);
    }
    public boolean isPauseScreen(){return false;}
    public void tick(){
        ticks++;
        if(data.entity()>0&&data.page()==4&&pending.isEmpty()&&++jobRefresh%100==0)send(4,"");
    }
    public void render(GuiGraphics g,int mx,int my,float partial){
        mouseX=mx;mouseY=my;frameTime=partial;
        renderBackground(g);
        if(bank!=null){
            frame(g,left,top,w,214);
            bank.draw(g,mx,my);
            GuildRenderers.RankBadge.draw(g,left+8,top+151,com.example.isekai_life.client.WalletView.state.rank());
            g.drawString(font,font.plainSubstrByWidth(data.rows().get(0),w-38),left+28,top+154,0xffda8d);
            if(checklist!=null)checklist.draw(g,left+9,top+173);
        }else panel(g);
        super.render(g,mx,my,partial);
        if(dragged>=0)g.renderItem(minecraft.player.getInventory().getItem(dragged),mx-8,my-8);
    }
    protected void panel(GuiGraphics g){
        frame(g,left,top,w,extra+120+capacity*20);
        if(pending.startsWith("supply ")){
            for(int i=0;i<36;i++){
                int x=left+9+i%9*18,y=top+8+i/9*18;
                slot(g,x,y,18,18,i==dragged||mouseX>=x&&mouseX<x+18&&mouseY>=y&&mouseY<y+18);
                var stack=minecraft.player.getInventory().getItem(i);
                g.renderItem(stack,x+1,y+1);
                g.renderItemDecorations(font,stack,x+1,y+1);
            }
            int a=left+180,b=left+w-6,y=top+6;
            boolean over=mouseX>=a&&mouseX<b&&mouseY>=y&&mouseY<y+74;
            card(g,a,y,b-a,74,EDGE,over?0xff286065:0xff173643,INK);
            int rim=over||dragged>=0?TEAL:GOLD;
            for(int i=a+3;i<b-7;i+=8)for(int j:new int[]{y+3,y+70})g.fill(i,j,i+5,j+1,rim);
            for(int j=y+6;j<y+68;j+=8)for(int i:new int[]{a+3,b-4})g.fill(i,j,i+1,j+5,rim);
            g.drawCenteredString(font,"◆",(a+b)/2,y+22,rim);
            g.drawCenteredString(font,"拖入整组物品",(a+b)/2,y+40,rim);
            return;
        }
        if(!pending.isEmpty()){
            card(g,left+7,top+6,w-14,extra+85,EDGE,0xff20354c,INK);
            int index=data.actions().indexOf(pending);
            if(index<0)return;
            if(checklist!=null){
                g.drawString(font,data.rows().get(index).split("[|]")[0],left+14,top+11,0xffd681);
                checklist.draw(g,left+14,top+27);
                return;
            }
            g.drawWordWrap(font,Component.literal(data.rows().get(index)+(pending.startsWith("sidequest ")?" · 完成交付后可选择邀请其加入队伍。":" · 确认执行此操作？")),left+14,top+20,w-30,0xffffff);
            return;
        }
        if(data.entity()==-2){
            g.drawString(font,"协会管理  /  "+data.greeting(),left+14,top+22,0xffd383);
            card(g,left+8,top+38,w-16,27,EDGE,0xff172e44,INK);
            g.drawString(font,"钢材 "+data.outfit()+"%",left+14,top+47,GOLD);
            bar(g,left+81,top+47,w-98,data.outfit());
            for(int i=0;i<capacity&&i+offset<data.actions().size();i++){
                String cmd=data.actions().get(i+offset);
                if(cmd.startsWith("slot ")){
                    int n=com.example.isekai_life.guild.slot.HallSlotManager.TYPES.indexOf(cmd.split(" ")[2]);
                    var icons=java.util.List.of(net.minecraft.world.item.Items.ANVIL,net.minecraft.world.item.Items.BREWING_STAND,net.minecraft.world.item.Items.BREAD,net.minecraft.world.item.Items.AMETHYST_SHARD,net.minecraft.world.item.Items.BOOK,net.minecraft.world.item.Items.CHEST,net.minecraft.world.item.Items.TARGET,net.minecraft.world.item.Items.WHEAT,net.minecraft.world.item.Items.MAP);
                    slot(g,left+7,top+96+i*20,18,18,false);
                    g.renderItem(new net.minecraft.world.item.ItemStack(icons.get(n)),left+8,top+extra+97+i*20);
                }
            }
            return;
        }
        int x=left+81+extra,span=w-88-extra;
        card(g,left+6,top+4,72+extra,72+extra,GOLD,INK,0xff395776);
        card(g,left+8,top+6,68+extra,68+extra,EDGE,0xff466482,INK);
        if(previous!=null&&ticks<5)g.blit(previous,left+9,top+7,66+extra,66+extra,0,0,128,128,128,128);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.setColor(1,1,1,previous==null?1:Math.min(1,(ticks+frameTime)/5));
        g.blit(portrait,left+9,top+7,66+extra,66+extra,0,0,128,128,128,128);
        g.setColor(1,1,1,1);
        jewels(g,left+6,top+4,72+extra,72+extra,GOLD);
        card(g,x,top+6,span,19,EDGE,0xff344764,0xff18273b);
        g.drawString(font,"莉雅 · 冒险者协会",x+5,top+11,GOLD);
        String tab=TABS[data.page()];
        g.drawString(font,tab,x+span-6-font.width(tab),top+11,TEAL);
        card(g,x,top+27,span,extra+47,0xff665638,0xed1f3249,0xef0c1729);
        g.drawWordWrap(font,Component.literal(data.greeting().substring(0,Math.min(ticks,data.greeting().length()))),x+6,top+32,span-12,0xffefdc);
        for(int i=0;i<capacity&&i+offset<data.actions().size();i++)if(data.actions().get(i+offset).equals("roster")){
            var id=data.rows().get(i+offset).split(" ")[0];
            slot(g,left+7,top+extra+96+i*20,18,18,false);
            g.blit(GuildRenderers.companion(id,1),left+8,top+extra+97+i*20,16,16,8,8,8,8,64,64);
        }
        var profile=com.example.isekai_life.client.PlayerProfileScreen.state;
        if(profile!=null&&(data.page()==0||data.page()==1)){
            int v=profile.reputation();
            status(g,x,span,"声望 "+v,v%100,false);
            return;
        }
        for(String row:data.rows()){
            if(row.startsWith("聊聊")){
                int v=Integer.parseInt(row.substring(row.lastIndexOf(' ')+1,row.indexOf('/')));
                status(g,x,span,"♥ 好感 "+v+"/100",v,true);
                break;
            }
            if(row.startsWith("远征进度 ")){
                status(g,x,span,row,Integer.parseInt(row.substring(5,row.length()-1)),false);
                break;
            }
            if(row.contains("声望 ")&&row.startsWith("申请")){
                int v=Integer.parseInt(row.substring(row.lastIndexOf(' ')+1));
                status(g,x,span,"声望 "+v,v%100,false);
                break;
            }
        }
    }
    private void status(GuiGraphics g,int x,int span,String label,int value,boolean heart){
        int y=top+59+extra,pad=font.width(label)+12;
        g.drawString(font,label,x+6,y,heart?0xffffa0af:GOLD);
        meter(g,x+pad,y,span-pad-6,value,heart);
    }
    void bar(GuiGraphics g,int x,int y,int size,int value){
        meter(g,x,y,size,value,false);
    }
}
