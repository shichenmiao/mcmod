package com.example.isekai_life.guild.companion;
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
import net.minecraftforge.event.*;
import net.minecraftforge.registries.ForgeRegistries;
import com.example.isekai_life.guild.slot.HallSlotManager;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.at;

@Mod.EventBusSubscriber(modid="isekai_life")
public class CompanionManager extends SimpleJsonResourceReloadListener {
    public static final String RANKS="FEDCBAS";
    private static volatile Map<String,CompoundTag> stories=Map.of();
    public static Map<String,CompoundTag> stories(){return stories;}
    public CompanionManager(){super(new Gson(),"companions");}
    @SubscribeEvent public static void reload(AddReloadListenerEvent e){e.addListener(new CompanionManager());}
    protected void apply(Map<ResourceLocation,JsonElement> data,ResourceManager rm,ProfilerFiller profiler){
        var map=new TreeMap<String,CompoundTag>();
        data.forEach((id,val)->{
            if(!id.getNamespace().equals("isekai_life"))return;
            var json=val.getAsJsonObject();
            var n=new CompoundTag();
            for(String key:List.of("name","rank","role"))n.putString(key,json.get(key).getAsString());
            for(String key:List.of("stats","growth")){
                var values=new Gson().fromJson(json.get(key),int[].class);
                require(values.length==6,"六维属性无效");
                n.putIntArray(key,values);
            }
            var quest=json.getAsJsonObject("sideQuest");
            n.putString("item",quest.get("item").getAsString());
            n.putInt("cost",quest.get("count").getAsInt());
            map.put(id.getPath(),n);
        });
        stories=Map.copyOf(map);
    }
    static int rank(ServerPlayer p){return Math.max(0,RANKS.indexOf(person(p).getString("rank")));}
    static CompoundTag roster(ServerPlayer p){return child(person(p),"companions");}
    public static CompanionEntity get(ServerPlayer p,String id) {
        var record=roster(p).getCompound(id);
        if(record.hasUUID("entity"))for(var l:p.server.getAllLevels())
            if(l.getEntity(record.getUUID("entity")) instanceof CompanionEntity c&&c.owned(p))return c;
        throw new IllegalArgumentException("同伴不在已加载区域");
    }
    @SubscribeEvent public static void daily(TickEvent.PlayerTickEvent e) {
        if(!(e.player instanceof ServerPlayer p)||e.phase!=TickEvent.Phase.END||p.tickCount%40!=0)return;
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||h.contains("construction")||!local(p,h))return;
        long day=p.server.overworld().getDayTime()/24000+1;
        if(h.getLong("rosterDay")==day)return;
        var visitors=new CompoundTag();
        var r=p.getRandom();
        for(int i=0;i<1+HallSlotManager.level(h,"tavern");i++) {
            var n=child(visitors,"guest"+day+"_"+i);
            n.putString("name",List.of("澄","伊芙","林恩","暮雨","安禾").get(r.nextInt(5)));
            n.putString("role",List.of("swordsman","priest","berserker","assassin").get(r.nextInt(4)));
            n.putString("trait",List.of("坚韧","敏捷","强壮").get(r.nextInt(3)));
            int[] stats=new int[6];
            for(int k=0;k<6;k++)stats[k]=5+r.nextInt(8);
            stats[List.of("强壮","敏捷","坚韧").indexOf(n.getString("trait"))]+=4;
            n.putIntArray("stats",stats);
            n.putIntArray("growth",new int[]{1,1,1,1,1,1});
        }
        int place=0;
        for(String id:visitors.getAllKeys()){
            var visitor=visitors.getCompound(id);
            var body=CompanionEntity.spawn(p,h,id,visitor.copy());
            var pos=at(h,-3+2*place++,1,2);
            body.moveTo(pos.getX()+.5,pos.getY(),pos.getZ()+.5);
            body.profile.putString("visiting",h.getString("id"));
            body.profile.putLong("expires",day*24000);
            visitor.putUUID("visitor",body.getUUID());
        }
        h.put("visitors",visitors);
        h.putLong("rosterDay",day);
        GuildHallSavedData.get(p).setDirty();
        if(rank(p)<=2&&r.nextFloat()<.18f) {
            var mystery=new CompoundTag();
            mystery.putString("name","？？？");
            mystery.putString("role","mystery");
            mystery.putLong("expires",day*24000);
            CompanionEntity.spawn(p,h,"mystery",mystery);
        }
    }
    public static void action(ServerPlayer p,CompoundTag h,String[] a) {
        var team=roster(p);
        var guests=h.getCompound("visitors");
        int cap=Math.min(4,h.getInt("level"));
        if(a[0].equals("roster")){
            say(p,"同行上限 "+cap+" · 地下城推荐 1~2 人 / 野外 Boss 推荐 3~4 人");
            for(String id:stories.keySet()) {
                var n=stories.get(id);
                say(p,id+" "+n.getString("name")+" "+n.getString("rank")+" 支线交付 "+n.getString("item")+" ×"+n.getInt("cost"));
            }
            for(String id:guests.getAllKeys()) {
                var n=guests.getCompound(id);
                say(p,id+" "+n.getString("name")+" "+n.getString("role")+" "+n.getString("trait"));
            }
            for(String id:team.getAllKeys())say(p,id+" 好感 "+team.getCompound(id).getInt("bond")+" "+team.getCompound(id).getString("job"));
            return;
        }
        if(a[0].equals("advance")){
            int next=rank(p)+1;
            require(next>=2&&next<=6&&person(p).getInt("completed")>=5*(next-1),"需先升 E，之后每 5 单可晋升一级");
            String nextRank=RANKS.substring(next,next+1);
            person(p).putString("rank",nextRank);
            say(p,"已晋升 "+RANKS.charAt(next));
            com.example.isekai_life.guild.mainline.MainlineEventTracker.onRankChanged(p,nextRank);
            return;
        }
        String id=a[1];
        if(a[0].equals("sidequest")){
            var n=stories.get(id);
            require(n!=null&&com.example.isekai_life.guild.quest.GuildQuestManager.eligible(p,n.getString("rank"))&&!person(p).getBoolean("side_"+id),"支线不可用");
            var stack=p.getMainHandItem();
            require(n.getString("item").equals(ForgeRegistries.ITEMS.getKey(stack.getItem()).toString())&&stack.getCount()>=n.getInt("cost"),"请手持任务物品");
            stack.shrink(n.getInt("cost"));
            person(p).putBoolean("side_"+id,true);
            say(p,"支线已完成，可选择 recruit "+id);
            return;
        }
        require(!com.example.isekai_life.guild.dispatch.DispatchService.away(p,id),"同伴外派中");
        if(a[0].equals("dismiss")){get(p,id).leave(p);return;}
        if(a[0].equals("train")) {
            var c=get(p,id);
            require(HallSlotManager.level(h,"training_dojo")>0&&c.distanceTo(p)<10,"需要演武场及附近的同伴");
            c.heal(10);
            c.grow(p);
            return;
        }
        long count=team.getAllKeys().stream().filter(k->team.getCompound(k).getString("job").isEmpty()).count();
        if(a[0].equals("home")||a[0].equals("follow")){
            var c=get(p,id);
            boolean follow=a[0].equals("follow");
            if(follow)require(count<cap,"同行已满");
            else require(c.profile.getInt("bond")==100&&Set.of("farm","repair","assist","patrol").contains(a[2]),"需要满好感和有效劳作");
            String job=follow?"":a[2];
            c.profile.putString("job",job);
            team.getCompound(id).putString("job",job);
            c.profile.putLong("home",p.blockPosition().asLong());
            c.profile.putString("homeDim",p.level().dimension().location().toString());
            c.teleportTo(p.serverLevel(),p.getX(),p.getY(),p.getZ(),Set.of(),0,0);
            return;
        }
        require(id.length()<=60&&count<cap&&!team.contains(id),"队伍已满或已招募");
        var n=stories.get(id);
        if(n!=null) require(com.example.isekai_life.guild.quest.GuildQuestManager.eligible(p,n.getString("rank"))&&person(p).getBoolean("side_"+id),"请先完成支线");
        else {require(guests.contains(id),"没有此人");n=guests.getCompound(id);}
        var c=CompanionEntity.spawn(p,h,id,n.copy());
        if(n.hasUUID("visitor")&&p.serverLevel().getEntity(n.getUUID("visitor")) instanceof CompanionEntity guest)guest.discard();
        var record=child(team,id);
        record.putUUID("entity",c.getUUID());
        Recall.remember(c);
        record.putInt("bond",50);
        if(id.equals("shichen_clone")&&(person(p).getBoolean("shichen_egg_steak_gifted")||person(p).getBoolean("hiddenBond"))){
            c.bond(p,15);
            say(p,"时辰 · 那次你请我吃牛排，这次换我守护你。");
        }
        guests.remove(id);
        say(p,"已招募 "+n.getString("name"));
        com.example.isekai_life.guild.mainline.MainlineEventTracker.onCompanionRecruited(p,id);
    }
}
