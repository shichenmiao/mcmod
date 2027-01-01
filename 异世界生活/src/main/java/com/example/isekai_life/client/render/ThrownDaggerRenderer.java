package com.example.isekai_life.client.render;

import com.example.isekai_life.entity.ThrownDagger;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;

/** Visuals are drawn once per cast by CalamityDaggerFxManager. */
public class ThrownDaggerRenderer extends EntityRenderer<ThrownDagger> {
    public ThrownDaggerRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public void render(ThrownDagger entity, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffers, int light) {}

    @Override
    public ResourceLocation getTextureLocation(ThrownDagger entity) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
