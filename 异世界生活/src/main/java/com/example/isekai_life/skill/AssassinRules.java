package com.example.isekai_life.skill;

/**
 * 刺客「暗杀专家」的判定规则：身后角度、处决距离、boss 判定阈值。零 MC 依赖，可被 selfCheck 直接跑。
 *
 * <h2>身后判定口径（写进文档，别在别处重算）</h2>
 * <ul>
 *   <li><b>{@value #BEHIND_ANGLE_DEGREES}°</b>：以目标视线为轴，玩家必须落在目标<b>背后</b>的
 *       ±{@code BEHIND_ANGLE_DEGREES/2}° 锥形内。等价写法：目标→玩家的水平向量与目标视线方向的
 *       点积 &lt; {@code -cos(半角)}；半角 60° 时阈值是 {@code -0.5}。</li>
 *   <li><b>{@value #EXECUTION_RANGE} 格</b>：玩家与目标的水平距离上限（不算高度差，
 *       否则站在台阶上就处决不到）。</li>
 *   <li><b>{@value #BOSS_HEALTH_THRESHOLD} 点</b>：最大生命 ≥ 这个值的生物按 boss 处理（处决改成 3 倍攻击力伤害）；
 *       末影龙 / 凋灵无论血量都算 boss。</li>
 * </ul>
 *
 * <p>为什么用「水平面点积」而不是直接比较 yaw：目标可以是任何实体（僵尸的 yaw 由 AI 驱动、
 * 玩家的 yaw 是视角），yaw 的插值滞后会让人明明在背后却判不到；点积用即时位置，更稳。</p>
 */
public final class AssassinRules {

    /** 身后判定的总角度（以目标视线为轴，背后 ±一半）。 */
    public static final double BEHIND_ANGLE_DEGREES = 120.0D;

    /** 处决的最大水平距离（格）。 */
    public static final double EXECUTION_RANGE = 3.0D;

    /** 最大生命 ≥ 这个值即按 boss 处理。 */
    public static final double BOSS_HEALTH_THRESHOLD = 100.0D;

    /** 判定「有没有生物锁定你」的搜索半径（格）。 */
    public static final double DETECT_RADIUS = 32.0D;


    /**
     * 两次处决之间的最小间隔（tick）。
     *
     * <p>Forge 1.20.1 对同一次右键会派发两次 {@code PlayerInteractEvent.EntityInteract}
     * （实测日志里每次处决都打印两行、时间戳差 1ms），所以必须去重；0.4 秒也顺手挡掉连点，
     * 正常连杀两只是打不出 0.4 秒间隔的。</p>
     */
    public static final int EXECUTION_COOLDOWN_TICKS = 8;

    /** 这次右键处决是不是「同一次右键的重复派发」。{@code lastExecutionTick < 0} 表示还没处决过。 */
    public static boolean isDuplicateExecution(long nowTick, long lastExecutionTick) {
        return lastExecutionTick >= 0L && nowTick - lastExecutionTick < EXECUTION_COOLDOWN_TICKS;
    }

    /**
     * 把处决交给「史诗战斗：重生」之后，等多久检查目标是否还活着（tick）。
     *
     * <p>重生的 {@code Execute#executeTarget} 是 void，内部有前置条件（目标挂了 EF patch、
     * 玩家 {@code getEntityState().canBasicAttack()} 为 true），不满足就静默不做。
     * 所以必须兜底：20 tick（1 秒）后目标还活着就自己补一刀，保证「按了处决一定有结果」。
     * 1 秒足够让它的处决动画把伤害结算出来（它会在动画的命中帧结算）。</p>
     */
    public static final int EXECUTION_FALLBACK_TICKS = 20;

    // ------------------------------------------------------------------
    // 暗影天性（第二天赋）：完美闪避攒 1 次机会，侧键消耗它换「一次隐身」
    // ------------------------------------------------------------------

    /** 「暗影天性」同时最多持有几次机会（用户口径：获得「一次」使用机会，用完即消耗）。 */
    public static final int INSTINCT_MAX_CHARGES = 1;

