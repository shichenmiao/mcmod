package com.hm.tachiaddon.animations;

import net.minecraft.world.InteractionHand;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.property.AnimationProperty;
import yesman.epicfight.api.animation.property.MoveCoordFunctions;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DashAttackAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.ColliderPreset;

/**
 * 大剑蓄力斩重劈动作：专属「飞身重劈」动画（1.25s，Root 前冲 4.7 格、离地 1.15 格）。
 *
 * <p>位移照 {@link BattoJutsuAnimation} 交给 Epic Fight 原生 root motion：把
 * {@code COORD_SET_BEGIN} 改成 {@code RAW_COORD}（按动画 Root 轨迹推进）并把
 * {@code COORD_SET_TICK} 设为 null，空挥时也沿动画轨迹飞身下劈，而不是追目标位移。</p>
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
    }

    public static AttackAnimation.Phase[] defaultPhases(Armature armature) {
        return new AttackAnimation.Phase[]{
                new AttackAnimation.Phase(0.0F, 0.15F, 0.416667F, 0.60F, 0.90F, Float.MAX_VALUE,
                        InteractionHand.MAIN_HAND, armature.searchJointByName("Tool_R"), ColliderPreset.GREATSWORD)
        };
    }
}
