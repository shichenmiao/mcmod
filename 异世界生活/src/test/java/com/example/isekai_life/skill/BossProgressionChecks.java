package com.example.isekai_life.skill;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * P3-2 自检：终极技能的 Boss 门禁映射与放行规则。
 *
 * <h2>为什么这些断言必须存在</h2>
 * 门禁是<b>软</b>的，软门禁坏掉的方式特别隐蔽：
 * <ul>
 *   <li><b>漏一条映射</b> → 那个终极技能永远学不了，但没有任何报错，玩家只会以为「点不出来是 bug」；</li>
 *   <li><b>默认值写反</b>（{@code modChecker} 默认 true）→ 单装本模组的存档里 16 个终极技能全锁死，
 *       这是本功能最严重的回归面，所以第一条断言就是「门禁关闭时全部放行」；</li>
 *   <li><b>放行条件写宽</b>（比如任意印记都放行）→ 门禁形同虚设，打一个 Boss 就全解锁；</li>
 *   <li><b>放行条件写窄</b>（漏 {@code codex_universal}）→ 万能秘典变成废纸。</li>
 * </ul>
 *
 * <p>全部判定都是纯函数，不需要进游戏，所以挂在裸 JVM 的 {@code selfCheck} 上跑
 * （本工程中文路径下 Gradle test worker 起不来，与 {@link P0FoundationChecks} 同一个跑法）。</p>
 *
 * <p>⚠ 本类<b>不</b> import 任何 Minecraft 类：{@link BossProgressionGate} /
 * {@link SkillUnlockRequirement} 本身就是零 MC 依赖的，这里一旦引入 {@code ItemStack} 之类，
 * 整条自检链就断了。</p>
 */
public final class BossProgressionChecks {

    /**
     * 16 个终极节点（与 {@code SkillUnlockRequirement} 的映射表逐条对应）。
     *
     * <p>刻意在这里<b>再写一遍</b>而不是从 {@code all()} 反推：如果只从表里反推，
     * 表漏了一条自检也照样通过——那就完全测不出最该测的东西。</p>
     */
    private static final SkillNode[] ULTIMATES = {
            SkillNode.BLOOD_BURST,
            SkillNode.GLUTTONOUS_BLOOD,
            SkillNode.SHADOW_DANCE,
            SkillNode.EXTREME_SLASH,
            SkillNode.BULWARK_VOW,
            SkillNode.IMMOVABLE_FORTRESS,
            SkillNode.STANCE_BREAKER_THRUST,
            SkillNode.BLADE_AFTERSHOCK,
            SkillNode.DEADEYE_SHOT,
            SkillNode.GALE_VOLLEY,
            SkillNode.DIVINE_INTERVENTION,
            SkillNode.DOMAIN_OF_DESPAIR,
            SkillNode.ARCANE_MATRIX,
            SkillNode.SINGULARITY_COLLAPSE,
            SkillNode.ARCANE_SWORD_STORM,
            SkillNode.SPELLBLADE_JUDGMENT
    };

    /** 7 个 Boss 标记，映射表里只允许出现这些（防止手滑写成别的 tag）。 */
    private static final Set<String> BOSS_TAGS = Set.of(
            "boss_crimson_lord",
            "boss_shadow_stalker",
            "boss_iron_colossus",
            "boss_blade_sovereign",
            "boss_apex_hunter",
            "boss_fallen_seraph",
            "boss_astral_archon");

    private static int failures;
    private static int total;

    private BossProgressionChecks() {
    }

    public static int run() {
        failures = 0;
        total = 0;

        // 每条断言组开始前先还原默认值，避免上一组注入的钩子影响下一组。
        BossProgressionGate.reset();

        checkMappingComplete();
        checkGateOffAllowsEverything();
        checkGateOnBlocks();
        checkGateOnAllowsBossTag();
        checkGateOnAllowsCodexId();
        checkGateOnAllowsUniversalCodex();
        checkGateOnDoesNotOverAllow();
        checkGateConfigLogic();

        // 收尾必须 reset：同一 JVM 里后续还会跑别的 Checks，留着「门禁开」会让它们全挂。
        BossProgressionGate.reset();
        check("收尾 reset 后门禁关闭", !BossProgressionGate.isGateActive(), "reset 后仍然生效");

        System.out.println(String.format(Locale.ROOT,
                "BOSSPROGRESSIONCHECK %s: %d 条断言，%d 条失败",
                failures == 0 ? "OK" : "FAILED", total, failures));
        return failures;
    }

