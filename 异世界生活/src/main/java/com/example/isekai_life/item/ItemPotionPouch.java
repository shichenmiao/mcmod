package com.example.isekai_life.item;

import com.example.isekai_life.brewing.*;
import com.example.isekai_life.curios.sins.CuriosLookup;
import com.example.isekai_life.inventory.PotionPouchMenu;
import com.example.isekai_life.profession.*;
import com.example.isekai_life.registry.ModItems;
import java.util.*;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkHooks;

@Mod.EventBusSubscriber(modid="isekai_life")
public class ItemPotionPouch extends Item {
    public ItemPotionPouch() { super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON)); }
    public static ItemStack equipped(Player p) { return CuriosLookup.worn(p,ModItems.POTION_POUCH.get()); }
    public static int size(ItemStack s) {
        int tier=s.hasTag()?s.getTag().getInt("PouchTier"):1;
        return Math.min(3,Math.max(1,tier))*6;
    }
    public static boolean accepts(ItemStack s) {
        if (s.isEmpty()) return false;
        if (s.getItem() instanceof ItemOilJar || s.getItem() instanceof ItemAlchemyFlask || s.getItem() instanceof ItemElixirVial)
            return !PotionUtils.getMobEffects(s).isEmpty();
        return s.getItem() instanceof PotionItem;
    }
    public static NonNullList<ItemStack> read(ItemStack pouch) {
        var items=NonNullList.withSize(size(pouch),ItemStack.EMPTY);
        var tag=pouch.getTagElement("PouchContents");
        if (tag!=null) ContainerHelper.loadAllItems(tag,items);
        return items;
    }
    public static void store(ItemStack pouch,NonNullList<ItemStack> items) {
        pouch.getOrCreateTag().put("PouchContents",ContainerHelper.saveAllItems(new net.minecraft.nbt.CompoundTag(),items));
    }
    @SubscribeEvent public static void lining(net.minecraftforge.event.level.ExplosionEvent.Detonate e) {
        e.getAffectedEntities().removeIf(entity->entity instanceof net.minecraft.world.entity.item.ItemEntity drop
                && drop.getItem().getItem() instanceof ItemPotionPouch && size(drop.getItem())>=12);
    }
    @Override public void appendHoverText(ItemStack s,Level level,List<Component> lines,TooltipFlag flag) {
        lines.add(Component.literal("§6"+size(s)+" 格 · 腰带 · 饮用速度 +20%"+(size(s)>=12?" · 防碎内衬":"")));
        lines.add(Component.literal("§7右键整理 · 按住药袋键选择 · 潜行按键整理已装备药袋"));
    }
    @Override public InteractionResultHolder<ItemStack> use(Level l,Player p,InteractionHand hand) {
        if (p instanceof ServerPlayer sp) open(sp,hand==InteractionHand.MAIN_HAND?p.getInventory().selected:40);
        return InteractionResultHolder.sidedSuccess(p.getItemInHand(hand),l.isClientSide);
    }
    public static void open(ServerPlayer p,int origin) {
        var bag=origin<0?equipped(p):p.getInventory().getItem(origin);
        if (!(bag.getItem() instanceof ItemPotionPouch)) return;
        NetworkHooks.openScreen(p,new SimpleMenuProvider((id,inv,user)->new PotionPouchMenu(id,inv,origin,bag),
                Component.literal("随身药袋")),b->{b.writeInt(origin);b.writeItem(bag);});
    }
    @SubscribeEvent public static void drink(LivingEntityUseItemEvent.Start e) {
        if (e.getEntity() instanceof Player p && e.getItem().getUseAnimation()==UseAnim.DRINK && !equipped(p).isEmpty())
            e.setDuration(Math.max(1,Math.round(e.getDuration()/1.2f)));
    }

    private record Drink(ItemStack bag,int index,ItemStack dose,long end) {}
    private static final Map<UUID,Drink> pending=new HashMap<>();
    @SubscribeEvent public static void logout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
        pending.remove(e.getEntity().getUUID());
    }
    @SubscribeEvent public static void tick(TickEvent.PlayerTickEvent e) {
        if (e.phase!=TickEvent.Phase.END || !(e.player instanceof ServerPlayer p)) return;
        var use=pending.get(p.getUUID());
        if (use==null) return;
        if (!p.isAlive() || p.isSpectator() || p.containerMenu!=p.inventoryMenu || equipped(p)!=use.bag) {
            pending.remove(p.getUUID()); return;
        }
        if (p.level().getGameTime()<use.end) return;
        pending.remove(p.getUUID());
        var items=read(use.bag);
        if (use.index>=items.size() || !ItemStack.matches(items.get(use.index),use.dose)) return;
        var dose=items.get(use.index);
        var sample=dose.copy();
        sample.setCount(1);
        var result=dose.finishUsingItem(p.level(),p);
        if (!result.isEmpty() && !accepts(result)) {
            var remainingBottle=com.example.isekai_life.backpack.BackpackProfessionHandler.recycleEmptyBottle(p,result);
            if (!remainingBottle.isEmpty()) p.getInventory().placeItemBackInInventory(remainingBottle);
            result=ItemStack.EMPTY;
        }
        if (result.isEmpty()) {
            result=com.example.isekai_life.backpack.BackpackProfessionHandler.tryRefillPotionPouch(p,sample);
        }
        items.set(use.index,result);
        store(use.bag,items);
    }

    public static void quick(ServerPlayer p,int slot) {
        var bag=equipped(p);
        if (bag.isEmpty() || p.containerMenu!=p.inventoryMenu || p.isSpectator() || !p.isAlive()
                || p.isUsingItem() || pending.containsKey(p.getUUID())) return;
        if (slot==-1) { open(p,-1); return; }
        if (slot<0 || slot>=Math.min(8,size(bag)) || p.getCooldowns().isOnCooldown(bag.getItem())) return;
        var items=read(bag);
        var dose=items.get(slot);
        if (!accepts(dose) || p.getCooldowns().isOnCooldown(dose.getItem())) return;
        var sample=dose.copy();
        sample.setCount(1);
        int cooldown=40;
        if (dose.getItem() instanceof ItemOilJar) {
            if (!BladeOilHelper.applyOilToMainHand(p,dose)) return;
        } else if (dose.getItem() instanceof ItemAlchemyFlask || dose.getItem() instanceof ThrowablePotionItem) {
            com.example.isekai_life.entity.ThrownAlchemyFlask.launch(p,dose);
        } else {
            int duration=Math.max(1,Math.round(dose.getUseDuration()/1.2f));
            pending.put(p.getUUID(),new Drink(bag,slot,dose.copy(),p.level().getGameTime()+duration));
            p.playSound(net.minecraft.sounds.SoundEvents.GENERIC_DRINK,1,1);
            p.displayClientMessage(Component.literal("饮用中 · "+duration/20f+" 秒"),true);
        }
        if (!pending.containsKey(p.getUUID()) && !p.isCreative()) {
            dose.shrink(1);
            if (dose.isEmpty()) {
                items.set(slot,com.example.isekai_life.backpack.BackpackProfessionHandler.tryRefillPotionPouch(p,sample));
            }
            store(bag,items);
        }
        if (ProfessionData.has(p,Profession.WEAVER) && ProfessionTalentData.has(p,WeaverTalent.C1_DOUBLE_STITCH)) cooldown=36;
        p.getCooldowns().addCooldown(bag.getItem(),cooldown);
    }
}
