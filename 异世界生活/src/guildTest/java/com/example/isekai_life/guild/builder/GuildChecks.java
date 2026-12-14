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

import net.minecraft.gametest.framework.*;
import net.minecraftforge.gametest.*;
import net.minecraftforge.common.util.FakePlayerFactory;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.guild.slot.HallSlotManager;
import com.example.isekai_life.guild.quest.GuildQuestManager;
import static com.example.isekai_life.guild.builder.GuildBlueprintManager.*;

@GameTestHolder("isekai_life")
@PrefixGameTestTemplate(false)
public class GuildChecks {
    private static void checkOrders(GameTestHelper test,ServerPlayer p,CompoundTag h){
        var l=test.getLevel();
        var pos=at(h,0,1,7);
        p.setPos(pos.getX(),pos.getY(),pos.getZ());
        var d=person(p);
        var board=com.example.isekai_life.guild.quest.CommissionTemplateManager.board(p);
        test.assertTrue(board.size()>=5&&board.size()<=9,"board count");
        for(int i=1;i<=2;i++){
            var card=board.getCompound(""+i);
            card.putString("target","minecraft:zombie");
            card.putInt("count",1);
            GuildQuestManager.action(p,h,new String[]{"take",""+i});
            var zombie=net.minecraft.world.entity.EntityType.ZOMBIE.create(l);
            var kill=new net.minecraftforge.event.entity.living.LivingDeathEvent(zombie,l.damageSources().playerAttack(p));
            GuildQuestManager.death(kill);
            test.assertTrue(card.getInt("progress")==0,"unregistered");
            GuildQuestManager.action(p,h,new String[]{"stamp","1"});
            GuildQuestManager.death(kill);
            GuildQuestManager.action(p,h,new String[]{"finish","1"});
        }
        test.assertTrue(d.getBoolean("ch1_01_guild_foundation"),"foundation");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.DIAMOND_PICKAXE));
        GuildQuestManager.mine(new net.minecraftforge.event.level.BlockEvent.BreakEvent(l,new BlockPos(0,-16,0),Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState(),p));
        test.assertTrue(d.getBoolean("ch1_02_diamond_awakening"),"diamond");
        GuildQuestManager.death(new net.minecraftforge.event.entity.living.LivingDeathEvent(
            net.minecraft.world.entity.EntityType.ELDER_GUARDIAN.create(l),l.damageSources().playerAttack(p)));
        test.assertTrue(d.getString("rank").equals("E"),"rank E");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.EMERALD));
        com.example.isekai_life.guild.companion.CompanionManager.action(p,h,new String[]{"sidequest","mikasaoka"});
        com.example.isekai_life.guild.companion.CompanionManager.action(p,h,new String[]{"recruit","mikasaoka"});
        var ally=com.example.isekai_life.guild.companion.CompanionManager.get(p,"mikasaoka");
        ally.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,new ItemStack(Items.DIAMOND_HELMET));
        ally.hurt(l.damageSources().playerAttack(p),1000);
        test.assertTrue(ally.isAlive()&&ally.getHealth()==1,"downed");
        com.example.isekai_life.guild.companion.CompanionManager.action(p,h,new String[]{"dismiss","mikasaoka"});
        test.assertTrue(d.getCompound("mail").size()==1,"gear return");
        var jobs=com.example.isekai_life.guild.dispatch.DispatchService.jobs(p);
        long before=d.getLong("walletBalance");
        com.example.isekai_life.guild.dispatch.DispatchService.action(p,h,new String[]{"post","iron","100"});
        var j=jobs.getCompound("1");
        j.putString("state","READY");
        com.example.isekai_life.guild.dispatch.DispatchService.supply(p,j,new ItemStack(Items.DIAMOND_SWORD));
        for(String action:List.of("insure","depart"))com.example.isekai_life.guild.dispatch.DispatchService.action(p,h,new String[]{action,"1"});
        j.putString("result","全军覆没");
        j.putLong("end",0);
        com.example.isekai_life.guild.dispatch.DispatchService.settleReady(p);
        test.assertTrue(jobs.isEmpty()&&d.getLong("walletBalance")==before-140&&d.getCompound("mail").size()==2,"insurance");
    }
    @GameTest(template="guild_air",timeoutTicks=900)
    public static void buildHall(GameTestHelper test) {
        var l=test.getLevel();
        var p=FakePlayerFactory.getMinecraft(l);
        var db=GuildHallSavedData.get(l);
        var prior=db.find(p.getUUID());
        if(prior!=null)db.halls.remove(prior.getString("id"));
        person(p).remove("walletBalance");
        test.assertTrue(IsekaiCurrency.change(p,1010101)==1010101,"balance");
        try {IsekaiCurrency.change(p,-1010102);test.fail("overdraft");}catch(IllegalArgumentException expected){}
        test.assertTrue(IsekaiCurrency.change(p,0)==1010101,"rollback");
        var origin=test.absolutePos(new BlockPos(16,1,1));
        p.setPos(origin.getX(),origin.getY(),origin.getZ());
        var h=db.create(p,origin,Direction.SOUTH);
        for(int r=0;r<4;r++){
            var copy=h.copy();
            copy.putInt("facing",r);
            for(int lv=1;lv<=5;lv++){
                var layout=blocks(l,copy,0,"main_hall/hall_lv"+lv);
                test.assertTrue(layout.get(at(copy,0,1,7)).is(ModBlocks.DESK.get()),"rotated desk");
            }
            for(int lv=1;lv<=4;lv++)test.assertTrue(blocks(l,copy,5,"dormitory/dorm_lv"+lv).values().stream()
                .filter(s->s.getBlock() instanceof net.minecraft.world.level.block.BedBlock).count()==8,"beds");
            for(String type:HallSlotManager.TYPES)for(int lv=1;lv<=3;lv++){
                String file=(HallSlotManager.TYPES.indexOf(type)<5?"merchants/":"facilities/")+type+"/lv"+lv;
                test.assertTrue(!blocks(l,copy,1,file).isEmpty(),"module "+file);
            }
        }
        var job=GuildBuildScheduler.job(0,"","main_hall/hall_lv1");
        job.putBoolean("initial",true);
        GuildBuildScheduler.start(l,h,job);
        test.runAfterDelay(10,()->{
            var saved=db.save(new CompoundTag()).getCompound(h.getString("id"));
            test.assertTrue(saved.getCompound("construction").getInt("cursor")>0,"progress");
            db.halls.put(h.getString("id"),saved);
        });
        test.runAfterDelay(190,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(!hall.contains("construction"),"construction stuck");
            test.assertTrue(l.getBlockState(at(hall,0,1,7)).is(ModBlocks.DESK.get()),"desk");
            test.assertTrue(l.getBlockState(at(hall,-3,1,18)).is(Blocks.RED_BED),"bed");
            test.assertTrue(GuildQuestManager.journal(p).contains("ch1_01"),"quests");
            checkOrders(test,p,hall);
            test.assertTrue(hall.getInt("milestone")==2,"rank milestone");
            child(hall,"pool").putInt("steel",12);
            HallSlotManager.execute(p,hall,new String[]{"hall"});
        });
        test.runAfterDelay(340,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(hall.getInt("level")==2,"upgrade");
            HallSlotManager.execute(p,hall,new String[]{"slot","1","guild_warehouse"});
        });
        test.runAfterDelay(500,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(HallSlotManager.level(hall,"guild_warehouse")==1,"warehouse");
            test.assertTrue(hall.getCompound("pool").getInt("steel")==0,"payment");
            test.assertTrue(l.getBlockState(at(hall,-3,1,18)).is(Blocks.RED_BED),"dorm protected");
            var warehouses=com.example.isekai_life.guild.facility.Facilities.stores(p,hall);
            test.assertTrue(!warehouses.isEmpty(),"missing barrel");
            warehouses.get(0).setItem(0,new ItemStack(Items.OAK_LOG));
            com.example.isekai_life.guild.facility.StoreTerminal.access(p,hall,new String[]{"craft","minecraft:oak_planks"});
            test.assertTrue(p.getInventory().countItem(Items.OAK_PLANKS)==4,"warehouse crafting");
            warehouses.get(0).setItem(0,new ItemStack(ModItems.FORGE_STEEL_INGOT.get(),8));
            HallSlotManager.execute(p,hall,new String[]{"dorm"});
            test.assertTrue(warehouses.get(0).isEmpty(),"warehouse deduction");
        });
        test.runAfterDelay(780,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(l.getBlockState(at(hall,-3,1,18)).is(Blocks.BLUE_BED),"upgraded bed");
            test.assertTrue(hall.getInt("dorm")==2,"dorm upgrade "+hall.getCompound("construction"));
            db.halls.remove(hall.getString("id"));
            test.succeed();
        });
    }
}
