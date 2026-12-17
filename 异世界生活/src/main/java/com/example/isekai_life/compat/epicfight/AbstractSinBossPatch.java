package com.example.isekai_life.compat.epicfight;

import com.example.isekai_life.entity.boss.AbstractSinBossEntity;
import com.example.isekai_life.entity.boss.ai.BossActionStateMachine.BossState;
import net.minecraftforge.event.entity.living.LivingEvent;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.Animator;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.entitypatch.MobPatch;
import yesman.epicfight.world.damagesource.StunType;

/**
 * 大罪 Boss 的 Epic Fight 动画适配基类。
 *
 * <p>仅负责表现层：把 {@link AbstractSinBossEntity} 的状态机映射为 EF 动画。
 * 导航、命中时序、架势条（姿态）与掉落仍由大罪 Boss 底座统一处理。</p>
 */
public abstract class AbstractSinBossPatch<T extends AbstractSinBossEntity> extends MobPatch<T> {
    private BossState previous;
    private String previousAction = "";

    /** 动作切换时的过渡时长（秒），避免从待机/行走切到技能时出现硬切。 */
    protected float getTransitionTime() {
        return 0.12F;
    }

    @Override
    protected void initAI() {
        /* 保留大罪 Boss 原有 AI 与状态机 */
    }

    @Override
    protected void initAnimator(Animator animator) {
        animator.addLivingAnimation(LivingMotions.IDLE, getIdleAnimation());
        animator.addLivingAnimation(LivingMotions.WALK, getWalkAnimation());
    }

    @Override
    public void updateMotion(boolean considerInaction) {
        commonMobUpdateMotion(considerInaction);
    }

    @Override
    public AnimationAccessor<StaticAnimation> getHitAnimation(StunType type) {
        return getStaggerAnimation();
    }

    @Override
    public boolean applyStun(StunType type, float duration) {
        // 硬直由大罪 Boss 底座架势条统一控制，EF 不介入。
        return false;
    }

    @Override
    protected void serverTick(LivingEvent.LivingTickEvent event) {
        super.serverTick(event);
        var machine = original.getStateMachine();
        BossState state = machine.getState();
        String action = machine.getActionId();
        if (state != previous || !action.equals(previousAction)) {
            AnimationAccessor<StaticAnimation> clip = null;
            if (state == BossState.STAGGERED) {
                clip = getStaggerAnimation();
            } else if (state == BossState.TELEGRAPH_WINDUP) {
                clip = resolveWindupAnimation(action);
            }
            if (clip != null) {
                playAnimationSynchronized(clip, getTransitionTime());
            }
            previous = state;
            previousAction = action;
        }
    }

    protected abstract AnimationAccessor<StaticAnimation> getIdleAnimation();

    protected abstract AnimationAccessor<StaticAnimation> getWalkAnimation();

    protected abstract AnimationAccessor<StaticAnimation> getStaggerAnimation();

    protected abstract AnimationAccessor<StaticAnimation> resolveWindupAnimation(String actionId);
}
