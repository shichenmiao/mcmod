package com.example.isekai_life.client.gui;
import static com.example.isekai_life.client.gui.GuildUiTheme.*;
import com.example.isekai_life.guild.npc.GuildReceptionistEntity;
import com.example.isekai_life.guild.companion.CompanionEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import com.example.isekai_life.client.WalletView;
import static com.example.isekai_life.guild.currency.IsekaiCurrency.*;
import java.util.function.Consumer;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public class GuildRenderers {
    public static final class ScrollCardList {
        final int x,y,w,h,row;
        public int selected,scroll;
        public ScrollCardList(int x,int y,int w,int h,int row){this.x=x;this.y=y;this.w=w;this.h=h;this.row=row;}
        public boolean contains(double mx,double my){return mx>=x&&mx<x+w&&my>=y&&my<y+h;}
        public boolean wheel(double mx,double my,double delta,int count){
            if(!contains(mx,my))return false;
            scroll=Math.max(0,Math.min(count*row-h,scroll-(int)Math.signum(delta)*row));
            return true;
        }
        public boolean click(double mx,double my,int count){
            if(!contains(mx,my))return false;
            int index=((int)my-y+scroll)/row;
            if(index>=count)return false;
            selected=index;
            return true;
        }
        public void draw(GuiGraphics g,int count,java.util.function.BiConsumer<Integer,Integer> card){
            g.enableScissor(x,y,x+w,y+h);
            try{
                for(int i=scroll/row;i<count;i++){
                    int top=y+i*row-scroll;
                    if(top>=y+h)break;
                    g.fill(x,top,x+w,top+row-2,i==selected?0xff406066:0xff28394c);
                    if(i==selected)g.fill(x,top,x+2,top+row-2,0xffffd681);
                    card.accept(i,top);
                }
            }finally{g.disableScissor();}
        }
    }
    public static final class SegmentedBar {
        public static void draw(GuiGraphics g,int x,int y,int w,int value){
            int v=Math.min(100,Math.max(0,value));
            int color=0xff000044|Math.min(245,450-v*4)<<16|Math.min(220,55+v*3)<<8;
            g.fill(x,y,x+w,y+5,0xff0c1623);
            g.fill(x,y,x+w*v/100,y+5,color);
            for(int i=1;i<10;i++)g.fill(x+w*i/10,y,x+w*i/10+1,y+5,0xff142335);
        }
    }
    public static final class RankBadge {
        public static void draw(GuiGraphics g,int x,int y,String rank){
            int c=switch(rank){case "S","A"->0xffedb855;case "B","C"->0xff8adacf;default->0xffb6bed0;};
            card(g,x,y,15,12,c,0xff344965,INK);
            g.fill(x+2,y+11,x+13,y+13,c);
            g.fill(x+4,y+13,x+11,y+15,c);
            g.fill(x+6,y+15,x+9,y+16,c);
            g.fill(x+3,y+1,x+12,y+2,0x80fff2bd);
            g.drawCenteredString(Minecraft.getInstance().font,rank,x+7,y+3,c);
        }
    }
    public record RequirementChecklist(String[] lines){
        public void bind(Button b){
            for(String line:lines)if(line.startsWith("-")){
                b.active=false;
                b.setTooltip(Tooltip.create(Component.literal(line.substring(1))));
                break;
            }
        }
        public void draw(GuiGraphics g,int x,int y){
            for(String line:lines){
                boolean ok=line.startsWith("+");
                int tint=ok?0xff83e8af:0xffff8974;
                int width=Minecraft.getInstance().font.width(line.substring(1))+24;
                card(g,x-2,y-2,width,12,0xff344459,ok?0xff153939:0xff422630,INK);
                g.fill(x-2,y-2,x,y+10,tint);
                g.drawString(Minecraft.getInstance().font,(ok?"✔ ":"✘ ")+line.substring(1),x+2,y,tint);
                y+=12;
            }
        }
    }
    public static final class CoinAmountInput {
        final int x,y,w;
        final EditBox box;
        final boolean compact;
        final Button deposit,withdraw,currency;
        int type;
        final Consumer<AbstractWidget> add;
        final Consumer<String> send;
        public CoinAmountInput(int x,int y,int w,Consumer<String> send,Consumer<AbstractWidget> add){
            this(x,y,w,send,add,false);
        }
        CoinAmountInput(int x,int y,int w,Consumer<String> send,Consumer<AbstractWidget> add,boolean compact){
            this.compact=compact;
            int input=compact?31:37,quick=compact?51:78,main=compact?71:100;
            this.x=x;this.y=y;this.w=w;this.send=send;this.add=add;
            currency=button(0,input,54,"铜币 ▸",()->type=(type+1)%4);
            button(56,input,19,"-",()->set(amount()-1));
            box=new EditBox(Minecraft.getInstance().font,x+79,y+input+5,w-149,11,Component.literal("硬币数量"));
            box.setBordered(false);
            box.setMaxLength(10);
            box.setFilter(s->s.matches("[0-9]{0,10}")&&(s.isEmpty()||Long.parseLong(s)<=Integer.MAX_VALUE));
            box.setValue("1");
            add.accept(box);
            button(w-66,input,19,"+",()->set(amount()+1));
            button(w-45,input,45,"MAX",()->set(WalletView.count(type)));
            int q=w/4;
            button(0,quick,q-1,"全部存入",()->send.accept("depositAll"));
            button(q,quick,q-1,"取出一半",()->set(max()/2));
            button(2*q,quick,q-1,"最大可取",()->set(max()));
            button(3*q,quick,w-3*q,"零钱整兑",()->send.accept("convert"));
            deposit=button(0,main,w/2-1,"确认存入",()->run("deposit"));
            withdraw=button(w/2+1,main,w/2-1,"确认取出",()->run("withdraw"));
            deposit.setTooltip(Tooltip.create(Component.literal("存入所选硬币，数量须在持有范围内")));
            withdraw.setTooltip(Tooltip.create(Component.literal("按所选币种取出，金额须在存款范围内")));
        }
        private Button button(int dx,int dy,int width,String label,Runnable click){
            var b=new GoldButton(x+dx,y+dy,width,label,label.startsWith("确认")?Style.PRIMARY:Style.NORMAL,click);
            add.accept(b);return b;
        }
        private void run(String cmd){send.accept(cmd+" "+IDS.get(type)+" "+amount());}
        private long max(){return WalletView.state.balance()/unit(type);}
        private long amount(){return box.getValue().isEmpty()?0:Long.parseLong(box.getValue());}
        private void set(long amount){box.setValue(""+Math.max(0,Math.min(Integer.MAX_VALUE,amount)));}
        public void draw(GuiGraphics g,int mx,int my){
            var f=Minecraft.getInstance().font;
            long balance=WalletView.state.balance();
            currency.setMessage(Component.literal(new String[]{"铜","银","金","白金"}[type]+"币 ▸"));
            deposit.active=amount()>0&&amount()<=WalletView.count(type);
            withdraw.active=amount()>0&&amount()<=max();
            for(int i=0;i<2;i++){
                int a=x+i*(w/2+1),color=i==0?GOLD:TEAL;
                card(g,a,y,w/2-1,compact?29:31,color,i==0?0xff52402e:0xff18494e,INK);
                jewels(g,a,y,w/2-1,compact?29:31,color);
                g.fill(a+5,y+14,a+w/2-6,y+15,i==0?0xff83653d:0xff357472);
            }
            slot(g,x+76,y+(compact?31:37),w-143,18,box.isFocused());
            if(!compact)card(g,x,y+57,w,17,0xff364960,INK,0xff15293b);
            g.drawString(f,"公会账户存款",x+5,y+4,0xffcf72);
            g.drawString(f,f.plainSubstrByWidth(format(balance),w/2-8),x+5,y+17,0xffffff);
            g.drawString(f,"实体硬币",x+w/2+5,y+4,0x8be3cb);
            g.drawString(f,f.plainSubstrByWidth(WalletView.breakdown(),w/2-8),x+w/2+5,y+17,0xffffff);
            if(!compact)g.drawCenteredString(f,"= "+format(amount()*unit(type))+"   ·   持有 "+WalletView.count(type)+" 枚",x+w/2,y+61,0xabe5d8);
            if(my>=y&&my<y+31&&mx>=x&&mx<x+w)g.renderTooltip(f,Component.literal(mx<x+w/2?balance+" 铜":WalletView.breakdown()),mx,my);
        }
    }
    public static ResourceLocation companion(String id,int fallback){
        var texture=ResourceLocation.fromNamespaceAndPath("isekai_life","textures/entity/companions/"+id+".png");
        var resources=net.minecraft.client.Minecraft.getInstance().getResourceManager();
        if (resources.getResource(texture).isPresent()) return texture;
        var generic=ResourceLocation.fromNamespaceAndPath("isekai_life","textures/entity/companions/generic_"+Math.floorMod(id.hashCode(),4)+".png");
        return resources.getResource(generic).isPresent()?generic:ReceptionistScreen.art("outfit_lv"+fallback);
    }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(CompanionEntity.TYPE.get(),ctx->new HumanoidMobRenderer<CompanionEntity,HumanoidModel<CompanionEntity>>(
            ctx,new HumanoidModel<CompanionEntity>(ctx.bakeLayer(ModelLayers.PLAYER)){
                public void setupAnim(CompanionEntity n,float f,float a,float t,float yaw,float pitch){
                    super.setupAnim(n,f,a,t,yaw,pitch);
                    if(n.appearance().equals("mystery")&&n.tickCount%160<30){
                        rightArm.xRot=-2.35f;rightArm.yRot=-.45f;
                    }
                    if(n.appearance().equals("qishuang")){
                        rightArm.xRot=-1.3f-attackTime*.6f;
                        rightArm.yRot=-.22f;
                    }
                }
            },.4f){
            {
                addLayer(new net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<>(this,
                    new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                    new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),ctx.getModelManager()));
            }
            public ResourceLocation getTextureLocation(CompanionEntity c){
                var mc=net.minecraft.client.Minecraft.getInstance();
                if(c.appearance().equals("mystery")&&mc.getConnection()!=null){
                    var players=mc.getConnection().getOnlinePlayers().stream().sorted(java.util.Comparator.comparing(i->i.getProfile().getId())).toList();
                    if(!players.isEmpty())return players.get(Math.floorMod(c.getUUID().hashCode(),players.size())).getSkinLocation();
                }
                return companion(c.appearance(),c.skin());
            }
        });
        e.registerEntityRenderer(GuildReceptionistEntity.TYPE.get(),ctx->new HumanoidMobRenderer<GuildReceptionistEntity,HumanoidModel<GuildReceptionistEntity>>(
            ctx,new HumanoidModel<GuildReceptionistEntity>(ctx.bakeLayer(ModelLayers.PLAYER)){
                public void setupAnim(GuildReceptionistEntity n,float f,float a,float t,float yaw,float pitch){
                    super.setupAnim(n,f,a,t,yaw,pitch);
                    rightArm.xRot=-1.1f;
                    leftArm.xRot=-1.15f+.18f*(float)Math.sin(t*.16);
                    if(n.stampTicks>0)rightArm.xRot=-.7f-1.8f*(float)Math.sin(n.stampTicks*Math.PI/16);
                    else if(n.tickCount%120<32&&n.level().getNearestPlayer(n,6)!=null){
                        leftArm.xRot=-2.6f;
                        leftArm.zRot=.4f+.35f*((n.tickCount/4)%4);
                    }
                }
            },.4f){
                public ResourceLocation getTextureLocation(GuildReceptionistEntity npc){return ReceptionistScreen.art("outfit_lv"+npc.outfit());}
            });
    }
}
