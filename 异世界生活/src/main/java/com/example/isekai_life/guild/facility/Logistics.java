package com.example.isekai_life.guild.facility;

import com.example.isekai_life.guild.dispatch.DispatchService;
import com.example.isekai_life.guild.slot.HallSlotManager;
import net.minecraft.world.item.*;
import net.minecraft.world.Container;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import java.util.*;
import static com.example.isekai_life.guild.Guild.*;

public class Logistics {
    public static final List<String> TYPES=List.of("药水","箭矢","食物");
    private static int kind(ItemStack s){
        if(s.getItem() instanceof PotionItem)return 0;
        if(s.getItem() instanceof ArrowItem)return 1;
        return s.isEdible()?2:-1;
    }
    public static void supply(ServerPlayer p,CompoundTag h,CompoundTag j){
        if(HallSlotManager.level(h,"guild_warehouse")<3)return;
        var stores=Facilities.stores(p,h);
        for(int k=0;k<TYPES.size();k++){
            int required=person(p).getCompound("quota").getInt(TYPES.get(k));
            for(var c:stores)for(int i=0;i<c.getContainerSize()&&required>0;i++){
                if(j.getCompound("gear").size()>=8)return;
                if(kind(c.getItem(i))!=k)continue;
                var stack=c.removeItem(i,required);
                if(stack.isEmpty())continue;
                required-=stack.getCount();
                DispatchService.supply(p,j,stack);
                c.setChanged();
            }
        }
    }
    static int category(ItemStack s){
        if(s.getItem() instanceof TieredItem||s.getItem() instanceof BowItem||s.getItem() instanceof ArmorItem)return 0;
        if(s.getTags().anyMatch(t->t.location().getPath().matches("(ores|ingots|raw_materials|gems)(/.*)?")))return 1;
        if(s.isEdible()||s.is(net.minecraft.tags.ItemTags.FLOWERS)||s.getItem() instanceof PotionItem||s.is(Items.NETHER_WART))return 2;
        return 3;
    }
    public static void sort(ServerPlayer p,CompoundTag h){
        if(h==null||h.contains("construction")||HallSlotManager.level(h,"guild_warehouse")<3)return;
        var boxes=Facilities.stores(p,h).stream().filter(c->c instanceof net.minecraft.world.level.block.entity.ChestBlockEntity||
            c instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity).toList();
        var stacks=new ArrayList<ItemStack>();
        for(var box:boxes)for(int i=0;i<box.getContainerSize();i++)if(!box.getItem(i).isEmpty())stacks.add(box.getItem(i));
        stacks.sort(Comparator.comparingInt(Logistics::category));
        int index=0;
        for(var box:boxes){
            for(int i=0;i<box.getContainerSize();i++)box.setItem(i,index<stacks.size()?stacks.get(index++):ItemStack.EMPTY);
            box.setChanged();
        }
    }
}
