package com.example.isekai_life.skill;

import java.util.Locale;

/**
 * 游侠「兽栏 / 契约兽」的<b>纯规则层</b>：容量、等级曲线、技能目录、属性倍率。
 *
 * <h2>为什么单独拆一个零 MC 依赖的类</h2>
 * <p>{@code BeastStableHandler} 引用了 {@code ServerPlayer} / {@code Mob} / 事件总线，
 * 加载即失败，没法在纯 JVM 上断言。本工程一贯的做法是把「数值与判定」全部下沉到这种
 * 纯 Java 类，handler 只负责读状态、调规则、写状态——于是
 * {@code src/test/.../BeastRulesChecks} 可以直接跑 {@code main} 验证全部边界。</p>
 *
 * <h2>槽位规则</h2>
 * <p>兽栏默认 {@value #DEFAULT_CAPACITY} 格、最多 {@value #MAX_CAPACITY} 格；
 * 普通契约兽占 {@value #NORMAL_SLOT_COST} 格，Boss 魂兽占 {@value #BOSS_SOUL_SLOT_COST} 格。
 * 「占 2 格」是容量压力，不是背包格子：{@code usedSlots()} 求和，因此
 * 4 格兽栏塞不下 3 只 Boss 魂兽（3×2=6 &gt; 4），但能塞 4 只普通兽。</p>
 */
public final class BeastRules {

    /** 兽栏默认格数（新建 / 老档无数据时的容量）。 */
    public static final int DEFAULT_CAPACITY = 4;

    /** 兽栏最大格数（容量扩展的上限，存档里被钳制在这个区间）。 */
    public static final int MAX_CAPACITY = 6;

    /** 契约兽等级上限。满级后不再累计经验，经验清零。 */
    public static final int MAX_LEVEL = 20;

    /** Boss 魂兽占用的格数。 */
    public static final int BOSS_SOUL_SLOT_COST = 2;

    /** 普通契约兽占用的格数。 */
    public static final int NORMAL_SLOT_COST = 1;

    /** 同一目标再次提供经验的冷却：30 秒（20 tick/s）。 */
    public static final int TARGET_XP_COOLDOWN_TICKS = 600;

    /** 灵魂契约的收服门槛：野生 / Boss 目标的血量必须 ≤ 最大生命的 25%。 */
    public static final double SOUL_PACT_HP_THRESHOLD = 0.25D;

    /** 「忠犬护主」替主人挡下的伤害比例（剩余 70% 仍由主人承受）。 */
    public static final float LOYAL_GUARDIAN_BLOCK_RATIO = 0.30F;

    // ------------------------------------------------------------------
    // 等级曲线
    // ------------------------------------------------------------------

    /**
     * 升到下一级所需经验。
     *
     * <p>{@code 100 * level^2}：1→2 级 100 点，2→3 级 400 点，19→20 级 36100 点。
     * 曲线故意是平方而不是线性——一只兽从 1 级养到 20 级要打约 24700 点经验，
     * 相当于 988 个普通怪（每个 25 点），是「长期养成」而不是「一场战斗升满」。</p>
     *
     * @param level 当前等级（1 起）
     * @return 升级需要经验；非法等级或已满级返回 0（调用方据此判定「无法再升级」）
     */
    public static int nextLevelXp(int level) {
        if (level < 1 || level >= MAX_LEVEL) {
            return 0;
        }
        return 100 * level * level;
    }

    /**
     * 一次经验结算的结果。
     *
     * @param level        结算后的等级
     * @param xp           结算后的当前经验（满级固定 0）
     * @param skillPoints  结算后的可用技能点
     * @param levelsGained 这次结算一共升了几级（连续升级会 &gt; 1）
     */
    public record LevelProgress(int level, int xp, int skillPoints, int levelsGained) {
    }

