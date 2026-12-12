package com.hm.efperfectblock;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 给其他模组的示例：<b>不需要 Mixin、不需要依赖本模组源码</b>，只要把本模组当成普通 Forge 事件源订阅即可。
 *
 * <p>真实项目里把下面这段抄进自己的 {@code @Mod.EventBusSubscriber} 类就行；这里额外用一个配置开关
 * （{@code exampleListenerLog}）控制是否打日志，方便在自测时证明「外部监听器确实收到了两类事件」。</p>
 *
 * <pre>{@code
 * @Mod.EventBusSubscriber(modid = "yourmod")            // Forge 游戏总线
 * public final class YourListener {
 *     @SubscribeEvent
 *     public static void onPerfectAction(PerfectActionEvent event) {
 *         switch (event.getType()) {
 *             case PERFECT_BLOCK -> { ... }
 *             case PERFECT_DODGE -> { ... }
 *         }
 *         if (event.getElapsedTicks() <= 3) {
 *             event.setFeedbackEnabled(false);   // 想换成自己的特效：只关默认音效/HUD，事件照常传播
 *         }
 *     }
 * }
 * }</pre>
 */
@Mod.EventBusSubscriber(modid = PerfectBlockMod.MOD_ID)
public final class PerfectBlockExampleListener {
    private PerfectBlockExampleListener() {
    }

    @SubscribeEvent
    public static void onPerfectAction(PerfectActionEvent event) {
        if (!PerfectBlockConfig.EXAMPLE_LISTENER_LOG.get()) {
            return;
        }

        DamageSource source = event.getDamageSource();

        PerfectBlockMod.LOGGER.info("[{}] [example listener] {} from {} elapsed={}t window={}t source={}",
                PerfectBlockMod.MOD_ID, event.getType().id(), event.getPlayer().getGameProfile().getName(),
                event.getElapsedTicks(), event.getWindowTicks(),
                source == null ? "null" : source.getMsgId());
    }
}
