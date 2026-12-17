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

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RunicEnchantScreen extends AbstractContainerScreen<RunicEnchantMenu> {
    private static final int GOLD=0xffe2bc7e, INK=0xff382c23, PALE=0xffeee3ce, TEAL=0xff7de2d5;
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

    private void box(GuiGraphics g,int x,int y,int w,int h,int edge,int fill) {
        g.fill(x,y,x+w,y+h,edge);
        g.fill(x+1,y+1,x+w-1,y+h-1,fill);
    }

    private void text(GuiGraphics g,String s,int x,int y,int color) { g.drawString(font,s,x,y,color,false); }
    private void center(GuiGraphics g,String s,int x,int y,int c) { text(g,s,x-font.width(s)/2,y,c); }
    private boolean inside(double x,double y,int a,int b,int w,int h) { return x>=a && y>=b && x<a+w && y<b+h; }
    private void slot(GuiGraphics g,int x,int y) { box(g,x-1,y-1,18,18,0xff62564b,0xff14171d); }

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
            g.drawString(font,drag.entry.label(),mx+5,my-10,TEAL);
            g.pose().popPose();
        } else if (tip!=null && effect!=null) g.renderComponentTooltip(font,List.of(tip,effect),mx,my);
        else if (tip!=null) g.renderTooltip(font,tip,mx,my);
        else renderTooltip(g,mx,my);
    }

    @Override protected void renderBg(GuiGraphics g,float dt,int mx,int my) {
        int x=mx-leftPos,y=my-topPos;
        g.pose().pushPose();
        g.pose().translate(leftPos,topPos,0);
        box(g,0,0,294,226,0xffb59260,0xff1b202a);
        box(g,4,4,286,134,0xff504942,0xff252c37);
        for (int i=0;i<2;i++) {
            boolean active=workshop==(i==1);
            box(g,37+i*85,6,82,16,active?GOLD:0xff4e5359,active?0xff574433:0xff222630);
            center(g,i==0?"灵质挖掘":"部件铭刻",78+i*85,10,active?GOLD:PALE);
        }
        text(g,"载体",8,15,GOLD);
        text(g,"刻凿",8,57,GOLD);
        for (var s:menu.slots) slot(g,s.x,s.y);
        if (!workshop) board(g,x,y);
        else bench(g,x,y);
        center(g,workshop?"拖至部位":"每格",33,158,GOLD);
        center(g,workshop?"覆盖销毁":"敲击 3 次",33,172,PALE);
        center(g,workshop?"旧铭刻":"扣 1 凿",33,186,PALE);
        center(g,workshop?"右键剥离":"重置 4 凿",33,200,PALE);
        center(g,workshop?"原生词条":"手札研究",260,158,GOLD);
        center(g,workshop?"拖至背包":"手持手札",260,172,PALE);
        center(g,workshop?"内的手札":"点击讲台",260,186,PALE);
        center(g,workshop?"即可提取":"选择词条",260,200,PALE);
        g.pose().popPose();
    }

    private void board(GuiGraphics g,int x,int y) {
        var h=menu.hints;
        boolean full=!menu.target().isEmpty() && RunicEnchantMenu.full(menu.target());
        box(g,211,6,76,16,0xff725b48,0xff392e2d);
        center(g,full?"额度已满":"重置 · 4 凿",249,10,full?0xffa89c88:GOLD);
        box(g,37,28,104,104,0xff9b7548,0xffe4ca94);
        center(g,"书架共鸣  "+h.get(34),89,35,INK);
        g.fill(47,48,131,49,0xffad884e);
        if (menu.target().isEmpty()) center(g,"放入武器或载体",89,65,INK);
        else if (h.get(34)==0) center(g,"附近缺少书架",89,65,INK);
        for (int i=0;i<3;i++) {
            int id=h.get(30+i);
            if (id>0) {
                var original=AffixCatalog.values()[id-1].at(1,0);
                var tag=menu.target().getTagElement(BOARD);
                var replacement=boardReplacement(tag,original.affixId());
                center(g,replacement==null?Component.translatable(original.metaphorKey()).getString():replacement.label().getString(),89,55+i*12,INK);
            }
        }
        if (h.get(33)>0) {
            int mask=TetrominoShape.values()[h.get(33)-1].silhouette;
            for (int i=0;i<18;i++) if ((mask&(1<<i))!=0) {
                int a=75+i%6*8,b=96+i/6*8;
                g.fill(a,b,a+7,b+7,0xff706c64);
            }
        } else center(g,"六架显形",89,108,0xff80603e);
        long time=Util.getMillis();
        for (int i=0;i<30;i++) {
            int a=154+i%6*21,b=28+i/6*21,code=h.get(i),kind=code%10;
            boolean hover=inside(x,y,a,b,20,20),open=kind>0 && kind<5;
            int stage=h.get(35+i);
            if (chip==i && time-strike<80) a+=((time-strike)/20)%2==0?1:-1;
            int c=kind<2?0x756e64:COLORS[(kind-2)%3];
            int edge=hover?0xffffffff:code>=10?((int)(193+60*Math.sin(time*.005))<<24)|c:0xff000000|c;
            box(g,a,b,20,20,edge,open?0xff171d27:stage==2?0xff303643:0xff414958);
            if (!open) {
                g.fill(a+2,b+2,a+18,b+3,0xff646b76);
                center(g,"◇",a+10,b+6,code>=10?0xff000000|c:0xff747b86);
            } else if (kind>=2) center(g,"✦",a+10,b+6,0xff000000|c);
            if (stage==1 || stage==2) {
                int count=stage==1?3:7;
                for (int ray=0;ray<count;ray++) for (int step=0;step<9;step++) {
                    double angle=ray*2.4+(step/3%2)*.28;
                    int u=a+10+(int)(Math.cos(angle)*step),v=b+10+(int)(Math.sin(angle)*step);
                    g.fill(u,v,u+1,v+1,stage==1?0xff9aa1a7:0xff101523);
                }
            }
            if (hover && code>=10) {
                var shown=AffixCatalog.values()[code/10%10-1].at(code/100,0);
                var boardTag=menu.target().getTagElement(BOARD);
                var replacement=boardReplacement(boardTag,shown.affixId());
                if(replacement!=null) shown=replacement;
                tip=shown.label();
                effect=shown.details();
            }
            if (chip==i && time-strike<340) {
                float t=(time-strike)/340f;
                if (stage==3) g.fill(a,b,a+20,b+20,((int)(110*(1-t))<<24)|0xffe8a0);
                for (int n=0;n<(stage==3?13:3);n++) {
                    int u=a+10+(int)(Math.cos(n*2.4)*18*t),v=b+10+(int)((Math.sin(n*2.4)-1)*16*t+21*t*t);
                    g.fill(u,v,u+2,v+2,0xffd7c7a6);
                }
            }
        }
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
        return count==1?110:165-110*i/(count-1);
    }

    private void bench(GuiGraphics g,int x,int y) {
        var s=menu.target();
        var parts=parts(s);
        int n=parts.size();
        if (n==0) {
            expanded=false;
            focus=-1;
            center(g,"请放入单件近战武器",151,75,GOLD);
            return;
        }
        int holes=gemSlots(s);
        if (focus>=n+holes) focus=-1;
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
        g.enableScissor(leftPos+36,topPos+26,leftPos+184,topPos+134);
        for (int i=0;i<9;i++) g.fill(54+i*4,cy-9-i,166-i*4,cy+10+i,((int)(rise*10)<<24)|0x7ce8ed);
        g.pose().pushPose();
        g.pose().translate(cx,cy,0);
        g.pose().mulPose(Axis.ZP.rotationDegrees(45));
        float scale=5.4f+zoom*3;
        g.pose().scale(scale,scale,.5f);
        g.renderItem(s,-8,-8);
        g.pose().popPose();
        g.disableScissor();
        if (!expanded) { center(g,"点击武器展开部位",110,119,GOLD); return; }
        g.pose().pushPose();
        g.pose().translate(0,0,180);
        for (int i=0;i<n;i++) {
            int a=anchor(i,n),b=i%2==0?32:94;
            int node=Mth.clamp(cx+Math.round((a-110)*(1+zoom*.6f)),38,181);
            int end=b<70?b+17:b;
            int color=focus==i?TEAL:GOLD;
            g.fill(a,end,a+1,cy,color);
            g.fill(a,cy,node+1,cy+1,color);
            var stored=socket(s,i);
            var entry=read(stored);
            box(g,a-16,b,32,17,color,entry==null?0xff2c3541:0xff36504c);
            center(g,Component.translatable("isekai.part."+parts.get(i)).getString(),a,b+4,color);
            if (inside(x,y,a-16,b,32,17)) {
                if (entry!=null) effect=entry.details();
                tip=entry==null?Component.literal("空槽 · 点击聚焦"):entry.label().copy().append(stored.getBoolean("gem")?" · 旧宝石":" · 铭刻");
            }
        }
        text(g,"宝石孔",43,119,GOLD);
        for (int i=0;i<holes;i++) {
            int a=84+i*29;
            var value=read(gem(s,i));
            box(g,a,115,24,17,focus==n+i?TEAL:GOLD,0xff1d2535);
            center(g,value==null?"◇":"◆",a+12,119,value==null?PALE:0xffe2a5ff);
            if (inside(x,y,a,115,24,17)) {
                tip=value==null?Component.literal("空孔 · 点击选择宝石"):value.label().copy().append(" · 右键剥离");
                if (value!=null) effect=value.description();
            }
        }
        g.pose().popPose();
        if (focus<0) { center(g,"选择部位或宝石孔",235,74,GOLD); return; }
        int left=186+Math.round(100*(1-slide));
        var list=sources();
        scroll=Mth.clamp(scroll,0,Math.max(0,list.size()-6));
        g.enableScissor(leftPos+185,topPos+25,leftPos+289,topPos+136);
        text(g,(jewel?"符文宝石 ":"可用铭文 ")+(list.isEmpty()?0:scroll+1)+"/"+list.size(),left,28,GOLD);
        for (int i=0;i<6 && scroll+i<list.size();i++) {
            var row=list.get(scroll+i);
            int b=41+i*15;
            boolean hover=inside(x,y,left,b,100,14);
            box(g,left,b,100,14,hover?GOLD:0xff434956,0xff19232e);
            text(g,row.kind+" · "+row.entry.label().getString(),left+4,b+3,jewel || row.entry.parts().contains(parts.get(focus))?TEAL:0xff998c80);
            if (hover) {
                effect=row.entry.description();
                String allowed=Arrays.stream(PartType.values()).filter(row.entry.parts()::contains)
                        .map(p->Component.translatable("isekai.part."+p).getString()).collect(java.util.stream.Collectors.joining("/"));
                tip=Component.literal(row.origin<0?"武器原生":"背包格 "+(row.origin+1)).append(" · "+(jewel?"通用孔":allowed))
                        .append(AffixCatalog.find(row.entry.affixId())==AffixCatalog.TEMPER?" · 仅匠魂":"");
            }
        }
        g.disableScissor();
    }

    private int partAt(double x,double y) {
        int n=parts(menu.target()).size();
        for (int i=0;i<n;i++) if (inside(x,y,anchor(i,n)-16,i%2==0?32:94,32,17)) return i;
        for (int i=0;i<gemSlots(menu.target());i++) if (inside(x,y,84+i*29,115,24,17)) return n+i;
        return -1;
    }

    @Override public boolean mouseClicked(double mx,double my,int button) {
        double x=mx-leftPos,y=my-topPos;
        if (!menu.getCarried().isEmpty()) return super.mouseClicked(mx,my,button);
        if (inside(x,y,37,6,167,16)) {
            workshop=x>=122;
            drag=null;
            return true;
        }
        if (!workshop && button==0) {
            if (inside(x,y,211,6,76,16)) { send(RESET,0,-1,0); return true; }
            if (inside(x,y,154,28,126,105)) {
                int i=(int)(x-154)/21+(int)(y-28)/21*6;
                int kind=menu.hints.get(i)%10;
                if ((kind==0 || kind>=5) && menu.getSlot(1).hasItem() && !RunicEnchantMenu.full(menu.target())) {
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
            if (focus>=0 && inside(x,y,186,41,100,90)) {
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
        if (part>=count) send(GEM_SOCKET,drag.index,drag.origin,part-count);
        else if (part>=0) send(SOCKET,drag.index,drag.origin,part);
        else if (drag.origin==-1) for (var slot:menu.slots) {
            if (slot.container==inventory && (slot.getItem().getItem() instanceof ItemInscriptionTome || slot.getItem().getItem() instanceof ItemRuneGem)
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
