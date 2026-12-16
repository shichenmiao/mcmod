package com.example.isekai_life.entity.boss.ai;

/**
 * 大罪 Boss 的动作状态机：维护当前状态、动作子 ID、已经历 tick 与总时长 tick。
 *
 * <p>{@link BossState#STAGGERED} 与 {@link BossState#EXECUTION_LOCK} 是锁定态：未走完之前
 * 普通 {@link #transition} 一律拒绝，只有 {@link #forceInterrupt} 能打断。走完后自动解锁。</p>
 */
public final class BossActionStateMachine {

    public enum BossState {
        IDLE,
        CHASE,
        TELEGRAPH_WINDUP,
        ACTIVE_STRIKE,
        RECOVERY,
        STAGGERED,
        EXECUTION_LOCK
    }

    private BossState state = BossState.IDLE;
    private String actionId = "";
    private int elapsedTicks;
    private int totalTicks;

    /**
     * 正常切换状态。处于锁定态且尚未结束时返回 false 并保持原状态。
     *
     * @return 是否切换成功
     */
    public boolean transition(BossState nextState, String actionId, int totalTicks) {
        if (nextState == null) {
            return false;
        }
        if (isLocked()) {
            return false;
        }
        apply(nextState, actionId, totalTicks);
        return true;
    }

    /** 强制打断并切换到指定状态（无视锁定态）。 */
    public void forceInterrupt(BossState nextState, String actionId, int totalTicks) {
        if (nextState == null) {
            return;
        }
        apply(nextState, actionId, totalTicks);
    }

    private void apply(BossState nextState, String actionId, int totalTicks) {
        this.state = nextState;
        this.actionId = actionId == null ? "" : actionId;
        this.elapsedTicks = 0;
        this.totalTicks = Math.max(0, totalTicks);
    }

    /**
     * 推进一 tick。
     *
     * @return 当前状态是否已走完（totalTicks > 0 且 elapsedTicks >= totalTicks）
     */
    public boolean tick() {
        if (elapsedTicks < totalTicks) {
            elapsedTicks++;
        }
        return totalTicks > 0 && elapsedTicks >= totalTicks;
    }

    /** 当前动作进度，恒在 [0, 1]；总时长 <= 0 时视为已完成返回 1。 */
    public float progress() {
        if (totalTicks <= 0) {
            return 1.0F;
        }
        float raw = elapsedTicks / (float) totalTicks;
        return Math.max(0.0F, Math.min(1.0F, raw));
    }

    /** 是否处于不可被普通 transition 打断的锁定态。 */
    public boolean isLocked() {
        if (state != BossState.STAGGERED && state != BossState.EXECUTION_LOCK) {
            return false;
        }
        return !isDone();
    }

    public boolean isDone() {
        return elapsedTicks >= totalTicks;
    }

    public boolean is(BossState expected) {
        return state == expected;
    }

    public BossState getState() {
        return state;
    }

    public String getActionId() {
        return actionId;
    }

    public int getElapsedTicks() {
        return elapsedTicks;
    }

    public int getTotalTicks() {
        return totalTicks;
    }
}
