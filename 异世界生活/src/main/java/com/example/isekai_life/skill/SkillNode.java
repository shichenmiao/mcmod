package com.example.isekai_life.skill;

import com.example.isekai_life.oath.BloodOath;

/**
 * 技能树节点目录。
 *
 * <h2>一棵树长什么样</h2>
 * 每个职业一棵树，节点用「列 + 行」表示位置，用 {@link #requiredId()} 表示前置、用
 * {@link #exclusiveGroup()} 表示互斥组。界面只负责把这些数字画成连线，规则判断全在
 * {@link SkillTreeRules}（纯逻辑、零 MC 依赖、可被 selfCheck 直接跑）。
 *
 * <pre>
 * 狂战士（11 个节点，两条平行流派）：
 *   承伤流（护甲换血）：
 *     [1,0] 血之淬炼 ─── [2,0] 痛觉盛宴
 *   [0,1] 无惧痛苦（根）
 *     [1,2] 铁皮     ─── [2,2] 二次呼吸
 *
 *   血魔流（吸血）：
 *   [0,3] 血魔之怒（并列根）─ [1,3] 鲜血代偿 ─ [2,3] 猩红残影
 *          ─ [3,3] 血之狂宴 ─ [4,3] 血液沸腾 ─ [5,3] 生命养料
 *
 *   两排完全分开：承伤流占 row 0-2，血魔流整排落在 row 3，
 *   连线不会穿过对方节点（0.5.29 从「血魔之怒 [0,2] / 鲜血代偿 [1,1]」改过来，
 *   原来 [1,1] 夹在血之淬炼与铁皮中间，那条前置线斜穿过去看着像两棵树缠在一起）。
 *
 *   互斥组 "berserker_path"：血之淬炼 与 铁皮 只能选一条；
 *   互斥组 "berserker_root"：无惧痛苦 与 血魔之怒 只能选一个。
 *   选了血魔之怒 → 无惧痛苦永久不可学 → 它的整条分支（血之淬炼/铁皮/两个终端）也全部不可学。
 *
 *   ⚠ row 3 在树视口（下边界 y=200）之外，所以要往下拖才能看到血魔流——
 *   这是故意的：视口高度只有 174px，放不下 4 行 60px 的格子。
 * </pre>
 *
 * <h2>剑士 / 牧师 / 游侠（当前版本起各有一个流派根）</h2>
 * <pre>
 *   剑士： [0,1] 盾卫流派 ── [1,1] 盾牌反击      （同排平行，前置关系但不互斥）
 *   游侠： [0,0] 极限流派                          （与迅捷流派互斥）
 *          [0,2] 迅捷流派
 *   牧师： [0,0] 治愈流派                          （与伤害流派互斥）
 *          [0,2] 伤害流派
 *   魔法师：[0,1] 魔符铭刻 ── [1,1] 定位魔符      （根 + 每个魔符一格，右向延伸）
 * </pre>
 * 三个职业此前是「筹备中」：可见但没有任何机制。本版给它们各补了首个流派节点，
 * 所以 {@code BloodOath} 里对应的 {@code available} 已经打开——否则节点存在却刻印不了。
 *
 * <h2>约定</h2>
 * <ul>
 *   <li>{@code id} 同时是翻译键后缀（{@code isekai.skill.<id>}）与贴图文件名后缀
 *       （{@code textures/gui/skill_<id>.png}），自检会逐条核对资源存在；</li>
 *   <li>新节点只能追加在末尾（学习记录存的是 id 字符串，不用 ordinal，追加是安全的）；</li>
 *   <li>每个非空树必须有且只有一个根（{@code requiredId == null}），就是「护甲换血」那个被动。</li>
 * </ul>
 */
public enum SkillNode {

    /** 根节点：狂战士的「护甲换血」，效果与 1.0 完全一致。 */
    UNBREAKABLE("unbreakable", BloodOath.BERSERKER, 1, null, "berserker_root", 0, 1),

    /** 互斥分支 A：单次回填上限 +5 个百分点。 */
    BLOOD_TEMPERING("blood_tempering", BloodOath.BERSERKER, 1, "unbreakable", "berserker_path", 1, 0),

    /** 互斥分支 B：池上限 +10%。 */
    IRONHIDE("ironhide", BloodOath.BERSERKER, 1, "unbreakable", "berserker_path", 1, 2),

    /** A 线终端：回填系数 +10%（需要血之淬炼）。 */
    PAIN_FEAST("pain_feast", BloodOath.BERSERKER, 1, "blood_tempering", null, 2, 0),

    /** B 线终端：池上限再 +10%（需要铁皮，与铁皮叠乘）。 */
    SECOND_WIND("second_wind", BloodOath.BERSERKER, 1, "ironhide", null, 2, 2),

    /**
     * 并列根（分支天赋）：与「无惧痛苦」互斥的另一种形态。
     *
     * <p>护甲只发挥 40% 的效率（不换血），造成伤害转化生命值。放在 [0,3]：
     * 与「无惧痛苦」同在 col 0（并列的两个起点），但整排下移，让血魔流自成一行。</p>
     *
     * <p>互斥组 {@code berserker_root} 与「无惧痛苦」相同，所以两者只能选一个——
     * 选了它之后「血之淬炼 / 铁皮」因为前置缺失而全部不可学（这是有意的联动，不是遗漏）。</p>
     */
    BLOOD_DEMON_WRATH("blood_demon_wrath", BloodOath.BERSERKER, 1, null, "berserker_root", 0, 3),

    /**
     * 刺客的第一个天赋：暗杀专家。
     *
     * <p>刺客技能树的根节点，坐标 (0,1)。效果：护甲效率 20%、影子形态隐身且不被生物锁定、
     * 潜行移速 +50%、身后右键处决（对 boss 改为攻击力 3 倍伤害）。</p>
     */
    ASSASSINATION_EXPERT("assassination_expert", BloodOath.ASSASSIN, 1, null, "assassin_root", 0, 1),

    /**
     * 刺客的第二个天赋：暗影天性（0.5.0 新增）。
     *
     * <p>完美闪避（由附属模组「PerfectBlock」判定）后获得 <b>1 次</b>使用机会；战斗中再按一次
     * 鼠标侧键就消耗它、立刻进入一次限时隐身（{@code AssassinRules.INSTINCT_DURATION_TICKS}）。
     * 机会同时最多 1 次，不叠加。</p>
     *
     * <p>前置是「暗杀专家」：它给的那套隐身/护甲/处决是暗影天性的地基（复用同一份实现，
     * 不另起一套隐身状态）。坐标 (1,1) 放在暗杀专家正右方，视觉上是一条直线。</p>
     */
    SHADOW_INSTINCT("shadow_instinct", BloodOath.ASSASSIN, 1, "assassination_expert", null, 1, 1),

    /**
     * 刺客的第三个天赋：瞬影杀（0.5.6 新增，主动技能）。
     *
     * <p>影子状态下按 V：把玩家瞬移到准星目标的背后，造成一次等同于攻击力的伤害。
     * 若这次伤害击杀目标 → 触发处决表现、<b>不破除隐身</b>、冷却立刻清零（可以接着用）；
     * 未击杀 → 走既有的「造成伤害致影子状态破除」路径，进入冷却。</p>
     *
     * <p>前置是「暗影天性」：它保证战斗中也能隐一次，而瞬影杀要求处于隐身状态。
     * 坐标 (2,1) 接在暗影天性正右方，三个节点排成一条直线。</p>
     */
    BLINK_STRIKE("blink_strike", BloodOath.ASSASSIN, 1, "shadow_instinct", null, 2, 1),

    /**
     * 刺客的第四个天赋：暗影斗篷（0.5.8 新增，主动技能）。
     *
     * <p>按 V：清除身上所有负面状态并立刻进入隐身（直接开启常驻影子形态，复用既有隐身实现），
     * 冷却 120 秒。与瞬影杀的区别：瞬影杀是进攻手段（侧键4 + 左键），斗篷是脱身/清状态手段。</p>
     *
     * <p>前置是「瞬影杀」：保持四个节点一条直线，也符合「先会打、再会跑」的成长顺序。</p>
     */
    SHADOW_CLOAK("shadow_cloak", BloodOath.ASSASSIN, 1, "blink_strike", null, 3, 1),

    /**
     * 刺客的第五个天赋：死兆（0.5.10 新增，主动标记）。
     *
     * <p>按鼠标侧键5 标记准星目标；此后每对它完成一次处决，都会给它叠一层易伤
     * （伤害放大 50%），并减少暗影斗篷 5 秒冷却。</p>
     *
     * <p>前置是「暗影斗篷」：斗篷的冷却减免是死兆的收益之一，两个技能在数值上互相咬合。</p>
     *
     * <p>0.5.14 起与「灾兆群袭」同属互斥组 {@code assassin_execution}：两者都在改「处决打出去之后
     * 发生什么」，一个是给目标叠易伤继续处决，一个是干脆放弃处决改群伤，语义上必须二选一。</p>
     */
    DEATH_OMEN("death_omen", BloodOath.ASSASSIN, 1, "shadow_cloak", "assassin_execution", 4, 1),