    /**
     * 加经验并处理<b>连续升级</b>。
     *
     * <p>规则：每升 1 级 +1 技能点；经验可以跨级消耗（一次 1000 点能从 1 级连升到 3 级）；
     * 满级后经验归 0 且不再产生技能点——否则满级兽继续吸收经验会让「等级」与「经验」分叉。</p>
     *
     * @param level       当前等级（越界会被钳到 [1, MAX_LEVEL]）
     * @param xp          当前经验（负数按 0 处理）
     * @param skillPoints 当前技能点（负数按 0 处理）
     * @param gain        本次获得的经验（负数按 0 处理）
     */
    public static LevelProgress addXp(int level, int xp, int skillPoints, int gain) {
        int currentLevel = clampLevel(level);
        int currentXp = Math.max(0, xp);
        int points = Math.max(0, skillPoints);
        int levelsGained = 0;

        if (currentLevel >= MAX_LEVEL) {
            return new LevelProgress(MAX_LEVEL, 0, points, 0);
        }

        currentXp += Math.max(0, gain);
        while (currentLevel < MAX_LEVEL) {
            int need = nextLevelXp(currentLevel);
            if (need <= 0 || currentXp < need) {
                break;
            }
            currentXp -= need;
            currentLevel++;
            points++;
            levelsGained++;
        }

        if (currentLevel >= MAX_LEVEL) {
            // 满级不再保留经验：留着它只会让 UI 画一条永远不会满的进度条
            currentXp = 0;
        }
        return new LevelProgress(currentLevel, currentXp, points, levelsGained);
    }

    // ------------------------------------------------------------------
    // 槽位
    // ------------------------------------------------------------------

    /** 一只契约兽占几格兽栏。 */
    public static int slotCost(boolean isBossSoul) {
        return isBossSoul ? BOSS_SOUL_SLOT_COST : NORMAL_SLOT_COST;
    }

    // ------------------------------------------------------------------
    // 技能目录
    // ------------------------------------------------------------------

    /**
     * 契约兽技能。
     *
     * <p>两类：</p>
     * <ul>
     *   <li><b>通用技</b>（{@code universal = true}）：任何契约兽都能学，
     *       等级上限见 {@link #maxRank()}（健壮体魄 / 迅捷突袭各 5 级，忠犬护主 1 级）；</li>
     *   <li><b>物种独有技</b>（{@code universal = false}）：只有对应物种能学，统一 3 级上限。</li>
     * </ul>
     *
     * <p>{@code id} 是稳定字符串，直接作为 {@code learned_skills} 的键与网络包里的 skillId；
     * 加技能只能追加，不能改既有 id（存档里存的是字符串）。</p>
     */
    public enum BeastSkill {

        /** 通用技：最大生命 +10% / 级。 */
        ROBUST_BODY("robust_body", true, 5),

        /** 通用技：移动速度与冲撞伤害 +15% / 级。 */
        SWIFT_POUNCE("swift_pounce", true, 5),

        /** 通用技（1 级封顶）：主人受致命伤时替挡 30% 并进入灵魂休眠。 */
        LOYAL_GUARDIAN("loyal_guardian", true, 1),

        /** 狼：群狼嚎叫（物种独有）。 */
        PACK_HOWL("pack_howl", false, 3),

        /** 猫 / 豹猫：暗影之爪（物种独有）。 */
        SHADOW_PAW("shadow_paw", false, 3),

        /** 马 / 驴 / 骡：战争践踏（物种独有）。 */
        WAR_TRAMPLE("war_trample", false, 3),

        /** 狐狸：灵狐敏捷（物种独有）。 */
        SPIRIT_AGILITY("spirit_agility", false, 3),

        /** Boss 魂兽：灵魂支配（物种独有，优先于基础物种）。 */
        SOUL_DOMINION("soul_dominion", false, 3),

        /** 其他动物：野性本能（物种独有，兜底）。 */
        WILD_INSTINCT("wild_instinct", false, 3);

        private final String id;
        private final boolean universal;
        private final int maxRank;

        BeastSkill(String id, boolean universal, int maxRank) {
            this.id = id;
            this.universal = universal;
            this.maxRank = maxRank;
        }

        /** 稳定 id（存档 / 网络包 / 翻译键后缀共用）。 */
        public String id() {
            return id;
        }

        /** 是否通用技（true = 任何物种都能学）。 */
        public boolean universal() {
            return universal;
        }

        /** 等级上限。 */
        public int maxRank() {
            return maxRank;
        }

        /**
         * 界面 / 提示用中文名。
         *
         * <p>与 {@code id} 分开：id 是存档与网络键，名字只是展示。放这里而不是 UI 类里，
         * 是为了让「兽栏界面」和「学会技能提示」共用同一份文案，不会出现两处译名不一致。</p>
         */
        public String displayName() {
            return switch (this) {
                case ROBUST_BODY -> "健壮体魄";
                case SWIFT_POUNCE -> "迅捷突袭";
                case LOYAL_GUARDIAN -> "忠犬护主";
                case PACK_HOWL -> "群狼嚎叫";
                case SHADOW_PAW -> "暗影之爪";
                case WAR_TRAMPLE -> "战争践踏";
                case SPIRIT_AGILITY -> "灵狐敏捷";
                case SOUL_DOMINION -> "灵魂支配";
                case WILD_INSTINCT -> "野性本能";
            };
        }
    }

