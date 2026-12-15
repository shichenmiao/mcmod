package com.example.isekai_life.enchanting;

import com.example.isekai_life.network.RunicActionPacket;
import com.example.isekai_life.profession.*;
import com.example.isekai_life.registry.ModItems;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.Container;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.*;
import static com.example.isekai_life.enchanting.WeaponAffixHelper.*;
import static com.example.isekai_life.network.RunicActionPacket.Action.*;

@GameTestHolder("isekai_life")
@PrefixGameTestTemplate(false)
public class RunicGameTests {
    @GameTest(template="guild_air")
    public static void excavate(GameTestHelper test) {
        var world=test.getLevel();
        var p=FakePlayerFactory.get(world,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"RuneCheck"));
        var table=test.absolutePos(new BlockPos(1,1,1));
        world.setBlockAndUpdate(table,Blocks.ENCHANTING_TABLE.defaultBlockState());
        p.setPos(table.getX(),table.getY(),table.getZ());
        var shelf=table.offset(2,0,0);
        world.setBlockAndUpdate(shelf,Blocks.CHISELED_BOOKSHELF.defaultBlockState());
        var book=new ItemStack(ModItems.INSCRIPTION_TOME.get());
        test.assertTrue(book.is(net.minecraft.tags.ItemTags.BOOKSHELF_BOOKS),"tome tag");
        var board=new ExcavationBoard(42,false,0);
        var d=board.deposits(world.getSeed()).stream().filter(v->v.type().max>1).findFirst().orElseThrow();
        write(book,List.of(d.type().at(3,0)));
        ((Container)world.getBlockEntity(shelf)).setItem(0,book);
        var weapon=new ItemStack(Items.IRON_SWORD);
        weapon.getOrCreateTag().put(BOARD,board.save());
        var menu=new RunicEnchantMenu(1,p.getInventory(),table);
        menu.getSlot(0).set(weapon);
        menu.getSlot(1).set(new ItemStack(ModItems.AETHER_CHISEL.get(),12));
        menu.broadcastChanges();
        test.assertTrue(menu.hints.get(34)==1,"shelf");
        for (int cell=0;cell<30;cell++) if ((d.mask()&(1<<cell))!=0) {
            test.assertTrue(menu.hints.get(cell)>=300,"resonance");
            var packet=new RunicActionPacket(1,HIT,cell,-1,0);
            menu.act(p,packet);
            menu.act(p,packet);
        }
        test.assertTrue(menu.getSlot(1).getItem().getCount()==8 && free(weapon).size()==1 && free(weapon).get(0).level()==3,"reward");
        var tome=new ItemStack(ModItems.INSCRIPTION_TOME.get());
        p.getInventory().setItem(4,tome);
        menu.act(p,new RunicActionPacket(1,EXTRACT,0,4,0));
        test.assertTrue(free(weapon).isEmpty() && free(tome).size()==1,"extract");
        int part=parts(weapon).indexOf(d.type().parts.iterator().next());
        menu.act(p,new RunicActionPacket(1,SOCKET,0,4,part));
        test.assertTrue(free(tome).isEmpty() && level(weapon,d.type())==3,"socket");
        var grid=(net.minecraft.world.inventory.CraftingContainer)p.inventoryMenu.getSlot(1).container;
        grid.setItem(0,new ItemStack(Items.IRON_INGOT));
        grid.setItem(1,new ItemStack(Items.AMETHYST_SHARD));
        var recipe=(RunicRecipe)world.getRecipeManager().byKey(
                net.minecraft.resources.ResourceLocation.tryParse("isekai_life:aether_chisel")).orElseThrow();
        test.assertTrue(!recipe.matches(grid,world),"craft gate");
        ProfessionData.setProfession(p,Profession.RUNESMITH);
        test.assertTrue(recipe.matches(grid,world),"craft allowed");
        ProfessionData.addXp(p,5000);
        for (var talent:RunesmithTalent.values())
            test.assertTrue(ProfessionTalentData.learn(p,talent),"learn "+talent.id());
        write(tome,List.of(AffixCatalog.EDGE.at(2,0),AffixCatalog.REBOUND.at(1,0)));
        menu.act(p,new RunicActionPacket(1,SOCKET,0,4,0));
        test.assertTrue(free(tome).size()==2 && level(weapon,AffixCatalog.EDGE)==2
                && menu.getSlot(1).getItem().getCount()==7,"copy cost");
        var gem=new ItemStack(ModItems.RUNE_GEM.get());
        write(gem,List.of(AffixCatalog.WARD.at(2,0)));
        p.getInventory().setItem(5,gem);
        menu.act(p,new RunicActionPacket(1,SOCKET,0,5,1));
        test.assertTrue(gem.isEmpty() && level(weapon,AffixCatalog.WARD)==2,"gem");
        menu.act(p,new RunicActionPacket(1,REMOVE,0,-1,1));
        test.assertTrue(level(weapon,AffixCatalog.WARD)==0 && p.getInventory().items.stream()
                .anyMatch(s->s.is(ModItems.RUNE_GEM.get()) && free(s).get(0).level()==2),"recover");
        p.getInventory().selected=4;
        p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,new ItemStack(Items.ENCHANTED_BOOK));
        RunicResearch.use(p);
        test.assertTrue(p.getOffhandItem().isEmpty() && free(tome).get(0).researchProgress()==50,"research");
        test.succeed();
    }
}