    /**
     * 刺客的第六个天赋：灾兆群袭（0.5.14 新增）——「死兆」的互斥分支。
     *
     * <p>学会后<b>对非 boss 的处决不再处决</b>，改为向周围 5 格内的所有单位各投掷一把飞刀，
     * 每把造成攻击力 2 倍伤害；对 boss 的处决保持原样（攻击力 3 倍、不处决）。
     * 飞刀外观直接用手持匕首的物品模型/贴图，所以「不同匕首 → 不同飞刀」不需要映射表。</p>
     *
     * <p>前置与死兆完全相同（暗影斗篷），坐标 (4,2)：死兆正下方，同列不同行，
     * 两者在互斥组 {@code assassin_execution} 里二选一。</p>
     */
    CALAMITY_SWARM("calamity_swarm", BloodOath.ASSASSIN, 1, "shadow_cloak", "assassin_execution", 4, 2),

    /**
     * 刺客的第七个天赋：极限切割（显形处决）。
     *
     * <p>显形（没有影子形态 / 暗影天性隐身）时也能<b>勉强</b>打出处决：动作沿用 boss 处决那套
     * 「只给玩家播」的直接播放动画（不新建动画、不由第三方结算伤害），随后自己结算。</p>
     *
     * <ul>
     *   <li>默认只有<b>半额</b>处决伤害（{@code 攻击力 × 1.5}）；</li>
     *   <li>动作开始后 <b>0.7 秒</b>内招架成功 → 升到正常处决伤害（{@code 攻击力 × 3}）；</li>
     *   <li><b>0.4 秒</b>内完美招架（判定沿用「完美格挡组」的公开事件）→ 正常伤害 + 进入隐身；</li>
     *   <li>学了灾兆群袭时：动画结束后沿用它那套投掷飞刀，半额 = 每把 {@code 攻击力 × 1}，
     *       招架成功/完美 = 每把 {@code 攻击力 × 2}。</li>
     * </ul>
     *
     * <p><b>位置与前置（0.5.26 修正）</b>：放在死兆 / 灾兆群袭<b>之后</b>——坐标 (5,1)，与死兆同排、
     * 在它右侧；前置是<b>「死兆 或 灾兆群袭」二选一</b>（{@link #alternateRequiredId()}）。
     * 用户口径是「选择死兆和选择灾兆群袭均可学习」，所以不能只挂其中一个当硬前置，
     * 也不能进互斥组。两条连线在界面上都画出来。</p>
     */
    EXTREME_SLASH("extreme_slash", BloodOath.ASSASSIN, 1, "death_omen", null, 5, 1, "calamity_swarm"),

    /**
     * 狂战士 · 血魔流派的第一层天赋：鲜血代偿。
     *
     * <p>效果：血魔之怒的吸血（造成伤害转化生命值）随<b>已损失生命</b>提高——
     * 满血 ×1.0，半血 ×1.5，残血 ×2.0（{@link SkillEffects#bloodCompensationMultiplier}）。
     * 定位是「越危险越能续命」，把血魔之怒从固定比例吸血变成一条「残血收益曲线」。</p>
     *
     * <p><b>坐标 (1,3)</b>：与血魔之怒同排、紧邻右侧，血魔流整排落在 row 3，
     * 与承伤流（row 0-2）完全分开，前置连线不会斜穿别人的节点。</p>
     *
     * <p><b>为什么不进互斥组</b>：它只在血魔之怒形态下有意义（前置就是血魔之怒），
     * 学不到血魔之怒的人天然学不了它，不需要再叠一层互斥。</p>
     */
    BLOOD_COMPENSATION("blood_compensation", BloodOath.BERSERKER, 1, "blood_demon_wrath", null, 1, 3),

    /**
     * 狂战士 · 血魔流派的第二层天赋：猩红残影（血盾）。
     *
     * <p>效果：满血时继续吸血，<b>溢出的治疗量</b>转为「血盾」，
     * 上限 = 最大生命的 {@value SkillEffects#CRIMSON_SHIELD_CAP_RATIO}（30%）。
     * 血盾由原版 {@code absorption} 承载：受伤时引擎会先扣盾再扣血，血条上显示为金色心。</p>
     *
     * <p><b>为什么用 absorption 而不是新开一个字段</b>：absorption 本来就是「先于生命被扣除的临时血量」，
     * 与血盾语义一致；它是 {@code SynchedEntityData}，客户端自动同步、原版血条自动画，
     * 不用自己写同步包和 HUD。代价是重登不保留（临时盾，战斗内有效即可）。</p>
     *
     * <p><b>坐标 (2,3)</b>：接在鲜血代偿右侧，血魔流第三格。</p>
     */
    CRIMSON_AFTERIMAGE("crimson_afterimage", BloodOath.BERSERKER, 1, "blood_compensation", null, 2, 3),

    /**
     * 狂战士 · 血魔流派的第三层天赋：血之狂宴（主动，V 键）。
     *
     * <p>施放后 10 秒内，每 1 秒对 5 格内所有生物造成 2 点魔法伤害，
     * 并把「实际伤害 × 50% × 鲜血代偿倍率」转成自身治疗（溢出再走猩红残影转盾）。
     * 三件套合成一个循环：狂宴持续吸血 → 残血倍率抬升 → 满血溢出转盾。</p>
     *
     * <p><b>坐标 (3,3)</b>：血魔流第四格，整排仍在 row 3，与承伤流（row 0-2）平行不交错。</p>
     */
    BLOOD_FEAST("blood_feast", BloodOath.BERSERKER, 1, "crimson_afterimage", null, 3, 3),

    /**
     * 狂战士 · 血魔流派的第四层天赋：血液沸腾（主动，鼠标侧键4）。
     *
     * <p>开启后 30 秒内，<b>所有吸血都不再回复生命</b>，而是等量转成<b>真实伤害</b>，
     * 打给「这一次吸血对应的那个目标」（来源已死亡则跳过）。真实伤害绕过护甲与抗性。
     * 冷却 60 秒，且<b>从状态结束后才开始计时</b>——状态期间冷却不推进。</p>
     *
     * <p><b>为什么吸血量按「原始值」而不是「实际回复量」</b>：如果按实际回复量，满血时回复 0、
     * 技能在满血时完全失效，与「开 30 秒爆发」的定位矛盾。按原始值则满血也能把吸血全部转成伤害，
     * 与猩红残影「满血溢出转盾」是同一个设计口径（都承认满血也有产出）。</p>
     *
     * <p><b>坐标 (4,3)</b>：血魔流第五格，row 3 不变，与承伤流仍平行。</p>
     */
    BLOOD_BOILING("blood_boiling", BloodOath.BERSERKER, 1, "blood_feast", "berserker_blood_branch", 4, 3),

    /**
     * 狂战士 · 血魔流派的第五层天赋：生命养料（被动）。
     *
     * <p>效果：<b>血液沸腾期间</b>每击杀一个生物，恢复自身最大生命的 {@value SkillEffects#LIFE_NOURISHMENT_HEAL_RATIO}
     * （20 点血条 → 每次击杀回 1 点）。与沸腾是配套关系：沸腾把吸血转成伤害，这条把「击杀」
     * 变成另一条回复渠道，让 30 秒爆发期不至于只剩输出、完全不回血。</p>
     *
     * <p><b>为什么只认「击杀者是自己」</b>：判定挂在 {@code LivingDeathEvent} 上，
     * 直接读 {@code source.getEntity()}。若最后一下是摔落 / 岩浆 / 别的生物，击杀者不是玩家，
     * 不给治疗——这就是「你击杀了生物」的字面口径。</p>
     *
     * <p><b>坐标 (5,3)</b>：血魔流第六格，row 3 不变，前置是「血液沸腾」，
     * 与承伤流（row 0-2）依旧平行不交错。</p>
     */
    LIFE_NOURISHMENT("life_nourishment", BloodOath.BERSERKER, 1, "blood_boiling", null, 5, 3),

    // ------------------------------------------------------------------
    // 本版：游侠 / 牧师 / 剑士的首个流派节点
    //
    // 三个职业的树都是「并列根」形态：每个流派自己就是根，互相之间用互斥组二选一。
    // 放 (0,0) 与 (0,2)：同列不同行，界面上上下并列、各自一条独立起点，
    // 不会出现「点了 A 才解锁 B」这种假前置（流派之间是平级取舍，不是成长链）。
    // ------------------------------------------------------------------

