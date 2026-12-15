package com.example.isekai_life.client;

import com.example.isekai_life.network.*;
import com.example.isekai_life.client.gui.GuildRenderers;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import static net.minecraft.world.entity.ai.attributes.Attributes.*;

public final class PlayerProfileScreen extends AdventurerCredentialScreen {
    public static SyncProfilePacket state;
    private int x,y,w;
    private boolean requested;
    private static final int GOLD=0xffda86;

    public PlayerProfileScreen() { super(Component.literal("冒险者档案"),3); }
    @Override protected void init() {
        w=Math.min(220,(width-18)/2);
        x=width/2-w-2;
        y=height/2-89;
        navigation(y-21);
        if (!requested) {
            requested=true;
            state=null;
            NetworkHandler.sendToServer(new RequestProfilePacket());
        }
    }
    private static String num(double n) { return String.format(java.util.Locale.ROOT,"%.2f",n).replaceFirst("[.]?0+$",""); }
    private void row(GuiGraphics g,int side,int i,String s) {
        int left=x+side*(w+4)+7, top=y+8+i*14;
        g.drawString(font,font.plainSubstrByWidth(s,w-13),left,top,i==0?GOLD:0xd9ecf3);
    }
    private void bar(GuiGraphics g,int side,int i,int n,int total) {
        int left=x+side*(w+4)+7, top=y+5+i*14;
        g.fill(left,top,left+w-14,top+4,0xff0e1621);
        g.fill(left,top,left+(int)((w-14)*Math.max(0,Math.min(1,n/(double)Math.max(1,total)))),top+4,0xff63ceba);
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        for (int a:new int[]{x,x+w+4}) {
            g.fill(a,y,a+w,y+196,0xffc49b64);
            g.fill(a+1,y+1,a+w-1,y+195,0xff192334);
        }
        var p=minecraft.player;
        if (p==null) return;
        row(g,0,0,"战斗属性");
        row(g,0,1,"生命  "+num(p.getHealth())+" / "+num(p.getMaxHealth()));
        row(g,0,2,"护甲  "+p.getArmorValue()+"    韧性  "+num(p.getAttributeValue(ARMOR_TOUGHNESS)));
        row(g,0,3,"攻击  "+num(p.getAttributeValue(ATTACK_DAMAGE))+"    攻速  "+num(p.getAttributeValue(ATTACK_SPEED)));
        row(g,0,4,"移速  "+num(p.getAttributeValue(MOVEMENT_SPEED))+"    抗击退  "+num(100*p.getAttributeValue(KNOCKBACK_RESISTANCE))+"%");
        row(g,0,5,"幸运  "+num(p.getAttributeValue(LUCK))+"    经验 Lv."+p.experienceLevel);
        var oath=ClientBerserkerData.getOath();
        row(g,0,7,oath.displayName().getString()+" · 技能点 "+ClientBerserkerData.getPoints());
        row(g,0,8,switch(oath) {
            case BERSERKER -> "血池 "+num(ClientBerserkerData.getPool())+"/"+num(ClientBerserkerData.getCap());
            case ASSASSIN -> "影点 "+ClientAssassinComboData.getShadowPoints();
            case SWORDSMAN -> "盾势 "+ClientSwordsmanData.getShieldStacks()+" · 剑势 "+ClientSwordsmanData.getBladeStacks();
            case RANGER -> "陷阱 "+ClientRangerData.getActiveTrapCount();
            default -> "";
        });
        var job=ClientProfessionData.getProfession();
        row(g,0,10,job.displayName().getString()+(job.isReal()?" · Lv."+ClientProfessionData.getLevel():""));
        if (job.isReal()) {
            int floor=ClientProfessionData.getFloorXp(), end=ClientProfessionData.getCeilXp(), xp=ClientProfessionData.getXp();
            row(g,0,11,"熟练度 "+xp+(end>floor?" / "+end:" · 已满级"));
            bar(g,0,12,end>floor?xp-floor:1,end>floor?end-floor:1);
        }
        row(g,1,0,"冒险者公会档案");
        var d=state;
        if (d!=null) {
            int rank=Math.max(0,"FEDCBAS".indexOf(d.rank()));
            GuildRenderers.RankBadge.draw(g,x+2*w-24,y+5,d.rank());
            row(g,1,1,"完成 "+d.completed()+" 单 · "+(rank==0?"需 E 级考核":rank==6?"最高评级":"晋升还需 "+Math.max(0,rank*5-d.completed())+" 单"));
            if (rank>0) bar(g,1,2,rank==6?5:d.completed()-(rank-1)*5,5);
            row(g,1,3,"声望 "+d.reputation()+" · 前台好感 "+d.friendship()+"/100");
            if (d.joined()) {
                String role=switch(d.role()) {case "LEADER"->"会长";case "OFFICER"->"管理";default->"成员";};
                row(g,1,4,role+" · 大厅 "+d.guildLevel()+"  宿舍 "+d.dormLevel());
                row(g,1,5,"筹备池锻钢 "+d.poolSteel());
            } else row(g,1,4,"尚未加入冒险者协会");
            row(g,1,6,"同伴 "+d.companionCount()+" · 外派 "+d.dispatchCount());
            row(g,1,7,"已击败首领 "+d.defeatedBossCount());
            row(g,1,9,"存款 "+IsekaiCurrency.format(d.balance()));
            row(g,1,10,"随身 "+IsekaiCurrency.format(WalletView.cash()));
            String[] coins=WalletView.breakdown().split(" ");
            row(g,1,11,coins[0]+"  "+coins[1]);
            row(g,1,12,coins[2]+"  "+coins[3]);
        } else row(g,1,1,"正在同步…");
        super.render(g,mx,my,dt);
    }
}
