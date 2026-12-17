package com.example.isekai_life.compat.epicfight;

import com.example.isekai_life.entity.boss.WrathBlacksmithBossEntity;
import com.example.isekai_life.entity.boss.ai.BossActionStateMachine.BossState;
import net.minecraftforge.event.entity.living.LivingEvent;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;
import yesman.epicfight.world.damagesource.StunType;

/** Animation adapter only: M1 retains navigation, hit timing, posture and loot. */
public final class WrathBossPatch extends MobPatch<WrathBlacksmithBossEntity> {
    private BossState previous;
    private String previousAction = "";
    @Override protected void initAI() { /* Preserve all existing boss goals. */ }
    @Override protected void initAnimator(Animator animator) {
        animator.addLivingAnimation(LivingMotions.IDLE, SinBossAnimations.IDLE);
        animator.addLivingAnimation(LivingMotions.WALK, SinBossAnimations.WALK);
    }
    @Override public void updateMotion(boolean considerInaction) { commonMobUpdateMotion(considerInaction); }
    @Override public AnimationAccessor<StaticAnimation> getHitAnimation(StunType type) { return SinBossAnimations.STAGGER; }
    @Override public boolean applyStun(StunType type, float duration) { return false; }
    @Override protected void serverTick(LivingEvent.LivingTickEvent event) {
        super.serverTick(event);
        var machine = original.getStateMachine();
        BossState state = machine.getState();
        String action = machine.getActionId();
        if (state != previous || !action.equals(previousAction)) {
            AnimationAccessor<StaticAnimation> clip = null;
            if (state == BossState.STAGGERED) clip = SinBossAnimations.STAGGER;
            else if (state == BossState.TELEGRAPH_WINDUP) {
                clip = switch (action) {
                    case WrathBlacksmithBossEntity.STATE_HEAVY_SWEEP -> SinBossAnimations.SWEEP;
                    case WrathBlacksmithBossEntity.STATE_SWORD_PLANT_MAGMA -> SinBossAnimations.PLANT;
                    case WrathBlacksmithBossEntity.STATE_OVERHEAD_CLEAVE -> SinBossAnimations.CLEAVE;
                    default -> null;
                };
            }
            if (clip != null) playAnimationSynchronized(clip, 0.0F);
            previous = state;
            previousAction = action;
        }
    }
}
