package com.example.isekai_life.profession;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 炼药师副职业的天赋树。
 *
 * <h2>为什么副职业也有一套树</h2>
 * 需求是「升级后获得与主职业一致的天赋点分配能力」。主职业的「一致」指的是<b>同一套交互</b>：
 * 升级攒点 → 在树上点节点 → 学会常驻生效 → 可以遗忘退点。所以这里没有另造一套成长系统，
 * 而是把主职业技能树那套「列 + 行 + 前置 + 费用」的数据结构照搬过来，只是树更小。
 *
 * <h2>为什么节点效果全是「炼药参数」</h2>
 * 副职业不能碰战斗数值（那是血誓的领域），所以每个节点只改四个数：容量、时长、经验、产量、
 * 药效条数上限。它们全部由 {@link AlchemistTalentRules} 汇总成一个「加成包」，
 * 炼药时由 {@code BrewingService} 取用——节点不需要各自写一段生效代码。
 *
 * <pre>
 *              [1,0] 文火慢熬 ── [2,0] 炉火纯青
 *   [0,1] 本草初识（根）
 *              [1,2] 精准配比 ── [2,2] 一锅双成
 * </pre>
 *
 * <p>根节点在中间一行，上下各一条支线：上面走「品质（时长/经验）」，下面走「产量（药效数/瓶数）」，
 * 玩家一眼能看出这是两条不同的路。总花费 1+1+2+1+2 = 7 点，Lv8 时刚好点满（每级 1 点）。</p>
 *
 * <h2>约定（与 {@code SkillNode} 一致）</h2>
 * <ul>
 *   <li>{@code id} 同时是翻译键后缀（{@code isekai.talent.<id>}）与贴图文件名后缀
 *       （{@code textures/gui/talent_<id>.png}）；</li>
 *   <li>新节点只能追加在末尾：存档存的是 id 字符串；</li>
 *   <li>前置用 id 字符串而不是枚举引用，避免枚举初始化顺序踩坑。</li>
 * </ul>
 */
public enum AlchemistTalent implements ProfessionTalent {

    /**
     * 根节点：本草初识。容量 +2。
     *
     * <p>放在根上而不是末端，是因为「容量」是整棵树的地基：没有它，其他节点学得再早也做不出
     * 双效果药水。默认每种药力剂 4 容量，加上它就是 6，刚好够「2 药效 + 2 增强 + 余量」。</p>
     */
    ROOT("root", 1, 0, 1, null, 2, 0, 0, 0, 0),

    /** 上支线一：文火慢熬。药水效果时长 +20%。 */
    SLOW_SIMMER("slow_simmer", 1, 1, 0, "root", 0, 20, 0, 0, 0),

    /** 上支线终端：炉火纯青。时长再 +20%（与上一级叠乘前的加法汇总），炼制经验 +25%。 */
    MASTERY("mastery", 2, 2, 0, "slow_simmer", 0, 20, 25, 0, 0),

    /** 下支线一：精准配比。一锅可容纳的药效条数上限 +1（4 → 5）。 */
    PRECISION("precision", 1, 1, 2, "root", 0, 0, 0, 0, 1),

    /** 下支线终端：一锅双成。起锅时额外产出 1 瓶（与等级产量叠加）。 */
    DOUBLE_BATCH("double_batch", 2, 2, 2, "precision", 0, 0, 0, 1, 0);

    private final String id;
    private final int cost;
    private final int column;
    private final int row;
    private final String requiredId;
    private final int capacityBonus;
    private final int durationPct;
    private final int xpPct;
    private final int yieldBonus;
    private final int effectLimitBonus;

    AlchemistTalent(String id, int cost, int column, int row, String requiredId,
                    int capacityBonus, int durationPct, int xpPct, int yieldBonus, int effectLimitBonus) {
        this.id = id;
        this.cost = cost;
        this.column = column;
        this.row = row;
        this.requiredId = requiredId;
        this.capacityBonus = capacityBonus;
        this.durationPct = durationPct;
        this.xpPct = xpPct;
        this.yieldBonus = yieldBonus;
        this.effectLimitBonus = effectLimitBonus;
    }

    public String id() {
        return this.id;
    }

    public int cost() {
        return this.cost;
    }

    public int column() {
        return this.column;
    }

    public int row() {
        return this.row;
    }

    public String requiredId() {
        return this.requiredId;
    }

    /** 前置节点；根节点返回 {@code null}。按 id 反查，认不出来时当作根。 */
    public AlchemistTalent required() {
        return this.requiredId == null ? null : byId(this.requiredId);
    }

    public int capacityBonus() {
        return this.capacityBonus;
    }

    public int durationPct() {
        return this.durationPct;
    }

    public int xpPct() {
        return this.xpPct;
    }

    public int yieldBonus() {
        return this.yieldBonus;
    }

    public int effectLimitBonus() {
        return this.effectLimitBonus;
    }

    public String nameKey() {
        return "isekai.talent." + this.id;
    }

    public String descKey() {
        return "isekai.talent." + this.id + ".desc";
    }

    /** 图标路径（相对 {@code assets/isekai_life}），与自检读的是同一条。 */
    public String iconPath() {
        return "textures/gui/talent_" + this.id + ".png";
    }

    public Component displayName() {
        return Component.translatable(this.nameKey());
    }

    public Component description() {
        return Component.translatable(this.descKey());
    }

    /** 按 id 反查；未知值返回 {@code null}（老存档里被删掉的节点直接忽略）。 */
    public static AlchemistTalent byId(String id) {
        if (id != null && !id.isEmpty()) {
            for (AlchemistTalent talent : values()) {
                if (talent.id.equals(id)) {
                    return talent;
                }
            }
        }
        return null;
    }

    /** 全部节点（界面按枚举顺序画；位置由 column/row 决定）。 */
    public static AlchemistTalent[] catalog() {
        return values();
    }

    /** 直接后继节点（"遗忘"要做级联时用）。 */
    public static List<AlchemistTalent> children(AlchemistTalent parent) {
        List<AlchemistTalent> result = new ArrayList<>();
        if (parent == null) {
            return result;
        }
        for (AlchemistTalent talent : values()) {
            if (parent.id.equals(talent.requiredId)) {
                result.add(talent);
            }
        }
        return result;
    }
}
