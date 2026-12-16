package com.example.isekai_life.inventory;

import com.example.isekai_life.weaving.SourceLoomBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;

public class SourceLoomMenu extends AbstractContainerMenu {
    private final SourceLoomBlockEntity loom;
    public final ContainerData data;
    public SourceLoomMenu(int id,Inventory inv,BlockPos pos) {
        super(WorkMenus.LOOM.get(),id);
        loom=inv.player!=null && inv.player.level().getBlockEntity(pos) instanceof SourceLoomBlockEntity be?be:null;
        boolean client=inv.player==null || inv.player.level().isClientSide;
        SimpleContainer box=client?new SimpleContainer(3):loom.items;
        data=client?new SimpleContainerData(3):new ContainerData(){
            public int getCount(){return 3;}
            public int get(int i){return i==0?loom.progress:i==1?(loom.active()?loom.starved?2:1:0):loom.buffer;}
            public void set(int i,int value){}
        };
        addDataSlots(data);
        addSlot(new Slot(box,0,18,35){
            public boolean mayPlace(ItemStack s){return data.get(1)==0 && !SourceLoomBlockEntity.result(s).isEmpty();}
            public boolean mayPickup(Player p){return data.get(1)==0;}
        });
        addSlot(new Slot(box,1,49,35){
            public boolean mayPlace(ItemStack s){return s.is(Items.LAPIS_LAZULI);}
        });
        addSlot(new Slot(box,2,153,35){ public boolean mayPlace(ItemStack s){return false;} });
        for (int i=0;i<36;i++) addSlot(new Slot(inv,(i+9)%36,14+i%9*18,96+i/9*18+(i>=27?4:0)));
    }
    public boolean stillValid(Player p) {return loom!=null && Container.stillValidBlockEntity(loom,p);}
    public boolean clickMenuButton(Player p,int id) {return (id==0 || id==1) && stillValid(p) && loom.start(p,id==1);}
    public ItemStack quickMoveStack(Player p,int i) {
        Slot slot=getSlot(i);
        if (!slot.mayPickup(p)) return ItemStack.EMPTY;
        ItemStack s=slot.getItem(),old=s.copy();
        if (i<3?!moveItemStackTo(s,3,39,true):!moveItemStackTo(s,0,2,false)) return ItemStack.EMPTY;
        if (s.isEmpty()) slot.set(ItemStack.EMPTY); else slot.setChanged();
        return old;
    }
}
