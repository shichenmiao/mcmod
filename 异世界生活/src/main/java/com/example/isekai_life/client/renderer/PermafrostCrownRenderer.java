package com.example.isekai_life.client.renderer;

import com.example.isekai_life.registry.ModItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.*;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.*;

public class PermafrostCrownRenderer implements ICurioRenderer {
    public static void install(){
        CuriosRendererRegistry.register(ModItems.CROWN_OF_PERMAFROST.get(),PermafrostCrownRenderer::new);
        CuriosRendererRegistry.register(ModItems.TRUE_DELUSION.get(),TrueDelusionRenderer::new);
    }
    protected record Model(PoseStack pose,MultiBufferSource buffer,int light){
        void piece(Block block,float x,float y,float z,float w,float h,float d,float angle){
            pose.pushPose();
            pose.translate(x,y,z);
            pose.mulPose(Axis.ZP.rotationDegrees(angle));
            pose.scale(w,h,d);
            pose.translate(-.5,-.5,-.5);
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(),pose,buffer,light,OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
    }
    public <T extends LivingEntity,M extends EntityModel<T>> void render(ItemStack stack,SlotContext context,PoseStack pose,
            RenderLayerParent<T,M> parent,MultiBufferSource buffer,int light,float swing,float amount,float partial,float age,float yaw,float pitch){
        if (!(parent.getModel() instanceof HumanoidModel<?> model)) return;
        pose.pushPose();
        model.head.translateAndRotate(pose);
        pose.scale(.0625f,.0625f,.0625f);
        draw(new Model(pose,buffer,light),age);
        pose.popPose();
    }
    protected void draw(Model m,float age){
        for(int side:new int[]{-1,1}){
            m.piece(Blocks.PACKED_ICE,0,-7.6f,side*4.55f,10,1.5f,.65f,0);
            m.piece(Blocks.PACKED_ICE,side*4.55f,-7.6f,0,.65f,1.5f,9,0);
            m.piece(Blocks.BLUE_ICE,side*3,-8.6f,-4.6f,1,2.6f,.7f,side*15);
            for(int i=0;i<4;i++){
                m.piece(Blocks.SNOW_BLOCK,side*(5+i*.7f),-9.8f+i*.45f,-1+i,1.1f,5-i*.38f,1,side*(16+i*11));
                m.piece(Blocks.PACKED_ICE,side*(5+i*.65f),-8.7f+i*.38f,-1.2f+i,.8f,2.5f,.9f,side*(16+i*11));
            }
        }
        m.piece(Blocks.QUARTZ_BLOCK,0,-8.8f,-4.9f,2.5f,2.5f,.6f,45);
        m.piece(Blocks.BLUE_ICE,0,-8.8f,-5.3f,1.8f,1.8f,.5f,45);
    }
}
