package com.example.isekai_life.oath;

import net.minecraft.network.chat.Component;

/**
 * 「血誓」——本模组的职业/流派单位。
 *
 * <h2>目录 vs 已实现</h2>
 * 六条职业现在都有实际机制：
 * <ul>
 *   <li>{@link #BERSERKER}：护甲换血 + 两条平行流派；</li>
 *   <li>{@link #ASSASSIN}：匕首处决 + 影子形态（0.3 起）；</li>
 *   <li>{@link #SWORDSMAN} / {@link #PRIEST} / {@link #RANGER}：当前版本起各有首个流派根节点
 *       （盾卫 / 治愈与伤害 / 极限与迅捷），所以 {@code available} 已打开；</li>
 *   <li>{@link #MAGICIAN}：以「新生魔艺」的魔符作战，本轮开放第一个自有魔符「定位魔符」。</li>
 * </ul>
 *
 * <p>保留 {@code available} 这个开关而不是直接删掉：以后再加职业时，仍然可以先把名字、图标、
 * 一句话描述放进目录，等机制落地那天再翻成 {@code true}——界面、命令补全、服务端校验都读同一份数据，
 * 不会出现「界面有、命令没有」。</p>
 *
 * <h2>三条不能破的约定</h2>
 * <ol>
 *   <li><b>存档用 {@link #id()} 而不是 {@link #ordinal()}</b>：ordinal 一旦在枚举中间插值
 *       就会让老存档全部错位，字符串 id 不会。</li>
 *   <li><b>新常量只能追加在末尾</b>：{@code SyncBerserkerPacket} 与 {@code RequestOathPacket}
 *       用 byte 序号传血誓，中间插值会让新旧端把序号解成不同职业。</li>
 *   <li><b>id 必须等于贴图文件名后缀</b>：{@link #iconPath()} 由 id 拼出
 *       {@code textures/gui/class_<id>.png}，自检会逐条核对资源是否存在。</li>
 * </ol>
 */
public enum BloodOath {

    /** 无流派。存档里写 "none"，读不出来的脏数据也落到这里。 */
    NONE("none", 0, false, "isekai.oath.none", "isekai.oath.none.desc"),

    /** 狂战士：护甲全部转化为额外血量，造成的伤害等额回填额外血量。 */
    BERSERKER("berserker", 1, true, "isekai.oath.berserker", "isekai.oath.berserker.desc"),

    /** 剑士：盾卫流派（挑衅 + 盾牌反击），当前版本起可刻印。 */
    SWORDSMAN("swordsman", 1, true, "isekai.oath.swordsman", "isekai.oath.swordsman.desc"),

    /** 刺客：护甲只发挥 20%，潜行隐身、身后处决。0.3 起可用。 */
    ASSASSIN("assassin", 1, true, "isekai.oath.assassin", "isekai.oath.assassin.desc"),

    /** 牧师：治愈流派（治疗强化）与伤害流派（治疗转扣血），当前版本起可刻印。 */
    PRIEST("priest", 1, true, "isekai.oath.priest", "isekai.oath.priest.desc"),

    /** 游侠：极限流派（以生存换输出）与迅捷流派（闪避流），当前版本起可刻印。 */
    RANGER("ranger", 1, true, "isekai.oath.ranger", "isekai.oath.ranger.desc"),

    /**
     * 魔法师：以「新生魔艺」的魔符作战，用天赋逐个解锁<b>本模组自有的魔符</b>。
     *
     * <p>本轮开放第一个魔符「定位魔符」（{@code glyph.IsekaiGlyph#LOCATE}）：施放后把
     * 施法者脚下的方块坐标写进玩家存档，供后续魔符或机制读取。</p>
     *
     * <p><b>为什么追加在最后</b>：{@code SyncBerserkerPacket} / {@code RequestOathPacket} 用
     * byte 序号传血誓，中间插值会让新旧端把序号解成不同职业（见类顶部第 2 条约定）。
     * 追加在末尾时老端的序号全部不变，新职业只是「老端不认识的一个更大的序号」——
     * 老端会回落到 {@link #NONE}，不会错位成别人。</p>
     */
    MAGICIAN("magician", 1, true, "isekai.oath.magician", "isekai.oath.magician.desc");