    /**
     * 这一次按侧键要做什么。四种结果互斥、有明确优先级：
     *
     * <ol>
     *   <li>{@link #CLOSE_SHADOW}：常驻影子形态开着 → 只能关掉。
     *       <b>不消耗</b>暗影天性次数；</li>
     *   <li>{@link #USE_INSTINCT}：形态关着、手里还有次数 → 消耗 1 次，进入一次隐身；</li>
     *   <li>{@link #DENY_IN_COMBAT}：没次数且正被锁定 → 拒绝。战斗中不能现开常驻形态，
     *       这正是「暗影天性」存在的理由；</li>
     *   <li>{@link #OPEN_SHADOW}：没次数且没被锁定 → 打开常驻影子形态。</li>
     * </ol>
     *
     * <p>为什么抽成纯函数：这四条一旦写错就会互相覆盖（比如开着形态时按侧键把次数偷走）。
     * selfCheck 逐条钉住，界面/网络层只负责把结果翻译成人话。</p>
     */
    public enum ShadowKeyAction {
        /** 关掉常驻影子形态（不消耗次数）。 */
        CLOSE_SHADOW,
        /** 消耗一次暗影天性，进入一次隐身。 */
        USE_INSTINCT,
        /** 打开常驻影子形态。 */
        OPEN_SHADOW,
        /** 手里没次数、且被生物锁定：拒绝进入影子状态。 */
        DENY_IN_COMBAT
    }

    /**
     * 按侧键该做什么（见 {@link ShadowKeyAction} 的优先级说明）。
     *
     * @param inCombat 当前是否被生物锁定。只影响「没次数时能不能现开常驻形态」：
     *                 被锁定时不允许——战斗里想隐一次，只能靠完美闪避攒下的暗影天性。
     */
    public static ShadowKeyAction resolveShadowKey(boolean shadowForm, int charges, boolean inCombat) {
        if (shadowForm) {
            return ShadowKeyAction.CLOSE_SHADOW;   // 影子形态中：侧键只用于退出，绝不消耗次数
        }
        if (charges > 0) {
            return ShadowKeyAction.USE_INSTINCT;
        }
        if (inCombat) {
            return ShadowKeyAction.DENY_IN_COMBAT;
        }
        return ShadowKeyAction.OPEN_SHADOW;
    }

    /**
     * 刺客的可用武器：主手匕首，且副手「空着」或「也是匕首」。
     *
     * <p>抽成纯函数是让 selfCheck 能钉住四种组合（主手匕首×副手空/匕首/剑、主手非匕首），
     * 免得「副手拿盾也算双持」这类错误溜进正式版。</p>
     */
    public static boolean allowsDaggerLoadout(boolean mainDagger, boolean offHandEmpty, boolean offHandDagger) {
        return mainDagger && (offHandEmpty || offHandDagger);
    }

    /**
     * 一次完美动作该不该算作「刺客的机会」。
     *
     * <p>0.5.5 起刺客的可用武器只有单持 / 双持匕首（{@link #allowsDaggerLoadout}），
     * 而匕首不能格挡——所以刺客路径上<b>只认完美闪避</b>，完美格挡一律不发光影天性的机会。
     * 非刺客、非匕首玩家的完美格挡我们根本不处理（监听器只旁听闪避，不碰格挡），
     * 所以他们的行为与安装本模组之前完全一致。</p>
     *
     * @param isDodge 这次是不是完美闪避（false = 完美格挡）
     */
    public static boolean perfectActionCounts(boolean isDodge) {
        return isDodge;
    }

    /**
     * 侧键此刻能用的次数：没学「暗影天性」时一律 0。
     *
     * <p>为什么要有这一步：次数存在玩家 NBT 里（{@code isekai:shadow_charges}），
     * 而「有没有这个天赋」是技能树里的另一个字段。玩家把「暗影天性」遗忘（退还技能点）之后，
     * 残留的次数不该还能按——否则只学了「暗杀专家」的人也能白捡一次隐身。
     * 抽成纯函数是为了让 selfCheck 能直接钉住（不依赖玩家对象）。</p>
     *
     * @param hasInstinct   是否已学「暗影天性」
     * @param storedCharges 存档里的次数
     */
    public static int effectiveCharges(boolean hasInstinct, int storedCharges) {
        return hasInstinct ? Math.max(0, storedCharges) : 0;
    }

