package com.example.isekai_life.enchanting;

import com.example.isekai_life.item.*;
import com.example.isekai_life.network.RunicActionPacket;
import com.example.isekai_life.profession.RunesmithTalent;
import com.example.isekai_life.registry.ModItems;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.*;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.registries.*;
import static com.example.isekai_life.enchanting.WeaponAffixHelper.*;
import static com.example.isekai_life.enchanting.RunicResearch.*;

public final class RunicEnchantMenu extends AbstractContainerMenu {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(ForgeRegistries.MENU_TYPES, "isekai_life");
    public static final RegistryObject<MenuType<RunicEnchantMenu>> TYPE = MENUS.register("runic",
            () -> IForgeMenuType.create((id,inv,buf) -> new RunicEnchantMenu(id,inv,buf.readBlockPos())));
    public static final RegistryObject<MenuType<RunicResearchMenu>> RESEARCH = MENUS.register("research",
            () -> IForgeMenuType.create((id,inv,buf) -> new RunicResearchMenu(id,inv,buf.readBlockPos())));
    private final SimpleContainer input = new SimpleContainer(2);
    private final Player owner;
    private final BlockPos table;
    // 0..29 cells, 30..32 metaphors, 33 silhouette, 34 shelf count
    public final ContainerData hints = new SimpleContainerData(65);
    private BookshelfResonanceScanner shelves;
    private long nextScan;
    private ExcavationBoard previous;
    private static final String USED = "RunicExcavations";

    public RunicEnchantMenu(int id, Inventory inv, BlockPos pos) {
        super(TYPE.get(), id);
        owner = inv.player;
        table = pos;
        addSlot(new Slot(input,0,10,29) {
            public boolean mayPlace(ItemStack s) { return capacity(s) > 0; }
            public int getMaxStackSize() { return 1; }
        });
        addSlot(new Slot(input,1,10,70) {
            public boolean mayPlace(ItemStack s) { return s.is(ModItems.AETHER_CHISEL.get()); }
        });
        for (int y=0; y<4; y++) for (int x=0; x<9; x++)
            addSlot(new Slot(inv, (y==3 ? 0 : 9+y*9)+x, 67+x*18, 146+y*18+(y==3 ? 4 : 0)));
        addDataSlots(hints);
    }

    public ItemStack target() { return input.getItem(0); }

    public boolean stillValid(Player p) {
        return p == owner && p.isAlive() && p.level().getBlockState(table).is(Blocks.ENCHANTING_TABLE)
                && p.distanceToSqr(table.getX()+.5, table.getY()+.5, table.getZ()+.5) <= 64;
    }

    public void removed(Player p) {
        super.removed(p);
        if (!p.level().isClientSide) clearContainer(p,input);
    }

