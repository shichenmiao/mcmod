package com.example.isekai_life.skill;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/**
 * 终极技能 → 「打哪个 Boss / 读哪本秘典」的映射表。
 *
 * <h2>这份表解决什么</h2>
 * 16 个终极节点（每条流派/职业的终端）是玩家一整轮的终点。整合包里它们的解锁条件
 * 不再只是「技能点够 + 前置点满」，而是「先在这一轮的 Boss 流程里拿到对应印记」。
 * 表里把两件事绑在一起：
 *
 * <ul>
 *   <li>{@code bossTag} —— 击杀对应 Boss 后由 {@code BossProgressionHandler} 写进
 *       {@code isekai:boss_marks} 的字符串标记；一个 Boss 往往授权 2 个终端
 *       （同一条流派的 A/B 两条分支各一个，玩家只会走其中一条）；</li>
 *   <li>{@code codexId} —— 对应的「职业秘典」物品 id（{@code isekai:codex_id} NBT）。
 *       秘典是 Boss 掉落/任务奖励的替代入口：没打 Boss 也能靠捡到秘典直接解锁，
 *       这是给「不想打 Boss 但想玩终局」的玩家留的门。</li>
 * </ul>
 *
 * <h2>门禁是软的</h2>
 * {@link #isUnlocked} 的第一句就是「门禁没生效 → 全部放行」。也就是说这张表只在整合包
 * （配置打开或检测到 Boss 模组）场景下才有约束力，单装本模组时它等于一张纯数据表。
 *
 * <h2>为什么不用 switch 分散在 handler 里</h2>
 * 自检要能<b>脱离 Minecraft</b> 通读全部 16 条映射（本工程中文路径下 Gradle test worker
 * 起不来，只能裸 JVM 断言）。表集中在这里，{@code BossProgressionChecks} 才能一条不落地核对；
 * 散在 handler 里就只能靠谁记得去数。
 */
public final class SkillUnlockRequirement {

    /**
     * 通用秘典印记：任何一本「万能秘典」都写这一个标记，可解锁<b>任意</b>终极技能。
     *
     * <p>做成字符串而不是枚举，是因为它要存进 NBT 的 {@code ListTag<StringTag>}，
     * 且 {@code codex_universal} 同时就是 {@code ItemMasteryCodex} 的默认 NBT 值
     * （未设置 {@code isekai:codex_id} 时读出来的就是它）。</p>
     */
    public static final String UNIVERSAL_CODEX = "codex_universal";

    /**
     * 单条解锁条件。
     *
     * @param node       对应的技能树节点
     * @param bossTag    击杀 Boss 后写入的印记名
     * @param codexId    对应职业秘典的 id（同时也是 {@code codex_id} NBT 的取值）
     * @param displayKey 提示文本的翻译键后缀，形如 {@code isekai.boss.hint.<displayKey>}
     */
    public record Requirement(SkillNode node, String bossTag, String codexId, String displayKey) {
    }

    private static final Map<SkillNode, Requirement> TABLE;

