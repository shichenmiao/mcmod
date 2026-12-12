package com.example.isekai_life.client;

import com.example.isekai_life.oath.BloodOath;

/**
 * 客户端缓存：服务端推过来的「血誓 / 技能点 / 池当前 / 池上限」。
 *
 * <p>客户端<b>不计算任何东西</b>，只负责显示服务端给的值。任何在客户端算一遍的逻辑
 * （尤其是「我自己扣池子」）都会在延迟和重同步时和服务端分叉，表现是血条抖一下再跳回来。</p>
 */
public final class ClientBerserkerData {

    private static BloodOath oath = BloodOath.NONE;
    private static int points;
    private static double pool;
    private static double cap;

    private ClientBerserkerData() {
    }

    /** 由 {@code SyncBerserkerPacket} 调用。 */
    public static void apply(BloodOath newOath, int newPoints, double newPool, double newCap) {
        oath = newOath == null ? BloodOath.NONE : newOath;
        points = newPoints;
        pool = Math.max(0.0D, newPool);
        cap = Math.max(0.0D, newCap);
    }

    /** 断开连接时清空，防止在主菜单/别的存档里看到上一个存档的血条。 */
    public static void reset() {
        oath = BloodOath.NONE;
        points = 0;
        pool = 0.0D;
        cap = 0.0D;
    }

    public static BloodOath getOath() {
        return oath;
    }

    public static int getPoints() {
        return points;
    }

    public static double getPool() {
        return pool;
    }

    public static double getCap() {
        return cap;
    }

    public static boolean isBerserker() {
        return oath == BloodOath.BERSERKER && cap > 0.0D;
    }
}
