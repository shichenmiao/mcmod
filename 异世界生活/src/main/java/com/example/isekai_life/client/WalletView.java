package com.example.isekai_life.client;
import com.example.isekai_life.network.SyncWalletPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import static com.example.isekai_life.guild.currency.IsekaiCurrency.*;

public final class WalletView {
    public static SyncWalletPacket state=new SyncWalletPacket(0,0,0,false,"F");
    private static int until;
    private static long delta;
    public static void receive(SyncWalletPacket packet){
        state=packet;
        var player=Minecraft.getInstance().player;
        if(packet.delta()!=0&&player!=null){
            delta=packet.delta();
            until=player.tickCount+50;
        }
    }
    public static long cash(){
        long value=0;
        for(int i=0;i<4;i++)value+=unit(i)*count(i);
        return value;
    }
    public static int count(int i){
        var p=Minecraft.getInstance().player;
        return p==null?0:p.getInventory().countItem(coin(i));
    }
    public static String breakdown(){
        return "白金×"+count(3)+" 金×"+count(2)+" 银×"+count(1)+" 铜×"+count(0);
    }
    public static void tooltip(java.util.List<Component> out){
        var oath=ClientBerserkerData.getOath();
        var job=ClientProfessionData.getProfession();
        out.add(Component.literal("§6"+state.rank()+"  §f"+(oath.isReal()?oath.displayName().getString():"未刻印")+" · "+(job.isReal()?job.displayName().getString():"无副职业")));
        out.add(Component.literal("§b存款  "+format(state.balance())));
    }
    static void inventory(net.minecraftforge.client.event.ScreenEvent.Render.Post e){
        if(!(e.getScreen() instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen inv))return;
        var g=e.getGuiGraphics();
        var f=Minecraft.getInstance().font;
        int x=inv.getGuiLeft()+inv.getXSize()+4,y=inv.getGuiTop();
        int w=Math.min(128,inv.width-x-2);
        if(w<60){x=inv.getGuiLeft();y=Math.max(0,y-29);w=176;}
        g.fill(x,y,x+w,y+27,0xee192334);
        g.fill(x,y,x+2,y+27,0xffe4b653);
        g.drawString(f,f.plainSubstrByWidth("存 "+format(state.balance()),w-6),x+4,y+3,0xffdf91);
        g.drawString(f,f.plainSubstrByWidth("币 "+format(cash()),w-6),x+4,y+15,0x99eadf);
        if(e.getMouseX()>=x&&e.getMouseX()<x+w&&e.getMouseY()>=y&&e.getMouseY()<y+27)
            g.renderComponentTooltip(f,java.util.List.of(Component.literal("存款 "+format(state.balance())+" · "+state.balance()+" 铜"),Component.literal(breakdown())),e.getMouseX(),e.getMouseY());
    }
    static void hud(net.minecraftforge.client.event.RenderGuiEvent.Post e){
        var mc=Minecraft.getInstance();
        if(mc.player==null||mc.options.hideGui)return;
        int left=until-mc.player.tickCount;
        if(left<=0||left>=50)return;
        int alpha=Math.min(255,Math.min(left,50-left)*38);
        var text=(delta>0?"+":"-")+format(Math.abs(delta));
        e.getGuiGraphics().drawCenteredString(mc.font,text,e.getWindow().getGuiScaledWidth()/2,
            e.getWindow().getGuiScaledHeight()-64,(alpha<<24)|(delta>0?0x65f7a7:0xffc755));
    }
}