    /**
     * 游侠 · 极限流派（并列根，互斥组 {@code ranger_school}）。
     *
     * <p>用护甲与生存换输出：护甲效率 0（不享受护甲加成）、受到伤害 ×2、造成伤害 +100%；
     * 闪避后再叠一层限时增伤（普通 ×1.5 / 完美 ×2）。数值见 {@link RangerEffects}。</p>
     */
    RANGER_EXTREME("ranger_extreme", BloodOath.RANGER, 1, null, "ranger_school", 0, 0),

    /**
     * 游侠 · 迅捷流派（并列根，互斥组 {@code ranger_school}）。
     *
     * <p>护甲只发挥 60%；闪避与完美闪避的判定窗口翻倍；普通闪避后下次射击多 1 箭、
     * 完美闪避多 2 箭。与极限流派互斥。</p>
     */
    RANGER_SWIFT("ranger_swift", BloodOath.RANGER, 1, null, "ranger_school", 0, 2),

    /**
     * 牧师 · 治愈流派（并列根，互斥组 {@code priest_school}）。
     *
     * <p>治疗法术效力 +50%、伤害法术伤害 -80%。「法术」的口径以「新生魔艺」为准，
     * 见 {@code PriestEffects} 与 {@code compat.ArsNouveauListener}。</p>
     */
    PRIEST_HEALING("priest_healing", BloodOath.PRIEST, 1, null, "priest_school", 0, 0),

    /**
     * 牧师 · 伤害流派（并列根，互斥组 {@code priest_school}）。
     *
     * <p>治疗法术不再治疗，改为扣除等量生命值；法术伤害的 50% 转化为周围队友的治疗。
     * 与治愈流派互斥。</p>
     */
    PRIEST_DAMAGE("priest_damage", BloodOath.PRIEST, 1, null, "priest_school", 0, 2),

    /**
     * 剑士 · 盾卫流派（根本体，互斥组 {@code swordsman_root}）。
     *
     * <p>挑衅：附近敌对的生物优先把目标切成你。放在 (0,1)——技能树的默认选中行，
     * 界面上与右侧的「盾牌反击」处于同一行，两个图标是平行摆放的。</p>
     *
     * <p><b>P2-1 起进入互斥组 {@code swordsman_root}</b>：与「剑势流 · 剑意」二选一
     * （盾卫 vs 纯刃，是两套互斥的持械姿态）。互斥组名与 requiredId 无关——
     * 它仍是根节点（{@code requiredId == null}），只是「还没学另一个根」才有资格点它。</p>
     */
    SWORDSMAN_SHIELD_GUARD("swordsman_shield_guard", BloodOath.SWORDSMAN, 1, null, "swordsman_root", 0, 1),

    /**
     * 剑士 · 盾牌反击（前置：盾卫流派，<b>不与它互斥</b>）。
     *
     * <p>防御形态（举盾/EF 招架）受伤后 0.5 秒内按攻击键，把这一次伤害完全无效并等额返还给来源。
     * 坐标 (1,1)：与盾卫流派同排紧邻右侧，连线是水平的，所以界面上两枚图标平行展示。</p>
     */
    SWORDSMAN_SHIELD_COUNTER("swordsman_shield_counter", BloodOath.SWORDSMAN, 1,
            "swordsman_shield_guard", null, 1, 1),

    // ------------------------------------------------------------------
    // 本版：魔法师（第一个自有魔符「定位魔符」）
    //
    // 结构刻意做成「根 + 每个魔符一格」的两层：根代表「会铭刻魔符」这件事本身，
    // 之后每加一个魔符就在右边接一格（列号递增）。这样「部分魔符可通过天赋解锁」
    // 在数据层就是一行 enum，不需要在 handler 里写 switch。
    // ------------------------------------------------------------------

    /**
     * 魔法师 · 魔符铭刻（根节点）。
     *
     * <p>效果两层：</p>
     * <ol>
     *   <li><b>门禁</b>：本模组自有魔符都要求「已学本节点」才能施放
     *       （{@code glyph.GlyphRules#canCast}）。没学它时法术书里选中定位魔符会被拒绝并提示；</li>
     *   <li><b>数值</b>：新生魔艺的法术伤害 +10%（{@code MagicianEffects}），
     *       落点是 {@code SpellDamageEvent.Pre}，与牧师的 −80% / 转治疗走同一个事件的不同分支。</li>
     * </ol>
     *
     * <p><b>坐标 (0,1)</b>：与剑士「盾卫流派」同一格，是技能树默认选中行——
     * 玩家打开魔法师树第一眼就落在根节点上。</p>
     *
     * <p><b>P2-3 起进入互斥组 {@code magician_root}</b>：与「元素涌流」并列根二选一
     * （纯魔符 vs 魔剑士，是两套互斥的施法姿态）。互斥组名与 requiredId 无关——
     * 它仍是根节点（{@code requiredId == null}），只是「还没学另一个根」才有资格点它。
     * 与剑士 {@code swordsman_root}（盾卫 vs 剑意）是同一套写法。</p>
     */
    MAGICIAN_GLYPH_INSCRIPTION("magician_glyph_inscription", BloodOath.MAGICIAN, 1, null,
            "magician_root", 0, 1),

    /**
     * 魔法师 · 定位魔符（{@code glyph.IsekaiGlyph#LOCATE} 的解锁节点）。
     *
     * <p>学会后可以把「定位魔符」施放出去：把脚下的方块记成目标点，并把这条法术<b>之后</b>的部件
     * 整段扣下来，延迟（默认 3 秒）之后以该方块为命中目标重新结算一次。
     * 于是「定位 → 火焰/爆炸」是定点延时攻击，「定位 → 放置方块」是延时建造。</p>
     *
     * <p>数据与生命周期见 {@code glyph.GlyphTrigger}（目标点 + 三个时间戳 + 待执行链）与
     * {@code glyph.GlyphHandler}（挂载 / tick / 覆盖 / 过期 / 取消）。</p>
     *
     * <p><b>坐标 (1,1)</b>：接在根节点正右方，两个图标水平并列、连线是一段横线——
     * 与「剑士 · 盾卫流派 → 盾牌反击」是同一种排版，玩家不需要重新学怎么读这棵树。</p>
     */
    MAGICIAN_GLYPH_LOCATE("magician_glyph_locate", BloodOath.MAGICIAN, 1,
            "magician_glyph_inscription", null, 1, 1),

    // ==================================================================
    // P1 共享基础层：22 个新节点（一律追加在末尾，既有节点顺序与 id 一个字都不动）
    //
    // ⚠ 三条约定，后续动这棵树的人先读：
    //   1) 学习记录存的是 id 字符串、技能树界面按 (column,row) 摆放，所以「追加」永远安全；
    //   2) {@link #root(BloodOath)} 现在只返回「枚举里第一个 requiredId == null 的节点」
    //      （刺客 → 暗杀专家，狂战士 → 无惧痛苦）。P1 给两个职业各加了并列根，
    //      并列根<b>不靠 root() 区分</b>，靠 exclusiveGroup 二选一，别去改 root() 的语义；
    //   3) 互斥组一览：assassin_root / assassin_combo_branch / assassin_common_branch /
    //      berserker_blood_branch / berserker_tank_branch / berserker_common_branch。
    // ==================================================================

    /**
     * 刺客 · 影子大师：<b>连击流的并列根</b>（互斥组 {@code assassin_root}，与「暗杀专家」二选一）。
     *
     * <p>坐标 (0,3)：与暗杀专家同列不同行，界面上是第二条独立起点。选了它 → 暗杀专家永久不可学，
     * 潜行流整条链（暗影天性 → 瞬影杀 → 暗影斗篷 → 死兆 / 灾兆群袭 → 极限切割）随之全部锁死。
     * 这是有意联动：两条流派互斥，不是遗漏。</p>
     *
     * <p>连击流没有影子形态，所以学了它之后侧键4 不再切形态（见 {@code KeySlotRouter}）。</p>
     */
    SHADOW_MASTER("shadow_master", BloodOath.ASSASSIN, 1, null, "assassin_root", 0, 3),

    /** 刺客连击流第二格：技巧大师。前置影子大师，(1,3) 紧邻右侧，主链直线。 */
    TECH_MASTER("tech_master", BloodOath.ASSASSIN, 1, "shadow_master", null, 1, 3),

    /**
     * 刺客连击流第三格：弱点割裂（主动，V 键）。
     *
     * <p>连击流的分叉点：往下走「背水影阵 → 完美主义 → 影舞」（互斥组 {@code assassin_combo_branch}），
     * 或往右下走「影流 → 影步处决」。两格同属 (3,3)/(3,4) 一带，视觉上是一个岔口。</p>
     */
    WEAKNESS_CLEAVE("weakness_cleave", BloodOath.ASSASSIN, 1, "tech_master", null, 2, 3),