    // ------------------------------------------------------------------
    // 映射表
    // ------------------------------------------------------------------

    private static void checkMappingComplete() {
        check("映射表恰好 16 条", SkillUnlockRequirement.all().size() == 16,
                "实际 " + SkillUnlockRequirement.all().size() + " 条");

        Set<SkillNode> seen = new HashSet<>();
        Set<String> codexIds = new HashSet<>();
        for (SkillNode node : ULTIMATES) {
            SkillUnlockRequirement.Requirement req = SkillUnlockRequirement.of(node);
            check("终极节点有映射：" + node.name(), req != null, "of() 返回 null");
            if (req == null) {
                continue;
            }
            seen.add(node);
            check("record 内 node 与键一致：" + node.name(), req.node() == node,
                    "requirement.node()=" + req.node());
            check("bossTag 非空：" + node.name(),
                    req.bossTag() != null && !req.bossTag().isEmpty(), "实际 " + req.bossTag());
            check("bossTag 是已知 Boss：" + node.name(),
                    req.bossTag() != null && BOSS_TAGS.contains(req.bossTag()), "实际 " + req.bossTag());
            check("codexId 非空：" + node.name(),
                    req.codexId() != null && !req.codexId().isEmpty(), "实际 " + req.codexId());
            check("displayKey 非空：" + node.name(),
                    req.displayKey() != null && !req.displayKey().isEmpty(), "实际 " + req.displayKey());
            if (req.codexId() != null) {
                check("codexId 全局唯一：" + req.codexId(), codexIds.add(req.codexId()), "出现重复");
            }
        }
        check("16 个终极节点全部覆盖", seen.size() == ULTIMATES.length,
                "实际覆盖 " + seen.size() + " / " + ULTIMATES.length);

        check("非终极节点没有映射（UNBREAKABLE）", SkillUnlockRequirement.of(SkillNode.UNBREAKABLE) == null,
                "根节点被误加进映射表");
        check("非终极节点没有映射（null）", SkillUnlockRequirement.of(null) == null, "of(null) 非 null");
    }

    // ------------------------------------------------------------------
    // 门禁关闭
    // ------------------------------------------------------------------

    private static void checkGateOffAllowsEverything() {
        BossProgressionGate.reset();
        check("默认门禁关闭", !BossProgressionGate.isGateActive(), "默认就叫开了");
        for (SkillNode node : ULTIMATES) {
            check("门禁关闭时放行：" + node.name(),
                    SkillUnlockRequirement.isUnlocked(node, Set.of()), "被拦下了");
            check("门禁关闭时放行（空印记传 null 也不炸）：" + node.name(),
                    SkillUnlockRequirement.isUnlocked(node, null), "null 印记被拦下");
        }
    }

    // ------------------------------------------------------------------
    // 门禁开启
    // ------------------------------------------------------------------

    private static void activateGate() {
        BossProgressionGate.reset();
        BossProgressionGate.install(id -> true, () -> true, List::of);
    }

    private static void checkGateOnBlocks() {
        activateGate();
        check("配置开关打开后门禁生效", BossProgressionGate.isGateActive(), "isGateActive 仍为假");
        for (SkillNode node : ULTIMATES) {
            check("门禁开启 + 无印记时拦截：" + node.name(),
                    !SkillUnlockRequirement.isUnlocked(node, Set.of()), "被误放行");
        }
        check("门禁开启 + 印记传 null 时拦截",
                !SkillUnlockRequirement.isUnlocked(SkillNode.BLOOD_BURST, null), "null 印记被误放行");
        check("门禁开启时非终极节点仍然放行",
                SkillUnlockRequirement.isUnlocked(SkillNode.UNBREAKABLE, Set.of()), "根节点被误拦");
    }

    private static void checkGateOnAllowsBossTag() {
        activateGate();
        for (SkillNode node : ULTIMATES) {
            SkillUnlockRequirement.Requirement req = SkillUnlockRequirement.of(node);
            if (req == null) {
                continue;
            }
            check("Boss 印记放行：" + node.name(),
                    SkillUnlockRequirement.isUnlocked(node, Set.of(req.bossTag())),
                    "bossTag=" + req.bossTag());
        }
    }

