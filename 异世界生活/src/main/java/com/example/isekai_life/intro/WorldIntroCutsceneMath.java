package com.example.isekai_life.intro;

/**
 * 「首次进入世界的苏醒过场」纯数学时间轴。零 Minecraft / Forge 依赖，供自检直接断言；
 * 客户端渲染层只消费 {@link FrameState}，不重复写曲线。
 *
 * <h2>112 tick 分镜</h2>
 * <ul>
 *   <li>0~16：黑屏缓冲，眼睑全闭；</li>
 *   <li>16~36：睁眼带一次眨眼——先睁到 65%（23 tick，闭合度 0.35），眯回只剩 35%（27 tick，
 *       闭合度 0.65），再完全睁开（36 tick）；</li>
 *   <li>36~66：环顾——36~46 左看 (-50°, -4°)，停到 50；50~64 转向右 (+52°, +2°)，停到 66；</li>
 *   <li>66~96：低头看自己并抬起双手——yaw 在 82 tick 回 0，pitch 在 86 tick 压到 +40，
 *       handsLift 在 84 tick 抬满，handsInspect 在 92 tick 端详到位；</li>
 *   <li>96~112：抬头回正（pitch 40→0）、双手放下并收 inspect、hudAlpha 0→1，终点精确归零。</li>
 * </ul>
 *
 * <p>约定：{@code eyelidClosed} 1=全闭、0=全开；pitch 正值=低头。渲染端采样
 * {@code elapsedTicks + partialTick} 获得连续帧；终点由 {@code tick >= TOTAL_TICKS} 的早返回钉死，
 * 避免浮点误差留下残值。</p>
 */
public final class WorldIntroCutsceneMath {

    /** 过场总时长（tick）：5.6 秒。 */
    public static final int TOTAL_TICKS = 112;
    /** ESC 跳过后的平滑收镜时长（tick）：0.4 秒。 */
    public static final int SKIP_TICKS = 8;
    /** 过场开始时的服务端伤害保护窗（tick）：7 秒。 */
    public static final int PROTECTION_TICKS = 140;

    // ---- 眼睑分段（tick）----
    private static final double EYES_START = 16.0D;
    private static final double EYES_FIRST_OPEN_END = 23.0D;
    private static final double EYES_BLINK_END = 27.0D;
    private static final double EYES_FULL_OPEN_END = 36.0D;
    /** 打开到 65% 时眼睑的闭合度。 */
    private static final float EYELID_AT_65_OPEN = 0.35F;
    /** 眯回只剩 35% 睁开时眼睑的闭合度。 */
    private static final float EYELID_AT_35_OPEN = 0.65F;

    // ---- 环顾分段（tick）----
    private static final double LOOK_START = 36.0D;
    private static final double LOOK_LEFT_END = 46.0D;
    private static final double LOOK_LEFT_HOLD_END = 50.0D;
    private static final double LOOK_RIGHT_END = 64.0D;
    private static final double LOOK_RIGHT_HOLD_END = 66.0D;
    private static final float LOOK_LEFT_YAW = -50.0F;
    private static final float LOOK_LEFT_PITCH = -4.0F;
    private static final float LOOK_RIGHT_YAW = 52.0F;
    private static final float LOOK_RIGHT_PITCH = 2.0F;

    // ---- 低头看手 / 回正（tick）----
    private static final double SELF_LOOK_START = 66.0D;
    private static final double SELF_YAW_CENTER_END = 82.0D;
    private static final double SELF_PITCH_DOWN_END = 86.0D;
    private static final double HANDS_LIFT_END = 84.0D;
    private static final double HANDS_INSPECT_START = 78.0D;
    private static final double HANDS_INSPECT_END = 92.0D;
    private static final double RETURN_START = 96.0D;
    private static final double RETURN_END = TOTAL_TICKS;
    private static final float LOOK_DOWN_PITCH = 40.0F;

    /** 呼吸相位的一整圈 tick 长度：2.2 秒一次，接近放松时的呼吸。 */
    private static final double BREATH_PERIOD_TICKS = 44.0D;

    private WorldIntroCutsceneMath() {
    }

