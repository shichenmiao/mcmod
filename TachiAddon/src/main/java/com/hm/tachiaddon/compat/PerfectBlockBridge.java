package com.hm.tachiaddon.compat;

import com.hm.efperfectblock.PerfectActionType;
import com.hm.efperfectblock.PerfectBlockApi;
import com.hm.efperfectblock.PerfectBlockConfig;
import com.hm.tachiaddon.Tachiaddon;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 到内置 PerfectBlock（{@code com.hm.efperfectblock}）的桥接入口。
 *
 * <p>PerfectBlock 已合并进本模组单 JAR（双 modId：{@code tachiaddon} + {@code efperfectblock}），
 * 这里直接调用 {@link PerfectBlockApi#triggerPerfectAction} 与 {@link PerfectBlockConfig#windowTicks()}，
 * 不再需要反射加载；同时保留配置尚未加载时的兜底回退（8 tick）。</p>
 */
public final class PerfectBlockBridge {

    private static volatile boolean ready;
    private static volatile boolean installTried;
    private static final AtomicBoolean FIRE_WARNED = new AtomicBoolean(false);

    private PerfectBlockBridge() {
    }

    /** 在 common setup 调一次；重复调用是空操作。 */
    public static void install() {
        if (installTried) {
            return;
        }
        installTried = true;
        ready = true;

        Integer probed = null;
        try {
            probed = PerfectBlockConfig.windowTicks();
        } catch (Throwable throwable) {
            Tachiaddon.LOGGER.warn("[tachiaddon] efperfectblock config not readable yet, will retry per hit",
                    throwable);
        }

        Tachiaddon.LOGGER.info("[tachiaddon] efperfectblock built-in bridge ready, triggerPerfectAction + window = {} ticks (source={})",
                windowTicks(), probed == null ? "fallback" : "config:" + probed);
    }

    /** 完美格挡窗口（tick）。默认读内置 PerfectBlock 配置，异常时回退 8 tick。 */
    public static int windowTicks() {
        try {
            int ticks = PerfectBlockConfig.windowTicks();
            if (ticks > 0) {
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
     * @return 是否成功转交；false 表示调用失败，调用方需要自己兜底反馈
     */
    public static boolean firePerfectBlock(ServerPlayer player, int elapsedTicks, DamageSource source) {
        if (!ready) {
            return false;
        }
        try {
            PerfectBlockApi.triggerPerfectAction(player, PerfectActionType.PERFECT_BLOCK, elapsedTicks, source);
            return true;
        } catch (Throwable throwable) {
            if (FIRE_WARNED.compareAndSet(false, true)) {
                Tachiaddon.LOGGER.warn("[tachiaddon] failed to report perfect block to built-in efperfectblock, feedback falls back",
                        throwable);
            }
            return false;
        }
    }

    /** 完美格挡的「叮 + HUD」是否可用。 */
    public static boolean ready() {
        return ready;
    }
}
