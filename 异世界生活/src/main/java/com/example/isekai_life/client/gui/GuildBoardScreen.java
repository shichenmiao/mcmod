package com.example.isekai_life.client.gui;

import com.example.isekai_life.client.ClientBoardFocusHandler;
import com.example.isekai_life.client.ClientCameraTransitionHandler;
import com.example.isekai_life.guild.npc.BoardFocusPacket;
import com.example.isekai_life.guild.npc.BoardFocusPacket.Entry;
import com.mojang.math.Axis;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;
import com.example.isekai_life.guild.npc.DeskPacket;
import com.example.isekai_life.guild.GuildLabels;
import com.example.isekai_life.guild.dispatch.DispatchService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import com.example.isekai_life.guild.dispatch.BountyRules;

import static com.example.isekai_life.client.BoardAnimConfig.*;

public class GuildBoardScreen extends ReceptionistScreen {
    private GuildRenderers.ScrollCardList list;
    private int rate=100,slot=-1,right,span,crewStart;
    private boolean insured,picking;
    private final Set<String> crew=new LinkedHashSet<>();
    private final List<String> candidates;
    private Button submit;
    private boolean custom,hunt;
    private int amount=1,reward=100;
    private String query="";
    private EditBox search,bid;
    private record Target(ResourceLocation id,String name,Item icon) {}
    private final List<Target> catalog=new ArrayList<>();
    private List<Target> results=List.of();

    private int count() { return custom?results.size():data.rows().size(); }
    private ResourceLocation selectedId() { return results.get(list.selected).id(); }
    private int minimum() { return BountyRules.minimum(selectedId(),hunt,amount); }
    private int rate() { return custom?BountyRules.rate(reward,minimum()):rate; }

    private void filter(String s) {
        query=s;
        String key=s.trim().toLowerCase(Locale.ROOT);
        results=catalog.stream().filter(v->v.id.toString().contains(key)||v.name.toLowerCase(Locale.ROOT).contains(key)).toList();
        list.scroll=list.selected=0;
        changeAmount(0);
    }
    private void changeAmount(int delta) {
        if (results.isEmpty()) return;
        amount=Math.max(1,Math.min(BountyRules.limit(selectedId(),hunt),amount+delta));
        reward=minimum();
        if (bid!=null) bid.setValue(""+reward);
    }
    private void mode(boolean enabled,boolean monsters,String q) {
        custom=enabled;
        hunt=monsters;
        query=q;
        amount=1;
        list=null;
        picking=false;
        catalog.clear();
        if (custom) {
            for (var key:(hunt?ForgeRegistries.ENTITY_TYPES.getKeys():ForgeRegistries.ITEMS.getKeys())) {
                if (!BountyRules.allowed(key,hunt)) continue;
                if (hunt) {
                    var type=ForgeRegistries.ENTITY_TYPES.getValue(key);
                    var egg=SpawnEggItem.byId(type);
                    catalog.add(new Target(key,type.getDescription().getString(),egg==null?Items.IRON_SWORD:egg));
                } else {
                    var item=ForgeRegistries.ITEMS.getValue(key);
                    catalog.add(new Target(key,item.getDescription().getString(),item));
                }
            }
            catalog.sort(Comparator.comparing(v->v.id.toString()));
            list=new GuildRenderers.ScrollCardList(0,0,0,0,1);
            bid=null;
            filter(q);
        }
        rebuildWidgets();
    }
    private void controls(int split) {
        int x=left+7,n=split-7;
        button(x,top+28,n/2,custom?"预设悬赏":"§6预设悬赏",()->mode(false,false,""));
        button(x+n/2,top+28,n-n/2,custom?"§6自定义悬赏":"自定义悬赏",()->mode(true,false,""));
        if (!custom) return;
        button(x,top+48,n/2,hunt?"讨伐 ⇄":"采集 ⇄",()->mode(true,!hunt,""));
        button(x+n/2,top+48,n-n/2,"使用主手",()->{
            var hand=minecraft.player.getMainHandItem();
            var id=ForgeRegistries.ITEMS.getKey(hand.getItem());
            if (BountyRules.allowed(id,false)) {
                mode(true,false,id.toString());
                for (int i=0;i<results.size();i++) if (results.get(i).id().equals(id)) {
                    list.selected=i;
                    changeAmount(0);
                    break;
                }
            }
        });
        search=addRenderableWidget(new EditBox(font,x+2,top+69,n-4,15,Component.literal("搜索")));
        search.setMaxLength(160);
        search.setHint(Component.literal("名称 / 注册 ID"));
        search.setValue(query);
        search.setResponder(this::filter);
        if (picking) return;
        for (int i=0;i<4;i++) {
            int d=new int[]{-10,-1,1,10}[i];
            button(right+(i<2?i*33:span-66+(i-2)*33),top+29,32,(d>0?"+":"")+d,()->changeAmount(d));
        }
        bid=addRenderableWidget(new EditBox(font,right+span-76,top+52,74,15,Component.literal("赏金")));
        bid.setMaxLength(7);
        bid.setFilter(s->s.matches("[0-9]*"));
        bid.setValue(""+reward);
        bid.setResponder(s->reward=s.isEmpty()?0:Integer.parseInt(s));
    }
    GuildBoardScreen(DeskPacket packet){
        super(packet);
        candidates=packet.greeting().isEmpty()?List.of():Arrays.asList(packet.greeting().split(","));
    }
    private enum View { BROWSING, INSPECTING, TEARING }

