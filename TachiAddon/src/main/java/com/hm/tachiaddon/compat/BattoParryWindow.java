package com.hm.tachiaddon.compat;

/**
 * 拔刀斩格挡判定的纯逻辑层（零 Minecraft 依赖，可被 {@code tools/BattoParrySelfTest} 直接断言）。
 *
 * <h3>两个时间点</h3>
 * <p>格挡窗口 = <b>拔刀斩动画全程</b>（由调用方用「此刻是否在播 BATTOJUTSU」把住，本类不重复判定）；
 * 完美窗口 = 起手后的前 N tick（N 由 {@link PerfectBlockBridge#windowTicks()} 从 efperfectblock 的配置读，
 * 默认 8 tick = 0.4 秒）。所以 {@link #tierAt} 只看「有没有越过完美窗口」。</p>
 *
 * <h3>两档互斥</h3>
 * <p>普通格挡 1.2 倍、完美格挡 1.5 倍，同一击只留一档；合并规则是「完美吞掉普通」而不是「取大值」。</p>
 */
public final class BattoParryWindow {

    /** 普通格挡（拔刀斩自带格挡生效）的伤害倍率 */
    public static final float NORMAL_MULTIPLIER = 1.2F;
    /** 完美格挡（PerfectBlock 判为完美）的伤害倍率 */
    public static final float PERFECT_MULTIPLIER = 1.5F;
    /** 没装 efperfectblock 时的兜底窗口：0.4 秒 = 8 tick，与对方默认配置一致 */
    public static final int DEFAULT_WINDOW_TICKS = 8;

    /** 判定档位。 */
    public enum Tier {
        NORMAL,
        PERFECT
    }

    private BattoParryWindow() {
    }

    /** 受击 tick 是否落在窗口内；窗口 <= 0 视为关闭，elapsed < 0 视为不在动作中。 */
    public static boolean isWithinWindow(int elapsedTicks, int windowTicks) {
        if (windowTicks <= 0 || elapsedTicks < 0) {
            return false;
        }
        return elapsedTicks < windowTicks;
    }

    /**
     * 按起手后的 tick 数定档：前 {@code perfectTicks} 内算完美，之后到动画结束都算普通。
     *
     * <p>调用方必须保证 {@code elapsedTicks >= 0}（即此刻正在播拔刀斩）；{@code perfectTicks <= 0}
     * 等于关掉完美档，一律按普通处理。</p>
     */
    public static Tier tierAt(int elapsedTicks, int perfectTicks) {
        return isWithinWindow(elapsedTicks, perfectTicks) ? Tier.PERFECT : Tier.NORMAL;
    }

    /** 档位对应的伤害倍率。 */
    public static float multiplier(Tier tier) {
        return tier == Tier.PERFECT ? PERFECT_MULTIPLIER : NORMAL_MULTIPLIER;
    }

    /**
     * 合并同一击上的两档：完美优先、普通不降级。
     *
     * <p>普通格挡可能先到（本模组取消伤害时立刻记），完美信号随后到（PerfectBlock 在
     * {@code TAKE_DAMAGE_EVENT_ATTACK} 的 -1 档发出），所以合并必须幂等且只升不降。</p>
     */
    public static Tier merge(Tier current, Tier incoming) {
        if (current == Tier.PERFECT || incoming == Tier.PERFECT) {
            return Tier.PERFECT;
        }
        return Tier.NORMAL;
    }

    /** 动画已播秒数 → 已过 tick；{@code < 0} 表示不在动作中。20 tick/秒，向下取整。 */
    public static int ticksOf(float seconds) {
        if (seconds < 0.0F) {
            return -1;
        }
        return (int) Math.floor(seconds * 20.0F + 1.0E-4F);
    }
}
