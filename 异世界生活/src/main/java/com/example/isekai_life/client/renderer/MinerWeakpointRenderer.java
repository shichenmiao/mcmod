package com.example.isekai_life.client.renderer;

import com.example.isekai_life.network.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.*;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import java.util.*;

@Mod.EventBusSubscriber(modid="isekai_life",value=Dist.CLIENT)
public class MinerWeakpointRenderer {
    private record Mark(Direction face,long until){}
    private static final Map<BlockPos,Mark> marks=new HashMap<>();
    private static List<BlockPos> veins=List.of();
    private static long until;
    private static net.minecraft.client.multiplayer.ClientLevel world;
    @SubscribeEvent public static void reset(ClientPlayerNetworkEvent.LoggingOut event){world=null;marks.clear();veins=List.of();}
    public static void show(MinerSightPacket msg){
        var l=Minecraft.getInstance().level;
        if (l==null) return;
        if (world!=l){marks.clear();veins=List.of();world=l;}
        if (msg.face()<0){veins=msg.positions();until=l.getGameTime()+200;}
        else for(var pos:msg.positions()) marks.put(pos,new Mark(Direction.from3DDataValue(msg.face()),l.getGameTime()+40));
    }
    public static void pulse(ProspectingPulsePacket msg){
        var mc=Minecraft.getInstance();
        if(mc.level==null || mc.player==null) return;
        var from=mc.player.getEyePosition().lerp(Vec3.atCenterOf(msg.from()),.55);
        var to=Vec3.atCenterOf(msg.to());
        var color=new DustParticleOptions(Vec3.fromRGB24(msg.color()).toVector3f(),1.2f);
        var v=to.subtract(from).normalize().scale(.16);
        for(int i=0;i<36;i++){
            var pt=from.lerp(to,Math.min(1,i*.12/Math.max(.1,from.distanceTo(to))));
            mc.level.addParticle(color,pt.x,pt.y,pt.z,v.x,v.y,v.z);
        }
        mc.player.playSound(SoundEvents.AMETHYST_BLOCK_CHIME,1,1.9f-(float)from.distanceTo(to)*.05f);
    }
    private static void line(BufferBuilder b,Matrix4f matrix,Vec3 a,Vec3 z,int color){
        b.vertex(matrix,(float)a.x,(float)a.y,(float)a.z).color(color).endVertex();
        b.vertex(matrix,(float)z.x,(float)z.y,(float)z.z).color(color).endVertex();
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent e){
        if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES || world==null || Minecraft.getInstance().level!=world) return;
        long now=world.getGameTime();
        marks.entrySet().removeIf(m->m.getValue().until<now || world.isEmptyBlock(m.getKey()));
        if(now>=until) veins=List.of();
        if(marks.isEmpty() && veins.isEmpty()) return;
        var camera=e.getCamera().getPosition();
        var matrix=e.getPoseStack().last().pose();
        var b=Tesselator.getInstance().getBuilder();
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        try {
            if(!marks.isEmpty()){
                b.begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
                marks.forEach((pos,mark)->{
                    var n=Vec3.atLowerCornerOf(mark.face.getNormal());
                    var mid=Vec3.atCenterOf(pos).subtract(camera).add(n.scale(.505));
                    var u=n.y==0?new Vec3(0,1,0):new Vec3(1,0,0);
                    var v=n.cross(u);
                    for(int i=0;i<16;i++){
                        double angle=i*Math.PI/8;
                        var r=u.scale(Math.sin(angle)).add(v.scale(Math.cos(angle)));
                        var end=mid.add(r.scale(i%4==0?.41:i%2==0?.27:.09));
                        line(b,matrix,mid,end,0xffffe377);
                        line(b,matrix,mid.add(u.scale(.024)),end,0xffffffff);
                    }
                });
                BufferUploader.drawWithShader(b.end());
            }
            if(!veins.isEmpty()){
                RenderSystem.disableDepthTest();
                b.begin(VertexFormat.Mode.DEBUG_LINES,DefaultVertexFormat.POSITION_COLOR);
                for(var pos:veins){
                    if(world.isEmptyBlock(pos)) continue;
                    var center=Vec3.atCenterOf(pos).subtract(camera);
                    for(var face:Direction.values()){
                        var axis=Vec3.atLowerCornerOf(face.getNormal());
                        for(var next:Direction.values()) if(face.getAxis()!=next.getAxis()){
                            var a=center.add(axis.scale(.47)).add(Vec3.atLowerCornerOf(next.getNormal()).scale(.47));
                            var edge=axis.cross(Vec3.atLowerCornerOf(next.getNormal()));
                            line(b,matrix,a,a.add(edge.scale(.47)),0xff54ffdb);
                            var spark=a.add(edge.scale(.47*((now%24)/24.0)));
                            line(b,matrix,spark,spark.add(edge.scale(.09)),0xffffffff);
                        }
                    }
                }
                BufferUploader.drawWithShader(b.end());
            }
        } finally { RenderSystem.enableDepthTest();RenderSystem.depthMask(true); }
    }
}