    private static void checkGateOnAllowsCodexId() {
        activateGate();
        for (SkillNode node : ULTIMATES) {
            SkillUnlockRequirement.Requirement req = SkillUnlockRequirement.of(node);
            if (req == null) {
                continue;
            }
            check("职业秘典印记放行：" + node.name(),
                    SkillUnlockRequirement.isUnlocked(node, Set.of(req.codexId())),
                    "codexId=" + req.codexId());
        }
    }

    private static void checkGateOnAllowsUniversalCodex() {
        activateGate();
        check("通用秘典常量是 codex_universal",
                "codex_universal".equals(SkillUnlockRequirement.UNIVERSAL_CODEX),
                "实际 " + SkillUnlockRequirement.UNIVERSAL_CODEX);
        for (SkillNode node : ULTIMATES) {
            check("通用秘典放行：" + node.name(),
                    SkillUnlockRequirement.isUnlocked(node, Set.of(SkillUnlockRequirement.UNIVERSAL_CODEX)),
                    "万能秘典被拦下");
        }
    }

    private static void checkGateOnDoesNotOverAllow() {
        activateGate();
        // 猩红领主的印记不应放行暗影潜猎者的终端：放行条件必须与节点一一对应。
        check("别的 Boss 印记不误放行：SHADOW_DANCE",
                !SkillUnlockRequirement.isUnlocked(SkillNode.SHADOW_DANCE, Set.of("boss_crimson_lord")),
                "被别的 Boss 印记放行");
        check("别的职业秘典不误放行：BLOOD_BURST",
                !SkillUnlockRequirement.isUnlocked(SkillNode.BLOOD_BURST, Set.of("assassin_shadow_dance")),
                "被别的职业秘典放行");
        check("随机字符串不误放行：DEADEYE_SHOT",
                !SkillUnlockRequirement.isUnlocked(SkillNode.DEADEYE_SHOT, Set.of("codex_universa")),
                "近似拼写被放行");
    }

    // ------------------------------------------------------------------
    // BossProgressionGate 自身
    // ------------------------------------------------------------------

    private static void checkGateConfigLogic() {
        BossProgressionGate.reset();
        check("默认：配置关 + 无监视列表 → 关闭", !BossProgressionGate.isGateActive(), "默认为开");

        BossProgressionGate.install(null, () -> true, null);
        check("仅配置打开 → 生效", BossProgressionGate.isGateActive(), "配置打开却没生效");

        BossProgressionGate.reset();
        BossProgressionGate.install(id -> "bossmod".equals(id), null, () -> List.of("bossmod"));
        check("配置关 + 监视列表命中 → 生效", BossProgressionGate.isGateActive(), "模组探测没生效");

        BossProgressionGate.reset();
        BossProgressionGate.install(id -> false, null, () -> List.of("bossmod"));
        check("监视列表非空但模组不在装 → 关闭", !BossProgressionGate.isGateActive(), "不在装却生效");

        BossProgressionGate.reset();
        BossProgressionGate.install(id -> true, null, List::of);
        check("监视列表为空 → 关闭", !BossProgressionGate.isGateActive(), "空列表却生效");

        BossProgressionGate.reset();
        BossProgressionGate.install(id -> true, () -> false, List::of);
        check("配置显式关 + 空监视列表 → 关闭", !BossProgressionGate.isGateActive(), "配置关了仍生效");

        BossProgressionGate.reset();
        BossProgressionGate.install(id -> true, () -> false, () -> List.of("", "bossmod"));
        check("监视列表含空串时仍按有效项判定", BossProgressionGate.isGateActive(), "有效项没生效");

        BossProgressionGate.reset();
        BossProgressionGate.install(null, null, null);
        check("install 全传 null → 回落全默认关闭", !BossProgressionGate.isGateActive(), "null 没有回落");
    }

    // ------------------------------------------------------------------
    // 断言辅助（与 P0FoundationChecks 同一套输出口径）
    // ------------------------------------------------------------------

    private static void check(String name, boolean ok, String detail) {
        total++;
        if (!ok) {
            failures++;
            System.out.println("  [FAIL] " + name + " —— " + detail);
        }
    }
}
