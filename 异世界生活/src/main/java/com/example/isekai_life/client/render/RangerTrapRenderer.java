package com.example.isekai_life.client.render;

import com.example.isekai_life.entity.RangerTrapEntity;
import com.example.isekai_life.registry.ModEntities;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RangerTrapRenderer extends EntityRenderer<RangerTrapEntity> {
    public RangerTrapRenderer(EntityRendererProvider.Context ctx) { super(ctx); }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.RANGER_TRAP.get(),RangerTrapRenderer::new);
    }
    public ResourceLocation getTextureLocation(RangerTrapEntity entity) { return new ResourceLocation("minecraft","textures/block/iron_block.png"); }
    public void render(RangerTrapEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light) {
        int color=entity.trapType().color();
        float r=(color>>16&255)/255f,g=(color>>8&255)/255f,b=(color&255)/255f;
        var solid=buffers.getBuffer(RenderType.debugQuads());
        box(pose,solid,-.38f,.025f,-.38f,.38f,.10f,.38f,.28f,.32f,.36f);
        box(pose,solid,-.25f,.10f,-.25f,.25f,.13f,.25f,r,g,b);
        for(int i=0;i<5;i++) {
            float x=-.32f+i*.14f;
            box(pose,solid,x,.10f,-.36f,x+.07f,.27f,-.27f,.75f,.8f,.85f);
            box(pose,solid,x,.10f,.27f,x+.07f,.27f,.36f,.75f,.8f,.85f);
        }
        if(entity.friendly(Minecraft.getInstance().player)) {
            for(int i=0;i<64;i++) {
                double a=i*Math.PI/32,c=(i+1)*Math.PI/32;
                quad(pose,solid,new float[][]{{(float)Math.cos(a)*1.58f,.035f,(float)Math.sin(a)*1.58f},{(float)Math.cos(c)*1.58f,.035f,(float)Math.sin(c)*1.58f},{(float)Math.cos(c)*1.62f,.035f,(float)Math.sin(c)*1.62f},{(float)Math.cos(a)*1.62f,.035f,(float)Math.sin(a)*1.62f}},r,g,b,.35f);
            }
            float y=.65f+(float)Math.sin((entity.tickCount+partial)*.08)*.05f;
            box(pose,solid,-.045f,y,-.045f,.045f,y+.09f,.045f,r,g,b);
        }
        super.render(entity,yaw,partial,pose,buffers,light);
    }
    private static void box(PoseStack p,VertexConsumer v,float x,float y,float z,float X,float Y,float Z,float r,float g,float b) {
        float[][] points={{x,y,z},{X,y,z},{X,y,Z},{x,y,Z},{x,Y,z},{X,Y,z},{X,Y,Z},{x,Y,Z}};
        int[][] faces={{0,1,2,3},{4,7,6,5},{0,4,5,1},{1,5,6,2},{2,6,7,3},{3,7,4,0}};
        for(var f:faces) quad(p,v,new float[][]{points[f[0]],points[f[1]],points[f[2]],points[f[3]]},r,g,b,1);
    }
    private static void quad(PoseStack p,VertexConsumer v,float[][] pts,float r,float g,float b,float alpha) {
        for(int i:new int[]{0,1,2,3,3,2,1,0}) v.vertex(p.last().pose(),pts[i][0],pts[i][1],pts[i][2]).color(r,g,b,alpha).endVertex();
    }
}
