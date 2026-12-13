package com.example.isekai_life.skill;

import java.util.Set;

/**
 * 刺客「连击流派」与刺客通用技能树的<b>纯数值 / 纯判定</b>规则层。
 *
 * <h2>为什么单独一个类</h2>
 * 与 {@link AssassinRules}、{@link WeaponRules}、{@link TeamRules} 同一条纪律：
 * 这些数字与判定要同时被<b>服务端 Handler</b>、<b>客户端 HUD / 按键预判</b>和
 * <b>零 MC 依赖的自检</b>三处使用。把常量与纯函数收在这里之后：
 * <ul>
 *   <li>{@code AssassinComboHandler} 只负责「读玩家状态 + 调这些函数 + 落事件」；</li>
 *   <li>{@link com.example.isekai_life.skill} 之外的渲染 / HUD 以后要画影点、画剩余时间，
 *       直接读这里的常量，不会和 Handler 各写一份 0.05 / 400 / 1200 的魔数；</li>
 *   <li>本类<b>不 import 任何 Minecraft / EpicFight / Forge 类</b>，可以被
 *       {@code gradlew selfCheck} 在零 MC classpath 上直接跑（见
 *       {@code src/test/java/.../AssassinComboChecks}）。</li>
 * </ul>
 *
 * <h2>节点 id 为什么用字符串常量</h2>
 * 本类刻意<b>不引用 {@link SkillNode}</b>：{@code SkillNode} 的 {@code displayName()} 返回
 * MC 的 {@code Component}，把它拖进零 MC 自检会多一层类解析风险。这里只存与
 * {@code SkillNode#id()} 完全一致的字符串，另一边由 {@code AssassinComboChecks}
 * 直接对着 {@code SkillNode} 断言「两边的 id 是同一个」，防止手抄漂移。
 *
 * <h2>影点（Shadow Points）的资源模型</h2>
 * 连击流没有潜行流的「影子形态」，资源是影点 0–5：
 * <pre>
 *   完美格挡 / 完美闪避  → +1（技巧大师额外 +1）
 *   近战每 2 / 3 次命中  → +1（技巧大师把阈值从 3 降到 2）
 *   击杀                → +1
 *   脱战超时            → 逐点掉落（方案 A：4~5 点时 1 点/次，1~3 点时也逐层掉）
 * </pre>
 * 影点同时提供攻击力与攻速加成（每点 5%，{@code MULTIPLY_BASE}），
 * 并在 4 点以上配合「背水影阵」触发必暴击。
 */
public final class AssassinComboRules {

    // ==================================================================
    // 一、被动：护甲效率
    // ==================================================================

    /**
     * 连击流（影子大师）的护甲效率：<b>80%</b>。
     *
     * <p>潜行流的「暗杀专家」是 20%（护甲换隐身与处决），连击流是近战站桩输出，
     * 所以只压 20% 而不是 80% 的削减——两条流派互斥，同一时刻只会有一条生效。</p>
     */
    public static final double COMBO_ARMOR_EFFICIENCY = 0.80D;

    // ==================================================================
    // 二、影点：上限、加成、方案 A 分层掉点
    // ==================================================================

    /** 影点上限。 */
    public static final int MAX_SHADOW_POINTS = 5;

    /** 每点影点提供的攻击力加成（5%，挂 {@code MULTIPLY_BASE}）。 */
    public static final double SHADOW_POINT_ATTACK_BONUS = 0.05D;

    /** 每点影点提供的攻击速度加成（5%，挂 {@code MULTIPLY_BASE}）。 */
    public static final double SHADOW_POINT_SPEED_BONUS = 0.05D;

    /** 基础脱战衰减延迟：6 秒 = 120 tick（没学技巧大师 / 影流时）。 */
    public static final int DECAY_BASE_TICKS = 120;

    /**
     * 影流（{@code SHADOW_FLOW}）在 4~5 影点时的衰减延迟：10 秒 = 200 tick。
     *
     * <p>用户口径「临时高点持续延至 10s」：只保护 4~5 点这个高点区间，
     * 掉到 3 点以下立刻回到基础 6 秒——否则攒满之后可以无限续杯。</p>
     */
    public static final int DECAY_SHADOW_FLOW_TICKS = 200;

    /** 技巧大师（{@code TECH_MASTER}）的衰减延迟加成：+2 秒 = +40 tick。 */
    public static final int DECAY_TECH_MASTER_BONUS_TICKS = 40;

