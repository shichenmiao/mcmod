package com.hm.tachiaddon.animations;

import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;

/**
 * 纳刀动作：整个动画期间锁住移动/转身/行动。
 *
 * <p>用 {@code addStateRemoveOld} 而不是每 tick 清速度——这是 Epic Fight 自己的状态机，
 * 能把"不能移动"同时作用于移动、转身和攻击入口，且客户端表现与服务端判定一致。</p>
 */
public class SheathAnimation extends StaticAnimation {

    public SheathAnimation(float transitionTime,
                           AnimationManager.AnimationAccessor<? extends StaticAnimation> accessor,
                           AssetAccessor<? extends Armature> armature) {
        super(transitionTime, false, accessor, armature);
        // 纳刀期间：不能移动、不能转身、不能行动、不能普攻
        this.addStateRemoveOld(EntityState.MOVEMENT_LOCKED, true);
        this.addStateRemoveOld(EntityState.TURNING_LOCKED, true);
        this.addStateRemoveOld(EntityState.INACTION, true);
        this.addStateRemoveOld(EntityState.CAN_BASIC_ATTACK, false);
    }
}