    /** 刺客连击流 A 线：背水影阵（互斥组 {@code assassin_combo_branch}，与「影流」二选一）。 */
    BACKWATER_SHADOW_ARRAY("backwater_shadow_array", BloodOath.ASSASSIN, 1,
            "weakness_cleave", "assassin_combo_branch", 3, 3),

    /** 刺客连击流 A 线：完美主义（前置背水影阵）。 */
    PERFECTIONISM("perfectionism", BloodOath.ASSASSIN, 1, "backwater_shadow_array", null, 4, 3),

    /** 刺客连击流 A 线终端：影舞（主动，侧键4 + 左键）。前置完美主义，(5,3) 主链最右。 */
    SHADOW_DANCE("shadow_dance", BloodOath.ASSASSIN, 1, "perfectionism", null, 5, 3),

    /** 刺客连击流 B 线：影流（互斥组 {@code assassin_combo_branch}，与「背水影阵」二选一）。 */
    SHADOW_FLOW("shadow_flow", BloodOath.ASSASSIN, 1, "weakness_cleave", "assassin_combo_branch", 3, 4),

    /** 刺客连击流 B 线终端：影步处决（主动，侧键4 + 左键）。与「影舞」因互斥分支不会并存。 */
    SHADOW_STEP_EXECUTION("shadow_step_execution", BloodOath.ASSASSIN, 1, "shadow_flow", null, 4, 4),

    /**
     * 刺客 · 敏锐感知：<b>通用树的并列根</b>（不与任何节点互斥）。
     *
     * <p>坐标 (0,5)：与暗杀专家 (0,1)、影子大师 (0,3) 同一列，是第三个独立起点。
     * 通用树的定位是「两条流派都能点的中立强化」，所以 exclusiveGroup 为 {@code null}。</p>
     */
    KEEN_SENSES("keen_senses", BloodOath.ASSASSIN, 1, null, null, 0, 5),

    /** 刺客通用树：影步·遁（互斥组 {@code assassin_common_branch}，与「伺机而动」二选一）。 */
    SHADOW_STEP_ESCAPE("shadow_step_escape", BloodOath.ASSASSIN, 1,
            "keen_senses", "assassin_common_branch", 1, 4),

    /** 刺客通用树：伺机而动（互斥组 {@code assassin_common_branch}，与「影步·遁」二选一）。 */
    OPPORTUNIST("opportunist", BloodOath.ASSASSIN, 1, "keen_senses", "assassin_common_branch", 1, 6),

    /**
     * 狂战士 · 痛觉壁垒（主动，V 键）：承伤流的后端入口。
     *
     * <p><b>备选前置</b>：「痛觉盛宴」<b>或</b>「二次呼吸」二选一（{@link #hasAlternatePrerequisite()}）——
     * 承伤流 A/B 两线在第二层就分叉了（血之淬炼 / 铁皮），第三层要收拢回一条主干，
     * 所以两个终端都得能当前置。坐标 (3,1) 放在 row 1，正好在 (2,0) 与 (2,2) 中间收束。</p>
     */
    PAIN_BARRIER("pain_barrier", BloodOath.BERSERKER, 1, "pain_feast", null, 3, 1, "second_wind"),

    /** 狂战士承伤流 A 线：血骨（互斥组 {@code berserker_tank_branch}，与「血爆」二选一）。 */
    BLOOD_BONE("blood_bone", BloodOath.BERSERKER, 1, "pain_barrier", "berserker_tank_branch", 4, 0),

    /** 狂战士承伤流 B 线：血爆（主动，V 键；互斥组 {@code berserker_tank_branch}，与「血骨」二选一）。 */
    BLOOD_BURST("blood_burst", BloodOath.BERSERKER, 1, "pain_barrier", "berserker_tank_branch", 4, 2),

    /**
     * 狂战士承伤流终端：暴食之血（主动，侧键4 + 右键）。
     *
     * <p><b>备选前置</b>：「血骨」<b>或</b>「血爆」二选一（后者要按 V 才能触发，可能不是每个玩家都点），
     * 所以两条线都能汇到这一个终端。坐标 (5,1) 收束在 row 1 中线。</p>
     */
    GLUTTONOUS_BLOOD("gluttonous_blood", BloodOath.BERSERKER, 1, "blood_bone", null, 5, 1, "blood_burst"),

    /** 狂战士血魔流 B2 分支：猩红共鸣（互斥组 {@code berserker_blood_branch}，与「血液沸腾」二选一）。 */
    CRIMSON_RESONANCE("crimson_resonance", BloodOath.BERSERKER, 1,
            "blood_feast", "berserker_blood_branch", 4, 4),

    /** 狂战士血魔流 B2 终端：猩红冲击波（主动，侧键4）。前置猩红共鸣，(5,4) 与 B1 线平行。 */
    CRIMSON_SHOCKWAVE("crimson_shockwave", BloodOath.BERSERKER, 1, "crimson_resonance", null, 5, 4),

    /**
     * 狂战士 · 嗜血：<b>通用树的并列根</b>（不与任何节点互斥）。
     *
     * <p>坐标 (0,5)：承伤流占 row 0-2、血魔流占 row 3-4，通用树另起 row 5-6，
     * 三块区域上下不重叠，前置连线不会斜穿别人的节点。</p>
     */
    BLOOD_THIRST("blood_thirst", BloodOath.BERSERKER, 1, null, null, 0, 5),

    /** 狂战士通用树：痛觉狂乱（前置信嗜）。 */
    PAIN_FRENZY("pain_frenzy", BloodOath.BERSERKER, 1, "blood_thirst", null, 1, 5),

    /** 狂战士通用树：背水一战（互斥组 {@code berserker_common_branch}，与「困兽之怒」二选一）。 */
    LAST_STAND("last_stand", BloodOath.BERSERKER, 1, "pain_frenzy", "berserker_common_branch", 2, 4),

    /** 狂战士通用树：困兽之怒（互斥组 {@code berserker_common_branch}，与「背水一战」二选一）。 */
    DESPERATE_FURY("desperate_fury", BloodOath.BERSERKER, 1, "pain_frenzy", "berserker_common_branch", 2, 6),

    /**
     * 狂战士通用树终端：血债血偿。
     *
     * <p><b>备选前置</b>：「背水一战」<b>或</b>「困兽之怒」二选一（两者互斥，玩家只会学到其中一个），
     * 与「极限切割」的「死兆 或 灾兆群袭」是同一种写法。坐标 (3,5) 收束在中线。</p>
     */
    BLOOD_FOR_BLOOD("blood_for_blood", BloodOath.BERSERKER, 1, "last_stand", null, 3, 5, "desperate_fury"),

    // ==================================================================
    // P2-1 剑士共享基础层：15 个新节点（一律追加在末尾，既有节点顺序与 id 一个字都不动）
    //
    // 三块区域，互不重叠：
    //   盾卫流后端  row 0-2，从「盾牌反击」(1,1) 往右接 (2,1) → 分叉 (3,0)/(3,2) → 终端 (4,0)/(4,2)
    //   剑势流      row 3-4，从并列根 (0,3) 往右接 (1,3) → (2,3) → 分叉 (3,3)/(3,4) → 终端 (4,3)/(4,4)
    //   通用树      row 4-6，并列根 (0,5) → (1,4)/(1,6) 二选一
    //
    // 互斥组一览（新增 4 个）：
    //   swordsman_root          盾卫流派(根) 与 剑意(并列根) 二选一
    //   swordsman_shield_branch 盾誓 / 荆棘盾击 二选一（盾卫流的两个后端方向）
    //   swordsman_blade_branch  断钢决斗 / 压迫优势 二选一（剑势流的两个后端方向）
    //   swordsman_common_branch 坚定架势 / 迅捷突刺 二选一（通用树）
    // 与上一节刺客/狂战士同一口径：互斥组只表达「二选一」，前置缺失造成的连锁锁定是有意联动。
    // ==================================================================

    /**
     * 剑士盾卫流后端首格：重盾冲锋（主动）。
     *
     * <p>前置「盾牌反击」：冲锋是反击的延长线——先会挡、再会用盾推进。
     * 坐标 (2,1) 接在盾牌反击正右方，主链保持 row 1 一条直线。</p>
     */
    HEAVY_SHIELD_CHARGE("heavy_shield_charge", BloodOath.SWORDSMAN, 1, "swordsman_shield_counter", null, 2, 1),

    /** 剑士盾卫流 A 线：盾誓（互斥组 {@code swordsman_shield_branch}，与「荆棘盾击」二选一）。坐标 (3,0)。 */
    SHARE_PAIN("share_pain", BloodOath.SWORDSMAN, 1, "heavy_shield_charge", "swordsman_shield_branch", 3, 0),

