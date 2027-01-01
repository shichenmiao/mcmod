package com.example.isekai_life.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.example.isekai_life.client.gui.GuildRenderers.CoinAmountInput;
import com.example.isekai_life.client.gui.GuildUiTheme;
import com.example.isekai_life.network.*;
import java.util.*;
import java.util.function.Supplier;

public abstract class AdventurerCredentialScreen extends Screen {
    public static final int TAB_PROFILE = 0;
    public static final int TAB_OATH = 1;
    public static final int TAB_PROFESSION = 2;
    public static final int TAB_VAULT = 3;

    private static final List<ICredentialTab> tabs=new ArrayList<>();
    private record Tab(String label,Supplier<AdventurerCredentialScreen> factory) implements ICredentialTab {
        public AdventurerCredentialScreen create(){return factory.get();}
    }
    static {
        register(new Tab("◆ 角色信息",PlayerProfileScreen::new));
        register(new Tab("⚔ 血誓与技能",BloodOathScreen::new));
        register(new Tab("✦ 副职业与天赋",ProfessionScreen::new));
        register(new Tab("◈ 远程金库",Vault::new));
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
        y=Math.max(2,y);
        int visible=Math.min(tabs.size(),Math.max(1,(width-38)/88));
        if(first<0||first%visible!=0)first=current/visible*visible;
        int start=width/2-visible*44;
        for(int i=0;i<visible&&first+i<tabs.size();i++){
            int id=first+i;
            addRenderableWidget(new GuildUiTheme.GoldButton(start+88*i,y,87,17,
                Component.literal(tabs.get(id).label()),
                current==id?GuildUiTheme.Style.SELECTED:GuildUiTheme.Style.NORMAL,
                ()->open(id)));
        }
        if(first>0)addRenderableWidget(new GuildUiTheme.GoldButton(start-18,y,17,17,
            Component.literal("<"),GuildUiTheme.Style.NORMAL,()->{first-=visible;rebuildWidgets();}));
        if(first+visible<tabs.size())addRenderableWidget(new GuildUiTheme.GoldButton(start+visible*88,y,17,17,
            Component.literal(">"),GuildUiTheme.Style.NORMAL,()->{first+=visible;rebuildWidgets();}));
    }
    public boolean isPauseScreen(){return false;}
    private static class Vault extends AdventurerCredentialScreen {
        int x,y,w;
        CoinAmountInput input;
        GuildUiTheme.GoldButton auto;
        Vault(){super(Component.literal("冒险者凭证 · 远程金库"),TAB_VAULT);}
        void send(String request){NetworkHandler.sendToServer(new RemoteBankActionPacket(request));}
        protected void init(){
            w=Math.min(width-24,400);
            x=(width-w)/2;
            y=height/2-82;
            navigation(y-22);
            input=null;
            if(WalletView.state.guildLevel()<3)return;
            auto=addRenderableWidget(new GuildUiTheme.GoldButton(x+w-128,y+5,124,17,Component.empty(),
                WalletView.state.autoDeposit()?GuildUiTheme.Style.PRIMARY:GuildUiTheme.Style.NORMAL,
                ()->send("auto")));
            input=new CoinAmountInput(x+6,y+29,w-12,this::send,b->addRenderableWidget(b));
        }
        public void tick(){
            if((input!=null)!=(WalletView.state.guildLevel()>=3))rebuildWidgets();
        }
        public void render(GuiGraphics g,int mx,int my,float partial){
            renderBackground(g);
            GuildUiTheme.frame(g,x,y,w,168);
            g.drawString(font,title,x+10,y+9,GuildUiTheme.GOLD);
            if(input==null){
                GuildUiTheme.slot(g,x+8,y+28,w-16,130,false);
                g.drawCenteredString(font,"◆ 需要所属公会大厅达到 Lv.3 解锁",width/2,y+85,GuildUiTheme.MUTED);
            }else{
                boolean autoOn=WalletView.state.autoDeposit();
                auto.setStyle(autoOn?GuildUiTheme.Style.PRIMARY:GuildUiTheme.Style.NORMAL);
                auto.setMessage(Component.literal("委托赏金直入账户 · "+(autoOn?"开":"关")));
                input.draw(g,mx,my);
            }
            super.render(g,mx,my,partial);
        }
    }
}
