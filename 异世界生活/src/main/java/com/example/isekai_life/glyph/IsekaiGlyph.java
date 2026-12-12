package com.example.isekai_life.glyph;

/**
 * 本模组自有的魔符目录（对应新生魔艺的 {@code AbstractSpellPart}）。
 *
 * <h2>为什么要另开一份目录，而不是直接写 {@code new LocateGlyph()}</h2>
 * 新生魔艺的魔符是<b>运行时对象</b>（{@code AbstractSpellPart} 的子类实例：效果、施法方式或增强），
 * 它只在装了那个模组时才存在。本工程有两条硬约束：
 * <ol>
 *   <li>没装新生魔艺时，整个 {@code compat} 包都不许被加载（一加载就 {@code NoClassDefFoundError}，
 *       见 {@code ArsNouveauListener} 的类注释）；</li>
 *   <li>所有能用 {@code selfCheck} 断言的规则必须零 MC 依赖。</li>
 * </ol>
 * 所以「魔符有哪些、叫什么、多少魔力、被哪个天赋解锁」放在这份纯 Java 枚举里，
 * 只有真正要注册给新生魔艺的那一刻才由 {@code compat.ArsGlyphCompat} 把这行数据翻译成
 * {@code AbstractSpellPart} 实例。删掉新生魔艺，目录与解锁规则照常存在，只是这条魔符不会被注册
 * （定位的意义是改写新生魔艺的施法目标，没有那个模组就无从谈起）。
 *
 * <h2>命名约定（与新生魔艺完全一致）</h2>
 * 新生魔艺的本地化键是 {@code <namespace>.glyph_name.<registryPath>} 与
 * {@code <namespace>.glyph_desc.<registryPath>}（由 {@code AbstractSpellPart#getLocalizationKey()}
 * 用注册名拼出来，见该类的反编译）。所以这里的 {@link #nameKey()} 必须与
 * {@link #registryPath()} 严格对应，否则会出现「法术书里显示原始 key」。
 * {@code GlyphChecks} 会逐条核对这一点。
 *
 * <h2>加第二个魔符要动哪里</h2>
 * <ol>
 *   <li>在末尾追加一行常量（新常量只能追加，理由同 {@code BloodOath}：id 是存档/网络里的稳定值）；</li>
 *   <li>在 {@code SkillNode} 追加一个解锁节点，并把它的 id 填进这一行的 {@code unlockNode}；</li>
 *   <li>在 {@code compat.ArsGlyphCompat} 里加一个 {@code AbstractSpellPart} 子类
 *       （效果 / 施法方式 / 增强，取决于这条魔符要做什么）并在 {@code register()} 注册；</li>
 *   <li>补 {@code isekai_life.glyph_name.*} / {@code isekai_life.glyph_desc.*} 两条翻译。</li>
 * </ol>
 */
public enum IsekaiGlyph {

    /**
     * 定位魔符：一个<b>增强</b>，紧跟在施法方式后面决定这次法术落在哪里。
     *
     * <p>0.9.0 起它不再是效果。作为增强，它在 {@code SpellResolveEvent.Pre} 里按施法方式分四路：
     * 「足下」把目标改到脚所在格并记录锚点；「弹射物 / 接触」把命中点记成锚点；
     * 「自身」把整条法术重定向到已记录的锚点（没有锚点或跨维度时取消这次施法）。</p>
     *
     * <p>它<b>不延迟</b>。延迟交给法术书里原生的延时魔符：延时魔符会把当前命中结果锁进
     * {@code DelayedSpellEvent}，到点再 resume。所以「接触 + 定位 → 延时 → 尖牙」就是
     * 「在标记点几秒后放一次尖牙」——不需要我们自己做计时器、存档或过期。</p>
     *
     * <p>「定点延时攻击」与「延时放置方块」仍是同一套：区别只在链里放的是火焰类还是放置类，
     * 以及延时魔符放在第几格。</p>
     */
    LOCATE("locate", 10, "magician_glyph_locate");

    /** 本地化键的命名空间。必须与 {@code IsekaiLife.MOD_ID} 一致（本类零 MC 依赖，不能引用那个常量）。 */
    public static final String NAMESPACE = "isekai_life";

    private final String id;
    private final int manaCost;
    private final String unlockNodeId;

    IsekaiGlyph(String id, int manaCost, String unlockNodeId) {
        this.id = id;
        this.manaCost = manaCost;
        this.unlockNodeId = unlockNodeId;
    }

    /** 短 id（命令补全、日志用），同时也是注册路径的后缀。 */
    public String id() {
        return this.id;
    }

    /**
     * 注册路径：{@code glyph_locate}。
     *
     * <p>新生魔艺自己的魔符全都以 {@code glyph_} 开头（{@code ars_nouveau:glyph_break}），
     * 我们保持同样的前缀，这样它在法术书、JEI、日志里与原生魔符是同一副长相。</p>
     */
    public String registryPath() {
        return "glyph_" + this.id;
    }

    /** 注册名 {@code isekai_life:glyph_locate}。 */
    public String registryName() {
        return NAMESPACE + ":" + this.registryPath();
    }

    /** 施放一次的魔力消耗（与新生魔艺 {@code AbstractSpellPart#getDefaultManaCost()} 同一口径）。 */
    public int manaCost() {
        return this.manaCost;
    }

    /** 解锁它的技能树节点 id。没学这个节点就用不了（{@link GlyphRules#canCast}）。 */
    public String unlockNodeId() {
        return this.unlockNodeId;
    }

    /** 魔符名翻译键，与新生魔艺的 {@code getLocalizationKey()} 完全同构。 */
    public String nameKey() {
        return NAMESPACE + ".glyph_name." + this.registryPath();
    }

    /** 魔符描述翻译键，同上（新生魔艺的手册页正文也读这个键）。 */
    public String descKey() {
        return NAMESPACE + ".glyph_desc." + this.registryPath();
    }

    /**
     * 按 id 反查，未知值返回 {@code null}。
     *
     * <p>同时接受 {@code locate} 与 {@code glyph_locate} 两种写法：命令里玩家更可能照着
     * 法术书上的名字敲后者，而内部数据一律用前者。</p>
     */
    public static IsekaiGlyph byId(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        String trimmed = id.trim();
        for (IsekaiGlyph glyph : values()) {
            if (glyph.id.equals(trimmed) || glyph.registryPath().equals(trimmed)) {
                return glyph;
            }
        }
        return null;
    }
}
