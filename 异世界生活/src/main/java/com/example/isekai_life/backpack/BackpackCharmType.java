package com.example.isekai_life.backpack;

import javax.annotation.Nullable;

/**
 * 行囊专属新探索挂件枚举（零 MC 依赖）。
 *
 * <p>注：行囊挂扣槽除支持本枚举对应的 5 款专属挂件外，还通过物品标签
 * {@code #isekai_life:backpack_hangable} 兼容 {@code alchemy_ring}（永效炼金戒指）与
 * {@code guild_charm}（旅人护符）。</p>
 */
public enum BackpackCharmType {

    /** 旅人风向铃：脱战 5 秒后 +15% 移速与 +0.5 跨步高度，进战立即移除。 */
    WIND_BELL("charm_wind_bell"),

    /** 微光矿灯挂坠：所处方块光照 <= 6 时持续赋予柔和夜视。 */
    MINER_LANTERN("charm_miner_lantern"),

    /** 招财黑猫铃：+1 幸运，拾取本模组货币直接折算存入公会钱包。 */
    LUCKY_CAT_BELL("charm_lucky_cat_bell"),

    /** 公会资深铭牌：冒险者大厅委托金币结算 +10%。 */
    SENIOR_BADGE("charm_senior_badge"),

    /** 羽落缓降扣：减免 25% 摔落伤害，且行囊掉落物免疫火/岩浆/爆炸销毁。 */
    FEATHER_CLASP("charm_feather_clasp");

    private final String id;

    BackpackCharmType(String id) {
        this.id = id;
    }

    public String id() {
        return this.id;
    }

    @Nullable
    public static BackpackCharmType byId(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (BackpackCharmType type : values()) {
            if (type.id.equals(id)) {
                return type;
            }
        }
        return null;
    }
}