    /**
     * 剑士盾卫流 A 线终端：不灭堡垒（主动，V 键）。
     *
     * <p>坐标 (4,0)：盾誓正右方，与 B 线终端 (4,2) 在同一列上下并列，
     * 两者因互斥分支不会并存（界面上仍各画一条线，符合既有排版）。</p>
     */
    BULWARK_VOW("bulwark_vow", BloodOath.SWORDSMAN, 1, "share_pain", null, 4, 0),

    /** 剑士盾卫流 B 线：荆棘盾击（互斥组 {@code swordsman_shield_branch}，与「盾誓」二选一）。坐标 (3,2)。 */
    THORN_SHIELD_BASH("thorn_shield_bash", BloodOath.SWORDSMAN, 1,
            "heavy_shield_charge", "swordsman_shield_branch", 3, 2),

    /** 剑士盾卫流 B 线终端：不动如山（主动，V 键）。坐标 (4,2)，与盾誓线终端同列并列。 */
    IMMOVABLE_FORTRESS("immovable_fortress", BloodOath.SWORDSMAN, 1, "thorn_shield_bash", null, 4, 2),

    /**
     * 剑士 · 剑意：<b>剑势 / 决斗流的并列根</b>（互斥组 {@code swordsman_root}，与「盾卫流派」二选一）。
     *
     * <p>坐标 (0,3)：与盾卫流派根 (0,1) 同列不同行，是第二条独立起点。
     * 选了它 → 盾卫流派永久不可学 → 盾卫流整条后端（重盾冲锋 → 盾誓/荆棘盾击 → 两个终端）
     * 随之全部锁死。这是有意联动：盾卫与纯刃是两套互斥的持械姿态，不是遗漏。</p>
     *
     * <p>注意它<b>还</b>另有一个互斥组成员是「坚定架势」所在的通用树——通用树根（招架精通）
     * 的互斥组为 {@code null}，所以两条流派都能点，这符合「通用 = 中立强化」的既有口径。</p>
     */
    SWORDSMAN_BLADE_INTENT("swordsman_blade_intent", BloodOath.SWORDSMAN, 1, null, "swordsman_root", 0, 3),

    /** 剑士剑势流第二格：精准招架（前置剑意）。坐标 (1,3)，主链直线。 */
    PRECISE_PARRY("precise_parry", BloodOath.SWORDSMAN, 1, "swordsman_blade_intent", null, 1, 3),

    /** 剑士剑势流第三格：剑心通明（前置精准招架）。坐标 (2,3)，分叉前的主干。 */
    SWORD_HEART_CLARITY("sword_heart_clarity", BloodOath.SWORDSMAN, 1, "precise_parry", null, 2, 3),

    /** 剑士剑势流 A 线：断钢决斗（互斥组 {@code swordsman_blade_branch}，与「压迫优势」二选一）。坐标 (3,3)。 */
    STEEL_BREAKER_DUEL("steel_breaker_duel", BloodOath.SWORDSMAN, 1,
            "sword_heart_clarity", "swordsman_blade_branch", 3, 3),

    /** 剑士剑势流 A 线终端：破势突刺（主动，V 键）。坐标 (4,3)，与 B 线终端同列并列。 */
    STANCE_BREAKER_THRUST("stance_breaker_thrust", BloodOath.SWORDSMAN, 1, "steel_breaker_duel", null, 4, 3),

    /** 剑士剑势流 B 线：压迫优势（互斥组 {@code swordsman_blade_branch}，与「断钢决斗」二选一）。坐标 (3,4)。 */
    PRESS_ADVANTAGE("press_advantage", BloodOath.SWORDSMAN, 1,
            "sword_heart_clarity", "swordsman_blade_branch", 3, 4),

    /** 剑士剑势流 B 线终端：刃之余震（主动，V 键）。坐标 (4,4)。 */
    BLADE_AFTERSHOCK("blade_aftershock", BloodOath.SWORDSMAN, 1, "press_advantage", null, 4, 4),

    /**
     * 剑士 · 招架精通：<b>通用树的并列根</b>（{@code exclusiveGroup == null}，不与任何节点互斥）。
     *
     * <p>坐标 (0,5)：与盾卫根 (0,1)、剑意 (0,3) 同一列，是剑士树的第三个独立起点。
     * 通用树的定位是「两条流派都能点的中立强化」，所以不进任何互斥组。</p>
     */
    PARRY_MASTERY("parry_mastery", BloodOath.SWORDSMAN, 1, null, null, 0, 5),

    /** 剑士通用树：坚定架势（互斥组 {@code swordsman_common_branch}，与「迅捷突刺」二选一）。坐标 (1,4)。 */
    STEADFAST_STANCE("steadfast_stance", BloodOath.SWORDSMAN, 1,
            "parry_mastery", "swordsman_common_branch", 1, 4),

    /** 剑士通用树：迅捷突刺（互斥组 {@code swordsman_common_branch}，与「坚定架势」二选一）。坐标 (1,6)。 */
    SWIFT_LUNGE("swift_lunge", BloodOath.SWORDSMAN, 1, "parry_mastery", "swordsman_common_branch", 1, 6),

    // ==================================================================
    // P2-2 游侠共享基础层：16 个新节点（一律追加在末尾，既有节点顺序与 id 一个字都不动）
    //
    // 三块区域，互不重叠：
    //   极限流后端  row 0-1：极限流派(0,0) → 致命专注(1,0) → 鹰眼穿刺(2,0) → 致命一箭(3,0)
    //                                        └ 抵近射击(2,1) → 疾风连射(3,1)
    //   迅捷流后端  row 2-3：迅捷流派(0,2) → 迅捷装填(1,2) → 箭矢引爆(2,2) → 过载狩猎(3,2)
    //                                        └ 伏特箭(2,3)   → 风暴共鸣(3,3)
    //   通用树      row 4-7：箭袋节约(0,5) ─ 杂技闪避(1,4) / 稳定瞄准(1,6)  二选一
    //                                    ─ 后跳射击(2,5)（前置二选一：杂技闪避 或 稳定瞄准）
    //                                    ─ 陷阱大师(1,7) → 野兽契约(2,7)     不进互斥组
    //
    // ⚠ 根数：游侠原有 2 个互斥根（极限 / 迅捷），本波只加 1 个通用根（箭袋节约），
    //   合计 3 个，正好等于 {@link SkillTreeRules#MAX_ROOTS_PER_JOB}，不超。
    //   通用树刻意只留「箭袋节约」一个根：若给「杂技闪避 / 稳定瞄准」各开一个根，
    //   根数会变成 4 而直接撞上限（{@code SkillTreeRules#checkRoots} 会报错）。
    //
    // ⚠ 陷阱线（陷阱大师 → 野兽契约）的父节点是通用根、但<b>不进互斥组</b>：
    //   于是「点弓箭方向」与「点自然/陷阱方向」可以并存，互斥只发生在 1,4 与 1,6 这一对。
    //
    // ⚠ row 4-7 在树视口（下边界 y=200）之外，玩家要往下拖才能看到通用树——
    //   与狂战士血魔流（row 3-4）、剑士剑势流（row 3-4）是同一个既有现象，不是新问题。
    //
    // 互斥组一览（新增 3 个）：
    //   ranger_extreme_branch  鹰眼穿刺 / 抵近射击 二选一（极限流的两个后端方向）
    //   ranger_swift_branch    箭矢引爆 / 伏特箭   二选一（迅捷流的两个后端方向）
    //   ranger_common_branch   杂技闪避 / 稳定瞄准 二选一（通用树）
    // 与既有四棵树同一口径：互斥只表达「二选一」，前置缺失造成的连锁锁定是有意联动，不是遗漏。
    //
    // ⚠ 本波（Wave 1）只铺「树结构 + id + 坐标 + 门禁映射」，所有实际效果由 Wave 2 的
    //   {@code RangerHandler} 落地；因此下面的注释只描述设计意图与位置，不写死数值。
    // ==================================================================

    /**
     * 游侠 · 极限流后端首格：致命专注。
     *
     * <p>极限流派根（{@link #RANGER_EXTREME}）之后的第一个后端节点，让「护甲换输出」这条线
     * 有一个明确的成长台阶。坐标 (1,0) 接在极限流派正右方，主链保持 row 0 一条直线。</p>
     */
    LETHAL_FOCUS("lethal_focus", BloodOath.RANGER, 1, "ranger_extreme", null, 1, 0),

    /** 游侠极限流 A 线：鹰眼穿刺（互斥组 {@code ranger_extreme_branch}，与「抵近射击」二选一）。坐标 (2,0)。 */
    HAWKEYE_PIERCE("hawkeye_pierce", BloodOath.RANGER, 1,
            "lethal_focus", "ranger_extreme_branch", 2, 0),

