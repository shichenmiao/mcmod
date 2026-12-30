package com.example.isekai_life.guild.companion;

import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.guild.GuildLabels;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;
import static com.example.isekai_life.guild.Guild.*;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.at;

@Mod.EventBusSubscriber(modid="isekai_life")
public class Recall {
    record Request(UUID player,String id,ServerLevel source,ChunkPos chunk,int deadline,int ticket){}
    private static final Map<UUID,Request> pending=new HashMap<>();
    public static void remember(CompanionEntity c){
        if(!(c.level() instanceof ServerLevel l)||!c.profile.hasUUID("owner")||c.profile.contains("visiting")||c.mystery())return;
        var db=GuildHallSavedData.get(l);
        var h=db.find(c.profile.getUUID("owner"));
        if(h==null)return;
        var pos=child(child(h,"locations"),c.getUUID().toString());
        // Recruitment stores only a UUID and bond in the roster. Keep the name available across chunk unloads.
        String name=c.profile.getString("name");
        if(!name.isBlank()&&!name.equals(pos.getString("name"))){
            pos.putString("name",name);
            db.setDirty();
        }
        String dim=l.dimension().location().toString();
        if(pos.getLong("pos")==c.blockPosition().asLong()&&dim.equals(pos.getString("dim")))return;
        pos.putLong("pos",c.blockPosition().asLong());
        pos.putString("dim",dim);
        db.setDirty();
    }
    public static void start(ServerPlayer p,CompoundTag h,String id){
        var record=CompanionManager.roster(p).getCompound(id);
        require(!com.example.isekai_life.guild.dispatch.DispatchService.away(p,id),"同伴外派中");
        require(record.hasUUID("entity"),"无此同伴");
        UUID uuid=record.getUUID("entity");
        require(!pending.containsKey(uuid),"正在召回");
        var saved=h.getCompound("locations").getCompound(uuid.toString());
        for(var l:p.server.getAllLevels()){
            if(l.getEntity(uuid) instanceof CompanionEntity c)remember(c);
        }
        saved=h.getCompound("locations").getCompound(uuid.toString());
        for(var l:p.server.getAllLevels())if(l.dimension().location().toString().equals(saved.getString("dim"))){
            var pos=new ChunkPos(BlockPos.of(saved.getLong("pos")));
            pending.put(uuid,new Request(p.getUUID(),id,l,pos,p.server.getTickCount()+80,uuid.hashCode()));
            l.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT,pos,2,uuid.hashCode());
            return;
        }
        say(p,"未记录位置，旧存档需先加载一次同伴");
    }
    @SubscribeEvent public static void stop(net.minecraftforge.event.server.ServerStoppedEvent e){pending.clear();}
    @SubscribeEvent public static void finish(TickEvent.ServerTickEvent e){
        if(e.phase!=TickEvent.Phase.END)return;
        var it=pending.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();
            var r=entry.getValue();
            var p=e.getServer().getPlayerList().getPlayer(r.player);
            var body=r.source.getEntity(entry.getKey());
            if(p!=null&&body==null&&e.getServer().getTickCount()<r.deadline){
                r.source.getChunkSource().addRegionTicket(TicketType.POST_TELEPORT,r.chunk,2,r.ticket);
                continue;
            }
            r.source.getChunkSource().removeRegionTicket(TicketType.POST_TELEPORT,r.chunk,2,r.ticket);
            it.remove();
            if(p==null)continue;
            var h=GuildHallSavedData.get(p).find(p.getUUID());
            if(h==null||!local(p,h)||!(body instanceof CompanionEntity c)||!c.owned(p)){say(p,"召回失败，未找到原同伴");continue;}
            var dest=at(h,0,1,1);
            if(!p.level().isEmptyBlock(dest)||!p.level().isEmptyBlock(dest.above())){say(p,"请清空大门");continue;}
            if(c.teleportTo(p.serverLevel(),dest.getX()+.5,dest.getY(),dest.getZ()+.5,Set.of(),0,0)){
                if(p.serverLevel().getEntity(entry.getKey()) instanceof CompanionEntity arrived){
                    remember(arrived);
                    if(!arrived.profile.getString("job").isEmpty())arrived.profile.putLong("home",dest.asLong());
                }
                String name=c.profile.getString("name");
                if(name.isBlank()&&c.hasCustomName())name=c.getDisplayName().getString();
                say(p,"已集结 "+(name.isBlank()?GuildLabels.label(r.id):name));
            }
        }
    }
}
