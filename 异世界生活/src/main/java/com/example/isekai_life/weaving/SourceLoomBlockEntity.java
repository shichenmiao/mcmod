package com.example.isekai_life.weaving;

import com.example.isekai_life.profession.*;
import com.example.isekai_life.registry.ModBlockEntities;
import com.example.isekai_life.weaver.WeaverStamp;
import com.example.isekai_life.item.ItemPotionPouch;
import static com.example.isekai_life.registry.ModItems.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid="isekai_life")
public class SourceLoomBlockEntity extends BlockEntity {
    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void stampTip(net.minecraftforge.event.entity.player.ItemTooltipEvent event) {
        var s=event.getItemStack();
        if (s.getTagElement(WeaverStamp.TAG)!=null
                && !(s.getItem() instanceof com.example.isekai_life.weaver.ItemWeaverCurio)
                && !(s.getItem() instanceof com.example.isekai_life.backpack.ItemBackpack))
            WeaverStamp.appendTooltip(s,event.getToolTip());
    }
    public final SimpleContainer items=new SimpleContainer(3);
    private ItemStack pending=ItemStack.EMPTY;
    public int progress,buffer;
    public boolean thrift,starved;

    public SourceLoomBlockEntity(BlockPos pos,BlockState state) {
        super(ModBlockEntities.LOOM.get(),pos,state);
        items.addListener(c->setChanged());
    }

    public static ItemStack result(ItemStack input) {
        if (input.is(Items.STRING)) return new ItemStack(MAGE_THREAD.get());
        if (input.is(MAGE_THREAD.get())) return new ItemStack(ASTRAL_SILK.get());
        if (input.is(ASTRAL_SILK.get())) return new ItemStack(SHADOW_WEAVE.get());
        if (input.is(SHADOW_WEAVE.get())) return new ItemStack(SHADOW_CLOAK.get());
        if (input.is(POTION_POUCH.get()) && ItemPotionPouch.size(input)<18) {
            var copy=input.copyWithCount(1);
            copy.getOrCreateTag().putInt("PouchTier",ItemPotionPouch.size(input)/6+1);
            return copy;
        }
        if (input.getItem() instanceof com.example.isekai_life.backpack.ItemBackpack bp && bp.kind().loomNext()!=null) {
            return com.example.isekai_life.backpack.BackpackData.upgrade(input,backpackItem(bp.kind().loomNext()));
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack alternate(ItemStack input) {
        if (input.is(ASTRAL_SILK.get())) return new ItemStack(ASTRAL_CLOAK.get());
        if (input.is(SHADOW_WEAVE.get())) return new ItemStack(HEAVY_BATTLE_CLOAK.get());
        return ItemStack.EMPTY;
    }

    public boolean start(Player p) { return start(p,false); }
    public boolean start(Player p,boolean cloak) {
        if (!pending.isEmpty() || !items.getItem(2).isEmpty()) return false;
        var in=items.getItem(0);
        var out=cloak?alternate(in):result(in);
        if (out.isEmpty()) return false;
        if (!in.is(Items.STRING) && !ProfessionData.has(p,Profession.WEAVER)) {
            p.displayClientMessage(net.minecraft.network.chat.Component.literal("需要编织工才能制作高阶织物或升级药袋与行囊"),false);
            return false;
        }
        int tier=Math.min(5,1+ProfessionData.level(p)/10);
        WeaverStamp.write(out,WeaverStamp.of(p,ProfessionData.level(p),tier));
        out.getTagElement(WeaverStamp.TAG).putInt("source_buffer",tier*50);
        thrift=ProfessionTalentData.has(p,WeaverTalent.A2_SOURCE_THRIFT);
        pending=out;
        setChanged();
        return true;
    }
    public boolean active() { return !pending.isEmpty(); }
    public void advance() {
        if (!active() || level.getGameTime()%10!=0) return;
        if (items.getItem(0).isEmpty()) {
            pending=ItemStack.EMPTY;
            progress=0;
            setChanged();
            return;
        }
        int next=Math.min(100,progress+(thrift?14:10));
        int cost=thrift?(next*7/10-progress*7/10):next-progress;
        if (ProfessionModGate.hasArsNouveau()) {
            starved=!com.example.isekai_life.compat.LoomSource.draw(level,worldPosition,cost);
        } else {
            if (buffer<cost && items.getItem(1).is(Items.LAPIS_LAZULI)) {
                items.removeItem(1,1);
                buffer+=50;
            }
            starved=buffer<cost;
            if (!starved) buffer-=cost;
        }
        if (starved) return;
        progress=next;
        if (progress==100) {
            ItemStack consumed=items.removeItem(0,1);
            if (consumed.isEmpty()) {
                pending=ItemStack.EMPTY;
                progress=0;
                setChanged();
                return;
            }
            items.setItem(2,pending);
            var stamp=WeaverStamp.read(pending).orElseThrow();
            var maker=level.getPlayerByUUID(stamp.weaverId());
            if (maker!=null && ProfessionData.has(maker,Profession.WEAVER))
                ProfessionData.addXp(maker,WeaverRules.xpForWeave(stamp.tier()));
            pending=ItemStack.EMPTY;
            progress=0;
        }
        setChanged();
    }
    protected void saveAdditional(CompoundTag t) {
        super.saveAdditional(t);
        for (int i=0;i<3;i++) t.put("Slot"+i,items.getItem(i).save(new CompoundTag()));
        t.put("Pending",pending.save(new CompoundTag()));
        t.putBoolean("Thrift",thrift);
        t.putInt("Buffer",buffer);
        t.putInt("Progress",progress);
    }
    public void load(CompoundTag t) {
        super.load(t);
        for (int i=0;i<3;i++) items.setItem(i,ItemStack.of(t.getCompound("Slot"+i)));
        pending=ItemStack.of(t.getCompound("Pending"));
        thrift=t.getBoolean("Thrift");
        buffer=t.getInt("Buffer");
        progress=t.getInt("Progress");
    }
}
