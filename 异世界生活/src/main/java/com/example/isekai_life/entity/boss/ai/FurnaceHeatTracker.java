package com.example.isekai_life.entity.boss.ai;

import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 暴怒 · 焚炉魔匠的【炉心升温】追踪器。
 *
 * <h2>规则</h2>
 * <ul>
 *   <li>按玩家 UUID 记录 4 秒（{@link #WINDOW_TICKS} = 80 tick）窗口内的
 *       「普通格挡 / 闪避」次数，以及连续举盾时长；</li>
 *   <li>窗口内普通格挡/闪避达到 {@link #BLOCK_DODGE_THRESHOLD}（2 次），
 *       或连续举盾超过 {@link #SHIELD_HOLD_THRESHOLD}（50 tick = 2.5 秒）时，
 *       叠加 1 层【炉心升温】（上限 {@link #MAX_STACKS} = 3 层）；</li>
 *   <li>每层令暴怒下一次攻击伤害 +{@link #DAMAGE_BONUS_PER_STACK}（+25%），
 *       攻击命中或挥空后由 {@link #consumeOnStrike()} 一次性清零消耗；</li>
 *   <li>玩家触发完美格挡 / 居合招架时，调用 {@link #onPerfectParry()} 震散 1 层。</li>
 * </ul>
 *
 * <p>这是纯服务端逻辑：不依赖实体渲染，也不保存到磁盘（Boss 卸载后自然清零）。</p>
 */
public final class FurnaceHeatTracker {

    /** 触发窗口：4 秒 = 80 tick。 */
    public static final int WINDOW_TICKS = 80;

    /** 连续举盾阈值：超过 50 tick（2.5 秒）叠 1 层。 */
    public static final int SHIELD_HOLD_THRESHOLD = 50;

    /** 窗口内普通格挡/闪避次数阈值。 */
    public static final int BLOCK_DODGE_THRESHOLD = 2;

    /** 炉心升温上限。 */
    public static final int MAX_STACKS = 3;

    /** 每层增伤倍率：+25%。 */
    public static final float DAMAGE_BONUS_PER_STACK = 0.25F;

    /** 每个玩家的时间窗与连续举盾记录。 */
    private static final class PlayerWindow {
        /** 最近 4 秒内的普通格挡/闪避触发 tick。 */
        final Deque<Long> triggerTicks = new ArrayDeque<>();

        /** 当前连续举盾的 tick 数；放下盾牌时清零。 */
        int shieldTicks;
    }

    private final Map<UUID, PlayerWindow> windows = new HashMap<>();

    private int heatStacks;

    /**
     * 每 tick 由 Boss 对目标玩家调用：推进连续举盾计时、清理过期触发记录，
     * 满足条件时叠加 1 层炉心升温。
     */
    public void tick(ServerPlayer target) {
        if (target == null) {
            return;
        }
        PlayerWindow window = window(target);
        long now = now(target);
        trim(window, now);

        if (target.isBlocking()) {
            window.shieldTicks++;
        } else {
            window.shieldTicks = 0;
        }

        // 连续举盾 > 2.5 秒：叠 1 层并重置计时，避免同一段举盾每 tick 连叠。
        if (window.shieldTicks > SHIELD_HOLD_THRESHOLD) {
            addStack();
            window.shieldTicks = 0;
            window.triggerTicks.clear();
            return;
        }
        evaluate(window);
    }

    /** 普通格挡（Forge ShieldBlockEvent → NORMAL_BLOCK）计入 4 秒窗口。 */
    public void recordNormalBlock(ServerPlayer target) {
        recordTrigger(target);
    }

    /** 闪避（Boss 攻击判定时未实际命中）计入 4 秒窗口。 */
    public void recordDodge(ServerPlayer target) {
        recordTrigger(target);
    }

    /**
     * 完美格挡 / 居合招架：震散 1 层炉心升温。
     *
     * <p>无论当前有没有层数都可以安全调用；返回是否真的震散了一层。</p>
     */
    public boolean onPerfectParry() {
        if (heatStacks <= 0) {
            return false;
        }
        heatStacks--;
        return true;
    }

    /**
     * 攻击命中或挥空后清零并返回被消耗的层数。
     *
     * <p>注意：每次挥击只调用一次；伤害倍率要在调用前用 {@link #damageMultiplier()} 取好。</p>
     */
    public int consumeOnStrike() {
        int consumed = heatStacks;
        heatStacks = 0;
        return consumed;
    }

    /** 当前炉心升温层数（0 ~ 3）。 */
    public int getHeatStacks() {
        return heatStacks;
    }

    /** 当前攻击伤害倍率：1.0 + 0.25 × 层数（3 层 = 1.75）。 */
    public float damageMultiplier() {
        return 1.0F + DAMAGE_BONUS_PER_STACK * heatStacks;
    }

    /** 玩家离开 / 死亡时清理其窗口，避免 Map 无限增长。 */
    public void removePlayer(UUID playerId) {
        if (playerId != null) {
            windows.remove(playerId);
        }
    }

    /** Boss 重置 / 死亡时整体清空。 */
    public void clear() {
        windows.clear();
        heatStacks = 0;
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    private void recordTrigger(ServerPlayer target) {
        if (target == null) {
            return;
        }
        PlayerWindow window = window(target);
        long now = now(target);
        trim(window, now);
        window.triggerTicks.addLast(now);
        evaluate(window);
    }

    /** 窗口内普通格挡/闪避达到 2 次 → 叠 1 层并清空计数（一次达标只叠一层）。 */
    private void evaluate(PlayerWindow window) {
        if (window.triggerTicks.size() >= BLOCK_DODGE_THRESHOLD) {
            addStack();
            window.triggerTicks.clear();
        }
    }

    private void trim(PlayerWindow window, long now) {
        while (!window.triggerTicks.isEmpty() && now - window.triggerTicks.peekFirst() > WINDOW_TICKS) {
            window.triggerTicks.removeFirst();
        }
    }

    private long now(ServerPlayer target) {
        return target.level().getGameTime();
    }

    private PlayerWindow window(ServerPlayer target) {
        return windows.computeIfAbsent(target.getUUID(), id -> new PlayerWindow());
    }

    private void addStack() {
        if (heatStacks < MAX_STACKS) {
            heatStacks++;
        }
    }
}
