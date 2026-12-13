package com.example.isekai_life.client;

import com.example.isekai_life.skill.RangerTrapType;

/**
 * 客户端缓存：游侠共享基础层的「当前选中陷阱 / 已布置陷阱数 / 致命一箭就绪 tick / 野兽契约睡眠秒数」。
 *
 * <h2>为什么单独开一份，而不是塞进 {@link ClientSwordsmanData} / {@link ClientAssassinComboData}</h2>
 * 与那些类的划分理由相同：不同职业 = 不同资源。混在一个类里会让「换血誓之后旧字段没清干净」
 * 变成一类隐蔽 bug（转职业后 HUD 还在画上一职业的资源条）。分开之后 {@link #reset()} 各管各的。
 *
 * <h2>客户端不计算任何东西</h2>
 * 这里<b>只存服务端推过来的值</b>。任何「客户端自己倒计 deadeyeTicks」的写法都会在延迟、
 * 掉包、重同步时和服务端分叉，表现是准星高亮抖一下再跳回来。两个 tick/秒字段都用服务端给的绝对值。
 *
 * <p>唯一允许客户端自己改的是 {@link #setSelectedTrapIndex(int)}：它是<b>玩家偏好</b>
 * （轮盘选了第几个），本地即时反馈、发包给服务端确认，不属于游戏规则状态。</p>
 *
 * <h2>谁写它</h2>
 * <ul>
 *   <li>{@code SyncRangerPacket#handle} 调 {@link #apply}（服务端权威值）；</li>
 *   <li>客户端轮盘交互调 {@link #setSelectedTrapIndex}（本地偏好）；</li>
 *   <li>断开连接时由客户端事件调 {@link #reset()}（与刺客 / 狂战士 / 剑士几份缓存同一套清理时机）。</li>
 * </ul>
 */
public final class ClientRangerData {

    /** 当前选中的陷阱序号（0..{@code RangerTrapType.count()-1}），对应轮盘里的第几个。 */
    private static int selectedTrapIndex;
    /** 场上已布置的陷阱数量（{@code 0} 表示没有，HUD 应整体隐藏陷阱栏）。 */
    private static int activeTrapCount;
    /** 致命一箭就绪剩余 tick（{@code 0} = 没有强化箭可用）。 */
    private static int deadeyeTicks;
    /** 野兽契约的睡眠剩余<b>秒</b>（{@code 0} = 不在睡眠窗口）。注意这里服务端给的就是秒，不做 tick 换算。 */
    private static int beastSleepSeconds;

    private ClientRangerData() {
    }

    /**
     * 由 {@code SyncRangerPacket} 调用，整体覆盖旧值。
     *
     * @param newSelectedTrap      当前选中的陷阱序号（会被夹到合法范围，脏值回退 0）
     * @param newActiveTrapCount   场上已布置的陷阱数
     * @param newDeadeyeTicks      致命一箭就绪剩余 tick
     * @param newBeastSleepSeconds 野兽契约睡眠剩余秒数（服务端已换算成秒，无需再除 20）
     */
    public static void apply(int newSelectedTrap, int newActiveTrapCount,
                             int newDeadeyeTicks, int newBeastSleepSeconds) {
        // 夹取顺序：先把陷阱序号归一（依赖枚举长度），再处理计数与倒计时。
        // 负数一律视为脏值 → 0；超出末尾 → 回退到默认的第一种陷阱（与 byOrdinal 同一口径），
        // 这样即使服务端将来加了第 6 种、客户端还是老版本，也不会画出空白的轮盘格。
        selectedTrapIndex = clamp(newSelectedTrap, 0, RangerTrapType.count() - 1);
        activeTrapCount = Math.max(0, newActiveTrapCount);
        deadeyeTicks = Math.max(0, newDeadeyeTicks);
        beastSleepSeconds = Math.max(0, newBeastSleepSeconds);
    }

    /**
     * 玩家在轮盘里改了选择（<b>本地偏好</b>，不需要等同步就能画出来）。
     *
     * <p>越界同样回退到合法范围的边界值而不是抛异常：轮盘滚动是最容易被连点触发的路径。</p>
     */
    public static void setSelectedTrapIndex(int index) {
        selectedTrapIndex = clamp(index, 0, RangerTrapType.count() - 1);
    }

    /** 断开连接 / 换血誓时清空，防止在主菜单或另一个存档里看到上一个存档的陷阱栏。 */
    public static void reset() {
        selectedTrapIndex = 0;
        activeTrapCount = 0;
        deadeyeTicks = 0;
        beastSleepSeconds = 0;
    }

    public static int getSelectedTrapIndex() {
        return selectedTrapIndex;
    }

    public static int getActiveTrapCount() {
        return activeTrapCount;
    }

    public static int getDeadeyeTicks() {
        return deadeyeTicks;
    }

    public static int getBeastSleepSeconds() {
        return beastSleepSeconds;
    }

    /** 当前选中的陷阱类型（轮盘图标 / 发包时用；序号已被夹在合法范围内，不会是 null）。 */
    public static RangerTrapType getSelectedTrap() {
        return RangerTrapType.byOrdinal(selectedTrapIndex);
    }

    /** 场上是否有已布置的陷阱（HUD / 渲染层用；不看精确数量）。 */
    public static boolean hasActiveTraps() {
        return activeTrapCount > 0;
    }

    /** 是否有致命一箭就绪（准星高亮 / 渲染层用）。 */
    public static boolean isDeadeyeReady() {
        return deadeyeTicks > 0;
    }

    /** 是否处于野兽契约睡眠窗口。 */
    public static boolean isBeastSleeping() {
        return beastSleepSeconds > 0;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
