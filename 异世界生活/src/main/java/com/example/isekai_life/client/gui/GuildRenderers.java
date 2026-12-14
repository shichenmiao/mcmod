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
    public static ResourceLocation companion(String id,int fallback){
        var texture=ResourceLocation.fromNamespaceAndPath("isekai_life","textures/entity/companions/"+id+".png");
        return net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(texture).isPresent()?texture:ReceptionistScreen.art("outfit_lv"+fallback);
    }
    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers e){
        e.registerEntityRenderer(CompanionEntity.TYPE.get(),ctx->new HumanoidMobRenderer<CompanionEntity,HumanoidModel<CompanionEntity>>(
            ctx,new HumanoidModel<CompanionEntity>(ctx.bakeLayer(ModelLayers.PLAYER)){
                public void setupAnim(CompanionEntity n,float f,float a,float t,float yaw,float pitch){
                    super.setupAnim(n,f,a,t,yaw,pitch);
                    if(n.appearance().equals("mystery")&&n.tickCount%160<30){
                        rightArm.xRot=-2.35f;rightArm.yRot=-.45f;
                    }
                    if(n.appearance().equals("qishuang")){
                        rightArm.xRot=-1.3f-attackTime*.6f;
                        rightArm.yRot=-.22f;
                    }
                }
            },.4f){
            {
                addLayer(new net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer<>(this,
                    new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                    new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),ctx.getModelManager()));
            }
            public ResourceLocation getTextureLocation(CompanionEntity c){
                var mc=net.minecraft.client.Minecraft.getInstance();
                if(c.appearance().equals("mystery")&&mc.getConnection()!=null){
                    var players=mc.getConnection().getOnlinePlayers().stream().sorted(java.util.Comparator.comparing(i->i.getProfile().getId())).toList();
                    if(!players.isEmpty())return players.get(Math.floorMod(c.getUUID().hashCode(),players.size())).getSkinLocation();
                }
                return companion(c.appearance(),c.skin());
            }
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
