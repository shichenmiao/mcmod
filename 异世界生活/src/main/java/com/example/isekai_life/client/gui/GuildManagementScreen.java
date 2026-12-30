package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.npc.DeskPacket;
import com.example.isekai_life.guild.slot.HallSlotManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import java.util.regex.Pattern;
import static com.example.isekai_life.client.gui.GuildUiTheme.*;

public class GuildManagementScreen extends ReceptionistScreen {
    private static final Pattern BUILD=Pattern.compile("槽 (\\d+)\\s+(新建|升级|改建) · (.+) (Lv\\..+)");
    private static final List<net.minecraft.world.item.Item> ICONS=List.of(Items.ANVIL,Items.BREWING_STAND,
            Items.BREAD,Items.AMETHYST_SHARD,Items.BOOK,Items.CHEST,Items.TARGET,Items.WHEAT,Items.MAP);
    private String filter="",selected="";
    GuildManagementScreen(DeskPacket packet){super(packet);}

    void heading(GuiGraphics g){
        line(g,"协会管理  /  "+data.greeting(),left+10,top+9,w-20,GOLD);
        hint(left+8,top+6,w-16,16,data.greeting());
        line(g,"锻钢 "+data.outfit()+"%",left+10,top+25,64,TEAL);
        bar(g,left+77,top+25,w-88,data.outfit());
    }
    void manage(){
        // Construction replaces the normal page rows, including the warehouse.
        if(data.page()==3&&data.actions().stream().allMatch(a->a.isEmpty()||a.startsWith("craft "))
                &&!data.rows().contains("刷新施工状态")){
            var box=addRenderableWidget(new EditBox(font,left+9,body+1,w-18,16,Component.literal("检索")));
            box.setHint(Component.literal("搜索物品或配方"));
            box.setValue(filter);
            box.setResponder(this::search);
            search(filter);
            return;
        }
        Set<String> slots=new TreeSet<>();
        if(data.page()==1)for(String key:data.actions()){
            String[] parts=key.split(" ");
            if(parts.length==3&&parts[0].equals("slot"))slots.add(parts[1]);
        }
        if(!slots.contains(selected))selected="";
        if(!slots.isEmpty()){
            int x=left+7;
            filterButton(x,"");
            for(String id:slots)filterButton(x+=52,id);
        }
        viewport(body+(slots.isEmpty()?0:21));
        empty("暂无可用项目","扩建大厅或建设对应设施后再来查看");
        for(int i=0;i<pairedRows();i++){
            String key=cmd(i),raw=row(i),text=raw.split("[|]",2)[0];
            var m=BUILD.matcher(text);
            if(key.startsWith("slot ")&&m.matches()){
                if(!selected.isEmpty()&&!selected.equals(m.group(1)))continue;
                int index=HallSlotManager.TYPES.indexOf(key.substring(key.lastIndexOf(' ')+1));
                var stack=new ItemStack(index>=0&&index<ICONS.size()?ICONS.get(index):Items.BRICKS);
                int a=flow.add(32,raw.replace('|','\n'),(g,x,y,d,hot)->{
                    paper(g,x,y,d,32,hot);
                    slot(g,x+5,y+6,20,20,false);
                    g.renderItem(stack,x+7,y+8);
                    line(g,"槽 "+m.group(1)+"  ·  "+m.group(3),x+31,y+5,d-98,PAPER);
                    line(g,m.group(4),x+31,y+18,d-98,GOLD);
                });
                action(flow.w-59,a+7,54,m.group(2),m.group(2).equals("改建")?GOLD:TEAL,key);
            }else{
                String[] fields=text.split(" · |   ",2);
                String verb=switch(key.split(" ",2)[0]){
                    case "bag"->"捐赠";case "warehouse"->"转入";case "hall"->"扩建";
                    case "dorm"->"升级";case "release"->"释放";case "accept"->"批准";
                    case "promote"->"任命";case "demote"->"撤销";case "cancel"->"撤销";
                    case "clear"->"清理";case "quota"->"切换";case "home"->"安排";
                    case "dismiss"->"解散";case "follow"->"同行";case "respec"->"重置";
                    case "harvest","ranch"->"领取";case "warp"->"传送";case "train","dojo"->"训练";
                    case ""->text.equals("刷新施工状态")?"刷新":"";
                    default->"办理";
                };
                entry(fields[0],fields.length>1?fields[1]:"",verb,key,raw.replace('|','\n'));
            }
        }
        footer="协会管理  ·  "+flow.tiles.stream().filter(t->t.h()>18).count()+" 项  ·  滚轮浏览";
    }
    private void filterButton(int x,String id){
        button(x,body,49,(selected.equals(id)?"§6":"")+(id.isEmpty()?"全部":"槽 "+id),()->{
            selected=id;flow=null;rebuildWidgets();
        });
    }
    private void search(String value){
        filter=value;
        viewport(body+21);
        int items=0,recipes=0,columns=flow.w/40;
        List<Integer> craft=new ArrayList<>();
        for(int i=0;i<pairedRows();i++){
            String raw=row(i),key=cmd(i);
            if(key.startsWith("craft ")){
                if((raw+key).contains(value))craft.add(i);
                continue;
            }
            String[] pair=raw.split(" ",2);
            if(pair.length!=2||!pair[1].matches("[0-9]+"))continue;
            var id=ResourceLocation.tryParse(pair[0]);
            if(id==null)continue;
            var item=ForgeRegistries.ITEMS.getValue(id);
            if(item==null)continue;
            var stack=new ItemStack(item);
            String name=stack.getHoverName().getString();
            if(!(raw+name).contains(value))continue;
            int a=items%columns*40,b=items/columns*23;
            flow.tiles.add(new Flow.Tile(a,b,38,21,name+" ×"+pair[1],(g,x,y,d,hot)->{
                slot(g,x,y,d,21,hot);
                g.renderItem(stack,x+2,y+2);
                line(g,pair[1],x+19,y+6,18,PAPER);
            }));
            items++;
            flow.end=b+24;
        }
        for(int i:craft){
            entry(row(i),"快捷合成","合成",cmd(i),row(i));
            recipes++;
        }
        empty("未找到物品或配方","请检查仓库库存或更换关键词");
        footer="库存 "+items+" 种  ·  快捷合成 "+recipes+" 项";
    }
}
