package com.example.isekai_life.berserker;

import com.example.isekai_life.brewing.BrewingRulesChecks;
import com.example.isekai_life.glyph.GlyphChecks;
import com.example.isekai_life.intro.WorldIntroCutsceneChecks;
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
 * <p>目前十三组断言：</p>
 * <ol>
 *   <li>{@link BerserkerMathChecks} —— 护甲换血的纯数学（25 条）；</li>
 *   <li>{@link ClassCatalogChecks} —— 职业目录与六张职业图标（44 条）；</li>
 *   <li>{@link SkillTreeChecks} —— 技能树结构、互斥、点数、效果、图标与翻译（不定条数）；</li>
 *   <li>{@link SkillTreeViewportChecks} —— 技能树视口拖动（26 条）；</li>
 *   <li>{@link AssassinChecks} —— 刺客技能与规则（潜行流 7 节点 + 极限切割）；</li>
 *   <li>{@link BerserkerWeaponRulesChecks} —— 血液沸腾的武器限制（大剑/双持剑/单手斧/镰刀）；</li>
 *   <li>{@link BrewingRulesChecks} —— 炼药容量/阶段/产量与炼药师熟练度曲线；</li>
 *   <li>{@link AlchemistTalentChecks} —— 炼药师天赋树结构/点数/级联遗忘/加成/资源；</li>
 *   <li>{@link GlyphChecks} —— 魔法师的魔符目录/坐标点/准入规则/与技能树的解锁联动/翻译；</li>
 *   <li>{@link P0FoundationChecks} —— P0 基础层：三根技能树、12 流派武器门禁与禁盾、
 *       友军过滤、Boss 百分比封顶、技能点的里程碑与卷轴上限；</li>
 *   <li>{@code skill.AssassinComboChecks} —— P1-1 刺客连击流：影点 / 影舞 / 影步处决 /
 *       连击流武器门禁；</li>
 *   <li>{@code berserker.BerserkerP1Checks} —— P1-2 狂战士：承伤流后端、血魔 B2 分支、
 *       通用树与血债血偿；</li>
 *   <li>{@link SchoolChecks} —— 流派武器档位与技能树流派归属的交叉一致。</li>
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
        com.example.isekai_life.enchanting.RunicChecks.run();
        failures += GlyphChecks.run();
        failures += P0FoundationChecks.run();
        // P1 两组：刺客连击流（影点 / 影舞 / 影步处决）与狂战士 P1（承伤流后端 + 通用树）。
        // 放在最后是为了让 P0 的基础断言先跑——P1 的失败常常是 P0 口径被改坏导致的连锁。
        // AssassinComboChecks 在 skill 包（不像 BerserkerP1Checks 与本类同包），所以写全限定名。
        failures += com.example.isekai_life.skill.AssassinComboChecks.run();
        failures += BerserkerP1Checks.run();
        // P2-1 剑士共享基础层（盾卫流 + 剑势流 + 通用树）。
        // 与 AssassinComboChecks 同理：该类在 skill 包，所以写全限定名。
        failures += com.example.isekai_life.skill.SwordsmanP2Checks.run();
        // P2-2 游侠共享基础层（极限流 + 迅捷流 + 通用树「人与自然」 + 陷阱轮盘）。
        // 同样在 skill 包，写全限定名。
        failures += com.example.isekai_life.skill.RangerP2Checks.run();
        // P2-3 牧师 / 魔法师共享基础层（光牧 / 暗牧含诅咒 DoT、秘法魔符 / 魔纹剑士、两棵通用树）。
        // 两个类都在 skill 包，与 AssassinComboChecks / SwordsmanP2Checks 同理写全限定名。
        failures += com.example.isekai_life.skill.PriestP2Checks.run();
        failures += com.example.isekai_life.skill.MagicianP2Checks.run();
        // P3-1 兽栏 / Boss 灵魂：容量、等级曲线、技能表、Boss 缩放与封顶（纯数学，零 MC）。
        failures += com.example.isekai_life.skill.BeastRulesChecks.run();
        // P3-2 Boss 进度：16 条终极映射、印记授予与门禁开关、秘典顶替口径。
        failures += com.example.isekai_life.skill.BossProgressionChecks.run();
        // P3-2 Boss 过场拉镜：时长钳制、角度最短弧、缓出插值的边界。
        failures += com.example.isekai_life.skill.CameraTransitionChecks.run();
        // 首次进入世界的苏醒过场：112 tick 分镜关键时间点、缓动连续性与终点归零。
        failures += WorldIntroCutsceneChecks.run();
        // 异世界行囊系统：10 款行囊、5 插件、5 挂件、127 安全扩容、灵墨分流与资源完整性。
        failures += com.example.isekai_life.backpack.BackpackChecks.run();
        // 冒险者大厅可配置主线系统：纯数据模型、三层合并、DFS 环检测与 OP2 命令保护。
        failures += com.example.isekai_life.guild.MainlineChecks.run();
        System.exit(failures == 0 ? 0 : 1);
    }
}