    /**
     * 被生物锁定（进入战斗）时，这一次隐身是否<b>还能扛住</b>。
     *
     * <p>0.5.2 起两种隐身都「扛得住」——因为我们不再靠「被打断」来躲避，
     * 而是在源头把可见度归零（{@code LivingVisibilityMixin}）+ 阻断目标设置（{@code LivingChangeTargetEvent}）。
     * 这个方法保留给「未来想给常驻形态保留代价」时用。</p>
     */
    public static boolean stealthSurvivesWitnessed(boolean instinctActive) {
        return true;
    }


    /** 被敌对锁定后提示的节流间隔（tick），避免刷屏。 */
    public static final int NOTIFY_INTERVAL_TICKS = 60;

    // ------------------------------------------------------------------
    // 瞬影杀（第三个天赋，主动技能）：瞬移到准星目标背后 + 一次攻击力伤害
    // ------------------------------------------------------------------

    /** 瞬影杀的冷却（tick）：8 秒。 */
    public static final int BLINK_COOLDOWN_TICKS = 160;

    /** 准星最大选取距离（格）。 */
    public static final double BLINK_RANGE = 16.0D;

    /** 瞬移到目标背后时，落点与目标的水平距离（格）。 */
    public static final double BLINK_BEHIND_OFFSET = 1.2D;

    /**
     * 准星允许的最大偏角（点积阈值）。
     *
     * <p>0.5 ≈ 60° 锥形：比正前放宽一点，否则移动中的目标几乎选不中；
     * 同时保证「准星方向上」的语义——侧后方的怪不会被瞬影杀抓到。</p>
     */
    public static final double BLINK_CONE_DOT = 0.5D;

    /** 瞬影杀被拒的原因（互斥，按优先级返回）。 */
    public enum BlinkDenial {
        /** 可以用。 */
        NONE,
        /** 没学「瞬影杀」节点。 */
        NOT_LEARNED,
        /** 不在影子状态：瞬影杀的前提是隐身。 */
        NOT_STEALTH,
        /** 冷却中。 */
        COOLDOWN
    }

    /**
     * 这一刻按瞬影杀能不能放。
     *
     * <p>抽纯函数是为了让 selfCheck 四条边界（没学 / 没隐身 / 冷却 / 可用）逐条钉住；
     * 写在 handler 里就只能靠真机试。</p>
     *
     * @param learned   是否学过「瞬影杀」
     * @param stealth   是否处于影子状态（常驻形态或暗影天性那一次）
     * @param readyTick 冷却结束的游戏刻（0 表示从未用过）
     * @param now       当前游戏刻
     */
    public static BlinkDenial blinkDenial(boolean learned, boolean stealth, long readyTick, long now) {
        if (!learned) {
            return BlinkDenial.NOT_LEARNED;
        }
        if (!stealth) {
            return BlinkDenial.NOT_STEALTH;
        }
        return now < readyTick ? BlinkDenial.COOLDOWN : BlinkDenial.NONE;
    }

    /** 目标是否落在准星锥形内。{@code dot} 是「视线」与「视线→目标」的单位向量点积。 */
    public static boolean withinBlinkCone(double dot) {
        return dot >= BLINK_CONE_DOT;
    }

    /**
     * 「侧键4 + 左键」这个组合键归谁处理（客户端按键层用：决定拦不拦这次攻击）。
     *
     * <p>背景：<b>史诗战斗原版「双持匕首 + 侧键 + 左键」就是冲刺攻击</b>，和瞬影杀的键位完全重合。
     * 旧实现无条件取消这次攻击并请求瞬影杀，于是非隐身时按组合键 =
     * 冲刺攻击被吃掉 + 屏幕弹「瞬影杀需要在影子状态中施放」。用户口径：
     * 非隐身让它走冲刺攻击，隐身才拦。</p>
     */
    public enum BlinkComboAction {
        /** 放行：不拦攻击、不发瞬影杀请求，让 Epic Fight 的冲刺攻击正常触发。 */
        PASS_THROUGH,
        /** 拦截：取消这次攻击 + 发送瞬影杀请求。 */
        INTERCEPT
    }