    /**
     * 方案 A 的分层掉点：每次超时<b>固定掉 1 点</b>。
     *
     * <p>「4~5 点超时掉落 1 点（5→4、4→3）；1~3 点超时掉落 1 点（逐层衰减）」——
     * 两段行为其实一致，抽成纯函数的目的是把<b>边界</b>钉死：</p>
     * <ul>
     *   <li>0 点不会变成 -1（没有「负影点」这种状态）；</li>
     *   <li>脏数据 &gt; 5 时先夹回 5 再掉，防止一次衰减只去掉溢出部分；</li>
     *   <li>掉到 0 之后 Handler 停表，不会每 tick 都调它。</li>
     * </ul>
     *
     * @param currentPoints 当前影点（任何整数都安全）
     * @return 衰减后的影点（0–5）
     */
    public static int nextPointsOnDecay(int currentPoints) {
        int points = clampPoints(currentPoints);
        if (points <= 0) {
            return 0;
        }
        // 4~5 点与 1~3 点都是「掉 1 点」，分开写是为了让两段规则在代码里可见，
        // 以后如果改成分层（例如 5 点一次掉 2），只动上面这一支。
        if (points >= 4) {
            return points - 1;
        }
        return points - 1;
    }

    /**
     * 这次脱战衰减的等待时长（tick）。
     *
     * <p>优先级：先看「影流高点保护」，再叠加「技巧大师延迟」。</p>
     * <ul>
     *   <li>基础 {@value #DECAY_BASE_TICKS} tick（6 秒）；</li>
     *   <li>学了 {@code SHADOW_FLOW} 且当前 4~5 点 → {@value #DECAY_SHADOW_FLOW_TICKS} tick（10 秒）；</li>
     *   <li>学了 {@code TECH_MASTER} → 再 +{@value #DECAY_TECH_MASTER_BONUS_TICKS} tick（+2 秒）。</li>
     * </ul>
     *
     * @param hasTechMaster 是否已学技巧大师
     * @param hasShadowFlow 是否已学影流
     * @param currentPoints 当前影点（决定影流保护是否生效）
     * @return 距下一次掉点的 tick 数
     */
    public static int decayDelayTicks(boolean hasTechMaster, boolean hasShadowFlow, int currentPoints) {
        int base = hasShadowFlow && clampPoints(currentPoints) >= 4
                ? DECAY_SHADOW_FLOW_TICKS
                : DECAY_BASE_TICKS;
        return hasTechMaster ? base + DECAY_TECH_MASTER_BONUS_TICKS : base;
    }

    /** 把任意整数夹进影点合法区间 {@code [0, MAX_SHADOW_POINTS]}。 */
    public static int clampPoints(int points) {
        if (points <= 0) {
            return 0;
        }
        return Math.min(points, MAX_SHADOW_POINTS);
    }

    /** 影点提供的攻击力加成总量（{@code points × 5%}）。 */
    public static double shadowPointAttackBonus(int points) {
        return SHADOW_POINT_ATTACK_BONUS * clampPoints(points);
    }

    /** 影点提供的攻速加成总量（{@code points × 5%}）。 */
    public static double shadowPointSpeedBonus(int points) {
        return SHADOW_POINT_SPEED_BONUS * clampPoints(points);
    }

    // ==================================================================
    // 三、弱点割裂（主动，V 键）
    // ==================================================================

    /** 每消耗 1 点影点提供的易伤倍率加成：10%。 */
    public static final double WEAKNESS_CLEAVE_BONUS_PER_POINT = 0.10D;

    /** 弱点割裂的易伤上限：+50%（5 点 × 10%）。 */
    public static final double WEAKNESS_CLEAVE_MAX_BONUS = 0.50D;

    /** 弱点割裂标记持续时间：30 秒 = 600 tick。 */
    public static final int WEAKNESS_CLEAVE_DURATION_TICKS = 600;

    /** 弱点割裂冷却：20 秒 = 400 tick。 */
    public static final int WEAKNESS_CLEAVE_COOLDOWN_TICKS = 400;

    /** 准星锁定距离（格）：6 格内最近的非友军。 */
    public static final double WEAKNESS_CLEAVE_RANGE = 6.0D;