    /**
     * 游侠极限流 A 线终端：致命一箭（主动，V 键）。
     *
     * <p>坐标 (3,0)：鹰眼穿刺正右方，与 B 线终端「疾风连射」(3,1) 上下并列；
     * 两者因互斥分支不会并存（界面上仍各画一条线，符合既有排版）。</p>
     */
    DEADEYE_SHOT("deadeye_shot", BloodOath.RANGER, 1, "hawkeye_pierce", null, 3, 0),

    /** 游侠极限流 B 线：抵近射击（互斥组 {@code ranger_extreme_branch}，与「鹰眼穿刺」二选一）。坐标 (2,1)。 */
    POINT_BLANK_SHOT("point_blank_shot", BloodOath.RANGER, 1,
            "lethal_focus", "ranger_extreme_branch", 2, 1),

    /** 游侠极限流 B 线终端：疾风连射（主动，V 键）。坐标 (3,1)，与 A 线终端 (3,0) 同列并列。 */
    GALE_VOLLEY("gale_volley", BloodOath.RANGER, 1, "point_blank_shot", null, 3, 1),

    /**
     * 游侠 · 迅捷流后端首格：迅捷装填。
     *
     * <p>前置是迅捷流派根（{@link #RANGER_SWIFT}），坐标 (1,2) 接在它正右方。
     * row 2 与极限流的 row 0-1 分开，两条流派的连线不会互相穿插——
     * 与「承伤流占 row 0-2 / 血魔流占 row 3」是同一种排版纪律。</p>
     */
    SWIFT_RELOAD("swift_reload", BloodOath.RANGER, 1, "ranger_swift", null, 1, 2),

    /** 游侠迅捷流 A 线：箭矢引爆（互斥组 {@code ranger_swift_branch}，与「伏特箭」二选一）。坐标 (2,2)。 */
    ARROW_DETONATION("arrow_detonation", BloodOath.RANGER, 1,
            "swift_reload", "ranger_swift_branch", 2, 2),

    /** 游侠迅捷流 A 线终端：过载狩猎（主动，V 键）。坐标 (3,2)，与 B 线终端 (3,3) 同列并列。 */
    HUNTING_OVERLOAD("hunting_overload", BloodOath.RANGER, 1, "arrow_detonation", null, 3, 2),

    /** 游侠迅捷流 B 线：伏特箭（互斥组 {@code ranger_swift_branch}，与「箭矢引爆」二选一）。坐标 (2,3)。 */
    VOLT_ARROW("volt_arrow", BloodOath.RANGER, 1, "swift_reload", "ranger_swift_branch", 2, 3),

    /** 游侠迅捷流 B 线终端：风暴共鸣。坐标 (3,3)，与 A 线终端 (3,2) 同列并列。 */
    STORM_RESONANCE("storm_resonance", BloodOath.RANGER, 1, "volt_arrow", null, 3, 3),

    /**
     * 游侠 · 箭袋节约：<b>通用树「人与自然」的唯一根</b>（{@code exclusiveGroup == null}）。
     *
     * <p>坐标 (0,5)：与极限流派 (0,0)、迅捷流派 (0,2) 同一列，是游侠树的第三个独立起点。
     * 通用树的定位是「两条流派都能点的中立强化」，所以不进任何互斥组。</p>
     *
     * <p><b>为什么只留一个根</b>：{@link SkillTreeRules#MAX_ROOTS_PER_JOB} 是 3，
     * 前两个根已经被两条互斥流派占用；再给自然线单开一个根就会变成 4 个根而被自检拒绝。
     * 陷阱线因此挂在通用根下、靠「不进互斥组」实现与弓箭线并存。</p>
     */
    QUIVER_CONSERVATION("quiver_conservation", BloodOath.RANGER, 1, null, null, 0, 5),

    /** 游侠通用树：杂技闪避（互斥组 {@code ranger_common_branch}，与「稳定瞄准」二选一）。坐标 (1,4)。 */
    ACROBATIC_EVADE("acrobatic_evade", BloodOath.RANGER, 1,
            "quiver_conservation", "ranger_common_branch", 1, 4),

    /** 游侠通用树：稳定瞄准（互斥组 {@code ranger_common_branch}，与「杂技闪避」二选一）。坐标 (1,6)。 */
    STEADY_AIM("steady_aim", BloodOath.RANGER, 1, "quiver_conservation", "ranger_common_branch", 1, 6),

    /**
     * 游侠通用树终端：后跳射击（主动，侧键4 + 右键）。
     *
     * <p><b>备选前置</b>：「杂技闪避」<b>或</b>「稳定瞄准」二选一（{@link #hasAlternatePrerequisite()}）——
     * 两者互斥，玩家只会学到其中一个，所以两条线都得能汇到这格。
     * 与「极限切割」「痛觉壁垒」「暴食之血」「血债血偿」是同一种写法。</p>
     *
     * <p>坐标 (2,5)：收束在 col 2、两父节点之间的行，与「箭袋节约 → 后跳射击」的连线在视觉上居中。</p>
     */
    BACKSTEP_SHOT("backstep_shot", BloodOath.RANGER, 1, "acrobatic_evade", null, 2, 5, "steady_aim"),

    /**
     * 游侠通用树 · 自然线：陷阱大师（<b>不进互斥组</b>）。
     *
     * <p>它是「人与自然」里自然/陷阱方向的入口，前置是通用根箭袋节约，坐标 (1,7)
     * 放在稳定瞄准 (1,6) 下方。**刻意不进 {@code ranger_common_branch}**：
     * 这样玩家可以「杂技闪避 + 陷阱大师」同时点（弓箭线与自然线并存），
     * 互斥只发生在 1,4 与 1,6 这一对。</p>
     *
     * <p>侧键5 在学了它之后变成「布置陷阱」（见 {@code KeySlotRouter}）。</p>
     */
    TRAP_MASTER("trap_master", BloodOath.RANGER, 1, "quiver_conservation", null, 1, 7),

    /** 游侠通用树 · 自然线终端：野兽契约。前置陷阱大师，坐标 (2,7) 与陷阱大师同排。 */
    BEAST_PACT("beast_pact", BloodOath.RANGER, 1, "trap_master", null, 2, 7),

    // ==================================================================
    // P2-3 牧师 / 魔法师共享基础层：27 个新节点（一律追加在末尾，既有节点顺序与 id 一个字都不动）
    //
    // 两块树各三片区，互不重叠：
    //   牧师 · 光牧后端   row 0-1：治愈流派(0,0) → 圣恩(1,0) → 圣盾(2,0) → 神圣干预(3,0)
    //                                        └ 光辉祝福(2,1) → 圣洗礼(3,1)
    //   牧师 · 暗牧后端   row 2-3：伤害流派(0,2) → 狂信之血(1,2) → 痛苦诅咒(2,2) → 亵渎烙印(3,2)
    //                                                        → 绝望领域(4,2)
    //                                          └ 异端审判(2,3) → 狂热献祭(3,3)
    //   牧师 · 通用树     row 4-6：法力虔诚(0,5) ─ 殉道决心(1,4) / 共鸣咏唱(1,6) 二选一
    //
    //   法师 · 魔符后端   row 0-2：定位魔符(1,1) → 连锁铭文(2,0) → 奥术法阵(3,0)
    //                                        └ 过载铭文(2,2) → 奇点坍缩(3,2)
    //   法师 · 魔剑士流   row 3-4：元素涌流(0,3) → 符文共鸣(1,3) → 符文疾风(2,3) → 剑刃风暴(3,3)
    //                                                    └ 符文过载(2,4) → 咒剑裁决(3,4)
    //   法师 · 通用树     row 4-6：奥术流转(0,5) ─ 法力屏障(1,4) / 快速咏唱(1,6) 二选一
    //
    // ⚠ 根数（{@link SkillTreeRules#MAX_ROOTS_PER_JOB} = 3，超了自检直接报错）：
    //   牧师：治愈流派(0,0) + 伤害流派(0,2) + 法力虔诚(0,5) = 3 个，正好等于上限；
    //   法师：魔符铭刻(0,1) + 元素涌流(0,3) + 奥术流转(0,5) = 3 个，正好等于上限。
    //   所以「圣恩 / 狂信之血 / 符文共鸣」这些都是后端节点、绝不能再当根——
    //   与游侠通用树「只留箭袋节约一个根」是同一条纪律。
    //
    // ⚠ 互斥组一览（新增 5 个，全部只表达「二选一」）：
    //   magician_root            魔符铭刻(根) / 元素涌流(并列根)  ← 魔法师的两套施法姿态
    //   priest_healing_branch    圣盾 / 光辉祝福   二选一（光牧的两个后端方向）
    //   priest_damage_branch     痛苦诅咒 / 异端审判 二选一（暗牧的两个后端方向）
    //   priest_common_branch     殉道决心 / 共鸣咏唱 二选一（牧师通用树）
    //   magician_glyph_branch    连锁铭文 / 过载铭文 二选一（魔符流的两个后端方向）
    //   magician_spellblade_branch 符文疾风 / 符文过载 二选一（魔剑士的两个后端方向）
    //   magician_common_branch   法力屏障 / 快速咏唱 二选一（法师通用树）
    //   前置缺失造成的连锁锁定是有意联动，不是遗漏（与既有六棵树同一口径）。
    //
    // ⚠ 本波（Wave 1）只铺「树结构 + id + 坐标 + 门禁映射 + 槽位路由 + 状态标记」，
    //   所有实际效果由 Wave 2 的 PriestHandler / MagicianHandler 落地；
    //   因此下面的注释只描述设计意图与位置，不写死数值。
    // ==================================================================

