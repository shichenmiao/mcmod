package com.example.isekai_life.berserker;

import com.example.isekai_life.brewing.BrewingRulesChecks;
import com.example.isekai_life.glyph.GlyphChecks;
import com.example.isekai_life.oath.ClassCatalogChecks;
import com.example.isekai_life.profession.AlchemistTalentChecks;
import com.example.isekai_life.profession.ForgesmithChecks;
import com.example.isekai_life.skill.AssassinChecks;
import com.example.isekai_life.skill.BerserkerWeaponRulesChecks;
import com.example.isekai_life.skill.P0FoundationChecks;
import com.example.isekai_life.skill.SchoolChecks;
import com.example.isekai_life.skill.SkillTreeChecks;
import com.example.isekai_life.skill.SkillTreeViewportChecks;

/**
 * 自检入口。由 {@code gradlew selfCheck}（JavaExec）或直接
 * {@code java -cp build/classes/java/test;build/classes/java/main com.example.isekai_life.berserker.SelfCheck}
 * 执行。
 *
 * <p>退出码即失败条数，方便接进任何脚本或 CI。</p>
 *
 * <p>目前六组断言：</p>
 * <ol>
 *   <li>{@link BerserkerMathChecks} —— 护甲换血的纯数学（25 条）；</li>
 *   <li>{@link ClassCatalogChecks} —— 职业目录与六张职业图标（44 条）；</li>
 *   <li>{@link SkillTreeChecks} —— 技能树结构、互斥、点数、效果、图标与翻译（不定条数）；</li>
 *   <li>{@link SkillTreeViewportChecks} —— 技能树视口拖动（26 条）；</li>
 *   <li>{@link AssassinChecks} —— 刺客技能与规则（482 条）；</li>
 *   <li>{@link BerserkerWeaponRulesChecks} —— 血液沸腾的武器限制（大剑/双持剑/单手斧/镰刀）；</li>
 *   <li>{@link BrewingRulesChecks} —— 炼药容量/阶段/产量与炼药师熟练度曲线；</li>
 *   <li>{@link AlchemistTalentChecks} —— 炼药师天赋树结构/点数/级联遗忘/加成/资源；</li>
 *   <li>{@link GlyphChecks} —— 魔法师的魔符目录/坐标点/准入规则/与技能树的解锁联动/翻译；</li>
 *   <li>{@link P0FoundationChecks} —— P0 基础层：三根技能树、12 流派武器门禁与禁盾、
 *       友军过滤、Boss 百分比封顶、技能点的里程碑与卷轴上限。</li>
 * </ol>
 */
public final class SelfCheck {

    private SelfCheck() {
    }

    public static void main(String[] args) {
        int failures = 0;
        failures += BerserkerMathChecks.run();
        failures += ClassCatalogChecks.run();
        failures += SkillTreeChecks.run();
        failures += SkillTreeViewportChecks.run();
        failures += AssassinChecks.run();
        failures += BerserkerWeaponRulesChecks.run();
        failures += SchoolChecks.run();
        failures += BrewingRulesChecks.run();
        failures += AlchemistTalentChecks.run();
        failures += ForgesmithChecks.run();
        failures += GlyphChecks.run();
        failures += P0FoundationChecks.run();
        System.exit(failures == 0 ? 0 : 1);
    }
}
