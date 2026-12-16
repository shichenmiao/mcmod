package com.example.isekai_life.client.renderer;

import com.example.isekai_life.entity.MirageDecoyEntity;
import com.mojang.blaze3d.vertex.*;

import net.minecraft.client.model.*;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;


public class MirageDecoyRenderer extends MobRenderer<MirageDecoyEntity,PlayerModel<MirageDecoyEntity>> {
    public MirageDecoyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx,new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER),false),.3f);
    }
    public ResourceLocation getTextureLocation(MirageDecoyEntity e) {
        return e.owner()!=null && e.level().getPlayerByUUID(e.owner()) instanceof AbstractClientPlayer p
                ?p.getSkinTextureLocation():net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin();
    }
    @Override protected RenderType getRenderType(MirageDecoyEntity e,boolean visible,boolean translucent,boolean outline) {
        return RenderType.entityTranslucent(getTextureLocation(e));
    }
    @Override protected boolean isBodyVisible(MirageDecoyEntity e) { return false; }
}
