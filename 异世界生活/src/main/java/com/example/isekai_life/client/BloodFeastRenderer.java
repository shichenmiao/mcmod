package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.SkillEffects;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * 血之狂宴的客户端表现：脚下红色法阵（旋转）、上升血色粒子、踏入者与法阵之间的红线。
 *
 * <h2>为什么全在客户端算，不需要同步包</h2>
 * 「正在施法」由 {@link ModEffects#BLOOD_FEAST} 这个药水效果表达——它是 SynchedEntityData，
 * 客户端能直接读到，剩余时长也同步。于是：
 * <ul>
 *   <li>法阵的存在与淡出 = 效果是否存在 / 剩余多少；</li>
 *   <li>红线连谁 = 客户端自己按「5 格内 + 存活」筛（与服务端 settle 的条件逐字一致）。</li>
 * </ul>
 * 唯一要小心的是两端筛选条件必须一样，否则会出现「有线连着但没掉血」。
 *
 * <h2>法阵为什么直接画 quad，不建实体</h2>
 * 它不需要碰撞、不需要被攻击、不需要进入存档——只是一个每帧跟着玩家重画的贴图平面。
 * 建实体反而要处理注册、spawn 同步、跨维度清理、死亡清理。这里用
 * {@code RenderLevelStageEvent} 每帧画一次，代价是一个 quad（4 个顶点）。
 *
 * <h2>⚠ 两个渲染坑</h2>
 * <ol>
 *   <li>{@code RenderType.lines()} 的顶点格式是 {@code POSITION_COLOR_NORMAL}：漏掉 {@code normal} 会直接崩
 *       （"Missing element NORMAL"）。</li>
 *   <li>{@code entityTranslucentEmissive} 用 {@code NEW_ENTITY} 格式，需要
 *       {@code overlayCoords + uv2}；不指定 uv2 法阵会被世界光照压暗，夜里几乎看不见——
 *       而法阵本来就该是自发光的。</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BloodFeastRenderer {

    /** 法阵贴图（512×512，黑底已转透明、圆形已裁边；由多模态生图产出后处理而来）。 */
    private static final ResourceLocation CIRCLE_TEXTURE = new ResourceLocation(
            IsekaiLife.MOD_ID, "textures/particle/blood_feast_circle.png");

    /** 满亮度 lightmap：法阵与红线都不吃世界光照。 */
    private static final int FULL_BRIGHT = 0xF000F0;

    /** 每秒转多少度（实际是每 tick 转 1.5°，10 秒转 3 圈）。 */
    private static final float DEGREES_PER_TICK = 1.5F;

    // ---- 血线（0.5.32 从带状几何改成纯粒子流）----

    /** 每个目标每 tick 撒多少个血线粒子（20 × 20 tick = 400 个/秒，5 格跨度上能连成一条流动的细线）。 */
    private static final int BLOOD_STREAM_PARTICLES_PER_TICK = 20;
    /** 外鼓幅度（格）：控制点沿「法阵中心 → 落点」方向外推，制造末段外翻。 */
    private static final double BULGE = 2.8D;
    /** 控制点向上抬多少格：让整条线呈抛物线而不是贴地。 */
    private static final double LIFT = 1.7D;
    /**
     * 符文节点在法阵半径上的比例。
     *
     * <p>法阵贴图里那 12 个符文节点画在约 78% 半径处（看图量的），所以落点取
     * {@code 5.0 × 0.78 ≈ 3.9} 格 —— 明显在法阵上，而不是玩家脚下那个中心点。</p>
     */
    private static final double NODE_RADIUS_RATIO = 0.78D;

    private BloodFeastRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        // 画在半透明方块之后、粒子之前：法阵在地面之上，粒子会盖在它上面，观感更像「从法阵升起」
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        MobEffectInstance effect = minecraft.player.getEffect(ModEffects.BLOOD_FEAST.get());
        if (effect == null) {
            return;
        }

        Vec3 camera = event.getCamera().getPosition();
        Vec3 feet = minecraft.player.position();
        float ticks = minecraft.level.getGameTime() + event.getPartialTick();

        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(feet.x - camera.x, feet.y - camera.y + 0.03D, feet.z - camera.z);
        // 绕 Y 轴旋转 = 法阵在地面上转圈
        pose.mulPose(Axis.YP.rotationDegrees((ticks * DEGREES_PER_TICK) % 360.0F));

        // 剩余 20 tick 内淡出，避免 10 秒一到法阵「啪」地消失
        int remain = effect.getDuration();
        float fade = remain >= 20 ? 1.0F : Mth.clamp(remain / 20.0F, 0.0F, 1.0F);

        Matrix4f matrix = pose.last().pose();
        VertexConsumer circle = minecraft.renderBuffers().bufferSource()
                .getBuffer(RenderType.entityTranslucentEmissive(CIRCLE_TEXTURE));
        float radius = (float) SkillEffects.BLOOD_FEAST_RADIUS;
        float alpha = 0.85F * fade;
        vertex(circle, matrix, -radius, -radius, 0.0F, 0.0F, alpha);
        vertex(circle, matrix, -radius, radius, 0.0F, 1.0F, alpha);
        vertex(circle, matrix, radius, radius, 1.0F, 1.0F, alpha);
        vertex(circle, matrix, radius, -radius, 1.0F, 0.0F, alpha);
        pose.popPose();

        // 血线不再画几何体：改成客户端每 tick 沿曲线密集撒粒子（见 onClientTick）。
        // 带状几何在 0.16 格宽时观感偏「粗管子」，而需求是「血被抽进法阵」的细流。
        // 这里只留法阵；红线部分已全部由粒子承担。
    }

    /**
     * 上升血色粒子。
     *
     * <p>放在 {@code ClientTickEvent} 而不是 render 里：render 每帧跑（60+ fps），
     * 按帧 spawn 会变成 180+ 粒子/秒；按 tick（20/s）才是 MC 粒子的正常量级。
     * 用 {@link DustParticleOptions} 自定义颜色，不需要额外注册粒子类型。</p>
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null || minecraft.isPaused()) {
            return;
        }
        if (minecraft.player.getEffect(ModEffects.BLOOD_FEAST.get()) == null) {
            return;
        }
        RandomSource random = minecraft.player.getRandom();
        double radius = SkillEffects.BLOOD_FEAST_RADIUS;
        Vec3 base = minecraft.player.position();
        for (int i = 0; i < 6; i++) {
            // 均匀撒在圆面上（sqrt 保证面积均匀，否则粒子会挤在圆心）
            double angle = random.nextDouble() * Math.PI * 2.0D;
            double distance = Math.sqrt(random.nextDouble()) * radius;
            double x = base.x + Math.cos(angle) * distance;
            double z = base.z + Math.sin(angle) * distance;
            double y = base.y + 0.05D + random.nextDouble() * 0.25D;
            minecraft.level.addParticle(
                    new DustParticleOptions(new Vector3f(0.86F, 0.06F, 0.10F), 1.4F),
                    x, y, z,
                    0.0D, 0.055D + random.nextDouble() * 0.05D, 0.0D);
        }

        // ---- 血线：沿贝塞尔曲线密集撒粒子，靠运动连成「血流」 ----
        // 为什么整条线只用粒子：带状几何无论怎么调细，观感都是「一根管子」；
        // 粒子有体积感、有速度、会自然消散，才像「血被抽走」。
        // 密度：每 tick 每目标 12 个 + 粒子寿命约 1 秒 → 曲线上同时存在 ~240 个点，5 格跨度看不出断点。
        for (LivingEntity target : caughtEntities(minecraft)) {
            Vec3 from = target.position().add(0.0D, target.getBbHeight() * 0.5D, 0.0D);
            Vec3 landing = landingPoint(base, from);
            Vec3 control = controlPoint(base, landing);
            for (int i = 0; i < BLOOD_STREAM_PARTICLES_PER_TICK; i++) {
                // 整条曲线均匀取点（不用固定间隔，否则每 tick 的点会重叠成一段亮斑）
                double t = random.nextDouble();
                Vec3 at = curve(from, control, landing, t);
                Vec3 ahead = curve(from, control, landing, Math.min(1.0D, t + 0.05D));
                Vec3 direction = ahead.subtract(at);
                if (direction.lengthSqr() < 1.0E-8D) {
                    continue;
                }
                direction = direction.normalize();
                // 速度放慢（0.05~0.09 格/tick）：粒子在曲线上「停留」得久一点，
                // 才能连成一条看得出流动方向的细线；太快会变成一把朝法阵飞的碎屑。
                double speed = 0.05D + random.nextDouble() * 0.04D;
                // 略微上抬抵消 dust 粒子的自身重力，否则一秒内整条「线」会塌成弧线下方的一坨
                minecraft.level.addParticle(
                        new DustParticleOptions(new Vector3f(1.0F, 0.12F, 0.12F), 1.0F),
                        at.x, at.y, at.z,
                        direction.x * speed, direction.y * speed + 0.010D, direction.z * speed);
            }
        }
    }

    /** 与服务端 {@code BloodFeastHandler#settle} 完全一致的筛选条件。 */
    private static List<LivingEntity> caughtEntities(Minecraft minecraft) {
        double radius = SkillEffects.BLOOD_FEAST_RADIUS;
        AABB box = minecraft.player.getBoundingBox().inflate(radius);
        return minecraft.level.getEntitiesOfClass(LivingEntity.class, box,
                e -> e != minecraft.player && e.isAlive()
                        && e.distanceTo(minecraft.player) <= radius);
    }

    private static void vertex(VertexConsumer buffer, Matrix4f pose, float x, float z, float u, float v, float alpha) {
        buffer.vertex(pose, x, 0.0F, z)
                .color(1.0F, 1.0F, 1.0F, alpha)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(FULL_BRIGHT)
                .normal(0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    private static void addLine(VertexConsumer buffer, Matrix4f pose, Vec3 from, Vec3 to) {
        Vec3 direction = to.subtract(from).normalize();
        float nx = (float) direction.x;
        float ny = (float) direction.y;
        float nz = (float) direction.z;
        buffer.vertex(pose, (float) from.x, (float) from.y, (float) from.z)
                .color(255, 36, 36, 220)
                .normal(nx, ny, nz)
                .endVertex();
        buffer.vertex(pose, (float) to.x, (float) to.y, (float) to.z)
                .color(255, 36, 36, 220)
                .normal(nx, ny, nz)
                .endVertex();
    }

    /**
     * 落点：法阵上「朝向目标」的那个符文节点。
     *
     * <p>为什么不落中心：中心就是玩家脚下，观感会变成「连到玩家」；
     * 符文节点在半径 78% 处（约 3.9 格），明确落在法阵图上。</p>
     */
    private static Vec3 landingPoint(Vec3 feet, Vec3 target) {
        Vec3 flat = new Vec3(target.x - feet.x, 0.0D, target.z - feet.z);
        if (flat.lengthSqr() < 1.0E-6D) {
            flat = new Vec3(1.0D, 0.0D, 0.0D);
        }
        flat = flat.normalize();
        double nodeRadius = SkillEffects.BLOOD_FEAST_RADIUS * NODE_RADIUS_RATIO;
        return new Vec3(
                feet.x + flat.x * nodeRadius,
                feet.y + 0.06D,
                feet.z + flat.z * nodeRadius);
    }

    /**
     * 控制点：沿「法阵中心 → 落点」方向继续外推 {@link #BULGE} 格、再上抬 {@link #LIFT} 格。
     *
     * <p>二次贝塞尔曲线在 t→1 时贴近控制点，所以控制点放在落点外侧，
     * 就能让「接近法阵那一段」明显向外鼓起来、然后折回来扎进法阵——
     * 这是需求里「外鼓凸起、不要一条直线插进去」的几何实现。</p>
     */
    private static Vec3 controlPoint(Vec3 feet, Vec3 landing) {
        Vec3 outward = new Vec3(landing.x - feet.x, 0.0D, landing.z - feet.z);
        if (outward.lengthSqr() < 1.0E-6D) {
            outward = new Vec3(1.0D, 0.0D, 0.0D);
        }
        outward = outward.normalize();
        return new Vec3(
                landing.x + outward.x * BULGE,
                landing.y + LIFT,
                landing.z + outward.z * BULGE);
    }

    /** 二次贝塞尔取点。 */
    private static Vec3 curve(Vec3 from, Vec3 control, Vec3 landing, double t) {
        double u = 1.0D - t;
        return new Vec3(
                u * u * from.x + 2.0D * u * t * control.x + t * t * landing.x,
                u * u * from.y + 2.0D * u * t * control.y + t * t * landing.y,
                u * u * from.z + 2.0D * u * t * control.z + t * t * landing.z);
    }

}

