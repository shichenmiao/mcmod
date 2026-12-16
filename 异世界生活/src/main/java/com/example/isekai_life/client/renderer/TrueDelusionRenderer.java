package com.example.isekai_life.client.renderer;

import net.minecraft.world.level.block.Blocks;

public class TrueDelusionRenderer extends PermafrostCrownRenderer {
    protected void draw(Model m,float age){
        for(int side:new int[]{-1,1}){
            m.piece(Blocks.SMOOTH_QUARTZ,side*3.6f,-9,0,1.3f,4,1.3f,side*26);
            m.piece(Blocks.SMOOTH_QUARTZ,side*6,-11.8f,0,1,5,1,side*51);
            m.piece(Blocks.QUARTZ_BLOCK,side*8,-14,0,.7f,3,.7f,side*11);
            m.piece(Blocks.QUARTZ_BLOCK,side*5,-13,-.3f,.75f,3,.75f,-side*8);
            m.piece(Blocks.QUARTZ_BLOCK,side*4.6f,-10.5f,-1,.8f,2,2,side*41);
            for(int i=0;i<3;i++){
                float t=age*.06f+i*2.09f;
                m.piece(Blocks.SEA_LANTERN,side*(6+2*(float)Math.sin(t)),-12+(float)Math.cos(t)*2,
                        2*(float)Math.cos(t),.48f,.48f,.48f,age*2);
            }
        }
    }
}
