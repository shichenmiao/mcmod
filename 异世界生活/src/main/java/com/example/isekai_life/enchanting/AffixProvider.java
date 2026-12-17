package com.example.isekai_life.enchanting;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

public interface AffixProvider {
    /** Nonempty namespace prefix ending in ':'. */
    String prefix();

    /** Returns null when unrecognized or the required environment is unavailable. */
    AffixInstance read(CompoundTag tag);

    /** Clamps level to [1, maxLevel], progress to [0, 99.9999], and max-level progress to zero. */
    AffixInstance at(String affixId, int level, double researchProgress);

    /** Returns zero for unknown IDs. */
    int maxLevel(String affixId);

    Component label(AffixInstance instance);
    Component description(AffixInstance instance);

    default boolean canApplyTo(ItemStack stack, AffixInstance instance) { return true; }
    default List<AffixInstance> pool(ItemStack stack) { return List.of(); }

    /** On incompatibility, limit overflow, or validation failure, leave stack unchanged and return false. */
    default boolean reconcile(ItemStack stack) { return true; }

    default boolean isExternalPool() { return true; }
}
