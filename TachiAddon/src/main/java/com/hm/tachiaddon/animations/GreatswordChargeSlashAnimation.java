package com.hm.tachiaddon.animations;

import net.minecraft.world.InteractionHand;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.BasicAttackAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.ColliderPreset;

/**
 * 大剑蓄力斩重劈动作：资源保留 {@code greatsword_auto1} 的完整 20 关节关键帧（1.25s）。
 */
public class GreatswordChargeSlashAnimation extends BasicAttackAnimation {

    public GreatswordChargeSlashAnimation(float transitionTime,
                                          AnimationManager.AnimationAccessor<? extends BasicAttackAnimation> accessor,
                                          AssetAccessor<? extends Armature> armature,
                                          AttackAnimation.Phase... phases) {
        super(transitionTime, accessor, armature, phases);
    }

    public static AttackAnimation.Phase[] defaultPhases(Armature armature) {
        return new AttackAnimation.Phase[]{
                new AttackAnimation.Phase(0.0F, 0.15F, 0.25F, 0.55F, 0.85F, Float.MAX_VALUE,
                        InteractionHand.MAIN_HAND, armature.searchJointByName("Tool_R"), ColliderPreset.GREATSWORD)
        };
    }
}