    private static final class Sheet {
        final Entry entry;
        final float tilt, dx, dy;
        float hover;

        Sheet(Entry entry) {
            this.entry = entry;
            Random random = new Random(31L * entry.boardKey().hashCode() * 65537L);
            tilt = (2 * random.nextFloat() - 1) * MAX_TILT;
            dx = random.nextFloat() * 4 - 2;
            dy = random.nextFloat() * 3 - 1.5F;
        }
    }

    private record Box(float x, float y, float w, float h, float angle) {
        boolean contains(double mx, double my) {
            double a = Math.toRadians(angle), dx = mx - x, dy = my - y;
            return Math.abs(dx * Math.cos(a) + dy * Math.sin(a)) <= w / 2
                    && Math.abs(dy * Math.cos(a) - dx * Math.sin(a)) <= h / 2;
        }
    }

    private BoardFocusPacket board;
    private final List<Sheet> sheets = new ArrayList<>();
    private View view = View.BROWSING;
    private Sheet selected, hovered, pendingTake;
    private boolean returning;
    private boolean pinReleased;
    private float inspect;
    private double lastFrame;

    public boolean isBoardMode() { return board != null; }

    public static void openBoard(BoardFocusPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (packet == null || mc.player == null) return;
        if (!packet.initialOpen()) {
            if (mc.screen instanceof GuildBoardScreen screen && screen.isBoardMode()
                    && screen.board.boardOriginPos() == packet.boardOriginPos()) screen.refresh(packet);
            return;
        }
        var screen = new GuildBoardScreen(new DeskPacket(-1, 0, 1, "", List.of(), List.of()));
        screen.refresh(packet);
        // Replacing an older board calls its removed() before the new focus takes ownership.
        mc.setScreen(screen);
        if (!ClientBoardFocusHandler.beginFocus(packet)) mc.setScreen(null);
    }

    private void refresh(BoardFocusPacket packet) {
        board = packet;
        List<Sheet> old = List.copyOf(sheets);
        sheets.clear();
        if (packet.entries() != null) {
            for (Entry entry : packet.entries()) {
                sheets.add(old.stream().filter(s -> s.entry.equals(entry)).findFirst()
                        .orElseGet(() -> new Sheet(entry)));
            }
        }
        pendingTake = null;
        if (!sheets.contains(hovered)) hovered = null;
        if (!sheets.contains(selected)) browse();
    }

