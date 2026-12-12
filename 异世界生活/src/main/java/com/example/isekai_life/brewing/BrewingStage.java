package com.example.isekai_life.brewing;

/**
 * 投料阶段。顺序<b>固定</b>：药力剂 → 药效剂 → 增强剂。
 *
 * <h2>为什么用枚举而不是几个 boolean</h2>
 * 「现在走到第几步」是<b>单一状态</b>：锅里有药效剂就说明药力剂阶段已经关闭。
 * 用三个 boolean 表示就存在 8 种组合，其中 5 种是非法的（比如「有增强剂、没有药效剂」），
 * 每个用到的地方都得自己排除一遍。这里把非法组合直接变成不可表示，判定只剩
 * {@link BrewingRules#canInsert} 一处。
 *
 * <p>阶段一旦前进就不回退：投了药效剂之后不能补药力剂。原因不是「防作弊」，
 * 而是容量必须<b>在投料前</b>确定——否则玩家可以先塞 8 个药效剂，再补 4 颗下界疣把容量追平，
 * 于是「容量」变成了没有成本的资源。</p>
 */
public enum BrewingStage {

    /** 药力剂（如下界疣）：只负责撑容量，本身不给效果。 */
    POWER("isekai.brewing.stage.power"),

    /** 药效剂（如金胡萝卜）：每投一个，药水多一条效果。 */
    EFFECT("isekai.brewing.stage.effect"),

    /** 增强剂（如红石、萤石）：把已有的效果延长或强化。 */
    ENHANCE("isekai.brewing.stage.enhance"),

    /**
     * 修饰剂（火药 / 龙息 / 发酵蜘蛛眼）：改的是「药水本身」——
     * 换容器（普通 → 喷溅 → 滞留）或转换效果（迅捷 → 缓慢）。不直接改等级与时长。
     */
    MODIFIER("isekai.brewing.stage.modifier");

    private final String labelKey;

    BrewingStage(String labelKey) {
        this.labelKey = labelKey;
    }

    /** 聊天栏提示里的中文短名（「药力剂」）。 */
    public String labelKey() {
        return this.labelKey;
    }
}
