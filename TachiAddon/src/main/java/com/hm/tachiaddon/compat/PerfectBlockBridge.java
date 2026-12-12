package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 到 efperfectblock（PerfectBlock）的可选桥接：读它那套 0.4 秒窗口，并把本模组判出的完美格挡报给它。
 *
 * <h3>为什么是「上报」而不是「监听」</h3>
 * <p>本模组在 {@code LivingAttackEvent}(HIGHEST) 就取消了伤害，EF 的 {@code tryHurt} 不会跑，
 * PerfectBlock 自己也永远收不到这一击 —— 所以不能等它的事件，必须主动调它的公开入口
 * {@code PerfectBlockApi.triggerPerfectAction(...)}。那条通道会：发 {@code PerfectActionEvent}（别的模组照常能听）、
 * 播「叮」、发「完美格挡！」HUD，正好就是「复用已有反馈」。</p>
 *
 * <h3>为什么走反射而不是 compileOnly</h3>
 * <p>PerfectBlock 没有 Maven 坐标，做成编译期依赖会把本工程的构建绑死在某个具体 jar 上；
 * 这里只需三个符号（API 类、事件类型枚举、配置的 {@code windowTicks()}），
 * 用 {@code ModList.isLoaded} + {@code Class.forName} 就够，没装时整条链路惰性跳过。</p>
 *
 * <h3>缺装时的行为</h3>
 * <p>{@link #windowTicks()} 回退 {@link BattoParryWindow#DEFAULT_WINDOW_TICKS}（8 tick = 0.4 秒，与对方默认值一致），
 * 完美档仍然照时间判定、倍率照给，只是没有「叮」和 HUD —— {@link BattoParry} 会用 CLASH 高音兜底。</p>
 */
public final class PerfectBlockBridge {

    private static final String TARGET_MOD_ID = "efperfectblock";
    private static final String API_CLASS = "com.hm.efperfectblock.PerfectBlockApi";
    private static final String CONFIG_CLASS = "com.hm.efperfectblock.PerfectBlockConfig";
    private static final String TYPE_CLASS = "com.hm.efperfectblock.PerfectActionType";
    private static final String PERFECT_BLOCK_ENUM = "PERFECT_BLOCK";

    private static volatile Method fireMethod;
    private static volatile Object perfectBlockType;
    private static volatile Method windowTicksMethod;
    private static volatile boolean ready;
    private static volatile boolean installTried;
    private static final AtomicBoolean FIRE_WARNED = new AtomicBoolean(false);

    private PerfectBlockBridge() {
    }

    /** 在 common setup 调一次；重复调用是空操作。 */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void install() {
        if (installTried) {
            return;
        }
        installTried = true;

        if (!ModList.get().isLoaded(TARGET_MOD_ID)) {
            Tachiaddon.LOGGER.info("[tachiaddon] {} not installed: battojutsu perfect block stays local"
                    + " (no ding/HUD, CLASH fallback)", TARGET_MOD_ID);
            return;
        }

        try {
            Class<?> typeClass = Class.forName(TYPE_CLASS);
            Object type = Enum.valueOf((Class) typeClass, PERFECT_BLOCK_ENUM);

            Class<?> apiClass = Class.forName(API_CLASS);
            Method fire = apiClass.getMethod("triggerPerfectAction", ServerPlayer.class, typeClass, int.class,
                    DamageSource.class);

            Method windowTicks = Class.forName(CONFIG_CLASS).getMethod("windowTicks");

            Integer probed = null;
            try {
                Object value = windowTicks.invoke(null);
                if (value instanceof Integer ticks) {
                    probed = ticks;
                }
            } catch (Throwable throwable) {
                Tachiaddon.LOGGER.warn("[tachiaddon] {} config not readable yet, will retry per hit", TARGET_MOD_ID,
                        throwable);
            }

            perfectBlockType = type;
            fireMethod = fire;
            windowTicksMethod = windowTicks;
            ready = true;
            Tachiaddon.LOGGER.info("[tachiaddon] {} bridge ready, triggerPerfectAction + window = {} ticks"
                    + " (source={})", TARGET_MOD_ID, windowTicks(),
                    probed == null ? "fallback" : "config:" + probed);
        } catch (Throwable throwable) {
            ready = false;
            fireMethod = null;
            windowTicksMethod = null;
            Tachiaddon.LOGGER.warn("[tachiaddon] {} bridge unavailable: perfect block keeps local judgment"
                    + " without ding/HUD", TARGET_MOD_ID, throwable);
        }
    }

    /** 完美格挡窗口（tick）。装的对方在就用对方的配置，否则 8 tick。 */
    public static int windowTicks() {
        Method method = windowTicksMethod;
        if (method == null) {
            return BattoParryWindow.DEFAULT_WINDOW_TICKS;
        }
        try {
            Object value = method.invoke(null);
            if (value instanceof Integer ticks && ticks > 0) {
                return ticks;
            }
        } catch (Throwable ignored) {
            // 配置尚未加载时读不到，退回默认值即可
        }
        return BattoParryWindow.DEFAULT_WINDOW_TICKS;
    }

    /**
     * 把一次完美格挡报给 PerfectBlock（事件 + 音效 + HUD 由它负责）。
     *
     * @return 是否成功转交；false 表示没装对方或调用失败，调用方需要自己兜底反馈
     */
    public static boolean firePerfectBlock(ServerPlayer player, int elapsedTicks, DamageSource source) {
        Method method = fireMethod;

        if (!ready || method == null || perfectBlockType == null) {
            return false;
        }

        try {
            method.invoke(null, player, perfectBlockType, elapsedTicks, source);
            return true;
        } catch (Throwable throwable) {
            if (FIRE_WARNED.compareAndSet(false, true)) {
                Tachiaddon.LOGGER.warn("[tachiaddon] failed to report perfect block to {}, feedback falls back",
                        TARGET_MOD_ID, throwable);
            }
            return false;
        }
    }

    /** 完美格挡的「叮 + HUD」是否可用。 */
    public static boolean ready() {
        return ready;
    }
}