    /**
     * 组合键归属：三个条件同时成立才拦截 —— <b>刺客职业</b> + <b>学过瞬影杀</b> + <b>当前隐身</b>。
     *
     * <p>任何一条不成立就放行：非刺客/没学节点的人按组合键本来就不该被我们碰；
     * 非隐身时放行是为了不抢 Epic Fight 的冲刺攻击。</p>
     *
     * @param assassin  是否刻印了刺客（客户端读 {@code ClientBerserkerData.getOath()}）
     * @param learned   是否学过「瞬影杀」节点（客户端读 {@code ClientSkillTreeData}）
     * @param invisible 当前是否隐身。这是服务端 {@code isStealthActive}（形态开关 / 暗影天性 /
     *                  暗影斗篷）在客户端的镜像——三者最终都会 {@code applyInvisibility}，
     *                  所以「身上有隐身效果」就是它们的共同输出。
     */
    public static BlinkComboAction blinkComboAction(boolean assassin, boolean learned, boolean invisible) {
        return assassin && learned && invisible
                ? BlinkComboAction.INTERCEPT
                : BlinkComboAction.PASS_THROUGH;
    }

    /**
     * 这一次伤害是否足以击杀（用于决定「走处决动画」还是「走普通命中破影」）。
     *
     * <p>边界含等号：伤害正好等于剩余生命也算击杀（原版 {@code hurt} 在 health - amount <= 0 时判定死亡）。
     * 注意这只是<b>下界估算</b>：目标有护甲/抗性时实际伤害会更低，所以
     * 「判为击杀」之后仍要再用 {@code !target.isAlive()} 复核。</p>
     */
    public static boolean isLethal(float currentHealth, float damage) {
        return damage > 0.0F && currentHealth <= damage;
    }

    /** 冷却剩余秒数（向上取整；给提示文案用）。 */
    public static int cooldownSeconds(long remainingTicks) {
        if (remainingTicks <= 0L) {
            return 0;
        }
        return (int) Math.ceil(remainingTicks / 20.0D);
    }

    // ------------------------------------------------------------------
    // 暗影斗篷（第四个天赋，主动技能）：清负面状态 + 立刻隐身
    // ------------------------------------------------------------------

    /** 暗影斗篷的冷却（tick）：120 秒。 */
    public static final int CLOAK_COOLDOWN_TICKS = 2400;

    /** 暗影斗篷被拒的原因。 */
    public enum CloakDenial {
        /** 可以用。 */
        NONE,
        /** 没学「暗影斗篷」节点。 */
        NOT_LEARNED,
        /** 冷却中。 */
        COOLDOWN
    }

    /**
     * 这一刻按暗影斗篷能不能放。
     *
     * <p>它不要求处于影子状态（本来就是用来「从战斗里脱身」的），只检查节点与冷却。</p>
     */
    public static CloakDenial cloakDenial(boolean learned, long readyTick, long now) {
        if (!learned) {
            return CloakDenial.NOT_LEARNED;
        }
        return now < readyTick ? CloakDenial.COOLDOWN : CloakDenial.NONE;
    }

    // ------------------------------------------------------------------
    // 死兆（第五个天赋，主动标记）：处决叠易伤 + 减斗篷冷却
    // ------------------------------------------------------------------

    /** 死兆标记的持续时间（tick）：30 秒。 */
    public static final int OMEN_MARK_TICKS = 600;

    /**
     * 死兆的冷却（tick）：60 秒。
     *
     * <p><b>从标记结束（自然过期或被取消）那一刻开始计时</b>，不是从施放开始算——
     * 所以一轮完整周期是「30 秒标记 + 60 秒冷却 = 90 秒」。</p>
     */
    public static final int OMEN_COOLDOWN_TICKS = 1200;

    /** 每层易伤提供的伤害放大（0.5 = +50%）。 */
    public static final double OMEN_VULNERABILITY_PER_STACK = 0.5D;

    /** 易伤层数上限。 */
    public static final int OMEN_MAX_STACKS = 5;

    /** 对标记目标每完成一次处决，暗影斗篷冷却减少的 tick 数：5 秒。 */
    public static final int OMEN_CLOAK_CD_REDUCTION_TICKS = 100;

    /**
     * 死兆标记是否仍然有效。
     *
     * @param markEntityId 标记时的目标实体 id
     * @param targetEntityId 当前处决目标的实体 id
     * @param expireTick 标记到期刻
     * @param now 当前游戏刻
     */
    public static boolean omenMatches(int markEntityId, int targetEntityId, long expireTick, long now) {
        return markEntityId == targetEntityId && now <= expireTick;
    }

    /** 死兆此刻的状态。 */
    public enum OmenState {
        /** 没有标记、也不在冷却：可以施放。 */
        READY,
        /** 正在标记中（不可再标别的目标）。 */
        MARKED,
        /** 标记已结束，冷却计时中。 */
        COOLDOWN
    }

