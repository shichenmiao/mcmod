package com.example.isekai_life.compat.epicfight;

import com.example.isekai_life.entity.boss.WrathBlacksmithBossEntity;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.types.StaticAnimation;

/** Animation adapter only: M1 retains navigation, hit timing, posture and loot. */
public final class WrathBossPatch extends AbstractSinBossPatch<WrathBlacksmithBossEntity> {
    @Override
    protected AnimationAccessor<StaticAnimation> getIdleAnimation() {
        return SinBossAnimations.IDLE;
    }

    @Override
    protected AnimationAccessor<StaticAnimation> getWalkAnimation() {
        return SinBossAnimations.WALK;
    }

    @Override
    protected AnimationAccessor<StaticAnimation> getStaggerAnimation() {
        return SinBossAnimations.STAGGER;
    }

    @Override
    protected AnimationAccessor<StaticAnimation> resolveWindupAnimation(String actionId) {
        return switch (actionId) {
            case WrathBlacksmithBossEntity.STATE_HEAVY_SWEEP -> SinBossAnimations.SWEEP;
            case WrathBlacksmithBossEntity.STATE_SWORD_PLANT_MAGMA -> SinBossAnimations.PLANT;
            case WrathBlacksmithBossEntity.STATE_OVERHEAD_CLEAVE -> SinBossAnimations.CLEAVE;
            default -> null;
        };
    }
}
