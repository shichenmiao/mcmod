package com.example.isekai_life.guild.quest;
import com.example.isekai_life.guild.*;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.registry.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import static com.example.isekai_life.guild.Guild.*;

import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.*;
import net.minecraft.util.profiling.ProfilerFiller;

public class CommissionTemplateManager extends SimpleJsonResourceReloadListener {
    record Template(String id,String rank,String target,int min,int max,int reward,int level) {}
    static volatile List<Template> templates=List.of();
    public CommissionTemplateManager(){ super(new Gson(),"commissions"); }
    protected void apply(Map<ResourceLocation,JsonElement> data, ResourceManager resources,ProfilerFiller profiler) {
        var list=new ArrayList<Template>();
        data.forEach((id,value)->{
            if(!id.getNamespace().equals("isekai_life"))return;
            var j=value.getAsJsonObject();
            var t=new Template(id.getPath(),j.has("rank")?j.get("rank").getAsString():"F",j.get("target").getAsString(),j.get("min").getAsInt(),
                j.get("max").getAsInt(),j.get("reward").getAsInt(),j.has("guildLevel")?j.get("guildLevel").getAsInt():1);
            require(t.min>0&&t.max>=t.min&&t.max<=10000&&t.reward>=0,"委托数值无效 "+id);
            list.add(t);
        });
        templates=List.copyOf(list);
    }
    public record Offer(String id,String target,String rank,boolean hunt,int base,int seconds,Item loot,int amount){}
    public static List<Offer> offers(ServerPlayer p,CompoundTag hall){
        var list=new ArrayList<Offer>();
        int seconds=com.example.isekai_life.guild.slot.HallSlotManager.level(hall,"war_room")>0?96:120;
        for(var t:templates){
            if(t.level>hall.getInt("level")||!GuildQuestManager.eligible(p,t.rank))continue;
            var key=ResourceLocation.tryParse(t.target);
            if(key==null)continue;
            var item=net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(key);
            boolean hunt=item==null||item==Items.AIR;
            if(hunt&&!net.minecraftforge.registries.ForgeRegistries.ENTITY_TYPES.containsKey(key))continue;
            if(com.example.isekai_life.guild.dispatch.DispatchService.bossLoot(t.target)!=null)continue;
            list.add(new Offer(t.id,t.target,t.rank,hunt,Math.min(1000000,Math.max(100,t.reward)),seconds,
                hunt?Items.EMERALD:item,hunt?1:Math.min(t.min,item.getMaxStackSize())));
        }
        var kills=person(p).getCompound("defeated");
        for(String id:kills.getAllKeys()){
            var loot=com.example.isekai_life.guild.dispatch.DispatchService.bossLoot(id);
            if(kills.getBoolean(id)&&loot!=null)list.add(new Offer(id,id,"A",true,1000,seconds,loot,1));
        }
        list.sort(Comparator.comparing(Offer::hunt).thenComparing(Offer::id));
        return list;
    }
    public static CompoundTag board(ServerPlayer p) {
        var d=person(p);
        int level=com.example.isekai_life.guild.currency.IsekaiCurrency.level(p);
        var pool=templates.stream().filter(t->t.level<=level&&GuildQuestManager.eligible(p,t.rank)).toList();
        var board=d.getCompound("board");
        long day=p.server.overworld().getDayTime()/24000;
        if(!pool.isEmpty()&&(!d.contains("board")||board.getLong("day")!=day)) {
            board=new CompoundTag();
            board.putLong("day",day);
            var r=p.getRandom();
            int total=4+r.nextInt(5);
            for(int i=1;i<=total;i++) {
                var t=pool.get(r.nextInt(pool.size()));
                var card=child(board,""+i);
                card.putString("id",t.id);
                card.putString("rank",t.rank);
                card.putString("target",t.target);
                card.putInt("count",t.min+r.nextInt(t.max-t.min+1));
                card.putInt("reward",t.reward);
                card.putInt("chisels", t.rank.equals("F") ? 3 : 6);
            }
            d.put("board",board);
        }
        for(String key:new HashSet<>(board.getAllKeys())){
            if(!board.contains(key,10))continue;
            var card=board.getCompound(key);
            var template=pool.stream().filter(t->t.id.equals(card.getString("id"))).findFirst();
            if(template.isEmpty())board.remove(key);
            else card.putString("rank",template.get().rank);
        }
        return board;
    }
}
