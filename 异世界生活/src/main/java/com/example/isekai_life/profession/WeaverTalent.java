package com.example.isekai_life.profession;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 织者的天赋树（3 分支 / 9 节点）。
 *
 * <pre>
 *   A 精纺省料  [0,0] 精纺 ── [1,0] 惜料 ── [2,0] 草木亲和
 *   B 魔源自愈  [0,1] 魔源织线 ── [1,1] 溢流导引 ── [2,1] 活性香囊
 *   C 精密扩容  [0,2] 双线密缝 ── [1,2] 暗袋 ── [2,2] 织梦者
 * </pre>
 *
 * <p>id 全部带 {@code weaver_} 前缀以保证跨职业唯一。加成留在本枚举里，
 * 由 {@link WeaverRules} 汇总。三条分支相互独立，每列 1/1/2 点。</p>
 */
public enum WeaverTalent implements ProfessionTalent {

    /** A1：精纺。材料消耗 -15%。 */
    A1_FINE_SPINNING("weaver_fine_spinning", 1, 0, 0, null, 15, 0, 0, 0, 0, 0, 0, 0),

    /** A2：惜料。材料消耗再 -20%。 */
    A2_SOURCE_THRIFT("weaver_source_thrift", 1, 1, 0, "weaver_fine_spinning", 20, 0, 0, 0, 0, 0, 0, 0),

    /** A3：草木亲和。植物纤维额外产出 +30%。 */
    A3_FLORA_AFFINITY("weaver_flora_affinity", 2, 2, 0, "weaver_source_thrift", 0, 30, 0, 0, 0, 0, 0, 0),

    /** B1：魔源织线。魔力恢复 +20%。 */
    B1_MANA_WEFT("weaver_mana_weft", 1, 0, 1, null, 0, 0, 20, 0, 0, 0, 0, 0),

    /** B2：溢流导引。溢出魔源转化效率 +25%。 */
    B2_OVERFLOW_CONDUIT("weaver_overflow_conduit", 1, 1, 1, "weaver_mana_weft", 0, 0, 0, 25, 0, 0, 0, 0),

    /** B3：活性香囊。主动香囊效果 +50%。 */
    B3_ACTIVE_SACHET("weaver_active_sachet", 2, 2, 1, "weaver_overflow_conduit", 0, 0, 0, 0, 50, 0, 0, 0),

    /** C1：双线密缝。织造容量 +2。 */
    C1_DOUBLE_STITCH("weaver_double_stitch", 1, 0, 2, null, 0, 0, 0, 0, 0, 2, 0, 0),

    /** C2：暗袋。额外储物格 +4。 */
    C2_HIDDEN_POCKET("weaver_hidden_pocket", 1, 1, 2, "weaver_double_stitch", 0, 0, 0, 0, 0, 0, 4, 0),

    /** C3：织梦者。织梦加成 +50%。 */
    C3_DREAMWEAVER("weaver_dreamweaver", 2, 2, 2, "weaver_double_stitch", 0, 0, 0, 0, 0, 0, 0, 50);

    private final String id;
    private final int cost;
    private final int column;
    private final int row;
    private final String requiredId;
    private final int materialSavePct;
    private final int extraOutputPct;
    private final int manaRegenPct;
    private final int overflowConvertPct;
    private final int activeSachetPct;
    private final int capacityBonus;
    private final int extraStorageSlots;
    private final int dreamweaverPct;

    WeaverTalent(String id, int cost, int column, int row, String requiredId,
                 int materialSavePct, int extraOutputPct, int manaRegenPct, int overflowConvertPct,
                 int activeSachetPct, int capacityBonus, int extraStorageSlots, int dreamweaverPct) {
        this.id = id;
        this.cost = cost;
        this.column = column;
        this.row = row;
        this.requiredId = requiredId;
        this.materialSavePct = materialSavePct;
        this.extraOutputPct = extraOutputPct;
        this.manaRegenPct = manaRegenPct;
        this.overflowConvertPct = overflowConvertPct;
        this.activeSachetPct = activeSachetPct;
        this.capacityBonus = capacityBonus;
        this.extraStorageSlots = extraStorageSlots;
        this.dreamweaverPct = dreamweaverPct;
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
    public WeaverTalent required() {
        return this.requiredId == null ? null : byId(this.requiredId);
    }

    public int materialSavePct() {
        return this.materialSavePct;
    }

    public int extraOutputPct() {
        return this.extraOutputPct;
    }

    public int manaRegenPct() {
        return this.manaRegenPct;
    }

    public int overflowConvertPct() {
        return this.overflowConvertPct;
    }

    public int activeSachetPct() {
        return this.activeSachetPct;
    }

    public int capacityBonus() {
        return this.capacityBonus;
    }

    public int extraStorageSlots() {
        return this.extraStorageSlots;
    }

    public int dreamweaverPct() {
        return this.dreamweaverPct;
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

    /** 按 id 反查；未知值返回 {@code null}。 */
    public static WeaverTalent byId(String id) {
        if (id != null && !id.isEmpty()) {
            for (WeaverTalent talent : values()) {
                if (talent.id.equals(id)) {
                    return talent;
                }
            }
        }
        return null;
    }

    public static WeaverTalent[] catalog() {
        return values();
    }

    /** 直接后继节点（遗忘级联用）。 */
    public static List<WeaverTalent> children(WeaverTalent parent) {
        List<WeaverTalent> result = new ArrayList<>();
        if (parent == null) {
            return result;
        }
        for (WeaverTalent talent : values()) {
            if (parent.id.equals(talent.requiredId)) {
                result.add(talent);
            }
        }
        return result;
    }
}
