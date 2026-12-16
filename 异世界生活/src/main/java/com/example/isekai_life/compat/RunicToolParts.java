package com.example.isekai_life.compat;

import com.example.isekai_life.enchanting.PartType;
import java.util.List;
import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.tools.definition.module.material.ToolPartsHook;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;

public final class RunicToolParts {
    public static List<PartType> read(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof IModifiable)) return List.of();
        try {
            var tool = ToolStack.from(stack);
            var parts = ToolPartsHook.parts(tool.getDefinition());
            if (parts.size() != tool.getMaterials().size()) return List.of();
            // The standard TConstruct sword uses a second handle material for its guard.
            if (parts.size()==3 && stack.getDescriptionId().equals("item.tconstruct.sword"))
                return List.of(PartType.BLADE, PartType.GRIP, PartType.GUARD);
            return parts.stream().map(part -> {
                String key = part.asItem().getDescriptionId();
                if (key.contains("handle") || key.contains("rod") || key.contains("grip")) return PartType.GRIP;
                if (key.contains("binding") || key.contains("guard") || key.contains("plate")) return PartType.GUARD;
                return PartType.BLADE;
            }).toList();
        } catch (RuntimeException e) {
            return List.of();
        }
    }
}
