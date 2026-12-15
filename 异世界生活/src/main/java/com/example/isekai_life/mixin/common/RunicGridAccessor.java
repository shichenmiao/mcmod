package com.example.isekai_life.mixin.common;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TransientCraftingContainer.class)
public interface RunicGridAccessor {
    @Accessor("menu") AbstractContainerMenu isekaiLife$getMenu();
}
