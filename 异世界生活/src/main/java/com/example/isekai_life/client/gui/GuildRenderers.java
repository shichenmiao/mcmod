package com.example.isekai_life.client.gui;
import com.example.isekai_life.guild.npc.GuildReceptionistEntity;
import com.example.isekai_life.guild.companion.CompanionEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.MOD)
public class GuildRenderers {
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(CompanionEntity.TYPE.get(),ctx->new HumanoidMobRenderer<CompanionEntity,HumanoidModel<CompanionEntity>>(
            ctx,new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER)),.4f){
            public ResourceLocation getTextureLocation(CompanionEntity c){return ReceptionistScreen.art("outfit_lv"+c.skin());}
        });
        e.registerEntityRenderer(GuildReceptionistEntity.TYPE.get(),ctx->new HumanoidMobRenderer<GuildReceptionistEntity,HumanoidModel<GuildReceptionistEntity>>(
            ctx,new HumanoidModel<GuildReceptionistEntity>(ctx.bakeLayer(ModelLayers.PLAYER)){
                public void setupAnim(GuildReceptionistEntity n,float f,float a,float t,float yaw,float pitch){
                    super.setupAnim(n,f,a,t,yaw,pitch);
                    rightArm.xRot=-1.1f;
                    leftArm.xRot=-1.15f+.18f*(float)Math.sin(t*.16);
                    if(n.stampTicks>0)rightArm.xRot=-.7f-1.8f*(float)Math.sin(n.stampTicks*Math.PI/16);
                    else if(n.tickCount%120<32&&n.level().getNearestPlayer(n,6)!=null){
                        leftArm.xRot=-2.6f;
                        leftArm.zRot=.4f+.35f*((n.tickCount/4)%4);
                    }
                }
            },.4f){
                public ResourceLocation getTextureLocation(GuildReceptionistEntity npc){return ReceptionistScreen.art("outfit_lv"+npc.outfit());}
            });
    }
}