    private final String id;
    private final int pointCost;
    private final boolean available;
    private final String nameKey;
    private final String descKey;

    BloodOath(String id, int pointCost, boolean available, String nameKey, String descKey) {
        this.id = id;
        this.pointCost = pointCost;
        this.available = available;
        this.nameKey = nameKey;
        this.descKey = descKey;
    }

    /** 存档与网络包使用的稳定字符串 id。 */
    public String id() {
        return this.id;
    }

    /** 刻印这条血誓需要多少技能点。 */
    public int pointCost() {
        return this.pointCost;
    }

    public String nameKey() {
        return this.nameKey;
    }

    public String descKey() {
        return this.descKey;
    }

    /**
     * 定位短句的翻译键（「坦克 · 护甲换血」这种一行字），界面卡片详情用。
     *
     * <p>直接由 {@link #nameKey} 拼出来，不另存一个字段：少一个字段就少一处能写错的地方。</p>
     */
    public String roleKey() {
        return this.nameKey + ".role";
    }

    /**
     * 职业图标的贴图路径（相对 {@code assets/isekai_life}）；{@link #NONE} 没有图标，返回 {@code null}。
     *
     * <p>{@code BloodOathScreen} 与 {@code ClassCatalogChecks} 都走这里，
     * 保证「界面画的」和「自检查的」永远是同一张图。</p>
     */
    public String iconPath() {
        return this == NONE ? null : "textures/gui/class_" + this.id + ".png";
    }

    public Component displayName() {
        return Component.translatable(this.nameKey);
    }

    public Component description() {
        return Component.translatable(this.descKey);
    }

    /** 定位短句（坦克 / 爆发 / 治疗 …），未翻译时回落到 key 本身。 */
    public Component role() {
        return Component.translatable(this.roleKey());
    }

    /** 是否是一条「点了就有实际效果」的血誓（NONE 不是）。 */
    public boolean isReal() {
        return this != NONE;
    }

    /** 机制是否已经落地：{@code true} 才能刻印。 */
    public boolean isAvailable() {
        return this.available;
    }

    /** 按存档字符串反查；未知值一律回落到 {@link #NONE}，绝不让脏存档把玩家卡死。 */
    public static BloodOath byId(String id) {
        if (id != null && !id.isEmpty()) {
            for (BloodOath oath : values()) {
                if (oath.id.equals(id)) {
                    return oath;
                }
            }
        }
        return NONE;
    }

    /** 按网络包里的字节序号反查，越界回落到 NONE。 */
    public static BloodOath byIndex(int index) {
        BloodOath[] all = values();
        if (index < 0 || index >= all.length) {
            return NONE;
        }
        return all[index];
    }

    /**
     * 职业选择界面要显示的全部卡片（6 条，按枚举顺序，排除 NONE）。
     *
     * <p>含「筹备中」的职业：界面上要让人看见还有哪些职业，而不是只看见一个狂战士。</p>
     */
    public static BloodOath[] catalog() {
        BloodOath[] all = values();
        BloodOath[] result = new BloodOath[all.length - 1];
        int cursor = 0;
        for (BloodOath oath : all) {
            if (oath != NONE) {
                result[cursor++] = oath;
            }
        }
        return result;
    }

    /** 真正可以刻印的血誓（命令补全 / 服务端校验用）。 */
    public static BloodOath[] selectable() {
        BloodOath[] all = values();
        int count = 0;
        for (BloodOath oath : all) {
            if (oath.available) {
                count++;
            }
        }
        BloodOath[] result = new BloodOath[count];
        int cursor = 0;
        for (BloodOath oath : all) {
            if (oath.available) {
                result[cursor++] = oath;
            }
        }
        return result;
    }
}