    /**
     * 按实体类型挑「物种独有技」。
     *
     * <p>判定顺序：<b>Boss 魂兽优先</b>（不管本体是什么物种，一律灵魂支配）→
     * 狼 → 猫/豹猫 → 马/驴/骡 → 狐狸 → 兜底野性本能。
     * 用 {@code contains} 而不是精确 id，是为了让「他模组的变种」（如 {@code alexsmobs:maned_wolf}）
     * 也能落到正确的技能上；精确匹配会让整合包里的变种全部退化成野性本能。</p>
     *
     * @param entityTypeId 实体类型 id（可以带命名空间，空/NULL 安全）
     * @param isBossSoul   是不是 Boss 魂兽
     */
    public static BeastSkill speciesSkillFor(String entityTypeId, boolean isBossSoul) {
        if (isBossSoul) {
            return BeastSkill.SOUL_DOMINION;
        }
        String id = entityTypeId == null ? "" : entityTypeId.toLowerCase(Locale.ROOT);
        if (id.isEmpty()) {
            return BeastSkill.WILD_INSTINCT;
        }
        if (id.contains("wolf")) {
            return BeastSkill.PACK_HOWL;
        }
        if (id.contains("ocelot") || id.contains("cat")) {
            return BeastSkill.SHADOW_PAW;
        }
        if (id.contains("horse") || id.contains("donkey") || id.contains("mule")) {
            return BeastSkill.WAR_TRAMPLE;
        }
        if (id.contains("fox")) {
            return BeastSkill.SPIRIT_AGILITY;
        }
        return BeastSkill.WILD_INSTINCT;
    }

    /** 按 id 找技能；未知 id 返回 null（老存档里被删掉的技能要能被忽略）。 */
    public static BeastSkill byId(String id) {
        if (id == null || id.isEmpty()) {
            return null;
        }
        for (BeastSkill skill : BeastSkill.values()) {
            if (skill.id.equals(id)) {
                return skill;
            }
        }
        return null;
    }

    /**
     * 能否给这只契约兽学这个技能。
     *
     * <p>三个门槛缺一不可：有技能点、没到该技能上限、且（通用技 || 是本物种独有技）。
     * 判定<b>不</b>看等级——技能点本身就是等级的产物（每级 +1），再叠一个等级门槛
     * 只会让「20 级 15 个点」变成另一种说法。</p>
     */
    public static boolean canLearnSkill(BeastSkill skill, String entityTypeId, boolean isBossSoul,
                                        int currentRank, int skillPoints) {
        if (skill == null || skillPoints <= 0) {
            return false;
        }
        int rank = Math.max(0, currentRank);
        if (rank >= skill.maxRank()) {
            return false;
        }
        if (skill.universal) {
            return true;
        }
        return skill == speciesSkillFor(entityTypeId, isBossSoul);
    }

    // ------------------------------------------------------------------
    // 属性倍率
    // ------------------------------------------------------------------

    /**
     * 最大生命倍率：{@code 1.0 + (level - 1) * 0.05 + robustRank * 0.10}。
     *
     * <p>20 级 + 健壮体魄 5 级 = 1.95 + 0.50 = 2.45 倍；普通兽 20 级也有 1.95 倍，
     * 技能是「在等级成长之上再叠一层」而不是替代等级。</p>
     */
    public static double healthMultiplier(int level, int robustRank) {
        int lv = clampLevel(level);
        int rank = clampRank(robustRank, BeastSkill.ROBUST_BODY.maxRank());
        return 1.0D + (lv - 1) * 0.05D + rank * 0.10D;
    }

    /** 攻击倍率：{@code 1.0 + (level - 1) * 0.06}（20 级 = 2.14 倍）。 */
    public static double attackMultiplier(int level) {
        int lv = clampLevel(level);
        return 1.0D + (lv - 1) * 0.06D;
    }

