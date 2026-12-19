package com.hm.tachiaddon.animations;

import com.hm.tachiaddon.compat.GreatswordChargeParry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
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

import java.util.List;

/**
 * 大剑蓄力斩重劈动作：专属「飞身重劈」动画（1.60s，Root 前冲 4.7 格、离地 1.15 格，砸地帧 F55 = 0.916667s）。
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

        // 砸地帧 F55 = 0.916667s：正前方 1.5 格处触发地面开裂
        this.addProperty(AnimationProperty.StaticAnimationProperty.TICK_EVENTS, List.of(
                AnimationEvent.InTimeEvent.create(0.916667F, (AnimationEvent.E0) (entitypatch, animation, params) -> {
                    LivingEntity entity = entitypatch.getOriginal();
                    if (entity == null || entity.level().isClientSide()) {
                        return;
                    }

                    // 水平 look 向量归一化后前推 1.5 格；竖直视线导致水平向量为零时退化为原地
                    Vec3 look = entity.getLookAngle();
                    Vec3 horizontal = new Vec3(look.x, 0.0D, look.z);
                    Vec3 forward = horizontal.lengthSqr() < 1.0E-6D ? Vec3.ZERO : horizontal.normalize();
                    Vec3 impactPos = entity.position().add(forward.scale(1.5D));

                    // 一蓄 2.5 格 / 二蓄 3.2 格 / 三蓄 3.9 格
                    int stage = entity instanceof Player player ? GreatswordChargeParry.activeStage(player) : 1;
                    double radius = 1.8D + stage * 0.7D;

                    // hurtEntities=false：保留方块炸裂弹飞、冲击波粒子与震地音效，避免与蓄力斩倍率重复串伤
                    LevelUtil.circleSlamFracture(entity, entity.level(), impactPos, radius, false, false, false);
                }, AnimationEvent.Side.SERVER)));
    }

    public static AttackAnimation.Phase[] defaultPhases(Armature armature) {
        return new AttackAnimation.Phase[]{
                new AttackAnimation.Phase(0.0F, 0.166667F, 0.716667F, 0.95F, 1.25F, Float.MAX_VALUE,
                        InteractionHand.MAIN_HAND, armature.searchJointByName("Tool_R"), ColliderPreset.GREATSWORD)
        };
    }
}
