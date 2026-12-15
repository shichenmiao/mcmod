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
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.*;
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
        test.assertTrue(!GuildQuestManager.eligible(p,"A")&&!GuildQuestManager.eligible(p,"S")&&!GuildQuestManager.eligible(p,"E")&&GuildQuestManager.eligible(p,"F"),"F rank lock");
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
        var baseArmor=ally.getArmorValue();
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(ModItems.GUILD_CHARM.get(),3));
        var menu=new com.example.isekai_life.guild.companion.CompanionMenu(1,p.getInventory(),ally,"priest");
        for(int i=6;i<9;i++)menu.quickMoveStack(p,36+p.getInventory().selected);
        test.assertTrue(p.getMainHandItem().isEmpty(),"three equipped charms");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(Items.IRON_SWORD));
        menu.quickMoveStack(p,36+p.getInventory().selected);
        test.assertTrue(ally.getMainHandItem().is(Items.IRON_SWORD),"live weapon");
        menu.quickMoveStack(p,0);
        test.assertTrue(ally.getMainHandItem().isEmpty()&&p.getInventory().countItem(Items.IRON_SWORD)==1,"return weapon");
        test.assertTrue(menu.clickMenuButton(p,0)&&menu.clickMenuButton(p,0),"guard and follow");
        test.assertTrue(ally.getArmorValue()==baseArmor+3,"accessory fallback");
        ally.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,new ItemStack(Items.DIAMOND_HELMET));
        menu.broadcastChanges();
        test.assertTrue(menu.getSlot(5).getItem().is(Items.DIAMOND_HELMET),"external equipment sync");
        float hp=ally.getHealth();
        var attack=l.damageSources().playerAttack(p);
        test.assertTrue(p.isAlliedTo(ally)&&ally.isAlliedTo(p),"mutual alliance before sweep");
        test.assertTrue(!ally.hurt(attack,1000)&&!ally.hurt(l.damageSources().indirectMagic(p,p),50)&&ally.getHealth()==hp,"friendly damage");
        var hit=new net.minecraftforge.event.entity.living.LivingHurtEvent(ally,attack,10);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(hit);
        test.assertTrue(hit.isCanceled()&&hit.getAmount()==0,"friendly event");
        var peer=net.minecraftforge.common.util.FakePlayerFactory.get(l,new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(),"GuildPeer"));
        h.getCompound("members").putString(peer.getUUID().toString(),"MEMBER");
        var swing=new net.minecraftforge.event.entity.living.LivingAttackEvent(ally,l.damageSources().playerAttack(peer),10);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.post(swing);
        test.assertTrue(swing.isCanceled()&&!ally.hurt(swing.getSource(),10),"party protection");
        h.getCompound("members").remove(peer.getUUID().toString());
        var enemy=net.minecraft.world.entity.EntityType.ZOMBIE.create(l);
        ally.hurt(l.damageSources().mobAttack(enemy),1000);
        test.assertTrue(ally.isAlive()&&ally.getHealth()==1,"downed");
        com.example.isekai_life.guild.companion.CompanionManager.action(p,h,new String[]{"dismiss","mikasaoka"});
        test.assertTrue(d.getCompound("mail").size()==4,"gear return");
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
        test.assertTrue(jobs.isEmpty()&&d.getLong("walletBalance")==before-140&&d.getCompound("mail").size()==5,"insurance");
    }
    private static void checkPlacement(GameTestHelper test,BlockPos pos,net.minecraft.world.level.block.state.BlockState expected){
        var l=test.getLevel();
        var original=l.getBlockState(pos);
        l.setBlock(pos,expected,2|16);
        test.assertTrue(l.getBlockState(pos)==expected,"placed state "+expected);
        l.setBlock(pos,original,2|16);
    }
    @GameTest(template="guild_air",timeoutTicks=4400)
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
        for(var coin:List.of(ModItems.COPPER_COIN,ModItems.SILVER_COIN,ModItems.GOLD_COIN,ModItems.PLATINUM_COIN))
            IsekaiCurrency.withdraw(p,coin.get(),1);
        test.assertTrue(IsekaiCurrency.depositAll(p)==1010101,"all denominations");
        IsekaiCurrency.withdraw(p,ModItems.COPPER_COIN.get(),250);
        IsekaiCurrency.bank(p,new String[]{"deposit","copper","50"});
        IsekaiCurrency.bank(p,new String[]{"convert"});
        test.assertTrue(p.getInventory().countItem(ModItems.SILVER_COIN.get())==2&&IsekaiCurrency.depositAll(p)==200,"arbitrary coin amounts");
        IsekaiCurrency.withdraw(p,ModItems.SILVER_COIN.get(),64);
        test.assertTrue(IsekaiCurrency.depositAll(p)==6400,"withdraw stack");
        IsekaiCurrency.withdraw(p,ModItems.COPPER_COIN.get(),4000);
        long remainder=person(p).getCompound("coinMail").getLong("copper");
        test.assertTrue(remainder>0&&IsekaiCurrency.depositAll(p)+remainder==4000,"mail overflow");
        IsekaiCurrency.collect(p);
        test.assertTrue(IsekaiCurrency.depositAll(p)==remainder,"mail delivery");
        var origin=test.absolutePos(new BlockPos(17,1,3));
        p.setPos(origin.getX(),origin.getY(),origin.getZ());
        var h=db.create(p,origin,Direction.SOUTH);
        l.setBlockAndUpdate(origin,ModBlocks.STONE_GUILD.get().defaultBlockState());
        for(int r=0;r<4;r++){
            var copy=h.copy();
            copy.putInt("facing",r);
            for(int lv=1;lv<=5;lv++){
                var layout=blocks(l,copy,0,"main_hall/hall_lv"+lv);
                test.assertTrue(layout.get(at(copy,0,1,7)).is(ModBlocks.DESK.get()),"rotated desk");
                var front=Direction.from2DDataValue(r).getOpposite();
                for(int part=0;part<4;part++){
                    var tile=layout.get(at(copy,-7,1+part/2,5-part%2));
                    test.assertTrue(tile!=null&&tile.is(ModBlocks.BOARD.get())&&
                        tile.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.FACING)==front.getClockWise()&&
                        tile.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.RIGHT)==(part%2==1)&&
                        tile.getValue(com.example.isekai_life.guild.block.GuildBoardBlock.TOP)==(part>=2),"rotated board "+r+"/"+part);
                }
                test.assertTrue(at(copy,-3,0,0).equals(origin),"side stone");
                for(int y=1;y<=3;y++)for(int a=0;a<2;a++){
                    for(int z=1;z<=17;z++)
                        test.assertTrue(layout.get(at(copy,z>=6&&z<=10?3+a:a,y,z)).isAir(),"main path");
                    for(int x=-8;x<=8;x++)test.assertTrue(layout.get(at(copy,x,y,11+a)).isAir(),"side path");
                }
                var roof=layout.get(at(copy,-8,lv>=3?9:6,1));
                test.assertTrue(roof.is(Blocks.SPRUCE_STAIRS)&&roof.getValue(StairBlock.FACING)==front.getClockWise()&&
                    roof.getValue(StairBlock.HALF)==Half.BOTTOM,"roof rotation");
                var lamp=layout.get(at(copy,-1,lv>=3?7:4,3));
                test.assertTrue(lamp.is(Blocks.LANTERN)&&lamp.getValue(LanternBlock.HANGING),"lantern");
                var sample=origin.offset(r*3-5,1,4);
                checkPlacement(test,sample.above(2),roof);
                checkPlacement(test,sample.above(3),lamp);
                checkPlacement(test,sample.above(4),layout.get(at(copy,0,1,7)));
            }
            for(int lv=1;lv<=4;lv++){
                var dorm=blocks(l,copy,5,"dormitory/dorm_lv"+lv);
                test.assertTrue(dorm.values().stream().filter(s->s.getBlock() instanceof BedBlock).count()==2*lv,"beds");
                for(int y=1;y<=3;y++)for(int a=0;a<2;a++){
                    test.assertTrue(dorm.get(at(copy,a,y,18)).isAir(),"dorm entrance");
                    for(int x=-7;x<=7;x++)test.assertTrue(dorm.get(at(copy,x,y,25+a)).isAir(),"dorm path");
                }
                var head=dorm.get(at(copy,-2,1,29));
                checkPlacement(test,origin.offset(r*3-5,1,5),head);
                test.assertTrue(head.getValue(BedBlock.PART)==BedPart.HEAD&&head.getValue(BedBlock.FACING)==Direction.from2DDataValue(r),"bed direction");
            }
            for(String type:HallSlotManager.TYPES)for(int lv=1;lv<=3;lv++){
                String file=(HallSlotManager.TYPES.indexOf(type)<5?"merchants/":"facilities/")+type+"/lv"+lv;
                for(int slot=1;slot<=4;slot++){
                    var module=blocks(l,copy,slot,file);
                    for(int y=1;y<=3;y++)for(int a=0;a<2;a++)
                        test.assertTrue(module.get(at(copy,slot%2==1?-9:9,y,(slot<=2?11:25)+a)).isAir(),"module "+file);
                }
            }
        }
        var sampleBase=at(h,1,-1,5);
        l.setBlock(sampleBase,Blocks.WATER.defaultBlockState(),2);
        var job=GuildBuildScheduler.job(0,"","main_hall/hall_lv1");
        job.putBoolean("initial",true);
        GuildBuildScheduler.start(l,h,job);
        test.runAfterDelay(10,()->{
            var saved=db.save(new CompoundTag()).getCompound(h.getString("id"));
            test.assertTrue(saved.getCompound("construction").getInt("cursor")>0,"progress");
            db.halls.put(h.getString("id"),saved);
        });
        test.runAfterDelay(1060,()->{
            var hall=db.find(p.getUUID());
            if(hall.contains("construction")){
                var j=hall.getCompound("construction");
                var steps=HallBuildTask.plan(l,hall,j,false).steps();
                int index=j.getInt("cursor");
                var step=steps.get(Math.min(index,steps.size()-1));
                test.fail("stuck "+index+"/"+steps.size()+" at "+step.pos()+" loaded="+l.isLoaded(step.pos())+" expected="+step.state()+" actual="+l.getBlockState(step.pos()));
            }
            test.assertTrue(l.getBlockState(at(hall,0,1,7)).is(ModBlocks.DESK.get()),"desk");
            test.assertTrue(l.getBlockState(at(hall,-2,1,29)).is(Blocks.RED_BED),"bed");
            test.assertTrue(GuildQuestManager.journal(p).contains("ch1_01"),"quests");
            test.assertTrue(l.getBlockState(sampleBase).is(Blocks.COBBLESTONE)&&hall.contains("builtTick"),"foundation and reclaim window");
            checkOrders(test,p,hall);
            test.assertTrue(!hall.contains("reclaimPlan"),"orders lock reclaim");
            test.assertTrue(hall.getInt("milestone")==2,"rank milestone");
            child(hall,"pool").putInt("steel",12);
            HallSlotManager.execute(p,hall,new String[]{"hall"});
        });
        test.runAfterDelay(1300,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(hall.getInt("level")==2,"upgrade");
            p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,new ItemStack(ModItems.ISEKAI_LEDGER.get()));
            test.assertTrue(!IsekaiCurrency.remoteAllowed(p),"remote locked");
            HallSlotManager.execute(p,hall,new String[]{"slot","1","guild_warehouse"});
        });
        test.runAfterDelay(1550,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(HallSlotManager.level(hall,"guild_warehouse")==1,"warehouse");
            test.assertTrue(hall.getCompound("pool").getInt("steel")==0,"payment");
            test.assertTrue(l.getBlockState(at(hall,-2,1,29)).is(Blocks.RED_BED),"dorm protected");
            var warehouses=com.example.isekai_life.guild.facility.Facilities.stores(p,hall);
            test.assertTrue(!warehouses.isEmpty(),"missing barrel");
            warehouses.get(0).setItem(0,new ItemStack(Items.OAK_LOG));
            com.example.isekai_life.guild.facility.StoreTerminal.access(p,hall,new String[]{"craft","minecraft:oak_planks"});
            test.assertTrue(p.getInventory().countItem(Items.OAK_PLANKS)==4,"warehouse crafting");
            warehouses.get(0).setItem(0,new ItemStack(ModItems.FORGE_STEEL_INGOT.get(),8));
            HallSlotManager.execute(p,hall,new String[]{"dorm"});
            test.assertTrue(warehouses.get(0).isEmpty(),"warehouse deduction");
        });
        test.runAfterDelay(1850,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(l.getBlockState(at(hall,-2,1,29)).is(Blocks.BLUE_BED),"upgraded bed");
            test.assertTrue(l.getBlockState(origin).is(ModBlocks.STONE_GUILD.get())&&l.isEmptyBlock(origin.above()),"protected cornerstone");
            test.assertTrue(hall.getInt("dorm")==2,"dorm upgrade "+hall.getCompound("construction"));
            child(hall,"pool").putInt("steel",8);
            HallSlotManager.execute(p,hall,new String[]{"slot","1","guild_warehouse"});
            var obstacle=center(hall,1).offset(0,1,-2);
            l.setBlockAndUpdate(obstacle,Blocks.DIRT.defaultBlockState());
        });
        test.runAfterDelay(1860,()->{
            var hall=db.find(p.getUUID());
            var obstacle=center(hall,1).offset(0,1,-2);
            test.assertTrue(hall.getCompound("construction").getLong("blocked")==obstacle.asLong(),"blocked position");
            GuildBuildScheduler.control(p,hall,"clear");
        });
        test.runAfterDelay(1870,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(l.getBlockState(center(hall,1).offset(0,1,-2)).is(Blocks.BARREL),"force clear");
            child(hall,"pool").putInt("steel",4);
            HallSlotManager.execute(p,hall,new String[]{"slot","1","blacksmith"});
            // Conversion clears both layers of storage before installing the smithy.
        });
        test.runAfterDelay(1872,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(hall.getCompound("construction").getInt("cursor")>0,"partial conversion");
            GuildBuildScheduler.control(p,hall,"cancel");
        });
        test.runAfterDelay(2000,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(!hall.contains("construction")&&hall.getCompound("pool").getInt("steel")==4,"rollback refund");
            test.assertTrue(HallSlotManager.level(hall,"guild_warehouse")==2,"rollback level");
            test.assertTrue(l.getBlockState(center(hall,1).offset(-3,2,-3)).is(Blocks.CHEST),"rollback chest");
            hall.putInt("milestone",3);
            child(hall,"pool").putInt("steel",12);
            HallSlotManager.execute(p,hall,new String[]{"hall"});
        });
        test.runAfterDelay(2630,()->{
            var hall=db.find(p.getUUID());
            test.assertTrue(hall.getInt("level")==3&&l.getBlockState(origin).is(ModBlocks.STONE_GUILD.get())&&l.isEmptyBlock(origin.above()),"lv3 protected stone");
            var d=person(p);
            test.assertTrue(IsekaiCurrency.remoteAllowed(p),"remote unlocked");
            p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,ItemStack.EMPTY);
            test.assertTrue(!IsekaiCurrency.remoteAllowed(p),"credential required");
            long wallet=d.getLong("walletBalance");
            d.putBoolean("autoDeposit",true);
            var remote=child(child(d,"orders"),"4");
            remote.putString("target","minecraft:zombie");
            remote.putInt("count",1);
            remote.putString("state","ACTIVE");
            remote.putInt("reward",250);
            GuildQuestManager.death(new net.minecraftforge.event.entity.living.LivingDeathEvent(
                net.minecraft.world.entity.EntityType.ZOMBIE.create(l),l.damageSources().playerAttack(p)));
            test.assertTrue(!d.getCompound("orders").contains("4"),"remote completion");
            test.assertTrue(d.getLong("walletBalance")==wallet+250,"remote reward");
            var offers=com.example.isekai_life.guild.quest.CommissionTemplateManager.offers(p,hall);
            test.assertTrue(offers.stream().anyMatch(o->o.id().equals("gather_diamond")),"level unlock");
            com.example.isekai_life.guild.dispatch.DispatchService.publish(p,hall,"publish gather_raw_iron 150 -1 1 -");
            var j=d.getCompound("dispatch").getCompound("1");
            test.assertTrue(d.getLong("walletBalance")==wallet-300&&j.getInt("chance")==50,"publish cost and chance");
            j.putString("result","全军覆没");
            j.putLong("end",0);
            com.example.isekai_life.guild.dispatch.DispatchService.settleReady(p);
            test.assertTrue(d.getLong("walletBalance")==wallet+60,"20 percent loss and insurance");
            var profile=com.example.isekai_life.network.SyncProfilePacket.snapshot(p);
            test.assertTrue(profile.joined() && profile.balance()==wallet+60 && profile.role().equals("LEADER"),"profile");
            for (String target:new String[]{"gather minecraft:bedrock 1 100","gather minecraft:command_block 1 100",
                    "gather minecraft:coal -2 100","gather minecraft:coal 64 100","hunt minecraft:player 1 150",
                    "hunt minecraft:zombie 33 2000","gather minecraft:diamond_sword 2 100",
                    "hunt unknown:not_real 1 500","gather minecraft:zombie_spawn_egg 1 200","gather minecraft:coal 1 1000001"}) {
                try {
                    com.example.isekai_life.guild.dispatch.DispatchService.publishCustom(p,hall,"publish_custom "+target+" -1 0 -");
                    test.fail("invalid custom accepted "+target);
                } catch(IllegalArgumentException expected) {}
            }
            test.assertTrue(d.getLong("walletBalance")==wallet+60 && d.getCompound("dispatch").isEmpty(),"no invalid debit");
            com.example.isekai_life.guild.dispatch.DispatchService.publishCustom(p,hall,"publish_custom gather minecraft:oak_log 4 100 -1 0 -");
            var customDispatch=d.getCompound("dispatch").getCompound("1");
            var output=ItemStack.of(customDispatch.getCompound("loot"));
            test.assertTrue(output.is(Items.OAK_LOG) && output.getCount()==4 && d.getLong("walletBalance")==wallet-40,"custom gathering");
            customDispatch.putString("result","大成功");
            customDispatch.putLong("end",0);
            com.example.isekai_life.guild.dispatch.DispatchService.settleReady(p);
            test.assertTrue(d.getCompound("dispatch").isEmpty(),"custom settlement");
            com.example.isekai_life.guild.dispatch.DispatchService.publishCustom(p,hall,"publish_custom hunt minecraft:creeper 3 200 -1 0 -");
            var hunt=d.getCompound("dispatch").getCompound("1");
            test.assertTrue(hunt.getString("huntTarget").equals("minecraft:creeper")
                    && ItemStack.of(hunt.getCompound("loot")).is(Items.EMERALD),"custom hunt");
            hunt.putString("result","大成功");
            hunt.putLong("end",0);
            com.example.isekai_life.guild.dispatch.DispatchService.settleReady(p);
            db.halls.remove(hall.getString("id"));
            // Rebuild on an empty footprint to exercise the actual timed undo path.
            for(int x=-8;x<=8;x++)for(int z=1;z<=32;z++)for(int y=18;y>=0;y--){
                var spot=at(hall,x,y,z);
                if(!l.isEmptyBlock(spot))l.setBlock(spot,Blocks.AIR.defaultBlockState(),2|16);
            }
            var again=db.create(p,origin,Direction.SOUTH);
            var job2=GuildBuildScheduler.job(0,"","main_hall/hall_lv1");
            job2.putBoolean("initial",true);
            GuildBuildScheduler.start(l,again,job2);
        });
        test.runAfterDelay(3700,()->{
            var hall=db.find(p.getUUID());
            int priorCount=p.getInventory().countItem(ModItems.CORNERSTONE.get());
            child(hall,"pool").putInt("steel",1);
            try{GuildBuildScheduler.reclaim(p,hall);test.fail("reclaim with pool");}catch(IllegalArgumentException expected){}
            child(hall,"pool").putInt("steel",0);
            GuildBuildScheduler.reclaim(p,hall);
            test.assertTrue(db.find(p.getUUID())==null&&l.isEmptyBlock(origin)&&l.isEmptyBlock(at(hall,0,1,7))&&
                p.getInventory().countItem(ModItems.CORNERSTONE.get())==priorCount+1,"timed reclaim");
            test.succeed();
        });
    }
}
