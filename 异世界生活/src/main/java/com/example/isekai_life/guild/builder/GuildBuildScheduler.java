package com.example.isekai_life.guild.builder;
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

import net.minecraftforge.event.TickEvent;
import net.minecraft.world.phys.AABB;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.*;

@Mod.EventBusSubscriber(modid="isekai_life")
public class GuildBuildScheduler {
    private static final Map<CompoundTag,HallBuildTask> active=new IdentityHashMap<>();
    @SubscribeEvent public static void stop(net.minecraftforge.event.server.ServerStoppedEvent e){active.clear();}
    public static CompoundTag job(int slot,String old,String next) {
        var j=new CompoundTag();
        j.putInt("slot",slot);
        j.putInt("revision",2);
        j.putString("old",old);
        j.putString("next",next);
        return j;
    }
    public static void start(ServerLevel l,CompoundTag h,CompoundTag j) {
        require(!h.contains("construction"),"已有工程");
        if(j.getBoolean("initial")) {
            var all=GuildHallSavedData.get(l).halls;
            for(String id:all.getAllKeys()) {
                if(id.equals(h.getString("id")))continue;
                var other=all.getCompound(id);
                if(other.getString("dimension").equals(h.getString("dimension")))
                    require(!at(h,0,0,16).closerThan(at(other,0,0,other.getBoolean("spacious")?16:10),48),"与已有公会预留范围重叠");
            }
        }
        var plan=HallBuildTask.plan(l,h,j,true);
        h.put("construction",j);
        active.put(j,plan);
        GuildHallSavedData.get(l).setDirty();
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || e.getServer().getTickCount()%2!=0) return;
        var db=GuildHallSavedData.get(e.getServer().overworld());
        for(String id:new ArrayList<>(db.halls.getAllKeys())) {
            var h=db.halls.getCompound(id);
            if(!h.contains("construction")) continue;
            for(var l:e.getServer().getAllLevels()) if(l.dimension().location().toString().equals(h.getString("dimension")))
                advance(l,h,db);
        }
    }
    public static void control(ServerPlayer p,CompoundTag h,String command) {
        require("LEADER".equals(h.getCompound("members").getString(key(p))),"仅会长可操作");
        var j=h.getCompound("construction");
        require(!j.isEmpty(),"没有工程");
        if(command.equals("cancel")){
            j.putBoolean("rollback",true);
            j.remove("blocked");
        } else {
            require(j.contains("blocked"),"当前无阻挡");
            j.putLong("clear",j.getLong("blocked"));
        }
        GuildHallSavedData.get(p).setDirty();
    }
    private static void blocked(ServerLevel l,CompoundTag h,CompoundTag j,BlockPos pos){
        if(j.contains("blocked")&&j.getLong("blocked")==pos.asLong())return;
        j.putLong("blocked",pos.asLong());
        GuildHallSavedData.get(l).setDirty();
        for(var p:l.players())if(h.getCompound("members").contains(key(p)))say(p,"施工暂停 · 请移走障碍 "+pos.toShortString());
    }
    private static void rollback(ServerLevel l,CompoundTag h,CompoundTag j,HallBuildTask plan,GuildHallSavedData db){
        int i=j.getInt("cursor");
        for(int n=0;n<8&&i>0;n++){
            var step=plan.steps().get(i-1);
            var pos=step.pos();
            if(!l.isLoaded(pos))return;
            var undo=j.getCompound("undo").getCompound(""+(i-1));
            var live=l.getBlockState(pos);
            if(!undo.isEmpty()){
                var before=NbtUtils.readBlockState(l.holderLookup(net.minecraft.core.registries.Registries.BLOCK),undo);
                if(live!=before){
                    if((!live.isAir()&&!live.is(step.state().getBlock()))||l.getBlockEntity(pos) instanceof net.minecraft.world.Container c&&!c.isEmpty()){
                        blocked(l,h,j,pos);return;
                    }
                    if(!l.setBlock(pos,before,2|16)){blocked(l,h,j,pos);return;}
                }
            }
            j.putInt("cursor",--i);
            db.setDirty();
        }
        if(i>0)return;
        var pool=child(h,"pool");
        pool.putInt("steel",pool.getInt("steel")+j.getInt("paid"));
        active.remove(j);
        h.remove("construction");
        if(j.getBoolean("initial"))db.halls.remove(h.getString("id"));
        db.setDirty();
    }
    private static void advance(ServerLevel l,CompoundTag h,GuildHallSavedData db) {
        var j=h.getCompound("construction");
        var plan=active.computeIfAbsent(j,k->HallBuildTask.plan(l,h,k,false));
        if(j.contains("clear")){
            var obstacle=BlockPos.of(j.getLong("clear"));
            if(!l.isLoaded(obstacle))return;
            j.remove("clear");
            if(j.contains("blocked")&&obstacle.asLong()==j.getLong("blocked")&&l.getBlockEntity(obstacle)==null&&
                l.getBlockState(obstacle).getDestroySpeed(l,obstacle)>=0)l.destroyBlock(obstacle,true);
            db.setDirty();
        }
        if(j.getBoolean("rollback")){rollback(l,h,j,plan,db);return;}
        int i=j.getInt("cursor");
        for(int n=0;n<8 && i<plan.steps().size();n++) {
            var step=plan.steps().get(i);
            var pos=step.pos();
            if(!l.isLoaded(pos)) return;
            var live=l.getBlockState(pos);
            if(live!=step.state()) {
                if(i<plan.clearing()) {
                    if(!live.is(step.original().getBlock())
                        || l.getBlockEntity(pos) instanceof net.minecraft.world.Container c&&!c.isEmpty()){blocked(l,h,j,pos);return;}
                } else if(!live.isAir()){blocked(l,h,j,pos);return;}
                if(!l.setBlock(pos,step.state(),2|16)){blocked(l,h,j,pos);return;}
                child(j,"undo").put(""+i,NbtUtils.writeBlockState(live));
            }
            j.remove("blocked");
            j.putString("phase",i<plan.clearing()?"CLEARING":"BUILDING");
            j.putInt("cursor",++i);
            db.setDirty();
        }
        if(i<plan.steps().size()) return;
        var exit=at(h,0,1,1);
        if(!l.isLoaded(exit)) return;
        for(var p:l.players()) {
            int slot=j.getInt("slot");
            var c=center(h,slot);
            int radius=radius(h,slot);
            var box=new AABB(c).inflate(radius,0,radius).expandTowards(0,19,0);
            if(!box.intersects(p.getBoundingBox())&&!(j.getBoolean("initial")&&
                new AABB(center(h,5)).inflate(radius(h,5),0,radius(h,5)).expandTowards(0,16,0).intersects(p.getBoundingBox())))continue;
            for(int z=1;z<=4;z++) {
                var safe=at(h,0,1,z);
                if(l.isLoaded(safe)&&l.isEmptyBlock(safe)&&l.isEmptyBlock(safe.above())&&l.getBlockState(safe.below()).isSolid()) {
                    p.teleportTo(safe.getX()+.5,safe.getY(),safe.getZ()+.5);
                    break;
                }
            }
        }
        h.merge(j.getCompound("commit"));
        if(j.getInt("revision")>=2){
            child(h,"woodStone").putBoolean(""+j.getInt("slot"),true);
            if(j.getBoolean("initial"))child(h,"woodStone").putBoolean("5",true);
            if(j.getInt("slot")==5&&h.getInt("dorm")>=2){
                var pos=at(h,-2,1,h.getBoolean("spacious")?19:13);
                if(l.isLoaded(pos)&&l.isEmptyBlock(pos)&&l.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class,new AABB(pos)).isEmpty())
                    l.addFreshEntity(new net.minecraft.world.entity.decoration.ArmorStand(l,pos.getX()+.5,pos.getY(),pos.getZ()+.5));
            }
        }
        h.remove("construction");
        active.remove(j);
        db.setDirty();
    }
}
