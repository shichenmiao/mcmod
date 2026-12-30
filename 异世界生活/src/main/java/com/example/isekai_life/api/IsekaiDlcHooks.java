package com.example.isekai_life.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiPredicate;

/**
 * 本体暴露给独立 DLC 的轻量扩展钩子。
 *
 * <p>只依赖原版 / Forge 类型，不引用任何可选模组或七宗罪本体的实现类；
 * DLC 在自身初始化阶段调用注册方法即可挂入本体事件链路。</p>
 */
public final class IsekaiDlcHooks {

    @FunctionalInterface
    public interface PerfectActionHook {
        void onPerfectAction(ServerPlayer player, boolean isPerfectBlock, int elapsedTicks);
    }

    private static final CopyOnWriteArrayList<PerfectActionHook> PERFECT_ACTION_HOOKS =
            new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<BiPredicate<Player, LivingEntity>> ALLY_CHECKS =
            new CopyOnWriteArrayList<>();

    private IsekaiDlcHooks() {
    }

    public static void registerPerfectActionHook(PerfectActionHook hook) {
        if (hook != null) {
            PERFECT_ACTION_HOOKS.addIfAbsent(hook);
        }
    }

    public static void dispatchPerfectAction(ServerPlayer player, boolean isPerfectBlock, int elapsedTicks) {
        for (PerfectActionHook hook : PERFECT_ACTION_HOOKS) {
            try {
                hook.onPerfectAction(player, isPerfectBlock, elapsedTicks);
            } catch (RuntimeException ignored) {
                // 单个 DLC 钩子异常不影响其它钩子与本体事件链。
            }
        }
    }

    public static void registerAllyCheck(BiPredicate<Player, LivingEntity> check) {
        if (check != null) {
            ALLY_CHECKS.addIfAbsent(check);
        }
    }

    public static boolean isExtraAlly(Player p, LivingEntity t) {
        for (BiPredicate<Player, LivingEntity> check : ALLY_CHECKS) {
            try {
                if (check.test(p, t)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
                // 同上：异常钩子按未命中处理，避免中断其余判定。
            }
        }
        return false;
    }
}
