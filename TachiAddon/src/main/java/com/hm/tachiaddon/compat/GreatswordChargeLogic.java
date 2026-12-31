package com.hm.tachiaddon.compat;

/**
 * 大剑蓄力斩的纯逻辑层（零 Minecraft 依赖，可被 {@code tools/GreatswordChargeSelfTest} 直接断言）。
 *
 * <h3>蓄力阶段</h3>
 * <ul>
 *   <li>按住不足 {@link #CHARGE_START_TICKS}（4 tick = 0.20s）保留普攻；</li>
 *   <li>0..14 tick → 一蓄；15..29 tick → 二蓄；30 tick 起 → 三蓄。</li>
 * </ul>
 *
 * <h3>招架升阶</h3>
 * <p>蓄力斩播放期间成功招架会把本次斩击的「有效阶位」提高：普通招架 +1、完美招架 +2，只升不降、
 * 不叠加。阶位 1..5 严格对应倍率 1.2 / 1.4 / 1.6 / 1.8 / 2.0 倍。</p>
 */
public final class GreatswordChargeLogic {

    /** 按住左键达到该 tick 数（4t = 0.20s）才进入一蓄；短按保留普攻。 */
    public static final int CHARGE_START_TICKS = 4;
    /** 二蓄门槛：15t = 0.75s。 */
    public static final int STAGE_2_TICKS = 15;
    /** 三蓄门槛：30t = 1.50s。 */
    public static final int STAGE_3_TICKS = 30;

    /** 有效阶位 1..5 对应的倍率（字面量返回，保证严格相等）。 */
    private static final float[] MULTIPLIERS = {1.2F, 1.4F, 1.6F, 1.8F, 2.0F};

    /** 蓄力斩期间招架结果；{@code bonus} 为升阶加成：NONE=0 / NORMAL=1 / PERFECT=2。 */
    public enum ParryResult {
        NONE(0),
        NORMAL(1),
        PERFECT(2);

        private final int bonus;

        ParryResult(int bonus) {
            this.bonus = bonus;
        }

        public int bonus() {
            return this.bonus;
        }
    }

    private GreatswordChargeLogic() {
    }

    /**
     * 已蓄 tick 数 → 阶段：{@code <0 -> 0}，{@code 0..14 -> 1}，{@code 15..29 -> 2}，{@code >=30 -> 3}。
     */
    public static int stageForTicks(int chargeTicks) {
        if (chargeTicks < 0) {
            return 0;
        }
        if (chargeTicks < STAGE_2_TICKS) {
            return 1;
        }
        if (chargeTicks < STAGE_3_TICKS) {
            return 2;
        }
        return 3;
    }

    /**
     * 有效阶位：阶段钳制在 1..3（{@code <=0} 返回 0），加上招架加成（0/1/2），封顶 5。
     * {@code parry == null} 按 {@link ParryResult#NONE} 处理。
     */
    public static int effectiveLevel(int chargeStage, ParryResult parry) {
        if (chargeStage <= 0) {
            return 0;
        }
        int stage = Math.max(1, Math.min(3, chargeStage));
        int bonus = parry == null ? 0 : parry.bonus;
        return Math.min(5, stage + bonus);
    }

    /**
     * 本次蓄力斩的伤害倍率：阶段 {@code <=0} 返回 1.0F，否则按有效阶位严格返回
     * 1.2F / 1.4F / 1.6F / 1.8F / 2.0F 之一。
     */
    public static float multiplier(int chargeStage, ParryResult parry) {
        if (chargeStage <= 0) {
            return 1.0F;
        }
        int level = effectiveLevel(chargeStage, parry);
        if (level <= 0) {
            return 1.0F;
        }
        if (level > MULTIPLIERS.length) {
            level = MULTIPLIERS.length;
        }
        return MULTIPLIERS[level - 1];
    }

    /**
     * 合并两次招架结果：完美优先、只升不降、不叠加。
     * {@code null} 按 {@link ParryResult#NONE} 处理。
     */
    public static ParryResult mergeParry(ParryResult current, ParryResult incoming) {
        ParryResult first = current == null ? ParryResult.NONE : current;
        ParryResult second = incoming == null ? ParryResult.NONE : incoming;
        return first.bonus >= second.bonus ? first : second;
    }

    /** 蓄力斩空中慢放镜头拉近倍率：起跳滞空段（0.28s~0.78s）平滑拉近至 0.76x，砸地瞬间（1.00s）外弹至 1.06x，收势（1.33s）恢复 1.00x。 */
    public static double slashFovMultiplier(float elapsedSec) {
        if (Float.isNaN(elapsedSec) || elapsedSec <= 0.28F || elapsedSec >= 1.33F) {
            return 1.0D;
        }
        if (elapsedSec < 0.78F) {
            double u = smoothstep((elapsedSec - 0.28D) / (0.78D - 0.28D));
            return 1.0D + (0.76D - 1.0D) * u;
        }
        if (elapsedSec < 1.00F) {
            double u = smoothstep((elapsedSec - 0.78D) / (1.00D - 0.78D));
            return 0.76D + (1.06D - 0.76D) * u;
        }
        double u = smoothstep((elapsedSec - 1.00D) / (1.33D - 1.00D));
        return 1.06D + (1.0D - 1.06D) * u;
    }

    private static double smoothstep(double t) {
        double c = Math.max(0.0D, Math.min(1.0D, t));
        return c * c * (3.0D - 2.0D * c);
    }
}
