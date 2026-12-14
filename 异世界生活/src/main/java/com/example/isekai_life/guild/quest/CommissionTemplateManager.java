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
    record Template(String id,String rank,String target,int min,int max,int reward) {}
    static volatile List<Template> templates=List.of();
    public CommissionTemplateManager(){ super(new Gson(),"commissions"); }
    protected void apply(Map<ResourceLocation,JsonElement> data, ResourceManager resources,ProfilerFiller profiler) {
        var list=new ArrayList<Template>();
        data.forEach((id,value)->{
            if(!id.getNamespace().equals("isekai_life"))return;
            var j=value.getAsJsonObject();
            var t=new Template(id.getPath(),j.has("rank")?j.get("rank").getAsString():"F",j.get("target").getAsString(),j.get("min").getAsInt(),
                j.get("max").getAsInt(),j.get("reward").getAsInt());
            require(t.min>0&&t.max>=t.min&&t.max<=10000&&t.reward>=0,"委托数值无效 "+id);
            list.add(t);
        });
        templates=List.copyOf(list);
    }
    public static CompoundTag board(ServerPlayer p) {
        var d=person(p);
        var pool=templates.stream().filter(t->GuildQuestManager.eligible(p,t.rank)).toList();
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
