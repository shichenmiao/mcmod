package com.example.isekai_life.skill;

/**
 * 「完美格挡组」（efperfectblock）的接入状态。
 *
 * <h2>0.5.4：从反射改成了公开事件</h2>
 * 1.0.0 时代那个模组没有任何对外 API，我们只能反射它内部的
 * {@code PerfectBlockHandler.STATES[uuid].lastFeedbackTick}。
 * 1.3.0 重构后那个字段改名成 {@code firedStartTick} 且语义变了，反射桥当场失效；
 * 同时它提供了公开事件 {@code com.hm.efperfectblock.PerfectActionEvent} 与
 * {@code PerfectActionType.PERFECT_DODGE}。
 *
 * <p>所以现在真正的接入点是 {@code com.example.isekai_life.compat.PerfectBlockListener}
 * （编译期 {@code compileOnly} 依赖 + 运行时存在性判断 + 手动注册）。
 * 这个类只剩「状态上报」一个职责：给 {@code /isekai assassin} 显示一行状态。</p>
 */
public final class PerfectBlockBridge {

    private static volatile boolean attached;

    private PerfectBlockBridge() {
    }

    /** 由 {@code IsekaiLife} 在注册监听器成功后调用。 */
    public static void markAttached() {
        attached = true;
    }

    /** 公开事件监听是否已接入（= 装了那个模组且注册成功）。 */
    public static boolean isInstalled() {
        return attached;
    }

    /** 供命令显示的一行状态。 */
    public static String statusLine() {
        return attached ? "公开事件已接入" : "未接入（未安装完美格挡组）";
    }
}
