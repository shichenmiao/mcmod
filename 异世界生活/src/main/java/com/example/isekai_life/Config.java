package com.example.isekai_life;

import net.minecraftforge.common.ForgeConfigSpec;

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
