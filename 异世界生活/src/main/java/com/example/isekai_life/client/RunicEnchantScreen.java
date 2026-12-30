package com.example.isekai_life.client;

import com.example.isekai_life.enchanting.*;
import com.example.isekai_life.item.*;
import com.example.isekai_life.network.*;
import com.mojang.math.Axis;
import java.util.*;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static com.example.isekai_life.enchanting.WeaponAffixHelper.*;
import static com.example.isekai_life.network.RunicActionPacket.Action.*;

import static com.example.isekai_life.client.RunicUiTheme.*;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RunicEnchantScreen extends AbstractContainerScreen<RunicEnchantMenu> {
    private int listLeft=186;
    private static final int[] COLORS={0x68e8d8,0xffbf65,0xd49cff};
    private final Inventory inventory;
    private boolean workshop, expanded;
    private int focus=-1, scroll, chip=-1;
    private long strike, last;
    private float zoom, pan, slide, rise;
    private Component tip, effect;
    private record Source(int origin,int index,AffixInstance entry,String kind) {}
    private Source drag;

    public RunicEnchantScreen(RunicEnchantMenu menu,Inventory inv,Component title) {
        super(menu,inv,title);
        inventory=inv;
        imageWidth=294;
        imageHeight=226;
    }

    @SubscribeEvent public static void setup(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent e) {
        e.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(RunicEnchantMenu.TYPE.get(),RunicEnchantScreen::new));
    }

    private void send(RunicActionPacket.Action action,int index,int origin,int part) {
        NetworkHandler.CHANNEL.sendToServer(new RunicActionPacket(menu.containerId,action,index,origin,part));
    }

    private static AffixInstance boardReplacement(CompoundTag boardTag,String shortId) {
        if (boardTag==null) return null;
        String key=shortId.startsWith("isekai:")?shortId.substring("isekai:".length()):shortId;
        var replacement=read(boardTag.getCompound("ext_"+key));
        return replacement!=null?replacement:read(boardTag.getCompound("tcon_"+key));
    }

    @Override protected void renderLabels(GuiGraphics g,int x,int y) {}

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        tip=null;
        effect=null;
        super.render(g,mx,my,dt);
        if (drag!=null) {
            g.pose().pushPose();
            g.pose().translate(0,0,400);
            var u=new RunicUiTheme(g,font,mx,my);
            int a=Mth.clamp(mx+106>width?mx-104:mx+8,0,Math.max(0,width-96));
            int b=Mth.clamp(my-21,0,Math.max(0,height-18));
            for (var slot:menu.slots) if (slot.container==inventory && receiver(slot.getItem()))
                u.highlight(leftPos+slot.x-1,topPos+slot.y-1,18,18,TEAL);
            int color=badge(drag);
            u.panel(a,b,96,17,color,0xe039465b,0xd7101827);
            u.highlight(a,b,96,17,color);
            u.mid(drag.kind+" · "+drag.entry.label().getString(),a+4,b+4,88,color);
            g.pose().popPose();
        } else if (tip!=null && effect!=null) g.renderComponentTooltip(font,List.of(tip,effect),mx,my);
        else if (tip!=null) g.renderTooltip(font,tip,mx,my);
        else renderTooltip(g,mx,my);
    }

    @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my) {
        int x=mx-leftPos,y=my-topPos;
        g.pose().pushPose();
        g.pose().translate(leftPos,topPos,0);
        var u=new RunicUiTheme(g,font,x,y);
        u.frame(imageWidth,imageHeight,menu.slots,"⚔","⛏");
        u.mid("载体",7,13,23,GOLD);
        u.mid("刻凿",7,55,23,GOLD);
        u.panel(33,22,256,116,RIM,BLUE,NIGHT);
        for (int i=0;i<2;i++) {
            int a=37+i*85;
            boolean active=workshop==(i==1),hot=u.over(a,6,82,16);
            u.panel(a,6,82,17,active?GOLD:hot?BRASS:RIM,active?0xff50516a:hot?BLUE:NIGHT,active?BLUE:NIGHT);
            if (active) {
                g.fill(a+1,22,a+81,24,BLUE);
                g.fill(a+3,7,a+79,8,tint(GOLD,u.pulse));
                u.diamond(a+10,14,2,GOLD);
            }
            u.mid(i==0?"灵质挖掘":"部件铭刻",a+13,10,56,active || hot?GOLD:0xff9eacbf);
        }
        if (workshop) bench(u);
        else board(u);
        if (u.card(8,150,50,workshop?"铭刻":"破石",workshop?"拖至部位":"三击一凿"))
            tip=Component.literal(workshop?"点击武器展开，再选部位或宝石孔。滚轮浏览，拖入可覆盖并销毁旧铭刻或宝石。学会无损剥离钳后右键取回宝石。":"放入武器、宝石或手札和刻凿。每格第三击消耗 1 凿，同色四格全开获得铭文。武器累计最多挖出两条。");
        if (u.card(236,150,50,workshop?"提取":"共鸣",workshop?"原生词条":"六架显形"))
            tip=Component.literal(workshop?"将原生词条拖至背包中有余量的手札或空白宝石。提取不返还挖掘额度。":"距台两格摆书架，中间留空。1 架显示诗句，6 架显示剪影。雕纹书架内同名铭文可揭示矿脉。手持新版手札右击讲台可研究。");
        g.pose().popPose();
    }

    private String resetError() {
        if (menu.target().isEmpty()) return "请先放入载体";
        if (RunicEnchantMenu.full(menu.target())) return "挖掘额度或容量已满";
        return menu.getSlot(1).getItem().getCount()<4?"重置需要 4 个灵质刻凿":null;
    }

    private void board(RunicUiTheme u) {
        var g=u.g;
        var h=menu.hints;
        var target=menu.target();
        String error=resetError();
        if (u.button("重置 · 4 凿",211,6,76,16,error==null))
            tip=Component.literal(error!=null?error:"立即重置盘面，保留已获词条，不返还挖掘额度");
        u.paper(38,27,104,106,false);
        int shelves=h.get(34);
        u.mid("书架共鸣  "+shelves+" / 6",43,35,94,INK);
        for (int i=0;i<6;i++) g.fill(46+i*15,47,59+i*15,49,i<shelves?0xff19746b:0xff986e42);
        if (target.isEmpty()) u.mid("放入武器或载体",43,66,94,INK);
        else if (RunicEnchantMenu.full(target) && target.getTagElement(BOARD)==null) u.mid("容量已满",43,66,94,INK);
        else if (shelves==0) u.mid("附近缺少书架",43,66,94,INK);
        else for (int i=0;i<3;i++) {
            int id=h.get(30+i);
            if (id<=0 || id>AffixCatalog.values().length) continue;
            var original=AffixCatalog.values()[id-1].at(1,0);
            var replacement=boardReplacement(target.getTagElement(BOARD),original.affixId());
            var poem=replacement==null?Component.translatable(original.metaphorKey()):replacement.label();
            u.mid(poem.getString(),43,54+i*12,94,INK);
            if (u.over(43,54+i*12,94,11)) tip=poem;
        }
        g.fill(47,91,133,92,0xff976a3a);
        u.diamond(90,91,2,INK);
        u.panel(48,96,84,29,0xff805632,0xff573d2b,0xff916c45);
        int shape=h.get(33);
        if (shape>0 && shape<=TetrominoShape.values().length) {
            int mask=TetrominoShape.values()[shape-1].silhouette;
            for (int i=0;i<18;i++) {
                int a=66+i%6*8,b=99+i/6*8;
                boolean marked=(mask&(1<<i))!=0;
                u.panel(a,b,7,7,INK,marked?GOLD:0xff74573e,marked?BRASS:0xff493428);
            }
        } else u.mid("六架显形",51,106,78,GOLD);
        u.panel(150,25,134,110,0xff647489,0xff080f18,0xff162334);
        int used=target.hasTag()?target.getTag().getInt("RunicExcavations"):0;
        boolean weapon=!parts(target).isEmpty();
        int remaining=RunicEnchantMenu.full(target)?0:Mth.clamp(2-used,0,2);
        u.panel(5,97,26,35,RIM,BLUE,NIGHT);
        u.mid(weapon?"额度":"已存",7,104,22,GOLD);
        u.mid(target.isEmpty()?"—":weapon?remaining+"/2":free(target).size()+"/"+capacity(target),7,117,22,TEAL);
        if (u.over(5,97,26,35)) tip=Component.literal(target.isEmpty()?"请先放入载体":weapon?
                "剩余挖掘额度 "+remaining+" / 2 · 重置和提取不返还额度":"已存铭文 "+free(target).size()+" / "+capacity(target));
        long time=Util.getMillis();
        g.enableScissor(leftPos+150,topPos+25,leftPos+284,topPos+135);
        for (int i=0;i<30;i++) {
            int a=154+i%6*21,b=28+i/6*21,code=h.get(i),kind=code%10;
            boolean hover=u.over(a,b,20,20),open=kind>0 && kind<5;
            int stage=h.get(35+i);
            long age=time-strike;
            if (chip==i && age<125) a+=Math.round((float)(Math.sin(age*.11)*(1-age/125f)*1.5));
            int c=kind<2?0xff637185:0xff000000|COLORS[(kind-2)%3];
            u.panel(a,b,20,20,hover?PALE:kind>=2?tint(c,u.pulse):RIM,
                    open?NIGHT:stage==2?0xff404957:0xff57647a,open?0xff080f18:0xff253044);
            if (!open) {
                g.fill(a+2,b+2,a+3,b+16,0x44ffffff);
                g.fill(a+3,b+17,a+18,b+19,0x55000000);
            }
            if (kind>=2) {
                u.glow(a+10,b+10,9,c);
                u.diamond(a+10,b+10,open?5:4,c);
                u.diamond(a+10,b+10,3,NIGHT);
                u.diamond(a+10,b+10,1,open?PALE:c);
                g.fill(a+10,b+3,a+11,b+7,c);
            }
            if (stage==1 || stage==2) {
                for (int ray=0;ray<(stage==1?3:6);ray++) for (int step=0;step<9;step++) {
                    double angle=ray*2.4+i*.6+(step/3%2)*.24;
                    int p=a+10+(int)(Math.cos(angle)*step),q=b+10+(int)(Math.sin(angle)*step);
                    g.fill(p,q,p+2,q+2,0x6698c4db);
                    g.fill(p,q,p+1,q+2,0xff101523);
                }
            }
            if (hover) u.highlight(a,b,20,20,PALE);
            int id=code/10%10;
            if (hover && code>=10 && id>0 && id<=AffixCatalog.values().length) {
                var shown=AffixCatalog.values()[id-1].at(code/100,0);
                var replacement=boardReplacement(target.getTagElement(BOARD),shown.affixId());
                if (replacement!=null) shown=replacement;
                tip=shown.label();
                effect=shown.details();
            } else if (hover && open) tip=Component.literal(kind==1?"已挖开 · 空石":"矿脉未完整 · 挖开同色四格");
            if (chip==i && age<390) {
                float t=age/390f;
                if (stage==3) g.fill(a,b,a+20,b+20,tint(GOLD,(int)(150*(1-t)*(1-t))));
                for (int n=0;n<(stage==3?13:4);n++) {
                    int p=a+10+(int)(Math.cos(n*2.4)*18*t),q=b+10+(int)((Math.sin(n*2.4)-1)*16*t+21*t*t);
                    g.fill(p,q,p+2,q+2,tint(n%2==0?GOLD:PALE,(int)(255*(1-t))));
                }
            }
        }
        g.disableScissor();
    }

    private List<Source> sources() {
        var list=new ArrayList<Source>();
        boolean gems=focus>=parts(menu.target()).size();
        for (int i=-1;i<36;i++) {
            var s=i<0?menu.target():inventory.getItem(i);
            String kind=i<0?"原":s.getItem() instanceof ItemRuneGem?"石":s.getItem() instanceof ItemInscriptionTome?"书":null;
            if (kind==null || gems!=kind.equals("石")) continue;
            var entries=free(s);
            for (int j=0;j<entries.size();j++) list.add(new Source(i,j,entries.get(j),kind));
        }
        return list;
    }

    private int anchor(int i,int count) {
        if (count==3 && menu.target().getDescriptionId().equals("item.tconstruct.sword") && i>0) i=3-i;
        return count==1?110:161-102*i/(count-1);
    }

    private int badge(Source row) { return row.origin<0?TEAL:row.kind.equals("石")?VIOLET:GOLD; }

    private boolean accepts(Source row,int part,List<PartType> parts) {
        if (row==null || part<0 || parts.isEmpty()) return false;
        boolean hole=part>=parts.size();
        return hole==row.kind.equals("石") && (hole || row.entry.parts().contains(parts.get(part))
                && !socket(menu.target(),part).getBoolean("gem")) && AffixRegistry.canApplyTo(menu.target(),row.entry);
    }

    private boolean receiver(ItemStack stack) {
        return drag!=null && drag.origin==-1 && (stack.getItem() instanceof ItemInscriptionTome
                || stack.getItem() instanceof ItemRuneGem) && free(stack).size()<capacity(stack);
    }

    private int partWidth(int n) { return n<=1?44:Math.min(42,Math.max(6,204/(n-1)-2)); }

    private void bench(RunicUiTheme u) {
        var g=u.g;
        int x=u.x,y=u.y;
        var s=menu.target();
        var parts=parts(s);
        int n=parts.size();
        if (n==0) {
            expanded=false;
            focus=-1;
            drag=null;
            u.mid("请放入单件近战武器",38,75,245,GOLD);
            return;
        }
        int holes=gemSlots(s);
        if (focus>=n+holes) {
            focus=-1;
            drag=null;
        }
        boolean jewel=focus>=n;
        long now=Util.getMillis();
        float t=1-(float)Math.exp(-Math.min(80,now-last)*.015);
        last=now;
        zoom=Mth.lerp(t,zoom,focus<0?0:1);
        pan=Mth.lerp(t,pan,focus<0 || jewel?0:110-anchor(focus,n));
        rise=Mth.lerp(t,rise,expanded?1:0);
        slide=Mth.lerp(t,slide,focus<0?0:1);
        int cy=79+(int)(Math.sin(now*.003)*3-rise*9);
        int cx=110+Math.round(pan*.72f);
        u.panel(36,26,148,108,RIM,NIGHT,0xff203548);
        u.panel(185,26,102,108,RIM,BLUE,NIGHT);
        g.enableScissor(leftPos+36,topPos+26,leftPos+184,topPos+134);
        for (int r=60;r>=4;r-=3) {
            for (int j=-r/4;j<=r/4;j++) {
                int half=(int)Math.sqrt(r*r-16*j*j);
                g.fill(110-half,cy+j,111+half,cy+j+1,0x0773f6f2);
            }
        }
        for (int j=0;j<180;j++) {
            double angle=j*Math.PI/90;
            int p=110+(int)(Math.cos(angle)*54),q=cy+(int)(Math.sin(angle)*21);
            if (j%15==0) u.diamond(p,q,2,BRASS);
            else g.fill(p,q,p+2,q+1,tint(TEAL,u.pulse));
        }
        g.pose().pushPose();
        g.pose().translate(cx,cy,0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(45));
        float scale=5.4f+zoom*3;
        g.pose().scale(scale,scale,.5f);
        g.renderItem(s,-8,-8);
        g.pose().popPose();
        g.disableScissor();
        g.pose().pushPose();
        g.pose().translate(0,0,180);
        if (!expanded) {
            u.panel(50,114,120,16,tint(GOLD,u.pulse),BLUE,NIGHT);
            u.mid("点击武器展开部位",53,118,114,GOLD);
            g.pose().popPose();
            u.mid("等待展开",189,74,94,GOLD);
            return;
        }
        int w=partWidth(n);
        for (int i=0;i<n;i++) {
            int a=anchor(i,n),b=i%2==0?32:94;
            int node=Mth.clamp(cx+Math.round((a-110)*(1+zoom*.6f)),39,180);
            int end=b<70?b+17:b;
            var stored=socket(s,i);
            var entry=read(stored);
            boolean drop=accepts(drag,i,parts),hover=u.over(a-w/2,b,w,17);
            int color=drop?0xffacffad:focus==i?TEAL:hover?PALE:entry!=null?GOLD:0xff95a8ba;
            g.fill(a,end,a+1,cy,color);
            g.fill(Math.min(a,node),cy,Math.max(a,node)+1,cy+1,color);
            u.diamond(a,cy,1,color);
            u.diamond(node,cy,2,color);
            u.panel(a-w/2,b,w,17,color,entry==null?BLUE:0xff685337,NIGHT);
            if (drop || focus==i) u.highlight(a-w/2,b,w,17,color);
            u.mid(Component.translatable("isekai.part."+parts.get(i)).getString(),a-w/2+2,b+4,w-4,color);
            if (hover) {
                if (entry!=null) effect=entry.details();
                tip=entry==null?Component.literal("空槽 · 点击聚焦"):entry.label().copy().append(stored.getBoolean("gem")?" · 旧宝石":" · 铭刻");
            }
        }
        u.mid("宝石孔",40,119,40,GOLD);
        for (int i=0;i<holes;i++) {
            int a=84+i*29;
            var value=read(gem(s,i));
            boolean hover=u.over(a,115,24,17),drop=accepts(drag,n+i,parts);
            int color=drop?0xffacffad:focus==n+i?TEAL:hover?PALE:value==null?BRASS:VIOLET;
            u.diamond(a+12,123,8,color);
            u.diamond(a+12,123,7,NIGHT);
            if (value!=null) {
                u.glow(a+12,123,8,VIOLET);
                u.diamond(a+12,123,4,0xffab62df);
                u.diamond(a+11,122,2,PALE);
            }
            if (drop || focus==n+i) u.highlight(a,115,24,17,color);
            if (hover) {
                tip=value==null?Component.literal("空孔 · 点击选择宝石"):value.label().copy().append(" · 右键剥离 · 覆盖会销毁旧宝石");
                if (value!=null) effect=value.description();
            }
        }
        g.pose().popPose();
        if (focus<0) { u.mid("选择部位或宝石孔",189,74,94,GOLD); return; }
        listLeft=187+Math.round(100*(1-slide));
        var list=sources();
        scroll=Mth.clamp(scroll,0,Math.max(0,list.size()-6));
        g.enableScissor(leftPos+186,topPos+27,leftPos+286,topPos+133);
        u.mid((jewel?"符文宝石 ":"可用铭文 ")+(list.isEmpty()?0:scroll+1)+"/"+list.size(),listLeft,29,96,GOLD);
        if (list.isEmpty()) u.mid("暂无条目",listLeft,75,96,PALE);
        for (int i=0;i<6 && scroll+i<list.size();i++) {
            var row=list.get(scroll+i);
            int b=41+i*15;
            boolean hover=x<286 && u.over(listLeft,b,94,14),ok=accepts(row,focus,parts);
            u.panel(listLeft,b,94,14,hover?GOLD:ok?0xff467577:RIM,hover?BLUE:0xff1c303e,NIGHT);
            u.panel(listLeft+2,b+1,13,12,badge(row),BLUE,NIGHT);
            u.mid(row.kind,listLeft+3,b+3,11,badge(row));
            u.label(row.entry.label().getString(),listLeft+18,b+3,74,ok?TEAL:0xff9b9997,false);
            if (hover) {
                effect=row.entry.label().copy().append(" · ").append(row.entry.description());
                String allowed=Arrays.stream(PartType.values()).filter(row.entry.parts()::contains)
                        .map(p->Component.translatable("isekai.part."+p).getString()).collect(java.util.stream.Collectors.joining("/"));
                tip=Component.literal(row.origin<0?"武器原生":"背包格 "+(row.origin+1)).append(" · "+(jewel?"通用孔":allowed))
                        .append(AffixCatalog.find(row.entry.affixId())==AffixCatalog.TEMPER
                                || row.entry.affixId().startsWith("tcon:")?" · 仅匠魂":"");
            }
        }
        u.scroll(listLeft+95,41,89,scroll,6,list.size());
        g.disableScissor();
    }

    private int partAt(double x,double y) {
        int n=parts(menu.target()).size();
        for (int i=0;i<n;i++) if (inside(x,y,anchor(i,n)-partWidth(n)/2,i%2==0?32:94,partWidth(n),17)) return i;
        for (int i=0;i<gemSlots(menu.target());i++) if (inside(x,y,84+i*29,115,24,17)) return n+i;
        return -1;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        double x=mx-leftPos,y=my-topPos;
        if (!menu.getCarried().isEmpty()) return super.mouseClicked(mx,my,button);
        if (inside(x,y,37,6,82,16) || inside(x,y,122,6,82,16)) {
            workshop=x>=122;
            drag=null;
            return true;
        }
        if (!workshop && button==0) {
            if (inside(x,y,211,6,76,16)) { if (resetError()==null) send(RESET,0,-1,0); return true; }
            if (inside(x,y,154,28,126,105) && (int)(x-154)%21<20 && (int)(y-28)%21<20) {
                int i=(int)(x-154)/21+(int)(y-28)/21*6;
                int kind=menu.hints.get(i)%10;
                if (!menu.target().isEmpty() && (kind==0 || kind>=5) && menu.getSlot(1).hasItem() && !RunicEnchantMenu.full(menu.target())) {
                    send(HIT,i,-1,0);
                    strike=Util.getMillis();
                    chip=i;
                }
                return true;
            }
        }
        if (workshop && !parts(menu.target()).isEmpty()) {
            int part=partAt(x,y);
            if (expanded && part>=0) {
                int count=parts(menu.target()).size();
                if (button==1 && part>=count) send(GEM_REMOVE,0,-1,part-count);
                else if (button==1) send(REMOVE,0,-1,part);
                else { focus=part; scroll=0; }
                return true;
            }
            if (inside(x,y,36,26,148,107)) {
                expanded=!expanded;
                focus=-1;
                return true;
            }
            if (focus>=0 && x<286 && inside(x,y,listLeft,41,94,90) && (int)(y-41)%15<14) {
                int i=scroll+(int)(y-41)/15;
                var list=sources();
                if (i<list.size()) drag=list.get(i);
                return true;
            }
        }
        return super.mouseClicked(mx,my,button);
    }

    @Override public boolean mouseReleased(double mx,double my,int button) {
        if (drag==null) return super.mouseReleased(mx,my,button);
        int part=partAt(mx-leftPos,my-topPos);
        int count=parts(menu.target()).size();
        if (part>=0 && !accepts(drag,part,parts(menu.target()))) { drag=null; return true; }
        if (part>=count) send(GEM_SOCKET,drag.index,drag.origin,part-count);
        else if (part>=0) send(SOCKET,drag.index,drag.origin,part);
        else if (drag.origin==-1) for (var slot:menu.slots) {
            if (slot.container==inventory && receiver(slot.getItem())
                    && isHovering(slot.x,slot.y,16,16,mx,my)) send(EXTRACT,drag.index,slot.getContainerSlot(),0);
        }
        drag=null;
        return true;
    }

    @Override public boolean mouseScrolled(double x,double y,double delta) {
        if (workshop && focus>=0 && drag==null) {
            scroll=Mth.clamp(scroll-(int)Math.signum(delta),0,Math.max(0,sources().size()-6));
            return true;
        }
        return super.mouseScrolled(x,y,delta);
    }
}
