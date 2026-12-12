package com.example.isekai_life.profession;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 锻造师的天赋树（5 节点 / 7 点 / Lv8 点满）。
 *
 * <h2>为什么与炼药师同构</h2>
 * 需求是「与主职业一致的天赋点分配能力」。炼药师那棵树已经把玩家教会了：
 * 根在中间、上下两条支线、绿色=已学、金色=可学。锻造师沿用同一套形状与同一套
 * 视觉常量（44px 节点、32px 图标），玩家不需要学第二套界面语言。
 *
 * <pre>
 *              [1,0] 节薪 ── [2,0] 炉心通明
 *   [0,1] 学徒之手（根）
 *              [1,2] 模具巧用 ── [2,2] 一模多铸
 * </pre>
 *
 * <h2>为什么 id 全部带 forge_ 前缀</h2>
 * {@code ProfessionTalentData} 把已学节点存成<b>裸 id 字符串</b>（{@code isekai:talents} 是一个
 * 字符串列表，没有职业字段）。炼药师已经有 {@code mastery}、{@code precision} 这种通用名，
 * 锻造师若再叫 {@code mastery}，{@code byId} 就会串职业——切职业时清空天赋挡住了大部分后果，
 * 但两棵树同时被读取的界面会显示错节点。前缀是零成本的保险，自检里也钉了「id 全局唯一」。
 *
 * <h2>加成字段全是「生产参数」或「印记参数」</h2>
 * 没有一个字段碰攻击力：这是本副职业的红线（见 {@link ForgesmithRules} 的说明）。
 */
public enum ForgesmithTalent implements ProfessionTalent {

    /** 根节点：学徒之手。冶炼与铸造速度 +10%。 */
    APPRENTICE("forge_apprentice", 1, 0, 1, null, 10, 0, 0, 0, 0),

    /** 上支线一：节薪。燃料消耗 −10%。 */
    FUEL("forge_fuel", 1, 1, 0, "forge_apprentice", 0, 10, 0, 0, 0),

    /** 上支线终端：炉心通明。燃料再 −10%，铸造经验 +25%。 */
    HEART("forge_heart", 2, 2, 0, "forge_fuel", 0, 10, 25, 0, 0),

    /** 下支线一：模具巧用。铸模有 25% 概率不消耗。 */
    PATTERN("forge_pattern", 1, 1, 2, "forge_apprentice", 0, 0, 0, 25, 0),

    /** 下支线终端：一模多铸。铸造有 20% 概率额外产出一件。 */
    MULTI("forge_multi", 2, 2, 2, "forge_pattern", 0, 0, 0, 0, 20);

    private final String id;
    private final int cost;
    private final int column;
    private final int row;
    private final String requiredId;
    private final int castSpeedPct;
    private final int fuelPct;
    private final int xpPct;
    private final int patternSavePct;
    private final int extraCastPct;

    ForgesmithTalent(String id, int cost, int column, int row, String requiredId,
                     int castSpeedPct, int fuelPct, int xpPct, int patternSavePct, int extraCastPct) {
        this.id = id;
        this.cost = cost;
        this.column = column;
        this.row = row;
        this.requiredId = requiredId;
        this.castSpeedPct = castSpeedPct;
        this.fuelPct = fuelPct;
        this.xpPct = xpPct;
        this.patternSavePct = patternSavePct;
        this.extraCastPct = extraCastPct;
    }

    @Override
    public String id() {
        return this.id;
    }

    @Override
    public int cost() {
        return this.cost;
    }

    @Override
    public int column() {
        return this.column;
    }

    @Override
    public int row() {
        return this.row;
    }

    @Override
    public String requiredId() {
        return this.requiredId;
    }

    /** 前置节点；根节点返回 {@code null}。 */
    public ForgesmithTalent required() {
        return this.requiredId == null ? null : byId(this.requiredId);
    }

    public int castSpeedPct() {
        return this.castSpeedPct;
    }

    public int fuelPct() {
        return this.fuelPct;
    }

    public int xpPct() {
        return this.xpPct;
    }

    public int patternSavePct() {
        return this.patternSavePct;
    }

    public int extraCastPct() {
        return this.extraCastPct;
    }

    @Override
    public String nameKey() {
        return "isekai.talent." + this.id;
    }

    @Override
    public String descKey() {
        return "isekai.talent." + this.id + ".desc";
    }

    @Override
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
    public static ForgesmithTalent byId(String id) {
        if (id != null && !id.isEmpty()) {
            for (ForgesmithTalent talent : values()) {
                if (talent.id.equals(id)) {
                    return talent;
                }
            }
        }
        return null;
    }

    public static ForgesmithTalent[] catalog() {
        return values();
    }

    /** 直接后继节点（"遗忘"要做级联时用）。 */
    public static List<ForgesmithTalent> children(ForgesmithTalent parent) {
        List<ForgesmithTalent> result = new ArrayList<>();
        if (parent == null) {
            return result;
        }
        for (ForgesmithTalent talent : values()) {
            if (parent.id.equals(talent.requiredId)) {
                result.add(talent);
            }
        }
        return result;
    }
}
