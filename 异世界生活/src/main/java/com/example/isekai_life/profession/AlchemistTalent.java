package com.example.isekai_life.profession;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 炼药师副职业的天赋树（5 节点 / 7 点 / 3×3 网格）。
 *
 * <h2>结构</h2>
 * <pre>
 *              [1,0] 疾饮调配 ── [2,0] 药理升华
 *   [0,1] 本草初识（根）
 *              [1,2] 锋镝浸油 ── [2,2] 百炼毒淬
 * </pre>
 *
 * <p>上支线走「饮药体验」（饮速 → 药效强化与稀释减免），下支线走「刃油」（次数/负面注入 →
 * 免疫稀释/双层油/双倍油效）。总花费 1+1+2+1+2 = 7 点，Lv8 点满。</p>
 *
 * <h2>约定</h2>
 * <ul>
 *   <li>{@code id} 同时是翻译键后缀（{@code isekai.talent.<id>}）与贴图文件名后缀
 *       （{@code textures/gui/talent_<id>.png}）；</li>
 *   <li>新节点只能追加在末尾：存档存的是 id 字符串；</li>
 *   <li>前置用 id 字符串而不是枚举引用，避免枚举初始化顺序踩坑。</li>
 * </ul>
 */
public enum AlchemistTalent implements ProfessionTalent {

    /** 根节点：本草初识。容量 +2，解锁稳定剂与刃油配方。 */
    ROOT("root", 1, 0, 1, null,
            2, 0, 0, 0, 0,
            0, 0, false,
            0, false, false,
            0, false,
            true, false),

    /** 上支线一：疾饮调配。饮用药水速度 +25%，解锁秘药水晶瓶。 */
    SWIFT_BREW("swift_brew", 1, 1, 0, "root",
            0, 0, 0, 0, 0,
            25, 0, false,
            0, false, false,
            0, false,
            false, true),

    /** 上支线终端：药理升华。自身喝药的正面效果等级 +1，稀释惩罚减半。 */
    PHARMA_ASCENSION("pharma_ascension", 2, 2, 0, "swift_brew",
            0, 0, 0, 0, 0,
            0, 1, true,
            0, false, false,
            0, false,
            false, false),

    /** 下支线一：锋镝浸油。刃油次数 +40%，允许注入负面/转化效果。 */
    BLADE_COATING("blade_coating", 1, 1, 2, "root",
            0, 0, 0, 0, 0,
            0, 0, false,
            40, true, false,
            0, false,
            false, false),

    /** 下支线终端：百炼毒淬。免疫熬制刃油稀释，可同时涂 2 层不同刃油，完美格挡/重击双倍油效。 */
    VENOM_TEMPER("venom_temper", 2, 2, 2, "blade_coating",
            0, 0, 0, 0, 0,
            0, 0, false,
            0, false, true,
            1, true,
            false, false);

    private final String id;
    private final int cost;
    private final int column;
    private final int row;
    private final String requiredId;
    private final int capacityBonus;
    private final int effectLimitBonus;
    private final int yieldBonus;
    private final int durationPct;
    private final int xpPct;
    private final int drinkSpeedPct;
    private final int positiveAmplifierBonus;
    private final boolean dilutionHalved;
    private final int oilChargesPct;
    private final boolean allowNegativeOil;
    private final boolean oilImmuneDilution;
    private final int maxOilLayersBonus;
    private final boolean doubleOilOnParryOrCrit;
    private final boolean unlocksStabilizerAndOil;
    private final boolean unlocksElixirVial;

    AlchemistTalent(String id, int cost, int column, int row, String requiredId,
                    int capacityBonus, int effectLimitBonus, int yieldBonus,
                    int durationPct, int xpPct,
                    int drinkSpeedPct, int positiveAmplifierBonus, boolean dilutionHalved,
                    int oilChargesPct, boolean allowNegativeOil, boolean oilImmuneDilution,
                    int maxOilLayersBonus, boolean doubleOilOnParryOrCrit,
                    boolean unlocksStabilizerAndOil, boolean unlocksElixirVial) {
        this.id = id;
        this.cost = cost;
        this.column = column;
        this.row = row;
        this.requiredId = requiredId;
        this.capacityBonus = capacityBonus;
        this.effectLimitBonus = effectLimitBonus;
        this.yieldBonus = yieldBonus;
        this.durationPct = durationPct;
        this.xpPct = xpPct;
        this.drinkSpeedPct = drinkSpeedPct;
        this.positiveAmplifierBonus = positiveAmplifierBonus;
        this.dilutionHalved = dilutionHalved;
        this.oilChargesPct = oilChargesPct;
        this.allowNegativeOil = allowNegativeOil;
        this.oilImmuneDilution = oilImmuneDilution;
        this.maxOilLayersBonus = maxOilLayersBonus;
        this.doubleOilOnParryOrCrit = doubleOilOnParryOrCrit;
        this.unlocksStabilizerAndOil = unlocksStabilizerAndOil;
        this.unlocksElixirVial = unlocksElixirVial;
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

    /** 前置节点；根节点返回 {@code null}。按 id 反查，认不出来时当作根。 */
    public AlchemistTalent required() {
        return this.requiredId == null ? null : byId(this.requiredId);
    }

    // ---- 旧字段（保持向后兼容，当前树中仅 ROOT 有 capacityBonus） ----

    public int capacityBonus() {
        return this.capacityBonus;
    }

    public int effectLimitBonus() {
        return this.effectLimitBonus;
    }

    public int yieldBonus() {
        return this.yieldBonus;
    }

    public int durationPct() {
        return this.durationPct;
    }

    public int xpPct() {
        return this.xpPct;
    }

    // ---- 新分支字段 ----

    public int drinkSpeedPct() {
        return this.drinkSpeedPct;
    }

    public int positiveAmplifierBonus() {
        return this.positiveAmplifierBonus;
    }

    public boolean dilutionHalved() {
        return this.dilutionHalved;
    }

    public int oilChargesPct() {
        return this.oilChargesPct;
    }

    public boolean allowNegativeOil() {
        return this.allowNegativeOil;
    }

    public boolean oilImmuneDilution() {
        return this.oilImmuneDilution;
    }

    public int maxOilLayersBonus() {
        return this.maxOilLayersBonus;
    }

    public boolean doubleOilOnParryOrCrit() {
        return this.doubleOilOnParryOrCrit;
    }

    public boolean unlocksStabilizerAndOil() {
        return this.unlocksStabilizerAndOil;
    }

    public boolean unlocksElixirVial() {
        return this.unlocksElixirVial;
    }

    @Override
    public String nameKey() {
        return "isekai.talent." + this.id;
    }

    @Override
    public String descKey() {
        return "isekai.talent." + this.id + ".desc";
    }

    /** 图标路径（相对 {@code assets/isekai_life}），与自检读的是同一条。 */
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
