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
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.registries.Registries;
import java.io.*;
public class GuildBlueprintManager {
    private static final Map<String,CompoundTag> CACHE=new HashMap<>();
    public static CompoundTag read(String path) {
        return CACHE.computeIfAbsent(path,name->{
            try(var in=GuildBlueprintManager.class.getResourceAsStream("/assets/isekai_life/blueprints/"+(name.startsWith("legacy/")?name+".nbt":"guild/"+name+".blueprint"))) {
                if(in==null) throw new IllegalArgumentException("缺少蓝图 "+name);
                return NbtIo.readCompressed(in);
            } catch(IOException e) { throw new IllegalArgumentException("蓝图读取失败 "+name); }
        });
    }
    public static BlockPos at(CompoundTag h,int x,int y,int z) {
        Direction d=Direction.from2DDataValue(h.getInt("facing"));
        return BlockPos.of(h.getLong("origin")).relative(d,z).relative(d.getCounterClockWise(),x).above(y);
    }
    public static BlockPos center(CompoundTag h,int slot) {
        if(slot==0) return at(h,0,0,6);
        for(Tag t:read("main_hall/hall_lv"+h.getInt("level")).getList("tile_entities",10)) {
            var a=(CompoundTag)t;
            if(a.contains("dx")&&a.contains("dz")&&a.getInt("slot_id")==slot) return at(h,a.getInt("dx"),0,1+a.getInt("dz"));
        }
        // Structurize 扫描普通标记方块时可能不保留自定义坐标标签。
        if(slot>=1&&slot<=5)return at(h,slot==5?0:(slot%2==1?-10:10),0,slot<=2?6:16);
        throw new IllegalArgumentException("缺少扩建锚点");
    }
    public static Map<BlockPos,BlockState> blocks(ServerLevel level,CompoundTag h,int slot,String file) {
        var result=new LinkedHashMap<BlockPos,BlockState>();
        if(file.isEmpty()) return result;
        var n=read(file);
        int w=n.getShort("size_x"),d=n.getShort("size_z");
        require(w==(slot==0?11:9)&&d==w&&n.getShort("size_y")>0&&n.getShort("size_y")<=64,"蓝图尺寸错误 "+file);
        var origin=center(h,slot);
        var rotation=Rotation.values()[h.getInt("facing")];
        var palette=n.getList("palette",10).stream().map(t->NbtUtils.readBlockState(
            level.holderLookup(Registries.BLOCK),(CompoundTag)t).rotate(rotation)).toList();
        int[] packed=n.getIntArray("blocks");
        require(packed.length*2>=w*d*n.getShort("size_y"),"蓝图方块数据不完整 "+file);
        for(int i=0;i<w*d*n.getShort("size_y");i++){
            var pos=origin.offset(new BlockPos(i%w-w/2,i/(w*d),i/w%d-d/2).rotate(rotation));
            if(slot==0 && inModule(h,pos)) continue;
            int index=(packed[i/2]>>>(i%2==0?16:0))&65535;
            require(index<palette.size(),"无效调色板索引 "+file);
            result.put(pos,palette.get(index));
        }
        return result;
    }
    private static boolean inModule(CompoundTag h,BlockPos pos) {
        for(int i=1;i<=5;i++) if(i==5 || h.getCompound("slot"+i).getInt("level")>0) {
            var c=center(h,i);
            if(Math.abs(pos.getX()-c.getX())<=4 && Math.abs(pos.getZ()-c.getZ())<=4) return true;
        }
        return false;
    }
}
