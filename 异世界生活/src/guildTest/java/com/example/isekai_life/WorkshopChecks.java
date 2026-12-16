package com.example.isekai_life;

import com.example.isekai_life.brewing.*;
import com.example.isekai_life.curios.*;
import com.example.isekai_life.curios.sins.*;
import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.artisan.*;
import com.example.isekai_life.item.ItemPotionPouch;
import com.example.isekai_life.profession.*;
import com.example.isekai_life.registry.ModBlocks;
import com.example.isekai_life.weaving.SourceLoomBlockEntity;
import com.example.isekai_life.weaver.WeaverStamp;
import static com.example.isekai_life.registry.ModItems.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.*;

@GameTestHolder("isekai_life")
@PrefixGameTestTemplate(false)
public class WorkshopChecks {
    private static ServerPlayer player(GameTestHelper t) {
        var p=FakePlayerFactory.get(t.getLevel(),new com.mojang.authlib.GameProfile(UUID.randomUUID(),"WorkCheck"));
        p.setPos(net.minecraft.world.phys.Vec3.atCenterOf(t.absolutePos(new BlockPos(1,2,1))));
        return p;
    }
    @GameTest(batch="workshop",template="guild_air")
    public static void dreams(GameTestHelper t) {
        var p=player(t);
        var tail=new ItemStack(NINE_LIVES_CAT_TAIL.get());
        p.getInventory().setItem(0,tail);
        p.getInventory().setItem(1,new ItemStack(TRUE_DELUSION.get()));
        p.setHealth(12);
        TrueDelusionHandler.activate(p);
        p.setHealth(2);
        var damage=new net.minecraftforge.event.entity.living.LivingDamageEvent(p,p.damageSources().generic(),40);
        GlobalDamagePipelineHandler.settle(damage);
        t.assertTrue(damage.isCanceled() && p.getHealth()==12 && NineLivesCatTailHandler.lives(tail)==9,"rewind before tail");
        p.setHealth(2);
        GlobalDamagePipelineHandler.settle(new net.minecraftforge.event.entity.living.LivingDamageEvent(p,p.damageSources().generic(),40));
        t.assertTrue(NineLivesCatTailHandler.lives(tail)==8 && NineLivesCatTailHandler.protectedNow(p),"cat fate");
        t.assertTrue(TrueDelusionHandler.refunded(100,50,20)==70,"team damage remains");
        t.assertTrue(Math.abs(GlobalDamagePipelineHandler.clamp(1000,100,true)-15)<.01,"boss cap");
        t.assertTrue(t.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                .getHolderOrThrow(SinCombat.SPIRIT).is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR),"spirit tag");
        t.succeed();
    }
    @GameTest(batch="workshop",template="guild_air")
    public static void alchemy(GameTestHelper t) {
        var p=player(t);
        var pos=t.absolutePos(new BlockPos(1,1,1));
        var state=ModBlocks.BREWING_CAULDRON.get().defaultBlockState().setValue(BrewingCauldronBlock.WATER,true);
        p.level().setBlockAndUpdate(pos,state);
        var pot=(BrewingCauldronBlockEntity)p.level().getBlockEntity(pos);
        var effects=List.of(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,200,0));
        t.assertTrue(Math.abs(BrewingRules.potency(false,3,false)-.42)<.0001 && BrewingRules.amplifier(2,false,3,false)==0,"dilution");
        pot.stabilize();
        pot.beginBrew(effects,BrewedPotionType.NORMAL,3,null);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(ALCHEMY_FLASK.get()));
        BrewingService.interact(state,p.level(),pos,p,InteractionHand.MAIN_HAND);
        var dose=p.getInventory().items.stream().filter(s->s.is(ALCHEMY_FLASK.get())).findFirst().orElseThrow();
        t.assertTrue(pot.servings()==2 && PotionUtils.getMobEffects(dose).get(0).getDuration()==150,"flask duration");
        ProfessionData.setProfession(p,Profession.ALCHEMIST);
        p.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(RING_BASE.get()));
        BrewingService.interact(state,p.level(),pos,p,InteractionHand.MAIN_HAND);
        t.assertTrue(pot.servings()==2,"partial pot cannot infuse");
        pot.beginBrew(effects,BrewedPotionType.NORMAL,3,null);
        BrewingService.interact(state,p.level(),pos,p,InteractionHand.MAIN_HAND);
        t.assertTrue(!pot.hasPotion() && !pot.stabilized() && p.getInventory().countItem(ALCHEMY_RING.get())==1,"whole pot infuses ring");
        t.succeed();
    }
    @GameTest(batch="workshop",template="guild_air",timeoutTicks=140)
    public static void stasis(GameTestHelper t) {
        var p=player(t);
        p.getInventory().setItem(0,new ItemStack(CROWN_OF_PERMAFROST.get()));
        var shot=new net.minecraft.world.entity.projectile.Arrow(p.level(),p.getX(),p.getY()+1,p.getZ());
        shot.setDeltaMovement(.1,0,0);
        t.getLevel().addFreshEntity(shot);
        var start=shot.position();
        CrownOfPermafrostHandler.activate(p);
        t.runAfterDelay(30,()->t.assertTrue(shot.position().equals(start) && CrownOfPermafrostHandler.held(shot),"projectile suspension"));
        t.runAfterDelay(104,()->{
            t.assertTrue(!CrownOfPermafrostHandler.held(shot) && !shot.position().equals(start),"projectile resumes");
            shot.discard();
            t.succeed();
        });
    }
    @GameTest(batch="workshop",template="guild_air")
    public static void venom(GameTestHelper t) {
        var p=player(t);
        ProfessionData.setProfession(p,Profession.ALCHEMIST);
        p.getInventory().setItem(1,new ItemStack(BEWITCHING_VENOM.get()));
        var dose=PotionUtils.setPotion(new ItemStack(Items.POTION),Potions.POISON);
        dose.finishUsingItem(p.level(),p);
        t.assertTrue(!p.hasEffect(MobEffects.POISON) && p.hasEffect(MobEffects.REGENERATION),"drinking inversion");
        var boost=BewitchingVenomHandler.potion(p,new MobEffectInstance(MobEffects.MOVEMENT_SPEED,100));
        t.assertTrue(boost.getDuration()==30 && BewitchingVenomHandler.vulnerable(p),"beneficial penalty");
        t.succeed();
    }
    @GameTest(batch="workshop",template="guild_air",timeoutTicks=180)
    public static void loom(GameTestHelper t) {
        var p=player(t);
        var pos=t.absolutePos(new BlockPos(1,1,1));
        p.level().setBlockAndUpdate(pos,ModBlocks.SOURCE_LOOM.get().defaultBlockState());
        var loom=(SourceLoomBlockEntity)p.level().getBlockEntity(pos);
        var bag=new ItemStack(POTION_POUCH.get());
        var items=ItemPotionPouch.read(bag);
        items.set(5,PotionUtils.setPotion(new ItemStack(Items.POTION),Potions.HEALING));
        ItemPotionPouch.store(bag,items);
        loom.items.setItem(0,bag);
        loom.items.setItem(1,new ItemStack(Items.LAPIS_LAZULI,2));
        t.assertTrue(!loom.start(p),"profession gate");
        ProfessionData.setProfession(p,Profession.WEAVER);
        t.assertTrue(loom.start(p) && !loom.start(p),"single start");
        loom.load(loom.saveWithoutMetadata());
        t.runAfterDelay(115,()->{
            var result=loom.items.getItem(2);
            t.assertTrue(ItemPotionPouch.size(result)==12 && PotionUtils.getPotion(ItemPotionPouch.read(result).get(5))==Potions.HEALING,"contents survived");
            t.assertTrue(WeaverStamp.read(result).orElseThrow().weaverId().equals(p.getUUID()),"stamp");
            t.succeed();
        });
    }
    @GameTest(batch="workshop",template="guild_air")
    public static void orders(GameTestHelper t) {
        var p=player(t);
        var d=Guild.person(p);
        d.putLong("walletBalance",20000);
        var data=ArtisanOrderSavedData.get(p);
        ArtisanOrderService.handle(p,-1,"artisan 1");
        t.assertTrue(data.order(p).isEmpty() && d.getLong("walletBalance")==20000,"no charge on missing materials");
        p.getInventory().add(new ItemStack(Items.LEATHER,6));
        ArtisanOrderService.handle(p,-1,"artisan 1");
        var saved=new ArtisanOrderSavedData(data.save(new net.minecraft.nbt.CompoundTag()));
        t.assertTrue(ArtisanOrderService.ready(saved.order(p),p.level().getGameTime()+24000,0),"saved timer");
        ArtisanOrderService.handle(p,-1,"artisan claim");
        t.assertTrue(d.getLong("walletBalance")==10000 && p.getInventory().countItem(Items.LEATHER)==0 && !data.order(p).isEmpty(),"pending");
        d.putInt("completed",1);
        ArtisanOrderService.handle(p,-1,"artisan claim");
        ArtisanOrderService.handle(p,-1,"artisan claim");
        t.assertTrue(data.order(p).isEmpty() && p.getInventory().countItem(POTION_POUCH.get())==1,"claim exactly once");
        var pos=t.absolutePos(new BlockPos(1,1,1));
        p.level().setBlockAndUpdate(pos,Blocks.DIAMOND_ORE.defaultBlockState());
        MinerProspectingService.clearStone(p,pos);
        t.assertTrue(p.level().getBlockState(pos).is(Blocks.DIAMOND_ORE),"ore protected");
        t.succeed();
    }
}
