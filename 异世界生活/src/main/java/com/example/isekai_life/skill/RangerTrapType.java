package com.example.isekai_life.skill;

/**
 * 游侠陷阱种类目录——<b>纯逻辑，不引用任何 Minecraft 类</b>。
 *
 * <h2>为什么单独开一个枚举</h2>
 * 与 {@link WeaponRules} / {@link KeySlotRouter} 同一个理由：这份「陷阱有哪些、怎么显示」
 * 要同时被服务端布置逻辑、客户端轮盘界面、以及 {@code gradlew selfCheck} 的断言三处使用，
 * 而断言跑在零 MC 依赖的 classpath 上。枚举只带字符串与颜色，类加载不触碰 {@code Item} /
 * {@code Component}，所以可以直接被无头测试 import。
 *
 * <h2>id 与翻译键</h2>
 * <p>{@code id} 同时是翻译键后缀（{@code isekai.trap.<id>}）与贴图文件名后缀
 * （{@code textures/gui/trap_<id>.png}），与 {@link SkillNode} 的
 * 「id = 翻译键后缀 = 贴图后缀」是同一条约定，自检可以按同一套规则核对资源。</p>
 *
 * <h2>ordinal 的用法与风险</h2>
 * <p>{@link #byOrdinal(int)} 是给 {@code RangerTrapPacket} 用的：客户端在轮盘里选中的是
 * 「第几个」，天然是序号而不是名字。⚠ 风险是<b>枚举顺序漂移</b>——将来在中间插入一种陷阱，
 * 老客户端就会把「第 3 个」读成另一种。两道防线：</p>
 * <ol>
 *   <li>新陷阱<b>只能追加在末尾</b>（与 {@link SkillNode} 的追加纪律一致）；</li>
 *   <li>{@link #byOrdinal(int)} 对任何越界值回退到 {@link #BEAR_TRAP}，脏包只会「布置错陷阱」，
 *       不会抛 {@code ArrayIndexOutOfBounds} 把一次右键变成掉线。</li>
 * </ol>
 *
 * <h2>颜色</h2>
 * <p>{@link #color()} 是 RGB（不含 alpha），只用于轮盘选中框、HUD 图标底色与陷阱粒子染色，
 * <b>不影响任何数值</b>。</p>
 */
public enum RangerTrapType {

    /** 捕兽夹：把目标夹在原地，是最基础的定身陷阱（默认选项 / 回退值）。 */
    BEAR_TRAP("bear_trap", 0x8B4513),

    /** 震荡陷阱：范围击退 + 短时迟滞，用来断开贴脸的敌人。 */
    CONCUSSION_TRAP("concussion_trap", 0xB0C4DE),

    /** 荆棘毒刺：踩中后持续中毒 + 减速，走「磨血」路线。 */
    THORN_VENOM_TRAP("thorn_venom_trap", 0x2E8B57),

    /** 狩猎陷阱：对目标叠「狩猎陷阱易伤」，与 {@code HUNTING_TRAP_VULN} 效果配套。 */
    HUNTING_TRAP("hunting_trap", 0xFF6B35),

    /** 误导陷阱：把目标仇恨/寻路引向别处，纯脱身用，伤害最低。 */
    MISDIRECT_TRAP("misdirect_trap", 0x9932CC);

    private final String id;
    private final int color;

    RangerTrapType(String id, int color) {
        this.id = id;
        this.color = color;
    }

    /** 稳定字符串 id，同时用作翻译键后缀与贴图名后缀。 */
    public String id() {
        return this.id;
    }

    /** 轮盘 / HUD / 粒子用的 RGB 颜色（不含 alpha）。 */
    public int color() {
        return this.color;
    }

    /** 翻译键：{@code isekai.trap.<id>}。 */
    public String nameKey() {
        return "isekai.trap." + this.id;
    }

    /** 说明翻译键：{@code isekai.trap.<id>.desc}。 */
    public String descKey() {
        return this.nameKey() + ".desc";
    }

    /** 贴图路径（相对 {@code assets/isekai_life}），与 {@link SkillNode#iconPath()} 同一套规则。 */
    public String iconPath() {
        return "textures/gui/trap_" + this.id + ".png";
    }

    /** 一共有几种陷阱（客户端夹取「当前选中序号」时用，避免硬编码 5）。 */
    public static int count() {
        return values().length;
    }

    /**
     * 按序号取陷阱；越界（负数 / 超过末尾）一律回退到 {@link #BEAR_TRAP}。
     *
     * <p>回退而不是抛异常，是因为调用点全是「网络包 decode 之后」或「客户端轮盘选中」，
     * 属于不可信输入：抛一次就等于让一次按键变成掉线。</p>
     */
    public static RangerTrapType byOrdinal(int idx) {
        RangerTrapType[] all = values();
        if (idx < 0 || idx >= all.length) {
            return BEAR_TRAP;
        }
        return all[idx];
    }

    /** 按 id 反查；未知值返回 {@code null}（与 {@link SkillNode#byId(String)} 同一口径）。 */
    public static RangerTrapType byId(String id) {
        if (id != null) {
            for (RangerTrapType type : values()) {
                if (type.id.equals(id)) {
                    return type;
                }
            }
        }
        return null;
    }
}
