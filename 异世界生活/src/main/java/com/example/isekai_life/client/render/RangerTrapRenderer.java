package com.example.isekai_life.client.render;

import com.example.isekai_life.entity.RangerTrapEntity;
import com.example.isekai_life.registry.ModEntities;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Textured geometry with the complete NEW_ENTITY vertex format. */
@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public final class RangerTrapRenderer extends EntityRenderer<RangerTrapEntity> {
    private static final ResourceLocation TEXTURE=ResourceLocation.fromNamespaceAndPath("isekai_life","textures/entity/ranger_trap.png");
    public RangerTrapRenderer(EntityRendererProvider.Context ctx) { super(ctx); }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.RANGER_TRAP.get(),RangerTrapRenderer::new);
    }
    @Override public ResourceLocation getTextureLocation(RangerTrapEntity entity) { return TEXTURE; }
    @Override public boolean shouldRender(RangerTrapEntity entity,net.minecraft.client.renderer.culling.Frustum frustum,double x,double y,double z) {
        return entity.shouldRender(x,y,z) && frustum.isVisible(entity.getBoundingBox().inflate(1.7));
    }
    @Override public void render(RangerTrapEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light) {
        int color=entity.trapType().color();
        float r=.25f+.75f*(color>>16&255)/255f,g=.25f+.75f*(color>>8&255)/255f,b=.25f+.75f*(color&255)/255f;
        VertexConsumer steel=buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        box(pose,steel,-.40f,.035f,-.36f,.40f,.10f,.36f,1,1,1,light,0);
        box(pose,steel,-.25f,.10f,-.23f,.25f,.145f,.23f,r,g,b,light,0);
        for(int side:new int[]{-1,1}) {
            float z=side*.29f;
            box(pose,steel,-.37f,.10f,z-.045f,.37f,.18f,z+.045f,.85f,.90f,1,light,0);
            for(int i=0;i<7;i++) tooth(pose,steel,-.32f+i*.105f,z,side,light);
            box(pose,steel,side*.35f-.045f,.09f,-.12f,side*.35f+.045f,.21f,.12f,.8f,.85f,.9f,light,0);
            for(int i=0;i<5;i++)box(pose,steel,side*.35f-.06f,.13f,-.10f+i*.04f,side*.35f+.06f,.16f,-.08f+i*.04f,1,1,1,light,0);
        }
        VertexConsumer glow=buffers.getBuffer(RenderType.entityTranslucent(TEXTURE));
        box(pose,glow,-.16f,.15f,-.16f,.16f,.19f,.16f,r,g,b,LightTexture.FULL_BRIGHT,1);
        ring(pose,glow,.23f,.255f,.195f,r,g,b,.9f);
        if(entity.friendly(Minecraft.getInstance().player)) {
            float radius=(float)com.example.isekai_life.skill.RangerTrapHandler.TRAP_TRIGGER_RADIUS;
            ring(pose,glow,radius-.04f,radius+.04f,.055f,r,g,b,.62f);
            pose.pushPose();
            pose.translate(0,.91+Math.sin((entity.tickCount+partial)*.045)*.025,0);
            pose.mulPose(Axis.YP.rotationDegrees((entity.tickCount+partial)*1.3f));
            float[][] equator={{-.12f,0,0},{0,0,.12f},{.12f,0,0},{0,0,-.12f}};
            for(int i=0;i<4;i++) {
                face(pose,glow,new float[][]{{0,.15f,0},equator[i],equator[(i+1)%4],{0,.15f,0}},r,g,b,.92f,LightTexture.FULL_BRIGHT,1);
                face(pose,glow,new float[][]{{0,-.13f,0},equator[(i+1)%4],equator[i],{0,-.13f,0}},r,g,b,.92f,LightTexture.FULL_BRIGHT,1);
            }
            pose.popPose();
        }
        super.render(entity,yaw,partial,pose,buffers,light);
    }
    private static void tooth(PoseStack p,VertexConsumer v,float x,float z,int side,int light) {
        float[][] a={{x-.035f,.17f,z-.035f},{x+.035f,.17f,z-.035f},{x,.32f,z-side*.07f},
                     {x-.035f,.17f,z+.035f},{x+.035f,.17f,z+.035f}};
        for(int[] f:new int[][]{{0,1,2,2},{4,3,2,2},{3,0,2,2},{1,4,2,2},{0,3,4,1}})
            face(p,v,new float[][]{a[f[0]],a[f[1]],a[f[2]],a[f[3]]},.95f,.98f,1,1,light,0);
    }
    private static void ring(PoseStack p,VertexConsumer v,float inner,float outer,float y,float r,float g,float b,float alpha) {
        for(int i=0;i<64;i++) {
            double a=i*Math.PI/32,c=(i+1)*Math.PI/32;
            face(p,v,new float[][]{{(float)Math.cos(a)*inner,y,(float)Math.sin(a)*inner},{(float)Math.cos(c)*inner,y,(float)Math.sin(c)*inner},
                {(float)Math.cos(c)*outer,y,(float)Math.sin(c)*outer},{(float)Math.cos(a)*outer,y,(float)Math.sin(a)*outer}},r,g,b,alpha,LightTexture.FULL_BRIGHT,1);
        }
    }
    private static void box(PoseStack p,VertexConsumer v,float x,float y,float z,float X,float Y,float Z,float r,float g,float b,int light,int tile) {
        float[][] a={{x,y,z},{X,y,z},{X,y,Z},{x,y,Z},{x,Y,z},{X,Y,z},{X,Y,Z},{x,Y,Z}};
        for(int[] f:new int[][]{{0,1,2,3},{4,7,6,5},{0,4,5,1},{1,5,6,2},{2,6,7,3},{3,7,4,0}})
            face(p,v,new float[][]{a[f[0]],a[f[1]],a[f[2]],a[f[3]]},r,g,b,1,light,tile);
    }
    private static void face(PoseStack p,VertexConsumer v,float[][] a,float r,float g,float b,float alpha,int light,int tile) {
        var u=new org.joml.Vector3f(a[1][0]-a[0][0],a[1][1]-a[0][1],a[1][2]-a[0][2]);
        var w=new org.joml.Vector3f(a[2][0]-a[0][0],a[2][1]-a[0][1],a[2][2]-a[0][2]);
        var n=u.cross(w).normalize();
        float[][] uv={{.02f,.02f},{.48f,.02f},{.48f,.98f},{.02f,.98f}};
        for(int i=0;i<4;i++)v.vertex(p.last().pose(),a[i][0],a[i][1],a[i][2]).color(r,g,b,alpha)
            .uv(uv[i][0]+tile*.5f,uv[i][1]).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
            .normal(p.last().normal(),n.x,n.y,n.z).endVertex();
    }
}
