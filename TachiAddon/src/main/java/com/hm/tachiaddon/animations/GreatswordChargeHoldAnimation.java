package com.hm.tachiaddon.animations;

import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;

/**
 * 大剑蓄力保持动作（循环，全身站桩）：0.0 → 0.6 → 1.2s 的呼吸起伏，首尾帧矩阵完全一致。
 */
public class GreatswordChargeHoldAnimation extends StaticAnimation {

    public GreatswordChargeHoldAnimation(float transitionTime,
                                         AnimationManager.AnimationAccessor<? extends StaticAnimation> accessor,
                                         AssetAccessor<? extends Armature> armature) {
        super(transitionTime, true, accessor, armature);
        this.addStateRemoveOld(EntityState.MOVEMENT_LOCKED, true);
    }
}
