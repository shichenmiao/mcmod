package com.example.isekai_life.guild.slot;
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

import com.example.isekai_life.guild.builder.*;
import com.example.isekai_life.guild.facility.Facilities;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.*;

public class HallSlotManager {
    public static final List<String> TYPES=List.of("blacksmith","alchemist","tavern","appraisal","arcane_library",
        "guild_warehouse","training_dojo","eco_greenhouse","war_room");
    public static int slot(CompoundTag h,String type) {
        for(int i=1;i<=4;i++) if(type.equals(h.getCompound("slot"+i).getString("type"))) return i;
        return 0;
    }
    public static int level(CompoundTag h,String type) {return h.getCompound("slot"+slot(h,type)).getInt("level");}
    static String file(String type,int lv) {
        if(lv==0) return "";
        return (TYPES.indexOf(type)<5?"merchants/":"facilities/")+type+"/lv"+lv;
    }
    public static void execute(ServerPlayer p,CompoundTag h,String[] args) {
        var pool=child(h,"pool");
        int steel=pool.getInt("steel");
        if(args[0].equals("donate")) {
            var s=p.getMainHandItem();
            require(s.is(ModItems.FORGE_STEEL_INGOT.get()),"请手持锻钢");
            pool.putInt("steel",Math.addExact(steel,s.getCount()));
            s.setCount(0);
            say(p,"筹备池 "+pool.getInt("steel"));
            return;
        }
        require(manager(p,h),"仅会长和管理可施工");
        int slot=0,lv;
        String old,next;
        var commit=new CompoundTag();
        if(args[0].equals("hall")) {
            lv=h.getInt("level")+1;
            require(lv<=5 && h.getInt("milestone")>=lv,"未解锁里程碑或大厅已满级");
            old="main_hall/hall_lv"+(lv-1);
            next="main_hall/hall_lv"+lv;
            commit.putInt("level",lv);
        } else if(args[0].equals("dorm")) {
            slot=5;
            lv=h.getInt("dorm")+1;
            require(lv<=4&&lv<=h.getInt("level"),"宿舍受大厅等级限制或已满级");
            old="dormitory/dorm_lv"+(lv-1);
            next="dormitory/dorm_lv"+lv;
            commit.putInt("dorm",lv);
        } else {
            slot=Integer.parseInt(args[1]);
            require(slot>=1 && slot<h.getInt("level")&&TYPES.contains(args[2]),"槽位未解锁或类型无效 "+TYPES);
            var state=h.getCompound("slot"+slot);
            String type=args[2];
            require(slot(h,type)==0||slot(h,type)==slot,"该模块已建造");
            old=file(state.getString("type"),state.getInt("level"));
            lv=type.equals(state.getString("type"))?state.getInt("level")+1:
                Math.max(1,h.getCompound("merchantHistoryLevels").getInt(type));
            require(lv<=3,"模块已满级");
            next=file(type,lv);
            child(commit,"slot"+slot).putString("type",type);
            child(commit,"slot"+slot).putInt("level",lv);
            child(commit,"merchantHistoryLevels").putInt(type,lv);
        }
        int cost=lv*4;
        var stores=Facilities.stores(p,h);
        require(steel+stores.stream().mapToInt(c->c.countItem(ModItems.FORGE_STEEL_INGOT.get())).sum()>=cost,"需要锻钢 "+cost);
        var job=GuildBuildScheduler.job(slot,old,next);
        job.put("commit",commit);
        job.putInt("paid",cost);
        GuildBuildScheduler.start(p.serverLevel(),h,job);
        pool.putInt("steel",Math.max(0,steel-cost));
        int missing=cost-steel;
        for(var c:stores) for(int i=0;i<c.getContainerSize()&&missing>0;i++)
            if(c.getItem(i).is(ModItems.FORGE_STEEL_INGOT.get())) missing-=c.removeItem(i,missing).getCount();
        say(p,"施工中 "+next);
    }
}
