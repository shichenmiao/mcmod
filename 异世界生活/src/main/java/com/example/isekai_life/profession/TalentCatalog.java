package com.example.isekai_life.profession;

import java.util.ArrayList;
import java.util.List;

/**
 * 「当前副职业的天赋表」的唯一入口。
 *
 * <h2>为什么要有这一层</h2>
 * 界面与通用规则只认 {@link ProfessionTalent}，不认具体的枚举。加第三个副职业时，
 * 只需要在这里多一行分支，界面、点数、前置、遗忘都不用改。
 *
 * <p>⚠ 反查<b>必须带职业</b>（{@link #byId(Profession, String)}）：天赋 id 存在存档里是裸字符串，
 * 拿一个 id 去全局搜会命中别的职业的节点（{@code mastery} 这类名字极易重名）。
 * 全局反查只在调试/迁移时用，且要求 id 全局唯一（自检里有断言）。</p>
 */
public final class TalentCatalog {

    private TalentCatalog() {
    }

    /** 该职业的全部节点，按枚举声明顺序（界面按 column/row 决定位置，顺序不影响布局）。 */
    public static List<ProfessionTalent> of(Profession profession) {
        if (profession == null) {
            return List.of();
        }
        return switch (profession) {
            case ALCHEMIST -> List.of(AlchemistTalent.values());
            case FORGESMITH -> List.of(ForgesmithTalent.values());
            case RUNESMITH -> List.of(RunesmithTalent.values());
            case CHEF -> List.of(ChefTalent.values());
            case WEAVER -> List.of(WeaverTalent.values());
            case MINER -> List.of(MinerTalent.values());
            case NONE -> List.of();
        };
    }

    /** 在该职业的目录里反查；找不到返回 {@code null}。 */
    public static ProfessionTalent byId(Profession profession, String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (ProfessionTalent talent : of(profession)) {
            if (talent.id().equals(id)) {
                return talent;
            }
        }
        return null;
    }

    /**
     * 全局反查（调试命令 / 存档迁移用）。
     *
     * <p>命中多个时返回第一个——这也是为什么锻造师的 id 必须带 {@code forge_} 前缀。</p>
     */
    public static ProfessionTalent byIdGlobal(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (Profession profession : Profession.values()) {
            ProfessionTalent talent = byId(profession, id);
            if (talent != null) {
                return talent;
            }
        }
        return null;
    }

    /** 该职业目录里的根节点（前置为空）。**没有树时返回空表**，界面据此不画树。 */
    public static List<ProfessionTalent> roots(Profession profession) {
        List<ProfessionTalent> result = new ArrayList<>();
        for (ProfessionTalent talent : of(profession)) {
            if (talent.requiredId() == null || talent.requiredId().isEmpty()) {
                result.add(talent);
            }
        }
        return result;
    }
}