    // -------------------- 牧师 · 光牧后端（5 节点，row 0-1）--------------------

    /**
     * 牧师 · 圣恩：光牧后端首格。
     *
     * <p>前置是治愈流派根 {@link #PRIEST_HEALING}，坐标 (1,0) 接在它正右方，
     * 主链保持 row 0 一条直线，与光牧的两个后端分叉（2,0）/（2,1）分开。
     * 它是「治疗量再往上走」的第一台阶，本身不改变持械姿态。</p>
     */
    SACRED_GRACE("sacred_grace", BloodOath.PRIEST, 1, "priest_healing", null, 1, 0),

    /** 牧师光牧 A 线：圣盾（互斥组 {@code priest_healing_branch}，与「光辉祝福」二选一）。坐标 (2,0)。 */
    HOLY_AEGIS("holy_aegis", BloodOath.PRIEST, 1, "sacred_grace", "priest_healing_branch", 2, 0),

    /**
     * 牧师光牧 A 线终端：神圣干预（主动，V 键）。
     *
     * <p>坐标 (3,0)：圣盾正右方，与 B 线终端「圣洗礼」(3,1) 同列上下并列；
     * 两者因互斥分支不会并存（界面仍各画一条线，符合既有排版）。</p>
     *
     * <p>挂 {@code WeaponProfile.PRIEST_HEALING} 门禁：终端也要挂档，否则
     * 「学了神圣干预之后武器门禁突然放开」——与血魔流 B2 终端同一个坑。</p>
     */
    DIVINE_INTERVENTION("divine_intervention", BloodOath.PRIEST, 1, "holy_aegis", null, 3, 0),

    /** 牧师光牧 B 线：光辉祝福（互斥组 {@code priest_healing_branch}，与「圣盾」二选一）。坐标 (2,1)。 */
    RADIANT_BLESSING("radiant_blessing", BloodOath.PRIEST, 1, "sacred_grace", "priest_healing_branch", 2, 1),

    /** 牧师光牧 B 线终端：圣洗礼（主动，V 键）。坐标 (3,1)，与 A 线终端 (3,0) 同列并列。 */
    HOLY_BAPTISM("holy_baptism", BloodOath.PRIEST, 1, "radiant_blessing", null, 3, 1),

    // -------------------- 牧师 · 暗牧后端（6 节点，row 2-3）--------------------

    /**
     * 牧师 · 狂信之血：暗牧后端首格。
     *
     * <p>前置是伤害流派根 {@link #PRIEST_DAMAGE}，坐标 (1,2) 接在它正右方。
     * row 2-3 与光牧的 row 0-1 分开，两条流派的连线不会互相穿插——
     * 与「承伤流占 row 0-2 / 血魔流占 row 3」是同一种排版纪律。</p>
     */
    ZEALOUS_BLOOD("zealous_blood", BloodOath.PRIEST, 1, "priest_damage", null, 1, 2),

    /** 牧师暗牧 A 线：痛苦诅咒（互斥组 {@code priest_damage_branch}，与「异端审判」二选一）。坐标 (2,2)。 */
    CURSE_OF_AGONY("curse_of_agony", BloodOath.PRIEST, 1, "zealous_blood", "priest_damage_branch", 2, 2),

    /** 牧师暗牧 A 线中段：亵渎烙印。前置痛苦诅咒，坐标 (3,2) 与诅咒同排。 */
    PROFANE_BRAND("profane_brand", BloodOath.PRIEST, 1, "curse_of_agony", null, 3, 2),

    /**
     * 牧师暗牧 A 线终端：绝望领域（主动，V 键）。
     *
     * <p>坐标 (4,2)：暗牧 A 线最右一格，需要先过「痛苦诅咒 → 亵渎烙印」两跳，
     * 是这条线上投资最深的终端——所以它单独挂 {@code WeaponProfile.PRIEST_DAMAGE}
     * 门禁（终端必须挂档，理由同 {@link #DIVINE_INTERVENTION}）。</p>
     */
    DOMAIN_OF_DESPAIR("domain_of_despair", BloodOath.PRIEST, 1, "profane_brand", null, 4, 2),

    /** 牧师暗牧 B 线：异端审判（互斥组 {@code priest_damage_branch}，与「痛苦诅咒」二选一）。坐标 (2,3)。 */
    HERETIC_INQUISITION("heretic_inquisition", BloodOath.PRIEST, 1,
            "zealous_blood", "priest_damage_branch", 2, 3),

    /** 牧师暗牧 B 线终端：狂热献祭（主动，V 键）。坐标 (3,3)，与 A 线 (3,2) 上方一格错开，不与主链重叠。 */
    FANATIC_SACRIFICE("fanatic_sacrifice", BloodOath.PRIEST, 1, "heretic_inquisition", null, 3, 3),

    // -------------------- 牧师 · 通用树（3 节点，row 4-6）--------------------

    /**
     * 牧师 · 法力虔诚：<b>通用树的并列根</b>（{@code exclusiveGroup == null}，不与任何节点互斥）。
     *
     * <p>坐标 (0,5)：与治愈流派 (0,0)、伤害流派 (0,2) 同一列，是牧师树的第三个独立起点。
     * 通用树的定位是「两条流派都能点的中立强化」，所以不进任何互斥组。</p>
     *
     * <p><b>为什么只能有这一个通用根</b>：{@link SkillTreeRules#MAX_ROOTS_PER_JOB} 是 3，
     * 前两个根已经被光牧 / 暗牧占用；再给「殉道决心」单开一个根就会变成 4 个根而被自检拒绝。</p>
     */
    MANA_DEVOTION("mana_devotion", BloodOath.PRIEST, 1, null, null, 0, 5),

    /** 牧师通用树：殉道决心（互斥组 {@code priest_common_branch}，与「共鸣咏唱」二选一）。坐标 (1,4)。 */
    MARTYR_RESOLVE("martyr_resolve", BloodOath.PRIEST, 1,
            "mana_devotion", "priest_common_branch", 1, 4),

    /** 牧师通用树：共鸣咏唱（互斥组 {@code priest_common_branch}，与「殉道决心」二选一）。坐标 (1,6)。 */
    RESONANCE_CHANT("resonance_chant", BloodOath.PRIEST, 1,
            "mana_devotion", "priest_common_branch", 1, 6),

    // -------------------- 魔法师 · 秘法魔符后端（4 节点，row 0-2）--------------------

    /**
     * 魔法师 · 连锁铭文：魔符流后端 A 线。
     *
     * <p>前置是定位魔符 {@link #MAGICIAN_GLYPH_LOCATE}（不是根）——魔符流的结构是
     * 「先会铭刻、再会定位、然后才谈连锁」，所以后端挂在定位魔符右侧。
     * 坐标 (2,0) 从 (1,1) 往右上分叉，与 B 线 (2,2) 对称。</p>
     */
    CHAIN_GLYPH("chain_glyph", BloodOath.MAGICIAN, 1, "magician_glyph_locate", "magician_glyph_branch", 2, 0),

    /**
     * 魔法师魔符 A 线终端：奥术法阵（主动，V 键）。
     *
     * <p>坐标 (3,0)：连锁铭文正右方，与 B 线终端「奇点坍缩」(3,2) 同列并列。
     * 挂 {@code WeaponProfile.MAGICIAN_GLYPH} 门禁（终端必须挂档）。</p>
     */
    ARCANE_MATRIX("arcane_matrix", BloodOath.MAGICIAN, 1, "chain_glyph", null, 3, 0),

    /** 魔法师魔符 B 线：过载铭文（互斥组 {@code magician_glyph_branch}，与「连锁铭文」二选一）。坐标 (2,2)。 */
    OVERLOAD_GLYPH("overload_glyph", BloodOath.MAGICIAN, 1,
            "magician_glyph_locate", "magician_glyph_branch", 2, 2),

