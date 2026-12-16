package com.example.isekai_life;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * 全部可调数值集中在这里，改配置 + {@code /reload} 即可生效，不用重新编译。
 *
 * <p>会诊的共识是「数值一定会被实机推翻」，所以凡是靠手感定的数都必须是配置项，
 * 不能硬编码在逻辑里。</p>
 */
public final class Config {

    public static final ForgeConfigSpec SPEC;

    // ---- 血誓点（刻印职业用）----
    public static final ForgeConfigSpec.IntValue STARTING_SKILL_POINTS;
    // ---- 技能点（技能树用；与血誓点是两套独立的数，别混）----
    public static final ForgeConfigSpec.IntValue STARTING_TREE_POINTS;
    // ---- 技能点卷轴：每次使用给多少技能树点 ----
    public static final ForgeConfigSpec.IntValue SKILL_POINT_PER_SCROLL;
    // ---- 技能点经济：里程碑上限与卷轴上限 ----
    public static final ForgeConfigSpec.IntValue MAX_MILESTONE_POINTS;
    public static final ForgeConfigSpec.IntValue MAX_SCROLL_POINTS;

    // ---- Boss ----
    public static final ForgeConfigSpec.BooleanValue BOSS_DROPS_SKILL_SCROLL;
    public static final ForgeConfigSpec.DoubleValue BOSS_PERCENT_DAMAGE_MAX_ATTACK_MULT;
    public static final ForgeConfigSpec.BooleanValue ENABLE_BOSS_BLOCK_BREAKING;

    // ---- 兽栏 · Boss 灵魂（P3-1）----
    public static final ForgeConfigSpec.DoubleValue BOSS_SOUL_STAT_SCALE;
    public static final ForgeConfigSpec.DoubleValue BOSS_SOUL_MAX_HEALTH_CAP;
    public static final ForgeConfigSpec.DoubleValue BOSS_SOUL_MAX_ATTACK_CAP;

    // ---- Boss 进度门禁（P3-2）----
    public static final ForgeConfigSpec.BooleanValue ENABLE_BOSS_SKILL_GATE;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> BOSS_MOD_IDS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> BOSS_ENTITY_TO_TAG_MAP;

    // ---- 全局倍率（技能伤害 / 冷却）----
    public static final ForgeConfigSpec.DoubleValue GLOBAL_SKILL_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue GLOBAL_SKILL_COOLDOWN_MULTIPLIER;

    // ---- 狂战士 · 无惧痛苦 ----
    public static final ForgeConfigSpec.DoubleValue POOL_PER_ARMOR;
    public static final ForgeConfigSpec.DoubleValue POOL_HARD_CAP;
    public static final ForgeConfigSpec.DoubleValue RECOVERY_RATIO;
    public static final ForgeConfigSpec.DoubleValue PER_HIT_POOL_CAP_RATIO;
    public static final ForgeConfigSpec.DoubleValue PER_SECOND_CAP;
    public static final ForgeConfigSpec.BooleanValue PVP_RECOVERY;
    public static final ForgeConfigSpec.BooleanValue DEBUG_LOG;

    // ---- 技能编辑器（K 键）----
    public static final ForgeConfigSpec.BooleanValue HIDE_OVERLAPPING_SKILLS;

    // ---- 炼药锅 ----
    public static final ForgeConfigSpec.IntValue BREWING_CAPACITY_PER_POWER;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("异世界生活 · 职业技能数值").push("isekai");

