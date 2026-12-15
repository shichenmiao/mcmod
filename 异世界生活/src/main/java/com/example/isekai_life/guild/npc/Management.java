package com.example.isekai_life.guild.npc;

import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.GuildLabels;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.guild.facility.Facilities;
import com.example.isekai_life.guild.slot.HallSlotManager;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.*;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;
import static com.example.isekai_life.guild.Guild.*;
import static com.example.isekai_life.guild.npc.DeskPacket.row;

public class Management {
    static final List<String> NAMES=List.of("锻钢铁匠铺","秘法炼金","冒险者酒馆","秘宝鉴定","魔导书库","物流仓库","演武场","生态温室","远征沙盘");
    public static void open(ServerPlayer p,int page,String input) {
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||page<0||page>4)return;
        boolean remote=!local(p,h);
        if(remote&&page!=4)return;
        var rows=new ArrayList<String>();
        var actions=new ArrayList<String>();
        int lv=h.getInt("level"),steel=h.getCompound("pool").getInt("steel");
        String title="大厅 Lv."+lv+"   宿舍 Lv."+h.getInt("dorm")+"   锻钢 "+steel;
        if(h.contains("construction")&&!remote){
            var j=h.getCompound("construction");
            title="施工 "+j.getString("phase")+" · "+j.getInt("cursor");
            row(rows,actions,"刷新施工状态","");
            if(j.contains("blocked")){
                title="阻挡 "+net.minecraft.core.BlockPos.of(j.getLong("blocked")).toShortString();
                row(rows,actions,"强制清理当前阻挡 · 不清除方块实体","clear");
            }
            if(j.getBoolean("rollback"))title="正在撤销 · 剩余 "+j.getInt("cursor");
            else row(rows,actions,"撤销施工 · 退回 "+j.getInt("paid")+" 锻钢","cancel");
        }else if(page==0){
            row(rows,actions,"捐赠锻钢（2铁+1钻 / 铁匠铺购买）×"+p.getInventory().countItem(ModItems.FORGE_STEEL_INGOT.get()),"bag");
            row(rows,actions,"从仓库转入筹备池","warehouse");
            if(person(p).contains("bed"))row(rows,actions,"释放个人床位","release");
            if(lv<5)row(rows,actions,"扩建主厅 → Lv."+(lv+1)+"   锻钢 "+4*(lv+1),"hall");
            if(h.getInt("dorm")<4)row(rows,actions,"升级宿舍   锻钢 "+4*(h.getInt("dorm")+1),"dorm");
            for(String id:h.getCompound("requests").getAllKeys()){
                var name=h.getCompound("requests").getString(id);
                row(rows,actions,"批准入会 "+name,"accept "+name);
            }
            for(var player:p.server.getPlayerList().getPlayers())if(player!=p&&h.getCompound("members").contains(key(player))){
                boolean officer="OFFICER".equals(h.getCompound("members").getString(key(player)));
                row(rows,actions,(officer?"撤销管理 ":"任命管理 ")+player.getScoreboardName(),(officer?"demote ":"promote ")+player.getScoreboardName());
            }
        } else if(page==1){
            for(int i=1;i<lv;i++){
                var slot=h.getCompound("slot"+i);
                for(int k=0;k<NAMES.size();k++){
                    String type=HallSlotManager.TYPES.get(k);
                    if(HallSlotManager.slot(h,type)!=0&&HallSlotManager.slot(h,type)!=i)continue;
                    boolean same=type.equals(slot.getString("type"));
                    int next=same?slot.getInt("level")+1:Math.max(1,h.getCompound("merchantHistoryLevels").getInt(type));
                    if(next<=3)row(rows,actions,"槽 "+i+"   "+(same?"升级":slot.getInt("level")==0?"新建":"改建")+" · "+NAMES.get(k)+" Lv."+next+"   锻钢 "+next*4,"slot "+i+" "+type);
                }
            }
            if(rows.isEmpty())row(rows,actions,"大厅二级开放首个扩建槽","");
        } else if(page==2){
            for(int k=0;k<5;k++){
                String type=HallSlotManager.TYPES.get(k);
                if(HallSlotManager.level(h,type)==0)continue;
                String detail=List.of("精修 / 买锻钢 100 铜 · 潜行淬火 200","收购素材 / 灵药 60 铜","宴会 80 铜","鉴定 40 铜 · 副手凭证抵扣","空手购刻凿×12 60 铜 / 剥离附魔 150 铜").get(k);
                row(rows,actions,NAMES.get(k)+" · "+detail,"shop "+type);
                var jobs=person(p).getCompound("dispatch");
                for(String id:jobs.getAllKeys())if("READY".equals(jobs.getCompound(id).getString("state")))
                    row(rows,actions,NAMES.get(k)+" · 空投小队 #"+id,"shop "+type+" "+id);
            }
            if(HallSlotManager.level(h,"guild_warehouse")==3)
                for(String type:com.example.isekai_life.guild.facility.Logistics.TYPES)
                    row(rows,actions,"出发自动补给 · "+type+" ×"+person(p).getCompound("quota").getInt(type)+"   点击切换 0~4","quota "+type);
            if(HallSlotManager.level(h,"tavern")>0)row(rows,actions,"打听遗迹 · 25 铜","rumor");
            if(HallSlotManager.level(h,"training_dojo")>0){
                row(rows,actions,"启动木桩训练","dojo");
                row(rows,actions,"免费重置职业技能 · 返还所有已学点数","respec");
                for(String id:person(p).getCompound("companions").getAllKeys())row(rows,actions,"同伴特训 "+id,"train "+id);
            }
            if(HallSlotManager.level(h,"eco_greenhouse")>0)row(rows,actions,"收取温室副产物","harvest");
            if(HallSlotManager.level(h,"eco_greenhouse")>=2){
                long left=Math.max(0,h.getLong("culture")-p.level().getGameTime());
                row(rows,actions,left>0?"核心培育 "+(100-left/24)+"%":"投入主手魔物核心 · 120 秒","culture");
                row(rows,actions,"领取牧场产物和触媒 · 持桶取奶","ranch");
            }
            if(HallSlotManager.level(h,"appraisal")>0)row(rows,actions,"两件同款饰品换鉴定凭证","exchange");
            if(HallSlotManager.level(h,"arcane_library")>=3)
                for(String id:person(p).getCompound("nodes").getAllKeys())row(rows,actions,"星界传送 "+id,"warp "+id);
        } else if(page==3){
            var items=new TreeMap<String,Integer>();
            for(var c:Facilities.stores(p,h))for(int i=0;i<c.getContainerSize();i++){
                var s=c.getItem(i);
                if(!s.isEmpty())items.merge(ForgeRegistries.ITEMS.getKey(s.getItem()).toString(),s.getCount(),Integer::sum);
            }
            items.forEach((id,n)->row(rows,actions,id+" "+n,""));
            if(!items.isEmpty())for(var recipe:p.server.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)){
                if(!(recipe instanceof ShapedRecipe||recipe instanceof ShapelessRecipe)||recipe.getId().toString().length()>70)continue;
                if(recipe.getIngredients().stream().filter(i->!i.isEmpty()).allMatch(i->Arrays.stream(i.getItems())
                    .anyMatch(s->items.containsKey(ForgeRegistries.ITEMS.getKey(s.getItem()).toString()))))
                    row(rows,actions,recipe.getResultItem(p.level().registryAccess()).getHoverName().getString(),"craft "+recipe.getId());
                if(actions.size()>500)break;
            }
        } else {
            if(HallSlotManager.level(h,"arcane_library")>=3){
                row(rows,actions,"登记当前维度星界节点","node");
                row(rows,actions,"返回公会 · 100 铜","return");
            }
            for(String id:person(p).getCompound("companions").getAllKeys()){
                for(String job:List.of("farm","repair","assist","patrol"))row(rows,actions,GuildLabels.label(id)+" · "+GuildLabels.label(job),"home "+id+" "+job);
                row(rows,actions,id+" · 恢复同行","follow "+id);
                row(rows,actions,id+" · 解散并寄回装备","dismiss "+id);
            }
        }
        if(!h.contains("construction")&&(page==0||page==1)){
            int stock=steel+Facilities.stores(p,h).stream().mapToInt(c->c.countItem(ModItems.FORGE_STEEL_INGOT.get())).sum();
            for(int i=0;i<actions.size();i++){
                var cmd=actions.get(i);
                if(!(cmd.equals("hall")||cmd.equals("dorm")||cmd.startsWith("slot ")))continue;
                String label=rows.get(i);
                int cost=Integer.parseInt(label.substring(label.lastIndexOf(' ')+1));
                String requirements=(manager(p,h)?"+":"-")+"会长或管理权限|"+
                    (stock>=cost?"+锻钢充足":"-缺锻钢 "+(cost-stock));
                if(cmd.equals("hall"))requirements+="|"+(h.getInt("milestone")>=lv+1?"+里程碑已达成":"-需里程碑 "+(lv+1));
                if(cmd.equals("dorm"))requirements+="|"+(lv>h.getInt("dorm")?"+大厅等级满足":"-需大厅 Lv."+(h.getInt("dorm")+1));
                rows.set(i,label+"|"+requirements);
            }
        }
        if(!input.isEmpty()&&actions.contains(input)){
            if(input.equals("clear")||input.equals("cancel")){
                try{com.example.isekai_life.guild.builder.GuildBuildScheduler.control(p,h,input);}
                catch(IllegalArgumentException ex){say(p,ex.getMessage());}
            }else if(input.equals("bag")||input.equals("warehouse")){
                boolean bag=input.equals("bag");
                if(bag||manager(p,h)){
                    var containers=bag?List.<net.minecraft.world.Container>of(p.getInventory()):Facilities.stores(p,h);
                    for(var c:containers)for(int i=0;i<c.getContainerSize();i++){
                        if(c.getItem(i).is(ModItems.FORGE_STEEL_INGOT.get())){
                            int n=Math.min(Integer.MAX_VALUE-steel,c.getItem(i).getCount());
                            steel+=c.removeItem(i,n).getCount();
                            c.setChanged();
                        }
                    }
                    child(h,"pool").putInt("steel",steel);
                    GuildHallSavedData.get(p).setDirty();
                }
            }else Guild.run(p,input);
            open(p,page,"");
            return;
        }
        NetworkHandler.sendToPlayer(p,new DeskPacket(-2,page,Math.min(100,(int)(100L*steel/(4*(lv+1)))),title,rows,actions));
    }
}
