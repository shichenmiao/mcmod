package com.example.isekai_life.profession;

import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 厨师的天赋树（5 节点 / 7 点）。
 *
 * <pre>
 *              [1,0] 慢火熬煮 ── [2,0] 丰盛大宴
 *   [0,1] 刀工火候（根）
 *              [1,2] 备餐省料 ── [2,2] 行军炊事
 * </pre>
 *
 * <p>id 全部带 {@code chef_} 前缀：天赋 id 在存档里是裸字符串，前缀保证跨职业唯一。
 * 加成留在本枚举里，由 {@link ChefRules} 汇总；是否装上森罗物语由
 * {@link ProfessionModGate#hasKaleidoscopeCookery()} 判断，没装时料理降级为原版蛋糕/南瓜派。
 * 本枚举为 {@link ProfessionTalent} 视图，除显示名/描述外不依赖 Minecraft 逻辑。</p>
 */
public enum ChefTalent implements ProfessionTalent {

    /** 根节点：刀工火候。烹饪经验 +20%，料理附带饱和度。 */
    KNIFE_AND_FIRE("chef_knife_fire", 1, 0, 1, null, 20, 0, 0, 0, true, 0, 0, false, 0),

    /** 上支线一：慢火熬煮。「盛宴」时长 +50%，耐力恢复提升 25%。 */
    SLOW_BRAISE("chef_slow_braise", 2, 1, 0, "chef_knife_fire", 0, 50, 0, 0, false, 25, 0, false, 0),

    /** 上支线终端：丰盛大宴。「盛宴」等级 +1，光盘为 6 格内所有队友附加「盛宴 I」。 */
    GRAND_FEAST("chef_grand_feast", 2, 2, 0, "chef_slow_braise", 0, 0, 1, 0, false, 0, 6, false, 0),

    /** 下支线一：备餐省料。烹饪 25% 概率额外产出 1 份。 */
    PREP_SAVING("chef_prep_saving", 1, 1, 2, "chef_knife_fire", 0, 0, 0, 25, false, 0, 0, false, 0),

    /** 下支线终端：行军炊事。解锁「行军宴席补给箱」配方，派遣失败 50% 概率不损耗补给箱。 */
    FIELD_CATERING("chef_field_catering", 1, 2, 2, "chef_prep_saving", 0, 0, 0, 0, false, 0, 0, true, 50);

    private final String id;
    private final int cost;
    private final int column;
    private final int row;
    private final String requiredId;
    private final int xpPct;
    private final int feastDurationPct;
    private final int feastLevelBonus;
    private final int extraYieldPct;
    private final boolean grantsSaturation;
    private final int staminaRecoveryPct;
    private final int partyFeastRadius;
    private final boolean unlocksSupplyBox;
    private final int dispatchFailureSavePct;

    ChefTalent(String id, int cost, int column, int row, String requiredId,
               int xpPct, int feastDurationPct, int feastLevelBonus, int extraYieldPct,
               boolean grantsSaturation, int staminaRecoveryPct, int partyFeastRadius,
               boolean unlocksSupplyBox, int dispatchFailureSavePct) {
        this.id = id;
        this.cost = cost;
        this.column = column;
        this.row = row;
        this.requiredId = requiredId;
        this.xpPct = xpPct;
        this.feastDurationPct = feastDurationPct;
        this.feastLevelBonus = feastLevelBonus;
        this.extraYieldPct = extraYieldPct;
        this.grantsSaturation = grantsSaturation;
        this.staminaRecoveryPct = staminaRecoveryPct;
        this.partyFeastRadius = partyFeastRadius;
        this.unlocksSupplyBox = unlocksSupplyBox;
        this.dispatchFailureSavePct = dispatchFailureSavePct;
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
    public ChefTalent required() {
        return this.requiredId == null ? null : byId(this.requiredId);
    }

    public int xpPct() {
        return this.xpPct;
    }

    public int feastDurationPct() {
        return this.feastDurationPct;
    }

    public int feastLevelBonus() {
        return this.feastLevelBonus;
    }

    public int extraYieldPct() {
        return this.extraYieldPct;
    }

    public boolean grantsSaturation() {
        return this.grantsSaturation;
    }

    public int staminaRecoveryPct() {
        return this.staminaRecoveryPct;
    }

    public int partyFeastRadius() {
        return this.partyFeastRadius;
    }

    public boolean unlocksSupplyBox() {
        return this.unlocksSupplyBox;
    }

    public int dispatchFailureSavePct() {
        return this.dispatchFailureSavePct;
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
    public static ChefTalent byId(String id) {
        if (id != null && !id.isEmpty()) {
            for (ChefTalent talent : values()) {
                if (talent.id.equals(id)) {
                    return talent;
                }
            }
        }
        return null;
    }

    public static ChefTalent[] catalog() {
        return values();
    }

    /** 直接后继节点（遗忘级联用）。 */
    public static List<ChefTalent> children(ChefTalent parent) {
        List<ChefTalent> result = new ArrayList<>();
        if (parent == null) {
            return result;
        }
        for (ChefTalent talent : values()) {
            if (parent.id.equals(talent.requiredId)) {
                result.add(talent);
            }
        }
        return result;
    }
}