        builder.comment(
                "技能点：新玩家进世界时拿到的点数。1.0 只有一条血誓（狂战士），",
                "所以默认 1 点刚好够点满；给 0 会让人以为模组没生效。").push("skill");
        STARTING_SKILL_POINTS = builder
                .comment("新玩家初始技能点（刻印血誓用），范围 0-64")
                .defineInRange("startingSkillPoints", 1, 0, 64);
        STARTING_TREE_POINTS = builder
                .comment("新玩家初始技能点（技能树用，与刻印血誓的点数相互独立）",
                        "默认 3：根节点 + 一条分支 + 它对应的终端节点刚好花完；",
                        "想换另一条分支需要洗点，1.0 只提供 OP 调试命令，不做玩家侧洗点。")
                .defineInRange("startingTreePoints",
                        com.example.isekai_life.skill.SkillTreeRules.DEFAULT_TREE_POINTS, 0, 64);
        SKILL_POINT_PER_SCROLL = builder
                .comment("「技能点卷轴」每次使用给多少技能树点。",
                        "1 = 一张卷轴 1 点；调大只影响卷轴，不影响新玩家起始点数。")
                .defineInRange("skillPointPerScroll", 1, 0, 64);
        MAX_MILESTONE_POINTS = builder
                .comment("等级里程碑最多发多少技能点。",
                        "里程碑固定是 15 / 30 / 45 级（SkillPointEconomy.MILESTONE_LEVELS），每个到点发 1 点；",
                        "默认 3 = 三个里程碑全发。调到 0 等于关掉「升级给点」，只靠卷轴。",
                        "⚠ 调小不会回收已经发出去的点：判定是增量式的，超发的部分保留。")
                .defineInRange("maxMilestonePoints",
                        com.example.isekai_life.skill.SkillPointEconomy.DEFAULT_MAX_MILESTONE_POINTS, 0, 10);
        MAX_SCROLL_POINTS = builder
                .comment("「技能点卷轴」最多能用多少次（非创造模式）。",
                        "默认 3：与里程碑的 3 点合计 6 点，够点满两条分支但仍需取舍。",
                        "0 = 完全禁用卷轴；创造模式不受此限（服主现场发点用）。")
                .defineInRange("maxScrollPoints",
                        com.example.isekai_life.skill.SkillPointEconomy.DEFAULT_MAX_SCROLL_POINTS, 0, 64);
        GLOBAL_SKILL_DAMAGE_MULTIPLIER = builder
                .comment("全局技能伤害倍率。1.0 = 不改动（默认）。",
                        "设计用途：乘在所有由本模组结算的技能伤害上，在实机整体压/抬数值，",
                        "不必逐个技能改常量。范围 0.1-5.0。",
                        "⚠ 本任务卡只登记配置项，接入点在后续任务卡；现在改它不改变实际伤害。")
                .defineInRange("globalSkillDamageMultiplier", 1.0D, 0.1D, 5.0D);
        GLOBAL_SKILL_COOLDOWN_MULTIPLIER = builder
                .comment("全局技能冷却倍率。1.0 = 不改动（默认）。",
                        "设计用途：乘在所有本模组技能的冷却时长上（0.5 = 冷却减半，2.0 = 冷却翻倍），",
                        "只影响冷却、不影响持续时间。范围 0.1-5.0。",
                        "⚠ 本任务卡只登记配置项，接入点在后续任务卡；现在改它不改变实际冷却。")
                .defineInRange("globalSkillCooldownMultiplier", 1.0D, 0.1D, 5.0D);
        builder.pop();

        builder.comment(
                "Boss 相关：",
                "百分比伤害封顶：对 Boss 的单次百分比伤害不得超过「玩家攻击力 × 倍率」，",
                "避免百分比效果跳过 Boss 的设计血量（见 BossDamageRules）。",
                "",
                "Boss 口径与刺客处决一致：末影龙 / 凋灵 / 最大生命 ≥ 100。",
                "⚠ 本任务卡提供规则（BossDamageRules）与数值，接入点在后续任务卡；",
                "现在改下面两项不改变实际伤害，只影响之后接进去的结算。").push("boss");
        BOSS_DROPS_SKILL_SCROLL = builder
                .comment("Boss 被玩家击杀时是否掉落 1 张技能点卷轴。默认 true。",
                        "关掉后卷轴只能靠命令 / 任务 / 战利品表发放。")
                .define("dropsSkillScroll", true);
        BOSS_PERCENT_DAMAGE_MAX_ATTACK_MULT = builder
                .comment("对 Boss 的百分比伤害最多等于「玩家攻击力 × 本值」。默认 5.0。",
                        "调小会显著削弱处决 / 真实伤害类效果对 Boss 的收益；",
                        "调大则重新接近「无视 Boss 血量」的原始行为。范围 1.0-50.0。")
                .defineInRange("percentDamageMaxAttackMult",
                        com.example.isekai_life.skill.BossDamageRules.DEFAULT_BOSS_PERCENT_MAX_ATTACK_MULT,
                        1.0D, 50.0D);
        ENABLE_BOSS_BLOCK_BREAKING = builder
                .comment("大罪 Boss 是否可以破坏地形方块。默认 true。",
                        "关闭后 canBossBreakBlock 恒为 false；",
                        "无论开关如何，基岩、末地传送门框与 #isekai_life:boss_indestructible 标签方块始终不可破坏。")
                .define("enableBossBlockBreaking", true);
        builder.pop();

