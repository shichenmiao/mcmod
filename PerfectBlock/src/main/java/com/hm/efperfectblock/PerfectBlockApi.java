package com.hm.efperfectblock;

import javax.annotation.Nullable;

import com.hm.efperfectblock.network.PerfectBlockNetwork;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraftforge.common.MinecraftForge;

/**
 * 面向其他模组的公开 API：完美格挡 / 完美闪避的统一分发入口。
 *
 * <h2>两种用法</h2>
 * <ol>
 *   <li><b>监听</b>：订阅 {@link PerfectActionEvent}（Forge 事件总线），见该类的 Javadoc 示例；</li>
 *   <li><b>调用</b>：{@link #triggerPerfectAction} —— 例如自己实现的武器/技能系统判定出一次完美动作时，
 *       直接把结果报给本模组，就能复用同一套事件、音效与屏幕提示。</li>
 * </ol>
 *
 * <p>所有入口都保证：<b>先发事件、再决定要不要做默认反馈</b>，所以外部模组可以完整拦截默认行为。</p>
 */
public final class PerfectBlockApi {
    private PerfectBlockApi() {
    }

    /**
     * 内部/外部共用的分发入口：发布事件，未被取消且未关闭反馈时执行默认反馈（音效 + 屏幕提示）。
     *
     * <p>注意：这个入口**不做**任何 gameplay 副作用（不播反击动画）。反击动画由内部判定路径
     * {@code PerfectBlockHandler#onAttackTaken} 在确认默认反馈生效后单独触发，
     * 免得第三方 mod 调 {@link #triggerPerfectAction} 时凭空播一次攻击动画。</p>
     *
     * @param elapsedTicks 从进入格挡/闪避到触发经过了几个 tick（调用方保证已在窗口内）
     * @param windowTicks  本次判定使用的窗口（tick）
     */
    public static void fire(ServerPlayer player, PerfectActionType type, int elapsedTicks, int windowTicks,
            @Nullable DamageSource damageSource) {
        fireInternal(player, type, elapsedTicks, windowTicks, damageSource);
    }

    /**
     * 包内入口：与 {@link #fire} 相同，但返回「是否真的执行了默认反馈」。
     *
     * <p>内部判定路径用它决定要不要接着播 WOM 反撃动画：外部把事件取消或 {@code setFeedbackEnabled(false)}
     * 时返回 false，反击动画也不播。</p>
     */
    static boolean fireInternal(ServerPlayer player, PerfectActionType type, int elapsedTicks, int windowTicks,
            @Nullable DamageSource damageSource) {
        PerfectActionEvent event = new PerfectActionEvent(player, type, elapsedTicks, windowTicks, damageSource);
        boolean canceled = MinecraftForge.EVENT_BUS.post(event);

        if (canceled || !event.isFeedbackEnabled()) {
            return false;
        }

        if (type == PerfectActionType.PERFECT_BLOCK) {
            PerfectBlockFeedback.play(player);
        } else if (PerfectBlockConfig.PLAY_DODGE_SOUND.get()) {
            PerfectBlockFeedback.playDodge(player);
        }

        PerfectBlockNetwork.sendHud(player, type);

        return true;
    }

    /**
     * 给其他模组主动上报一次完美动作（走和原生判定完全相同的链路）。
     *
     * <pre>{@code
     * // 例：自己的技能判定到"0.2 秒内闪开了攻击"
     * PerfectBlockApi.triggerPerfectAction(serverPlayer, PerfectActionType.PERFECT_DODGE, 4, damageSource);
     * }</pre>
     *
     * @param elapsedTicks 从动作开始到成功经过的 tick 数（用于事件里的手感分级）
     * @param damageSource 伤害来源，可为 null
     */
    public static void triggerPerfectAction(ServerPlayer player, PerfectActionType type, int elapsedTicks,
            @Nullable DamageSource damageSource) {
        fire(player, type, elapsedTicks, PerfectBlockConfig.windowTicks(type), damageSource);
    }
}