    /**
     * 死兆状态判定。
     *
     * @param hasMark     是否还有一条标记记录（取消标记后记录仍在，只是已经过期，用来承载冷却）
     * @param targetValid 记录指向的目标是否仍在同维度且存活；<b>目标没了就等于标记失效</b>，
     *                    必须回到 READY——否则「僵尸被处决后换焰魔」会一直卡在「仍在标记中」
     * @param expireTick  标记到期刻
     * @param cooldownEnd 冷却结束刻 = 标记结束刻 + {@link #OMEN_COOLDOWN_TICKS}
     * @param now         当前游戏刻
     */
    public static OmenState omenState(boolean hasMark, boolean targetValid,
                                      long expireTick, long cooldownEnd, long now) {
        if (!hasMark) {
            return OmenState.READY;
        }
        if (!targetValid) {
            return OmenState.READY;   // 目标已死/已移除：标记失效，直接可重新施放
        }
        if (now <= expireTick) {
            return OmenState.MARKED;
        }
        return now < cooldownEnd ? OmenState.COOLDOWN : OmenState.READY;
    }

    /**
     * 目标身上的易伤倍率：{@code 1 + 0.5 * stacks}（加算）。
     *
     * <p>用加算而不是 1.5^stacks：5 层时分别是 3.5× 与 7.6×，后者会让首领战变成秒杀；
     * 加算更容易和别的模组的伤害倍率叠加时不失控。</p>
     */
    public static double omenVulnerability(int stacks) {
        if (stacks <= 0) {
            return 1.0D;
        }
        return 1.0D + OMEN_VULNERABILITY_PER_STACK * Math.min(stacks, OMEN_MAX_STACKS);
    }

    private AssassinRules() {
    }

    /**
     * 玩家是否在目标背后（水平面）。
     *
     * @param dx        目标→玩家的 X 分量
     * @param dz        目标→玩家的 Z 分量
     * @param lookX     目标视线 X 分量
     * @param lookZ     目标视线 Z 分量
     * @param distance  目标→玩家的水平距离
     */
    public static boolean isBehind(double dx, double dz, double lookX, double lookZ, double distance) {
        if (distance < 1.0E-4D || distance > EXECUTION_RANGE) {
            return false;
        }
        double dirLen = Math.sqrt(dx * dx + dz * dz);
        double lookLen = Math.sqrt(lookX * lookX + lookZ * lookZ);
        if (dirLen < 1.0E-6D || lookLen < 1.0E-6D) {
            return false;
        }
        double dot = (dx * lookX + dz * lookZ) / (dirLen * lookLen);
        double halfAngleRadians = Math.toRadians(BEHIND_ANGLE_DEGREES / 2.0D);
        return dot < -Math.cos(halfAngleRadians);
    }

    /** 距离是否够得着处决。 */
    public static boolean withinExecutionRange(double distance) {
        return distance >= 0.0D && distance <= EXECUTION_RANGE;
    }

    /** 最大生命是否达到 boss 阈值（末影龙/凋灵由调用方另外判）。 */
    public static boolean isBossByHealth(float maxHealth) {
        return maxHealth >= BOSS_HEALTH_THRESHOLD;
    }

    /** 处决 boss 时的伤害：攻击力 × 倍率。 */
    public static float bossExecutionDamage(float attackDamage) {
        return (float) ((double) attackDamage * SkillEffects.ASSASSIN_EXECUTION_DAMAGE_MULTIPLIER);
    }

    // ------------------------------------------------------------------
    // 灾兆群袭（死兆的互斥分支，0.5.14）：非 boss 处决改成群伤
    // ------------------------------------------------------------------

    /** 飞刀的搜索半径（格）：以玩家为中心，球形范围。 */
    public static final double CALAMITY_RADIUS = 5.0D;

    /**
     * 飞刀命中后等多久验证「瞬影杀那一刀到底死没死」（tick）。
     *
     * <p>瞬影杀的击杀分支改投飞刀后，「击杀 → 冷却清零」不能再用预判（lethal 只是下界估算），
     * 得等飞刀真的打到。飞刀最长存活 {@code ThrownDagger.MAX_LIFE_TICKS}=20 tick，
     * 所以验证窗口取同一个数：窗口内目标死了就刷新冷却，没死就按普通冷却走。</p>
     */
    public static final int CALAMITY_WATCH_TICKS = 20;