    /**
     * 消耗 {@code consumedPoints} 点影点带来的易伤加成（加算，封顶 +50%）。
     *
     * @param consumedPoints 本次消耗的影点
     * @return 0.0–0.50
     */
    public static double weaknessCleaveBonus(int consumedPoints) {
        double raw = WEAKNESS_CLEAVE_BONUS_PER_POINT * clampPoints(consumedPoints);
        return Math.min(raw, WEAKNESS_CLEAVE_MAX_BONUS);
    }

    /**
     * 弱点割裂的最终伤害倍率：{@code 1 + 0.10 × points}。
     *
     * <p>用<b>加算</b>而不是叠乘：5 点时是 1.5×（不是 1.1^5 ≈ 1.61×），
     * 与 {@link AssassinRules#omenVulnerability(int)} 同一条口径，方便和其它倍率叠加。</p>
     */
    public static double weaknessCleaveMultiplier(int consumedPoints) {
        return 1.0D + weaknessCleaveBonus(consumedPoints);
    }

    // ==================================================================
    // 四、背水影阵：4 点以上必暴击，同时自己受伤 +20%
    // ==================================================================

    /** 背水影阵触发所需的最低影点。 */
    public static final int BACKWATER_CRIT_THRESHOLD = 4;

    /** 背水影阵的暴击倍率：1.5×。 */
    public static final double BACKWATER_CRIT_MULT = 1.5D;

    /** 背水影阵期间自己受到的伤害倍率：1.20（+20%）。 */
    public static final double BACKWATER_TAKEN_MULT = 1.20D;

    /**
     * 这一次近战是否触发「背水影阵」的必暴击。
     *
     * @param learned      已学技能 id 集合（{@code SkillTreeData#learned} 同款）
     * @param shadowPoints 当前影点
     */
    public static boolean isBackwaterCrit(Set<String> learned, int shadowPoints) {
        return hasNode(learned, NODE_BACKWATER_SHADOW_ARRAY, "BACKWATER_SHADOW_ARRAY")
                && clampPoints(shadowPoints) >= BACKWATER_CRIT_THRESHOLD;
    }

    /**
     * 背水影阵期间的受伤倍率：触发时 {@value #BACKWATER_TAKEN_MULT}，否则 1.0。
     *
     * <p>与 {@link #isBackwaterCrit} 用同一组入参，保证「暴击」与「承伤代价」
     * 永远同一个开关，不会出现「有暴击没代价」的白嫖状态。</p>
     */
    public static double backwaterTakenMultiplier(Set<String> learned, int shadowPoints) {
        return isBackwaterCrit(learned, shadowPoints) ? BACKWATER_TAKEN_MULT : 1.0D;
    }

    // ==================================================================
    // 五、完美主义：完美动作后的 3 秒破甲窗 + 影舞冷却缩减
    // ==================================================================

    /** 完美主义破甲窗：3 秒 = 60 tick。 */
    public static final int PERFECTIONISM_WINDOW_TICKS = 60;

    /**
     * 完美主义破甲比例：50%。
     *
     * <p>「50% 破甲」在实现里折算成<b>下一次近战命中额外 +50% 伤害</b>
     * （见 {@code AssassinComboHandler#onHurt}）：{@code LivingHurtEvent} 发生在护甲减免
     * <b>之前</b>，拿不到「护甲吃掉了多少」这个数，而重新实现整套护甲公式既不必要也容易
     * 与其它模组冲突。折算口径写在这里，改数值只改这一处。</p>
     */
    public static final double PERFECTIONISM_ARMOR_IGNORE = 0.50D;

    /** 完美主义缩减影舞踏冷却的比例：20%。 */
    public static final double PERFECTIONISM_CD_REDUCE_RATIO = 0.20D;

    /**
     * 完美主义能帮影舞踏减掉多少 tick。
     *
     * <p>只对<b>剩余冷却</b>生效、且向下取整到 tick；剩余为 0 时返回 0。
     * 用 {@code Math.round} 而不是截断：剩余 7 tick 时 20% = 1.4，
     * 截断会让「几乎好了却减 0」，玩家会觉得这个节点没生效。</p>
     *
     * @param remainingTicks 影舞踏剩余冷却（&lt; 0 按 0 处理）
     */
    public static int perfectionismCooldownReduction(long remainingTicks) {
        if (remainingTicks <= 0L) {
            return 0;
        }
        return (int) Math.round(remainingTicks * PERFECTIONISM_CD_REDUCE_RATIO);
    }

    /** 完美主义之后的剩余冷却：{@code remaining - 缩减量}，不会小于 0。 */
    public static long perfectionismReducedRemaining(long remainingTicks) {
        return Math.max(0L, remainingTicks - perfectionismCooldownReduction(remainingTicks));
    }

