package com.example.isekai_life.client.render;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.CalamityDaggerFxPacket;
import com.example.isekai_life.network.CalamityDaggerFxPacket.Target;
import com.example.isekai_life.skill.EpicFightBridge;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraftforge.client.model.pipeline.VertexConsumerWrapper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT)
public final class CalamityDaggerFxManager {
    private static final List<Blade> BLADES = new ArrayList<>();
    private static final DustParticleOptions RED = new DustParticleOptions(new Vector3f(.92F, .02F, .13F), .7F);
    private static final DustParticleOptions VIOLET = new DustParticleOptions(new Vector3f(.38F, .03F, .64F), .8F);
    private static final int LINGER = 3;
    private static ClientLevel world;

    private static void bind(ClientLevel level) {
        if (world != level) {
            BLADES.clear();
            world = level;
        }
    }

    @SubscribeEvent
    public static void unload(LevelEvent.Unload event) {
        if (event.getLevel() == world) bind(null);
    }

    public static void start(CalamityDaggerFxPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        bind(mc.level);
        if (world == null || !(world.getEntity(packet.casterEntityId()) instanceof Player caster)) return;
        boolean animated = EpicFightBridge.playDaggerThrowAnimation(caster);
        boolean first = caster == mc.player && mc.options.getCameraType().isFirstPerson();
        if (first || !animated) {
            // Restart the local swing even if right click already started one. No C2S echo.
            caster.swingingArm = InteractionHand.MAIN_HAND;
            caster.swinging = true;
            caster.swingTime = -1;
        }
        Vec3 forward = first ? caster.getLookAngle() : Vec3.directionFromRotation(0, caster.getYRot());
        Vec3 right = Vec3.directionFromRotation(0, caster.getYRot() + 90);
        Vec3 up = right.cross(forward).normalize();
        Vec3 eye = caster.getEyePosition();
        int count = packet.targets().size();
        for (int i = 0; i < count; i++) {
            Target target = packet.targets().get(i);
            double fan = (i / 2 + .5) / Math.ceil(count / 2.0);
            Vec3 side = right.scale(target.arcSign());
            Vec3 origin = eye.add(forward.scale(first ? 1.32 : .12))
                    .add(side.scale((first ? .52 : .63) + .52 * fan))
                    .add(up.scale((first ? .38 : .55) - .8 * fan * fan));
            Vec3 bend = side.scale(.35 + fan * .38).add(0, .48 + .3 * fan, 0);
            BLADES.add(new Blade(packet, target, origin, bend));
        }
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        bind(mc.level);
        if (world != null && !mc.isPaused()) BLADES.removeIf(Blade::advance);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || BLADES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (world != mc.level) return;
        var buffers = mc.renderBuffers().bufferSource();
        PoseStack pose = event.getPoseStack();
        for (Blade blade : BLADES) {
            float age = blade.age + event.getPartialTick();
            Sample sample = blade.sample(age, event.getPartialTick());
            Vec3 pos = sample.position.subtract(event.getCamera().getPosition());
            Vec3 dir = sample.direction;
            float fade = Mth.clamp((blade.arrival + LINGER - age) / LINGER, 0F, 1F);
            float scale = 1.15F * (.85F + .15F * fade);
            MultiBufferSource output = fade >= 1 ? buffers : type -> {
                // Keep custom textures and foil passes, only blend the standard item atlas.
                var layer = type == Sheets.cutoutBlockSheet() || type == Sheets.solidBlockSheet()
                        ? Sheets.translucentItemSheet() : type;
                return new VertexConsumerWrapper(buffers.getBuffer(layer)) {
                    @Override
                    public VertexConsumer color(int r, int g, int b, int alpha) {
                        return super.color(r, g, b, Math.round(alpha * fade));
                    }
                };
            };
            pose.pushPose();
            pose.translate(pos.x, pos.y, pos.z);
            // Rotate local +Z onto the tangent, then map the handheld sprite diagonal to +Z.
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(dir.x, dir.z)));
            pose.mulPose(Axis.XP.rotation((float) -Math.atan2(dir.y, dir.horizontalDistance())));
            pose.mulPose(Axis.ZP.rotationDegrees(30 * blade.target.arcSign()));
            pose.mulPose(Axis.YP.rotationDegrees(-90));
            pose.mulPose(Axis.ZP.rotationDegrees(-45));
            pose.scale(scale, scale, scale);
            mc.getItemRenderer().renderStatic(blade.packet.daggerStack(), ItemDisplayContext.GROUND,
                    LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, pose, output, world,
                    blade.target.targetEntityId());
            pose.popPose();
        }
        buffers.endBatch();
    }

    private record Sample(Vec3 position, Vec3 direction) {}

    private static final class Blade {
        final CalamityDaggerFxPacket packet;
        final Target target;
        final Vec3 origin, bend;
        final int arrival;
        int age;
        Vec3 previous;
        Vec3 impactDirection;

        Blade(CalamityDaggerFxPacket packet, Target target, Vec3 origin, Vec3 bend) {
            this.packet = packet;
            this.target = target;
            this.origin = origin;
            this.bend = bend;
            arrival = packet.hoverTicks() + target.flightTicks();
            previous = origin;
        }

        Sample sample(float time, float partial) {
            Entity entity = world.getEntity(target.targetEntityId());
            Vec3 end = entity == null ? new Vec3(target.fallbackX(), target.fallbackY(), target.fallbackZ())
                    : entity.getBoundingBox().getCenter().add(entity.getPosition(partial).subtract(entity.position()));
            Vec3 chord = end.subtract(origin);
            float elapsed = time - packet.hoverTicks();
            if (elapsed < 0) {
                double lift = -elapsed / packet.hoverTicks();
                Vec3 aim = chord.add(bend.scale(2)).normalize().lerp(new Vec3(0, 1, 0), lift);
                return new Sample(origin.add(0, -.28 * lift * lift, 0), aim);
            }
            // Quadratic control point = midpoint + bend. Differentiate analytically.
            double t = Math.min(1, elapsed / target.flightTicks());
            Vec3 dir = chord.add(bend.scale(2 - 4 * t));
            if (t >= 1) {
                if (impactDirection != null) dir = impactDirection;
                return new Sample(end.subtract(dir.normalize().scale(.14)), dir);
            }
            return new Sample(origin.lerp(end, t).add(bend.scale(2 * t * (1 - t))), dir);
        }

        boolean advance() {
            if (++age >= arrival + LINGER) return true;
            if (age > arrival) return false;
            Sample now = sample(age, 1);
            boolean flying = age > packet.hoverTicks();
            int steps = flying ? 6 : 1;
            for (int i = 1; i <= steps; i++) {
                Vec3 point = previous.lerp(now.position, (double) i / steps);
                dust(point, .025);
            }
            previous = now.position;
            if (flying && age % 2 == 0) {
                world.addParticle(ParticleTypes.WITCH, previous.x, previous.y, previous.z, 0, .01, 0);
            }
            if (age == arrival) {
                impactDirection = now.direction;
                for (int i = 0; i < 18; i++) dust(previous, .32);
            }
            return false;
        }

        void dust(Vec3 point, double spread) {
            var random = world.random;
            Vec3 v = new Vec3(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).scale(spread);
            Vec3 p = point.add(v.scale(.55));
            world.addParticle(random.nextBoolean() ? RED : VIOLET, p.x, p.y, p.z, v.x, v.y, v.z);
        }
    }
}