    /** 每把飞刀的伤害：攻击力 × 2（倍率常量在 {@link SkillEffects}）。 */
    public static float calamityDamage(float attackDamage) {
        return (float) ((double) attackDamage * SkillEffects.ASSASSIN_CALAMITY_DAMAGE_MULTIPLIER);
    }

    /**
     * 一次「处决类击杀」最终走哪条路。
     *
     * <p><b>右键处决</b>、<b>瞬影杀击杀</b>、<b>排队中的瞬影杀处决</b>共用这一份判定，
     * 不各写一遍 if——否则「瞬影杀忘了改」或「几条路对 boss 处理不一致」这类分叉迟早出现。</p>
     */
    public enum ExecutionRoute {
        /** 原处决：交给「史诗战斗：重生」播 {@code *_EXECUTE}，普通生物处决致死。 */
        EXECUTE,
        /** 灾兆群袭：不处决，改向 5 格内的敌对单位各投一把飞刀。 */
        CALAMITY_SWARM
    }

    /**
     * 处决路线：学过灾兆群袭 → <b>本流派的所有处决</b>都换成飞刀（不分 boss）。
     *
     * <p>0.5.17 起不再按 boss 区分：用户口径「灾兆群袭下右键 boss 也应为丢飞刀」。
     * 没学时行为与旧版完全一致（普通生物处决、boss 攻击力 ×3 + 玩家侧处决动作）。</p>
     *
     * <p>⚠ 这里只管<b>本模组发起</b>的处决；「史诗战斗：重生」自己因招架 / 耐力条清空触发的处决
     * 不经过本方法，永远不受影响。</p>
     */
    public static ExecutionRoute executionRoute(boolean learnedCalamity) {
        return learnedCalamity ? ExecutionRoute.CALAMITY_SWARM : ExecutionRoute.EXECUTE;
    }

    /** 这次处决是否该走飞刀群袭（{@link #executionRoute(boolean)} 的布尔写法）。 */
    public static boolean calamityBranchActive(boolean learnedCalamity) {
        return executionRoute(learnedCalamity) == ExecutionRoute.CALAMITY_SWARM;
    }

    /**
     * 灾兆群袭 / 瞬影杀 / 右键处决 都不该伤到「友善单位」。
     *
     * <p>用户口径：「宠物、队友这种友善单位不造成伤害」。判据（命中任意一条就不打）：</p>
     * <ol>
     *   <li>{@code self}：施法者本人；</li>
     *   <li>{@code player}：其他玩家（队友）；</li>
     *   <li>{@code owned}：有主人/被驯服的生物（狼、猫、马……）；</li>
     *   <li>{@code hostile == false}：不是敌对生物——动物、村民、水生生物一律当友善。</li>
     * </ol>
     *
     * <p>「敌对」由调用方按 MC 的口径算：{@code monster.Enemy} 标记接口，或
     * {@code MobCategory.MONSTER}。抽成纯函数是为了让 selfCheck 能把五种组合逐条钉住
     * （自己 / 队友 / 宠物 / 非敌对 / 敌对）。</p>
     */
    public static boolean isCalamityVictim(boolean self, boolean player, boolean owned, boolean hostile) {
        return !self && !player && !owned && hostile;
    }

    /** 目标是否落在飞刀的 5 格范围内（球形距离，含边界）。 */
    public static boolean withinCalamityRadius(double distance) {
        return distance >= 0.0D && distance <= CALAMITY_RADIUS;
    }

    // ------------------------------------------------------------------
    // 极限切割（第七天赋）：显形处决 + 0.7 秒招架窗口
    // ------------------------------------------------------------------

    /**
     * 招架窗口：处决动作开始后的 0.7 秒（秒 × 20 tick/秒 = 14 tick，见
     * {@code PerfectBlockWindow#secondsToTicks} 的四舍五入口径）。
     *
     * <p>0.7 × 20 = 14.0，正好整除，不存在取整歧义。</p>
     */
    public static final int EXTREME_SLASH_PARRY_WINDOW_TICKS = 14;

