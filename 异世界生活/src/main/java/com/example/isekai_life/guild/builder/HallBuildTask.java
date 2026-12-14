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

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.Container;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.*;

public record HallBuildTask(List<Step> steps, int clearing) {
    record Step(BlockPos pos,BlockState state,BlockState original) {}
    public static HallBuildTask plan(ServerLevel l,CompoundTag h,CompoundTag job,boolean check) {
        int slot=job.getInt("slot");
        var old=blocks(l,h,slot,job.getString("old"));
        var next=blocks(l,h,slot,job.getString("next"));
        if(job.getBoolean("initial")) next.putAll(blocks(l,h,5,"dormitory/dorm_lv1"));
        var clear=new ArrayList<Step>();
        var add=new ArrayList<Step>();
        var positions=new LinkedHashSet<>(next.keySet());
        positions.addAll(old.keySet());
        for(var pos:positions) {
            var before=old.getOrDefault(pos,Blocks.AIR.defaultBlockState());
            var after=next.getOrDefault(pos,Blocks.AIR.defaultBlockState());
            if(check) {
                require(l.isLoaded(pos)&&!l.isOutsideBuildHeight(pos)&&l.getWorldBorder().isWithinBounds(pos),"超出施工范围或区块未加载");
                var live=l.getBlockState(pos);
                if(!old.containsKey(pos) || before!=after) {
                    require(live.isAir() || live.is(before.getBlock()),"请清空施工区域 "+pos.toShortString());
                    require(!(l.getBlockEntity(pos) instanceof Container c)||c.isEmpty(),"请先清空容器 "+pos.toShortString());
                }
            }
            if(before==after) continue;
            if(!before.isAir()) clear.add(new Step(pos,Blocks.AIR.defaultBlockState(),before));
            if(!after.isAir()) add.add(new Step(pos,after,before));
        }
        clear.sort(Comparator.comparingInt((Step s)->s.pos.getY()).reversed());
        add.sort(Comparator.comparingInt((Step s)->s.pos.getY()).thenComparingInt(s->
            s.state.getBlock() instanceof BedBlock ? (s.state.getValue(BedBlock.PART)==BedPart.FOOT?1:2) :
            s.state.isSolid()?0:1));
        int count=clear.size();
        clear.addAll(add);
        return new HallBuildTask(clear,count);
    }
}
