package com.example.isekai_life.client;

/**
 * 客户端缓存：刺客连击流的「影子点 / 上限 / 残影数 / 残影保护 / 影舞剩余 tick」。
 *
 * <h2>为什么单独开一份，而不是塞进 {@link ClientBerserkerData}</h2>
 * 那两个类服务的是不同职业的不同资源：狂战士是「血池」，刺客是「影子点」。混在一个类里
 * 会让「换血誓之后旧字段没清干净」变成一类隐蔽 bug（例如转职业后 HUD 还在画上一职业的资源）。
 * 分开之后 {@link #reset()} 各管各的，语义清晰。
 *
 * <h2>客户端不计算任何东西</h2>
 * 这里<b>只存服务端推过来的值</b>。任何在客户端自己加减影子点 / 自己倒计影舞的写法，
 * 都会在延迟、掉包、重同步时和服务端分叉，表现是 HUD 抖一下再跳回来。
 * 影舞剩余时间也用服务端给的 {@code shadowDanceTicks}，不做本地递减。
 *
 * <h2>谁写它</h2>
 * 只有 {@code SyncAssassinComboPacket#handle} 调用 {@link #apply}，
 * 断开连接时由客户端事件调用 {@link #reset()}（与血池缓存同一套清理时机）。
 */
public final class ClientAssassinComboData {

    private static int shadowPoints;
    private static int maxShadowPoints;
    private static int mirageCount;
    private static boolean mirageProtected;
    private static int shadowDanceTicks;

    private ClientAssassinComboData() {
    }

    /**
     * 由 {@code SyncAssassinComboPacket} 调用，整体覆盖旧值。
     *
     * @param newShadowPoints    当前影子点
     * @param newMaxShadowPoints 影子点上限（0 表示「这个职业没这套资源」，HUD 应整体隐藏）
     * @param newMirageCount     现存残影数量
     * @param newMirageProtected 残影是否处于保护期（受击不消耗）
     * @param newShadowDanceTicks 影舞剩余 tick，0 表示未处于影舞
     */
    public static void apply(int newShadowPoints, int newMaxShadowPoints,
                             int newMirageCount, boolean newMirageProtected,
                             int newShadowDanceTicks) {
        // 夹住负值 / 超上限：脏包或服务端数值调整期间的中间态不该让 HUD 画出负数格
        shadowPoints = clamp(newShadowPoints, 0, Math.max(0, newMaxShadowPoints));
        maxShadowPoints = Math.max(0, newMaxShadowPoints);
        mirageCount = Math.max(0, newMirageCount);
        mirageProtected = newMirageProtected;
        shadowDanceTicks = Math.max(0, newShadowDanceTicks);
    }

    /** 断开连接 / 换血誓时清空，防止在主菜单或另一个存档里看到上一个存档的资源条。 */
    public static void reset() {
        shadowPoints = 0;
        maxShadowPoints = 0;
        mirageCount = 0;
        mirageProtected = false;
        shadowDanceTicks = 0;
    }

    public static int getShadowPoints() {
        return shadowPoints;
    }

    public static int getMaxShadowPoints() {
        return maxShadowPoints;
    }

    public static int getMirageCount() {
        return mirageCount;
    }

    public static boolean isMirageProtected() {
        return mirageProtected;
    }

    public static int getShadowDanceTicks() {
        return shadowDanceTicks;
    }

    /** 是否处于影舞状态（HUD / 渲染层用；不看剩余 tick 的精确值）。 */
    public static boolean isShadowDancing() {
        return shadowDanceTicks > 0;
    }

    /** 是否该显示这套资源（上限为 0 时说明当前职业不用它）。 */
    public static boolean isActive() {
        return maxShadowPoints > 0;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
