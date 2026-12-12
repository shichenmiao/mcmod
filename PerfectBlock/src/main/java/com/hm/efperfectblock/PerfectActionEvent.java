package com.hm.efperfectblock;

import javax.annotation.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraftforge.eventbus.api.Cancelable;
import net.minecraftforge.eventbus.api.Event;

/**
 * 完美格挡 / 完美闪避触发时，在 {@link net.minecraftforge.common.MinecraftForge#EVENT_BUS} 上发布的公开事件。
 *
 * <h2>给其他模组的使用说明</h2>
 * <pre>{@code
 * @Mod.EventBusSubscriber(modid = "yourmod")
 * public final class YourListener {
 *     @SubscribeEvent
 *     public static void onPerfectAction(PerfectActionEvent event) {
 *         if (event.getType() == PerfectActionType.PERFECT_DODGE) {
 *             // event.getPlayer() / event.getElapsedTicks() / event.getDamageSource()
 *         }
 *     }
 * }
 * }</pre>
 *
 * <p>本事件<b>只在逻辑服务端</b>发布（判定本来就在服务端做），单人游戏下也会正常触发。</p>
 *
 * <p>事件是 {@link Cancelable} 的：取消它只会**阻止本模组的默认反馈**（「叮」音效 + 屏幕中央提示），
 * 不影响已经发生的格挡/闪避，也不影响其他监听器收到的数据。只想关掉默认反馈但仍想自己处理时，
 * 用 {@link #setFeedbackEnabled(boolean)} 更精确（不会让后续监听器看到「被取消」）。</p>
 *
 * <p>稳定性承诺：类名、包名、getter 名称在 1.x 内不变；新增字段只会以新 getter 的形式追加。</p>
 */
@Cancelable
public class PerfectActionEvent extends Event {
    private final ServerPlayer player;
    private final PerfectActionType type;
    private final int elapsedTicks;
    private final int windowTicks;
    @Nullable
    private final DamageSource damageSource;
    private boolean feedbackEnabled = true;

    public PerfectActionEvent(ServerPlayer player, PerfectActionType type, int elapsedTicks, int windowTicks,
            @Nullable DamageSource damageSource) {
        this.player = player;
        this.type = type;
        this.elapsedTicks = elapsedTicks;
        this.windowTicks = windowTicks;
        this.damageSource = damageSource;
    }

    /** 触发这次完美动作的玩家（服务端实体）。 */
    public ServerPlayer getPlayer() {
        return this.player;
    }

    /** 类型：{@link PerfectActionType#PERFECT_BLOCK} 或 {@link PerfectActionType#PERFECT_DODGE}。 */
    public PerfectActionType getType() {
        return this.type;
    }

    /**
     * 从「进入格挡/闪避」到「这次受击被挡下/闪开」经过了几个 tick。
     *
     * <p>与 {@link #getWindowTicks()} 一起可以用来做手感分级（例如 ≤3 tick 算「极限」）。</p>
     */
    public int getElapsedTicks() {
        return this.elapsedTicks;
    }

    /** 本次判定使用的窗口长度（tick）。由配置换算而来，0.4 秒 = 8。 */
    public int getWindowTicks() {
        return this.windowTicks;
    }

    /**
     * 造成这次攻击的伤害来源。
     *
     * <p>完美格挡取自 {@code TakeDamageEvent.Attack#getDamageSource()}，
     * 完美闪避取自 {@code DodgeSuccessEvent#getDamageSource()}；理论上不会是 null，但 API 上允许为 null，
     * 监听方请自行判空。</p>
     */
    @Nullable
    public DamageSource getDamageSource() {
        return this.damageSource;
    }

    /** 默认反馈（音效 + 屏幕提示）是否启用。 */
    public boolean isFeedbackEnabled() {
        return this.feedbackEnabled;
    }

    /** 关掉默认反馈但保留事件语义（不会把事件标记为 canceled）。 */
    public void setFeedbackEnabled(boolean feedbackEnabled) {
        this.feedbackEnabled = feedbackEnabled;
    }
}