        // ------------------------------------------------------------------
        // 兽栏 · Boss 灵魂（P3-1）
        // ------------------------------------------------------------------
        builder.comment(
                "游侠兽栏 · Boss 灵魂：",
                "Boss 灵魂收进兽栏后，血量与攻击按这里的比例压缩并各自封顶。",
                "",
                "为什么不能原样保留：一条末影龙 200 血、凋灵 300 血，原样收进兽栏等于养一只会走路的",
                "Boss；压得太狠又让「收 Boss」这件事失去意义。默认 0.35 是「明显强于普通契约兽、",
                "但打不过原版 Boss」的折中。",
                "",
                "⚠ 三项由 IsekaiLife 构造器接到 BeastStableHandler 的三个 supplier 上；裸 JVM 自检时",
                "supplier 保持类内硬编码默认值（0.35 / 120 / 18），不依赖本配置是否已加载。").push("beast_stable");
        BOSS_SOUL_STAT_SCALE = builder
                .comment("Boss 灵魂血量与攻击的缩放比例。范围 0.05-2.0。")
                .defineInRange("bossSoulStatScale", 0.35D, 0.05D, 2.0D);
        BOSS_SOUL_MAX_HEALTH_CAP = builder
                .comment("Boss 灵魂缩放后的生命上限（点）。范围 20-1000。")
                .defineInRange("bossSoulMaxHealthCap", 120.0D, 20.0D, 1000.0D);
        BOSS_SOUL_MAX_ATTACK_CAP = builder
                .comment("Boss 灵魂缩放后的攻击力上限（点）。范围 4-200。")
                .defineInRange("bossSoulMaxAttackCap", 18.0D, 4.0D, 200.0D);
        builder.pop();

        // ------------------------------------------------------------------
        // Boss 进度门禁（P3-2）
        // ------------------------------------------------------------------
        builder.comment(
                "Boss 进度门禁：",
                "16 个终极技能默认只按技能树规则（前置 / 互斥 / 点数）判定。只有整合包里真的带",
                "Boss 流程时，它们才额外要求对应的 Boss 印记或职业秘典（映射表见 SkillUnlockRequirement）。",
                "",
                "为什么默认关闭：单装 isekai_life 的裸存档里没有任何模组会发 boss_crimson_lord 这类",
                "印记，门禁一开就等于把 16 个终极技能全部锁死——那是 bug，不是难度。",
                "整合包场景由 enableBossSkillGate 显式打开，或靠 bossModIds 自动探测。",
                "",
                "⚠ 两个列表的格式见 BossProgressionHandler#setEntityTagMapSupplier 的注释。").push("boss_progression");
        ENABLE_BOSS_SKILL_GATE = builder
                .comment("是否强制开启终极技能的 Boss 门禁。默认 false。",
                        "开启后：缺印记 / 秘典的终极技能在技能树里显示为「封印中」。")
                .define("enableBossSkillGate", false);
        BOSS_MOD_IDS = builder
                .comment("「装了这些模组就自动开门禁」的模组 id 列表。默认空。",
                        "命中任一即视为整合包场景，不必再手动打开 enableBossSkillGate。")
                .defineListAllowEmpty("bossModIds", List.<String>of(), o -> o instanceof String);
        BOSS_ENTITY_TO_TAG_MAP = builder
                .comment("追加的 Boss 实体 → 印记映射，每行形如：",
                        "  \"mymod:abyss_tyrant=boss_blade_sovereign,boss_iron_colossus\"",
                        "原版四个 Boss（末影龙 / 凋灵 / 监守者 / 远古守卫者）已内置兜底，不必重复写。")
                .defineListAllowEmpty("bossEntityToTagMap", List.<String>of(), o -> o instanceof String);
        builder.pop();

