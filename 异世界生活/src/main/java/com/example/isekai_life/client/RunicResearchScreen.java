package com.example.isekai_life.client;

import com.example.isekai_life.enchanting.*;
import com.example.isekai_life.network.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static com.example.isekai_life.network.RunicResearchPacket.Action.*;
import static com.example.isekai_life.enchanting.WeaponAffixHelper.*;

import java.util.List;
import com.example.isekai_life.item.ItemInscriptionTome;
import static com.example.isekai_life.client.RunicUiTheme.*;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RunicResearchScreen extends AbstractContainerScreen<RunicResearchMenu> {
    private int scroll;
    private List<Component> tips;
    private final Inventory inventory;
    public RunicResearchScreen(RunicResearchMenu menu,Inventory inv,Component name) {
        super(menu,inv,name);
        inventory=inv;
        imageWidth=306;
        imageHeight=230;
    }
    @SubscribeEvent public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) {
        e.enqueueWork(()->net.minecraft.client.gui.screens.MenuScreens.register(RunicEnchantMenu.RESEARCH.get(),RunicResearchScreen::new));
    }
    private void send(RunicResearchPacket.Action action,int index) {
        NetworkHandler.sendToServer(new RunicResearchPacket(menu.containerId,action,index));
    }

    private record State(List<AffixInstance> entries, int index, AffixInstance entry, int cap,
                         int max, int base, String xpError, String materialError, String expandError) {}

    private State state() {
        var entries=free(menu.book());
        scroll=Math.max(0,Math.min(scroll,entries.size()-5));
        int i=menu.selected.get(),cap=capacity(menu.book());
        var a=i>=0 && i<entries.size()?entries.get(i):null;
        int max=a==null?0:AffixRegistry.maxLevel(a.affixId());
        var mat=menu.getSlot(1).getItem();
        var cost=menu.getSlot(2).getItem();
        int base=mat.is(Items.ENCHANTED_BOOK)?50:mat.getItem() instanceof ItemInscriptionTome?80:0;
        String book=RunicResearchMenu.modern(menu.book())?null:"请放入新版铭文手札";
        String reason=book!=null?book:a==null?"请选择手札中的词条":max<=0 || a.level()>=max?"该词条已达上限":null;
        String xp=reason!=null?reason:inventory.player.experienceLevel<1?"需要至少 1 级经验":null;
        String material=reason;
        if (reason==null) {
            if (base==0) material="请在素材槽放入附魔书或另一本手札";
            else if (base==80 && free(mat).stream().noneMatch(d->d.affixId().equals(a.affixId()) && d.level()<=a.level()))
                material="需要同名且等级不高于目标的词条";
        }
        String expand=book!=null?book:cap>=12?"手札容量已达上限":
                cap<8?cost.is(Items.GOLD_INGOT) && cost.getCount()>=2?null:"扩容槽需要 2 个金锭":
                cost.is(Items.DIAMOND)?null:"扩容槽需要 1 颗钻石";
        return new State(entries,i,a,cap,max,base,xp,material,expand);
    }

    private String value(double n) { return String.format(java.util.Locale.ROOT,"%.1f",n); }

    private void hint(String s) { tips=List.of(Component.literal(s)); }

    @Override public void render(GuiGraphics g,int x,int y,float t) {
        renderBackground(g);
        tips=null;
        super.render(g,x,y,t);
        if (tips!=null) g.renderComponentTooltip(font,tips,x,y);
        else renderTooltip(g,x,y);
    }

    @Override protected void renderLabels(GuiGraphics g,int x,int y) {}

    @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my) {
        g.pose().pushPose();
        g.pose().translate(leftPos,topPos,0);
        var u=new RunicUiTheme(g,font,mx-leftPos,my-topPos);
        u.frame(imageWidth,imageHeight,menu.slots,"▤","✦","+");
        for (int i=0;i<3;i++) u.mid(new String[]{"手札","素材","扩容"}[i],7,9+40*i,23,GOLD);
        State s=state();
        u.paper(36,7,103,135,true);
        u.mid("铭文目录  "+s.entries.size()+"/"+s.cap,45,12,88,INK);
        g.fill(45,22,133,23,0xff94683a);
        if (s.entries.isEmpty()) u.mid(s.cap==0?"等待手札":"尚未收录铭文",45,72,88,INK);
        for (int i=0;i<5 && scroll+i<s.entries.size();i++) {
            var a=s.entries.get(i+scroll);
            int b=24+i*23,level=AffixRegistry.maxLevel(a.affixId());
            boolean selected=i+scroll==s.index,hover=u.over(44,b,88,22),full=level<=0 || a.level()>=level;
            if (hover || selected) u.panel(44,b,88,22,selected?0xff975220:BRASS,0xffffefbc,selected?0xffefbb59:0xffe6c58d);
            if (selected) g.fill(44,b,47,b+22,0xffa65b17);
            u.label(a.label().getString(),49,b+1,full?59:80,INK,false);
            if (full) {
                g.fill(109,b+1,130,b+10,0xff7b491d);
                u.mid("MAX",110,b+1,19,0xffffdf86);
            }
            u.label(a.description().getString(),49,b+10,80,0xff634128,false);
            g.fill(49,b+19,129,b+22,0xff785938);
            int pixels=full?80:(int)Math.max(0,Math.min(80,.8*a.researchProgress()));
            if (pixels>0) g.fillGradient(49,b+19,49+pixels,b+22,full?GOLD:TEAL,full?0xffa06319:0xff11605a);
            if (hover) tips=List.of(a.label(),a.details());
        }
        u.scroll(133,24,114,scroll,5,s.entries.size());
        u.panel(141,7,158,135,BRASS,BLUE,NIGHT);
        if (s.entry!=null) preview(u,s);
        else u.mid("放入手札，选择要研究的铭文",147,47,146,GOLD);
        if (u.button("经验 · 1 级",146,95,72,17,s.xpError==null))
            hint(s.xpError!=null?s.xpError:"消耗 1 级经验，基础进度 20");
        if (u.button(s.base==80?"同名词条":"附魔书",221,95,72,17,s.materialError==null))
            hint(s.materialError!=null?s.materialError:s.base==80?"消耗首条符合条件的同名词条，基础进度 80":"消耗一本附魔书，基础进度 50");
        if (u.button(s.cap==0?"手札扩容":s.cap>=12?"容量已满":s.cap<8?"扩容至 8 · 金锭 ×2":"扩容至 12 · 钻石 ×1",
                146,117,147,19,s.expandError==null))
            hint(s.expandError!=null?s.expandError:"消耗扩容材料，永久增加手札容量");
        if (u.card(8,155,52,"研究指南","滚轮浏览"))
            hint("滚轮浏览目录，点击选择。素材槽可放附魔书或第二本手札。同名词条等级须不高于目标。");
        if (u.card(240,155,58,"研究效率",menu.study.get()==1?"精研":"普通"))
            hint("手札收录越多，研究越慢。精研提高 50% 收益。进度满 100 升级，余量保留。");
        g.pose().popPose();
    }

    private void preview(RunicUiTheme u,State s) {
        var a=s.entry;
        boolean full=s.max<=0 || a.level()>=s.max,study=menu.study.get()==1;
        var next=full?null:AffixRegistry.at(a.affixId(),a.level()+1,0);
        u.label(a.label().getString(),147,13,98,GOLD,false);
        u.panel(247,10,46,14,BRASS,0xff57432f,NIGHT);
        u.mid(full?"MAX":a.level()+" / "+s.max,249,13,42,GOLD);
        u.panel(146,26,147,26,RIM,NIGHT,0xff182639);
        String future=full?"已达上限":next==null?"暂无预览":next.description().getString();
        u.label("当前  "+a.description().getString(),150,29,139,PALE,false);
        u.label("→  "+future,150,41,139,TEAL,false);
        if (u.over(146,10,147,42)) tips=List.of(a.label(),a.details(),Component.literal("→ "+future));
        double factor=RunicResearch.progress(1,s.entries.size(),study);
        boolean xp=u.over(146,95,72,17) || s.base==0;
        double gain=full?0:xp?factor*20:s.materialError==null?factor*s.base:0;
        u.mid("效率 "+value(factor*100)+"%   ·   "+(study?"精研":"普通"),147,55,145,GOLD);
        u.label(full?"MAX":value(a.researchProgress())+" / 100",147,68,78,TEAL,false);
        if (!full) u.mid((xp?"经验":"素材")+" +"+value(gain),226,68,67,GOLD);
        u.bar(146,80,147,10,full?100:a.researchProgress(),gain);
    }

    @Override public boolean mouseScrolled(double x,double y,double d) {
        scroll=Math.max(0,Math.min(scroll-(int)Math.signum(d),free(menu.book()).size()-5));
        return true;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        double x=mx-leftPos,y=my-topPos;
        if (menu.getCarried().isEmpty() && button==0) {
            State s=state();
            if (inside(x,y,44,24,88,115)) {
                int i=scroll+(int)(y-24)/23;
                if (i<s.entries.size() && (int)(y-24)%23<22) send(SELECT_ENTRY,i);
            } else if (inside(x,y,146,95,72,17)) {
                if (s.xpError==null) send(RESEARCH_XP,s.index);
            } else if (inside(x,y,221,95,72,17)) {
                if (s.materialError==null) send(s.base==50?RESEARCH_BOOK:RESEARCH_DONOR,s.index);
            } else if (inside(x,y,146,117,147,19)) {
                if (s.expandError==null) send(EXPAND_TOME,s.index);
            } else return super.mouseClicked(mx,my,button);
            return true;
        }
        return super.mouseClicked(mx,my,button);
    }
}
