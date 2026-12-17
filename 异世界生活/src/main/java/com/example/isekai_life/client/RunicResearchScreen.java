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

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RunicResearchScreen extends AbstractContainerScreen<RunicResearchMenu> {
    private int scroll;
    private static final int GOLD=0xffedca89, TEAL=0xff74e1ce, INK=0xff3b271b;
    public RunicResearchScreen(RunicResearchMenu menu,Inventory inv,Component name) {
        super(menu,inv,name);
        imageWidth=306;
        imageHeight=230;
    }
    @SubscribeEvent public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) {
        e.enqueueWork(()->net.minecraft.client.gui.screens.MenuScreens.register(RunicEnchantMenu.RESEARCH.get(),RunicResearchScreen::new));
    }
    private void send(RunicResearchPacket.Action action,int index) {
        NetworkHandler.sendToServer(new RunicResearchPacket(menu.containerId,action,index));
    }
    private void line(GuiGraphics g,String text,int x,int y,int w,int c) {
        float factor=Math.max(.72f,Math.min(1f,(float)w/Math.max(1,font.width(text))));
        g.pose().pushPose();
        g.pose().translate(x,y,0);
        g.pose().scale(factor,factor,1);
        g.drawString(font,font.plainSubstrByWidth(text,(int)(w/factor)),0,0,c,false);
        g.pose().popPose();
    }
    private String value(double n) { return String.format(java.util.Locale.ROOT,"%.1f",n); }
    @Override public void render(GuiGraphics g,int x,int y,float t) {
        renderBackground(g);
        super.render(g,x,y,t);
        int px=x-leftPos,py=y-topPos;
        var entries=free(menu.book());
        int i=scroll+(py-24)/23;
        if (px>=39 && px<137 && py>=24 && py<139 && i<entries.size()) {
            var entry=entries.get(i);
            g.renderComponentTooltip(font,java.util.List.of(entry.label(),entry.details()),x,y);
        } else renderTooltip(g,x,y);
    }
    @Override protected void renderLabels(GuiGraphics g,int x,int y) {}
    @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my) {
        g.pose().pushPose();
        g.pose().translate(leftPos,topPos,0);
        g.fill(0,0,306,230,GOLD);
        g.fill(1,1,305,229,0xff1b202a);
        g.fill(4,4,302,145,0xff543829);
        g.fill(37,7,139,142,0xffdfc390);
        g.fill(141,7,299,142,0xff262d38);
        for (var s:menu.slots) {
            g.fill(s.x-1,s.y-1,s.x+17,s.y+17,0xff887154);
            g.fill(s.x,s.y,s.x+16,s.y+16,0xff171921);
        }
        for (int i=0;i<3;i++) line(g,new String[]{"手札","素材","扩容"}[i],8,9+40*i,29,GOLD);
        var list=free(menu.book());
        int cap=capacity(menu.book()), selected=menu.selected.get();
        line(g,"铭文研究  "+list.size()+"/"+cap,43,12,94,INK);
        scroll=Math.min(scroll,Math.max(0,list.size()-5));
        for (int i=0;i<5 && scroll+i<list.size();i++) {
            var a=list.get(i+scroll);
            int y=24+i*23;
            if (i+scroll==selected) g.fill(39,y,137,y+22,0xfff8e1ad);
            line(g,a.label().getString(),43,y+1,91,INK);
            line(g,a.description().getString(),43,y+10,91,0xff66452e);
            g.fill(43,y+20,133,y+22,0xff8f7152);
            g.fill(43,y+20,43+(int)(.9*a.researchProgress()),y+22,0xff167464);
        }
        var mat=menu.getSlot(1).getItem();
        int base=mat.is(Items.ENCHANTED_BOOK)?50:mat.isEmpty()?0:80;
        if (selected>=0 && selected<list.size()) {
            var a=list.get(selected);
            int maxLv = AffixRegistry.maxLevel(a.affixId());
            boolean max = maxLv <= 0 || a.level() >= maxLv;
            double factor=RunicResearch.progress(1,list.size(),menu.study.get()==1);
            boolean previewMaterial=base!=0 && !(my-topPos>=95 && my-topPos<112 && mx-leftPos<220);
            boolean compatible=base!=80 || free(mat).stream().anyMatch(d->d.affixId().equals(a.affixId()) && d.level()<=a.level());
            double gain=max?0:factor*(previewMaterial?(compatible?base:0):20);
            line(g,a.label().getString()+"  /  上限 "+Math.max(1, maxLv),147,13,147,GOLD);
            line(g,a.description().getString(),147,27,147,0xffe2e7ea);
            if (!max) {
                var next = AffixRegistry.at(a.affixId(), a.level() + 1, 0);
                line(g,next!=null?"→ "+next.description().getString():"已满级",147,40,147,TEAL);
            } else line(g,"已满级",147,40,147,TEAL);
            line(g,previewMaterial && !compatible?"缺少同名低阶词条":"效率 "+value(factor*100)+"%  ·  "+(menu.study.get()==1?"精研":"普通"),147,55,148,GOLD);
            line(g,value(a.researchProgress())+" / 100    +"+value(gain),147,69,147,TEAL);
            g.fill(148,82,292,88,0xff131922);
            g.fill(148,82,148+(int)(1.44*Math.min(100,a.researchProgress()+gain)),88,0xffa78447);
            g.fill(148,82,148+(int)(1.44*a.researchProgress()),88,0xff49bcac);
        } else line(g,"放入手札，选择要研究的铭文",148,36,147,GOLD);
        for (int i=0;i<2;i++) {
            int x=146+75*i;
            g.fill(x,95,x+72,112,0xff425260);
            line(g,i==0?"经验 · 1 级":base==80?"同名词条":"附魔书",x+6,99,65,GOLD);
        }
        g.fill(146,117,293,136,0xff60503a);
        line(g,menu.book().isEmpty()?"放入手札后可扩容":cap>=12?"容量已满":cap<8?"扩容至 8 · 金锭 ×2":"扩容至 12 · 钻石 ×1",153,122,137,GOLD);
        line(g,"滚轮浏览",9,160,56,GOLD);
        line(g,"重复词条",9,180,56,TEAL);
        line(g,"等级须不",9,193,56,TEAL);
        line(g,"高于目标",9,206,56,TEAL);
        g.pose().popPose();
    }
    @Override public boolean mouseScrolled(double x,double y,double d) {
        scroll=Math.max(0,Math.min(scroll-(int)Math.signum(d),free(menu.book()).size()-5));
        return true;
    }
    @Override public boolean mouseClicked(double mx,double my,int button) {
        int x=(int)mx-leftPos,y=(int)my-topPos;
        if (menu.getCarried().isEmpty() && button==0) {
            int i=menu.selected.get();
            if (x>=39 && x<137 && y>=24 && y<139) { send(SELECT_ENTRY,scroll+(y-24)/23); return true; }
            if (x>=146 && x<293 && y>=95 && y<112) {
                send(x<220?RESEARCH_XP:menu.getSlot(1).getItem().is(Items.ENCHANTED_BOOK)?RESEARCH_BOOK:RESEARCH_DONOR,i);
                return true;
            }
            if (x>=146 && x<293 && y>=117 && y<136) { send(EXPAND_TOME,i); return true; }
        }
        return super.mouseClicked(mx,my,button);
    }
}