    /**
     * 完美招架窗口：处决动作开始后的 0.4 秒（8 tick）。
     *
     * <p>与「完美格挡组」默认的 0.4 秒判定窗口同一个数——完美招架这件事本身由它判定，
     * 这里只是把它的事件映射回「处决动作开始后第几 tick」，两边的 0.4 秒必须是同一个值。</p>
     */
    public static final int EXTREME_SLASH_PERFECT_WINDOW_TICKS = 8;

    /**
     * 显形处决的冷却（tick）：10 秒。
     *
     * <p>这是「勉强可以打出一次处决」的具体限制方式：<b>用一次就要等 10 秒</b>，
     * 期间右键回到普通交互；完美招架进入隐身以后，后续处决走既有隐身链路（不受这条冷却影响）。
     * 选绝对刻而不是「每次进显形重置」，是因为后者会被「快速开关影子形态」刷成无限处决。</p>
     */
    public static final int EXTREME_SLASH_COOLDOWN_TICKS = 200;

    /**
     * 处决动作开始后多久结算伤害（tick）：1.5 秒。
     *
     * <p>用户口径是「动画结束后再造成伤害」，重生的匕首处决动画约 1.4 秒（28 tick），
     * 取 30 tick 留一点余量，保证结算时动画已经放完；也保证 0.7 秒的招架窗口一定先关闭。</p>
     */
    public static final int EXTREME_SLASH_SETTLE_TICKS = 30;

    /** 显形处决这一次最终的判定结果。枚举顺序即强弱顺序（{@link #betterOf} 依赖它）。 */
    public enum ExtremeSlashOutcome {
        /** 超过 0.7 秒仍未招架：只结算半额处决伤害。 */
        HALF,
        /** 0.7 秒内招架成功：打出正常处决伤害（不隐身）。 */
        PARRY,
        /** 0.4 秒内完美招架：正常处决伤害 + 进入隐身。 */
        PERFECT
    }

    /**
     * 在「处决动作开始后第 {@code elapsedTicks} tick」发生的一次招架，属于哪一档。
     *
     * <p>边界口径（与「完美格挡组」的 {@code isWithinWindow} 一致：<b>两端都含</b>）：</p>
     * <ul>
     *   <li>{@code elapsed < 0}：窗口还没开始（理论上不会发生）→ 半额；</li>
     *   <li>{@code elapsed ≤ 8} 且这一次被「完美格挡组」判成完美 → {@link ExtremeSlashOutcome#PERFECT}；</li>
     *   <li>{@code elapsed ≤ 14}：招架成功 → {@link ExtremeSlashOutcome#PARRY}
     *       （<b>0.4–0.7 秒区间归「招架成功」，只给全额、不给隐身</b>；另外「0.4 秒内进入招架姿态
     *       但没被判成完美」也算这一档，因为隐身必须由完美判定给出）；</li>
     *   <li>{@code elapsed > 14}：超过 0.7 秒 → {@link ExtremeSlashOutcome#HALF}。</li>
     * </ul>
     *
     * @param elapsedTicks 处决动作开始到这次招架经过的 tick 数
     * @param perfect      这一次是否被「完美格挡组」判成完美招架 / 完美闪避
     */
    public static ExtremeSlashOutcome extremeSlashOutcome(int elapsedTicks, boolean perfect) {
        if (elapsedTicks < 0 || elapsedTicks > EXTREME_SLASH_PARRY_WINDOW_TICKS) {
            return ExtremeSlashOutcome.HALF;
        }
        if (perfect && elapsedTicks <= EXTREME_SLASH_PERFECT_WINDOW_TICKS) {
            return ExtremeSlashOutcome.PERFECT;
        }
        return ExtremeSlashOutcome.PARRY;
    }

    /** 两次判定里取更强的那一档（HALF < PARRY < PERFECT）。 */
    public static ExtremeSlashOutcome betterOf(ExtremeSlashOutcome current, ExtremeSlashOutcome candidate) {
        if (current == null) {
            return candidate;
        }
        if (candidate == null) {
            return current;
        }
        return candidate.ordinal() > current.ordinal() ? candidate : current;
    }

    /** 这一次显形处决打多少伤害：未招架 = 半额，招架成功 / 完美 = 正常处决。 */
    public static float extremeSlashDamage(float attackDamage, ExtremeSlashOutcome outcome) {
        double multiplier = outcome == ExtremeSlashOutcome.HALF
                ? SkillEffects.ASSASSIN_EXTREME_SLASH_HALF_DAMAGE_MULTIPLIER
                : SkillEffects.ASSASSIN_EXTREME_SLASH_DAMAGE_MULTIPLIER;
        return (float) ((double) attackDamage * multiplier);
    }

