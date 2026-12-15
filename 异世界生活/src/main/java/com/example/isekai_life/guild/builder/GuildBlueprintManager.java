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
            try(var in=GuildBlueprintManager.class.getResourceAsStream("/assets/isekai_life/blueprints/"+((name.startsWith("legacy/")||name.startsWith("classic/"))?name+".nbt":"guild/"+name+".blueprint"))) {
                if(in==null) throw new IllegalArgumentException("缺少蓝图 "+name);
                return NbtIo.readCompressed(in);
            } catch(IOException e) { throw new IllegalArgumentException("蓝图读取失败 "+name); }
        });
    }
    public static BlockPos at(CompoundTag h,int x,int y,int z) {
        Direction d=Direction.from2DDataValue(h.getInt("facing"));
        return BlockPos.of(h.getLong("origin")).relative(d,z).relative(d.getCounterClockWise(),x+h.getInt("entryOffset")).above(y);
    }
    public static int radius(CompoundTag hall,int slot){
        if(slot==0)return hall.getBoolean("spacious")?8:5;
        return slot==5&&hall.getBoolean("spacious")?7:4;
    }
    private static String template(CompoundTag h,String name){
        if(!h.getBoolean("spacious")&&(name.startsWith("main_hall/")||name.startsWith("dormitory/")))return "classic/"+name;
        return name;
    }
    public static BlockPos center(CompoundTag h,int slot) {
        if(slot==0) return at(h,0,0,radius(h,0)+1);
        for(Tag t:read(template(h,"main_hall/hall_lv"+h.getInt("level"))).getList("tile_entities",10)) {
            var a=(CompoundTag)t;
            if(a.contains("dx")&&a.contains("dz")&&a.getInt("slot_id")==slot) return at(h,a.getInt("dx"),0,1+a.getInt("dz"));
        }
        // Structurize 扫描普通标记方块时可能不保留自定义坐标标签。
        if(h.getBoolean("spacious")&&slot>=1&&slot<=5)return at(h,slot==5?0:(slot%2==1?-13:13),0,slot<=2?9:25);
        if(slot>=1&&slot<=5)return at(h,slot==5?0:(slot%2==1?-10:10),0,slot<=2?6:16);
        throw new IllegalArgumentException("缺少扩建锚点");
    }
    public static Map<BlockPos,BlockState> blocks(ServerLevel level,CompoundTag h,int slot,String file) {
        var result=new LinkedHashMap<BlockPos,BlockState>();
        if(file.isEmpty()) return result;
        var n=read(template(h,file));
        int w=n.getShort("size_x"),d=n.getShort("size_z");
        require(w==radius(h,slot)*2+1&&d==w&&n.getShort("size_y")>0&&n.getShort("size_y")<=64,"蓝图尺寸错误 "+file);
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
            // Preserve existing saves and blueprint files. Reserve headroom only in new halls.
            int x=i%w-w/2,z=i/w%d-d/2,y=i/(w*d);
            boolean path=switch(slot){
                case 0 -> (x>=0&&x<=1&&(z<=-3||z>=2)) ||
                    (x>=3&&x<=4&&z>=-4&&z<=3) || (x>=0&&x<=4&&(z==-4||z==-3)) ||
                    z>=2&&z<=3;
                case 5 -> x>=0&&x<=1&&z<=1 || z>=0&&z<=1;
                default -> x==(slot%2==1?4:-4)&&z>=(slot<=2?2:0)&&z<=(slot<=2?3:1);
            };
            result.put(pos,h.contains("entryOffset")&&path&&y>=1&&y<=3?Blocks.AIR.defaultBlockState():palette.get(index));
        }
        if(h.contains("entryOffset")&&slot==5){
            // Span the single-block gap between the narrower dorm and the rear wings.
            for(int x:new int[]{-8,8})for(int z=25;z<=26;z++){
                result.put(at(h,x,0,z),Blocks.STONE_BRICKS.defaultBlockState());
                for(int y=1;y<=3;y++)result.put(at(h,x,y,z),Blocks.AIR.defaultBlockState());
            }
        }
        if(h.contains("entryOffset")&&slot==0&&result.get(at(h,-7,1,9)).is(Blocks.SPRUCE_STAIRS)){
            // Keep the staircase intact along the west wall, before the side aisle.
            var stair=result.get(at(h,-7,1,9));
            result.put(at(h,-6,1,6),result.get(at(h,-7,1,6)));
            for(int i=0;i<5;i++){
                result.put(at(h,-7,1+i,9+i),Blocks.AIR.defaultBlockState());
                result.put(at(h,-7,5,9+i),Blocks.SPRUCE_PLANKS.defaultBlockState());
            }
            for(int i=0;i<5;i++){
                result.put(at(h,-7,5,6+i),Blocks.AIR.defaultBlockState());
                result.put(at(h,-7,1+i,6+i),stair);
            }
        }
        return result;
    }
    private static boolean inModule(CompoundTag h,BlockPos pos) {
        for(int i=1;i<=5;i++) if(i==5 || h.getCompound("slot"+i).getInt("level")>0) {
            var c=center(h,i);
            int r=radius(h,i);
            if(Math.abs(pos.getX()-c.getX())<=r && Math.abs(pos.getZ()-c.getZ())<=r) return true;
        }
        return false;
    }
}