    public ItemStack quickMoveStack(Player p,int index) {
        var slot = getSlot(index);
        var s = slot.getItem();
        var copy = s.copy();
        if (index < 2 ? !moveItemStackTo(s,2,38,true) : !moveItemStackTo(s,0,2,false)) return ItemStack.EMPTY;
        if (s.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(p,s);
        return copy;
    }

    public static boolean full(ItemStack s) {
        return free(s).size() >= capacity(s) || (!parts(s).isEmpty() && s.hasTag() && s.getTag().getInt(USED) >= 2);
    }

    private ExcavationBoard create(ServerPlayer p) {
        var board = new ExcavationBoard(p.getRandom().nextLong(), !toolParts(target()).isEmpty(), 0);
        if (talent(p,RunesmithTalent.INSIGHT)) board = board.reveal(p.getRandom().nextInt(30));
        var saved=board.save();
        var external = AffixRegistry.externalPool(target());
        var ench = external.stream().filter(e -> e.affixId().startsWith("ench:")).toList();
        var tcon = external.stream().filter(e -> e.affixId().startsWith("tcon:")).toList();
        for (var deposit : board.deposits(p.serverLevel().getSeed())) {
            if (external.isEmpty() || p.getRandom().nextFloat() >= .45f) continue;
            var pool = ench.isEmpty() ? (tcon.isEmpty() ? external : tcon)
                    : tcon.isEmpty() || p.getRandom().nextFloat() < .60f ? ench : tcon;
            saved.put("ext_" + deposit.type().id, pool.get(p.getRandom().nextInt(pool.size())).save());
        }
        target().getOrCreateTag().put(BOARD,saved);
        return board;
    }

    private void scan(ServerPlayer p) {
        shelves = BookshelfResonanceScanner.scan(p.level(),table);
        nextScan = p.level().getGameTime()+10;
        previous = null;
    }

    @Override public void broadcastChanges() {
        if (owner instanceof ServerPlayer p) {
            ItemInscriptionTome.attune(target(),p);
            var tag = target().getTagElement(BOARD);
            var board = target().isEmpty() ? null : tag != null ? ExcavationBoard.load(tag) : full(target()) ? null : create(p);
            if (board != null && (shelves == null || p.level().getGameTime() >= nextScan)) scan(p);
            if (board == null || !board.equals(previous)) {
                for (int i=0; i<hints.getCount(); i++) hints.set(i,0);
                if (board != null) describe(p,board);
                previous = board;
            }
        }
        super.broadcastChanges();
    }

    private void describe(ServerPlayer p, ExcavationBoard board) {
        hints.set(34,shelves.count());
        for (int i=0;i<30;i++) hints.set(35+i,board.stage(i));
        for (int i=0; i<30; i++) if ((board.hits() & (1<<i)) != 0) hints.set(i,1);
        int group = 0;
        for (var d : board.deposits(p.serverLevel().getSeed())) {
            int id = d.type().ordinal()+1;
            if (shelves.count() > 0) hints.set(30+group,id);
            if (shelves.count() >= 6 && group == 0) hints.set(33,id);
            int resonance = shelves.levels().getOrDefault(d.type().id,0);
            for (int i=0; i<30; i++) if ((d.mask() & (1<<i)) != 0) {
                boolean hit = hints.get(i) == 1;
                int code = hit ? 2+group : 0;
                if (resonance > 0 || d.complete(board.hits()))
                    code = (hit ? 2 : 5)+group + id*10 + Math.max(resonance,d.level())*100;
                hints.set(i,code);
            }
            group++;
        }
    }

    private boolean pay(int n) {
        var fuel = input.getItem(1);
        if (!fuel.is(ModItems.AETHER_CHISEL.get()) || fuel.getCount()<n) return false;
        fuel.shrink(n);
        return true;
    }

    public void act(ServerPlayer p, RunicActionPacket a) {
        var s = target();
        if (s.isEmpty() || capacity(s)==0) return;
        switch (a.action()) {
            case HIT -> hit(p,s,a.index());
            case RESET -> {
                if (!full(s) && pay(4)) create(p);
            }
            case SOCKET, EXTRACT, REMOVE, GEM_SOCKET, GEM_REMOVE -> transfer(p,s,a);
        }
        broadcastChanges();
    }

    private void hit(ServerPlayer p, ItemStack s, int index) {
        var tag = s.getTagElement(BOARD);
        if (tag == null || full(s)) return;
        var board = ExcavationBoard.load(tag);
        var next = board.hit(index);
        if (next==board || !input.getItem(1).is(ModItems.AETHER_CHISEL.get())) return;
        if (next.stage(index)<3) {
            var saved=next.save();
            for(String k:tag.getAllKeys()) if(k.startsWith("ext_") || k.startsWith("tcon_")) saved.put(k,tag.get(k).copy());
            s.getOrCreateTag().put(BOARD,saved);
            p.serverLevel().playSound(null,table,net.minecraft.sounds.SoundEvents.STONE_HIT,
                    net.minecraft.sounds.SoundSource.BLOCKS,.6f,next.stage(index)==1?.9f:1.2f);
            return;
        }
        if (!pay(1)) return;
        var saved=next.save();
            for(String k:tag.getAllKeys()) if(k.startsWith("ext_") || k.startsWith("tcon_")) saved.put(k,tag.get(k).copy());
            s.getOrCreateTag().put(BOARD,saved);
        p.serverLevel().playSound(null,table,net.minecraft.sounds.SoundEvents.STONE_BREAK,
                net.minecraft.sounds.SoundSource.BLOCKS,.55f,1.35f);
        for (var d : board.deposits(p.serverLevel().getSeed())) {
            if (d.complete(board.hits()) || !d.complete(next.hits())) continue;
            scan(p);
            var list = free(s);
            int level = Math.max(d.level(),shelves.levels().getOrDefault(d.type().id,0));
            var rewardTag = tag.getCompound("ext_"+d.type().id);
            if (rewardTag.isEmpty()) rewardTag = tag.getCompound("tcon_"+d.type().id);
            var reward = read(rewardTag);
            if(reward==null) reward=d.type().at(level,0);
            list.add(reward);
            write(s,list);
            if (!parts(s).isEmpty()) s.getOrCreateTag().putInt(USED, s.getTag().getInt(USED)+1);
            if (s.getItem() instanceof ItemRuneGem) s.removeTagKey(BOARD);
            p.serverLevel().playSound(null,table,net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                    net.minecraft.sounds.SoundSource.BLOCKS,1f,1.2f);
            xp(p,30);
            p.displayClientMessage(reward.label(),true);
        }
    }

    private static boolean reconcile(ItemStack stack) {
        return AffixRegistry.reconcileAll(stack);
    }

    private void transfer(ServerPlayer p, ItemStack weapon, RunicActionPacket a) {
        var parts = parts(weapon);
        if (parts.isEmpty() || a.origin() < -1 || a.origin() >= 36) return;
        var external = a.origin() == -1 ? weapon : p.getInventory().getItem(a.origin());
        boolean tome = external.getItem() instanceof ItemInscriptionTome;
        boolean gem = external.getItem() instanceof ItemRuneGem;
        int i = a.index(), part = a.part();
        if (a.action() == RunicActionPacket.Action.EXTRACT) {
            var pool = free(weapon);
            var book = free(external);
            if ((!tome && !gem) || book.size() >= capacity(external) || i < 0 || i >= pool.size()) return;
            book.add(pool.remove(i));
            write(weapon,pool);
            write(external,book);
            return;
        }
        boolean hole = a.action()==RunicActionPacket.Action.GEM_SOCKET || a.action()==RunicActionPacket.Action.GEM_REMOVE;
        if (part < 0 || part >= (hole ? gemSlots(weapon) : parts.size())) return;
        String storage = hole ? GEMS : SLOTS;
        String key = Integer.toString(part);
        if (a.action()==RunicActionPacket.Action.REMOVE || a.action()==RunicActionPacket.Action.GEM_REMOVE) {
            var old = hole ? gem(weapon,part) : socket(weapon,part);
            if (!old.getBoolean("gem") || read(old)==null) return;
            if (!talent(p,RunesmithTalent.REMOVE)) { message(p,"需要「无损剥离钳」天赋才可取回宝石"); return; }
            var restored = ItemStack.of(old.getCompound("stone"));
            if (!restored.is(ModItems.RUNE_GEM.get())) {
                restored = new ItemStack(ModItems.RUNE_GEM.get());
                write(restored,List.of(read(old)));
            }
            var candidate=weapon.copy();
            candidate.getTagElement(storage).remove(key);
            if (!reconcile(candidate)) return;
            weapon.setTag(candidate.getTag());
            p.getInventory().placeItemBackInInventory(restored);
            return;
        }
        if (gem!=hole || (external!=weapon && !tome && !gem)) return;
        boolean replaceGem = hole && read(gem(weapon,part))!=null;
        if (!hole && socket(weapon,part).getBoolean("gem")) { message(p,"此处有旧版宝石，请先剥离"); return; }
        var pool = free(external);
        if (i<0 || i>=pool.size()) return;
        var entry = pool.get(i);
        if ((!hole && !entry.parts().contains(parts.get(part))) ||
                !AffixRegistry.canApplyTo(weapon, entry)) {
            message(p,"铭文与部位不匹配"); return;
        }
        var stored = entry.save();
        var candidate=weapon.copy();
        candidate.getOrCreateTagElement(storage).put(key,stored.copy());
        if (!reconcile(candidate)) { message(p,"该铭文不兼容、已达上限或不满足条件"); return; }
        if (gem) {
            stored.putBoolean("gem",true);
            stored.put("stone",external.serializeNBT());
            external.shrink(1);
        } else if (tome && talent(p,RunesmithTalent.COPY)) {
            if (!pay(1)) { message(p,"母本留存需要 1 个刻凿"); return; }
        } else {
            pool.remove(i);
            write(external,pool);
        }
        // Keep any free-list consumption on the original stack, while committing validated ToolStack data.
        var remaining=free(weapon);
        weapon.setTag(candidate.getTag());
        write(weapon,remaining);
        weapon.getOrCreateTagElement(storage).put(key,stored);
        if (replaceGem) message(p,"已覆盖旧宝石（无损剥离需对应天赋）");
        if (gem && !stored.getCompound("stone").getCompound("tag").getBoolean("RunicTrained")) {
            stored.getCompound("stone").getCompound("tag").putBoolean("RunicTrained",true);
            xp(p,20);
        }
    }
}