    /** 魔法师魔符 B 线终端：奇点坍缩（主动，V 键）。坐标 (3,2)，与 A 线终端 (3,0) 同列并列。 */
    SINGULARITY_COLLAPSE("singularity_collapse", BloodOath.MAGICIAN, 1, "overload_glyph", null, 3, 2),

    // -------------------- 魔法师 · 魔纹剑士流派（6 节点，row 3-4）--------------------

    /**
     * 魔法师 · 元素涌流：<b>魔剑士流的并列根</b>（互斥组 {@code magician_root}，与「魔符铭刻」二选一）。
     *
     * <p>坐标 (0,3)：与魔符铭刻 (0,1) 同列不同行，是魔法师树的第二条独立起点。
     * 选了它 → 魔符铭刻永久不可学 → 魔符流整条后端（连锁铭文 / 过载铭文 → 两个终端）
     * 随之全部锁死。这是有意联动：纯魔符与魔剑士是两套互斥的施法姿态，不是遗漏。</p>
     */
    MAGICIAN_ELEMENTAL_SURGE("magician_elemental_surge", BloodOath.MAGICIAN, 1, null, "magician_root", 0, 3),

    /** 魔法师魔剑士第二格：符文共鸣（前置元素涌流）。坐标 (1,3)，主链直线。 */
    RUNE_RESONANCE("rune_resonance", BloodOath.MAGICIAN, 1, "magician_elemental_surge", null, 1, 3),

    /** 魔法师魔剑士 A 线：符文疾风（互斥组 {@code magician_spellblade_branch}，与「符文过载」二选一）。坐标 (2,3)。 */
    RUNE_FLURRY("rune_flurry", BloodOath.MAGICIAN, 1, "rune_resonance", "magician_spellblade_branch", 2, 3),

    /**
     * 魔法师魔剑士 A 线终端：剑刃风暴（主动，侧键4 + 左键）。
     *
     * <p>坐标 (3,3)：符文疾风正右方，与 B 线终端「咒剑裁决」(3,4) 上下并列；
     * 两者因互斥分支不会并存。挂 {@code WeaponProfile.MAGICIAN_SPELLBLADE} 门禁
     * ——魔剑士档要求「刃类 + 法术书」，终端必须与根同档。</p>
     */
    ARCANE_SWORD_STORM("arcane_sword_storm", BloodOath.MAGICIAN, 1, "rune_flurry", null, 3, 3),

    /** 魔法师魔剑士 B 线：符文过载（互斥组 {@code magician_spellblade_branch}，与「符文疾风」二选一）。坐标 (2,4)。 */
    RUNE_OVERLOAD("rune_overload", BloodOath.MAGICIAN, 1,
            "rune_resonance", "magician_spellblade_branch", 2, 4),

    /** 魔法师魔剑士 B 线终端：咒剑裁决（主动，侧键4 + 左键）。坐标 (3,4)，与 A 线终端 (3,3) 同列并列。 */
    SPELLBLADE_JUDGMENT("spellblade_judgment", BloodOath.MAGICIAN, 1, "rune_overload", null, 3, 4),

    // -------------------- 魔法师 · 通用树（3 节点，row 4-6）--------------------

    /**
     * 魔法师 · 奥术流转：<b>通用树的并列根</b>（{@code exclusiveGroup == null}，不与任何节点互斥）。
     *
     * <p>坐标 (0,5)：与魔符铭刻 (0,1)、元素涌流 (0,3) 同一列，是魔法师树的第三个独立起点。
     * 通用树的定位是「两条流派都能点的中立强化」，所以不进任何互斥组。
     * 根数到 3 为止（{@link SkillTreeRules#MAX_ROOTS_PER_JOB}），不要再给下层开根。</p>
     */
    ARCANE_FLOW("arcane_flow", BloodOath.MAGICIAN, 1, null, null, 0, 5),

    /** 魔法师通用树：法力屏障（互斥组 {@code magician_common_branch}，与「快速咏唱」二选一）。坐标 (1,4)。 */
    MANA_BARRIER("mana_barrier", BloodOath.MAGICIAN, 1,
            "arcane_flow", "magician_common_branch", 1, 4),

    /** 魔法师通用树：快速咏唱（互斥组 {@code magician_common_branch}，与「法力屏障」二选一）。坐标 (1,6)。 */
    QUICK_CASTING("quick_casting", BloodOath.MAGICIAN, 1,
            "arcane_flow", "magician_common_branch", 1, 6);

    private final String id;
    private final BloodOath job;
    private final int cost;
    private final String requiredId;
    /**
     * 备选前置：与 {@link #requiredId} <b>二选一</b>（学过任一即可）。
     *
     * <p>用法：当前有「极限切割」（死兆 或 灾兆群袭）、「痛觉壁垒」「暴食之血」「血债血偿」
     * （承伤流两条互斥线收紧回主干）、「后跳射击」（杂技闪避 或 稳定瞄准）。
     * 共同点是两个前置本身互斥，玩家只会学到其中一个，所以两条线都得能汇到下一格。
     * {@code null} 表示没有备选前置（绝大多数节点）。</p>
     */
    private final String alternateRequiredId;
    private final String exclusiveGroup;
    private final int column;
    private final int row;

    SkillNode(String id, BloodOath job, int cost, String requiredId, String exclusiveGroup,
              int column, int row) {
        this(id, job, cost, requiredId, exclusiveGroup, column, row, null);
    }

    SkillNode(String id, BloodOath job, int cost, String requiredId, String exclusiveGroup,
              int column, int row, String alternateRequiredId) {
        this.id = id;
        this.job = job;
        this.cost = cost;
        this.requiredId = requiredId;
        this.alternateRequiredId = alternateRequiredId;
        this.exclusiveGroup = exclusiveGroup;
        this.column = column;
        this.row = row;
    }

    /** 稳定字符串 id，同时用作翻译键后缀与贴图名后缀。 */
    public String id() {
        return this.id;
    }

    /** 这个节点属于哪个职业的技能树。 */
    public BloodOath job() {
        return this.job;
    }

    /** 学习它要花多少技能点。 */
    public int cost() {
        return this.cost;
    }

    /** 前置节点 id；{@code null} 表示根节点。 */
    public String requiredId() {
        return this.requiredId;
    }

    /** 互斥组名；{@code null} 表示不与任何节点互斥。 */
    public String exclusiveGroup() {
        return this.exclusiveGroup;
    }

    /** 树里的列（0 = 根这一列，向右递增）。 */
    public int column() {
        return this.column;
    }

    /** 树里的行（0 = 上，2 = 下，根在 1）。 */
    public int row() {
        return this.row;
    }

    public String nameKey() {
        return "isekai.skill." + this.id;
    }

    public String descKey() {
        return this.nameKey() + ".desc";
    }

    /** 技能图标路径（相对 {@code assets/isekai_life}）。界面与自检读同一个来源。 */
    public String iconPath() {
        return "textures/gui/skill_" + this.id + ".png";
    }

    /** 前置节点对象；根节点返回 {@code null}。 */
    public SkillNode required() {
        return this.requiredId == null ? null : byId(this.requiredId);
    }

    /** 备选前置节点对象（与 {@link #required()} 二选一）；没有备选时返回 {@code null}。 */
    public SkillNode alternateRequired() {
        return this.alternateRequiredId == null ? null : byId(this.alternateRequiredId);
    }

    /** 是否有「二选一」的备选前置（清单见 {@link #alternateRequiredId} 的字段注释）。 */
    public boolean hasAlternatePrerequisite() {
        return this.alternateRequiredId != null;
    }

    public net.minecraft.network.chat.Component displayName() {
        return net.minecraft.network.chat.Component.translatable(this.nameKey());
    }

    public net.minecraft.network.chat.Component description() {
        return net.minecraft.network.chat.Component.translatable(this.descKey());
    }

    /** 按 id 反查；未知值返回 {@code null}（脏存档里的旧技能 id 直接忽略，不报错）。 */
    public static SkillNode byId(String id) {
        if (id != null) {
            for (SkillNode node : values()) {
                if (node.id.equals(id)) {
                    return node;
                }
            }
        }
        return null;
    }

    /** 某个职业的全部节点，按枚举顺序（界面按列/行摆放，不依赖这个顺序）。 */
    public static SkillNode[] tree(BloodOath job) {
        int count = 0;
        for (SkillNode node : values()) {
            if (node.job == job) {
                count++;
            }
        }
        SkillNode[] result = new SkillNode[count];
        int cursor = 0;
        for (SkillNode node : values()) {
            if (node.job == job) {
                result[cursor++] = node;
            }
        }
        return result;
    }

    /** 某个职业的根节点；没有树（筹备中职业）时返回 {@code null}。 */
    public static SkillNode root(BloodOath job) {
        for (SkillNode node : values()) {
            if (node.job == job && node.requiredId == null) {
                return node;
            }
        }
        return null;
    }
}
