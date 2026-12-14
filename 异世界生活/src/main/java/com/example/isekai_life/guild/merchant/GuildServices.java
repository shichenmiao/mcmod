package com.example.isekai_life.guild.merchant;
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

import net.minecraft.core.registries.Registries;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.registries.ForgeRegistries;
import com.example.isekai_life.guild.slot.HallSlotManager;
import com.example.isekai_life.guild.currency.IsekaiCurrency;

@Mod.EventBusSubscriber(modid="isekai_life")
public class GuildServices {
    public static void inscribed(net.minecraft.world.level.block.entity.BlockEntity tile){
        if(!(tile.getLevel() instanceof ServerLevel l)||!tile.getPersistentData().hasUUID("isekai:scribe"))return;
        var p=l.getServer().getPlayerList().getPlayer(tile.getPersistentData().getUUID("isekai:scribe"));
        tile.getPersistentData().remove("isekai:scribe");
        if(p==null||p.isCreative())return;
        var hall=GuildHallSavedData.get(p).find(p.getUUID());
        if(hall==null||!l.dimension().location().toString().equals(hall.getString("dimension")))return;
        int slot=HallSlotManager.slot(hall,"arcane_library");
        if(slot==0||!com.example.isekai_life.guild.builder.GuildBlueprintManager.center(hall,slot).closerThan(tile.getBlockPos(),16))return;
        try{
            var recipe=tile.getClass().getField("recipe").get(tile);
            if(recipe==null)return;
            int lv=HallSlotManager.level(hall,"arcane_library");
            int xp=recipe.getClass().getField("exp").getInt(recipe);
            if(xp>0)p.giveExperiencePoints(Math.max(1,xp*lv/10));
            var used=(List<?>)tile.getClass().getField("consumedStacks").get(tile);
            for(Object item:used)if(item instanceof ItemStack stack&&!stack.isEmpty()&&!stack.hasCraftingRemainingItem()){
                mail(p,stack.copyWithCount(1));
                break;
            }
        }catch(ReflectiveOperationException|LinkageError ignored){}
    }
    public static void locate(ServerPlayer p,CompoundTag h){
        int lv=HallSlotManager.level(h,"tavern");
        require(lv>0,"需要酒馆");
        var l=p.serverLevel();
        var origin=p.chunkPosition();
        var registry=l.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var tips=new TreeMap<Double,String>();
        for(int dx=-4*lv;dx<=4*lv;dx++)for(int dz=-4*lv;dz<=4*lv;dz++){
            var chunk=l.getChunkSource().getChunkNow(origin.x+dx,origin.z+dz);
            if(chunk==null)continue;
            chunk.getAllStarts().forEach((structure,start)->{
                if(!start.isValid())return;
                var pos=start.getBoundingBox().getCenter();
                tips.put(pos.distSqr(p.blockPosition()),registry.getKey(structure)+" "+pos.toShortString());
            });
        }
        require(!tips.isEmpty(),"附近已加载区块没有遗迹消息");
        IsekaiCurrency.change(p,-25);
        say(p,"旅人见闻 · "+tips.firstEntry().getValue());
    }
    public static void travel(ServerPlayer p,CompoundTag h,String[] a){
        require(HallSlotManager.level(h,"arcane_library")>=3,"需要三级魔导书库");
        var nodes=child(person(p),"nodes");
        if(a[0].equals("node")){
            require(p.onGround()&&!p.isInWater()&&!p.isInLava(),"请站在安全地面");
            var dim=p.level().dimension().location().toString();
            nodes.putLong(dim,p.blockPosition().asLong());
            say(p,"已登记星界节点 "+dim);
            return;
        }
        boolean back=a[0].equals("return");
        require(back||local(p,h),"请在公会传送");
        String dim=back?h.getString("dimension"):a[1];
        require(back||nodes.contains(dim),"请先在目标维度登记节点");
        var pos=back?com.example.isekai_life.guild.builder.GuildBlueprintManager.at(h,0,1,1):BlockPos.of(nodes.getLong(dim));
        for(var l:p.server.getAllLevels())if(l.dimension().location().toString().equals(dim)){
            require(l.getWorldBorder().isWithinBounds(pos)&&l.isEmptyBlock(pos)&&l.isEmptyBlock(pos.above())&&
                l.getBlockState(pos.below()).isSolid(),"节点已被阻挡");
            IsekaiCurrency.change(p,-100);
            p.teleportTo(l,pos.getX()+.5,pos.getY(),pos.getZ()+.5,0,0);
            return;
        }
        throw new IllegalArgumentException("维度不可用");
    }
    @SubscribeEvent public static void glyph(PlayerEvent.ItemCraftedEvent e){
        if(!(e.getEntity() instanceof ServerPlayer p))return;
        var k=ForgeRegistries.ITEMS.getKey(e.getCrafting().getItem());
        if(k==null||!k.getNamespace().equals("ars_nouveau")||!k.getPath().startsWith("glyph_"))return;
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        if(h==null||!local(p,h)||h.contains("construction"))return;
        int lv=HallSlotManager.level(h,"arcane_library");
        if(lv>0&&p.getRandom().nextInt(10)<lv)for(int i=0;i<e.getInventory().getContainerSize();i++){
            ItemStack part=e.getInventory().getItem(i);
            if(!part.isEmpty()&&!part.hasTag()&&!part.hasCraftingRemainingItem()&&part.getMaxStackSize()>1){
                mail(p,part.copyWithCount(1));
                return;
            }
        }
    }
}
