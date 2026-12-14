package com.example.isekai_life.guild.dormitory;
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

import net.minecraft.world.effect.*;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraftforge.event.entity.player.*;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.*;

@Mod.EventBusSubscriber(modid="isekai_life")
public class DormitoryService {
    public static void release(ServerPlayer p,CompoundTag h){
        var beds=child(h,"beds");
        if(beds.contains(key(p))&&BlockPos.of(beds.getLong(key(p))).equals(p.getRespawnPosition())&&
            p.getRespawnDimension().location().toString().equals(h.getString("dimension")))
            p.setRespawnPosition(p.getRespawnDimension(),null,0,false,false);
        beds.remove(key(p));
        person(p).remove("bed");
        GuildHallSavedData.get(p).setDirty();
    }
    @SubscribeEvent public static void bind(PlayerInteractEvent.RightClickBlock e) {
        if(!(e.getEntity() instanceof ServerPlayer p)) return;
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||!local(p,h)) return;
        var pos=e.getPos();
        var s=p.level().getBlockState(pos);
        if(!(s.getBlock() instanceof BedBlock)) return;
        if(s.getValue(BedBlock.PART)==BedPart.FOOT) pos=pos.relative(s.getValue(BedBlock.FACING));
        var c=center(h,5);
        if(pos.getY()!=c.getY()+1||Math.abs(pos.getX()-c.getX())>=radius(h,5)||Math.abs(pos.getZ()-c.getZ())>=radius(h,5))return;
        var beds=child(h,"beds");
        for(String id:new HashSet<>(beds.getAllKeys()))if(!h.getCompound("members").contains(id))beds.remove(id);
        for(String id:beds.getAllKeys()) if(!id.equals(key(p))&&beds.getLong(id)==pos.asLong()) {
            say(p,"该床已有主人");
            e.setCanceled(true);
            return;
        }
        beds.putLong(key(p),pos.asLong());
        person(p).putLong("bed",pos.asLong());
        GuildHallSavedData.get(p).setDirty();
        p.setRespawnPosition(p.level().dimension(),pos,0,false,true);
    }
    @SubscribeEvent public static void wake(PlayerWakeUpEvent e) {
        if(!(e.getEntity() instanceof ServerPlayer p)||!p.isSleepingLongEnough()) return;
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||!local(p,h)||!person(p).contains("bed")||
            p.getSleepingPos().map(BlockPos::asLong).orElse(-1L)!=person(p).getLong("bed"))return;
        int lv=h.getInt("dorm");
        say(p,List.of("安眠","精力充沛","战备整装","全天荣誉守护").get(lv-1));
        var effects=List.of(MobEffects.DIG_SPEED,MobEffects.MOVEMENT_SPEED,MobEffects.DAMAGE_BOOST,MobEffects.DAMAGE_RESISTANCE);
        for(int i=0;i<lv;i++)p.addEffect(new MobEffectInstance(effects.get(i),3000<<(lv-1)));
    }
    public static class Scroll extends Item {
        public Scroll(){super(new Properties());}
        public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,
            net.minecraft.world.entity.player.Player user,net.minecraft.world.InteractionHand hand) {
            var s=user.getItemInHand(hand);
            if(user.isShiftKeyDown()){
                if(user instanceof ServerPlayer p)com.example.isekai_life.guild.npc.Management.open(p,4,"");
                return net.minecraft.world.InteractionResultHolder.sidedSuccess(s,level.isClientSide);
            }
            if(user instanceof ServerPlayer p) {
                var h=GuildHallSavedData.get(p).find(p.getUUID());
                if(h==null||h.getInt("dorm")<4||!person(p).contains("bed"))return net.minecraft.world.InteractionResultHolder.fail(s);
                var pos=BlockPos.of(person(p).getLong("bed"));
                for(var l:p.server.getAllLevels()) if(l.dimension().location().toString().equals(h.getString("dimension"))) {
                    if(!(l.getBlockState(pos).getBlock() instanceof BedBlock)) break;
                    BedBlock.findStandUpPosition(p.getType(),l,pos,l.getBlockState(pos).getValue(BedBlock.FACING),0).ifPresent(v->{
                        p.teleportTo(l,v.x,v.y,v.z,0,0);
                        s.shrink(1);
                    });
                }
            }
            return net.minecraft.world.InteractionResultHolder.sidedSuccess(s,level.isClientSide);
        }
    }
}
