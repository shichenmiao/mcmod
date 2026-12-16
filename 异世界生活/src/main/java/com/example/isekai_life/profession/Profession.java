package com.example.isekai_life.profession;

import net.minecraft.network.chat.Component;

/**
 * 「副职业」——与 {@link com.example.isekai_life.oath.BloodOath 血誓}并列的第二层身份。
 *
 * <h2>为什么副职业不是第六个血誓</h2>
 * 血誓决定<b>你怎么打架</b>：它换属性、换判定、换技能树，一人只能刻一条。
 * 副职业决定<b>你怎么生产</b>：炼药师不改变任何战斗数值，只影响炼药锅的产量与熟练度。
 * 把两者塞进同一个枚举，会让「刻印血誓」界面多出一堆不该有的按钮，也会逼着
 * 「换血誓要退点」的规则套到生产职业上——那条规则对副职业没有任何意义。
 *
 * <h2>三条不能破的约定（与 {@link com.example.isekai_life.oath.BloodOath} 一致）</h2>
 * <ol>
 *   <li><b>存档写 {@link #id()} 的字符串，不写 ordinal</b>；</li>
 *   <li><b>新常量只能追加在末尾</b>：{@code SyncProfessionPacket} 用 byte 序号传值；</li>
 *   <li><b>id 必须等于贴图文件名后缀</b>：{@link #iconPath()} 拼出
 *       {@code textures/gui/profession_<id>.png}，自检与界面读的是同一条路径。</li>
 * </ol>
 *
 * <h2>「需要某个模组」的职业怎么处理</h2>
 * 锻造师的全部机制都长在匠魂上，缺匠魂时它既不能修习、也不该出现在卡片列表里
 * （见 {@link #isHidden()}）。但「模组在不在」是 Minecraft 才知道的事，而本枚举是
 * 零 MC 依赖的纯类——所以判定绕一道 {@link ProfessionModGate}，由主类在启动时注入。
 */
public enum Profession {

    /** 无副职业。读不出来的脏数据也落到这里。 */
    NONE("none", false, null, "isekai.profession.none"),

    /** 炼药师：炼药锅产线。 */
    ALCHEMIST("alchemist", true, null, "isekai.profession.alchemist"),

    /**
     * 锻造师：匠魂生产链的后勤职业（冶炼 / 铸造 / 强化 / 工具维护）。
     *
     * <p>追加在末尾，不复用 {@code ALCHEMIST} 的序号——网络包按 ordinal 传值。
     * 配方与机制全部依赖匠魂，所以这里挂 {@code tconstruct}。</p>
     */
    FORGESMITH("forgesmith", true, "tconstruct", "isekai.profession.forgesmith"),
    RUNESMITH("runesmith", true, null, "isekai.profession.runesmith"),
    CHEF("chef", true, null, "isekai.profession.chef"),
    WEAVER("weaver", true, null, "isekai.profession.weaver"),
    MINER("miner", true, null, "isekai.profession.miner");

    private final String id;
    private final boolean available;
    private final String requiredMod;
    private final String nameKey;

    Profession(String id, boolean available, String requiredMod, String nameKey) {
        this.id = id;
        this.available = available;
        this.requiredMod = requiredMod;
        this.nameKey = nameKey;
    }

    /** 存档与网络包使用的稳定字符串 id。 */
    public String id() {
        return this.id;
    }

    public String nameKey() {
        return this.nameKey;
    }

    /** 一句话定位（「生产 · 多效果药水」），由 nameKey 拼出，少存一个字段就少一处能写错的地方。 */
    public String roleKey() {
        return this.nameKey + ".role";
    }

    public String descKey() {
        return this.nameKey + ".desc";
    }

    /** 图标贴图路径（相对 {@code assets/isekai_life}）；NONE 没有图标。 */
    public String iconPath() {
        return this == NONE ? null : "textures/gui/profession_" + this.id + ".png";
    }

    public Component displayName() {
        return Component.translatable(this.nameKey);
    }

    public Component role() {
        return Component.translatable(this.roleKey());
    }

    public Component description() {
        return Component.translatable(this.descKey());
    }

    /** 依赖的模组 id；不依赖任何模组时返回 {@code null}。 */
    public String requiredMod() {
        return this.requiredMod;
    }

    /** 是否是一条「修习之后真的有机制」的副职业（NONE 不是）。 */
    public boolean isReal() {
        return this != NONE;
    }

    /**
     * 机制是否落地<b>且</b>依赖的模组在装。
     *
     * <p>{@code false} 时界面按钮置灰、服务端拒绝修习。炼药师恒为 {@code true}
     * （没有外部依赖）；锻造师跟着匠魂走。</p>
     */
    public boolean isAvailable() {
        return this.available && ProfessionModGate.isLoaded(this.requiredMod);
    }

    /**
     * 是否<b>从界面上完全消失</b>（缺匠魂时隐藏锻造师）。
     *
     * <p>只对「有硬模组依赖」的职业生效：缺匠魂时卡片不画出来，
     * 而不是画一个永远灰着的空位——没装匠魂的玩家不该看到一个自己永远点不动的职业。</p>
     *
     * <p>注意与「筹备中」区分：{@code available=false} 且没有模组依赖的条目
     * （未来的占位职业）仍然显示，只是置灰。</p>
     */
    public boolean isHidden() {
        return this.requiredMod != null && !ProfessionModGate.isLoaded(this.requiredMod);
    }

    /** 按存档字符串反查，未知值回落到 NONE。 */
    public static Profession byId(String id) {
        if (id != null && !id.isEmpty()) {
            for (Profession profession : values()) {
                if (profession.id.equals(id)) {
                    return profession;
                }
            }
        }
        return NONE;
    }

    /** 按网络包里的字节序号反查，越界回落到 NONE。 */
    public static Profession byIndex(int index) {
        Profession[] all = values();
        if (index < 0 || index >= all.length) {
            return NONE;
        }
        return all[index];
    }

    /**
     * 副职业界面要显示的全部条目（排除 NONE 与「依赖的模组缺失」的条目）。
     *
     * <p>长度会随装了什么模组变化，所以界面必须按返回数组的长度算布局，
     * 不能写死「两张卡」。</p>
     */
    public static Profession[] catalog() {
        Profession[] all = values();
        int count = 0;
        for (Profession profession : all) {
            if (profession != NONE && !profession.isHidden()) {
                count++;
            }
        }
        Profession[] result = new Profession[count];
        int cursor = 0;
        for (Profession profession : all) {
            if (profession != NONE && !profession.isHidden()) {
                result[cursor++] = profession;
            }
        }
        return result;
    }
}
