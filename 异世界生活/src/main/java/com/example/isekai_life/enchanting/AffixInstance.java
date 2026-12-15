package com.example.isekai_life.enchanting;

import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

public record AffixInstance(String affixId, int level, Set<PartType> parts,
                            TetrominoShape shape, String metaphorKey, double researchProgress) {
    public Component label() {
        return Component.translatable("isekai.affix." + affixId).append(" " + level);
    }
    public Component description() {
        var type = AffixCatalog.find(affixId);
        return Component.translatable(type.descKey(), type.effectValue(level));
    }

    public Component details() {
        var line = description().copy().append(" · ");
        boolean first = true;
        for (var part : PartType.values()) if (parts.contains(part)) {
            if (!first) line.append("/");
            line.append(Component.translatable("isekai.part." + part));
            first = false;
        }
        return line;
    }

    public CompoundTag save() {
        var tag = new CompoundTag();
        tag.putString("id", affixId);
        tag.putInt("level", level);
        tag.putDouble("researchProgress", researchProgress);
        return tag;
    }
}
