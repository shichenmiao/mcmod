package com.example.isekai_life.profession;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 矿工的天赋树（3 分支 / 12 节点）。
 *
 * <pre>
 *   地脉勘探  [0,0] 矿脉声呐 ── [1,0] 弱点精通 ── [2,0] 矿工之眼 ── [3,0] 晶洞直觉
 *   深岩攻坚  [0,1] 滤尘之肺 ── [1,1] 定向爆破 ── [2,1] 岩甲 ── [3,1] 深核适应
 *   伴生提纯  [0,2] 伴生感应 ── [1,2] 宝石鉴定 ── [2,2] 纯化冶炼 ── [3,2] 矿脉商人
 * </pre>
 *
 * <p>每条链依次以前一个为前置，费用 1/1/1/2（每链 5 点，全树 15 点）。
 * id 全部带 {@code miner_} 前缀以保证跨职业唯一；加成由 {@link MinerTalentRules} 汇总。</p>
 */
public enum MinerTalent implements ProfessionTalent {

    /** 地脉勘探 T1：矿脉声呐。声呐扫描半径 +8 格。 */
    T1_VEIN_SONAR("miner_vein_sonar", 1, 0, 0, null, 8, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),

    /** 地脉勘探 T2：弱点精通。挖掘速度 +10%。 */
    T2_WEAKPOINT_MASTERY("miner_weakpoint_mastery", 1, 1, 0, "miner_vein_sonar", 0, 10, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0),

    /** 地脉勘探 T3：矿工之眼。矿物透视/视距 +6 格。 */
    T3_MINER_SIGHT("miner_sight", 1, 2, 0, "miner_weakpoint_mastery", 0, 0, 6, 0, 0, 0, 0, 0, 0, 0, 0, 0),

    /** 地脉勘探 T4：晶洞直觉。发现晶洞概率 +20%。 */
    T4_GEODE_INSTINCT("miner_geode_instinct", 2, 3, 0, "miner_sight", 0, 0, 0, 20, 0, 0, 0, 0, 0, 0, 0, 0),

    /** 深岩攻坚 T1：滤尘之肺。粉尘抵抗 +50%。 */
    T1_DUST_LUNGS("miner_dust_lungs", 1, 0, 1, null, 0, 0, 0, 0, 50, 0, 0, 0, 0, 0, 0, 0),

    /** 深岩攻坚 T2：定向爆破。爆破效率 +25%。 */
    T2_DIRECTIONAL_BLAST("miner_directional_blast", 1, 1, 1, "miner_dust_lungs", 0, 0, 0, 0, 0, 25, 0, 0, 0, 0, 0, 0),

    /** 深岩攻坚 T3：岩甲。岩层减伤 +15%。 */
    T3_ROCK_ARMOR("miner_rock_armor", 1, 2, 1, "miner_directional_blast", 0, 0, 0, 0, 0, 0, 15, 0, 0, 0, 0, 0),

    /** 深岩攻坚 T4：深核适应。深层采矿产出 +20%。 */
    T4_CORE_ADAPTATION("miner_core_adaptation", 2, 3, 1, "miner_rock_armor", 0, 0, 0, 0, 0, 0, 0, 20, 0, 0, 0, 0),

    /** 伴生提纯 T1：伴生感应。发现伴生矿概率 +15%。 */
    T1_BYPRODUCT_SENSE("miner_byproduct_sense", 1, 0, 2, null, 0, 0, 0, 0, 0, 0, 0, 0, 15, 0, 0, 0),

    /** 伴生提纯 T2：宝石鉴定。宝石产出 +25%。 */
    T2_GEM_APPRAISAL("miner_gem_appraisal", 1, 1, 2, "miner_byproduct_sense", 0, 0, 0, 0, 0, 0, 0, 0, 0, 25, 0, 0),

    /** 伴生提纯 T3：纯化冶炼。冶炼产出 +20%。 */
    T3_PURE_SMELTING("miner_pure_smelting", 1, 2, 2, "miner_gem_appraisal", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 20, 0),

    /** 伴生提纯 T4：矿脉商人。商人交易收益 +15%。 */
    T4_VEIN_MERCHANT("miner_vein_merchant", 2, 3, 2, "miner_pure_smelting", 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 15);

    private final String id;
    private final int cost;
    private final int column;
    private final int row;
    private final String requiredId;
    private final int scanRadiusBonus;
    private final int miningSpeedPct;
    private final int sightRangeBonus;
    private final int geodeChancePct;
    private final int dustResistancePct;
    private final int blastEfficiencyPct;
    private final int rockArmorPct;
    private final int coreAdaptationPct;
    private final int byproductChancePct;
    private final int gemAppraisalPct;
    private final int pureSmeltingPct;
    private final int merchantBonusPct;

    MinerTalent(String id, int cost, int column, int row, String requiredId,
                int scanRadiusBonus, int miningSpeedPct, int sightRangeBonus, int geodeChancePct,
                int dustResistancePct, int blastEfficiencyPct, int rockArmorPct, int coreAdaptationPct,
                int byproductChancePct, int gemAppraisalPct, int pureSmeltingPct, int merchantBonusPct) {
        this.id = id;
        this.cost = cost;
        this.column = column;
        this.row = row;
        this.requiredId = requiredId;
        this.scanRadiusBonus = scanRadiusBonus;
        this.miningSpeedPct = miningSpeedPct;
        this.sightRangeBonus = sightRangeBonus;
        this.geodeChancePct = geodeChancePct;
        this.dustResistancePct = dustResistancePct;
        this.blastEfficiencyPct = blastEfficiencyPct;
        this.rockArmorPct = rockArmorPct;
        this.coreAdaptationPct = coreAdaptationPct;
        this.byproductChancePct = byproductChancePct;
        this.gemAppraisalPct = gemAppraisalPct;
        this.pureSmeltingPct = pureSmeltingPct;
        this.merchantBonusPct = merchantBonusPct;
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
    public MinerTalent required() {
        return this.requiredId == null ? null : byId(this.requiredId);
    }

    public int scanRadiusBonus() {
        return this.scanRadiusBonus;
    }

    public int miningSpeedPct() {
        return this.miningSpeedPct;
    }

    public int sightRangeBonus() {
        return this.sightRangeBonus;
    }

    public int geodeChancePct() {
        return this.geodeChancePct;
    }

    public int dustResistancePct() {
        return this.dustResistancePct;
    }

    public int blastEfficiencyPct() {
        return this.blastEfficiencyPct;
    }

    public int rockArmorPct() {
        return this.rockArmorPct;
    }

    public int coreAdaptationPct() {
        return this.coreAdaptationPct;
    }

    public int byproductChancePct() {
        return this.byproductChancePct;
    }

    public int gemAppraisalPct() {
        return this.gemAppraisalPct;
    }

    public int pureSmeltingPct() {
        return this.pureSmeltingPct;
    }

    public int merchantBonusPct() {
        return this.merchantBonusPct;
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
    public static MinerTalent byId(String id) {
        if (id != null && !id.isEmpty()) {
            for (MinerTalent talent : values()) {
                if (talent.id.equals(id)) {
                    return talent;
                }
            }
        }
        return null;
    }

    public static MinerTalent[] catalog() {
        return values();
    }

    /** 直接后继节点（遗忘级联用）。 */
    public static List<MinerTalent> children(MinerTalent parent) {
        List<MinerTalent> result = new ArrayList<>();
        if (parent == null) {
            return result;
        }
        for (MinerTalent talent : values()) {
            if (parent.id.equals(talent.requiredId)) {
                result.add(talent);
            }
        }
        return result;
    }
}
