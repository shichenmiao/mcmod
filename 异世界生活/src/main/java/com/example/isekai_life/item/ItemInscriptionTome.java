package com.example.isekai_life.item;

import com.example.isekai_life.registry.ModItems;
import com.example.isekai_life.profession.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

public final class ItemInscriptionTome extends Item {
    private final int capacity;
    public final boolean legacy;

    public ItemInscriptionTome(int capacity, boolean legacy) {
        super(new Properties().stacksTo(1));
        this.capacity = capacity;
        this.legacy = legacy;
    }

    public static int capacityOf(ItemStack s) {
        if (!(s.getItem() instanceof ItemInscriptionTome t)) return 0;
        int saved = s.hasTag() ? s.getTag().getInt("RunicCapacity") : 0;
        return Math.min(12, Math.max(t.capacity, saved));
    }

    public static boolean upgradeCapacity(ItemStack s,int target) {
        if (capacityOf(s)==0 || target<=capacityOf(s) || target>12) return false;
        s.getOrCreateTag().putInt("RunicCapacity",target);
        return true;
    }

    public static void attune(ItemStack s, Player p) {
        if (s.getItem() instanceof ItemInscriptionTome t && !t.legacy && ProfessionData.has(p,Profession.RUNESMITH)) {
            int level = ProfessionData.level(p);
            if (level>=4) upgradeCapacity(s,level>=7?12:8);
        }
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level,Player p,InteractionHand hand) {
        var old = p.getItemInHand(hand);
        if (!legacy) return super.use(level,p,hand);
        var book = new ItemStack(ModItems.INSCRIPTION_TOME.get());
        if (old.hasTag()) book.setTag(old.getTag().copy());
        book.getOrCreateTag().putInt("RunicCapacity",Math.max(6,capacityOf(old)));
        return InteractionResultHolder.sidedSuccess(book,level.isClientSide);
    }
}