    // ==================================================================
    // 六、影舞（主动，侧键4 + 左键）
    // ==================================================================

    /** 影舞持续时间：10 秒 = 200 tick。 */
    public static final int SHADOW_DANCE_DURATION_TICKS = 200;

    /** 影舞的前 1 秒保护期：20 tick 内不掉虚影。 */
    public static final int SHADOW_DANCE_PROTECT_TICKS = 20;

    /** 影舞冷却：60 秒 = 1200 tick。 */
    public static final int SHADOW_DANCE_COOLDOWN_TICKS = 1200;

    /** 虚影数量上限（与影点上限同一个数，但语义不同：虚影是消耗品，影点是资源）。 */
    public static final int SHADOW_DANCE_MAX_MIRAGES = 5;

    /** 保护期外每次受击，一个虚影减免的伤害比例：50%。 */
    public static final double SHADOW_DANCE_MIRAGE_DR = 0.50D;

    /**
     * 影舞期间的近战总倍率：本体 + 每个虚影各 100% 攻击力。
     *
     * <p>{@code 1.0 + clamp(mirages, 0, 5)}：5 个虚影时是 <b>6 倍</b>。
     * 影击是「追加」而不是替换本体那一下，所以 1.0 是本体、虚影是额外加的。</p>
     */
    public static double shadowDanceTotalMultiplier(int mirages) {
        return 1.0D + Math.min(Math.max(mirages, 0), SHADOW_DANCE_MAX_MIRAGES);
    }

    // ==================================================================
    // 七、影流：4~5 影点时完美招架 / 闪避回血
    // ==================================================================

    /** 影流的回血比例：最大生命的 5%。 */
    public static final double SHADOW_FLOW_HEAL_RATIO = 0.05D;

    /** 影流回血触发的最低影点。 */
    public static final int SHADOW_FLOW_HEAL_THRESHOLD = 4;

    /**
     * 这一次完美动作能不能触发影流回血。
     *
     * @param learned      已学集合
     * @param shadowPoints 触发后的影点（调用方要传<b>加完点之后</b>的值，用户口径是「4~5 影点时」）
     */
    public static boolean shadowFlowHeals(Set<String> learned, int shadowPoints) {
        return hasNode(learned, NODE_SHADOW_FLOW, "SHADOW_FLOW")
                && clampPoints(shadowPoints) >= SHADOW_FLOW_HEAL_THRESHOLD;
    }

    // ==================================================================
    // 八、影步处决（主动，侧键4 + 左键）
    // ==================================================================

    /** 影步处决的最远穿梭距离（格）：8 格。 */
    public static final double SHADOW_STEP_RANGE = 8.0D;

    /** 影步处决的无敌时间：0.6 秒 = 12 tick。 */
    public static final int SHADOW_STEP_INVULN_TICKS = 12;

    /** 影步处决附加的易伤：30%。 */
    public static final double SHADOW_STEP_VULN_BONUS = 0.30D;

    /** 影步处决附带的 30% 易伤持续时间：10 秒 = 200 tick。 */
    public static final int SHADOW_STEP_VULN_TICKS = 200;

    /** 影步处决冷却：45 秒 = 900 tick。 */
    public static final int SHADOW_STEP_COOLDOWN_TICKS = 900;

    /** 影步处决的伤害路径半宽（格）：路径宽 2.5 格 → 半径 1.25。 */
    public static final double SHADOW_STEP_HIT_RADIUS = 1.25D;

    /** 每消耗 1 点影点，影步处决伤害额外 +60%。 */
    public static final double SHADOW_STEP_DAMAGE_PER_POINT = 0.60D;

    /**
     * 影步处决的倍率：{@code 1 + 0.6 × clamp(points, 0, 5)}。
     *
     * <p>0 点时是 1.0（正常一刀），5 点时是 4.0（四倍攻击力）。</p>
     */
    public static double shadowStepDamageMultiplier(int consumedPoints) {
        return 1.0D + SHADOW_STEP_DAMAGE_PER_POINT * clampPoints(consumedPoints);
    }

    /** 影步处决的易伤倍率：{@code 1 + 0.30}（与弱点割裂共用同一张易伤表）。 */
    public static double shadowStepVulnerabilityMultiplier() {
        return 1.0D + SHADOW_STEP_VULN_BONUS;
    }

