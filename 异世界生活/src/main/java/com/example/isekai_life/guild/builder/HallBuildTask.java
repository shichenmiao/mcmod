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
        String oldName=job.getString("old");
        String prefix=job.getInt("revision")<2?"legacy/":"";
        if(!oldName.isEmpty()&&!h.getCompound("woodStone").getBoolean(""+slot))oldName="legacy/"+oldName;
        var old=blocks(l,h,slot,oldName);
        var next=blocks(l,h,slot,prefix+job.getString("next"));
        if(job.getBoolean("initial")) next.putAll(blocks(l,h,5,prefix+"dormitory/dorm_lv1"));
        var clear=new ArrayList<Step>();
        var add=new ArrayList<Step>();
        var positions=new LinkedHashSet<>(next.keySet());
        positions.addAll(old.keySet());
        var stone=BlockPos.of(h.getLong("origin"));
        var footings=new ArrayList<Step>();
        var bases=new ArrayList<Long>();
        for(var pos:positions) {
            if(pos.equals(stone)||pos.equals(stone.above()))continue;
            var before=old.getOrDefault(pos,Blocks.AIR.defaultBlockState());
            var after=next.getOrDefault(pos,Blocks.AIR.defaultBlockState());
            if(check&&job.getInt("revision")>=3&&pos.getY()==stone.getY()&&after.isSolid()){
                for(int depth=1;depth<=6;depth++){
                    var below=pos.below(depth);
                    if(l.isOutsideBuildHeight(below))break;
                    require(l.isLoaded(below),"地基区块未加载");
                    var ground=l.getBlockState(below);
                    if(!(ground.isAir()||ground.is(Blocks.WATER)||ground.canBeReplaced()&&ground.getFluidState().isEmpty())||ground.hasBlockEntity())break;
                    bases.add(below.asLong());
                }
            }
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
        if(job.getInt("revision")>=2){
            // 吊灯最后放置，确保链条和梁已就位。
            add.sort(Comparator.comparingInt(step->step.state.is(Blocks.LANTERN)&&
                step.state.getValue(net.minecraft.world.level.block.LanternBlock.HANGING)?1:0));
        }
        int count=clear.size();
        if(check)job.putLongArray("footings",bases);
        for(long packed:job.getLongArray("footings")){
            var pos=BlockPos.of(packed);
            footings.add(new Step(pos,Blocks.COBBLESTONE.defaultBlockState(),Blocks.AIR.defaultBlockState()));
        }
        Collections.reverse(footings);
        clear.addAll(footings);
        clear.addAll(add);
        return new HallBuildTask(clear,count);
    }
}
