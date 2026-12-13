package com.example.isekai_life.skill;

/**
 * Boss 过场「拉镜切入」的纯数学层——<b>零 Minecraft / Forge 导入</b>，可在任何 JVM 上直接断言。
 *
 * <h2>这层为什么必须单独拆出来</h2>
 * 相机插值一旦写进客户端的 tick / 渲染回调，就再也没法在无头环境里测了：{@code Camera} 与
 * {@code Minecraft} 都是 client-only 类，连类加载都会失败。而这里的三件事恰恰是最容易算错、
 * 也最容易被玩家一眼看穿的：
 * <ol>
 *   <li><b>缓动曲线</b>（{@link #easeOutCubic}）——线性插值在起手瞬间像被"弹"出去，收尾又像急刹；</li>
 *   <li><b>角度最短路径</b>（{@link #lerpAngleDegrees}）——从 170° 切到 -170° 只差 20°，但直接数值插值
 *       会经过 0°，镜头当场绕一圈；</li>
 *   <li><b>时长钳制</b>（{@link #clampDuration}）——外部 Boss 模组传什么数字都可能，必须收敛到安全区间。</li>
 * </ol>
 *
 * <p>断言见 {@code src/test/java/.../skill/CameraTransitionChecks.java}（同样零 MC 依赖，
 * 由 Wave 2 统一挂进 {@code SelfCheck}）。</p>
 */
public final class CameraTransitionMath {

    /**
     * 标准拉镜时长：20 tick = 1.0s。
     *
     * <p>为什么是 1 秒：过场镜头短于 0.8s（16 tick）时玩家分不清"镜头动了"还是"我甩了一下鼠标"，
     * 长于 1.2s（24 tick）又会压掉 Epic Fight 起手动作的前摇，显得拖沓。
     * {@link #MIN_TICKS} / {@link #MAX_TICKS} 就取这个区间的两端。</p>
     */
    public static final int STANDARD_TICKS = 20;

    /** 拉镜时长下界（0.8s）：再短就退化成"瞬移镜头"。 */
    public static final int MIN_TICKS = 16;

    /** 拉镜时长上界（1.2s）：再长会盖住战斗动作。 */
    public static final int MAX_TICKS = 24;

    /**
     * 快速收镜时长：8 tick = 0.4s。
     *
     * <p>玩家在过场中按 ESC 表示"我看够了，快把控制权还我"。这时不能直接跳到终点——
     * 一帧内把相机从远处拽回原位会让人晕；也不能继续慢慢拉。0.4s 是"能明显看懂在收，
     * 又不会让玩家觉得被卡住"的长度。</p>
     */
    public static final int SKIP_TICKS = 8;

    /**
     * 切回控制后的伤害保护窗：10 tick = 0.5s。
     *
     * <p>镜头刚交还时玩家还在重新定位鼠标，这半秒里挨一发满伤害是最典型的"过场被偷袭"体验。
     * 由服务端的 {@code BossCutsceneBridge} 消费，这里只给出统一的时长口径。</p>
     */
    public static final int PROTECTION_TICKS = 10;

    private CameraTransitionMath() {
    }

    /**
     * 三次缓出：{@code 1 - (1 - t)^3}。
     *
     * <p>选缓出而不是缓入缓出：拉镜是"被带着走"的过程，一开始就跟上节奏、最后稳稳落位最自然；
     * 缓入会让前 0.3s 几乎没动静，玩家会以为镜头没生效又去甩鼠标。</p>
     *
     * @param t 归一化进度，会被钳制到 {@code [0.0, 1.0]}（渲染的 partialTick 会让它偶尔越界一点点）
     * @return 缓动后的进度，恒在 {@code [0.0, 1.0]}
     */
    public static double easeOutCubic(double t) {
        double clamped = clamp(t, 0.0D, 1.0D);
        return 1.0D - Math.pow(1.0D - clamped, 3.0D);
    }

    /**
     * 用 {@link #easeOutCubic} 做缓动的线性插值。
     *
     * <p>注意 {@code t = 0.5} 时结果<b>不是</b>中点：三次缓出在中位点已经是 0.875，
     * 所以一秒钟的拉镜前三成时间就走完了七成路程——这正是"跟手"的来源。</p>
     */
    public static double lerp(double start, double end, double t) {
        double eased = easeOutCubic(t);
        return start + (end - start) * eased;
    }

    /**
     * 角度插值：先取最短弧，再缓动。
     *
     * <p>直接对角度做数值插值会在跨越 ±180° 时绕远路（170° → -170° 走近道只差 20°，
     * 但数值上差 -340°，插值结果会从 170 一路转到 0 再转到 -170，镜头"疯转一圈"）。
     * 这里用 {@code wrapDegrees(end - start)} 把增量压回 {@code [-180, 180)}，只走最短弧。</p>
     *
     * @return 插值结果。<b>返回值可能落在 {@code [-180, 180)} 之外</b>（例如 170 与 -170 之间取到 190），
     *         这对 MC 的 yaw 是无害的——{@code Camera} 内部接受任意 yaw，视觉等价于 -170。
     *         需要规范值时再套一次 {@link #wrapDegrees}。
     */
    public static float lerpAngleDegrees(float startDeg, float endDeg, double t) {
        float delta = wrapDegrees(endDeg - startDeg);
        return startDeg + delta * (float) easeOutCubic(t);
    }

    /**
     * 与 {@code net.minecraft.util.Mth.wrapDegrees} 等价的纯 Java 实现，结果恒在 {@code [-180, 180)}。
     *
     * <p>逐行对齐原版实现（{@code %= 360} 后单边修正），所以边界值也一致：
     * 输入 180 得 -180、输入 -180 得 -180、输入 540 得 -180。</p>
     *
     * <p>⚠ 与原版一致地<b>不处理 NaN / Infinity</b>：{@code NaN % 360 == NaN} 会原样透传。
     * 调用方拿到的角度来自服务端封包（{@code writeFloat} 不会写出 NaN，除非调用方自己算坏），
     * 所以这里不额外加分支——多一个分支就多一处与原版行为不一致的可能。</p>
     */
    public static float wrapDegrees(float deg) {
        float wrapped = deg % 360.0F;
        if (wrapped >= 180.0F) {
            wrapped -= 360.0F;
        }
        if (wrapped < -180.0F) {
            wrapped += 360.0F;
        }
        return wrapped;
    }

    /**
     * 把外部传进来的时长收敛到安全区间。
     *
     * @param ticks   期望时长（tick）
     * @param skipped 是否处于"玩家要求快速收镜"状态；为 true 时直接返回 {@link #SKIP_TICKS}，
     *                <b>忽略 ticks</b>——跳过是玩家的明确意图，不该被最短时长 16 tick 又抬回去
     * @return 实际使用的时长
     */
    public static int clampDuration(int ticks, boolean skipped) {
        if (skipped) {
            return SKIP_TICKS;
        }
        return Math.max(MIN_TICKS, Math.min(MAX_TICKS, ticks));
    }

    private static double clamp(double value, double min, double max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }
}
