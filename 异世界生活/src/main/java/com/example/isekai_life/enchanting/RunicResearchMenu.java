package com.example.isekai_life.enchanting;

import com.example.isekai_life.item.ItemInscriptionTome;
import com.example.isekai_life.network.RunicResearchPacket.Action;
import com.example.isekai_life.profession.RunesmithTalent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.sounds.*;
import static com.example.isekai_life.enchanting.WeaponAffixHelper.*;
import static com.example.isekai_life.enchanting.RunicResearch.*;

public final class RunicResearchMenu extends AbstractContainerMenu {
    private final SimpleContainer input=new SimpleContainer(3);
    private final Player owner;
    private final BlockPos pos;
    private ItemStack last=ItemStack.EMPTY;
    public final DataSlot selected=DataSlot.standalone();
    public final DataSlot study=DataSlot.standalone();

    public static boolean modern(ItemStack s) {
        return s.getItem() instanceof ItemInscriptionTome t && !t.legacy;
    }

    public RunicResearchMenu(int id,Inventory inv,BlockPos pos) {
        super(RunicEnchantMenu.RESEARCH.get(),id);
        owner=inv.player;
        this.pos=pos;
        for (int i=0;i<3;i++) {
            int k=i;
            addSlot(new Slot(input,i,10,23+40*i) {
                public boolean mayPlace(ItemStack s) {
                    return switch(k) {
                        case 0 -> modern(s);
                        case 1 -> s.is(Items.ENCHANTED_BOOK) || s.getItem() instanceof ItemInscriptionTome;
                        default -> s.is(Items.GOLD_INGOT) || s.is(Items.DIAMOND);
                    };
                }
            });
        }
        for (int y=0;y<4;y++) for (int x=0;x<9;x++)
            addSlot(new Slot(inv,(y==3?0:9+y*9)+x,69+x*18,151+y*18+(y==3?4:0)));
        addDataSlot(selected);
        addDataSlot(study);
    }

    public ItemStack book() { return input.getItem(0); }

    @Override public void broadcastChanges() {
        if (owner instanceof ServerPlayer p) {
            if (last!=book()) { selected.set(0); last=book(); }
            ItemInscriptionTome.attune(book(),p);
            study.set(talent(p,RunesmithTalent.STUDY)?1:0);
        }
        super.broadcastChanges();
    }

    public boolean stillValid(Player p) {
        return owner==p && p.isAlive() && p.level().getBlockState(pos).is(Blocks.LECTERN)
                && p.distanceToSqr(pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)<=64;
    }

    public void removed(Player p) {
        super.removed(p);
        if (!p.level().isClientSide) clearContainer(p,input);
    }

    public ItemStack quickMoveStack(Player p,int i) {
        var slot=getSlot(i);
        var s=slot.getItem();
        var old=s.copy();
        if (i<3 ? !moveItemStackTo(s,3,39,true) : !moveItemStackTo(s,0,3,false)) return ItemStack.EMPTY;
        if (s.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(p,s);
        return old;
    }

    public void act(ServerPlayer p,Action action,int index) {
        if (!stillValid(p) || !modern(book())) return;
        var entries=free(book());
        if (action==Action.EXPAND_TOME) {
            int cap=capacity(book()), count=cap<8?2:1;
            var mat=input.getItem(2);
            if (cap>=12 || !mat.is(cap<8?Items.GOLD_INGOT:Items.DIAMOND) || mat.getCount()<count) {
                message(p,"请检查扩容材料及容量上限"); return;
            }
            if (ItemInscriptionTome.upgradeCapacity(book(),cap<8?8:12)) mat.shrink(count);
            broadcastChanges();
            return;
        }
        if (index<0 || index>=entries.size()) return;
        if (action==Action.SELECT_ENTRY) { selected.set(index); broadcastChanges(); return; }
        if (selected.get()!=index) return;
        var a=entries.get(index);
        int max = AffixRegistry.maxLevel(a.affixId());
        if (max <= 0 || a.level() >= max) return;
        var mat=input.getItem(1);
        int base;
        switch(action) {
            case RESEARCH_XP -> {
                if (p.experienceLevel<1) { message(p,"需要 1 级经验"); return; }
                p.giveExperienceLevels(-1);
                base=20;
            }
            case RESEARCH_BOOK -> {
                if (!mat.is(Items.ENCHANTED_BOOK)) return;
                mat.shrink(1);
                base=50;
            }
            case RESEARCH_DONOR -> {
                if (!(mat.getItem() instanceof ItemInscriptionTome)) { message(p,"请放入附魔书或第二本手札"); return; }
                var list=free(mat);
                if (!list.remove(list.stream().filter(d->d.affixId().equals(a.affixId()) && d.level()<=a.level())
                        .findFirst().orElse(null))) { message(p,"需要同名且不高于当前等级的词条"); return; }
                write(mat,list);
                base=80;
            }
            default -> { return; }
        }
        double total=a.researchProgress()+progress(base,entries.size(),talent(p,RunesmithTalent.STUDY));
        int up=total>=100-1e-8?1:0;
        var upgraded = AffixRegistry.at(a.affixId(), a.level() + up, Math.max(0, total - 100 * up));
        if (upgraded == null) return;
        entries.set(index, upgraded);
        write(book(),entries);
        xp(p,12);
        p.level().playSound(null,pos,up==1?SoundEvents.PLAYER_LEVELUP:SoundEvents.ENCHANTMENT_TABLE_USE,
                SoundSource.BLOCKS,.7f,1);
        broadcastChanges();
    }
}
