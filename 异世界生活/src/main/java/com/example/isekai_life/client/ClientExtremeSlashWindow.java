package com.example.isekai_life.client;

import net.minecraft.client.Minecraft;

/**
 * 极限切割的「招架窗口」（客户端本地时钟）。
 *
 * <h2>为什么要有这个东西</h2>
 * 处决动画期间 Epic Fight 把玩家锁在 {@code INACTION}：状态里写死
 * {@code CAN_SKILL_EXECUTION=false} / {@code CAN_BASIC_ATTACK=false}，玩家按不出格挡姿态，
 * 「完美格挡组」的事件也不可能落在窗口里（真机日志 2026-11-21 两次处决全 HALF，一条招架信号都没有）。
 * 所以招架改成「窗口内再按一次右键」这个一定能发生的输入，客户端就必须知道窗口是什么时候开的。
 *
 * <p>窗口由服务端 {@code ExtremeSlashWindowPacket} 在处决动画真正开始后打开；客户端只用它来判断
 * 「这次右键要不要转成招架请求」。<b>权威判定仍在服务端</b>：服务端按游戏刻重算
 * {@code now - startTick}，窗口外的请求会被记一行日志后忽略。</p>
 *
 * <p>⚠ 不拿本地 tick 当权威：客户端 tick 与服务端 tick 不同源、还有网络延迟，
 * 两边差几 tick 是正常的；本地只求「别把明显在窗口外的那一下也拦下来」。</p>
 */
public final class ClientExtremeSlashWindow {

    /** 窗口截止的本地 tick（-1 = 窗口关着）。 */
    private static long untilTick = -1L;

    private ClientExtremeSlashWindow() {
    }

    /**
     * 服务端确认处决动画开始后调用。
     *
     * @param ticks 窗口长度（tick）；传整个动作的结算时长，保证动画期间按下都能被接住，
     *              真正的「0.4 / 0.7 秒」由服务端按游戏刻再判一次
     */
    public static void open(int ticks) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || ticks <= 0) {
            untilTick = -1L;
            return;
        }
        untilTick = minecraft.player.tickCount + ticks;
    }

    /** 现在是否还落在极限切割的招架窗口里。 */
    public static boolean isOpen() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || untilTick < 0L) {
            return false;
        }
        return minecraft.player.tickCount <= untilTick;
    }

    /** 断线 / 切存档时清掉：否则上一个存档的窗口会残留 1.5 秒，表现为「右键点了没反应」。 */
    public static void reset() {
        untilTick = -1L;
    }
}
