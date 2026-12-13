package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * 刺客「暗杀专家」的自检：节点、数值、判定规则、图标、翻译、遗忘联动。
 *
 * <p>这些都是纯数据/纯函数判断，不碰 Minecraft 类，所以能挂在 {@code gradlew selfCheck} 上
 * （本工程路径含中文，Gradle test worker 起不来，见 README 6.3）。</p>
 */
public final class AssassinChecks {

    private static final int ICON_SIZE = 32;
    private static final String ASSET_ROOT = "/assets/isekai_life/";

    private static int failures;
    private static int total;

    private AssassinChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        checkNode();
        checkNumbers();
        checkBehindRule();
        checkBossRule();
        checkCalamitySwarm();
        checkExtremeSlash();
        checkForgetLinkage();
        checkExecutionGuard();
        checkAssets();

        System.out.println(String.format(Locale.ROOT,
                "ASSASSINCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    private static void checkNode() {
        SkillNode node = SkillNode.ASSASSINATION_EXPERT;
        check("暗杀专家节点存在且属于刺客", node.job() == BloodOath.ASSASSIN, String.valueOf(node.job()));
        check("暗杀专家花费 1 点", node.cost() == 1, "实际 " + node.cost());
        check("暗杀专家没有前置（刺客第一个节点）", node.requiredId() == null,
                String.valueOf(node.requiredId()));
        // P1-1 起「影子大师」是连击流的并列根，与暗杀专家同属互斥组 assassin_root：
        // 选了其中一个就永久锁死另一个（连同它整条树的下游节点）。这与狂战士的
        // berserker_root（无惧痛苦 / 血魔之怒）是同一种写法。
        check("暗杀专家属于互斥组 assassin_root（与影子大师二选一）",
                "assassin_root".equals(node.exclusiveGroup()),
                String.valueOf(node.exclusiveGroup()));

        check("刺客已开放（可刻印）", BloodOath.ASSASSIN.isAvailable(), "仍是筹备中");
        // P1-1 起刺客是「潜行流 7 + 连击流 8 + 通用树 3」= 18 格：
        //   潜行流 暗杀专家 → 暗影天性 → 瞬影杀 → 暗影斗篷 → 死兆 / 灾兆群袭 → 极限切割；
        //   连击流 大师之影 → 技术高手 → 弱点割裂 → 背水影阵 / 影流 → 完美主义 / 影步处决 → 影舞；
        //   通用树 敏锐感知 → 绝境影遁 / 趁虚而入。前两棵的根互斥，通用树的根不互斥。
        check("刺客技能树有 18 个节点（潜行流 7 + 连击流 8 + 通用树 3）",
                SkillNode.tree(BloodOath.ASSASSIN).length == 18,
                "实际 " + SkillNode.tree(BloodOath.ASSASSIN).length);

        // ---- 第二天赋：暗影天性 ----
        SkillNode instinct = SkillNode.SHADOW_INSTINCT;
        check("暗影天性属于刺客", instinct.job() == BloodOath.ASSASSIN, String.valueOf(instinct.job()));
        check("暗影天性花费 1 点", instinct.cost() == 1, "实际 " + instinct.cost());
        check("暗影天性的前置是暗杀专家",
                "assassination_expert".equals(instinct.requiredId()), String.valueOf(instinct.requiredId()));
        check("暗影天性不参与互斥组", instinct.exclusiveGroup() == null,
                String.valueOf(instinct.exclusiveGroup()));
        check("暗影天性排在暗杀专家右边（布局是一条直线）",
                SkillNode.ASSASSINATION_EXPERT.column() < instinct.column(),
                SkillNode.ASSASSINATION_EXPERT.column() + " -> " + instinct.column());
        check("暗影天性的图标文件名与 id 一致",
                instinct.iconPath().equals("textures/gui/skill_shadow_instinct.png"), instinct.iconPath());

        // ---- 第三个天赋：瞬影杀（主动技能） ----
        SkillNode blink = SkillNode.BLINK_STRIKE;
        check("瞬影杀属于刺客", blink.job() == BloodOath.ASSASSIN, String.valueOf(blink.job()));
        check("瞬影杀花费 1 点", blink.cost() == 1, "实际 " + blink.cost());
        check("瞬影杀的前置是暗影天性",
                "shadow_instinct".equals(blink.requiredId()), String.valueOf(blink.requiredId()));
        check("瞬影杀不参与互斥组", blink.exclusiveGroup() == null,
                String.valueOf(blink.exclusiveGroup()));
        check("瞬影杀排在暗影天性右边（三个节点一条直线）",
                SkillNode.SHADOW_INSTINCT.column() < blink.column(),
                SkillNode.SHADOW_INSTINCT.column() + " -> " + blink.column());
        check("瞬影杀的图标文件名与 id 一致",
                blink.iconPath().equals("textures/gui/skill_blink_strike.png"), blink.iconPath());

        // ---- 第四个天赋：暗影斗篷（主动技能） ----
        SkillNode cloak = SkillNode.SHADOW_CLOAK;
        check("暗影斗篷属于刺客", cloak.job() == BloodOath.ASSASSIN, String.valueOf(cloak.job()));
        check("暗影斗篷花费 1 点", cloak.cost() == 1, "实际 " + cloak.cost());
        check("暗影斗篷的前置是瞬影杀",
                "blink_strike".equals(cloak.requiredId()), String.valueOf(cloak.requiredId()));
        check("暗影斗篷排在瞬影杀右边（四个节点一条直线）",
                SkillNode.BLINK_STRIKE.column() < cloak.column(),
                SkillNode.BLINK_STRIKE.column() + " -> " + cloak.column());
        check("暗影斗篷的图标文件名与 id 一致",
                cloak.iconPath().equals("textures/gui/skill_shadow_cloak.png"), cloak.iconPath());

        // ---- 第五个天赋：死兆（主动标记） ----
        SkillNode omen = SkillNode.DEATH_OMEN;
        check("死兆属于刺客", omen.job() == BloodOath.ASSASSIN, String.valueOf(omen.job()));
        check("死兆花费 1 点", omen.cost() == 1, "实际 " + omen.cost());
        check("死兆的前置是暗影斗篷",
                "shadow_cloak".equals(omen.requiredId()), String.valueOf(omen.requiredId()));
        check("死兆排在暗影斗篷右边（五个节点一条直线）",
                SkillNode.SHADOW_CLOAK.column() < omen.column(),
                SkillNode.SHADOW_CLOAK.column() + " -> " + omen.column());
        check("死兆的图标文件名与 id 一致",
                omen.iconPath().equals("textures/gui/skill_death_omen.png"), omen.iconPath());
        check("死兆参与互斥组（0.5.14 起与灾兆群袭二选一）", omen.exclusiveGroup() != null,
                String.valueOf(omen.exclusiveGroup()));

        // ---- 第六个天赋：灾兆群袭（死兆的互斥分支，0.5.14） ----
        SkillNode calamity = SkillNode.CALAMITY_SWARM;
        check("灾兆群袭属于刺客", calamity.job() == BloodOath.ASSASSIN, String.valueOf(calamity.job()));
        check("灾兆群袭花费 1 点", calamity.cost() == 1, "实际 " + calamity.cost());
        check("灾兆群袭的前置与死兆完全相同（暗影斗篷）",
                omen.requiredId() != null && omen.requiredId().equals(calamity.requiredId()),
                "灾兆=" + calamity.requiredId() + " 死兆=" + omen.requiredId());
        check("灾兆群袭与死兆同一个互斥组",
                calamity.exclusiveGroup() != null
                        && calamity.exclusiveGroup().equals(omen.exclusiveGroup()),
                "灾兆=" + calamity.exclusiveGroup() + " 死兆=" + omen.exclusiveGroup());
        check("灾兆群袭在死兆的同侧（同一列）", calamity.column() == omen.column(),
                calamity.column() + " vs " + omen.column());
        check("灾兆群袭在死兆正下方（行号 +1）", calamity.row() == omen.row() + 1,
                calamity.row() + " vs " + omen.row());
        // 界面几何（SkillTreeScreen：PANEL_HEIGHT=228、ROW0_Y=36、ROW_STEP=60、NODE_SIZE=44）
        // 最多放得下 3 行（row 0..2）。这里不加载客户端类，只把上限写死并注明来源——
        // 以后谁再加一列/一行节点，这条会先红，比进游戏发现「图标画到面板外面」便宜。
        check("灾兆群袭的行号在界面可见范围内（row 0..2）",
                calamity.row() >= 0 && calamity.row() <= 2, String.valueOf(calamity.row()));
        check("灾兆群袭的图标文件名与 id 一致",
                calamity.iconPath().equals("textures/gui/skill_calamity_swarm.png"), calamity.iconPath());

        // 当前版本起五个职业都有节点；这里只确认「刺客的树里不含别的职业的节点」，
        // 「每个职业都有节点」由 SkillTreeChecks 负责（两处各管一件事，避免同一断言重复两遍）。
        for (SkillNode assassinNode : SkillNode.tree(BloodOath.ASSASSIN)) {
            check("[" + assassinNode.id() + "] 属于刺客", assassinNode.job() == BloodOath.ASSASSIN,
                    String.valueOf(assassinNode.job()));
        }
    }

    private static void checkNumbers() {
        // ---- 武器白名单：单持匕首 / 双持匕首 ----
        check("主手匕首 + 副手空 → 放行",
                AssassinRules.allowsDaggerLoadout(true, true, false), "误拒");
        check("主手匕首 + 副手匕首 → 放行（双持）",
                AssassinRules.allowsDaggerLoadout(true, false, true), "误拒");
        check("主手匕首 + 副手非匕首 → 拒绝",
                !AssassinRules.allowsDaggerLoadout(true, false, false), "误放");
        check("主手非匕首 → 拒绝（含空手/剑/斧）",
                !AssassinRules.allowsDaggerLoadout(false, true, false), "误放");
        check("双非匕首（剑+盾）→ 拒绝",
                !AssassinRules.allowsDaggerLoadout(false, false, false), "误放");

        // ---- 完美格挡组的动作路由：刺客只能用匕首，匕首不能格挡 → 只认完美闪避 ----
        check("完美闪避计入暗影天性机会",
                AssassinRules.perfectActionCounts(true), "漏计");
        check("完美格挡不计入（匕首不能格挡，刺客路径上没有它）",
                !AssassinRules.perfectActionCounts(false), "误计");

        // ---- 匕首类别必须反射到枚举实现上（接口 WeaponCategory 上没有 DAGGER 字段） ----
        check("匕首枚举取自 CapabilityItem$WeaponCategories",
                com.example.isekai_life.compat.AssassinArms.weaponCategoriesClassName()
                        .endsWith("$WeaponCategories"), "又写回接口了，武器限制会静默失效");

        // ---- 瞬影杀：冷却 / 距离 / 准星锥 / 四种拒绝 ----
        check("瞬影杀冷却 8 秒（160 tick）",
                AssassinRules.BLINK_COOLDOWN_TICKS == 160,
                String.valueOf(AssassinRules.BLINK_COOLDOWN_TICKS));

        // ---- 暗影斗篷：120 秒冷却 + 三种拒绝 ----
        check("暗影斗篷冷却 120 秒（2400 tick）",
                AssassinRules.CLOAK_COOLDOWN_TICKS == 2400,
                String.valueOf(AssassinRules.CLOAK_COOLDOWN_TICKS));
        check("暗影斗篷：没学 → NOT_LEARNED",
                AssassinRules.cloakDenial(false, 0L, 100L) == AssassinRules.CloakDenial.NOT_LEARNED,
                String.valueOf(AssassinRules.cloakDenial(false, 0L, 100L)));
        check("暗影斗篷：冷却中 → COOLDOWN",
                AssassinRules.cloakDenial(true, 200L, 100L) == AssassinRules.CloakDenial.COOLDOWN,
                String.valueOf(AssassinRules.cloakDenial(true, 200L, 100L)));
        check("暗影斗篷：冷却刚好到点 → 可用（边界含等号）",
                AssassinRules.cloakDenial(true, 100L, 100L) == AssassinRules.CloakDenial.NONE,
                String.valueOf(AssassinRules.cloakDenial(true, 100L, 100L)));
        check("暗影斗篷：无冷却 → 可用",
                AssassinRules.cloakDenial(true, 0L, 100L) == AssassinRules.CloakDenial.NONE,
                String.valueOf(AssassinRules.cloakDenial(true, 0L, 100L)));

        // ---- 死兆：标记时长 / 易伤倍率 / 匹配规则 / 斗篷减免 ----
        check("死兆标记持续 30 秒（600 tick）",
                AssassinRules.OMEN_MARK_TICKS == 600,
                String.valueOf(AssassinRules.OMEN_MARK_TICKS));
        check("死兆冷却 60 秒（1200 tick，从标记结束开始）",
                AssassinRules.OMEN_COOLDOWN_TICKS == 1200,
                String.valueOf(AssassinRules.OMEN_COOLDOWN_TICKS));

        // 状态机：无记录=可用；标记中=已标记；结束后冷却；冷却走完回到可用
        check("死兆状态：没有记录 → READY",
                AssassinRules.omenState(false, true, 0L, 0L, 100L) == AssassinRules.OmenState.READY,
                String.valueOf(AssassinRules.omenState(false, true, 0L, 0L, 100L)));
        check("死兆状态：标记未过期 → MARKED",
                AssassinRules.omenState(true, true, 200L, 1400L, 100L) == AssassinRules.OmenState.MARKED,
                String.valueOf(AssassinRules.omenState(true, true, 200L, 1400L, 100L)));
        check("死兆状态：标记刚过期 → COOLDOWN（从结束那刻开始计时）",
                AssassinRules.omenState(true, true, 200L, 1400L, 201L) == AssassinRules.OmenState.COOLDOWN,
                String.valueOf(AssassinRules.omenState(true, true, 200L, 1400L, 201L)));
        check("死兆状态：冷却走完 → READY",
                AssassinRules.omenState(true, true, 200L, 1400L, 1400L) == AssassinRules.OmenState.READY,
                String.valueOf(AssassinRules.omenState(true, true, 200L, 1400L, 1400L)));

        // 目标死亡 → 进入冷却（用户口径）；冷却结束才能重新标记
        check("死兆状态：目标死亡后的冷却记录 → COOLDOWN",
                AssassinRules.omenState(true, true, 100L, 1300L, 101L) == AssassinRules.OmenState.COOLDOWN,
                String.valueOf(AssassinRules.omenState(true, true, 100L, 1300L, 101L)));
        check("死兆状态：目标死亡转入的冷却走完 → READY（可重新标记）",
                AssassinRules.omenState(true, true, 100L, 1300L, 1300L) == AssassinRules.OmenState.READY,
                String.valueOf(AssassinRules.omenState(true, true, 100L, 1300L, 1300L)));
        check("死兆状态：冷却结束后重新标记新目标 → MARKED",
                AssassinRules.omenState(true, true, 1400L, 2600L, 1300L) == AssassinRules.OmenState.MARKED,
                String.valueOf(AssassinRules.omenState(true, true, 1400L, 2600L, 1300L)));
        check("死兆状态：目标失效（兜底）→ READY，不会卡在标记中",
                AssassinRules.omenState(true, false, 200L, 1400L, 100L) == AssassinRules.OmenState.READY,
                String.valueOf(AssassinRules.omenState(true, false, 200L, 1400L, 100L)));
        check("死兆每层易伤 +50%",
                close(AssassinRules.OMEN_VULNERABILITY_PER_STACK, 0.5D),
                String.valueOf(AssassinRules.OMEN_VULNERABILITY_PER_STACK));
        check("死兆最多 5 层",
                AssassinRules.OMEN_MAX_STACKS == 5,
                String.valueOf(AssassinRules.OMEN_MAX_STACKS));
        check("死兆每次处决减斗篷 5 秒（100 tick）",
                AssassinRules.OMEN_CLOAK_CD_REDUCTION_TICKS == 100,
                String.valueOf(AssassinRules.OMEN_CLOAK_CD_REDUCTION_TICKS));

        check("0 层易伤 = 1.0 倍", close(AssassinRules.omenVulnerability(0), 1.0D),
                String.valueOf(AssassinRules.omenVulnerability(0)));
        check("1 层易伤 = 1.5 倍", close(AssassinRules.omenVulnerability(1), 1.5D),
                String.valueOf(AssassinRules.omenVulnerability(1)));
        check("5 层易伤 = 3.5 倍", close(AssassinRules.omenVulnerability(5), 3.5D),
                String.valueOf(AssassinRules.omenVulnerability(5)));
        check("超过上限按上限算（6 层仍是 3.5 倍）",
                close(AssassinRules.omenVulnerability(6), 3.5D),
                String.valueOf(AssassinRules.omenVulnerability(6)));

        check("死兆：同一目标且未过期 → 匹配",
                AssassinRules.omenMatches(7, 7, 100L, 50L), "判不到");
        check("死兆：不同目标 → 不匹配",
                !AssassinRules.omenMatches(7, 8, 100L, 50L), "误判");
        check("死兆：已过期 → 不匹配（边界含等号）",
                !AssassinRules.omenMatches(7, 7, 50L, 51L), "误判");
        check("死兆：刚好到期那一刻仍匹配",
                AssassinRules.omenMatches(7, 7, 50L, 50L), "边界漏了");
        check("瞬影杀准星选取距离 16 格",
                close(AssassinRules.BLINK_RANGE, 16.0D),
                String.valueOf(AssassinRules.BLINK_RANGE));
        check("瞬影杀落点在目标背后（0 < 偏移 <= 3 格）",
                AssassinRules.BLINK_BEHIND_OFFSET > 0.0D && AssassinRules.BLINK_BEHIND_OFFSET <= 3.0D,
                String.valueOf(AssassinRules.BLINK_BEHIND_OFFSET));

        check("瞬影杀：没学 → NOT_LEARNED",
                AssassinRules.blinkDenial(false, true, 0L, 100L) == AssassinRules.BlinkDenial.NOT_LEARNED,
                String.valueOf(AssassinRules.blinkDenial(false, true, 0L, 100L)));
        check("瞬影杀：没隐身 → NOT_STEALTH",
                AssassinRules.blinkDenial(true, false, 0L, 100L) == AssassinRules.BlinkDenial.NOT_STEALTH,
                String.valueOf(AssassinRules.blinkDenial(true, false, 0L, 100L)));
        check("瞬影杀：冷却中 → COOLDOWN",
                AssassinRules.blinkDenial(true, true, 200L, 100L) == AssassinRules.BlinkDenial.COOLDOWN,
                String.valueOf(AssassinRules.blinkDenial(true, true, 200L, 100L)));
        check("瞬影杀：冷却刚好到点 → 可用（边界含等号）",
                AssassinRules.blinkDenial(true, true, 100L, 100L) == AssassinRules.BlinkDenial.NONE,
                String.valueOf(AssassinRules.blinkDenial(true, true, 100L, 100L)));
        check("瞬影杀：学过 + 隐身 + 无冷却 → 可用",
                AssassinRules.blinkDenial(true, true, 0L, 100L) == AssassinRules.BlinkDenial.NONE,
                String.valueOf(AssassinRules.blinkDenial(true, true, 0L, 100L)));

        // 组合键归属（0.5.13）：键位与 EF 原版「双持匕首 + 侧键 + 左键 = 冲刺攻击」重合，
        // 只有「刺客 + 学过瞬影杀 + 隐身」才拦攻击；其余一律放行，让冲刺攻击正常触发。
        checkBlinkCombo();

        check("准星正前方（dot=1）在锥形内", AssassinRules.withinBlinkCone(1.0D), "判不到");
        check("准星正侧方（dot=0）不在锥形内", !AssassinRules.withinBlinkCone(0.0D), "误判");
        check("准星 60° 边界（dot=0.5）在锥形内", AssassinRules.withinBlinkCone(0.5D), "边界漏了");
        check("冷却剩余 160t 显示 8 秒", AssassinRules.cooldownSeconds(160L) == 8,
                String.valueOf(AssassinRules.cooldownSeconds(160L)));
        check("冷却剩余 1t 向上取整成 1 秒", AssassinRules.cooldownSeconds(1L) == 1,
                String.valueOf(AssassinRules.cooldownSeconds(1L)));
        check("冷却已过显示 0 秒", AssassinRules.cooldownSeconds(-5L) == 0,
                String.valueOf(AssassinRules.cooldownSeconds(-5L)));

        // 击杀判定（决定走处决动画还是普通命中破影）；边界含等号
        check("伤害等于剩余生命 → 判为击杀",
                AssassinRules.isLethal(10.0F, 10.0F), "漏判");
        check("伤害略低于剩余生命 → 不判击杀",
                !AssassinRules.isLethal(10.0F, 9.9F), "误判");
        check("零伤害 → 不判击杀",
                !AssassinRules.isLethal(1.0F, 0.0F), "误判");

        // ---- 次数折算：遗忘「暗影天性」后残留的次数不能再用 ----
        check("学了暗影天性 → 次数按存档计",
                AssassinRules.effectiveCharges(true, 1) == 1, "被吞了");
        check("没学暗影天性 → 次数一律 0（退款后残留次数作废）",
                AssassinRules.effectiveCharges(false, 1) == 0, "退款后还能白用一次");
        check("存档里的负数次数按 0 处理",
                AssassinRules.effectiveCharges(true, -3) == 0, "负数漏出来了");

        check("暗影天性最多同时 1 次机会（不叠加）",
                AssassinRules.INSTINCT_MAX_CHARGES == 1,
                String.valueOf(AssassinRules.INSTINCT_MAX_CHARGES));

        // 侧键优先级（四条互斥、互不覆盖）
        check("侧键：影子形态开着 → 只关闭，不消耗次数",
                AssassinRules.resolveShadowKey(true, 1, false) == AssassinRules.ShadowKeyAction.CLOSE_SHADOW,
                String.valueOf(AssassinRules.resolveShadowKey(true, 1, false)));
        check("侧键：形态关着 + 有次数 → 消耗次数隐身",
                AssassinRules.resolveShadowKey(false, 1, true) == AssassinRules.ShadowKeyAction.USE_INSTINCT,
                String.valueOf(AssassinRules.resolveShadowKey(false, 1, true)));
        check("侧键：形态关着 + 没次数 + 战斗中 → 拒绝",
                AssassinRules.resolveShadowKey(false, 0, true) == AssassinRules.ShadowKeyAction.DENY_IN_COMBAT,
                String.valueOf(AssassinRules.resolveShadowKey(false, 0, true)));
        check("侧键：形态关着 + 没次数 + 脱战 → 打开常驻形态",
                AssassinRules.resolveShadowKey(false, 0, false) == AssassinRules.ShadowKeyAction.OPEN_SHADOW,
                String.valueOf(AssassinRules.resolveShadowKey(false, 0, false)));
        check("影子形态开着时即使有次数也不会被消耗（互不覆盖）",
                AssassinRules.resolveShadowKey(true, 1, true) != AssassinRules.ShadowKeyAction.USE_INSTINCT,
                "次数会被偷走");
        check("战斗中有次数时仍可用暗影天性（它是战斗中唯一能隐一次的手段）",
                AssassinRules.resolveShadowKey(false, 1, true) == AssassinRules.ShadowKeyAction.USE_INSTINCT,
                "战斗中反而不让用");

        // 0.5.2：两种隐身都由「源头屏蔽」保证不被锁定打断，不再靠「被锁就破」
        check("被锁定时隐身不再被打断（改为源头屏蔽可见度与设目标）",
                AssassinRules.stealthSurvivesWitnessed(false) && AssassinRules.stealthSurvivesWitnessed(true),
                "仍会打断");

        // PerfectBlock 桥：selfCheck 环境里根本没有那个类，这里同时验证「降级不抛异常」
        check("完美格挡组接入状态在缺失时安全降级（不抛异常，且为未接入）",
                !PerfectBlockBridge.isInstalled(), "selfCheck 环境下不应为可用");
        check("完美格挡组接入状态行可读", PerfectBlockBridge.statusLine() != null, "null");
        check("未安装时必须返回 false 而不是抛异常",
                !PerfectBlockBridge.isInstalled(), "selfCheck 环境下不应为可用");

        check("护甲效率常量 = 0.20", close(SkillEffects.ASSASSIN_ARMOR_EFFICIENCY, 0.20D),
                String.valueOf(SkillEffects.ASSASSIN_ARMOR_EFFICIENCY));
        check("潜行移速加成常量 = 0.50", close(SkillEffects.ASSASSIN_SNEAK_SPEED_BONUS, 0.50D),
                String.valueOf(SkillEffects.ASSASSIN_SNEAK_SPEED_BONUS));
        check("处决 boss 倍率常量 = 3.0", close(SkillEffects.ASSASSIN_EXECUTION_DAMAGE_MULTIPLIER, 3.0D),
                String.valueOf(SkillEffects.ASSASSIN_EXECUTION_DAMAGE_MULTIPLIER));

        check("学了暗杀专家 → 护甲效率 0.20",
                close(SkillEffects.assassinArmorEfficiency(learned("assassination_expert")), 0.20D),
                String.valueOf(SkillEffects.assassinArmorEfficiency(learned("assassination_expert"))));
        check("没学 → 护甲效率 1.00",
                close(SkillEffects.assassinArmorEfficiency(learned()), 1.0D), "不是 1.0");
        check("狂战士的节点不会给刺客护甲加成",
                close(SkillEffects.assassinArmorEfficiency(learned("unbreakable")), 1.0D), "串了");
        check("学了暗杀专家才有潜行移速",
                close(SkillEffects.assassinSneakSpeedBonus(learned("assassination_expert")), 0.50D)
                        && close(SkillEffects.assassinSneakSpeedBonus(learned()), 0.0D), "错了");
    }

    private static void checkBehindRule() {
        // 目标看向 +Z 方向；玩家在目标背后 = -Z 方向
        check("正后方 1 格在身后锥形内",
                AssassinRules.isBehind(0.0D, -1.0D, 0.0D, 1.0D, 1.0D), "判不到");
        check("正前方 1 格不在身后",
                !AssassinRules.isBehind(0.0D, 1.0D, 0.0D, 1.0D, 1.0D), "误判");
        check("正侧方 1 格不在身后（超出 ±60°）",
                !AssassinRules.isBehind(1.0D, 0.0D, 0.0D, 1.0D, 1.0D), "误判");
        check("斜后方 45° 在身后（半角内）",
                AssassinRules.isBehind(0.7D, -0.7D, 0.0D, 1.0D, 0.99D), "判不到");
        check("距离超过 3 格判不到",
                !AssassinRules.isBehind(0.0D, -3.5D, 0.0D, 1.0D, 3.5D), "误判");
        check("距离正好 3 格可以处决",
                AssassinRules.isBehind(0.0D, -3.0D, 0.0D, 1.0D, 3.0D), "判不到");
        check("零距离不会崩", !AssassinRules.isBehind(0.0D, 0.0D, 0.0D, 1.0D, 0.0D), "崩了");
        check("身后角度常量为 120°", close(AssassinRules.BEHIND_ANGLE_DEGREES, 120.0D),
                String.valueOf(AssassinRules.BEHIND_ANGLE_DEGREES));
        check("处决距离常量为 3 格", close(AssassinRules.EXECUTION_RANGE, 3.0D),
                String.valueOf(AssassinRules.EXECUTION_RANGE));
    }

    private static void checkBossRule() {
        check("最大生命 100 判为 boss", AssassinRules.isBossByHealth(100.0F), "判不到");
        check("最大生命 99 不是 boss", !AssassinRules.isBossByHealth(99.0F), "误判");
        check("攻击力 10 → boss 处决伤害 30",
                close(AssassinRules.bossExecutionDamage(10.0F), 30.0D),
                String.valueOf(AssassinRules.bossExecutionDamage(10.0F)));
        check("boss 血量阈值常量为 100", close(AssassinRules.BOSS_HEALTH_THRESHOLD, 100.0D),
                String.valueOf(AssassinRules.BOSS_HEALTH_THRESHOLD));
    }

    /**
     * 灾兆群袭（0.5.14）：用户验收清单的六项，逐项钉住。
     *
     * <ul>
     *   <li>与死兆互斥（双向：学一个之后另一个不可学）；</li>
     *   <li>前置与死兆相同；</li>
     *   <li>非 boss 处决改走飞刀；</li>
     *   <li>5 格范围；</li>
     *   <li>攻击力 2 倍；</li>
     *   <li>boss 处决不变（不走群伤）。</li>
     * </ul>
     *
     * <p>互斥用 {@link SkillTreeRules#canLearn} 的真实返回值判，不自己再写一遍 if——
     * 否则「规则改了、断言还在测旧口径」这种假绿迟早出现。</p>
     */
    private static void checkCalamitySwarm() {
        // ---- 互斥（双向）----
        Set<String> withOmen = learned(
                "assassination_expert", "shadow_instinct", "blink_strike", "shadow_cloak", "death_omen");
        SkillTreeRules.Check calamityBlocked = SkillTreeRules.canLearn(
                SkillNode.CALAMITY_SWARM, BloodOath.ASSASSIN, withOmen, 5);
        check("学了死兆 → 灾兆群袭不可学（EXCLUSIVE_CONFLICT）",
                calamityBlocked.failure() == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT,
                String.valueOf(calamityBlocked.failure()));

        Set<String> withCalamity = learned(
                "assassination_expert", "shadow_instinct", "blink_strike", "shadow_cloak", "calamity_swarm");
        SkillTreeRules.Check omenBlocked = SkillTreeRules.canLearn(
                SkillNode.DEATH_OMEN, BloodOath.ASSASSIN, withCalamity, 5);
        check("学了灾兆群袭 → 死兆不可学（EXCLUSIVE_CONFLICT）",
                omenBlocked.failure() == SkillTreeRules.Failure.EXCLUSIVE_CONFLICT,
                String.valueOf(omenBlocked.failure()));
        check("互斥冲突时给出的「对方」是死兆",
                calamityBlocked.other() == SkillNode.DEATH_OMEN,
                String.valueOf(calamityBlocked.other()));
        check("互斥冲突时给出的「对方」是灾兆群袭",
                omenBlocked.other() == SkillNode.CALAMITY_SWARM,
                String.valueOf(omenBlocked.other()));

        // ---- 前置与死兆相同 ----
        Set<String> onlyCloak = learned(
                "assassination_expert", "shadow_instinct", "blink_strike", "shadow_cloak");
        check("只学了暗影斗篷 → 灾兆群袭可学（前置与死兆相同）",
                SkillTreeRules.canLearn(SkillNode.CALAMITY_SWARM, BloodOath.ASSASSIN, onlyCloak, 5).ok(),
                "学不了");
        check("只学了暗影斗篷 → 死兆也可学（对照组）",
                SkillTreeRules.canLearn(SkillNode.DEATH_OMEN, BloodOath.ASSASSIN, onlyCloak, 5).ok(),
                "学不了");
        Set<String> noCloak = learned("assassination_expert", "shadow_instinct", "blink_strike");
        check("没学暗影斗篷 → 灾兆群袭不可学（MISSING_PREREQUISITE）",
                SkillTreeRules.canLearn(SkillNode.CALAMITY_SWARM, BloodOath.ASSASSIN, noCloak, 5).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE,
                "判定不对");

        // ---- 处决一律改走飞刀（0.5.17：不再看 boss）/ 没学不变 ----
        check("学了灾兆群袭 → 走飞刀群袭",
                AssassinRules.calamityBranchActive(true), "没走飞刀");
        check("没学灾兆群袭 → 处决行为不变（不走飞刀）",
                !AssassinRules.calamityBranchActive(false), "误触发");
        // 0.5.17 的核心：路由不再接收 isBoss。如果以后有人把 (boolean, boolean) 的旧重载加回来，
        // 「boss 又走处决」会静默复发——所以这里直接用反射钉住签名。
        boolean singleArgRoute;
        boolean hasBossAwareOverload;
        try {
            AssassinRules.class.getMethod("executionRoute", boolean.class);
            singleArgRoute = true;
        } catch (NoSuchMethodException missing) {
            singleArgRoute = false;
        }
        try {
            AssassinRules.class.getMethod("executionRoute", boolean.class, boolean.class);
            hasBossAwareOverload = true;
        } catch (NoSuchMethodException expected) {
            hasBossAwareOverload = false;
        }
        check("处决路由只有「学没学」一个入参（boss 不再单独处理）",
                singleArgRoute && !hasBossAwareOverload,
                "singleArg=" + singleArgRoute + " bossOverload=" + hasBossAwareOverload);

        // ---- 飞刀必须慢到看得见（0.5.17：真机反馈「没有动画」的根因是 4 tick 内就消失）----
        check("飞刀速度 <= 0.8 格/tick（5 格至少 6 tick，客户端才收得到 spawn 包）",
                com.example.isekai_life.entity.ThrownDagger.SPEED_PER_TICK > 0.0D
                        && com.example.isekai_life.entity.ThrownDagger.SPEED_PER_TICK <= 0.8D,
                String.valueOf(com.example.isekai_life.entity.ThrownDagger.SPEED_PER_TICK));
        check("飞刀最长寿命 >= 15 tick",
                com.example.isekai_life.entity.ThrownDagger.MAX_LIFE_TICKS >= 15,
                String.valueOf(com.example.isekai_life.entity.ThrownDagger.MAX_LIFE_TICKS));

        // ---- 5 格范围 ----
        check("飞刀范围常量 = 5 格", close(AssassinRules.CALAMITY_RADIUS, 5.0D),
                String.valueOf(AssassinRules.CALAMITY_RADIUS));
        check("4.9 格在范围内", AssassinRules.withinCalamityRadius(4.9D), "漏判");
        check("正好 5 格在范围内（边界含等号）", AssassinRules.withinCalamityRadius(5.0D), "边界漏了");
        check("5.1 格在范围外", !AssassinRules.withinCalamityRadius(5.1D), "误判");
        check("0 格不会崩且算在范围内", AssassinRules.withinCalamityRadius(0.0D), "崩了");

        // ---- 攻击力 2 倍（口径与其它处决数值一致：attack × 常量）----
        check("每把飞刀伤害 = 攻击力 ×2（10 → 20）",
                close(AssassinRules.calamityDamage(10.0F), 20.0D),
                String.valueOf(AssassinRules.calamityDamage(10.0F)));
        check("飞刀倍率常量为 2.0",
                close(SkillEffects.ASSASSIN_CALAMITY_DAMAGE_MULTIPLIER, 2.0D),
                String.valueOf(SkillEffects.ASSASSIN_CALAMITY_DAMAGE_MULTIPLIER));
        check("倍率口径与 boss 处决一致（都是 attack × 常量，不是加算）",
                close(AssassinRules.calamityDamage(7.0F), 14.0D)
                        && close(AssassinRules.bossExecutionDamage(7.0F), 21.0D),
                "口径不一致");

        // ---- SkillEffects 生效判定（必须走 normalise，脏数据不能两套同时生效）----
        check("SkillEffects：学了灾兆群袭 → hasCalamitySwarm 为真",
                SkillEffects.hasCalamitySwarm(learned("calamity_swarm")), "判不到");
        check("SkillEffects：没学 → 为假",
                !SkillEffects.hasCalamitySwarm(learned()), "误判");
        check("SkillEffects：脏存档两个都学 → 死兆优先，灾兆不生效",
                !SkillEffects.hasCalamitySwarm(learned("death_omen", "calamity_swarm")),
                "两套效果同时生效了");

        // ---- 0.5.15：瞬影杀的击杀分支共用同一份路由（右键处决 / 瞬影杀不再各写一份判定）----
        check("路由：学过 → 飞刀群袭（右键 / 瞬影杀 / 排队三处共用）",
                AssassinRules.executionRoute(true) == AssassinRules.ExecutionRoute.CALAMITY_SWARM,
                String.valueOf(AssassinRules.executionRoute(true)));
        check("路由：没学 → 原处决（含 boss 的攻击力×3 分支）",
                AssassinRules.executionRoute(false) == AssassinRules.ExecutionRoute.EXECUTE,
                String.valueOf(AssassinRules.executionRoute(false)));

        // ---- 友善单位不挨打（用户口径：宠物、队友这种友善单位不造成伤害）----
        check("友善判定：自己 → 不挨打", !AssassinRules.isCalamityVictim(true, false, false, true), "打自己了");
        check("友善判定：队友（其他玩家）→ 不挨打",
                !AssassinRules.isCalamityVictim(false, true, false, true), "打队友了");
        check("友善判定：宠物（有主生物）→ 不挨打",
                !AssassinRules.isCalamityVictim(false, false, true, true), "打宠物了");
        check("友善判定：非敌对（动物 / 村民 / 水生）→ 不挨打",
                !AssassinRules.isCalamityVictim(false, false, false, false), "误伤中立生物");
        check("友善判定：敌对生物 → 挨打",
                AssassinRules.isCalamityVictim(false, false, false, true), "打不到怪");

        // ---- 瞬影杀改飞刀后的「真死才刷新冷却」----
        check("瞬影杀击杀验证窗口 = 20 tick", AssassinRules.CALAMITY_WATCH_TICKS == 20,
                String.valueOf(AssassinRules.CALAMITY_WATCH_TICKS));
        check("验证窗口不短于飞刀最长寿命（20 tick）",
                AssassinRules.CALAMITY_WATCH_TICKS >= 20, "窗口太短，飞刀还在飞就判失败");

        // ---- 接线钉：路由与友善过滤必须真的接进运行时（否则纯函数全绿也没用）----
        byte[] handlerClass = readBytes("/com/example/isekai_life/skill/AssassinHandler.class");
        check("AssassinHandler 编译产物可读（用于查路由接线）", handlerClass != null, "读不到 class");
        String handlerPool = handlerClass == null
                ? "" : new String(handlerClass, StandardCharsets.ISO_8859_1);
        check("处决 / 瞬影杀真的调用了统一路由（字节码常量池命中 executionRoute）",
                handlerPool.contains("executionRoute"), "没接上 → 瞬影杀击杀仍走处决");
        check("友善过滤真的接进了目标选择（字节码常量池命中 isFriendlyTarget）",
                handlerPool.contains("isFriendlyTarget"), "没接上 → 宠物队友会挨打");
        check("瞬时影杀击杀验证真的接进了 tick（字节码常量池命中 tickBlinkKillWatch）",
                handlerPool.contains("tickBlinkKillWatch"), "没接上 → 冷却不会被清零");

        // ---- 0.5.16：本流派「所有」处决入口都要受路由保护 ----
        // 字节码常量池只能证明「类里引用了 executionRoute」，分不清是哪个方法用的，
        // 所以这一组改读源码：按方法名切出 tickPendingBlinkExecute 的方法体单独检查。
        // ⚠ 前提：selfCheck 由 Gradle 在工程根目录运行（`gradlew selfCheck` 的默认工作目录）。
        String handlerSource = readSource(
                "src/main/java/com/example/isekai_life/skill/AssassinHandler.java");
        check("源码可读（selfCheck 需在工程根目录运行）", handlerSource != null,
                "读不到 AssassinHandler.java");
        if (handlerSource != null) {
            int methodStart = handlerSource.indexOf("private static void tickPendingBlinkExecute");
            int nextMethod = methodStart < 0 ? -1
                    : handlerSource.indexOf("private static void ", methodStart + 10);
            String body = methodStart < 0 ? ""
                    : handlerSource.substring(methodStart, nextMethod > methodStart ? nextMethod : handlerSource.length());
            check("排队中的瞬影杀处决也走灾兆路由（tickPendingBlinkExecute 内引用 executionRoute）",
                    body.contains("executionRoute"),
                    "漏了这条入口 → 排队期间学会技能仍会播处决");

            // 本流派调用「重生处决入口」的地方必须只有两处：右键处决 + 瞬影杀排队。
            // 以后谁再新开一个处决入口而忘了接灾兆路由，这条会先红。
            long executeCalls = handlerSource.lines()
                    .filter(line -> line.contains("EpicFightBridge.execute("))
                    .count();
            check("本流派调用重生处决的入口恰好 2 处（右键 / 瞬影杀排队）",
                    executeCalls == 2L, "实际 " + executeCalls + " 处");
        }

        // ---- 0.5.18：右键不能再叠第三方（重生）自己的处决 ----
        // 反编译重生 0.20.12.2：Execute#onRightClickEntity 自己就是 EntityInteract 监听器，
        // 且不检查 event.isCanceled()——所以本模组在外面取消事件对它无效，必须用 mixin 拦。
        String mixinConfig = readText("/isekai_life.mixins.json");
        check("mixin 配置登记了「拦截重生右键处决」的注入",
                mixinConfig != null && mixinConfig.contains("common.ResurrectionExecuteMixin"),
                "mixins.json 里没有");
        String mixinSource = readSource(
                "src/main/java/com/example/isekai_life/mixin/common/ResurrectionExecuteMixin.java");
        check("注入体按「学了灾兆群袭」取消第三方右键处决（源码含 hasCalamitySwarm）",
                mixinSource != null && mixinSource.contains("hasCalamitySwarm"),
                "没接上 → 右键仍会演重生的处决");
        check("注入体只切 onRightClickEntity（不碰招架/耐力条路径）",
                mixinSource != null && mixinSource.contains("\"onRightClickEntity\""),
                "目标方法名不对");

        // ---- 0.5.19：走 CombatEvolution 的处决通道 + 拦它自己的右键处决 ----
        String mixinCfg = readText("/isekai_life.mixins.json");
        check("mixin 配置登记了「拦截 CombatEvolution 右键处决」的注入",
                mixinCfg != null && mixinCfg.contains("common.CombatEvolutionAssassinateMixin"),
                "没登记");
        String ceMixin = readSource(
                "src/main/java/com/example/isekai_life/mixin/common/CombatEvolutionAssassinateMixin.java");
        check("拦截同时覆盖背刺与正面处决两个入口（只拦一个仍会被它处决）",
                ceMixin != null && ceMixin.contains("tryAssassinate") && ceMixin.contains("tryExecute"),
                "只拦了一个入口");
        check("拦截条件用「学了灾兆群袭」（源码含 hasCalamitySwarm）",
                ceMixin != null && ceMixin.contains("hasCalamitySwarm"), "条件不对");

        boolean hasForceExecute = false;
        boolean hasAnimationOnly = false;
        for (java.lang.reflect.Method method : CombatEvolutionBridge.class.getDeclaredMethods()) {
            if (method.getName().equals("forceExecute") && method.getParameterCount() == 2) {
                hasForceExecute = true;
            }
            if (method.getName().equals("playExecutionAnimationOnly") && method.getParameterCount() == 2) {
                hasAnimationOnly = true;
            }
        }
        check("CombatEvolutionBridge 暴露 forceExecute(玩家, 目标)", hasForceExecute, "签名不对");
        check("CombatEvolutionBridge 暴露 playExecutionAnimationOnly(玩家, 目标)", hasAnimationOnly, "签名不对");

        boolean hasAssassinate = false;
        for (java.lang.reflect.Method method : CombatEvolutionBridge.class.getDeclaredMethods()) {
            if (method.getName().equals("tryAssassinate") && method.getParameterCount() == 1) {
                hasAssassinate = true;
            }
        }
        check("CombatEvolutionBridge 暴露 tryAssassinate(玩家)（瞬影杀走背刺入口）", hasAssassinate, "签名不对");

        String ceHandlerSrc = readSource("src/main/java/com/example/isekai_life/skill/AssassinHandler.java");
        long ceCalls = ceHandlerSrc == null ? 0L : ceHandlerSrc.lines()
                .filter(line -> line.contains("CombatEvolutionBridge.forceExecute("))
                .count();
        check("右键处决走 forceExecute（恰好 1 处）", ceCalls == 1L, "实际 " + ceCalls + " 处");
        long assassinateCalls = ceHandlerSrc == null ? 0L : ceHandlerSrc.lines()
                .filter(line -> line.contains("CombatEvolutionBridge.tryAssassinate("))
                .count();
        check("瞬影杀击杀走 tryAssassinate（恰好 1 处）", assassinateCalls == 1L,
                "实际 " + assassinateCalls + " 处");
        check("boss 只播它的动画、不进它的处决任务（否则 boss 会被真处决）",
                ceHandlerSrc != null
                        && ceHandlerSrc.contains("CombatEvolutionBridge.playExecutionAnimationOnly("),
                "boss 可能被真处决");

        // ---- 0.5.21：投掷动作要用真实存在的资源（上一版猜的 DAGGER_THROW 在真机上不存在）----
        String bridgeSrc = readSource("src/main/java/com/example/isekai_life/skill/EpicFightBridge.java");
        check("投掷动作候选用重生的 THROW_SKILL（ThrowSkillAnimation）",
                bridgeSrc != null && bridgeSrc.contains("\"THROW_SKILL\""), "候选名不对");
        check("EF 本体的 BIPED_JAVELIN_THROW 作为兜底",
                bridgeSrc != null && bridgeSrc.contains("BIPED_JAVELIN_THROW"), "没有兜底动作");
        check("不再使用不存在的 DAGGER_THROW 候选（真机日志证明它找不到）",
                bridgeSrc != null && !bridgeSrc.contains("\"DAGGER_THROW\""), "旧候选还在");

        // ---- 0.5.22：右键没反应要给解释（只保留「站位不对」，0.5.23 删掉「需要影子形态」）----
        String handlerSrc2 = readSource("src/main/java/com/example/isekai_life/skill/AssassinHandler.java");
        check("站位不对时给「需要站背后」提示",
                handlerSrc2 != null && handlerSrc2.contains("calamity_hint_position"), "没接提示");
        // 0.5.23：这条提示在真机上 100% 误报——处决成功会立刻破影，同一次右键的第二次派发
        // 必然处于「没隐身」状态。所以整条删掉，并用断言防止有人再把它加回来。
        check("不再提示「需要影子形态」（成功处决破影后会被重复派发误报）",
                handlerSrc2 != null && !handlerSrc2.contains("calamity_hint_stealth"),
                "误报提示又回来了");
        check("重复派发在入口就被吞掉（避免第二次派发走到任何分支）",
                handlerSrc2 != null && handlerSrc2.contains("isDuplicateExecution("),
                "入口没有去重");
        check("提示只在学了灾兆群袭时出现（notifyHint 里判断 hasCalamitySwarm）",
                handlerSrc2 != null && handlerSrc2.contains("private static void notifyHint(")
                        && handlerSrc2.contains("hasCalamitySwarm(SkillTreeData.learned(player))"),
                "提示没有门槛，会打扰普通右键");
    }

    /**
     * 极限切割（第七天赋，0.5.24）：节点结构、可学性、0.4/0.7 秒窗口归属、半额/全额伤害、
     * 「勉强一次」的冷却、以及与既有链路的接线。
     *
     * <p>这一组断言就是验收标准的机器版：显形处决默认半额、0.4 秒内招架全额 + 隐身、
     * 0.4–0.7 秒招架全额、超过 0.7 秒仍是半额。</p>
     */
    private static void checkExtremeSlash() {
        final AssassinRules.ExtremeSlashOutcome half = AssassinRules.ExtremeSlashOutcome.HALF;
        final AssassinRules.ExtremeSlashOutcome parry = AssassinRules.ExtremeSlashOutcome.PARRY;
        final AssassinRules.ExtremeSlashOutcome perfect = AssassinRules.ExtremeSlashOutcome.PERFECT;

        // ---- 节点：放在死兆 / 灾兆群袭之后，前置二选一，不进互斥组 ----
        SkillNode node = SkillNode.EXTREME_SLASH;
        check("极限切割属于刺客", node.job() == BloodOath.ASSASSIN, String.valueOf(node.job()));
        check("极限切割花费 1 点", node.cost() == 1, "实际 " + node.cost());
        check("极限切割的前置是死兆（二选一之一）",
                "death_omen".equals(node.requiredId()), String.valueOf(node.requiredId()));
        check("极限切割的备选前置是灾兆群袭（死兆 或 灾兆都能学）",
                node.hasAlternatePrerequisite()
                        && node.alternateRequired() == SkillNode.CALAMITY_SWARM,
                String.valueOf(node.alternateRequired()));
        check("极限切割不参与互斥组（两条分支都能学）", node.exclusiveGroup() == null,
                String.valueOf(node.exclusiveGroup()));
        check("极限切割排在死兆 / 灾兆之后（列号 +1、与死兆同排）",
                node.column() == SkillNode.DEATH_OMEN.column() + 1
                        && node.column() == SkillNode.CALAMITY_SWARM.column() + 1
                        && node.row() == SkillNode.DEATH_OMEN.row(),
                node.column() + "," + node.row() + " vs 死兆 "
                        + SkillNode.DEATH_OMEN.column() + "," + SkillNode.DEATH_OMEN.row());
        check("极限切割的行号在界面可见范围内（row 0..2）",
                node.row() >= 0 && node.row() <= 2, String.valueOf(node.row()));
        // 界面几何：TREE_X=20、COL_STEP=60、NODE_SIZE=44、DETAIL_X 在 0.5.26 从 316 加宽到 372。
        // 列 5 最右 = 20 + 5*60 + 44 = 364 < 372，第 5 列不会压到右侧详情面板。
        check("第 5 列节点不压右侧详情面板（20 + 5*60 + 44 < 372）",
                20 + node.column() * 60 + 44 < 372, String.valueOf(20 + node.column() * 60 + 44));
        check("极限切割的图标文件名与 id 一致",
                node.iconPath().equals("textures/gui/skill_extreme_slash.png"), node.iconPath());

        // ---- 可学性：学死兆或学灾兆群袭都能学（用户口径）----
        Set<String> withOmen = learned("assassination_expert", "shadow_instinct", "blink_strike",
                "shadow_cloak", "death_omen");
        check("学了死兆 → 极限切割可学（满足 requiredId）",
                SkillTreeRules.canLearn(node, BloodOath.ASSASSIN, withOmen, 5).ok(), "被拦了");
        Set<String> withCalamity = learned("assassination_expert", "shadow_instinct", "blink_strike",
                "shadow_cloak", "calamity_swarm");
        check("学了灾兆群袭 → 极限切割可学（满足备选前置）",
                SkillTreeRules.canLearn(node, BloodOath.ASSASSIN, withCalamity, 5).ok(), "被拦了");
        Set<String> cloakOnly = learned("assassination_expert", "shadow_instinct", "blink_strike",
                "shadow_cloak");
        check("只学暗影斗篷（死兆/灾兆都没学）→ 极限切割不可学（MISSING_PREREQUISITE）",
                SkillTreeRules.canLearn(node, BloodOath.ASSASSIN, cloakOnly, 5).failure()
                        == SkillTreeRules.Failure.MISSING_PREREQUISITE, "判定不对");

        // ---- 窗口口径：0.7 秒 = 14 tick，其中 0.4 秒 = 8 tick 是完美 ----
        check("招架窗口 = 0.7 秒 = 14 tick", AssassinRules.EXTREME_SLASH_PARRY_WINDOW_TICKS == 14,
                String.valueOf(AssassinRules.EXTREME_SLASH_PARRY_WINDOW_TICKS));
        check("完美招架窗口 = 0.4 秒 = 8 tick", AssassinRules.EXTREME_SLASH_PERFECT_WINDOW_TICKS == 8,
                String.valueOf(AssassinRules.EXTREME_SLASH_PERFECT_WINDOW_TICKS));
        check("完美窗口严格短于招架窗口",
                AssassinRules.EXTREME_SLASH_PERFECT_WINDOW_TICKS
                        < AssassinRules.EXTREME_SLASH_PARRY_WINDOW_TICKS, "两个窗口一样长");

        // ---- 判定归属：0.4 内完美 / 0.4–0.7 招架 / 超过 0.7 半额（两端都含）----
        check("第 0 tick 完美 → PERFECT",
                AssassinRules.extremeSlashOutcome(0, true) == perfect,
                String.valueOf(AssassinRules.extremeSlashOutcome(0, true)));
        check("第 8 tick 完美 → PERFECT（0.4 秒边界含）",
                AssassinRules.extremeSlashOutcome(8, true) == perfect,
                String.valueOf(AssassinRules.extremeSlashOutcome(8, true)));
        check("第 9 tick 完美 → PARRY（0.4–0.7 秒区间只给全额，不给隐身）",
                AssassinRules.extremeSlashOutcome(9, true) == parry,
                String.valueOf(AssassinRules.extremeSlashOutcome(9, true)));
        check("第 14 tick 招架 → PARRY（0.7 秒边界含）",
                AssassinRules.extremeSlashOutcome(14, false) == parry,
                String.valueOf(AssassinRules.extremeSlashOutcome(14, false)));
        check("第 15 tick 招架 → HALF（超过 0.7 秒只结算半额）",
                AssassinRules.extremeSlashOutcome(15, false) == half,
                String.valueOf(AssassinRules.extremeSlashOutcome(15, false)));
        check("第 0 tick 普通招架 → PARRY（0.4 内非完美：全额但不隐身）",
                AssassinRules.extremeSlashOutcome(0, false) == parry,
                String.valueOf(AssassinRules.extremeSlashOutcome(0, false)));
        check("负 elapsed → HALF（防御性）",
                AssassinRules.extremeSlashOutcome(-1, true) == half,
                String.valueOf(AssassinRules.extremeSlashOutcome(-1, true)));
        check("判定只升不降：HALF 不会覆盖 PARRY / PERFECT",
                AssassinRules.betterOf(parry, half) == parry
                        && AssassinRules.betterOf(perfect, parry) == perfect
                        && AssassinRules.betterOf(half, parry) == parry,
                "会被低级结果盖掉");

        // ---- 伤害：正常处决 = 攻击力 ×3，半额 = ×1.5；灾兆 = ×2 / 半额 ×1 ----
        check("半额 = 攻击力 ×1.5（10 → 15）",
                close(AssassinRules.extremeSlashDamage(10.0F, half), 15.0D),
                String.valueOf(AssassinRules.extremeSlashDamage(10.0F, half)));
        check("招架成功 = 正常处决 = 攻击力 ×3（10 → 30）",
                close(AssassinRules.extremeSlashDamage(10.0F, parry), 30.0D),
                String.valueOf(AssassinRules.extremeSlashDamage(10.0F, parry)));
        check("完美招架 = 正常处决 = 攻击力 ×3（10 → 30）",
                close(AssassinRules.extremeSlashDamage(10.0F, perfect), 30.0D),
                String.valueOf(AssassinRules.extremeSlashDamage(10.0F, perfect)));
        check("半额正好是正常处决的一半",
                close(AssassinRules.extremeSlashDamage(7.0F, half) * 2.0D,
                        AssassinRules.extremeSlashDamage(7.0F, parry)),
                "不是一半");
        check("灾兆群袭：半额每把 = 攻击力 ×1（10 → 10）",
                close(AssassinRules.extremeSlashCalamityDamage(10.0F, half), 10.0D),
                String.valueOf(AssassinRules.extremeSlashCalamityDamage(10.0F, half)));
        check("灾兆群袭：招架成功 / 完美每把 = 攻击力 ×2（10 → 20）",
                close(AssassinRules.extremeSlashCalamityDamage(10.0F, parry), 20.0D)
                        && close(AssassinRules.extremeSlashCalamityDamage(10.0F, perfect), 20.0D),
                "倍率不对");
        check("SkillEffects：正常倍率 3.0 / 半额 1.5",
                close(SkillEffects.ASSASSIN_EXTREME_SLASH_DAMAGE_MULTIPLIER, 3.0D)
                        && close(SkillEffects.ASSASSIN_EXTREME_SLASH_HALF_DAMAGE_MULTIPLIER, 1.5D),
                SkillEffects.ASSASSIN_EXTREME_SLASH_DAMAGE_MULTIPLIER + " / "
                        + SkillEffects.ASSASSIN_EXTREME_SLASH_HALF_DAMAGE_MULTIPLIER);
        check("SkillEffects：学了极限切割 → hasExtremeSlash 为真",
                SkillEffects.hasExtremeSlash(learned("extreme_slash")), "判不到");
        check("SkillEffects：没学 → 为假", !SkillEffects.hasExtremeSlash(learned()), "误判");

        // ---- 「勉强可以打出一次」：10 秒冷却 + 显形限定 ----
        check("显形处决冷却 = 10 秒 = 200 tick",
                AssassinRules.EXTREME_SLASH_COOLDOWN_TICKS == 200,
                String.valueOf(AssassinRules.EXTREME_SLASH_COOLDOWN_TICKS));
        check("拒绝：未学",
                AssassinRules.extremeSlashDenial(false, false, 0L, 0L)
                        == AssassinRules.ExtremeSlashDenial.NOT_LEARNED, "没拦");
        check("拒绝：当前隐身（显形限定技能不适用）",
                AssassinRules.extremeSlashDenial(true, true, 0L, 0L)
                        == AssassinRules.ExtremeSlashDenial.NOT_VISIBLE, "没拦");
        check("拒绝：冷却中",
                AssassinRules.extremeSlashDenial(true, false, 100L, 50L)
                        == AssassinRules.ExtremeSlashDenial.COOLDOWN, "没拦");
        check("可用：冷却结束的那一刻（边界含）",
                AssassinRules.extremeSlashDenial(true, false, 50L, 50L)
                        == AssassinRules.ExtremeSlashDenial.NONE, "边界漏了");

        // ---- 触发方式：鼠标侧键4 + 右键（组合键归属纯函数）----
        check("组合键：刺客 + 学过 + 显形 → 拦截右键",
                AssassinRules.extremeSlashComboAction(true, true, false)
                        == AssassinRules.ExtremeSlashComboAction.INTERCEPT, "没拦");
        check("组合键：隐身时放行（右键处决走既有链路）",
                AssassinRules.extremeSlashComboAction(true, true, true)
                        == AssassinRules.ExtremeSlashComboAction.PASS_THROUGH, "误拦");
        check("组合键：没学极限切割 → 放行",
                AssassinRules.extremeSlashComboAction(true, false, false)
                        == AssassinRules.ExtremeSlashComboAction.PASS_THROUGH, "误拦");
        check("组合键：非刺客 → 放行",
                AssassinRules.extremeSlashComboAction(false, true, false)
                        == AssassinRules.ExtremeSlashComboAction.PASS_THROUGH, "误拦");

        // ---- 复用接线：完美判定、姿态、动画、tick、灾兆分支 ----
        String listenerSrc = readSource(
                "src/main/java/com/example/isekai_life/compat/PerfectBlockListener.java");
        check("完美招架复用「完美格挡组」的公开事件（Listener 转发 onPerfectParry）",
                listenerSrc != null && listenerSrc.contains("onPerfectParry"), "没有转发");
        check("完美格挡与完美闪避都会转发（PERFECT_BLOCK 也传进来）",
                listenerSrc != null && listenerSrc.contains("PerfectActionType.PERFECT_BLOCK"),
                "只传了闪避");

        boolean hasGuarding = false;
        for (java.lang.reflect.Method method : EpicFightBridge.class.getDeclaredMethods()) {
            if (method.getName().equals("isGuarding") && method.getParameterCount() == 1) {
                hasGuarding = true;
            }
        }
        check("EpicFightBridge 暴露招架姿态探针 isGuarding(玩家)", hasGuarding, "签名不对");

        String handlerSource = readSource(
                "src/main/java/com/example/isekai_life/skill/AssassinHandler.java");
        check("极限切割源码可读（selfCheck 需在工程根目录运行）", handlerSource != null,
                "读不到 AssassinHandler.java");
        if (handlerSource != null) {
            int start = handlerSource.indexOf("private static void startExtremeSlash");
            int nextMethod = start < 0 ? -1 : handlerSource.indexOf("private static void ", start + 10);
            String startBody = start < 0 ? "" : handlerSource.substring(start,
                    nextMethod > start ? nextMethod : handlerSource.length());
            check("极限切割的动作复用 boss 处决动画（只播动画的两个既有入口）",
                    startBody.contains("playExecutionAnimationOnly")
                            && startBody.contains("playPlayerExecutionAnimation"),
                    "没有复用既有动画入口");
            check("极限切割不走真处决（startExtremeSlash 不调 forceExecute）",
                    !startBody.contains("forceExecute"), "动画会自己结算伤害");
            // 0.5.25：显形处决不再由「普通右键」触发，改为组合键；onEntityInteract 的显形分支必须
            // 只做 return（否则显形右键又会变成处决键，和 0.4.0 修掉的问题同形）。
            int interactStart = handlerSource.indexOf("public static void onEntityInteract");
            int interactEnd = interactStart < 0 ? -1
                    : handlerSource.indexOf("private static void notifyHint", interactStart);
            String interactBody = interactStart < 0 ? "" : handlerSource.substring(interactStart,
                    interactEnd > interactStart ? interactEnd : handlerSource.length());
            check("显形状态下的普通右键恢复纯交互（onEntityInteract 不再起始处决）",
                    !interactBody.contains("startExtremeSlash")
                            && interactBody.contains("!isStealthActive(player)"),
                    "显形右键仍会直接处决");
            check("组合键入口存在（extremeSlashByKey）",
                    handlerSource.contains("public static void extremeSlashByKey(ServerPlayer player)"),
                    "入口没写");
            int byKeyStart = handlerSource.indexOf("public static void extremeSlashByKey");
            int byKeyEnd = byKeyStart < 0 ? -1
                    : handlerSource.indexOf("private static ", byKeyStart);
            String byKeyBody = byKeyStart < 0 ? "" : handlerSource.substring(byKeyStart,
                    byKeyEnd > byKeyStart ? byKeyEnd : handlerSource.length());
            check("组合键目标用准星锥形选（selectBlinkTarget），不要求背后/贴身",
                    byKeyBody.contains("selectBlinkTarget(player)"), "没有准星选目标");
            check("极限切割不再做「必须站背后」的判定（入口不调 canExecute）",
                    !byKeyBody.contains("canExecute("), "背后判定还在");
            // 0.5.27：招架信号 = 窗口内被攻击（EF 处决动画锁死格挡/闪避，姿态探针在真机恒 false）
            check("招架信号 = 窗口内被攻击（LivingHurtEvent 处理器 onExtremeSlashHurt）",
                    handlerSource.contains("public static void onExtremeSlashHurt(LivingHurtEvent event)"),
                    "没有受击处理器");
            int tickStart = handlerSource.indexOf("private static void tickExtremeSlash");
            int tickEnd = tickStart < 0 ? -1
                    : handlerSource.indexOf("private static void ", tickStart + 10);
            String tickBody = tickStart < 0 ? "" : handlerSource.substring(tickStart,
                    tickEnd > tickStart ? tickEnd : handlerSource.length());
            check("窗口判定不再依赖姿态探针（tickExtremeSlash 不调 isGuarding）",
                    !tickBody.contains("isGuarding"), "还在用姿态探针");
            check("窗口判定不再依赖 perfectSeen 字段（被攻击事件直接定档）",
                    !handlerSource.contains("perfectSeen"), "旧字段还在");
            check("窗口在 tick 里推进（onPlayerTick 调 tickExtremeSlash）",
                    handlerSource.contains("tickExtremeSlash(player)"), "没有 tick 推进");
            check("到点结算（tickExtremeSlash 调 settleExtremeSlash）",
                    handlerSource.contains("settleExtremeSlash(player, pending)"), "没有结算");
            check("学了灾兆群袭时结算走投掷飞刀（calamitySwarm 带伤害重载）",
                    handlerSource.contains("calamitySwarm(player, each)"), "没有走飞刀");
            // 0.5.28：招架信号 = 窗口内再按一次右键（EF 处决动画锁死格挡，被攻击信号在单目标时也拿不到）
            check("服务端把窗口内的按键分流成招架（extremeSlashByKey 先走 tryExtremeSlashParry）",
                    byKeyBody.contains("tryExtremeSlashParry(player)"), "没分流，招架请求会被冷却吃掉");
            check("招架按键按 0.4 / 0.7 秒分档（tryExtremeSlashParry 调 extremeSlashOutcome）",
                    handlerSource.contains("extremeSlashOutcome(since"), "没判档");
            check("处决动画开始后给客户端下发招架窗口（ExtremeSlashWindowPacket）",
                    startBody.contains("ExtremeSlashWindowPacket"), "客户端不知道窗口什么时候开");
        }

        byte[] handlerClass = readBytes("/com/example/isekai_life/skill/AssassinHandler.class");
        String handlerPool = handlerClass == null
                ? "" : new String(handlerClass, StandardCharsets.ISO_8859_1);
        check("极限切割接进了完美招架事件（字节码常量池命中 onPerfectParry）",
                handlerPool.contains("onPerfectParry"), "没接上");
        check("招架处理器在字节码里（onExtremeSlashHurt，窗口内被攻击）",
                handlerPool.contains("onExtremeSlashHurt"), "没接上");
        check("服务端组合键入口在字节码里（extremeSlashByKey）",
                handlerPool.contains("extremeSlashByKey"), "没接上");

        // ---- 客户端与网络：组合键必须真的发得出去（源码 + 字节码双重钉）----
        String clientSource = readSource(
                "src/main/java/com/example/isekai_life/client/ClientForgeEvents.java");
        check("客户端组合键判定走纯函数 extremeSlashComboAction",
                clientSource != null && clientSource.contains("extremeSlashComboAction"), "没判组合键");
        check("客户端会发极限切割包（源码含 ExtremeSlashPacket）",
                clientSource != null && clientSource.contains("ExtremeSlashPacket"), "没发包");
        check("客户端会取消这次右键（shouldInterceptExtremeCombo + setCanceled）",
                clientSource != null && clientSource.contains("shouldInterceptExtremeCombo()")
                        && clientSource.contains("event.setCanceled(true)"), "右键没被拦");

        String networkSource = readSource(
                "src/main/java/com/example/isekai_life/network/NetworkHandler.java");
        check("网络层注册了极限切割包",
                networkSource != null && networkSource.contains("ExtremeSlashPacket.class"), "没注册");
        check("协议版本不低于 11（0.5.29 血之狂宴又把它升到 12）",
                protocolVersion(networkSource) >= 11, String.valueOf(protocolVersion(networkSource)));
        check("网络层注册了招架窗口包（S2C）",
                networkSource != null && networkSource.contains("ExtremeSlashWindowPacket.class"),
                "没注册窗口包");
        String windowPacketSource = readSource(
                "src/main/java/com/example/isekai_life/network/ExtremeSlashWindowPacket.java");
        check("窗口包在客户端侧打开招架窗口（DistExecutor 侧检查）",
                windowPacketSource != null && windowPacketSource.contains("ClientExtremeSlashWindow.open"),
                "没接上客户端窗口");
        String windowClientSource = readSource(
                "src/main/java/com/example/isekai_life/client/ClientExtremeSlashWindow.java");
        check("客户端招架窗口有开关与重置（open / isOpen / reset）",
                windowClientSource != null && windowClientSource.contains("void open(int ticks)")
                        && windowClientSource.contains("boolean isOpen()")
                        && windowClientSource.contains("void reset()"), "窗口类不完整");
        check("客户端在窗口内按右键发招架请求（判 ClientExtremeSlashWindow.isOpen）",
                clientSource != null && clientSource.contains("ClientExtremeSlashWindow.isOpen()"),
                "没读窗口");
        check("客户端断线时重置窗口（不留 1.5 秒的右键黑洞）",
                clientSource != null && clientSource.contains("ClientExtremeSlashWindow.reset()"),
                "没重置");
        String packetSource = readSource(
                "src/main/java/com/example/isekai_life/network/ExtremeSlashPacket.java");
        check("包处理器调用服务端入口 extremeSlashByKey",
                packetSource != null && packetSource.contains("extremeSlashByKey"), "没接上");

        byte[] clientClass = readBytes("/com/example/isekai_life/client/ClientForgeEvents.class");
        String clientPool = clientClass == null
                ? "" : new String(clientClass, StandardCharsets.ISO_8859_1);
        check("客户端字节码常量池命中 ExtremeSlashPacket（真的发包）",
                clientPool.contains("ExtremeSlashPacket"), "没接上");
        check("客户端字节码常量池命中 extremeSlashComboAction",
                clientPool.contains("extremeSlashComboAction"), "没接上");
    }

    private static void checkForgetLinkage() {
        Set<String> learnedSet = learned("assassination_expert");
        SkillTreeRules.ForgetPlan plan = SkillTreeRules.forgetPlan(
                SkillNode.ASSASSINATION_EXPERT, learnedSet);
        check("遗忘暗杀专家退还 1 点", plan.nodes().size() == 1 && plan.refund() == 1,
                plan.nodes().size() + " 个 / " + plan.refund() + " 点");

        Set<String> after = new LinkedHashSet<>(learnedSet);
        for (SkillNode node : plan.nodes()) {
            after.remove(node.id());
        }
        check("遗忘后护甲效率回到 1.00",
                close(SkillEffects.assassinArmorEfficiency(after), 1.0D),
                String.valueOf(SkillEffects.assassinArmorEfficiency(after)));
        check("遗忘后不再有潜行移速",
                close(SkillEffects.assassinSneakSpeedBonus(after), 0.0D), "还在加");
        check("遗忘后重新可学",
                SkillTreeRules.canLearn(SkillNode.ASSASSINATION_EXPERT,
                        BloodOath.ASSASSIN, after, 3).ok(), "学不了");
    }

    // ------------------------------------------------------------------
    // 处决位置守卫（EF 处决动画会挪人，守卫必须把它拉回）
    // ------------------------------------------------------------------
    private static void checkExecutionGuard() {
        // ---- 重复派发去重（Forge 对一次右键派发两次 EntityInteract）----
        check("处决去重窗口 8 tick", AssassinRules.EXECUTION_COOLDOWN_TICKS == 8,
                String.valueOf(AssassinRules.EXECUTION_COOLDOWN_TICKS));
        check("同一 tick 的第二次派发被吞掉",
                AssassinRules.isDuplicateExecution(1000L, 1000L), "没吞");
        check("相隔 1 tick 的重复派发被吞掉",
                AssassinRules.isDuplicateExecution(1001L, 1000L), "没吞");
        check("相隔 8 tick 的处决不算重复（可以连杀）",
                !AssassinRules.isDuplicateExecution(1008L, 1000L), "误吞");
        check("第一次处决不算重复（没有上次记录）",
                !AssassinRules.isDuplicateExecution(1000L, -1L), "误吞");

        // ---- 处决交给「史诗战斗：重生」，本模组只做兜底 ----
        // 注意：这里刻意不再断言任何「EF 本体动画」相关的东西——
        // EF 本体没有处决系统，那个方向已经整体废弃（见 EpicFightBridge 的类注释）。
        check("重生处决的兜底补刀窗口 = 20 tick",
                AssassinRules.EXECUTION_FALLBACK_TICKS == 20,
                String.valueOf(AssassinRules.EXECUTION_FALLBACK_TICKS));
        check("兜底窗口够长（>= 10 tick，让重生的动画命中帧结算完）",
                AssassinRules.EXECUTION_FALLBACK_TICKS >= 10,
                String.valueOf(AssassinRules.EXECUTION_FALLBACK_TICKS));

        checkBossExecutionAnimation();

        // ---- 隐身时的盔甲视觉常量（当前方案是整层隐藏，常量留作以后做半透明） ----
        check("盔甲半透明的备用常量仍在合法区间（0~1）",
                com.example.isekai_life.client.AssassinRenderConstants.ARMOR_ALPHA > 0.0F
                        && com.example.isekai_life.client.AssassinRenderConstants.ARMOR_ALPHA <= 1.0F,
                String.valueOf(com.example.isekai_life.client.AssassinRenderConstants.ARMOR_ALPHA));
        check("盔甲染色为冷灰蓝（R<G<B 且都在 0.5~0.9）",
                com.example.isekai_life.client.AssassinRenderConstants.TINT_R <
                        com.example.isekai_life.client.AssassinRenderConstants.TINT_G
                        && com.example.isekai_life.client.AssassinRenderConstants.TINT_G <
                        com.example.isekai_life.client.AssassinRenderConstants.TINT_B
                        && com.example.isekai_life.client.AssassinRenderConstants.TINT_R > 0.5D,
                "染色不对");
        check("隐身恢复时长为 20 tick",
                com.example.isekai_life.client.AssassinRenderConstants.RESTORE_TICKS == 20,
                String.valueOf(com.example.isekai_life.client.AssassinRenderConstants.RESTORE_TICKS));
    }

    /**
     * 组合键归属：侧键4 + 左键 归瞬影杀还是归 Epic Fight 的冲刺攻击。
     *
     * <p>0.5.12 及以前这个组合键被无条件拦截：非隐身时也取消攻击并请求瞬影杀，
     * 于是「双持匕首 + 侧键 + 左键」的冲刺攻击被吃掉，屏幕上还弹一行
     * 「瞬影杀需要在影子状态中施放」。这四条断言把新口径钉死：</p>
     * <ul>
     *   <li>刺客 + 学过 + 隐身 → 拦截（走瞬影杀）；</li>
     *   <li>非隐身 → 放行（冲刺攻击）；</li>
     *   <li>隐身但没学节点 → 放行；</li>
     *   <li>隐身但不是刺客 → 放行。</li>
     * </ul>
     */
    private static void checkBlinkCombo() {
        check("组合键：刺客 + 学过 + 隐身 → 归瞬影杀（拦截攻击）",
                AssassinRules.blinkComboAction(true, true, true) == AssassinRules.BlinkComboAction.INTERCEPT,
                String.valueOf(AssassinRules.blinkComboAction(true, true, true)));
        check("组合键：非隐身 → 放行给 EF 冲刺攻击",
                AssassinRules.blinkComboAction(true, true, false) == AssassinRules.BlinkComboAction.PASS_THROUGH,
                String.valueOf(AssassinRules.blinkComboAction(true, true, false)));
        check("组合键：隐身但没学瞬影杀 → 放行（不要吞掉攻击）",
                AssassinRules.blinkComboAction(true, false, true) == AssassinRules.BlinkComboAction.PASS_THROUGH,
                String.valueOf(AssassinRules.blinkComboAction(true, false, true)));
        check("组合键：隐身但不是刺客 → 放行",
                AssassinRules.blinkComboAction(false, true, true) == AssassinRules.BlinkComboAction.PASS_THROUGH,
                String.valueOf(AssassinRules.blinkComboAction(false, true, true)));

        // 接线钉：纯函数判对了，但客户端不用它（或者只在一处用、另一处仍然无条件拦截）就等于没改。
        // 读编译产物常量池，确认 ClientForgeEvents 真的引用了这个判定。
        // ⚠ 只读字节，不加载客户端类（Dist.CLIENT 的类在专用服务端上加载会炸）。
        byte[] clientEvents = readBytes("/com/example/isekai_life/client/ClientForgeEvents.class");
        check("客户端按键层可读（用于查组合键接线）", clientEvents != null, "读不到 class");
        String clientPool = clientEvents == null ? "" : new String(clientEvents, StandardCharsets.ISO_8859_1);
        check("客户端按键层真的调用了组合键归属判定（字节码常量池命中 blinkComboAction）",
                clientPool.contains("blinkComboAction"), "没接上 → 非隐身仍会吞掉冲刺攻击");
    }

    /**
     * 回归钉：boss 处决必须也播动画。
     *
     * <p>0.5.11 及以前 boss 分支只有一行 {@code target.hurt(...)} 就 return，一行动画代码都没有，
     * 真机反馈「对 boss 处决什么动作都看不到」。这条断言做两件事：</p>
     * <ol>
     *   <li>确认 {@link EpicFightBridge} 真的暴露了「只播玩家侧」的入口（签名没被改坏）；</li>
     *   <li>读 {@code AssassinHandler.class} 的字节码常量池，确认它<b>确实引用了</b>这个入口
     *       ——只查源码文本会漏掉「写了方法但没人调」的情况，字节码里的 Methodref 名字
     *       才是「运行时真的连上了」的证据。</li>
     * </ol>
     */
    private static void checkBossExecutionAnimation() {
        boolean hasApi = false;
        for (java.lang.reflect.Method method : EpicFightBridge.class.getDeclaredMethods()) {
            if (method.getName().equals("playPlayerExecutionAnimation")
                    && java.lang.reflect.Modifier.isStatic(method.getModifiers())
                    && method.getParameterCount() == 1) {
                hasApi = true;
                break;
            }
        }
        check("EpicFightBridge 暴露「只播玩家侧」的处决动画入口（boss 用）", hasApi, "签名不对或方法被删");

        byte[] handlerClass = readBytes("/com/example/isekai_life/skill/AssassinHandler.class");
        check("AssassinHandler 编译产物可读（用于查调用点）", handlerClass != null, "读不到 class");
        // ISO-8859-1 是字节一对一的解码，常量池里的 ASCII 方法名能原样匹配。
        String pool = handlerClass == null ? "" : new String(handlerClass, StandardCharsets.ISO_8859_1);
        check("boss 处决分支真的引用了这个入口（字节码常量池命中）",
                pool.contains("playPlayerExecutionAnimation"), "没被调用 → boss 处决不会有动画");
    }

    private static void checkAssets() {
        SkillNode node = SkillNode.ASSASSINATION_EXPERT;
        byte[] png = readBytes(ASSET_ROOT + node.iconPath());
        check("暗杀专家图标存在", png != null, "找不到 " + node.iconPath());
        int[] size = png == null ? null : pngSize(png);
        check("暗杀专家图标 32x32",
                size != null && size[0] == ICON_SIZE && size[1] == ICON_SIZE,
                size == null ? "不是 PNG" : size[0] + "x" + size[1]);

        // 第二天赋的图标：同一条校验链（存在 + 32x32），漏画会在这里红
        SkillNode instinct = SkillNode.SHADOW_INSTINCT;
        byte[] instinctPng = readBytes(ASSET_ROOT + instinct.iconPath());
        check("暗影天性图标存在", instinctPng != null, "找不到 " + instinct.iconPath());
        int[] instinctSize = instinctPng == null ? null : pngSize(instinctPng);
        check("暗影天性图标 32x32",
                instinctSize != null && instinctSize[0] == ICON_SIZE && instinctSize[1] == ICON_SIZE,
                instinctSize == null ? "不是 PNG" : instinctSize[0] + "x" + instinctSize[1]);

        // 第三个天赋的图标：同一条校验链（存在 + 32x32）
        SkillNode blinkNode = SkillNode.BLINK_STRIKE;
        byte[] blinkPng = readBytes(ASSET_ROOT + blinkNode.iconPath());
        check("瞬影杀图标存在", blinkPng != null, "找不到 " + blinkNode.iconPath());
        int[] blinkSize = blinkPng == null ? null : pngSize(blinkPng);
        check("瞬影杀图标 32x32",
                blinkSize != null && blinkSize[0] == ICON_SIZE && blinkSize[1] == ICON_SIZE,
                blinkSize == null ? "不是 PNG" : blinkSize[0] + "x" + blinkSize[1]);

        // 第四个天赋的图标：同一条校验链
        SkillNode cloakNode = SkillNode.SHADOW_CLOAK;
        byte[] cloakPng = readBytes(ASSET_ROOT + cloakNode.iconPath());
        check("暗影斗篷图标存在", cloakPng != null, "找不到 " + cloakNode.iconPath());
        int[] cloakSize = cloakPng == null ? null : pngSize(cloakPng);
        check("暗影斗篷图标 32x32",
                cloakSize != null && cloakSize[0] == ICON_SIZE && cloakSize[1] == ICON_SIZE,
                cloakSize == null ? "不是 PNG" : cloakSize[0] + "x" + cloakSize[1]);

        // 第五个天赋的图标：同一条校验链
        SkillNode omenNode = SkillNode.DEATH_OMEN;
        byte[] omenPng = readBytes(ASSET_ROOT + omenNode.iconPath());
        check("死兆图标存在", omenPng != null, "找不到 " + omenNode.iconPath());
        int[] omenSize = omenPng == null ? null : pngSize(omenPng);
        check("死兆图标 32x32",
                omenSize != null && omenSize[0] == ICON_SIZE && omenSize[1] == ICON_SIZE,
                omenSize == null ? "不是 PNG" : omenSize[0] + "x" + omenSize[1]);

        // 第六个天赋的图标：同一条校验链 + 「不能和死兆是同一张图」
        SkillNode calamityNode = SkillNode.CALAMITY_SWARM;
        byte[] calamityPng = readBytes(ASSET_ROOT + calamityNode.iconPath());
        check("灾兆群袭图标存在", calamityPng != null, "找不到 " + calamityNode.iconPath());
        int[] calamitySize = calamityPng == null ? null : pngSize(calamityPng);
        check("灾兆群袭图标 32x32",
                calamitySize != null && calamitySize[0] == ICON_SIZE && calamitySize[1] == ICON_SIZE,
                calamitySize == null ? "不是 PNG" : calamitySize[0] + "x" + calamitySize[1]);
        check("灾兆群袭图标与死兆不是同一张图",
                calamityPng != null && omenPng != null && !Arrays.equals(calamityPng, omenPng),
                "两张图字节相同");

        // 第七个天赋的图标：存在 + 32x32 + 与同列的两张图都不是同一张
        SkillNode extremeNode = SkillNode.EXTREME_SLASH;
        byte[] extremePng = readBytes(ASSET_ROOT + extremeNode.iconPath());
        check("极限切割图标存在", extremePng != null, "找不到 " + extremeNode.iconPath());
        int[] extremeSize = extremePng == null ? null : pngSize(extremePng);
        check("极限切割图标 32x32",
                extremeSize != null && extremeSize[0] == ICON_SIZE && extremeSize[1] == ICON_SIZE,
                extremeSize == null ? "不是 PNG" : extremeSize[0] + "x" + extremeSize[1]);
        check("极限切割图标与死兆 / 灾兆群袭都不是同一张图",
                extremePng != null && omenPng != null && calamityPng != null
                        && !Arrays.equals(extremePng, omenPng)
                        && !Arrays.equals(extremePng, calamityPng),
                "复用了他人的图");

        String zh = readText(ASSET_ROOT + "lang/zh_cn.json");
        String en = readText(ASSET_ROOT + "lang/en_us.json");
        String[] keys = {
                "isekai.skill.assassination_expert",
                "isekai.skill.assassination_expert.desc",
                "isekai.skill.shadow_instinct",
                "isekai.skill.shadow_instinct.desc",
                "isekai.oath.assassin.desc",
                "isekai.command.assassin.header",
                "isekai.command.assassin.expert",
                "isekai.command.assassin.armor",
                "isekai.command.assassin.speed",
                "isekai.command.assassin.state",
                "isekai.command.assassin.ef",
                "isekai.command.assassin.instinct",
                "isekai.command.assassin.pb",
                "isekai.message.assassin_executed",
                "isekai.message.assassin_execute_degraded",
                "isekai.message.assassin_boss_hit",
                "isekai.message.assassin_cannot_hide",
                "isekai.message.assassin_revealed",
                "isekai.message.assassin_shadow_on",
                "isekai.message.assassin_shadow_off",
                "isekai.message.assassin_shadow_denied",
                "isekai.message.shadow_instinct_ready",
                "isekai.message.shadow_instinct_used",
                "isekai.message.assassin_shadow_broken",
                "isekai.message.assassin_shadow_denied_combat",
                "isekai.message.shadow_instinct_not_learned",
                "isekai.message.oath_tree_cleared",
                "isekai.message.oath_tree_pruned",
                "isekai.skill.blink_strike",
                "isekai.skill.blink_strike.desc",
                "isekai.skill.shadow_cloak",
                "isekai.skill.shadow_cloak.desc",
                "isekai.message.cloak_not_learned",
                "isekai.message.cloak_cooldown",
                "isekai.message.cloak_activated",
                "isekai.command.assassin.cloak",
                "isekai.skill.death_omen",
                "isekai.skill.death_omen.desc",
                "isekai.message.death_omen_not_learned",
                "isekai.message.death_omen_no_target",
                "isekai.message.death_omen_marked",
                "isekai.message.death_omen_cleared",
                "isekai.message.death_omen_stack",
                "isekai.message.death_omen_marking",
                "isekai.message.death_omen_cooldown",
                "effect.isekai_life.omen",
                "effect.isekai_life.omen_vulnerability",
                "isekai.command.assassin.omen",
                "key.isekai_life.death_omen",
                "isekai.message.blink_not_learned",
                "isekai.message.blink_no_stealth",
                "isekai.message.blink_no_target",
                "isekai.message.blink_cooldown",
                "isekai.message.blink_kill",
                "isekai.message.blink_hit",
                "isekai.command.assassin.blink",
                "key.isekai_life.shadow_cloak",
                "isekai.message.shadow_instinct_end",
                "isekai.command.assassin.shadow",
                "key.categories.isekai_life",
                "key.isekai_life.shadow_toggle",
                "isekai.skill.calamity_swarm",
                "isekai.skill.calamity_swarm.desc",
                "isekai.message.calamity_swarm",
                "isekai.message.calamity_hint_position",
                "isekai.skill.extreme_slash",
                "isekai.skill.extreme_slash.desc",
                "isekai.message.extreme_slash_started",
                "isekai.message.extreme_slash_parry",
                "isekai.message.extreme_slash_perfect",
                "isekai.message.extreme_slash_hit",
                "isekai.message.extreme_slash_calamity",
                "isekai.message.extreme_slash_shadow",
                "isekai.message.extreme_slash_cooldown",
                "isekai.message.skill_missing_any",
                "isekai.message.extreme_slash_no_aim",
                "isekai.message.extreme_slash_no_target",
                "isekai.command.assassin.extreme"
        };
        for (String key : keys) {
            check("中文翻译覆盖 " + key, zh != null && zh.contains("\"" + key + "\":"), "zh 缺");
            check("英文语言文件也写中文 " + key, en != null && en.contains("\"" + key + "\":"), "en 缺");
        }

        // 简介里必须出现 20% / 50% / 3 倍与隐身限制（用户明确要求文案覆盖这几个数）
        if (zh != null) {
            String desc = extract(zh, "isekai.skill.assassination_expert.desc");
            check("简介含 20%", desc != null && desc.contains("20%"), String.valueOf(desc));
            check("简介含 50%", desc != null && desc.contains("50%"), String.valueOf(desc));
            check("简介含 3 倍", desc != null && desc.contains("3 倍"), String.valueOf(desc));
            check("简介含隐身/被发现限制",
                    desc != null && desc.contains("隐身")
                            && (desc.contains("不被锁定") || desc.contains("不被生物锁定")), String.valueOf(desc));

            // 瞬影杀的简介必须与代码一致：8 秒冷却、16 格选取、不含括号解释
            String blinkDesc = extract(zh, "isekai.skill.blink_strike.desc");
            check("瞬影杀简介含 8 秒冷却",
                    blinkDesc != null && blinkDesc.contains("8 秒"), String.valueOf(blinkDesc));
            check("瞬影杀简介含 16 格选取距离",
                    blinkDesc != null && blinkDesc.contains("16 格"), String.valueOf(blinkDesc));
            check("瞬影杀简介不含括号解释",
                    blinkDesc != null && !blinkDesc.contains("（"), String.valueOf(blinkDesc));

            // 暗影斗篷的简介必须与代码一致：120 秒冷却、按 V、不含括号解释
            String cloakDesc = extract(zh, "isekai.skill.shadow_cloak.desc");
            check("暗影斗篷简介含 120 秒冷却",
                    cloakDesc != null && cloakDesc.contains("120 秒"), String.valueOf(cloakDesc));
            check("暗影斗篷简介写明按 V",
                    cloakDesc != null && cloakDesc.contains("按 V"), String.valueOf(cloakDesc));
            check("暗影斗篷简介不含括号解释",
                    cloakDesc != null && !cloakDesc.contains("（"), String.valueOf(cloakDesc));

            // 死兆的简介必须与代码一致：30 秒标记、每层 50%、减斗篷 5 秒、不含括号解释
            String omenDesc = extract(zh, "isekai.skill.death_omen.desc");
            check("死兆简介含 30 秒标记",
                    omenDesc != null && omenDesc.contains("30 秒"), String.valueOf(omenDesc));
            check("死兆简介含每层 50%",
                    omenDesc != null && omenDesc.contains("50%"), String.valueOf(omenDesc));
            check("死兆简介含减斗篷 5 秒",
                    omenDesc != null && omenDesc.contains("5 秒"), String.valueOf(omenDesc));
            check("死兆简介含 60 秒冷却",
                    omenDesc != null && omenDesc.contains("60 秒"), String.valueOf(omenDesc));
            check("死兆简介不含括号解释",
                    omenDesc != null && !omenDesc.contains("（"), String.valueOf(omenDesc));

            // 灾兆群袭的简介必须与代码一致（0.5.17：本流派所有处决都换飞刀、含 boss）
            String calamityDesc = extract(zh, "isekai.skill.calamity_swarm.desc");
            check("灾兆群袭简介写明「所有处决都不再处决」",
                    calamityDesc != null && calamityDesc.contains("所有处决")
                            && calamityDesc.contains("不再处决"),
                    String.valueOf(calamityDesc));
            check("灾兆群袭简介含 5 格",
                    calamityDesc != null && calamityDesc.contains("5 格"), String.valueOf(calamityDesc));
            check("灾兆群袭简介含 2 倍",
                    calamityDesc != null && calamityDesc.contains("2 倍"), String.valueOf(calamityDesc));
            check("灾兆群袭简介写明对 boss 同样生效",
                    calamityDesc != null && calamityDesc.contains("boss"), String.valueOf(calamityDesc));
            check("灾兆群袭简介写明与死兆互斥",
                    calamityDesc != null && calamityDesc.contains("互斥"), String.valueOf(calamityDesc));
            check("灾兆群袭简介不再宣称「对 boss 保持 3 倍」（0.5.17 起 boss 也走飞刀）",
                    calamityDesc != null && !calamityDesc.contains("3 倍"), String.valueOf(calamityDesc));

            // 极限切割的简介必须与代码一致：0.4 / 0.7 秒双窗口、半额、隐身、与两条分支都能学
            String extremeDesc = extract(zh, "isekai.skill.extreme_slash.desc");
            check("极限切割简介含 0.4 秒完美窗口",
                    extremeDesc != null && extremeDesc.contains("0.4 秒"), String.valueOf(extremeDesc));
            check("极限切割简介含 0.7 秒招架窗口",
                    extremeDesc != null && extremeDesc.contains("0.7 秒"), String.valueOf(extremeDesc));
            check("极限切割简介写明半额伤害",
                    extremeDesc != null && extremeDesc.contains("半额"), String.valueOf(extremeDesc));
            check("极限切割简介写明完美招架进入隐身",
                    extremeDesc != null && extremeDesc.contains("完美招架") && extremeDesc.contains("隐身"),
                    String.valueOf(extremeDesc));
            check("极限切割简介写明冷却 10 秒",
                    extremeDesc != null && extremeDesc.contains("10 秒"), String.valueOf(extremeDesc));
            check("极限切割简介写明与死兆 / 灾兆群袭都能同时学习",
                    extremeDesc != null && extremeDesc.contains("死兆")
                            && extremeDesc.contains("灾兆群袭") && extremeDesc.contains("同时学习"),
                    String.valueOf(extremeDesc));
            check("极限切割简介不含括号解释",
                    extremeDesc != null && !extremeDesc.contains("（"), String.valueOf(extremeDesc));
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------
    private static Set<String> learned(String... ids) {
        return new LinkedHashSet<>(Arrays.asList(ids));
    }

    /**
     * 读工程内的源码文件（相对路径按「工程根目录」解析）。
     *
     * <p>只给「按方法名切方法体」这类断言用：字节码常量池能证明「类里引用了某方法」，
     * 但分不清是哪个方法引用的；读源码才能钉住「这条入口也接了」。
     * ⚠ 前提是 selfCheck 在工程根目录运行（{@code gradlew selfCheck} 的默认工作目录）。
     * 文件不存在时返回 {@code null}，由调用方判失败并给出提示。</p>
     */
    private static String readSource(String relativePath) {
        try {
            java.nio.file.Path path = java.nio.file.Path.of(relativePath);
            if (!java.nio.file.Files.isRegularFile(path)) {
                return null;
            }
            return java.nio.file.Files.readString(path, StandardCharsets.UTF_8);
        } catch (java.io.IOException error) {
            return null;
        }
    }

    /** 从 NetworkHandler 源码里取 PROTOCOL 的整数值；取不到返回 -1。
     *
     * <p>断言写成「不低于」而不是精确等于：每加一个新包协议都会 +1，
     * 精确等于会让「加包」这件事每次都撞红一条与刺客无关的断言（0.5.29 就撞了一次）。</p>
     */
    private static int protocolVersion(String source) {
        if (source == null) {
            return -1;
        }
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("PROTOCOL\\s*=\\s*\"(\\d+)\"").matcher(source);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : -1;
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected) < 1.0E-9D;
    }

    private static String extract(String json, String key) {
        String marker = "\"" + key + "\":";
        int start = json.indexOf(marker);
        if (start < 0) {
            return null;
        }
        int valueStart = json.indexOf('"', start + marker.length());
        int valueEnd = json.indexOf('"', valueStart + 1);
        return valueStart < 0 || valueEnd < 0 ? null : json.substring(valueStart + 1, valueEnd);
    }

    private static void check(String name, boolean ok, String detail) {
        total++;
        if (!ok) {
            failures++;
            System.out.println("  [FAIL] " + name + "  [" + detail + "]");
        } else {
            System.out.println("  [PASS] " + name);
        }
    }

    private static byte[] readBytes(String resourcePath) {
        try (InputStream in = AssassinChecks.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } catch (IOException e) {
            return null;
        }
    }

    private static String readText(String resourcePath) {
        byte[] bytes = readBytes(resourcePath);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    private static int[] pngSize(byte[] data) {
        if (data == null || data.length < 24) {
            return null;
        }
        if ((data[0] & 0xFF) != 0x89 || data[1] != 'P' || data[2] != 'N' || data[3] != 'G') {
            return null;
        }
        return new int[]{readInt(data, 16), readInt(data, 20)};
    }

    private static int readInt(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 24)
                | ((data[offset + 1] & 0xFF) << 16)
                | ((data[offset + 2] & 0xFF) << 8)
                | (data[offset + 3] & 0xFF);
    }
}
