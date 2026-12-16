package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 自定义「药水效果」：只作为状态显示，不带任何数值副作用。
 *
 * <h2>为什么用自定义效果而不是原版失明</h2>
 * 需求是「像失明那样在目标身上显示一个 buff」，而不是真的让目标失明（那会顺带把怪物 AI 索敌关掉）。
 * 自定义 {@link MobEffect} 就是最干净的载体：有名字、有图标、有等级（amplifier），
 * 而且不会影响任何原版数值——易伤倍率仍由我们自己的层数逻辑结算。
 *
 * <h2>图标与颜色</h2>
 * 图标走 {@code assets/isekai_life/textures/mob_effect/<id>.png}（1.20.1 的默认解析路径）；
 * 这里的 color 只影响粒子与界面染色。
 */
public final class ModEffects {

    public static final DeferredRegister<MobEffect> EFFECTS =
            DeferredRegister.create(ForgeRegistries.MOB_EFFECTS, IsekaiLife.MOD_ID);

    /**
     * 死兆标记本身：目标被盯上了。
     *
     * <p>用 {@link MobEffectCategory#NEUTRAL} 而不是 HARMFUL：整合包里不少 BOSS
     * （例如 Cataclysm 的焰魔）会拒绝负面效果，用 HARMFUL 会导致效果根本挂不上去、玩家看不到提示；
     * 这个效果本来就只是状态显示，不需要负面语义。</p>
     */
    public static final RegistryObject<MobEffect> OMEN = EFFECTS.register("omen",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0x8A2BE2));

    /** 死兆易伤：每层一个等级，用来显示已经叠了几层（同样用 NEUTRAL 避免被 BOSS 免疫）。 */
    public static final RegistryObject<MobEffect> OMEN_VULNERABILITY = EFFECTS.register("omen_vulnerability",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0xE05A78));

    /**
     * 血之狂宴：施法中的状态标记（10 秒）。
     *
     * <p>它同时是<b>客户端渲染的唯一判据</b>：法阵、上升粒子、红线都只在
     * {@code player.hasEffect(BLOOD_FEAST)} 时画。用药水效果而不是自定义同步包，
     * 是因为 MobEffect 本身就是同步字段，剩余时长也自动同步给客户端（法阵可以按剩余时间淡出）。</p>
     *
     * <p>用 {@link MobEffectCategory#BENEFICIAL}：它需要显示在 HUD 上给玩家看剩余时间，
     * 而且不该被「清除负面效果」的能力顺手擦掉（血之狂宴是增益，不是 debuff）。</p>
     */
    public static final RegistryObject<MobEffect> BLOOD_FEAST = EFFECTS.register("blood_feast",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xB0101A));

    /**
     * 血液沸腾（30 秒）：吸血转真实伤害的状态标记。
     *
     * <p>同样只做状态标记 —— 转换逻辑在 {@code BerserkerHandler#grantRecovery} 里，
     * 客户端靠这个效果在 HUD 上显示倒计时（18×18 图标见 {@code textures/mob_effect/blood_boiling.png}）。</p>
     *
     * <p>它的<b>结束时刻</b>还承担一个职责：冷却从状态结束才开始计时，
     * 所以 {@code BloodBoilingHandler} 每 tick 检测「上一 tick 有、这一 tick 没有」来启动冷却。</p>
     */
    public static final RegistryObject<MobEffect> BLOOD_BOILING = EFFECTS.register("blood_boiling",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xD0200E));

    // ==================================================================
    // P1 共享基础层：7 个新状态标记
    //
    // 分类口径（用户明确要求，不要随手改成 HARMFUL）：
    //   - 只有「挂在<b>目标</b>身上的减益」才用 NEUTRAL，因为整合包里不少 BOSS 会拒绝负面效果，
    //     用 HARMFUL 会导致标记根本挂不上去、玩家看不到提示；
    //   - 「挂在<b>自己</b>身上的增益」用 BENEFICIAL，避免被「清除负面效果」的能力顺手擦掉。
    // 所有条目都只是状态显示 + 客户端渲染判据，<b>不带任何数值副作用</b>——
    // 真实逻辑在对应的 Handler 里，改这里的分类不会改数值。
    // ==================================================================

    /**
     * 弱点割裂标记（挂在目标身上）：被刺客连击流标记为「割裂」。
     *
     * <p>用 {@link MobEffectCategory#NEUTRAL}：这是给目标挂的减益，但必须能上 BOSS 身，
     * 也不需要出现在「负面效果」清算里。</p>
     */
    public static final RegistryObject<MobEffect> WEAKNESS_CLEAVE = EFFECTS.register("weakness_cleave",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0x9B30FF));

    /**
     * 影舞状态（挂在自己身上）：连击流影舞施放期间的标记与剩余时间显示。
     *
     * <p>用 {@link MobEffectCategory#BENEFICIAL}：它是自己的爆发窗口，不该被清负面擦掉；
     * 客户端 HUD / 渲染也靠 {@code hasEffect(SHADOW_DANCE)} 判断。</p>
     */
    public static final RegistryObject<MobEffect> SHADOW_DANCE = EFFECTS.register("shadow_dance",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x5B2C8D));

    /** 痛觉壁垒（挂在自己身上）：狂战士承伤流的减伤/护盾状态，同时是 V 键技能的持续时间来源。 */
    public static final RegistryObject<MobEffect> PAIN_BARRIER = EFFECTS.register("pain_barrier",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xC0392B));

    /**
     * 血爆无敌帧（挂在自己身上）。
     *
     * <p>它和血爆技能本体是两回事：那个由 Handler 的字段/冷却表达，这个只覆盖「爆发那几帧的无敌」。
     * 单独一条是为了让伤害拦截逻辑能只查「现在是否在无敌帧」而不必再算时间差——
     * 效果剩余时长本身就是时钟。</p>
     */
    public static final RegistryObject<MobEffect> BLOOD_BURST_INVULN = EFFECTS.register("blood_burst_invuln",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xE74C3C));

    /** 暴食之血（挂在自己身上）：吸血终结技的持续标记。 */
    public static final RegistryObject<MobEffect> GLUTTONOUS_BLOOD = EFFECTS.register("gluttonous_blood",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x8E0000));

    /** 猩红易伤（挂在目标身上）：猩红冲击波造成的易伤层数，等级 = 层数。用 NEUTRAL 以便上 BOSS 身。 */
    public static final RegistryObject<MobEffect> CRIMSON_WEAKNESS = EFFECTS.register("crimson_weakness",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0xA93226));

    /** 血债血偿（挂在自己身上）：狂战士通用树终端的爆发状态。 */
    public static final RegistryObject<MobEffect> BLOOD_FOR_BLOOD = EFFECTS.register("blood_for_blood",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x641E16));

    // ==================================================================
    // P2-1 剑士共享基础层：4 个状态标记
    //
    // 全部是<b>挂在自己身上</b>的增益，所以一律 {@link MobEffectCategory#BENEFICIAL}
    // （与 P1 同一口径：自己的爆发/防御窗口不该被「清除负面效果」顺手擦掉）。
    // 同样只做状态显示 + 客户端渲染/时长判据，不带数值副作用——真实逻辑在对应 Handler 里。
    // ⚠ 这四个 id 与 {@code SkillNode} 的节点 id 同名，属于有意对齐：效果名 = 技能名，
    //   HUD 与技能树读同一套字符串，不用维护映射表。
    // ==================================================================

    /** 盾誓（挂在自己身上）：剑士盾卫流 A 线终端的持续状态，同时是其持续时间来源。 */
    public static final RegistryObject<MobEffect> BULWARK_VOW = EFFECTS.register("bulwark_vow",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xE6B800));

    /** 不动如山（挂在自己身上）：剑士盾卫流 B 线终端的防御窗口，客户端靠它画减伤表现。 */
    public static final RegistryObject<MobEffect> IMMOVABLE_FORTRESS = EFFECTS.register("immovable_fortress",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x8E9BA8));

    /** 破势突刺（挂在自己身上）：剑士剑势流 A 线终端的攻击强化窗口。 */
    public static final RegistryObject<MobEffect> STANCE_BREAKER_THRUST = EFFECTS.register("stance_breaker_thrust",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x38B6FF));

    /** 刃之余震（挂在自己身上）：剑士剑势流 B 线终端的余震层数/持续时间标记。 */
    public static final RegistryObject<MobEffect> BLADE_AFTERSHOCK = EFFECTS.register("blade_aftershock",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x00E5FF));

    // ==================================================================
    // P2-2 游侠共享基础层：4 个状态标记
    //
    // 分类口径与 P1 / P2-1 完全一致（别再改）：
    //   - 挂在<b>自己</b>身上的增益 → {@link MobEffectCategory#BENEFICIAL}，
    //     避免被「清除负面效果」的能力顺手擦掉；
    //   - 挂在<b>目标</b>身上的标记 → {@link MobEffectCategory#NEUTRAL}，
    //     因为整合包里不少 BOSS 会拒绝负面效果，用 HARMFUL 会导致标记根本挂不上、玩家看不到提示。
    // 同样只做状态显示 + 客户端渲染/时长判据，不带数值副作用——真实逻辑在 Wave 2 的 RangerHandler 里。
    // ⚠ 与 P2-1 同一条「有意对齐」：id 与 {@code SkillNode} 的节点名/语义对齐，
    //   效果名 = 技能表现名，HUD 与技能树读同一套字符串，不维护映射表。
    // ==================================================================

    /**
     * 致命一箭就绪（挂在自己身上）：游侠极限流 A 线终端的「下一箭强化」窗口。
     *
     * <p>用 {@link MobEffectCategory#BENEFICIAL}：它是自己的爆发窗口。
     * 客户端 HUD 靠 {@code hasEffect(DEADEYE_READY)} 判断要不要画准星高亮，
     * 剩余时长本身就是倒计时，不需要额外同步字段。</p>
     */
    public static final RegistryObject<MobEffect> DEADEYE_READY = EFFECTS.register("deadeye_ready",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xFF4500));

    /** 狩猎标记（挂在目标身上）：被游侠锁定的目标，NEUTRAL 以便能上 BOSS 身。 */
    public static final RegistryObject<MobEffect> HUNTING_MARK = EFFECTS.register("hunting_mark",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0xD4AF37));

    /** 伏特麻痹（挂在目标身上）：迅捷流伏特箭造成的短时麻痹/迟滞，等级可表示强度。用 NEUTRAL 以便上 BOSS 身。 */
    public static final RegistryObject<MobEffect> VOLT_PARALYZE = EFFECTS.register("volt_paralyze",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0x00D4FF));

    /** 狩猎陷阱易伤（挂在目标身上）：踩中狩猎陷阱后的易伤层数，等级 = 层数。用 NEUTRAL 以便上 BOSS 身。 */
    public static final RegistryObject<MobEffect> HUNTING_TRAP_VULN = EFFECTS.register("hunting_trap_vuln",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0xFF6B35));

    // ==================================================================
    // P2-3 牧师 / 魔法师共享基础层：7 个状态标记
    //
    // 分类口径与 P1 / P2-1 / P2-2 完全一致（别再改）：
    //   - 挂在<b>自己</b>身上的增益 → {@link MobEffectCategory#BENEFICIAL}，
    //     避免被「清除负面效果」的能力顺手擦掉；
    //   - 挂在<b>目标</b>身上的标记 → {@link MobEffectCategory#NEUTRAL}，
    //     因为整合包里不少 BOSS 会拒绝负面效果，用 HARMFUL 会导致标记根本挂不上、玩家看不到提示。
    // 同样只做状态显示 + 客户端渲染/时长判据，不带数值副作用——真实逻辑在 Wave 2 的
    // PriestHandler / MagicianHandler 里。
    // ⚠ 与 P2-1 / P2-2 同一条「有意对齐」：id 与 {@code SkillNode} 的节点 id 同名，
    //   效果名 = 技能名，HUD 与技能树读同一套字符串，不维护映射表。
    // ==================================================================

    /**
     * 神圣干预（挂在自己身上）：牧师光牧 A 线终端的持续状态。
     *
     * <p>用 {@link MobEffectCategory#BENEFICIAL}：它是自己的施法窗口，不该被清负面擦掉；
     * 客户端 HUD 靠 {@code hasEffect(DIVINE_INTERVENTION)} 判断要不要画神圣光柱，
     * 剩余时长本身就是倒计时，不需要额外同步字段。</p>
     */
    public static final RegistryObject<MobEffect> DIVINE_INTERVENTION = EFFECTS.register("divine_intervention",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xFFF3B0));

    /** 痛苦诅咒（挂在目标身上）：暗牧 A 线的持续减益标记。用 NEUTRAL 以便能上 BOSS 身。 */
    public static final RegistryObject<MobEffect> CURSE_OF_AGONY = EFFECTS.register("curse_of_agony",
            () -> new MarkerEffect(MobEffectCategory.NEUTRAL, 0x6A0DAD));

    /** 绝望领域（挂在自己身上）：牧师暗牧 A 线终端的领域持续时间来源，客户端据此画领域范围。 */
    public static final RegistryObject<MobEffect> DOMAIN_OF_DESPAIR = EFFECTS.register("domain_of_despair",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x4B0082));

    /** 狂热献祭（挂在自己身上）：牧师暗牧 B 线终端的爆发/代价窗口标记。 */
    public static final RegistryObject<MobEffect> FANATIC_SACRIFICE = EFFECTS.register("fanatic_sacrifice",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xB22222));

    /** 奥术法阵（挂在自己身上）：魔法师魔符 A 线终端的法阵持续时间来源，客户端据剩余时长淡出。 */
    public static final RegistryObject<MobEffect> ARCANE_MATRIX = EFFECTS.register("arcane_matrix",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x00BFFF));

    /** 剑刃风暴（挂在自己身上）：魔法师魔剑士 A 线终端的爆发窗口，客户端据此画刃影效果。 */
    public static final RegistryObject<MobEffect> ARCANE_SWORD_STORM = EFFECTS.register("arcane_sword_storm",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x7B68EE));

    /**
     * 奥术流转（挂在自己身上）：魔法师通用树根的魔力回流标记。
     *
     * <p>它是通用树的被动表现，两条流派都能点，所以不挂在任何流派专属状态上。
     * 用 {@link MobEffectCategory#BENEFICIAL}：中立强化不该被清负面擦掉。</p>
     */
    public static final RegistryObject<MobEffect> ARCANE_FLOW = EFFECTS.register("arcane_flow",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0x40E0D0));

    /**
     * 盛宴（挂在自己身上）：厨师宴席带来的持续增益标记。
     *
     * <p>用 {@link MobEffectCategory#BENEFICIAL}：自己的增益不该被清负面擦掉。
     * 数值逻辑（回血、饱食消耗、减益缩短、耐力恢复）全部在 {@code cooking.FeastEffectHandler}，
     * 这里只做状态显示与时长载体。</p>
     */
    public static final RegistryObject<MobEffect> FEAST = EFFECTS.register("feast",
            () -> new MarkerEffect(MobEffectCategory.BENEFICIAL, 0xE6A23C));

    private ModEffects() {
    }

    public static void register(IEventBus bus) {
        EFFECTS.register(bus);
    }

    /**
     * 纯状态占位效果。
     *
     * <p>⚠ 坑：1.20.1 的 {@code MobEffect(MobEffectCategory, int)} 构造函数是 {@code protected}，
     * 不能直接 {@code new MobEffect(...)}，必须开子类转一手（早期版本的公开构造是 1.20.2+ 才有的）。</p>
     */
    private static final class MarkerEffect extends MobEffect {
        private MarkerEffect(MobEffectCategory category, int color) {
            super(category, color);
        }
    }
}