    static {
        Map<SkillNode, Requirement> map = new EnumMap<>(SkillNode.class);

        // -------------------- 狂战士（2 个终端，同属猩红领主）--------------------
        map.put(SkillNode.BLOOD_BURST,
                new Requirement(SkillNode.BLOOD_BURST, "boss_crimson_lord", "berserker_blood_burst", "blood_burst"));
        map.put(SkillNode.GLUTTONOUS_BLOOD,
                new Requirement(SkillNode.GLUTTONOUS_BLOOD, "boss_crimson_lord",
                        "berserker_gluttonous_blood", "gluttonous_blood"));

        // -------------------- 刺客（2 个终端，同属暗影潜猎者）--------------------
        map.put(SkillNode.SHADOW_DANCE,
                new Requirement(SkillNode.SHADOW_DANCE, "boss_shadow_stalker", "assassin_shadow_dance", "shadow_dance"));
        map.put(SkillNode.EXTREME_SLASH,
                new Requirement(SkillNode.EXTREME_SLASH, "boss_shadow_stalker",
                        "assassin_extreme_slash", "extreme_slash"));

        // -------------------- 剑士 · 盾卫流（2 个终端，同属铁巨像）--------------------
        map.put(SkillNode.BULWARK_VOW,
                new Requirement(SkillNode.BULWARK_VOW, "boss_iron_colossus", "swordsman_bulwark_vow", "bulwark_vow"));
        map.put(SkillNode.IMMOVABLE_FORTRESS,
                new Requirement(SkillNode.IMMOVABLE_FORTRESS, "boss_iron_colossus",
                        "swordsman_immovable_fortress", "immovable_fortress"));

        // -------------------- 剑士 · 剑势流（2 个终端，同属刀锋主权者）--------------------
        map.put(SkillNode.STANCE_BREAKER_THRUST,
                new Requirement(SkillNode.STANCE_BREAKER_THRUST, "boss_blade_sovereign",
                        "swordsman_stance_breaker", "stance_breaker_thrust"));
        map.put(SkillNode.BLADE_AFTERSHOCK,
                new Requirement(SkillNode.BLADE_AFTERSHOCK, "boss_blade_sovereign",
                        "swordsman_blade_aftershock", "blade_aftershock"));

        // -------------------- 游侠（2 个终端，同属巅峰猎手）--------------------
        map.put(SkillNode.DEADEYE_SHOT,
                new Requirement(SkillNode.DEADEYE_SHOT, "boss_apex_hunter", "ranger_deadeye_shot", "deadeye_shot"));
        map.put(SkillNode.GALE_VOLLEY,
                new Requirement(SkillNode.GALE_VOLLEY, "boss_apex_hunter", "ranger_gale_volley", "gale_volley"));

        // -------------------- 牧师（2 个终端，同属堕落炽天使）--------------------
        map.put(SkillNode.DIVINE_INTERVENTION,
                new Requirement(SkillNode.DIVINE_INTERVENTION, "boss_fallen_seraph",
                        "priest_divine_intervention", "divine_intervention"));
        map.put(SkillNode.DOMAIN_OF_DESPAIR,
                new Requirement(SkillNode.DOMAIN_OF_DESPAIR, "boss_fallen_seraph",
                        "priest_domain_of_despair", "domain_of_despair"));

        // -------------------- 魔法师（4 个终端：魔符流 2 + 魔剑士流 2，同属星界执政官）--------------------
        map.put(SkillNode.ARCANE_MATRIX,
                new Requirement(SkillNode.ARCANE_MATRIX, "boss_astral_archon", "magician_arcane_matrix", "arcane_matrix"));
        map.put(SkillNode.SINGULARITY_COLLAPSE,
                new Requirement(SkillNode.SINGULARITY_COLLAPSE, "boss_astral_archon",
                        "magician_singularity_collapse", "singularity_collapse"));
        map.put(SkillNode.ARCANE_SWORD_STORM,
                new Requirement(SkillNode.ARCANE_SWORD_STORM, "boss_astral_archon",
                        "magician_arcane_sword_storm", "arcane_sword_storm"));
        map.put(SkillNode.SPELLBLADE_JUDGMENT,
                new Requirement(SkillNode.SPELLBLADE_JUDGMENT, "boss_astral_archon",
                        "magician_spellblade_judgment", "spellblade_judgment"));

        TABLE = Collections.unmodifiableMap(map);
    }

    private SkillUnlockRequirement() {
    }

    /** 取某个节点的解锁条件；非终极节点返回 {@code null}。 */
    public static Requirement of(SkillNode node) {
        if (node == null) {
            return null;
        }
        return TABLE.get(node);
    }

    /** 全部 16 条映射（不可变，顺序按 {@link EnumMap} 的枚举序）。 */
    public static Collection<Requirement> all() {
        return TABLE.values();
    }

    /**
     * 这个节点当前能不能学。
     *
     * <p>判定顺序不可调换：</p>
     * <ol>
     *   <li>门禁没生效 → 放行（单装场景，见 {@link BossProgressionGate}）；</li>
     *   <li>不是终极节点 → 放行（本类只管那 16 个）；</li>
     *   <li>印记里命中 Boss 印记、对应职业秘典、或通用秘典任一 → 放行；</li>
     *   <li>否则拦下。</li>
     * </ol>
     *
     * @param unlockedMarks 玩家已持有的印记集合；{@code null} 视为「一个都没有」
     *                      （调用方不必先判空，少一个空指针来源）
     */
    public static boolean isUnlocked(SkillNode node, Set<String> unlockedMarks) {
        if (!BossProgressionGate.isGateActive()) {
            return true;
        }
        Requirement req = of(node);
        if (req == null) {
            return true;
        }
        if (unlockedMarks != null
                && (unlockedMarks.contains(req.bossTag())
                || unlockedMarks.contains(req.codexId())
                || unlockedMarks.contains(UNIVERSAL_CODEX))) {
            return true;
        }
        return false;
    }
}
