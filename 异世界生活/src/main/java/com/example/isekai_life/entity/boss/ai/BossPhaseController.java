package com.example.isekai_life.entity.boss.ai;

import java.util.Arrays;

/**
 * 大罪 Boss 的阶段控制器：按血量百分比阈值推进阶段，并管理转阶段无敌帧与霸体等级。
 *
 * <p>阈值数组按「降序」解释：例如 {@code {0.7f, 0.4f}} 表示血量降到 70% 以下进入第 2 阶段，
 * 降到 40% 以下进入第 3 阶段。传入顺序无所谓，构造时会归一化排序。默认阈值 {@code {0.5f}}。</p>
 *
 * <p>阶段从 1 开始：满血是第 1 阶段。每次跃迁会写入短暂的转阶段无敌帧（默认 20 tick = 1 秒），
 * 由 Boss 实体在 {@code hurt} 中读取 {@link #isTransitionInvulnerable()}。</p>
 */
public final class BossPhaseController {

    /** 霸体等级：随阶段递进，供 AI / 受击硬直判定使用。 */
    public enum HyperArmorLevel {
        NONE, LIGHT, HEAVY, UNSTOPPABLE
    }

    /** 默认转阶段无敌时长（tick）：1 秒，足够播放转阶段演出又不至于拖死战斗。 */
    public static final int DEFAULT_TRANSITION_INVULNERABLE_TICKS = 20;

    /** 默认阈值：血量降到 50% 以下进入第二阶段。 */
    private static final float[] DEFAULT_THRESHOLDS = {0.5F};

    /** 降序排列、已过滤非法值的阈值。 */
    private final float[] thresholds;

    /** 每次转阶段写入的无敌时长（tick）。 */
    private final int transitionInvulnerableTicks;

    /** 当前阶段，从 1 开始。 */
    private int phase = 1;

    /** 剩余转阶段无敌帧。 */
    private int invulnerableTicks;

    public BossPhaseController() {
        this(DEFAULT_TRANSITION_INVULNERABLE_TICKS, DEFAULT_THRESHOLDS);
    }

    /** @param thresholds 血量百分比阈值（0.0~1.0），例如 {@code {0.5f}} */
    public BossPhaseController(float... thresholds) {
        this(DEFAULT_TRANSITION_INVULNERABLE_TICKS, thresholds);
    }

    /**
     * @param transitionInvulnerableTicks 每次转阶段的无敌时长（tick），负数按 0 处理
     * @param thresholds                  血量百分比阈值（0.0~1.0），空数组回退默认值
     */
    public BossPhaseController(int transitionInvulnerableTicks, float... thresholds) {
        this.transitionInvulnerableTicks = Math.max(0, transitionInvulnerableTicks);
        float[] source = (thresholds == null || thresholds.length == 0) ? DEFAULT_THRESHOLDS : thresholds;
        float[] normalized = new float[source.length];
        int count = 0;
        for (float value : source) {
            if (Float.isNaN(value)) {
                continue;
            }
            normalized[count++] = Math.max(0.0F, Math.min(1.0F, value));
        }
        if (count == 0) {
            normalized = DEFAULT_THRESHOLDS.clone();
            count = normalized.length;
        } else {
            normalized = Arrays.copyOf(normalized, count);
            Arrays.sort(normalized);
            // 需要降序：从高血量阈值到低血量阈值
            for (int left = 0, right = normalized.length - 1; left < right; left++, right--) {
                float swap = normalized[left];
                normalized[left] = normalized[right];
                normalized[right] = swap;
            }
        }
        this.thresholds = normalized;
    }

    /**
     * 用当前血量比例刷新阶段。
     *
     * @param healthPercent 血量百分比（0.0~1.0，内部会钳制）
     * @return 刷新后的阶段
     */
    public int update(float healthPercent) {
        float ratio = Float.isNaN(healthPercent) ? 0.0F : Math.max(0.0F, Math.min(1.0F, healthPercent));
        int targetPhase = 1;
        for (float threshold : thresholds) {
            if (ratio <= threshold) {
                targetPhase++;
            }
        }
        if (targetPhase > phase) {
            phase = targetPhase;
            invulnerableTicks = Math.max(invulnerableTicks, transitionInvulnerableTicks);
        }
        return phase;
    }

    /** 每 tick 调用：递减转阶段无敌帧。 */
    public void tick() {
        if (invulnerableTicks > 0) {
            invulnerableTicks--;
        }
    }

    public boolean isTransitionInvulnerable() {
        return invulnerableTicks > 0;
    }

    public int getInvulnerableTicks() {
        return invulnerableTicks;
    }

    public int getPhase() {
        return phase;
    }

    /** 最大阶段数 = 阈值数量 + 1。 */
    public int getMaxPhase() {
        return thresholds.length + 1;
    }

    /** 返回阈值副本，外部修改不影响内部状态。 */
    public float[] getThresholds() {
        return thresholds.clone();
    }

    /**
     * 当前霸体等级：1 阶段无霸体，2 阶段轻霸体，3 阶段重霸体，4 阶段及以上不可打断。
     */
    public HyperArmorLevel getHyperArmorLevel() {
        switch (Math.max(1, phase)) {
            case 1:
                return HyperArmorLevel.NONE;
            case 2:
                return HyperArmorLevel.LIGHT;
            case 3:
                return HyperArmorLevel.HEAVY;
            default:
                return HyperArmorLevel.UNSTOPPABLE;
        }
    }

    /** 读档恢复阶段（不触发无敌帧）。 */
    public void restorePhase(int phase) {
        this.phase = Math.max(1, Math.min(getMaxPhase(), phase));
    }

    /** 脱战重置：回到第 1 阶段并清空转阶段无敌帧。 */
    public void reset() {
        this.phase = 1;
        this.invulnerableTicks = 0;
    }
}
