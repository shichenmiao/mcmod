package com.hm.efperfectblock;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener.EventType;
import yesman.epicfight.world.entity.eventlistener.TakeDamageEvent;

/**
 * 完美格挡 / 完美闪避的服务端判定入口。
 *
 * <h2>用了 Epic Fight 的哪些现成钩子</h2>
 * <ul>
 *   <li><b>格挡是否成功</b>：{@code TAKE_DAMAGE_EVENT_ATTACK}（priority = -1）。
 *       官方在 {@code ServerPlayerPatch#tryHurt} 触发它；只要结果最终是「被取消 + BLOCKED」，
 *       就说明有防御判定生效了——不管是 {@code GuardSkill}、{@code ImpactGuardSkill}、
 *       武器被动 {@code LiechtenauerSkill}，还是附属模组自己的防御技能。</li>
 *   <li><b>闪避是否成功</b>：{@code DODGE_SUCCESS_EVENT}（{@code DodgeLocationIndicator} 命中时触发）
 *       以及「事件未被取消 + 当前处于闪避姿态」（直击路径，见 {@link PerfectDodgeHandler}）。</li>
 *   <li><b>动作起点</b>：{@link PerfectStance} 统一追踪姿态，不再限定具体技能/动画。</li>
 * </ul>
 *
 * <p>本类只读事件、只播反馈，不消费体力、不改伤害、不改动画、不写 EF 字段。</p>
 */
public final class PerfectBlockHandler {
    /** 格挡监听器句柄。固定 UUID 保证重复注册时会被覆盖而不是叠加。 */
    static final UUID BLOCK_LISTENER_UUID = UUID.fromString("7f3f5a5e-1f2b-4c39-9f0e-0b8f6b2d71a1");

    /** 每个玩家一份反馈状态（只用来做同 tick 去重）。只在服务端主线程访问，HashMap 足够。 */
    private static final Map<UUID, GuardState> STATES = new HashMap<>();

    private PerfectBlockHandler() {
    }

    private static final class GuardState {
        /** 当前绑定的是哪个 patch 实例；换维度/重生后能力实例会换，必须重新挂监听。 */
        private ServerPlayerPatch boundPatch;
        /** 已经用掉的那个姿态起点 tick：同一次防御动作只评价一次（多段攻击不重复触发）。 */
        private int firedStartTick = Integer.MIN_VALUE;
    }

    // ------------------------------------------------------------------ tick

    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }

        ServerPlayerPatch patch = EpicFightCapabilities.getServerPlayerPatch(player);

        if (patch == null) {
            return;
        }

        GuardState state = STATES.computeIfAbsent(player.getUUID(), uuid -> new GuardState());

        if (state.boundPatch != patch) {
            state.boundPatch = patch;
            attachListeners(patch);
        }

        // 1) 调试命令的「模拟按住」先把格挡状态续上（正常游戏里这里是空操作）
        PerfectBlockDebugCommand.maintainHold(player, patch);

        // 2) 统一姿态追踪：必须在上面之后，才能读到本 tick 真实的防御/闪避姿态
        PerfectStance.onPlayerTick(player, patch);

        // 3) 调试调度放在状态更新之后：监听器读到的一定是本 tick 的姿态与起始 tick
        PerfectBlockDebugCommand.tickPending(player, patch);
    }

    // -------------------------------------------------------------- listeners

    private static void attachListeners(ServerPlayerPatch patch) {
        // priority = -1：triggerEvents 降序执行且「被取消后只有 -1 还收得到」，
        // 用 0/1 读不到 GuardSkill 等写下的最终结果。
        patch.getEventListener().addEventListener(EventType.TAKE_DAMAGE_EVENT_ATTACK, BLOCK_LISTENER_UUID,
                PerfectBlockHandler::onAttackTaken, -1);

        // 闪避的两条路径（见 PerfectDodgeHandler）：官方成功事件 + 直击时的事件旁听
        patch.getEventListener().addEventListener(EventType.DODGE_SUCCESS_EVENT, PerfectDodgeHandler.DODGE_LISTENER_UUID,
                PerfectDodgeHandler::onDodgeSuccess);
        patch.getEventListener().addEventListener(EventType.TAKE_DAMAGE_EVENT_ATTACK,
                PerfectDodgeHandler.DODGE_ATTACK_LISTENER_UUID, PerfectDodgeHandler::onAttackTaken, -1);
    }

    /**
     * 攻击结算时的回调：先看官方结果，再和自己记的姿态起点比对。
     *
     * <p>不区分防御来自哪个技能/动画——只要事件最终被取消且结果是 BLOCKED，就是「有防御判定生效」。
     * 倒地（{@code KnockdownAnimation} 同样返回 BLOCKED）不会走到这里，因为它的攻击不会被事件取消。</p>
     */
    private static void onAttackTaken(TakeDamageEvent.Attack event) {
        if (!event.isCanceled() || event.getResult() != AttackResult.ResultType.BLOCKED) {
            return;
        }

        ServerPlayer player = event.getPlayerPatch().getOriginal();
        int startTick = PerfectStance.guardStartTick(player);

        if (startTick < 0) {
            return;
        }

        int windowTicks = PerfectBlockConfig.windowTicks(PerfectActionType.PERFECT_BLOCK);
        int elapsedTicks = player.tickCount - startTick;

        if (!PerfectBlockWindow.isWithinWindow(player.tickCount, startTick, windowTicks)) {
            return;
        }

        GuardState state = STATES.get(player.getUUID());

        if (state == null || state.firedStartTick == startTick) {
            // 同一次防御姿态只评价一次：多段攻击、连续几刀都落在同一个窗口里时不重复响
            return;
        }

        state.firedStartTick = startTick;

        // 只在「默认反馈真的发出去」之后才播 WOM 反击动画：外部取消事件时这里不会有任何动画。
        if (PerfectBlockApi.fireInternal(player, PerfectActionType.PERFECT_BLOCK, elapsedTicks, windowTicks,
                event.getDamageSource())) {
            WomCounterIntegration.onPerfectBlock(player);
        }

        if (PerfectBlockConfig.LOG.get()) {
            PerfectBlockMod.LOGGER.info("[{}] perfect block: player={} elapsed={}t stance={}", PerfectBlockMod.MOD_ID,
                    player.getGameProfile().getName(), elapsedTicks, PerfectStance.guardSource(player));
        }
    }

    // ------------------------------------------------------------ 生命周期

    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        clear(event.getEntity().getUUID());
    }

    public static void onPlayerClone(PlayerEvent.Clone event) {
        // 重生/换维度：旧状态作废，下一 tick 会按新 patch 重新挂监听。
        clear(event.getOriginal().getUUID());
    }

    private static void clear(UUID uuid) {
        STATES.remove(uuid);
        PerfectStance.clear(uuid);
        PerfectDodgeHandler.clear(uuid);
    }
}
