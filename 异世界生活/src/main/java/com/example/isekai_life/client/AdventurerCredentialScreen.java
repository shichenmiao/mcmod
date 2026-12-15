package com.example.isekai_life.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.example.isekai_life.client.gui.GuildRenderers.CoinAmountInput;
import com.example.isekai_life.network.*;
import java.util.*;
import java.util.function.Supplier;

public abstract class AdventurerCredentialScreen extends Screen {
    private static final List<ICredentialTab> tabs=new ArrayList<>();
    private record Tab(String label,Supplier<AdventurerCredentialScreen> factory) implements ICredentialTab {
        public AdventurerCredentialScreen create(){return factory.get();}
    }
    static {
        register(new Tab("⚔ 血誓与技能",BloodOathScreen::new));
        register(new Tab("✦ 副职业与天赋",ProfessionScreen::new));
        register(new Tab("◆ 远程金库",Vault::new));
        register(new Tab("◆ 冒险者档案",PlayerProfileScreen::new));
    }
    public static void register(ICredentialTab tab){tabs.add(Objects.requireNonNull(tab));}
    public static void open(int index){
        var screen=tabs.get(index).create();
        screen.current=index;
        Minecraft.getInstance().setScreen(screen);
    }
    private int current,first=-1;
    protected AdventurerCredentialScreen(Component title,int index){super(title);current=index;}
    protected void navigation(int y){
        int visible=Math.min(tabs.size(),Math.max(1,(width-38)/88));
        if(first<0||first%visible!=0)first=current/visible*visible;
        int start=width/2-visible*44;
        for(int i=0;i<visible&&first+i<tabs.size();i++){
            int id=first+i;
            addRenderableWidget(Button.builder(Component.literal((current==id?"§6":"")+tabs.get(id).label()),b->open(id))
                .bounds(start+88*i,y,87,17).build());
        }
        if(first>0)addRenderableWidget(Button.builder(Component.literal("<"),b->{first-=visible;rebuildWidgets();}).bounds(start-18,y,17,17).build());
        if(first+visible<tabs.size())addRenderableWidget(Button.builder(Component.literal(">"),b->{first+=visible;rebuildWidgets();}).bounds(start+visible*88,y,17,17).build());
    }
    public boolean isPauseScreen(){return false;}
    private static class Vault extends AdventurerCredentialScreen {
        int x,y,w;
        CoinAmountInput input;
        Button auto;
        Vault(){super(Component.literal("冒险者凭证 · 远程金库"),2);}
        void send(String request){NetworkHandler.sendToServer(new RemoteBankActionPacket(request));}
        protected void init(){
            w=Math.min(width-24,400);
            x=(width-w)/2;
            y=height/2-82;
            navigation(y-20);
            input=null;
            if(WalletView.state.guildLevel()<3)return;
            auto=addRenderableWidget(Button.builder(Component.empty(),b->send("auto")).bounds(x+w-128,y+5,124,17).build());
            input=new CoinAmountInput(x+6,y+29,w-12,this::send,b->addRenderableWidget(b));
        }
        public void tick(){
            if((input!=null)!=(WalletView.state.guildLevel()>=3))rebuildWidgets();
        }
        public void render(GuiGraphics g,int mx,int my,float partial){
            renderBackground(g);
            g.fill(x,y,x+w,y+164,0xffc49b64);
            g.fill(x+1,y+1,x+w-1,y+163,0xff192334);
            g.drawString(font,title,x+8,y+9,0xffda86);
            if(input==null){
                g.fill(x+5,y+26,x+w-5,y+159,0xaa090e16);
                g.drawCenteredString(font,"◆ 需要所属公会大厅达到 Lv.3 解锁",width/2,y+84,0xd6c59b);
            }else{
                auto.setMessage(Component.literal("委托赏金直入账户 "+(WalletView.state.autoDeposit()?"§a开":"关")));
                input.draw(g,mx,my);
            }
            super.render(g,mx,my,partial);
        }
    }
}
