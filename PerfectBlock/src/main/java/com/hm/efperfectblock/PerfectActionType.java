package com.hm.efperfectblock;

/**
 * 完美动作的类型。作为公开 API 的一部分，枚举常量名保持不变（外部模组会依赖它判断事件类型）。
 */
public enum PerfectActionType {
    /** 完美格挡：进入格挡窗口内被攻击且这次攻击被成功格挡（伤害被吞）。 */
    PERFECT_BLOCK("perfect_block"),
    /** 完美闪避：进入闪避（翻滚）窗口内成功闪避一次攻击。 */
    PERFECT_DODGE("perfect_dodge");

    private final String id;

    PerfectActionType(String id) {
        this.id = id;
    }

    /** 配置项 / 日志里使用的稳定字符串 id。 */
    public String id() {
        return this.id;
    }
}
