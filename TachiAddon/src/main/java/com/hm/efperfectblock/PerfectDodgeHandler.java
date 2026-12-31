package com.hm.efperfectblock;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.entity.eventlistener.DodgeSuccessEvent;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

/**
 * 完美闪避的服务端判定（两条路径，都走 {@link PerfectStance} 记的「闪避姿态起点」）。
 *
 * <h2>Epic Fight 的闪避判定是怎么生效的（20.14.17 源码核对）</h2>
 * <ul>
 *   <li>{@code DodgeAnimation} 把 {@code EntityState.ATTACK_RESULT} 设成「有来源实体、非爆炸/魔法/穿甲/穿无敌、
 *       无 {@code BYPASS_DODGE} 标记 → MISSED」，所以处在闪避动作里时攻击天然被闪开；</li>
 *   <li>{@code DodgeAnimation#begin} 额外在服务端生成 {@code DodgeLocationIndicator}（覆盖玩家包围盒外扩 1 格，
 *       只活 5 tick），攻击命中它时调 {@code ServerPlayerPatch#onDodgeSuccess} → {@code DODGE_SUCCESS_EVENT}。</li>
 * </ul>
 *
 * <h2>为什么要有两条路径</h2>
 * <ol>
 *   <li><b>indicator 路径</b>：最正常的情况——攻击先碰到 indicator → 官方成功事件。只有 {@code DodgeAnimation}
 *       会生成 indicator。</li>
 *   <li><b>直击路径</b>：攻击直接结算到玩家身上（indicator 已经消失、或者这个「闪避动作」根本不是
 *       {@code DodgeAnimation}，只是把自己的 {@code ATTACK_RESULT} 设成 MISSED）。这种攻击不会触发
 *       {@code DODGE_SUCCESS_EVENT}，但事件也<b>不会</b>被取消、玩家同样不掉血——所以「事件未取消 + 当前处于
 *       闪避姿态」就等价于「这一次攻击被闪开了」。</li>
 * </ol>
 *
 * <p>两条路径共用同一次同 tick 去重，不会重复触发。</p>
 */
public final class PerfectDodgeHandler {
    static final UUID DODGE_LISTENER_UUID = UUID.fromString("0a51f1c2-8b7d-4a63-9c5e-2f8d4b7a10c1");
    static final UUID DODGE_ATTACK_LISTENER_UUID = UUID.fromString("0a51f1c2-8b7d-4a63-9c5e-2f8d4b7a10c2");

    /**
     * 每个「闪避姿态窗口」只触发一次：key = 玩家，value = 已经用掉的那个起点 tick。
     *
     * <p>为什么不只做同 tick 去重：一次翻滚可能被连续几段攻击命中（或者被多个怪物围着打），
     * 这些攻击都落在同一个 0.4s 窗口里，但玩家只做了一次闪避动作，只该评价一次完美闪避。</p>
     */
    private static final Map<UUID, Integer> FIRED_START_TICK = new HashMap<>();

    private PerfectDodgeHandler() {
    }

    /** indicator 路径：官方认定的「闪避成功」。 */
    static void onDodgeSuccess(DodgeSuccessEvent event) {
        handle(event.getPlayerPatch(), event.getDamageSource(), "indicator");
    }

    /** 直击路径：事件没被取消，但玩家正处在闪避姿态。 */
    static void onAttackTaken(TakeDamageEvent.Attack event) {
        if (event.isCanceled()) {
            return;   // 被取消 = 有防御判定生效，属于格挡/招架，不是闪避
        }

        handle(event.getPlayerPatch(), event.getDamageSource(), "direct");
    }

    private static void handle(ServerPlayerPatch patch, DamageSource damageSource, String path) {
        ServerPlayer player = patch.getOriginal();
        int startTick = PerfectStance.dodgeStartTick(player);

        if (startTick < 0) {
            return;
        }

        PerfectStance.Source stanceSource = PerfectStance.dodgeSource(player);

        // 严格模式：只认 Epic Fight 官方的 DodgeAnimation，把普通无敌帧之类排除掉
        if (!PerfectBlockConfig.ANY_EVASIVE_ACTION.get() && stanceSource != PerfectStance.Source.DODGE_ANIMATION) {
            return;
        }

        int windowTicks = PerfectBlockConfig.windowTicks(PerfectActionType.PERFECT_DODGE);

        if (!PerfectBlockWindow.isWithinWindow(player.tickCount, startTick, windowTicks)) {
            return;
        }

        int lastFiredStart = FIRED_START_TICK.getOrDefault(player.getUUID(), Integer.MIN_VALUE);

        if (lastFiredStart == startTick) {
            return;   // 这一次闪避动作已经评价过了（多段攻击 / 两条路径 / 多个怪物都不再重复触发）
        }

        FIRED_START_TICK.put(player.getUUID(), startTick);
        int elapsedTicks = player.tickCount - startTick;

        PerfectBlockApi.fire(player, PerfectActionType.PERFECT_DODGE, elapsedTicks, windowTicks, damageSource);

        if (PerfectBlockConfig.LOG.get()) {
            PerfectBlockMod.LOGGER.info("[{}] perfect dodge: player={} elapsed={}t source={} path={}",
                    PerfectBlockMod.MOD_ID, player.getGameProfile().getName(), elapsedTicks, stanceSource, path);
        }
    }

    static void clear(UUID uuid) {
        FIRED_START_TICK.remove(uuid);
    }
}