    /**
     * 移动速度倍率：{@code 1.0 + swiftRank * 0.15}。
     *
     * <p>等级刻意<b>不</b>参与移速：等级也在抬攻击与生命，再叠移速会让 20 级兽跑得比玩家还快，
     * 跟随 AI 就变成玩家追着兽跑。速度只由迅捷突袭决定。</p>
     */
    public static double speedMultiplier(int level, int swiftRank) {
        if (level < 1) {
            // 非法等级直接回退到原速：宁可慢，也不要拿一个负数等级算出负移速
            return 1.0D;
        }
        int rank = clampRank(swiftRank, BeastSkill.SWIFT_POUNCE.maxRank());
        return 1.0D + rank * 0.15D;
    }

    /** 冲撞伤害倍率：{@code 3.0 * (1 + 0.15 * swiftRank)}（5 级 = 5.25 倍）。 */
    public static float dashDamageMultiplier(int swiftRank) {
        int rank = clampRank(swiftRank, BeastSkill.SWIFT_POUNCE.maxRank());
        return 3.0F * (1.0F + 0.15F * rank);
    }

    /**
     * Boss 魂兽的属性钳制：先按 {@code scale} 缩放，再封顶 {@code cap}。
     *
     * <p>Boss 魂兽是「被契约抽掉大半力量的灵魂」：默认缩放 0.35、生命封顶 120、攻击封顶 18。
     * 先缩放后封顶的顺序很重要——反过来会把 300 点血的 Boss 先封到 120 再缩到 42，
     * 数值会随「原始血量」产生跳变，而先缩放后封顶得到的是一条单调曲线。</p>
     *
     * @param value 原始值（通常是实体未加成本系统修饰器时的属性值）
     * @param scale 缩放系数（默认 0.35）
     * @param cap   上限（生命 120 / 攻击 18）
     */
    public static double clampBossStat(double value, double scale, double cap) {
        double scaled = value * scale;
        return Math.max(0.0D, Math.min(cap, scaled));
    }

    // ------------------------------------------------------------------
    // 内部钳制
    // ------------------------------------------------------------------

    /** 等级钳制到 [1, MAX_LEVEL]。 */
    public static int clampLevel(int level) {
        return Math.max(1, Math.min(MAX_LEVEL, level));
    }

    /** 技能等级钳制到 [0, maxRank]。 */
    private static int clampRank(int rank, int maxRank) {
        return Math.max(0, Math.min(maxRank, rank));
    }

    public static final int PACK_HOWL_DURATION = 120;
    public static final int SHADOW_PAW_DURATION = 60;
    public static final int SPIRIT_SPEED_DURATION = 60;
    public static final double WAR_TRAMPLE_RADIUS = 4.0D;
    public static final double SOUL_DOMINION_RADIUS = 4.5D;
    public static final double OWNER_LINK_RANGE = 12.0D;

    public static int cooldownTicks(BeastSkill skill) {
        return switch (skill) {
            case PACK_HOWL -> 320;
            case SHADOW_PAW -> 120;
            case WAR_TRAMPLE, SOUL_DOMINION -> 200;
            case SPIRIT_AGILITY -> 30;
            default -> 0;
        };
    }

    private static float ranked(int rank, float first, float second, float third) {
        return rank <= 0 ? 0F : rank == 1 ? first : rank == 2 ? second : third;
    }

    public static float howlBonus(int rank) {
        return ranked(rank, .10F, .18F, .26F);
    }

    public static float shadowDamage(int rank, float health, boolean boss) {
        if (rank <= 0) return 0F;
        float bonus = Math.max(1F, health * ranked(rank, .05F, .08F, .11F));
        return boss ? Math.min(bonus, ranked(rank, 6, 10, 14)) : bonus;
    }

    public static float trampleDamage(int rank) {
        return ranked(rank, 4, 7, 10);
    }

    public static int trampleSlowTicks(int rank) {
        return (int) ranked(rank, 40, 60, 80);
    }

    public static float dodgeChance(int rank) {
        return ranked(rank, .20F, .32F, .45F);
    }

    public static int dominionTicks(int rank) {
        return (int) ranked(rank, 80, 100, 120);
    }

    public static float dominionHeal(int rank) {
        return ranked(rank, 2, 3, 4);
    }

    public static float wildRatio(int rank) {
        return ranked(rank, .15F, .25F, .35F);
    }

    public static float wildBonus(int rank, float health, float maxHealth) {
        return health < maxHealth * .5F ? wildRatio(rank) : 0F;
    }

    private BeastRules() {
    }
}
