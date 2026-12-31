package com.hm.tachiaddon.animations;

import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;

/**
 * 大剑蓄力阶段切换顿挫动作（一次性全身站桩，0.30s = 6 tick）。
 * 首尾帧与 {@link GreatswordChargeHoldAnimation} 首帧完全一致，自然结束后由管理器切回保持动作。
 */
public class GreatswordChargePulseAnimation extends StaticAnimation {

    public GreatswordChargePulseAnimation(float transitionTime,
                                          AnimationManager.AnimationAccessor<? extends StaticAnimation> accessor,
                                          AssetAccessor<? extends Armature> armature) {
        super(transitionTime, false, accessor, armature);
        this.addStateRemoveOld(EntityState.MOVEMENT_LOCKED, true);
    }
}
