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
        return entity.shouldRender(x,y,z) && frustum.isVisible(entity.getBoundingBox().inflate(1.8));
    }
    @Override public void render(RangerTrapEntity entity,float yaw,float partial,PoseStack pose,MultiBufferSource buffers,int light) {
        if (!entity.friendly(Minecraft.getInstance().player)) return;
        VertexConsumer v = buffers.getBuffer(RenderType.entityTranslucentCull(TEXTURE));
        float time = entity.tickCount + partial;
        float wave = (float)Math.sin(time * .11f);
        int color = entity.trapType().color();
        float r=.25f+.75f*(color>>16&255)/255f, g=.25f+.75f*(color>>8&255)/255f, b=.25f+.75f*(color&255)/255f;
        float radius = (float)com.example.isekai_life.skill.RangerTrapHandler.TRAP_TRIGGER_RADIUS;
        ring(pose,v,radius-.028f,radius+.028f,.045f,r,g,b,.38f+.14f*wave);

        pose.pushPose();
        switch (entity.trapType()) {
            case BEAR_TRAP -> {
                box(pose,v,-.42f,.025f,-.36f,.42f,.09f,.36f,.29f,.32f,.37f,light,0);
                box(pose,v,-.24f,.095f,-.18f,.24f,.14f,.18f,.87f,.48f,.21f,light,0);
                for (int side=-1; side<=1; side+=2) {
                    float z=side*.29f;
                    box(pose,v,-.38f,.09f,z-.05f,.38f,.17f,z+.05f,.57f,.63f,.72f,light,0);
                    for (int i=-3; i<=3; i++)
                        spike(pose,v,i*.106f,.17f,z,.043f,.16f,-side*.09f,.91f,.95f,1,light);
                }
            }
            case CONCUSSION_TRAP -> {
                cross(pose,v,.46f,.14f,.32f,.52f,.73f,light);
                box(pose,v,-.125f,.12f,-.125f,.125f,.37f,.125f,.43f,.89f,1,LightTexture.FULL_BRIGHT,1);
                for (int i=0; i<2; i++) {
                    float phase = (time*.028f+i*.5f)%1;
                    float size = .2f+.45f*phase;
                    ring(pose,v,size,size+.034f,.27f-.12f*phase,.48f,.88f,1,.69f-.48f*phase);
                }
            }
            case THORN_VENOM_TRAP -> {
                pose.mulPose(Axis.YP.rotationDegrees(45));
                cross(pose,v,.52f,.09f,.14f,.38f,.23f,light);
                for (int i=0; i<4; i++) {
                    spike(pose,v,0,.12f,.38f,.082f,.32f,.16f,.55f,1,.29f,light);
                    pose.mulPose(Axis.YP.rotationDegrees(90));
                }
                crystal(pose,v,.25f,.16f,.17f,.57f,1,.13f);
            }
            case HUNTING_TRAP -> {
                box(pose,v,-.32f,.028f,-.32f,.32f,.09f,.32f,.57f,.26f,.09f,light,0);
                ring(pose,v,.244f,.28f,.112f,1,.65f,.13f,.72f);
                for (int i=0; i<4; i++) {
                    box(pose,v,-.026f,.095f,.09f,.026f,.125f,.42f,1,.69f,.18f,LightTexture.FULL_BRIGHT,1);
                    pose.pushPose();
                    pose.mulPose(Axis.YP.rotationDegrees(45));
                    box(pose,v,-.05f,.04f,.35f,.05f,.25f,.45f,.73f,.4f,.12f,light,0);
                    spike(pose,v,0,.25f,.4f,.055f,.06f,-.17f,1,.77f,.36f,light);
                    pose.popPose();
                    pose.mulPose(Axis.YP.rotationDegrees(90));
                }
                crystal(pose,v,.18f,.1f,.09f,1,.83f,.26f);
            }
            case MISDIRECT_TRAP -> {
                pose.mulPose(Axis.YP.rotationDegrees(45));
                box(pose,v,-.32f,.026f,-.32f,.32f,.105f,.32f,.37f,.15f,.55f,light,0);
                pose.translate(0,.39f+.024f*wave,0);
                pose.mulPose(Axis.YP.rotationDegrees(-time*2));
                crystal(pose,v,0,.19f,.24f,.81f,.42f,1);
                pose.mulPose(Axis.XP.rotationDegrees(26));
                ring(pose,v,.34f,.4f,0,.73f,.35f,1,.43f+.1f*wave);
            }
        }
        pose.popPose();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(time*2.6f));
        crystal(pose,v,.83f+.026f*wave,.079f,.115f,r,g,b);
        pose.popPose();
        super.render(entity,yaw,partial,pose,buffers,light);
    }

    private static void cross(PoseStack p,VertexConsumer v,float length,float width,float r,float g,float b,int light) {
        box(p,v,-length,.03f,-width,length,.12f,width,r,g,b,light,0);
        for (int i=-1;i<=1;i+=2) {
            float z=i*(length+width)*.5f, half=(length-width)*.5f;
            box(p,v,-width,.03f,z-half,width,.12f,z+half,r,g,b,light,0);
        }
    }

    private static void spike(PoseStack p,VertexConsumer v,float x,float y,float z,float w,float height,float lean,
                              float r,float g,float b,int light) {
        float[][] base={{x-w,y,z-w},{x-w,y,z+w},{x+w,y,z+w},{x+w,y,z-w}};
        float[] tip={x,y+height,z+lean};
        for (int i=0;i<4;i++)
            face(p,v,new float[][]{base[i],base[(i+1)%4],tip,tip},r,g,b,.7f,light,0);
    }

    private static void crystal(PoseStack p,VertexConsumer v,float y,float width,float height,float r,float g,float b) {
        float[][] rim={{-width,y,0},{0,y,width},{width,y,0},{0,y,-width}};
        float[] top={0,y+height,0}, bottom={0,y-height,0};
        for (int i=0;i<4;i++) {
            float[] a=rim[i], c=rim[(i+1)%4];
            face(p,v,new float[][]{a,c,top,top},r,g,b,.72f,LightTexture.FULL_BRIGHT,1);
            face(p,v,new float[][]{c,a,bottom,bottom},r*.72f,g*.72f,b*.84f,.62f,LightTexture.FULL_BRIGHT,1);
        }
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
            face(p,v,new float[][]{a[f[0]],a[f[1]],a[f[2]],a[f[3]]},r,g,b,.66f,light,tile);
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
