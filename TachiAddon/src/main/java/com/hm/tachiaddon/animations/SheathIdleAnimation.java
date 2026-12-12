package com.hm.tachiaddon.animations;

import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.types.EntityState;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;

/**
 * 纳刀待机：循环播放，并在整个过程中**锁住移动**。
 *
 * <p><b>为什么需要单独一个类</b>：之前 {@code SHEATH_IDLE} 是裸的
 * {@code new StaticAnimation(true, accessor, Armatures.BIPED)}，EntityState 全默认，
 * 于是玩家一按方向键，Epic Fight 的 living motion 就会把纳刀姿态顶成走/跑动画，
 * 看起来像"一移动就解除纳刀"。</p>
 *
 * <p>{@code MOVEMENT_LOCKED} 是 Epic Fight 自己的状态机字段：置位后
 * {@code ServerPlayerPatch} 每 tick 会把玩家速度清零（位移不生效），动画选择也不会切到走路，
 * 因此纳刀姿态与逻辑节点都能保持住，再按侧键仍能正常站起。</p>
 *
 * <p><b>刻意不锁 {@code CAN_BASIC_ATTACK}</b>：拔刀斩要走连招包，
 * 而 {@code ComboBasicAttack.isExecutableState()} 正好检查 {@code entityState.canBasicAttack()}，
 * 锁了它拔刀斩就再也放不出来。</p>
 */
public class SheathIdleAnimation extends StaticAnimation {

    public SheathIdleAnimation(float transitionTime,
                               AnimationManager.AnimationAccessor<? extends StaticAnimation> accessor,
                               AssetAccessor<? extends Armature> armature) {
        // isRepeat = true：纳刀待机要一直循环，才能在连招节点上"停住"
        super(transitionTime, true, accessor, armature);
        this.addStateRemoveOld(EntityState.MOVEMENT_LOCKED, true);
        // 只锁移动；不锁 CAN_BASIC_ATTACK（否则拔刀斩的 isExecutableState 过不了）
    }
}
