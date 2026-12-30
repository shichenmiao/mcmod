package com.hm.tachiaddon.animations;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.compat.GreatswordChargeParry;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.property.AnimationEvent;
import yesman.epicfight.api.animation.property.AnimationProperty;
import yesman.epicfight.api.animation.property.MoveCoordFunctions;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DashAttackAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.LevelUtil;
import yesman.epicfight.gameasset.ColliderPreset;

/**
 * 大剑蓄力斩重劈动作：专属「飞身大斜劈」动画（1.70s / F0~F102，Root 前冲 4.7 格、离地 1.15 格；
 * 爆发斜劈 F48 = 0.800s，砸地开裂 F60 = 1.000s，稳身结束 F80 = 1.333s）。
 *
 * <p>位移照 {@link BattoJutsuAnimation} 交给 Epic Fight 原生 root motion：把
 * {@code COORD_SET_BEGIN} 改成 {@code RAW_COORD}（按动画 Root 轨迹推进）并把
 * {@code COORD_SET_TICK} 设为 null，空挥时也沿动画轨迹飞身下劈，而不是追目标位移。</p>
 *
 * <p>在砸地帧通过 {@code TICK_EVENTS} 触发 Epic Fight 原生的 {@link LevelUtil#circleSlamFracture}
 * 地面开裂（保留方块炸裂弹飞、冲击波粒子与震地音效）；半径随当前蓄力阶段 2.5 / 3.2 / 3.9 格递增，
 * {@code hurtEntities=false} 避免与大剑蓄力斩自身的伤害倍率重复串伤。</p>
 */
public class GreatswordChargeSlashAnimation extends DashAttackAnimation {

    public GreatswordChargeSlashAnimation(float transitionTime,
                                          AnimationManager.AnimationAccessor<? extends DashAttackAnimation> accessor,
                                          AssetAccessor<? extends Armature> armature,
                                          AttackAnimation.Phase... phases) {
        super(transitionTime, accessor, armature, phases);

        // 按动画 Root 轨迹飞身冲刺，而不是追目标（空挥也要有位移）
        this.addProperty(AnimationProperty.ActionAnimationProperty.COORD_SET_BEGIN, MoveCoordFunctions.RAW_COORD);
        this.addProperty(AnimationProperty.ActionAnimationProperty.COORD_SET_TICK,
                (MoveCoordFunctions.MoveCoordSetter) null);

        // 砸地帧 F60 = 1.000s：正前方 1.5 格处触发地面开裂
        // 用 addEvents 而不是 addProperty：父类（或子动画）已注册 TICK_EVENTS 时追加而不覆盖
        this.addEvents(AnimationProperty.StaticAnimationProperty.TICK_EVENTS,
                AnimationEvent.InTimeEvent.create(60.0F / 60.0F, (AnimationEvent.E0) (entitypatch, animation, params) -> {
                    LivingEntity entity = entitypatch.getOriginal();
                    if (entity == null || entity.level().isClientSide()) {
                        return;
                    }

                    // 水平 look 向量归一化后前推 1.5 格；竖直视线导致水平向量为零时退化为原地
                    Vec3 look = entity.getLookAngle();
                    Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
                    Vec3 forward = horizontal.lengthSqr() < 1.0E-6D ? Vec3.ZERO : horizontal.normalize();
                    // 不能直接用 entity.position().y：那是脚底所站的空气格（y=64），
                    // circleSlamFracture 会 floor(y) 后检查该格能否传导冲击波，空气格直接返回 false 连包都不发。
                    // 必须定位到脚下真正的地面实心方块，并让 floor(y) 精确命中它。
                    Vec3 impactPos = findGroundImpactPos(entity, forward, 1.5D);

                    // 一蓄 2.5 格 / 二蓄 3.2 格 / 三蓄 3.9 格
                    int stage = entity instanceof Player player ? GreatswordChargeParry.activeStage(player) : 1;
                    double radius = 1.8D + stage * 0.7D;

                    // hurtEntities=false：保留方块炸裂弹飞、冲击波粒子与震地音效，避免与蓄力斩倍率重复串伤
                    boolean fractured = LevelUtil.circleSlamFracture(entity, entity.level(), impactPos, radius, false, false, false);
                    Tachiaddon.LOGGER.info("[tachiaddon] greatsword charge fracture: stage={} pos={} radius={} ok={}",
                            stage, impactPos, radius, fractured);
                }, AnimationEvent.Side.SERVER));
    }

    /**
     * 定位可承接地面开裂的地面实心方块：先扫正前方 {@code forwardDist} 格处的方块列，
     * 若该处悬空未找到地面则回退到玩家正脚下再扫；仍未找到时兜底返回脚下下方 0.9 格处。
     *
     * @return 命中方块时返回 {@code (pos.getX(), pos.getY() + 0.1D, pos.getZ())}：
     *         {@link LevelUtil#circleSlamFracture} 对 X/Z 做 {@code Math.round}、对 Y 做 {@code Math.floor}，
     *         用精确方块坐标可保证取整后仍命中已校验实心的 {@code BlockPos}，
     *         不会因小数 {@code >= 0.5} 被 {@code Math.round} 进位到旁边的空气格
     */
    private static Vec3 findGroundImpactPos(LivingEntity entity, Vec3 forward, double forwardDist) {
        Level level = entity.level();
        double targetX = entity.getX() + forward.x * forwardDist;
        double targetZ = entity.getZ() + forward.z * forwardDist;
        int baseY = Mth.floor(entity.getY());

        // 先扫正前方目标点所在的方块列（从脚部高度起向下 4 格：dy = 0, -1, -2, -3）
        Vec3 ground = scanGroundColumn(level, targetX, targetZ, baseY);
        if (ground != null) {
            return ground;
        }

        // 前方 1.5 格处悬空：回退到玩家正脚下，用同样的逻辑再扫一次
        targetX = entity.getX();
        targetZ = entity.getZ();
        ground = scanGroundColumn(level, targetX, targetZ, baseY);
        if (ground != null) {
            return ground;
        }

        // 兜底：返回脚下下方 0.9 格处，不阻塞事件
        return new Vec3(targetX, Math.floor(entity.getY()) - 0.9D, targetZ);
    }

    private static Vec3 scanGroundColumn(Level level, double targetX, double targetZ, int baseY) {
        int blockX = Mth.floor(targetX);
        int blockZ = Mth.floor(targetZ);
        for (int dy = 0; dy >= -3; dy--) {
            BlockPos pos = new BlockPos(blockX, baseY + dy, blockZ);
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && !state.getCollisionShape(level, pos).isEmpty()) {
                // X/Z 用方块整数坐标（不是带小数的 targetX/targetZ）：round 不会进位到相邻空气格；
                // y = pos.getY() + 0.1D 保证 floor(y) == pos.getY()
                return new Vec3(pos.getX(), pos.getY() + 0.1D, pos.getZ());
            }
        }
        return null;
    }

    public static AttackAnimation.Phase[] defaultPhases(Armature armature) {
        return new AttackAnimation.Phase[]{
                new AttackAnimation.Phase(0.0F, 10.0F / 60.0F, 48.0F / 60.0F, 62.0F / 60.0F, 80.0F / 60.0F, Float.MAX_VALUE,
                        InteractionHand.MAIN_HAND, armature.searchJointByName("Tool_R"), ColliderPreset.GREATSWORD)
        };
    }
}
