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
        j.putInt("revision",3);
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
        evacuate(l,h,j);
        h.remove("reclaimPlan");
        h.put("construction",j);
        active.put(j,plan);
        GuildHallSavedData.get(l).setDirty();
    }
    private static void evacuate(ServerLevel l,CompoundTag h,CompoundTag j){
        for(int slot:j.getBoolean("initial")?new int[]{0,5}:new int[]{j.getInt("slot")}){
            int r=radius(h,slot)+(slot==5&&h.contains("entryOffset")?1:0);
            var box=new AABB(center(h,slot)).inflate(r,0,r).expandTowards(0,19,0).expandTowards(0,-6,0);
            for(var entity:l.getEntities((net.minecraft.world.entity.Entity)null,box,e->e instanceof net.minecraft.world.entity.player.Player||
                e instanceof com.example.isekai_life.guild.companion.CompanionEntity)){
                BlockPos safe=null;
                for(int dy:new int[]{0,-1,1,-2,2,-3,3})for(int dx:new int[]{0,1,-1,2,-2}){
                    if(safe!=null)break;
                    var spot=at(h,dx,1+dy,-2);
                    if(l.isLoaded(spot)&&l.isEmptyBlock(spot)&&l.isEmptyBlock(spot.above())&&
                        l.getBlockState(spot.below()).isFaceSturdy(l,spot.below(),Direction.UP))safe=spot;
                }
                require(safe!=null,"请在大门外两格处预留安全落脚点");
                entity.stopRiding();
                entity.teleportTo(safe.getX()+.5,safe.getY(),safe.getZ()+.5);
                if(entity instanceof net.minecraft.world.entity.Mob mob)mob.getNavigation().stop();
            }
        }
    }
    public static void reclaim(ServerPlayer p,CompoundTag h){
        var l=p.serverLevel();
        require("LEADER".equals(h.getCompound("members").getString(key(p)))&&local(p,h),"仅会长可回收");
        require(l.getBlockState(BlockPos.of(h.getLong("origin"))).is(ModBlocks.STONE_GUILD.get()),"基石已移除");
        require(h.contains("reclaimPlan")&&l.getGameTime()-h.getLong("builtTick")<1200&&!h.contains("construction"),"仅首次完工后 60 秒内可回收");
        require(h.getCompound("pool").getInt("steel")==0&&person(p).getCompound("dispatch").isEmpty()&&person(p).getCompound("orders").isEmpty()&&h.getCompound("members").size()==1&&h.getCompound("beds").isEmpty(),"已有物资、成员、床位或委托");
        var j=h.getCompound("reclaimPlan");
        var plan=HallBuildTask.plan(l,h,j,false);
        for(var s:plan.steps()){
            require(l.isLoaded(s.pos())&&l.getBlockState(s.pos()).is(s.state().getBlock())&&
                !(l.getBlockEntity(s.pos()) instanceof net.minecraft.world.Container c&&!c.isEmpty()),"请检查建筑改动或容器 "+s.pos().toShortString());
        }
        evacuate(l,h,j);
        var db=GuildHallSavedData.get(p);
        j.putBoolean("rollback",true);
        h.remove("reclaimPlan");
        h.put("construction",j);
        while(j.getInt("cursor")>0){
            int cursor=j.getInt("cursor");
            rollback(l,h,j,plan,db);
            if(cursor==j.getInt("cursor"))return;
        }
        l.removeBlock(BlockPos.of(h.getLong("origin")),false);
        person(p).remove("stone");
        give(p,new ItemStack(ModItems.CORNERSTONE.get()));
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if(e.phase!=TickEvent.Phase.END || e.getServer().getTickCount()%2!=0) return;
        var db=GuildHallSavedData.get(e.getServer().overworld());
        for(String id:new ArrayList<>(db.halls.getAllKeys())) {
            var h=db.halls.getCompound(id);
            if(h.contains("reclaimPlan")&&e.getServer().overworld().getGameTime()-h.getLong("builtTick")>=1200){
                h.remove("reclaimPlan");
                db.setDirty();
            }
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
        for(int n=0;n<12 && i<plan.steps().size();n++) {
            var step=plan.steps().get(i);
            var pos=step.pos();
            if(!l.isLoaded(pos)) return;
            var live=l.getBlockState(pos);
            if(live!=step.state()) {
                if(i<plan.clearing()) {
                    if(!live.is(step.original().getBlock())
                        || l.getBlockEntity(pos) instanceof net.minecraft.world.Container c&&!c.isEmpty()){blocked(l,h,j,pos);return;}
                } else if(!live.isAir()&&!(i-plan.clearing()<j.getLongArray("footings").length&&(live.is(Blocks.WATER)||live.canBeReplaced()&&live.getFluidState().isEmpty())&&!live.hasBlockEntity())){blocked(l,h,j,pos);return;}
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
        if(j.getBoolean("initial")){
            h.putLong("builtTick",l.getGameTime());
            h.put("reclaimPlan",j);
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
        for(ServerPlayer member:l.getServer().getPlayerList().getPlayers()) {
            if(h.getCompound("members").contains(member.getUUID().toString()))
                com.example.isekai_life.guild.mainline.MainlineEventTracker.onHallStateChanged(member,h);
        }
    }
}
