package com.example.isekai_life.enchanting;

import com.example.isekai_life.compat.RunicToolParts;
import com.example.isekai_life.item.*;
import java.util.*;
import net.minecraft.nbt.*;
import net.minecraft.world.item.*;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.fml.ModList;

public final class WeaponAffixHelper {
    public static final String FREE = "UnlockedAffixes", SLOTS = "RunicSockets", BOARD = "RunicBoard";
    private static final List<PartType> STANDARD = List.of(PartType.BLADE, PartType.GUARD, PartType.GRIP);

    public static List<PartType> toolParts(ItemStack stack) {
        return ModList.get().isLoaded("tconstruct") ? RunicToolParts.read(stack) : List.of();
    }

    public static List<PartType> parts(ItemStack stack) {
        if (stack.isEmpty() || stack.getCount() != 1 || stack.getMaxStackSize() != 1) return List.of();
        var parts = toolParts(stack);
        if (!parts.isEmpty()) return parts;
        if (stack.getItem() instanceof AxeItem) return List.of(PartType.BLADE, PartType.GRIP);
        return stack.getItem() instanceof SwordItem || stack.getItem() instanceof TridentItem
                || stack.canPerformAction(ToolActions.SWORD_SWEEP)
                || stack.getDescriptionId().endsWith("_tachi") ? STANDARD : List.of();
    }

    public static int capacity(ItemStack s) {
        if (s.getItem() instanceof ItemInscriptionTome t) return ItemInscriptionTome.capacityOf(s);
        if (s.getItem() instanceof ItemRuneGem) return 1;
        return parts(s).isEmpty() ? 0 : 3;
    }

    public static AffixInstance read(CompoundTag tag) {
        if (tag.getString("id").startsWith("tcon:")) return ModList.get().isLoaded("tconstruct") ? com.example.isekai_life.compat.RunicTinkerModifiers.read(tag) : null;
        var type = AffixCatalog.find(tag.getString("id"));
        return type == null ? null : type.at(tag.getInt("level"), tag.getDouble("researchProgress"));
    }

    public static List<AffixInstance> free(ItemStack s) {
        var entries = new ArrayList<AffixInstance>();
        if (s.hasTag() && s.getTag().contains(FREE)) {
            int cap = capacity(s);
            var list = s.getTag().getList(FREE, Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && entries.size() < cap; i++) {
                var entry = read(list.getCompound(i));
                if (entry != null) entries.add(entry);
            }
        }
        return entries;
    }

    public static void write(ItemStack s, List<AffixInstance> entries) {
        var list = new ListTag();
        for (var entry : entries) list.add(entry.save());
        if (list.isEmpty()) s.removeTagKey(FREE);
        else s.getOrCreateTag().put(FREE, list);
    }

    public static CompoundTag socket(ItemStack s, int index) {
        var slots = s.getTagElement(SLOTS);
        return slots == null ? new CompoundTag() : slots.getCompound(Integer.toString(index));
    }

    public static final String GEMS = "RunicGems";

    public static int gemSlots(ItemStack s) {
        if (parts(s).isEmpty()) return 0;
        int n = toolParts(s).size();
        return n>0 ? Math.min(3,Math.max(1,n-1)) : s.getItem() instanceof AxeItem ? 1 : 2;
    }

    public static CompoundTag gem(ItemStack s,int i) {
        var holes = s.getTagElement(GEMS);
        return holes==null ? new CompoundTag() : holes.getCompound(Integer.toString(i));
    }

    public static int level(ItemStack s, AffixCatalog type) {
        if (s.getTagElement(SLOTS)==null && s.getTagElement(GEMS)==null) return 0;
        if (type==AffixCatalog.TEMPER && toolParts(s).isEmpty()) return 0;
        var parts = parts(s);
        int level = 0;
        for (int i = 0; i < parts.size(); i++) {
            var entry = read(socket(s,i));
            if (entry != null && type.id.equals(entry.affixId()) && type.parts.contains(parts.get(i)))
                level = Math.max(level, entry.level());
        }
        int holes=s.getTagElement(GEMS)==null?0:gemSlots(s);
        for (int i=0;i<holes;i++) {
            var entry=read(gem(s,i));
            if (entry!=null && type.id.equals(entry.affixId())) level=Math.max(level,entry.level());
        }
        return level;
    }
}
