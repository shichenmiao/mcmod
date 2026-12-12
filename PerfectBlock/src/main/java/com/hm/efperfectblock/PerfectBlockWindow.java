package com.hm.efperfectblock;

/**
 * 判定窗口的纯逻辑（不依赖 Minecraft / Epic Fight 的任何类型）。
 *
 * <p>单独抽出来的原因：窗口边界是最容易写错一位的地方（是否包含起点、是否包含终点），
 * 抽成纯函数后可以用一个普通 main 方法反复跑边界用例，不需要开游戏。</p>
 */
public final class PerfectBlockWindow {
    /** Minecraft 固定 20 tick / 秒。 */
    public static final int TICKS_PER_SECOND = 20;

    /**
     * WOM「反击」判定用的固定阈值（{@code LAST_ACTIVE > 8} 才算完美招架）。
     *
     * <p>原版 WOM 用的是 20 / 10，窗口 = 20-10 = 10 tick。我们把它改成 {@code 阈值 + 窗口}：
     * 阈值固定 8，arm 值 = 8 + 本模组窗口，于是两者永远一致（见 {@code MixinCounterAttack}）。</p>
     */
    public static final int WOM_PARRY_THRESHOLD = 8;

    private PerfectBlockWindow() {
    }

    /**
     * WOM CounterAttack 的 arm 倒计时。
     *
     * <p>WOM 的判定是 {@code LAST_ACTIVE > 阈值}，所以「arm 值 - 阈值」就是实际的招架窗口 tick 数。
     * 传 {@code windowTicks = 8}（0.4 s）时返回 16 → 16-8 = 8 tick，与 EFN（数据包改 8）和本模组一致。</p>
     */
    public static int womCounterArmTicks(int windowTicks) {
        return WOM_PARRY_THRESHOLD + Math.max(0, windowTicks);
    }

    /**
     * 判断「受击 tick」是否落在「姿态起点」之后的窗口内。
     *
     * <p><b>半开区间</b> {@code 0 <= elapsed < windowTicks}：窗口 8 tick 覆盖第 0..7 tick 共 8 个 tick。</p>
     *
     * <p>为什么不是闭区间：Epic Fight 生态里另外两套招架都是这个语义——
     * EFN 是 {@code timeSinceLastActive < parry_window}（不含端点），
     * WOM 是 {@code LAST_ACTIVE > 阈值}（arm 值减阈值 = 窗口 tick 数）。
     * 用闭区间会让本模组比它们多覆盖一个 tick（9 vs 8 / 7），三套就谈不上「同一个窗口」。</p>
     *
     * @param hitTick        受击发生的世界 tick（玩家 tickCount）
     * @param guardStartTick 进入防御/闪避姿态的 tick；小于 0 表示当前不在该姿态
     * @param windowTicks    窗口长度（tick），0.4 秒 = 8
     */
    public static boolean isWithinWindow(int hitTick, int guardStartTick, int windowTicks) {
        if (guardStartTick < 0 || windowTicks <= 0) {
            return false;
        }

        int elapsed = hitTick - guardStartTick;
        return elapsed >= 0 && elapsed < windowTicks;
    }

    /**
     * 秒 → tick（四舍五入）。
     *
     * <p>0.4 s × 20 = 8.0 → 8；若用向下取整，0.41 s 会变成 8 而 0.38 s 变成 7，
     * 玩家在「0.4 秒」这个口径上会感觉手感忽长忽短，所以这里四舍五入。</p>
     */
    public static int secondsToTicks(double seconds) {
        if (seconds <= 0.0D) {
            return 0;
        }

        return (int) Math.round(seconds * TICKS_PER_SECOND);
    }
}