    // ==================================================================
    // 九、通用树（不绑武器）
    // ==================================================================

    /** 敏锐感知：从背后攻击的伤害加成 +15%。 */
    public static final double KEEN_SENSES_BACK_BONUS = 0.15D;

    /**
     * 敏锐感知的「窗口」加成：+25%。
     *
     * <p>相对于背后的常驻 +15%，这是目标处于<b>背对窗口</b>（正在朝远离玩家的方向移动 /
     * 被控制）时的强化档。Handler 目前只使用背后判定这一档；常量先在这里定死，
     * 以后 UI 文案与数值断言都读同一个来源，不会出现「说明写 25%、代码 20%」。</p>
     */
    public static final double KEEN_SENSES_WINDOW_BONUS = 0.25D;

    /** 敏锐感知的实际加成（背后 = 15%，否则 0）。 */
    public static double keenSensesBonus(boolean behind) {
        return behind ? KEEN_SENSES_BACK_BONUS : 0.0D;
    }

    /** 影步·遁的冷却：180 秒 = 3600 tick。 */
    public static final int SHADOW_STEP_ESCAPE_COOLDOWN_TICKS = 3600;

    /** 影步·遁的后退距离（格）：最多 5 格。 */
    public static final double SHADOW_STEP_ESCAPE_BACK_DIST = 5.0D;

    /** 影步·遁的隐身 + 无敌时长：2 秒 = 40 tick。 */
    public static final int SHADOW_STEP_ESCAPE_DURATION_TICKS = 40;

    /** 伺机而动：对「有负面状态 / 背对玩家」的目标伤害 +20%。 */
    public static final double OPPORTUNIST_BONUS = 0.20D;

    /** 伺机而动的击杀加速时长：4 秒 = 80 tick。 */
    public static final int OPPORTUNIST_SPEED_TICKS = 80;

    /** 伺机而动的击杀加速等级：速度 I（原版速度每级 +20% 移速）。 */
    public static final int OPPORTUNIST_SPEED_AMPLIFIER = 0;

    /** 伺机而动的伤害倍率（满足条件时）。 */
    public static double opportunistMultiplier(boolean conditioned) {
        return conditioned ? 1.0D + OPPORTUNIST_BONUS : 1.0D;
    }

    // ==================================================================
    // 十、节点 id（与 SkillNode 的字符串 id 一一对应，由自检交叉钉住）
    // ==================================================================

    /** 刺客连击流并列根：影子大师。 */
    public static final String NODE_SHADOW_MASTER = "shadow_master";
    /** 连击流主链：技巧大师。 */
    public static final String NODE_TECH_MASTER = "tech_master";
    /** 连击流主链：弱点割裂（主动）。 */
    public static final String NODE_WEAKNESS_CLEAVE = "weakness_cleave";
    /** 连击流 A 线：背水影阵。 */
    public static final String NODE_BACKWATER_SHADOW_ARRAY = "backwater_shadow_array";
    /** 连击流 A 线：完美主义。 */
    public static final String NODE_PERFECTIONISM = "perfectionism";
    /** 连击流 A 线终端：影舞（主动）。 */
    public static final String NODE_SHADOW_DANCE = "shadow_dance";
    /** 连击流 B 线：影流。 */
    public static final String NODE_SHADOW_FLOW = "shadow_flow";
    /** 连击流 B 线终端：影步处决（主动）。 */
    public static final String NODE_SHADOW_STEP_EXECUTION = "shadow_step_execution";
    /** 通用树并列根：敏锐感知。 */
    public static final String NODE_KEEN_SENSES = "keen_senses";
    /** 通用树：影步·遁（主动自救）。 */
    public static final String NODE_SHADOW_STEP_ESCAPE = "shadow_step_escape";
    /** 通用树：伺机而动。 */
    public static final String NODE_OPPORTUNIST = "opportunist";

    private AssassinComboRules() {
    }

    /**
     * 已学集合里有没有这个节点。
     *
     * <p>同时接受 {@code SkillNode#id()}（小写下划线）与枚举名（大写下划线）两种写法：
     * 服务端存档存的是 id，而手写断言 / 调试命令里经常直接写枚举名。两种都认，
     * 免得「明明学了却判没学」这种只在某一条调用路径上出现的怪事。</p>
     */
    private static boolean hasNode(Set<String> learned, String id, String enumName) {
        return learned != null && (learned.contains(id) || learned.contains(enumName));
    }
}