    private void browse() {
        selected = null;
        view = View.BROWSING;
        returning = false;
        inspect = 0;
    }

    private Box pinned(Sheet sheet) {
        int n = sheets.size(), i = sheets.indexOf(sheet);
        int cols = n <= 2 ? n : n <= 4 ? 2 : 3;
        int rows = (n + cols - 1) / cols;
        int row = i / cols, inRow = Math.min(cols, n - row * cols);
        float stepX = Math.min(132, Math.min(width - 28, height * 1.17F) / cols);
        float stepY = Math.min(101, (height - 53F) / rows);
        float x = width / 2F + (i % cols - (inRow - 1) / 2F) * stepX;
        float y = height / 2F - 4 + (row - (rows - 1) / 2F) * stepY;
        float scale = Mth.lerp(sheet.hover, 1F, HOVER_SCALE);
        return new Box(x + sheet.dx, y + sheet.dy - sheet.hover * HOVER_LIFT,
                (stepX - 9) * scale, (stepY - 8) * scale, sheet.tilt * (1 - sheet.hover));
    }

    private Box enlarged() {
        float scale = Math.min(1.45F, Math.min((width - 32) / 224F, (height - 44) / 174F));
        return new Box(width / 2F, height / 2F - 5, 224 * scale, 174 * scale, 0);
    }

    private Sheet hit(double x, double y) {
        if (hovered != null && (pinned(hovered).contains(x, y)
                || pinned(hovered).contains(x, y - HOVER_LIFT * hovered.hover))) return hovered;
        for (Sheet sheet : sheets) {
            if (sheet != pendingTake && pinned(sheet).contains(x, y)) return sheet;
        }
        return null;
    }

    private void sound(SoundEvent sound, float volume, float pitch) {
        if (minecraft.player != null) minecraft.player.playSound(sound, volume, pitch);
    }

    private void startTear() {
        view = View.TEARING;
        pinReleased = false;
        Box box = enlarged();
        ClientBoardFocusHandler.triggerTearAnimation(box.x + box.w * GRIP_X, box.y + box.h * GRIP_Y);
    }

    private void finishTear() {
        if (view != View.TEARING || minecraft.player == null || minecraft.player.hurtTime > 0
                || !minecraft.player.isAlive() || ClientCameraTransitionHandler.isActive()) return;
        float progress = ClientBoardFocusHandler.tearProgress();
        if (!pinReleased && progress >= GRIP_END) {
            pinReleased = true;
            sound(SoundEvents.ITEM_FRAME_REMOVE_ITEM, 0.55F, 1.15F);
            sound(SoundEvents.BOOK_PAGE_TURN, 0.72F, 0.83F);
        }
        if (progress < 1) return;
        pendingTake = selected;
        browse();
        send(0, "take " + pendingTake.entry.boardKey());
    }

