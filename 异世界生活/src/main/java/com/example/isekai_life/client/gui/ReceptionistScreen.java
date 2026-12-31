package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.npc.*;
import com.example.isekai_life.network.NetworkHandler;
import net.minecraft.client.gui.GuiGraphics;
import static com.example.isekai_life.client.gui.GuildUiTheme.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.regex.Pattern;
import com.example.isekai_life.client.WalletView;
import com.example.isekai_life.guild.GuildLabels;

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
            if(s.data.page()!=packet.page()){s.offset=0;s.flow=null;s.savedScroll=0;}
            if(!s.pending.isEmpty())s.flow=null;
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
    int h,body,bottom;
    Flow flow;
    String footer="",emptyTitle="",emptyHint="",tip="";
    private String pending="";
    private int dragged=-1, savedScroll, faceSize;
    private long jobRefresh,hoverSince;
    private String lastTip="";
    private float frameTime;
    private GuildRenderers.CoinAmountInput bank;
    private static final Pattern PROGRESS=Pattern.compile("(\\d+)\\s*/\\s*(\\d+)");
    private static final Pattern SIDE=Pattern.compile("支线 (\\S+) · (交付绿宝石 ×\\d+) (.+)");
    private static final Pattern REPUTATION=Pattern.compile("声望 (\\d+)");
    private static final Pattern RANK=Pattern.compile("评级 (\\S+)");
    private static final String[] ADMIN={"建设","槽位","商户设施","仓库","居家"};

    int pairedRows(){return Math.min(data.rows().size(),data.actions().size());}
    String row(int i){return data.rows().get(i);}
    String cmd(int i){return data.actions().get(i);}
    String label(String action){
        int i=data.actions().indexOf(action);
        return i>=0&&i<pairedRows()?row(i):"";
    }
    static int number(String s){
        try{return Integer.parseInt(s);}catch(NumberFormatException ignored){return 0;}
    }
    private String rank(){
        var match=RANK.matcher(label("journal"));
        return match.find()?match.group(1):WalletView.state.rank();
    }
    private int reputation(){
        var match=REPUTATION.matcher(label("journal"));
        if(match.find())return number(match.group(1));
        var profile=com.example.isekai_life.client.PlayerProfileScreen.state;
        return profile==null?0:profile.reputation();
    }
    private int friendship(){
        var m=PROGRESS.matcher(label("chat"));
        return m.find()?number(m.group(1)):-1;
    }
    void viewport(int y){flow=new Flow(left+7,y,w-14,bottom-y);}
    void empty(String title,String hint){emptyTitle=title;emptyHint=hint;}
    protected void init(){
        int old=flow==null?savedScroll:flow.scroll;
        flow=null;bank=null;footer="";empty("暂无记录","稍后再来看看吧");
        w=Math.min(440,width-14);h=Math.min(256,height-12);
        left=(width-w)/2;top=(height-h)/2;bottom=top+h-26;
        if(!pending.isEmpty()){
            dialog();
            return;
        }
        button(left+w-63,bottom+3,56,"离开",this::onClose);
        if(this instanceof ArtisanOrderScreen artisan){
            artisan.orders();
        }else{
            boolean admin=data.entity()==-2;
            faceSize=admin?36:Math.max(34,Math.min(58,h-178));
            if(!admin){
                String mood=data.greeting().startsWith("你受伤")?"worried":MOODS[data.page()];
                portrait=face(data.outfit(),mood);
                if(minecraft.getResourceManager().getResource(portrait).isEmpty())portrait=face(1,mood);
            }
            int tabs=top+faceSize+8;
            body=tabs+21;
            for(int i=0;i<5;i++){
                int page=i,a=(w-12)*i/5;
                button(left+6+a,tabs,(w-12)*(i+1)/5-a-1,(page==data.page()?"§6":"")+(admin?ADMIN:TABS)[i],()->send(page,""));
            }
            if(this instanceof GuildManagementScreen management)management.manage();
            else switch(data.page()){
                case 0->orders();
                case 1->story();
                case 2->bank();
                case 3->chat();
                case 4->roster();
            }
        }
        if(flow!=null)flow.restore(old);
    }
    private static ResourceLocation face(int lv,String mood){
        return ResourceLocation.fromNamespaceAndPath("isekai_life","textures/gui/portraits/receptionist/outfit_lv"+lv+"/"+mood+".png");
    }
    void select(String cmd){
        if(cmd.equals("publish")){send(5,"");return;}
        if(cmd.equals("quests")){send(1,"");return;}
        if(Set.of("hall","dorm","respec","cancel","clear").contains(cmd)||cmd.startsWith("sidequest ")||cmd.startsWith("slot ")||cmd.startsWith("dismiss ")||cmd.startsWith("supply ")){
            savedScroll=flow==null?0:flow.scroll;
            pending=cmd;
            rebuildWidgets();
        }else send(data.page(),cmd);
    }
    void action(int x,int y,int width,String title,int color,String command){
        flow.action(x,y,width,title,color,()->select(command));
    }
    static void paper(GuiGraphics g,int x,int y,int d,int height,boolean hot){
        card(g,x,y,d,height,hot?0xff748e99:0xff40536a,hot?0xff27455c:0xff1e324b,0xff0f1b2d);
    }
    void entry(String title,String detail,String button,String command,String hint){
        int a=flow.add(31,hint,(g,x,y,d,hot)->{
            paper(g,x,y,d,31,hot);
            line(g,title,x+7,y+(detail.isEmpty()?11:5),d-75,PAPER);
            line(g,detail,x+7,y+17,d-75,GOLD);
        });
        if(!button.isEmpty())action(flow.w-62,a+6,57,button,TEAL,command);
    }

    private record Quest(String command,String raw,String title,String reward,String progress,int percent,int group){
        static Quest parse(String cmd,String raw){
            String[] parts=raw.substring(raw.indexOf('·')+1).trim().split("奖励",2);
            var m=PROGRESS.matcher(parts[0]);
            boolean found=m.find();
            int done=found?number(m.group(1)):0,goal=found?number(m.group(2)):0;
            int group=cmd.startsWith("stamp ")?1:goal>0&&done>=goal?0:2;
            return new Quest(cmd,raw,(found?parts[0].substring(0,m.start()):parts[0]).trim(),
                    parts.length>1?"奖励  "+parts[1].trim():"",found?m.group():"—",
                    goal>0?(int)(100L*Math.min(done,goal)/goal):0,group);
        }
    }
    private void orders(){
        int x=left+7;
        for(String key:List.of("artisan","stamp all","finish all")){
            if(!data.actions().contains(key))continue;
            String title=key.equals("artisan")?"NPC 代工":key.startsWith("stamp")?"批量盖章":"批量交付";
            button(x,body,69,title,()->select(key));x+=72;
        }
        viewport(body+21);
        List<Quest> list=new ArrayList<>();
        for(int i=0;i<pairedRows();i++){
            String key=cmd(i);
            if((key.startsWith("stamp ")||key.startsWith("finish "))&&!key.endsWith(" all"))list.add(Quest.parse(key,row(i)));
        }
        list.sort(Comparator.comparingInt(Quest::group));
        footer="日常委托 "+list.size()+"  ·  可交付 "+list.stream().filter(q->q.group==0).count()+"  ·  滚轮浏览";
        empty("暂无已接日常委托","请前往大厅左侧委托板摘取");
        for(var q:list){
            int tint=q.group==0?GREEN:q.group==1?GOLD:BLUE;
            String state=q.group==0?"可交付":q.group==1?"待盖章":"进行中";
            int a=flow.add(32,q.raw,(g,u,y,d,hot)->{
                paper(g,u,y,d,32,hot);
                g.fill(u,y+1,u+2,y+31,tint);
                card(g,u+6,y+3,38,13,tint,0xff243b4d,INK);
                g.drawCenteredString(font,state,u+25,y+5,tint);
                line(g,q.title,u+50,y+5,d-186,PAPER);
                line(g,q.reward,u+7,y+19,d-143,GOLD);
                line(g,q.progress,u+d-130,y+5,66,tint);
                meter(g,u+d-130,y+18,66,q.percent,false);
            });
            action(flow.w-57,a+7,52,q.group==0?"交付":q.group==1?"盖章":"进行中",q.group==2?MUTED:tint,q.command);
        }
    }

    private void story(){
        addRenderableWidget(new GoldButton(left+w-70,body+6,62,"主线星图",Style.PRIMARY,()->
                NetworkHandler.sendToServer(new com.example.isekai_life.guild.mainline.MainlinePackets.MainlineActionPacket("open",""))));
        viewport(body+34);
        empty("当前评级暂无可接同伴支线","提升冒险者评级可解锁更多同伴剧情");
        for(int i=0;i<pairedRows();i++){
            String key=cmd(i),raw=row(i);
            boolean ready=key.startsWith("recruit ");
            if(!ready&&!key.startsWith("sidequest "))continue;
            var m=SIDE.matcher(raw);
            boolean parsed=m.matches();
            String badge=parsed?m.group(1):rank();
            String title=parsed?m.group(3):raw.replaceFirst("^招募 ","");
            String detail=ready?"支线完成 · 可邀请同行":parsed?m.group(2):"查看交付条件";
            int a=flow.add(32,raw,(g,x,y,d,hot)->{
                paper(g,x,y,d,32,hot);
                GuildRenderers.RankBadge.draw(g,x+6,y+8,badge);
                line(g,title,x+28,y+5,d-109,PAPER);
                line(g,detail,x+28,y+18,d-109,GOLD);
            });
            action(flow.w-75,a+7,70,ready?"招募入队":"交付绿宝石",ready?GREEN:GOLD,key);
        }
        footer="同伴剧情  ·  "+flow.hits.size()+" 项可办理";
    }
    private void bank(){
        bank=new GuildRenderers.CoinAmountInput(left+8,body,w-16,cmd->send(2,cmd),b->addRenderableWidget(b),true);
        String condition=label("advance");
        if(!condition.isEmpty()){
            var b=addRenderableWidget(new GoldButton(left+w-80,bottom-21,69,"申请晋升",Style.PRIMARY,()->send(2,"advance")));
            new GuildRenderers.RequirementChecklist(new String[]{condition}).bind(b);
        }
        footer="钱庄  ·  点击币种切换面额";
    }
    private void chat(){
        viewport(body+28);
        int n=0,d=(flow.w-4)/2;
        for(int i=0;i<pairedRows();i++){
            String key=cmd(i);
            String[] fields=switch(key){
                case "chat"->new String[]{"♥","聊聊近况","每日好感 +1"};
                case "gift"->new String[]{"✿","赠送鲜花","持主手鲜花 +3"};
                case "rumor"->new String[]{"?","打听情报","25 铜"};
                case "tea"->new String[]{"★","莉雅的茶会","蜂蜜瓶换 200 铜"};
                case "mail"->new String[]{"◆","领取邮箱","取回暂存物品"};
                default->null;
            };
            if(fields==null)continue;
            int a=n%2*(d+4),b=n/2*36;
            flow.tiles.add(new Flow.Tile(a,b,d,33,row(i),(g,x,y,size,hot)->{
                card(g,x,y,size,33,hot?TEAL:EDGE,hot?0xff30546a:0xff243d59,INK);
                slot(g,x+5,y+6,21,21,hot);
                g.drawCenteredString(font,fields[0],x+15,y+12,key.equals("gift")||key.equals("chat")?0xffffa5b3:GOLD);
                line(g,fields[1],x+32,y+5,size-36,PAPER);
                line(g,fields[2],x+32,y+18,size-36,TEAL);
            }));
            flow.hits.add(new Flow.Hit(a,b,d,33,()->select(key)));
            flow.end=b+36;n++;
        }
        footer="莉雅  ·  每日首次闲聊可增加好感";
    }
    private void roster(){
        if(data.actions().contains("publish"))
            addRenderableWidget(new GoldButton(left+w-75,body,68,"发布委托",Style.PRIMARY,()->select("publish")));
        viewport(body+21);
        empty("暂无同伴、外派小队或访客","前往主线支线结识同伴，或发布委托");
        int mates=0,teams=0,guests=0;
        for(int i=0;i<pairedRows();i++){
            String key=cmd(i),raw=row(i);
            if(key.startsWith("inspect ")||key.equals("roster")){
                String id=key.startsWith("inspect ")?key.substring(8):raw.split(" ",2)[0];
                boolean recall=i+1<pairedRows()&&cmd(i+1).equals("recall "+id);
                companion(raw,id,key,recall);
                if(recall)i++;
                mates++;
            }else if(key.equals("teams")&&raw.startsWith("#")){
                String id=raw.substring(1).split(" ",2)[0];
                int start=i++;
                while(i<pairedRows()&&(cmd(i).isEmpty()||cmd(i).equals("supply "+id)||cmd(i).equals("insure "+id)||cmd(i).equals("depart "+id)))i++;
                team(start,i);
                i--;teams++;
            }else if(key.startsWith("recruit ")){
                String[] parts=raw.replaceFirst("^招募 · ","").split(" / ",2);
                entry("访客  ·  "+parts[0],parts.length>1?parts[1]:"","招募",key,raw);
                guests++;
            }
        }
        footer="同伴 "+mates+"  ·  小队 "+teams+"  ·  访客 "+guests;
    }
    private void companion(String raw,String id,String key,boolean recall){
        var m=PROGRESS.matcher(raw);
        boolean parsed=m.find();
        int bond=parsed?number(m.group(1)):0;
        String status=parsed?raw.substring(m.end()).trim():raw;
        String label=raw.split(" · ",2)[0];
        String name=label.isBlank()||label.equals(id)?(id.startsWith("guest")?"随机同伴":GuildLabels.label(id)):label;
        var texture=id.matches("[a-z0-9_./-]+")?GuildRenderers.companion(id,1):null;
        int a=flow.add(34,name+" · 好感 "+bond+"/100 "+status,(g,x,y,d,hot)->{
            paper(g,x,y,d,34,hot);
            slot(g,x+5,y+7,20,20,false);
            if(texture!=null)g.blit(texture,x+7,y+9,16,16,8,8,8,8,64,64);
            int mid=x+d-170;
            line(g,name,x+31,y+5,d-204,PAPER);
            card(g,mid,y+3,63,13,0xff527581,0xff234054,INK);
            line(g,status,mid+4,y+5,55,status.equals("休养")?GOLD:TEAL);
            line(g,"♥ "+(parsed?m.group():"—"),x+31,y+19,62,0xffffacbd);
            meter(g,x+95,y+19,d-202,bond,true);
        });
        action(flow.w-99,a+8,44,"查看",BLUE,key);
        if(recall)action(flow.w-51,a+8,46,"集结",GOLD,"recall "+id);
    }
    private void team(int start,int end){
        String title=row(start);
        List<String> stats=new ArrayList<>(),buttons=new ArrayList<>();
        int progress=-1;
        for(int j=start+1;j<end;j++){
            String s=row(j);
            if(!cmd(j).isEmpty())buttons.add(cmd(j));
            else if(s.startsWith("远征进度 "))progress=number(s.substring(5).replace("%","").trim());
            else if(!s.contains("已投保"))stats.add(s);
            else if(!title.contains("已投保"))title+=" · 已投保";
        }
        int pct=progress,height=21+stats.size()*11+(pct>=0?15:0)+(buttons.isEmpty()?0:22);
        boolean insured=title.contains("已投保");
        String heading=title.replace("已投保 ","").replace(" · 已投保","");
        int a=flow.add(height,String.join("\n",data.rows().subList(start,end)),(g,x,y,d,hot)->{
            paper(g,x,y,d,height,hot);
            line(g,heading,x+7,y+5,d-(insured?62:12),GOLD);
            if(insured){
                card(g,x+d-48,y+2,43,14,GREEN,0xff205846,INK);
                g.drawCenteredString(font,"已投保",x+d-27,y+5,GREEN);
            }
            int b=y+18;
            for(String member:stats){
                line(g,member,x+8,b,d-15,MUTED);b+=11;
            }
            if(pct>=0){
                line(g,"远征进度 "+pct+"%",x+8,b,82,TEAL);
                meter(g,x+92,b,d-101,pct,false);
            }
        });
        int x=6;
        for(String key:buttons){
            boolean depart=key.startsWith("depart ");
            action(x,a+height-22,58,depart?"出发":key.startsWith("supply ")?"补给":"投保",depart?GREEN:TEAL,key);
            x+=62;
        }
    }

    private void dialog(){
        button(left+10,bottom+2,65,"返回",()->{pending="";dragged=-1;flow=null;rebuildWidgets();});
        if(pending.startsWith("supply "))return;
        String[] parts=label(pending).split("[|]",-1);
        String[] checks=Arrays.copyOfRange(parts,1,parts.length);
        var confirm=addRenderableWidget(new GoldButton(left+w-89,bottom+2,79,checks.length>0?"确认施工":"确认",Style.PRIMARY,()->{
            if(pending.isEmpty())return;
            String command=pending;
            flow=null;
            pending="";
            rebuildWidgets();
            send(data.page(),command);
        }));
        new GuildRenderers.RequirementChecklist(checks).bind(confirm);
        viewport(top+38);
        String title=parts[0]+(pending.startsWith("sidequest ")?" · 完成交付后可邀请同行":"");
        for(var line:font.split(Component.literal(title),flow.w-20))
            flow.add(14,"",(g,x,y,d,hot)->g.drawString(font,line,x+9,y+3,GOLD));
        for(String check:checks){
            if(check.isBlank())continue;
            boolean ok=check.startsWith("+");
            flow.add(22,check,(g,x,y,d,hot)->{
                paper(g,x,y,d,22,false);
                line(g,(ok?"✓  ":"×  ")+check.substring(1),x+8,y+7,d-16,ok?GREEN:0xffff9786);
            });
        }
    }
    private int supplyY(){return top+(h-72)/2;}
    private boolean dropZone(double x,double y){
        return x>=left+181&&x<left+w-10&&y>=supplyY()&&y<supplyY()+72;
    }
    public boolean mouseScrolled(double x,double y,double delta){
        return flow!=null&&flow.wheel(x,y,delta)||super.mouseScrolled(x,y,delta);
    }
    public boolean mouseClicked(double x,double y,int b){
        if(b==0&&pending.startsWith("supply ")&&x>=left+10&&x<left+172&&y>=supplyY()&&y<supplyY()+72){
            dragged=(int)((y-supplyY())/18)*9+(int)((x-left-10)/18);
            return true;
        }
        return b==0&&flow!=null&&flow.click(x,y)||super.mouseClicked(x,y,b);
    }
    public boolean mouseReleased(double x,double y,int b){
        if(b==0&&dragged>=0){
            int index=dragged;dragged=-1;
            if(pending.startsWith("supply ")&&dropZone(x,y)&&!minecraft.player.getInventory().getItem(index).isEmpty()){
                String id=pending.substring(7);
                pending="";
                rebuildWidgets();
                send(4,"drop "+id+" "+index);
            }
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
        mouseX=mx;mouseY=my;frameTime=partial;tip="";
        renderBackground(g);
        panel(g);
        super.render(g,mx,my,partial);
        if(!tip.equals(lastTip)){
            lastTip=tip;
            hoverSince=net.minecraft.Util.getMillis();
        }
        if(dragged>=0)g.renderItem(minecraft.player.getInventory().getItem(dragged),mx-8,my-8);
        else if(!tip.isBlank()&&net.minecraft.Util.getMillis()-hoverSince>=350){
            var lines=font.split(Component.literal(tip),Math.min(260,width-36));
            g.renderTooltip(font,lines.subList(0,Math.min(lines.size(),Math.max(1,(height-32)/11))),mx,my);
        }
    }
    private void supply(GuiGraphics g){
        int y=supplyY();
        line(g,label(pending),left+10,y-22,w-20,GOLD);
        for(int i=0;i<36;i++){
            int a=left+10+i%9*18,b=y+i/9*18;
            slot(g,a,b,18,18,i==dragged||mouseX>=a&&mouseX<a+18&&mouseY>=b&&mouseY<b+18);
            var stack=minecraft.player.getInventory().getItem(i);
            g.renderItem(stack,a+1,b+1);
            g.renderItemDecorations(font,stack,a+1,b+1);
        }
        boolean hot=dropZone(mouseX,mouseY);
        int a=left+181,d=w-191;
        card(g,a,y,d,72,hot?TEAL:EDGE,hot?0xff286065:0xff173643,INK);
        jewels(g,a,y,d,72,GOLD);
        g.drawCenteredString(font,"◆",a+d/2,y+20,GOLD);
        g.drawCenteredString(font,"拖入整组物品",a+d/2,y+40,TEAL);
    }
    protected void panel(GuiGraphics g){
        frame(g,left,top,w,h);
        if(pending.startsWith("supply ")){supply(g);return;}
        if(!pending.isEmpty())g.drawString(font,"◆  请确认以下操作",left+12,top+15,GOLD);
        else{
            if(this instanceof ArtisanOrderScreen artisan)artisan.heading(g);
            else if(this instanceof GuildManagementScreen management)management.heading(g);
            else header(g);
            g.fill(left+7,bottom+1,left+w-7,bottom+2,0xff534735);
            line(g,footer,left+10,bottom+8,w-79,MUTED);
        }
        if(flow==null)return;
        String hover=flow.draw(g,mouseX,mouseY);
        if(!hover.isEmpty())tip=hover;
        if(flow.tiles.isEmpty()){
            int d=Math.min(284,flow.w-10),size=Math.min(56,flow.h-4);
            int x=flow.x+(flow.w-d)/2,y=flow.y+(flow.h-size)/2;
            card(g,x,y,d,size,EDGE,0xff233c53,INK);
            jewels(g,x,y,d,size,GOLD);
            g.drawCenteredString(font,"◇",x+d/2,y+size/2-18,GOLD);
            g.drawCenteredString(font,emptyTitle,x+d/2,y+size/2-4,PAPER);
            g.drawCenteredString(font,emptyHint,x+d/2,y+size/2+10,TEAL);
        }
    }
    void hint(int x,int y,int d,int size,String text){
        if(mouseX>=x&&mouseX<x+d&&mouseY>=y&&mouseY<y+size)tip=text;
    }
    private void header(GuiGraphics g){
        int a=left+6,b=top+5,s=faceSize;
        card(g,a,b,s,s,GOLD,0xff466482,INK);
        card(g,a+2,b+2,s-4,s-4,EDGE,0xff466482,INK);
        if(previous!=null&&ticks<5)g.blit(previous,a+3,b+3,s-6,s-6,0,0,128,128,128,128);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        g.setColor(1,1,1,previous==null?1:Math.min(1,(ticks+frameTime)/5));
        g.blit(portrait,a+3,b+3,s-6,s-6,0,0,128,128,128,128);
        g.setColor(1,1,1,1);
        jewels(g,a,b,s,s,GOLD);
        int x=a+s+3,d=w-s-15;
        card(g,x,b,d,19,EDGE,0xff344764,0xff18273b);
        GuildRenderers.RankBadge.draw(g,x+4,b+2,rank());
        g.drawString(font,"莉雅 · 冒险者协会",x+24,b+5,GOLD);
        int rep=reputation(),bond=friendship();
        String status="声望 "+rep+(bond<0?"":"  ♥ "+bond);
        line(g,status,x+d-6-Math.min(font.width(status),d-120),b+5,d-120,TEAL);
        card(g,x,b+20,d,s-20,0xff665638,0xff1f3249,0xff0c1729);
        String greeting=data.greeting();
        var lines=font.split(Component.literal(greeting.substring(0,Math.min(ticks,greeting.length()))),d-12);
        for(int i=0;i<Math.min(lines.size(),(s-23)/10);i++)g.drawString(font,lines.get(i),x+6,b+23+i*10,PAPER);
        hint(x,b+20,d,s-20,greeting);
        x=left+7;d=w-14;
        switch(data.page()){
            case 1->{
                card(g,x,body,d,31,EDGE,0xff253e52,INK);
                GuildRenderers.RankBadge.draw(g,x+7,body+7,rank());
                String journal=label("journal");
                String stage="当前冒险进度  ·  "+journal.replace(" | ","  ·  ");
                int reserve=66,textW=Math.max(24,d-36-reserve);
                int pad=Math.max(0,(textW-font.width(stage))/2);
                line(g,stage,x+30+pad,body+5,textW,PAPER);
                meter(g,x+30,body+18,Math.max(16,d-38-reserve),rep%100,false);
                hint(x,body,Math.max(1,d-reserve),31,journal);
            }
            case 2->{
                bank.draw(g,mouseX,mouseY);
                String check=label("advance");
                int y=body+91;
                card(g,x,y,d,bottom-y,EDGE,0xff263a4d,INK);
                line(g,label("journal"),x+5,y+3,d-84,GOLD);
                if(!check.isEmpty())line(g,check,x+5,y+15,d-84,check.startsWith("-")?0xffffa58b:GREEN);
                hint(x,y,d-80,bottom-y,label("journal")+"\n"+check);
            }
            case 3->{
                card(g,x,body,d,25,EDGE,0xff442b43,INK);
                line(g,"♥ 莉雅  "+(bond<0?"—":bond+"/100"),x+6,body+8,84,0xffffa8b7);
                meter(g,x+91,body+8,d-196,bond,true);
                line(g,"30 好感解锁茶会",x+d-99,body+8,95,GOLD);
            }
            case 4->{
                String info=label("teams");
                line(g,info.replace("地下城推荐 ","副本推荐 ").replace("野外 Boss 推荐 ","Boss "),x+3,body+5,d-77,TEAL);
                hint(x,body,d-72,18,info);
            }
        }
    }
    void bar(GuiGraphics g,int x,int y,int size,int value){meter(g,x,y,size,value,false);}
}