    /**
     * 单帧采样结果。
     *
     * @param eyelidClosed 眼睑闭合度，1=全黑，0=完全睁开
     * @param yawOffset    镜头 yaw 相对起始朝向的偏移（度）
     * @param pitchOffset  镜头 pitch（度，正=低头）
     * @param handsLift    双手抬起程度，0=屏幕下方，1=视野中下
     * @param handsInspect 双手端详/内翻程度，0=自然，1=到位
     * @param breathPhase  呼吸相位（弧度），用于镜头轻微 roll 与双手起伏
     * @param hudAlpha     原版 HUD 显隐 alpha，0=隐藏，1=完全显示
     */
    public record FrameState(
            float eyelidClosed,
            float yawOffset,
            float pitchOffset,
            float handsLift,
            float handsInspect,
            float breathPhase,
            float hudAlpha) {
    }

    /**
     * 采样任意 tick（允许小数，渲染用 {@code elapsedTicks + partialTick}）。
     *
     * <p>tick &lt;= 0：全黑闭眼且所有偏移为 0；tick &gt;= {@link #TOTAL_TICKS}：眼睑/偏移/抬手/端详
     * 精确归零，HUD 完全显示。</p>
     */
    public static FrameState sample(double tick) {
        if (tick <= 0.0D) {
            return new FrameState(1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        }
        if (tick >= TOTAL_TICKS) {
            return new FrameState(0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F);
        }

        float eyelidClosed = eyelidClosed(tick);
        float yawOffset = yawOffset(tick);
        float pitchOffset = pitchOffset(tick);
        float handsLift = handsLift(tick);
        float handsInspect = handsInspect(tick);
        float hudAlpha = hudAlpha(tick);
        // 呼吸相位随整条时间轴单调推进；振幅衰减由渲染层按 (1 - hudAlpha) 平滑收敛到 0。
        float breathPhase = (float) (tick * (Math.PI * 2.0D) / BREATH_PERIOD_TICKS);

        return new FrameState(eyelidClosed, yawOffset, pitchOffset, handsLift, handsInspect,
                breathPhase, hudAlpha);
    }

    // ------------------------------------------------------------------
    // 各通道曲线
    // ------------------------------------------------------------------

    private static float eyelidClosed(double tick) {
        if (tick < EYES_START) {
            return 1.0F;
        }
        if (tick < EYES_FIRST_OPEN_END) {
            return (float) mix(1.0D, EYELID_AT_65_OPEN,
                    smoothstep(EYES_START, EYES_FIRST_OPEN_END, tick));
        }
        if (tick < EYES_BLINK_END) {
            return (float) mix(EYELID_AT_65_OPEN, EYELID_AT_35_OPEN,
                    smoothstep(EYES_FIRST_OPEN_END, EYES_BLINK_END, tick));
        }
        if (tick < EYES_FULL_OPEN_END) {
            return (float) mix(EYELID_AT_35_OPEN, 0.0D,
                    smoothstep(EYES_BLINK_END, EYES_FULL_OPEN_END, tick));
        }
        return 0.0F;
    }

    private static float yawOffset(double tick) {
        if (tick < LOOK_START) {
            return 0.0F;
        }
        if (tick < LOOK_LEFT_END) {
            return (float) mix(0.0D, LOOK_LEFT_YAW,
                    easeInOutCubic(progress(tick, LOOK_START, LOOK_LEFT_END)));
        }
        if (tick < LOOK_LEFT_HOLD_END) {
            return LOOK_LEFT_YAW;
        }
        if (tick < LOOK_RIGHT_END) {
            return (float) mix(LOOK_LEFT_YAW, LOOK_RIGHT_YAW,
                    easeInOutCubic(progress(tick, LOOK_LEFT_HOLD_END, LOOK_RIGHT_END)));
        }
        if (tick < LOOK_RIGHT_HOLD_END) {
            return LOOK_RIGHT_YAW;
        }
        if (tick < RETURN_START) {
            return (float) mix(LOOK_RIGHT_YAW, 0.0D,
                    easeInOutCubic(progress(tick, SELF_LOOK_START, SELF_YAW_CENTER_END)));
        }
        return 0.0F;
    }

    private static float pitchOffset(double tick) {
        if (tick < LOOK_START) {
            return 0.0F;
        }
        if (tick < LOOK_LEFT_END) {
            return (float) mix(0.0D, LOOK_LEFT_PITCH,
                    easeInOutCubic(progress(tick, LOOK_START, LOOK_LEFT_END)));
        }
        if (tick < LOOK_LEFT_HOLD_END) {
            return LOOK_LEFT_PITCH;
        }
        if (tick < LOOK_RIGHT_END) {
            return (float) mix(LOOK_LEFT_PITCH, LOOK_RIGHT_PITCH,
                    easeInOutCubic(progress(tick, LOOK_LEFT_HOLD_END, LOOK_RIGHT_END)));
        }
        if (tick < LOOK_RIGHT_HOLD_END) {
            return LOOK_RIGHT_PITCH;
        }
        if (tick < SELF_LOOK_START) {
            return LOOK_RIGHT_PITCH;
        }
        if (tick < RETURN_START) {
            return (float) mix(LOOK_RIGHT_PITCH, LOOK_DOWN_PITCH,
                    easeInOutCubic(progress(tick, SELF_LOOK_START, SELF_PITCH_DOWN_END)));
        }
        return (float) mix(LOOK_DOWN_PITCH, 0.0D,
                easeInOutCubic(progress(tick, RETURN_START, RETURN_END)));
    }

    private static float handsLift(double tick) {
        if (tick < SELF_LOOK_START) {
            return 0.0F;
        }
        if (tick < HANDS_LIFT_END) {
            return (float) smoothstep(SELF_LOOK_START, HANDS_LIFT_END, tick);
        }
        if (tick < RETURN_START) {
            return 1.0F;
        }
        return (float) (1.0D - smoothstep(RETURN_START, RETURN_END, tick));
    }

    private static float handsInspect(double tick) {
        if (tick < HANDS_INSPECT_START) {
            return 0.0F;
        }
        if (tick < HANDS_INSPECT_END) {
            return (float) smoothstep(HANDS_INSPECT_START, HANDS_INSPECT_END, tick);
        }
        if (tick < RETURN_START) {
            return 1.0F;
        }
        return (float) (1.0D - smoothstep(RETURN_START, RETURN_END, tick));
    }

    private static float hudAlpha(double tick) {
        if (tick < RETURN_START) {
            return 0.0F;
        }
        return (float) smoothstep(RETURN_START, RETURN_END, tick);
    }

    // ------------------------------------------------------------------
    // 缓动工具（公开给自检与渲染层复用）
    // ------------------------------------------------------------------

    /** 平滑阶跃：x 从 edge0 到 edge1 时由 0 平滑到 1（3t²-2t³），两侧钳制。 */
    public static double smoothstep(double edge0, double edge1, double x) {
        if (edge1 <= edge0) {
            return x < edge0 ? 0.0D : 1.0D;
        }
        return smoothstep(progress(x, edge0, edge1));
    }

    /** 把 t 钳在 [0,1] 后套 3t²-2t³。 */
    public static double smoothstep(double t) {
        double clamped = clamp01(t);
        return clamped * clamped * (3.0D - 2.0D * clamped);
    }

    /** 缓入缓出三次曲线：前半 4t³，后半 1-(-2t+2)³/2；输入先钳在 [0,1]。 */
    public static double easeInOutCubic(double t) {
        double clamped = clamp01(t);
        if (clamped < 0.5D) {
            return 4.0D * clamped * clamped * clamped;
        }
        double inv = -2.0D * clamped + 2.0D;
        return 1.0D - (inv * inv * inv) / 2.0D;
    }

    private static double progress(double tick, double start, double end) {
        if (end <= start) {
            return tick < start ? 0.0D : 1.0D;
        }
        return clamp01((tick - start) / (end - start));
    }

    private static double mix(double from, double to, double t) {
        return from + (to - from) * t;
    }

    private static double clamp01(double value) {
        if (value < 0.0D) {
            return 0.0D;
        }
        return Math.min(value, 1.0D);
    }
}
