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
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.crafting.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

public class StoreTerminal {
    record Source(Container container,int index) {
        ItemStack stack(){return container.getItem(index);}
    }
    public static void access(ServerPlayer p,CompoundTag h,String[] a) {
        var stores=Facilities.stores(p,h);
        require(!stores.isEmpty(),"未发现仓储容器");
        var inventory=new ArrayList<Source>();
        var totals=new TreeMap<String,Integer>();
        for(Container c:stores)for(int i=0;i<c.getContainerSize();i++){
            var slot=new Source(c,i);
            if(slot.stack().isEmpty())continue;
            inventory.add(slot);
            totals.merge(ForgeRegistries.ITEMS.getKey(slot.stack().getItem()).toString(),slot.stack().getCount(),Integer::sum);
        }
        if(a[0].equals("stock")){
            totals.forEach((id,n)->{if(a.length==1||id.contains(a[1]))say(p,id+" ×"+n);});
            return;
        }
        require(manager(p,h),"仅管理可调用全库合成");
        var id=ResourceLocation.tryParse(a[1]);
        require(id!=null,"无效配方");
        var recipe=p.server.getRecipeManager().byKey(id).orElse(null);
        require(recipe instanceof ShapedRecipe||recipe instanceof ShapelessRecipe,"仅支持有序和无序工作台配方");
        var craft=(CraftingRecipe)recipe;
        int width=recipe instanceof ShapedRecipe shaped?shaped.getWidth():3;
        var grid=new TransientCraftingContainer(new AbstractContainerMenu(null,-1){
            public boolean stillValid(net.minecraft.world.entity.player.Player p){return true;}
            public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player p,int i){return ItemStack.EMPTY;}
        },3,3);
        Map<Source,Integer> use=new LinkedHashMap<>();
        int n=0;
        for(var ingredient:craft.getIngredients()){
            int i=(n/width)*3+n%width;
            n++;
            if(ingredient.isEmpty())continue;
            var src=inventory.stream().filter(slot->ingredient.test(slot.stack())&&slot.stack().getCount()>use.getOrDefault(slot,0))
                .findFirst().orElseThrow(()->new IllegalArgumentException("材料不足"));
            use.merge(src,1,Integer::sum);
            grid.setItem(i,src.stack().copyWithCount(1));
        }
        require(craft.matches(grid,p.level()),"配方不匹配");
        var product=craft.assemble(grid,p.level().registryAccess());
        require(!product.isEmpty(),"无法合成");
        var remainder=craft.getRemainingItems(grid);
        use.forEach((src,count)->src.container.removeItem(src.index,count));
        remainder.forEach(s->{if(!s.isEmpty())Facilities.store(p,h,s);});
        give(p,product);
    }
}
