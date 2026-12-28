package com.example.isekai_life.backpack;

import com.example.isekai_life.profession.Profession;

import javax.annotation.Nullable;

/**
 * 异世界行囊规格目录（10 款：3 级基础线 + 1 款通用次元仓储线 + 6 款副职业专精线）。
 *
 * <p>本枚举保持<b>零 Minecraft 运行时类依赖</b>（{@link Profession} 同样是零 MC 依赖枚举），
 * 因此可直接由 {@code SelfCheck} 在裸 JVM 中逐项校验槽位数、升级链路与职业映射。</p>
 */
public enum BackpackKind {

    COARSE("coarse_backpack", 18, 1, 0, null, 1),
    MAGEWEAVE("mageweave_backpack", 27, 2, 1, null, 2),
    ASTRAL("astral_backpack", 36, 3, 1, null, 3),

    DIMENSIONAL("dimensional_backpack", 54, 4, 1, null, 4),

    MINER("miner_backpack", 45, 3, 2, Profession.MINER, 4),
    ALCHEMIST("alchemist_backpack", 45, 3, 2, Profession.ALCHEMIST, 4),
    FORGESMITH("forgesmith_backpack", 45, 3, 2, Profession.FORGESMITH, 4),
    CHEF("chef_backpack", 45, 3, 2, Profession.CHEF, 4),
    RUNESMITH("runesmith_backpack", 45, 3, 2, Profession.RUNESMITH, 4),
    WEAVER("weaver_backpack", 45, 3, 3, Profession.WEAVER, 4);

    private final String id;
    private final int mainSlots;
    private final int pluginSlots;
    private final int charmSlots;
    @Nullable
    private final Profession profession;
    private final int tier;

    BackpackKind(String id, int mainSlots, int pluginSlots, int charmSlots,
                 @Nullable Profession profession, int tier) {
        this.id = id;
        this.mainSlots = mainSlots;
        this.pluginSlots = pluginSlots;
        this.charmSlots = charmSlots;
        this.profession = profession;
        this.tier = tier;
    }

    /** 物品注册路径名（不含命名空间）。 */
    public String id() {
        return this.id;
    }

    /** 主存储格数（恒为 9 的整数倍，18 ~ 54）。 */
    public int mainSlots() {
        return this.mainSlots;
    }

    /** 主存储行数（2 ~ 6）。 */
    public int rows() {
        return this.mainSlots / 9;
    }

    /** 通用功能插件槽数量（1 ~ 4）。 */
    public int pluginSlots() {
        return this.pluginSlots;
    }

    /** 饰品挂扣槽数量（0 ~ 3）。 */
    public int charmSlots() {
        return this.charmSlots;
    }

    /** 绑定的生产副职业；通用行囊返回 {@code null}。 */
    @Nullable
    public Profession profession() {
        return this.profession;
    }

    /** 是否为副职业专属行囊。 */
    public boolean isProfessionPack() {
        return this.profession != null;
    }

    /** 阶段层级（1=粗布, 2=魔纹, 3=星辉, 4=终极分叉）。 */
    public int tier() {
        return this.tier;
    }

    /** 魔源织机线性升级目标：粗布 → 魔纹 → 星辉；星辉及终极行囊返回 {@code null}。 */
    @Nullable
    public BackpackKind loomNext() {
        return switch (this) {
            case COARSE -> MAGEWEAVE;
            case MAGEWEAVE -> ASTRAL;
            default -> null;
        };
    }

    @Nullable
    public static BackpackKind byId(@Nullable String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (BackpackKind kind : values()) {
            if (kind.id.equals(id)) {
                return kind;
            }
        }
        return null;
    }
}
