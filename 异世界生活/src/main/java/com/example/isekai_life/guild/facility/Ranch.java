package com.example.isekai_life.guild.facility;

import com.example.isekai_life.guild.slot.HallSlotManager;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import static com.example.isekai_life.guild.Guild.*;

@Mod.EventBusSubscriber(modid="isekai_life")
public class Ranch {
    @SubscribeEvent public static void loot(net.minecraftforge.event.entity.living.LivingDropsEvent e){
        if(e.getSource().getEntity() instanceof ServerPlayer p&&e.getEntity() instanceof net.minecraft.world.entity.monster.Monster m){
            float r=p.getRandom().nextFloat();
            if(r<.1f)e.getDrops().add(new ItemEntity(p.level(),m.getX(),m.getY(),m.getZ(),
                new ItemStack(r<.03f?ModItems.UNIDENTIFIED_RELIC.get():ModItems.MONSTER_CORE.get())));
        }
    }
    static void tick(ServerLevel l,CompoundTag h,BlockPos pos){
        int level=HallSlotManager.level(h,"eco_greenhouse");
        if(level<2)return;
        var area=new AABB(pos).inflate(4,3,4);
        var output=child(h,"produce");
        if(h.getLong("culture")>0&&l.getGameTime()>=h.getLong("culture")){
            output.putInt("catalyst",output.getInt("catalyst")+1);
            output.putInt("monster_gland",output.getInt("monster_gland")+1+l.random.nextInt(2));
            h.remove("culture");
        }
        for(var drop:l.getEntitiesOfClass(ItemEntity.class,area))if(drop.getItem().is(Items.EGG)){
            output.putInt("egg",output.getInt("egg")+drop.getItem().getCount());
            drop.discard();
        }
        for(var sheep:l.getEntitiesOfClass(Sheep.class,area))if(sheep.readyForShearing()){
            sheep.setSheared(true);
            output.putInt("wool",output.getInt("wool")+1+l.random.nextInt(3));
        }
        if(l.getGameTime()%2400==0&&output.getInt("milk")<16&&!l.getEntitiesOfClass(Cow.class,area,c->!c.isBaby()).isEmpty())
            output.putInt("milk",output.getInt("milk")+1);
        GuildHallSavedData.get(l).setDirty();
    }
    public static void action(ServerPlayer p,CompoundTag h,String verb){
        require(HallSlotManager.level(h,"eco_greenhouse")>=2,"需要二级温室");
        var s=p.getMainHandItem();
        if(verb.equals("culture")){
            require(!h.contains("culture")&&s.is(ModItems.MONSTER_CORE.get()),"请手持魔物核心，等待上一轮培育完成");
            s.shrink(1);
            h.putLong("culture",p.level().getGameTime()+2400);
            return;
        }
        var output=child(h,"produce");
        if(s.is(Items.BUCKET)&&output.getInt("milk")>0){
            s.shrink(1);
            output.putInt("milk",output.getInt("milk")-1);
            give(p,new ItemStack(Items.MILK_BUCKET));
        }
        for(var k:java.util.List.of("egg","wool","catalyst","monster_gland")){
            var item=k.equals("egg")?Items.EGG:k.equals("wool")?Items.WHITE_WOOL:
                k.equals("catalyst")?ModItems.RARE_CATALYST.get():ModItems.MONSTER_GLAND.get();
            int n=Math.min(output.getInt(k),item.getMaxStackSize());
            if(n>0){output.putInt(k,output.getInt(k)-n);Facilities.store(p,h,new ItemStack(item,n));}
        }
    }
}