    /**
     * 学了灾兆群袭时，每把飞刀的伤害。
     *
     * <p>「沿用灾兆群袭的投掷飞刀造成伤害」→ 正常值就是灾兆自己的 {@code 攻击力 × 2}；
     * 未招架时同样打<b>一半</b>（{@code 攻击力 × 1}）。这两个数都从灾兆倍率推出来，
     * 不另写 1.0 / 2.0 的魔数。</p>
     */
    public static float extremeSlashCalamityDamage(float attackDamage, ExtremeSlashOutcome outcome) {
        double multiplier = outcome == ExtremeSlashOutcome.HALF
                ? SkillEffects.ASSASSIN_CALAMITY_DAMAGE_MULTIPLIER / 2.0D
                : SkillEffects.ASSASSIN_CALAMITY_DAMAGE_MULTIPLIER;
        return (float) ((double) attackDamage * multiplier);
    }

    /** 显形处决被拒的原因。 */
    public enum ExtremeSlashDenial {
        /** 可以用。 */
        NONE,
        /** 没学「极限切割」。 */
        NOT_LEARNED,
        /** 当前在影子状态（隐身）：显形限定技能不适用，走既有处决链路。 */
        NOT_VISIBLE,
        /** 冷却中。 */
        COOLDOWN
    }

    /**
     * 这一刻能不能打显形处决。
     *
     * <p>抽纯函数是为了让 selfCheck 四种结果（没学 / 在隐身 / 冷却 / 可用）逐条钉住；
     * 判定顺序与其它技能一致：学没学 → 状态对不对 → 冷却。</p>
     *
     * @param learned   是否学过「极限切割」
     * @param stealth   当前是否处于影子状态（常驻形态 / 暗影天性 / 暗影斗篷）
     * @param readyTick 冷却结束的游戏刻（0 = 从未用过）
     * @param now       当前游戏刻
     */
    public static ExtremeSlashDenial extremeSlashDenial(boolean learned, boolean stealth,
                                                       long readyTick, long now) {
        if (!learned) {
            return ExtremeSlashDenial.NOT_LEARNED;
        }
        if (stealth) {
            return ExtremeSlashDenial.NOT_VISIBLE;
        }
        return now < readyTick ? ExtremeSlashDenial.COOLDOWN : ExtremeSlashDenial.NONE;
    }

    // ------------------------------------------------------------------
    // 极限切割的组合键：「鼠标侧键4 + 右键」
    // ------------------------------------------------------------------

    /**
     * 「侧键4 + 右键」这一次该不该由极限切割接管（客户端用）。
     *
     * <p>与瞬影杀的 {@link #blinkComboAction} 同一条纪律：<b>只有满足全部条件才拦</b>，
     * 其余情况一律放行，让右键继续走原版交互（开箱、喂食、交易、放方块）。</p>
     */
    public enum ExtremeSlashComboAction {
        /** 放行：不拦右键、不发请求。 */
        PASS_THROUGH,
        /** 拦截：取消这次右键交互 + 发极限切割请求。 */
        INTERCEPT
    }

    /**
     * 组合键归属：<b>刺客</b> + <b>学过极限切割</b> + <b>当前显形</b> 三者同时成立才拦截。
     *
     * <p>为什么要求显形：这个技能本身就是「显形状态下勉强打一次处决」；隐身时的右键处决走
     * 既有的 {@code performExecution}，不该被组合键抢走。客户端用「身上有隐身效果」当显形判据，
     * 与瞬影杀组合键的判据同源（服务端 {@code isStealthActive} 的最终输出就是隐身效果）。</p>
     *
     * @param assassin  是否刻印了刺客（客户端读 {@code ClientBerserkerData.getOath()}）
     * @param learned   是否学过「极限切割」（客户端读 {@code ClientSkillTreeData}）
     * @param invisible 当前是否处于隐身效果（显形的反面）
     */
    public static ExtremeSlashComboAction extremeSlashComboAction(boolean assassin, boolean learned,
                                                                 boolean invisible) {
        return assassin && learned && !invisible
                ? ExtremeSlashComboAction.INTERCEPT
                : ExtremeSlashComboAction.PASS_THROUGH;
    }
}
