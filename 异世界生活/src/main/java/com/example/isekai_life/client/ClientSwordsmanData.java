package com.example.isekai_life.client;

/**
 * 客户端缓存：剑士共享基础层的「盾层数 / 刃层数 / 刃上限 / 余震 / 盾誓 / 不动如山」。
 *
 * <h2>为什么单独开一份，而不是塞进 {@link ClientAssassinComboData} / {@link ClientBerserkerData}</h2>
 * 与那两个类的划分理由相同：不同职业 = 不同资源。混在一个类里会让「换血誓之后旧字段没清干净」
 * 变成一类隐蔽 bug（转职业后 HUD 还在画上一职业的资源条）。分开之后 {@link #reset()} 各管各的。
 *
 * <h2>客户端不计算任何东西</h2>
 * 这里<b>只存服务端推过来的值</b>。任何在客户端自己加减层数 / 自己倒计余震或堡垒时间的写法，
 * 都会在延迟、掉包、重同步时和服务端分叉，表现是 HUD 抖一下再跳回来。
 * 三个 tick 字段都用服务端给的绝对值，不做本地递减。
 *
 * <h2>谁写它</h2>
 * 只有 {@code SyncSwordsmanPacket#handle} 调用 {@link #apply}；断开连接时由客户端事件
 * 调用 {@link #reset()}（与刺客 / 狂战士两份缓存同一套清理时机）。
 */
public final class ClientSwordsmanData {

    /** 盾卫流：当前盾层数（盾誓/不动如山期间生成，随受击消耗）。 */
    private static int shieldStacks;
    /** 剑势流：当前刃层数（命中累积，用于余震结算）。 */
    private static int bladeStacks;
    /** 剑势流：刃层数上限；{@code 0} 表示「这个流派没有这套资源」，HUD 应整体隐藏。 */
    private static int bladeMaxStacks;
    /** 刃之余震剩余 tick（{@code 0} = 未处于余震窗口）。 */
    private static int aftershockTicks;
    /** 盾誓剩余 tick（{@code 0} = 不在盾誓状态）。 */
    private static int bulwarkTicks;
    /** 不动如山剩余 tick（{@code 0} = 不在不动如山状态）。 */
    private static int fortressTicks;

    private ClientSwordsmanData() {
    }

    /**
     * 由 {@code SyncSwordsmanPacket} 调用，整体覆盖旧值。
     *
     * @param newShieldStacks   当前盾层数
     * @param newBladeStacks    当前刃层数（会被夹到 {@code [0, newBladeMaxStacks]}）
     * @param newBladeMaxStacks 刃层数上限；{@code 0} 表示当前流派不用这套资源
     * @param newAftershockTicks 刃之余震剩余 tick
     * @param newBulwarkTicks   盾誓剩余 tick
     * @param newFortressTicks  不动如山剩余 tick
     */
    public static void apply(int newShieldStacks, int newBladeStacks, int newBladeMaxStacks,
                             int newAftershockTicks, int newBulwarkTicks, int newFortressTicks) {
        // 夹住负值 / 超上限：脏包或服务端数值调整期间的中间态不该让 HUD 画出负数格。
        // 上限先归一（不能为负），再拿它夹层数——顺序反了会让「上限为 0 时层数仍 >0」漏过去。
        bladeMaxStacks = Math.max(0, newBladeMaxStacks);
        shieldStacks = Math.max(0, newShieldStacks);
        bladeStacks = clamp(newBladeStacks, 0, bladeMaxStacks);
        aftershockTicks = Math.max(0, newAftershockTicks);
        bulwarkTicks = Math.max(0, newBulwarkTicks);
        fortressTicks = Math.max(0, newFortressTicks);
    }

    /** 断开连接 / 换血誓时清空，防止在主菜单或另一个存档里看到上一个存档的资源条。 */
    public static void reset() {
        shieldStacks = 0;
        bladeStacks = 0;
        bladeMaxStacks = 0;
        aftershockTicks = 0;
        bulwarkTicks = 0;
        fortressTicks = 0;
    }

    public static int getShieldStacks() {
        return shieldStacks;
    }

    public static int getBladeStacks() {
        return bladeStacks;
    }

    public static int getBladeMaxStacks() {
        return bladeMaxStacks;
    }

    public static int getAftershockTicks() {
        return aftershockTicks;
    }

    public static int getBulwarkTicks() {
        return bulwarkTicks;
    }

    public static int getFortressTicks() {
        return fortressTicks;
    }

    /** 是否处于刃之余震窗口（HUD / 渲染层用；不看剩余 tick 的精确值）。 */
    public static boolean isAftershocking() {
        return aftershockTicks > 0;
    }

    /** 是否处于盾誓状态。 */
    public static boolean isBulwarkVowing() {
        return bulwarkTicks > 0;
    }

    /** 是否处于不动如山状态。 */
    public static boolean isImmovable() {
        return fortressTicks > 0;
    }

    /** 是否该显示刃资源（上限为 0 时说明当前流派不用它）。 */
    public static boolean isBladeActive() {
        return bladeMaxStacks > 0;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
