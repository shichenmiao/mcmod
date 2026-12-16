package com.example.isekai_life.inventory;

import com.example.isekai_life.item.ItemPotionPouch;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

public class PotionPouchMenu extends AbstractContainerMenu {
    public final int count;
    private final ItemStack bag;
    private final int origin;

    public PotionPouchMenu(int id,Inventory inv,int origin,ItemStack bag) {
        super(WorkMenus.POUCH.get(),id);
        this.bag=bag;
        this.origin=origin;
        count=ItemPotionPouch.size(bag);
        var box=new SimpleContainer(count);
        var initial=ItemPotionPouch.read(bag);
        for (int i=0;i<count;i++) {
            box.setItem(i,initial.get(i));
            addSlot(new Slot(box,i,38+i%6*20,24+i/6*20) {
                @Override public boolean mayPlace(ItemStack s) { return ItemPotionPouch.accepts(s); }
            });
        }
        box.addListener(c->{
            if (!inv.player.level().isClientSide) {
                for (int i=0;i<count;i++) initial.set(i,c.getItem(i));
                ItemPotionPouch.store(bag,initial);
                inv.setChanged();
            }
        });
        for (int i=0;i<36;i++) {
            int index=(i+9)%36;
            addSlot(new Slot(inv,index,14+i%9*18,96+i/9*18+(i>=27?4:0)) {
                @Override public boolean mayPickup(Player p) { return index!=origin && getItem()!=bag; }
                @Override public boolean mayPlace(ItemStack s) { return index!=origin && getItem()!=bag; }
            });
        }
    }
    public boolean stillValid(Player p) {
        return p.isAlive() && !bag.isEmpty() &&
                (origin<0?ItemPotionPouch.equipped(p):p.getInventory().getItem(origin))==bag;
    }
    @Override public void clicked(int i,int button,ClickType type,Player p) {
        if (!p.level().isClientSide && !stillValid(p) || type==ClickType.SWAP || type==ClickType.CLONE) return;
        super.clicked(i,button,type,p);
    }
    public ItemStack quickMoveStack(Player p,int i) {
        var slot=getSlot(i);
        var s=slot.getItem();
        if (!slot.mayPickup(p)) return ItemStack.EMPTY;
        var old=s.copy();
        if (i<count?!moveItemStackTo(s,count,slots.size(),true):!moveItemStackTo(s,0,count,false)) return ItemStack.EMPTY;
        if (s.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        return old;
    }
}
