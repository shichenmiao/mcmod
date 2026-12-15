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
        var blade=new ItemStack(ModItems.GUILD_BLADE.get());
        test.assertTrue(blade.getMaxDamage()==1800 && blade.getItem().isValidRepairItem(blade,
                new ItemStack(ModItems.FORGE_STEEL_INGOT.get())),"guild blade durability and repair");
        var legacy=new ItemStack(ModItems.INSCRIPTION_GRIMOIRE.get());
        write(legacy,List.of(AffixCatalog.TEMPO.at(2,40)));
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,legacy);
        var migrated=legacy.use(world,p,net.minecraft.world.InteractionHand.MAIN_HAND).getObject();
        test.assertTrue(capacity(migrated)==8 && migrated.is(ModItems.INSCRIPTION_TOME.get()) && free(migrated).equals(free(legacy)),"legacy conversion");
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
            int before=menu.getSlot(1).getItem().getCount();
            menu.act(p,packet);
            menu.act(p,packet);
            test.assertTrue(menu.hints.get(35+cell)==2 && menu.getSlot(1).getItem().getCount()==before,"cracks");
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
        menu.act(p,new RunicActionPacket(1,SOCKET,0,5,0));
        test.assertTrue(!gem.isEmpty(),"gem cannot replace part");
        menu.act(p,new RunicActionPacket(1,GEM_SOCKET,0,5,0));
        test.assertTrue(gem.isEmpty() && level(weapon,AffixCatalog.WARD)>=2,"gem");
        test.assertTrue(level(weapon,AffixCatalog.EDGE)==2,"coexist");
        menu.act(p,new RunicActionPacket(1,GEM_REMOVE,0,-1,0));
        test.assertTrue(level(weapon,AffixCatalog.EDGE)==2,"preserve");
        // A randomly chosen first inscription may itself be Ward.
        if (d.type()==AffixCatalog.WARD) weapon.getTagElement(SLOTS).remove("1");
        test.assertTrue(level(weapon,AffixCatalog.WARD)==0 && p.getInventory().items.stream()
                .anyMatch(s->s.is(ModItems.RUNE_GEM.get()) && free(s).get(0).level()==2),"recover");
        world.setBlockAndUpdate(table,Blocks.LECTERN.defaultBlockState());
        var research=new RunicResearchMenu(2,p.getInventory(),table);
        research.getSlot(0).set(p.getInventory().removeItemNoUpdate(4));
        research.getSlot(1).set(new ItemStack(Items.ENCHANTED_BOOK));
        research.broadcastChanges();
        var action=com.example.isekai_life.network.RunicResearchPacket.Action.RESEARCH_BOOK;
        research.act(p,action,1);
        test.assertTrue(research.getSlot(1).hasItem(),"reject wrong index");
        research.act(p,action,0);
        test.assertTrue(!research.getSlot(1).hasItem() && free(tome).get(0).researchProgress()==50,"research");
        test.assertTrue(capacity(tome)==12,"level capacity");
        ProfessionData.setProfession(p,Profession.NONE);
        var fresh=new ItemStack(ModItems.INSCRIPTION_TOME.get());
        research.getSlot(0).set(fresh);
        research.getSlot(2).set(new ItemStack(Items.GOLD_INGOT,2));
        research.act(p,com.example.isekai_life.network.RunicResearchPacket.Action.EXPAND_TOME,0);
        test.assertTrue(capacity(fresh)==8 && !research.getSlot(2).hasItem(),"expand");
        research.getSlot(2).set(new ItemStack(Items.DIAMOND));
        research.act(p,com.example.isekai_life.network.RunicResearchPacket.Action.EXPAND_TOME,0);
        test.assertTrue(capacity(fresh)==12 && !research.getSlot(2).hasItem(),"diamond expand");
        write(fresh,List.of(AffixCatalog.REBOUND.at(1,0),AffixCatalog.DRAIN.at(1,0)));
        var donor=new ItemStack(ModItems.INSCRIPTION_TOME.get());
        write(donor,List.of(AffixCatalog.DRAIN.at(1,0)));
        research.getSlot(1).set(donor);
        research.broadcastChanges();
        research.act(p,com.example.isekai_life.network.RunicResearchPacket.Action.SELECT_ENTRY,1);
        research.act(p,com.example.isekai_life.network.RunicResearchPacket.Action.RESEARCH_DONOR,1);
        test.assertTrue(free(donor).isEmpty() && Math.abs(free(fresh).get(1).researchProgress()-80/1.5)<.001,"donor");
        p.experienceLevel=3;
        research.act(p,com.example.isekai_life.network.RunicResearchPacket.Action.RESEARCH_XP,1);
        test.assertTrue(p.experienceLevel==2 && Math.abs(free(fresh).get(1).researchProgress()-100/1.5)<.001,"xp");
        var data=com.example.isekai_life.guild.Guild.person(p);
        var hall=new net.minecraft.nbt.CompoundTag();
        var shop=com.example.isekai_life.guild.Guild.child(hall,"slot1");
        shop.putString("type","appraisal");
        shop.putInt("level",1);
        data.putLong("walletBalance",100);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(ModItems.UNIDENTIFIED_RELIC.get()));
        p.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,new ItemStack(ModItems.RARE_CATALYST.get()));
        com.example.isekai_life.guild.merchant.GuildMerchant.trade(p,hall,new String[]{"trade","appraisal"});
        test.assertTrue(p.getOffhandItem().isEmpty() && p.getInventory().countItem(ModItems.FORGE_STEEL_INGOT.get())==2
                && p.getInventory().items.stream().anyMatch(s->s.is(ModItems.GUILD_BLADE.get()) && s.isEnchanted()),"catalyst");
        var order=com.example.isekai_life.guild.Guild.child(com.example.isekai_life.guild.Guild.child(data,"orders"),"1");
        order.putString("target","minecraft:zombie");
        order.putString("state","ACTIVE");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,blade);
        var hurt=new net.minecraftforge.event.entity.living.LivingHurtEvent(net.minecraft.world.entity.EntityType.ZOMBIE.create(world),world.damageSources().playerAttack(p),10);
        com.example.isekai_life.item.ItemGuildBlade.bonus(hurt);
        test.assertTrue(hurt.getAmount()==11.5f,"hunt damage");
        var profile=com.example.isekai_life.network.SyncProfilePacket.snapshot(p);
        var buf=new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        try {
            profile.encode(buf);
            test.assertTrue(!profile.joined() && profile.equals(com.example.isekai_life.network.SyncProfilePacket.decode(buf)),"profile codec");
        } finally { buf.release(); }
        test.succeed();
    }
}