        builder.comment(
                "狂战士 · 无惧痛苦：",
                "护甲值全部转化为额外血量，造成的伤害按等额回填额外血量。",
                "",
                "换算规则（按 1.20.1 真实护甲公式校验过）：",
                "  20 甲 0 韧性时，面对 6 点小怪伤害，原版等效承伤约 62.5；",
                "  面对 45 点重击，原版等效承伤只剩 23.8（护甲对大伤害几乎无效）。",
                "  所以 poolPerArmor=2.0（20 甲 → 40 池 → 总 60）在小怪档近似打平、",
                "  在重击档翻倍——这才是「拿小怪硬度换 Boss 硬度」的横向交换。").push("berserker");

        POOL_PER_ARMOR = builder
                .comment("1 点护甲兑换多少点额外血量。取整规则为 floor(护甲) × 本值")
                .defineInRange("poolPerArmor", 2.0D, 0.0D, 20.0D);

        POOL_HARD_CAP = builder
                .comment("额外血量硬上限。0 = 不设上限（此时实际上限由 generic.armor 的 0-30 属性区间决定，最大 60）")
                .defineInRange("poolHardCap", 0.0D, 0.0D, 1000.0D);

        RECOVERY_RATIO = builder
                .comment("造成伤害回填额外血量的系数。1.0 = 等额（默认，照技能原话），0.5 = 减半")
                .defineInRange("recoveryRatio", 1.0D, 0.0D, 5.0D);

        PER_HIT_POOL_CAP_RATIO = builder
                .comment("单次命中最多回填「池上限」的多少比例。0.20 = 20%")
                .defineInRange("perHitPoolCapRatio", 0.20D, 0.0D, 1.0D);

        PER_SECOND_CAP = builder
                .comment("每秒回填上限（绝对值，点/秒）。0 = 不限制；只用来在实机调参时压一头")
                .defineInRange("perSecondCap", 0.0D, 0.0D, 1000.0D);

        PVP_RECOVERY = builder
                .comment("对玩家造成的伤害是否也回填。默认 true（1.0 是单机/自测，不做 PvP 分表）")
                .define("pvpRecovery", true);

        DEBUG_LOG = builder
                .comment("把每次伤害结算的三个数（事件值 / 实际掉血 / 回填量）打进日志，调参时开")
                .define("debugLog", false);

        builder.pop();

        builder.comment(
                "炼药锅（副职业 · 炼药师）：",
                "容量 = 药力剂【种类数】 × capacityPerPowerAgent + 炼药师天赋加成；",
                "药效剂与增强剂共用这个池子。同一种药力剂一锅只能投一次（不再按颗数堆容量）。",
                "默认 4：原版只有下界疣一种药力剂，4 容量刚好够「双效果 + 双增强」；",
                "整合包里引入第二种药力剂时，容量会再 +4。",
                "",
                "其余数值不在配置里：产量与熟练度曲线在 BrewingRules / AlchemistRules，",
                "天赋加成在 AlchemistTalent，它们都是自检（gradlew selfCheck）覆盖的纯数学，",
                "做成配置项会让断言失去意义。").push("brewing");
        BREWING_CAPACITY_PER_POWER = builder
                .comment("每种药力剂提供多少容量，范围 1-8。",
                        "调小会让多效果药水更难（1 时只能做单效果 + 单增强），",
                        "调大则让「容量」这个资源失去分量。")
                .defineInRange("capacityPerPowerAgent", 4, 1, 8);
        builder.pop();

        builder.comment(
                "技能编辑器（K 键）：把与职业树重叠的现成技能从列表里隐藏。",
                "背景：职业天赋走本模组自己的技能树 + 效果层，但整合包里已经有别的模组提供",
                "同一批机制（吸血、护盾、低血增益、击杀回复、处决、招架强化、影子位移）。",
                "两边同时可见会让玩家以为要重复投资。清单见 SkillEditorOverlapHider。",
                "只影响显示：不注销技能、不改数值、不影响已装备的技能；",
                "过滤机制由「完美格挡组」（efperfectblock）提供，没装时自动跳过。").push("skill_editor");
        HIDE_OVERLAPPING_SKILLS = builder
                .comment("是否隐藏这些重叠技能。默认 true。",
                        "改成 false 需要重启游戏生效：清单是在客户端初始化时一次性注册进去的，",
                        "运行中改这一项不会撤销已注册的条目（过滤机制没有提供反注册）。")
                .define("hideOverlappingSkills", true);
        builder.pop();

        builder.pop();

        SPEC = builder.build();
    }

    private Config() {
    }
}