    @Override public void tick() {
        super.tick();
        if (isBoardMode()) finishTear();
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (isBoardMode() && key == GLFW.GLFW_KEY_ESCAPE) {
            if (view == View.INSPECTING) returning = true;
            else if (view == View.BROWSING) onClose();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public void onClose() {
        if (isBoardMode()) ClientBoardFocusHandler.beginExit();
        super.onClose();
    }

    @Override public void removed() {
        if (isBoardMode()) ClientBoardFocusHandler.beginExit();
        super.removed();
    }

    private boolean boardClick(double x, double y, int button) {
        if (button != 0 || view == View.TEARING || ClientBoardFocusHandler.paperOpacity() == 0) return true;
        if (view == View.INSPECTING) {
            Box box = enlarged();
            double u = (x - box.x) * 224 / box.w, v = (y - box.y) * 174 / box.h;
            if (!box.contains(x, y)) returning = true;
            else if (inspect == 1 && !returning && v >= 52 && v <= 72) {
                if (u >= 5 && u <= 95) returning = true;
                if (u >= -95 && u <= -5 && selected.entry.eligible() && pendingTake == null) startTear();
            }
            return true;
        }
        if (y >= height - 23 && y < height - 5) {
            if (x >= 6 && x < 68) send(1, "");
            else if (x >= 72 && x < 134) send(6, "artisan");
            else if (x >= width - 48 && x < width - 6) onClose();
            return true;
        }
        selected = hit(x, y);
        if (selected != null) {
            view = View.INSPECTING;
            hovered = null;
        }
        return true;
    }

    private void renderBoard(GuiGraphics g, int mx, int my, float partialTick) {
        if (minecraft.player == null) return;
        double now = ClientBoardFocusHandler.animationTime();
        float dt = lastFrame == 0 ? 0 : (float) (now - lastFrame);
        lastFrame = now;
        finishTear();
        if (view == View.INSPECTING) {
            inspect = Mth.clamp(inspect + (returning ? -dt : dt) / INSPECT_TICKS, 0, 1);
            if (returning && inspect == 0) browse();
        }
        float opacity = ClientBoardFocusHandler.paperOpacity();
        if (opacity == 0) {
            ClientBoardFocusHandler.renderRestingHands(g, width, height, partialTick);
            return;
        }
        Sheet next = view == View.BROWSING ? hit(mx, my) : null;
        if (next != null && next != hovered) sound(SoundEvents.BOOK_PAGE_TURN, 0.32F, 1.25F);
        hovered = next;
        float blend = inspect * inspect * (3 - 2 * inspect);
        float damping = (float) -Math.expm1(-HOVER_RATE * dt);
        for (Sheet sheet : sheets) {
            if (sheet == selected || sheet == pendingTake) continue;
            sheet.hover += ((sheet == hovered ? 1 : 0) - sheet.hover) * damping;
            if (sheet != hovered) drawSheet(g, sheet, pinned(sheet), 0, opacity * (1 - blend * 0.56F), mx, my);
        }
        if (hovered != null) drawSheet(g, hovered, pinned(hovered), 0, opacity, mx, my);
        if (sheets.isEmpty()) {
            g.setColor(1, 1, 1, opacity);
            g.pose().pushPose();
            g.pose().translate(width / 2F, height / 2F, 0);
            g.pose().mulPose(Axis.ZP.rotationDegrees(-2));
            paper(g, 84, 24, true, 0);
            centered(g, "今日委托板空空如也", 0, -3, 0x603c24);
            g.pose().popPose();
            g.setColor(1, 1, 1, 1);
        }
        ClientBoardFocusHandler.renderRestingHands(g, width, height, partialTick, blend);
        g.pose().pushPose();
        try {
            g.pose().translate(0, 0, SHEET_Z);
            renderBoardFront(g, mx, my, blend, opacity);
        } finally {
            g.pose().popPose();
        }
        if (view == View.TEARING)
            ClientBoardFocusHandler.renderForegroundTearHand(g, width, height, partialTick);
    }

    private void renderBoardFront(GuiGraphics g, int mx, int my, float blend, float opacity) {
        if (selected != null) {
            Box from = pinned(selected), to = enlarged();
            float pull = view == View.TEARING ? ClientBoardFocusHandler.pullProgress() : 0;
            float jitter = view == View.TEARING ? ClientBoardFocusHandler.tugOffset() : 0;
            // Rotate about the gripped point: translate the sheet center by r - R(angle)r.
            float angle = pull * TEAR_TILT;
            double radians = Math.toRadians(angle);
            float sin = (float) Math.sin(radians), delta = 1 - (float) Math.cos(radians);
            float dx = delta * to.w * GRIP_X + sin * to.h * GRIP_Y;
            float dy = delta * to.h * GRIP_Y - sin * to.w * GRIP_X;
            Box box = new Box(Mth.lerp(blend, from.x, to.x) + jitter + dx,
                    Mth.lerp(blend, from.y, to.y) + pull * pull * height * PULL_DISTANCE - Math.abs(jitter) + dy,
                    Mth.lerp(blend, from.w, to.w), Mth.lerp(blend, from.h, to.h),
                    from.angle * (1 - blend) + angle);
            drawSheet(g, selected, box, blend, opacity * (1 - pull * pull), mx, my);
        } else {
            tag(g, 6, height - 23, 62, 18, "发布悬赏", true, mx, my);
            tag(g, 72, height - 23, 62, 18, "职业代工", true, mx, my);
            tag(g, width - 48, height - 23, 42, 18, "离开", true, mx, my);
        }
    }

    private void drawSheet(GuiGraphics g, Sheet sheet, Box box, float blend, float alpha, int mx, int my) {
        var pose = g.pose();
        pose.pushPose();
        try {
            pose.translate(box.x, box.y, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(box.angle));
            if (alpha < 1) g.setColor(1, 1, 1, alpha);
            int hw = Math.round(box.w / 2), hh = Math.round(box.h / 2);
            Entry e = sheet.entry;
            boolean pinned = sheet != selected || view != View.TEARING
                    || ClientBoardFocusHandler.tearProgress() < GRIP_END;
            paper(g, hw, hh, pinned, Math.max(blend, sheet.hover));
            if (blend < 0.5F) {
                if (!e.eligible()) g.fill(-hw, -hh, hw, hh, 0x55463b36);
                int ink = e.eligible() ? 0x492914 : 0x514941;
                GuildRenderers.RankBadge.draw(g, -hw + 5, -hh + 5, e.rank());
                if (!e.eligible()) {
                    g.fill(hw - 28, -hh + 5, hw - 4, -hh + 17, 0xff554944);
                    centered(g, "锁定", hw - 16, -hh + 7, 0xffe6bd);
                }
                String title = e.title();
                if (font.width(title) > 2 * hw - 12)
                    title = font.plainSubstrByWidth(title, 2 * hw - 12 - font.width("…")) + "…";
                centered(g, title, 0, -3, ink);
                g.fill(-hw + 9, hh - 19, hw - 9, hh - 18, 0x60865429);
                fitted(g, "×" + e.count() + "   " + e.reward() + " 铜", hh - 14, 2 * hw - 12, ink);
            } else {
                pose.scale(box.w / 224, box.h / 174, 1);
                GuildRenderers.RankBadge.draw(g, -98, -73, e.rank());
                centered(g, "冒险者协会 · 每日委托", 0, -66, 0x81522e);
                g.fill(-93, -51, 93, -50, 0xffb78748);
                fitted(g, e.title(), -40, 190, 0x492414);
                centered(g, "目标数量  × " + e.count(), 0, -19, 0x634025);
                fitted(g, "报酬  " + e.reward() + " 铜" + (e.chisels() > 0 ? "  + 刻凿 × " + e.chisels() : ""),
                        -4, 190, 0x883d19);
                g.fill(-81, 12, 81, 13, 0x80865429);
                centered(g, "扯下后请交予公会前台莉雅盖章", 0, 20, 0x795135);
                boolean enabled = e.eligible() && pendingTake == null;
                if (!enabled) centered(g, e.eligible() ? "正在等待公会确认" : "阶级不足 · 需要 " + e.rank() + " 级",
                        0, 36, 0x962d23);
                int x = (int) Math.floor((mx - box.x) * 224 / box.w);
                int y = (int) Math.floor((my - box.y) * 174 / box.h);
                tag(g, -95, 52, 90, 20, "扯下委托单", enabled, x, y);
                tag(g, 5, 52, 90, 20, "放回板面", true, x, y);
            }
        } finally {
            if (alpha < 1) g.setColor(1, 1, 1, 1);
            pose.popPose();
        }
    }

    private void paper(GuiGraphics g, int w, int h, boolean pin, float lift) {
        int spread = 1 + Math.round(lift * 3);
        for (int i = spread; i >= 0; i--)
            g.fill(-w - i + 1, -h + 2 + spread - i, w + i + 1, h + 2 + spread + i, 0x24170702);
        g.fill(-w, -h, w, h, 0xff85502b);
        g.fillGradient(-w + 1, -h + 1, w - 1, h - 1, 0xffffedbf, 0xffe5bd7e);
        g.renderOutline(-w + 3, -h + 3, w * 2 - 6, h * 2 - 6, 0x70ac733b);
        for (int i = 0; i < 9; i++) {
            g.fill(w - 10 + i, h - 1 - i, w, h - i, 0xffac7036);
            g.fill(w - 9 + i, h - 2 - i, w - 1, h - 1 - i, 0xffffe8ad);
        }
        if (pin) {
            g.fill(-2, -h + 2, 4, -h + 9, 0x80482214);
            g.fill(-3, -h, 3, -h + 7, 0xff622417);
            g.fill(-2, -h, 2, -h + 5, 0xffb33623);
            g.fill(-2, -h + 1, 0, -h + 3, 0xffffd49c);
        }
    }

    private void centered(GuiGraphics g, String text, int x, int y, int color) {
        g.drawString(font, text, x - font.width(text) / 2, y, color, false);
    }

    private void fitted(GuiGraphics g, String text, int y, int limit, int color) {
        float scale = Math.min(1F, limit / (float) Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(0, y, 0);
        g.pose().scale(scale, scale, 1);
        centered(g, text, 0, 0, color);
        g.pose().popPose();
    }

    private void tag(GuiGraphics g, int x, int y, int w, int h, String label, boolean enabled, int mx, int my) {
        boolean hot = enabled && mx >= x && mx < x + w && my >= y && my < y + h;
        g.fill(x, y, x + w, y + h, 0xff361f13);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, !enabled ? 0xff706459 : hot ? 0xff97542a : 0xff60381f);
        g.fill(x + 2, y + 1, x + w - 2, y + 2, hot ? 0xffffd587 : 0xffb58651);
        centered(g, label, x + w / 2, y + (h - 8) / 2, enabled ? 0xffe4ad : 0xc6b8a8);
    }

    private boolean posting(){return data.page()!=0;}
    private String[] offer(int i){return data.rows().get(i).split("[|]");}
    private ItemStack gear(){return slot<0||minecraft.player==null?ItemStack.EMPTY:minecraft.player.getInventory().getItem(slot);}
    private int price(){return (custom?reward:Integer.parseInt(offer(list.selected)[3])*rate/100)+(insured?data.outfit():0);}
    private void confirm(){
        if (count()==0 || (custom && (reward<minimum() || reward>1_000_000))) return;
        if(!posting()){send(0,data.actions().get(list.selected));return;}
        String prefix=custom?"publish_custom "+(hunt?"hunt ":"gather ")+selectedId()+" "+amount+" "+reward
                :"publish "+data.actions().get(list.selected)+" "+rate;
        send(data.page(),prefix+" "+slot+" "+(insured?1:0)+" "+(crew.isEmpty()?"-":String.join(",",crew)));
        submit.active=false;
    }
    protected void init(){
        if (isBoardMode()) return;
        w=Math.min(452,width-12);
        left=(width-w)/2;
        top=(height-228)/2;
        if(data.entity()==-1){
            button(left+7,top+6,w/3-6,"每日委托",()->send(0,""));
            button(left+5+w/3,top+6,w/3-6,"发布悬赏",()->send(1,""));
            button(left+3+2*w/3,top+6,w/3-10,"职业代工",()->send(6,"artisan"));
        }else button(left+7,top+6,100,"‹ 名册外派",()->send(4,""));
        int split=Math.min(w*42/100,w-183);
        right=left+split+4;span=w-split-11;
        int old=list==null?0:list.selected;
        int scroll=list==null?0:list.scroll;
        int offset=custom?88:posting()?49:31;
        list=new GuildRenderers.ScrollCardList(left+7,top+offset,split-7,221-offset,36);
        list.selected=old;
        list.scroll=scroll;
        if(posting()) controls(split);
        if(!custom && data.rows().isEmpty())return;
        if(posting()){
            if(picking){
                button(right,top+127,span, "不交付装备",()->{slot=-1;picking=false;rebuildWidgets();});
                button(right,top+150,span,"返回",()->{picking=false;rebuildWidgets();});
                return;
            }
            if(!custom) addRenderableWidget(new AbstractSliderButton(right,top+53,span,17,Component.literal("赏金 "+rate+"%"),(rate-100)/150d){
                protected void updateMessage(){setMessage(Component.literal("赏金 "+rate+"%"));}
                protected void applyValue(){rate=100+(int)Math.round(value*150);}
            });
            for(int i=0;i<3&&crewStart+i<candidates.size();i++){
                String id=candidates.get(crewStart+i);
                int n=span/3;
                button(right+i*n,top+86,n-1,(crew.contains(id)?"§a☑":"☐")+GuildLabels.label(id),()->{
                    if(!crew.remove(id)&&crew.size()<3)crew.add(id);
                    rebuildWidgets();
                });
            }
            button(right+21,top+108,span-21,slot<0?"选择装备或补给":"更换整组补给",()->{picking=true;rebuildWidgets();});
            button(right,top+129,span,(insured?"§a☑ ":"☐ ")+"回收保险 "+data.outfit()+" 铜",()->{insured=!insured;rebuildWidgets();});
        }
        submit=addRenderableWidget(Button.builder(Component.empty(),b->confirm()).bounds(right,top+200,span,19).build());
    }
    public boolean mouseScrolled(double x,double y,double delta){
        if (isBoardMode()) return true;
        if(list.wheel(x,y,delta,count()))return true;
        if(posting()&&x>=right&&y>=top+72&&y<top+106){
            crewStart=Math.max(0,Math.min(candidates.size()-3,crewStart-(int)Math.signum(delta)));
            rebuildWidgets();return true;
        }
        return super.mouseScrolled(x,y,delta);
    }
    public boolean mouseClicked(double x,double y,int b){
        if (isBoardMode()) return boardClick(x, y, b);
        if(b==0&&list.click(x,y,count())) { if(custom) changeAmount(0); return true; }
        if(picking&&b==0&&x>=right&&x<right+162&&y>=top+50&&y<top+122&&minecraft.player!=null){
            int i=(int)((x-right)/18)+9*(int)((y-top-50)/18);
            if(DispatchService.estimate(100,0,minecraft.player.getInventory().getItem(i))>40){
                slot=i;picking=false;rebuildWidgets();
            }
            return true;
        }
        return super.mouseClicked(x,y,b);
    }
    @Override public void render(GuiGraphics g,int x,int y,float dt) {
        if (isBoardMode()) {
            renderBoard(g, x, y, dt);
            return;
        }
        super.render(g,x,y,dt);
        if (custom && list.contains(x,y)) {
            int i=(y-list.y+list.scroll)/list.row;
            if (i>=0 && i<results.size()) {
                var entry=results.get(i);
                g.renderComponentTooltip(font,List.of(Component.literal(entry.name()),Component.literal(entry.id().toString())),x,y);
            }
        }
    }

    protected void panel(GuiGraphics g){
        g.fill(left,top,left+w,top+228,0xffbc945e);
        g.fill(left+1,top+1,left+w-1,top+227,0xff152233);
        if(count()==0){
            if(submit!=null)submit.active=false;
            g.drawCenteredString(font,custom?"未找到匹配目标":"暂无可用委托",custom?left+(right-left)/2:width/2,top+100,0xffdb94);
            if (custom && submit!=null) submit.setMessage(Component.literal("请先选择目标"));
            return;
        }
        list.draw(g,count(),(i,y)->{
            int x=left+12;
            if(!posting()){
                g.drawString(font,font.plainSubstrByWidth(data.rows().get(i),right-x-10),x,y+6,0xffdd93);
                g.drawString(font,"委托 #"+(i+1),x,y+19,0x96cabb);return;
            }
            if (custom) {
                var entry=results.get(i);
                g.renderItem(new ItemStack(entry.icon()),x,y+7);
                g.drawString(font,font.plainSubstrByWidth(entry.name(),right-x-24),x+19,y+5,0xffdb91);
                g.drawString(font,font.plainSubstrByWidth(entry.id().toString(),right-x-24),x+19,y+19,0x9cddce);
                return;
            }
            var a=offer(i);
            var icon=ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(a[1]));
            if(icon==null||icon==Items.AIR){
                var entity=ForgeRegistries.ENTITY_TYPES.getValue(ResourceLocation.tryParse(a[1]));
                icon=entity==null?null:SpawnEggItem.byId(entity);
                if(icon==null)icon=Items.IRON_SWORD;
            }
            g.renderItem(new ItemStack(icon),x,y+8);
            GuildRenderers.RankBadge.draw(g,right-23,y+8,a[2]);
            g.drawString(font,font.plainSubstrByWidth(GuildLabels.label(data.actions().get(i)),right-x-43),x+19,y+5,0xffdb91);
            g.drawString(font,a[0]+" · "+a[4]+"秒",x+19,y+19,0x9cddce);
        });
        if(!posting()){
            g.drawString(font,"委托详情",right,top+38,0xffda80);
            g.drawWordWrap(font,Component.literal(data.rows().get(list.selected)),right,top+61,span,0xffffff);
            g.drawString(font,"摘取后请到前台盖章",right,top+172,0xbbdacb);
            submit.setMessage(Component.literal("确认摘取"));return;
        }
        if(picking){
            g.drawString(font,"选择整组 · 装备、食物或药水",right,top+33,0xffdd99);
            if(minecraft.player!=null)for(int i=0;i<36;i++){
                int x=right+i%9*18,y=top+50+i/9*18;
                var s=minecraft.player.getInventory().getItem(i);
                g.fill(x,y,x+17,y+17,DispatchService.estimate(100,0,s)>40?0xff467368:0xff2a394b);
                g.renderItem(s,x,y);g.renderItemDecorations(font,s,x,y);
            }
            return;
        }
        int base=custom?minimum():Integer.parseInt(offer(list.selected)[3]);
        if (custom) {
            g.drawCenteredString(font,"×"+amount,right+span/2,top+34,0xffdd91);
            g.drawString(font,"保底 "+base+" 铜",right,top+55,0xffdc90);
            submit.active=reward>=base && reward<=1_000_000;
        } else g.drawString(font,"保底 "+base+" · 推荐 "+base*3/2+" 铜",right,top+36,0xffdc90);
        g.drawString(font,candidates.isEmpty()?"雇佣小队 · 暂无可派同伴":"随队同伴 "+crew.size()+"/3"+(candidates.size()>3?" · 滚轮切换":""),right,top+74,0xbbe3dd);
        g.fill(right,top+108,right+18,top+126,0xff495870);
        if(slot>=0)g.renderItem(gear(),right+1,top+109);
        g.drawString(font,"医疗 10% · 抚恤 20%",right,top+151,0xffdbac);
        g.drawString(font,insured?"已保 · 全灭返还装备":"未保 · 全灭将损失装备",right,top+163,insured?0x95eac9:0xff9788);
        int chance=DispatchService.estimate(rate(),crew.size(),gear());
        GuildRenderers.SegmentedBar.draw(g,right,top+190,span,chance);
        g.drawString(font,"预估成功率 "+chance+"%",right,top+177,0xffffff);
        submit.setMessage(Component.literal("发布并扣款 "+price()+" 铜"));
    }
}
