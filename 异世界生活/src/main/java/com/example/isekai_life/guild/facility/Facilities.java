package com.example.isekai_life.guild.facility;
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

import net.minecraft.world.Container;
import com.example.isekai_life.guild.slot.HallSlotManager;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.*;

@Mod.EventBusSubscriber(modid="isekai_life")
public class Facilities {
    @SubscribeEvent public static void greenhouse(net.minecraftforge.event.TickEvent.LevelTickEvent e){
        if(e.phase!=net.minecraftforge.event.TickEvent.Phase.END||!(e.level instanceof ServerLevel l)||l.getGameTime()%200!=0)return;
        var halls=GuildHallSavedData.get(l).halls;
        for(String id:halls.getAllKeys()){
            var h=halls.getCompound(id);
            int slot=HallSlotManager.slot(h,"eco_greenhouse");
            if(slot==0||h.contains("construction")||!l.dimension().location().toString().equals(h.getString("dimension")))continue;
            var c=center(h,slot);
            if(!l.isLoaded(c))continue;
            Ranch.tick(l,h,c);
            for(var pos:BlockPos.betweenClosed(c.offset(-3,1,-3),c.offset(3,2,3))){
                if(!l.isLoaded(pos))continue;
                var state=l.getBlockState(pos);
                if(state.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop&&!crop.isMaxAge(state))crop.growCrops(l,pos,state);
                else if(net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(state.getBlock()).toString().equals("ars_nouveau:sourceberry_bush")&&
                    state.getBlock() instanceof net.minecraft.world.level.block.BonemealableBlock plant&&plant.isValidBonemealTarget(l,pos,state,false))
                    plant.performBonemeal(l,l.random,pos,state);
            }
        }
    }
    public static List<Container> stores(ServerPlayer p,CompoundTag h) {
        var result=new ArrayList<Container>();
        int index=HallSlotManager.slot(h,"guild_warehouse");
        if(index==0 || !local(p,h)) return result;
        var center=center(h,index);
        for(int y=1;y<=2;y++)for(int x=-4;x<=4;x++) for(int z=-4;z<=4;z++) {
            var pos=center.offset(x,y,z);
            if(p.level().isLoaded(pos)&&p.level().getBlockEntity(pos) instanceof Container c) result.add(c);
        }
        return result;
    }
    public static void store(ServerPlayer p,CompoundTag h,ItemStack stack) {
        for(var c:stores(p,h)) for(int i=0;i<c.getContainerSize();i++) if(c.getItem(i).isEmpty()) {
            c.setItem(i,stack);
            c.setChanged();
            return;
        }
        give(p,stack);
    }
    public static void harvest(ServerPlayer p,CompoundTag h) {
        int lv=HallSlotManager.level(h,"eco_greenhouse");
        long day=p.server.overworld().getDayTime()/24000;
        require(lv>0&&h.getLong("harvest")!=day+1,"未建温室或今日已收取");
        h.putLong("harvest",day+1);
        for(Item item:List.of(Items.SLIME_BALL,Items.HONEY_BOTTLE,Items.FEATHER)) store(p,h,new ItemStack(item,lv));
    }
}
