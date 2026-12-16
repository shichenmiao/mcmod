package com.example.isekai_life.brewing;

/**
 * 炼药锅的<b>纯规则</b>：容量、阶段顺序、投放上限、产量。
 *
 * <h2>为什么这些数不写在方块类里</h2>
 * 本工程路径含中文，Gradle 的 Test worker 起不来，所有断言只能挂在 {@code gradlew selfCheck}
 * 的纯 Java main 上。方块类一旦 import 了 {@code Level}/{@code BlockPos}，就没法在自检里 new 出来。
 * 所以凡是「能被算错」的整数关系（容量够不够、还能不能投、出几瓶）一律抽到这里，
 * {@link BrewingCauldronBlockEntity} 只做「把 NBT 读出来喂给这里」的搬运工。
 *
 * <h2>容量模型（按「种类」算，不按「个数」算）</h2>
 * <pre>
 *   容量 = 药力剂<b>种类数</b> × 每种容量 + 天赋加成   （默认每种 4，见 Config.BREWING_CAPACITY_PER_POWER）
 *   占用 = 药效剂数量 + 增强剂数量
 *   占用 &lt;= 容量 才能继续投
 * </pre>
 *
 * <p>药力剂按种类去重：同一种药力剂（比如下界疣）一锅只能投一次。这条是上一版没有的——
 * 上一版允许反复投同一颗下界疣堆容量，于是「容量」实际等于「你带了多少颗疣」，
 * 玩家带一整组就能把上限拉满，多效果之间的取舍就不存在了。改成按种类之后，容量变成一种
 * <b>配方发现</b>资源：再找出一种能当基底的药力剂，比多带一叠疣更有意义。</p>
 *
 * <p>代价是原版只有下界疣一种药力剂，所以默认每种容量给到 4：一锅最多 4 剂材料，
 * 够做「双效果 + 双增强」。整合包里引入了别的药力剂时，每种再加 4。</p>
 *
 * <p>「药效剂和增强剂共用一个池子」是有意的：如果分开算，玩家会用 1 种药力剂换
 * 「无限增强剂」，而增强剂在原版里正是最便宜、最容易量产的那一档（红石粉）。</p>
 */
public final class BrewingRules {

    /** 一锅最多几种药力剂。上限存在的意义是给「容量」一个天花板，避免药水无限叠效果。 */
    public static double potency(boolean alchemist,int count,boolean stable) {
        return stable?1.0:(alchemist?1.0:.60)*Math.max(.40,1-.15*Math.max(0,count-1));
    }

    public static int amplifier(int original,boolean alchemist,int count,boolean stable) {
        return stable?original:Math.max(0,original-(alchemist?0:1)-(count>=3?1:0));
    }

    public static final int MAX_POWER_AGENTS = 4;

    /** 一锅最多几条药效（再多的效果在物品栏 tooltip 里已经读不完了）。 */
    public static final int MAX_EFFECT_AGENTS = 4;

    /** 每种材料最多投一次（药力剂/药效剂）；增强剂允许重复投。 */
    public static final int MAX_PER_INGREDIENT = 1;

    /** 修饰剂的三种语义，同样由原版数据反推得到。 */
    public enum ModifierKind {
        /** 换容器：普通药水 → 喷溅药水（火药）。 */
        SPLASH,
        /** 换容器：喷溅药水 → 滞留药水（龙息）。必须先有喷溅。 */
        LINGERING,
        /** 转化效果：迅捷 → 缓慢、夜视 → 隐身、治疗 → 伤害（发酵蜘蛛眼）。 */
        CORRUPT
    }

    /** 增强剂的两种语义，由原版数据反推得到。 */
    public enum EnhanceKind {
        /** 等级 +1（萤石粉）。注意原版「强效」药水的时长会同时**缩短**，判定不能要求时长不变。 */
        AMPLIFY,
        /** 时长变长（红石）。 */
        EXTEND
    }

    private BrewingRules() {
    }

    /**
     * 某个修饰剂现在能不能投。
     *
     * <p>这里<b>不</b>要求「龙息必须先投火药」。原版酿造台里龙息只对喷溅药水有配方，
     * 但炼药锅是一锅多效果、可以后补材料的容器：玩家投龙息的意思就是「我要滞留型」，
     * 结果也没有歧义（滞留 = 喷溅 + 龙息，原版两步合一步）。把这一步卡住，
     * 只会让「投龙息没反应」重新变成一个 bug 报告。</p>
     *
     * <p>真正的门禁在 {@code BrewingService}：锅里的药效必须真有「能被这剂修饰」的配方，
     * 否则拒绝投入（而不是投进去什么也不发生）。</p>
     */
    public static boolean canApplyModifier(ModifierKind kind) {
        return kind != null;
    }

    /**
     * 从「加增强剂前后的效果」反推增强剂语义（纯整数规则，可被自检直接跑）。
     *
     * <p>⚠ 这是上一版真正的坑：萤石粉把「力量 3:00 I」变成「力量 1:30 II」——
     * <b>等级 +1 的同时时长减半</b>。旧实现要求「只变等级、时长不变」才认成强化，
     * 于是萤石粉在扫描时被判定成「不是增强剂」，玩家投进去只会得到「不能投入炼药锅」。
     * 现在的判定是：<b>等级变高即强化</b>（时长怎么变都行），等级不变且时长变长才是延长。</p>
     *
     * @return 识别出的语义；两者都不满足（喷溅/变质/无配方）返回 {@code null}
     */
    public static EnhanceKind classifyEnhance(int beforeAmplifier, int beforeDuration,
                                              int afterAmplifier, int afterDuration) {
        if (afterAmplifier > beforeAmplifier) {
            return EnhanceKind.AMPLIFY;
        }
        if (afterAmplifier == beforeAmplifier && afterDuration > beforeDuration) {
            return EnhanceKind.EXTEND;
        }
        return null;
    }

    /**
     * 容量 = 药力剂种类数 × 每种容量 + 天赋加成。
     *
     * <p>参数由调用方注入（配置 + 炼药师天赋），本类保持零依赖、可被自检直接跑。</p>
     */
    public static int capacity(int powerTypes, int capacityPerAgent, int talentBonus) {
        int per = Math.max(1, capacityPerAgent);
        int types = Math.max(0, Math.min(powerTypes, MAX_POWER_AGENTS));
        return types * per + Math.max(0, talentBonus);
    }

    /** 已占用容量 = 药效剂 + 增强剂（兼容旧签名）。 */
    public static int used(int effectAgents, int enhanceAgents) {
        return used(effectAgents, enhanceAgents, 0);
    }

    /** 已占用容量 = 药效剂 + 增强剂 + 修饰剂。 */
    public static int used(int effectAgents, int enhanceAgents, int modifierAgents) {
        return Math.max(0, effectAgents) + Math.max(0, enhanceAgents) + Math.max(0, modifierAgents);
    }

    /** 还能再放几剂（负数一律按 0 报，界面与提示不必再判一次）。 */
    public static int remaining(int capacity, int effectAgents, int enhanceAgents) {
        return remaining(capacity, effectAgents, enhanceAgents, 0);
    }

    public static int remaining(int capacity, int effectAgents, int enhanceAgents, int modifierAgents) {
        return Math.max(0, Math.max(0, capacity) - used(effectAgents, enhanceAgents, modifierAgents));
    }

    /**
     * 现在还能不能投下一剂 {@code stage}。
     *
     * <p>规则顺序就是提示语的优先级：</p>
     * <ol>
     *   <li>药力剂只能在「还没投药效剂」时加——阶段不回退；</li>
     *   <li>药效剂要求锅里已有至少一种药力剂（没有容量就没有位置）；</li>
     *   <li>增强剂要求已有至少一条药效（否则没有东西可强化）；</li>
     *   <li>任何一剂都要占用一格容量。</li>
     * </ol>
     *
     * @param capacity    当前总容量（已含天赋加成）
     * @param effectLimit 药效条数上限（4 + 天赋加成）
     */
    public static boolean canInsert(BrewingStage stage, int powerTypes, int effectAgents,
                                    int enhanceAgents, int capacity, int effectLimit) {
        return canInsert(stage, powerTypes, effectAgents, enhanceAgents, 0, capacity, effectLimit);
    }

    /** 带修饰剂计数的完整版本（修饰剂同样占容量）。 */
    public static boolean canInsert(BrewingStage stage, int powerTypes, int effectAgents,
                                    int enhanceAgents, int modifierAgents, int capacity, int effectLimit) {
        if (stage == null) {
            return false;
        }
        switch (stage) {
            case POWER:
                // 上限与「阶段不回退」两件事都要判：已经有增强剂/修饰剂时也不能再补药力剂
                return powerTypes < MAX_POWER_AGENTS && effectAgents == 0 && enhanceAgents == 0
                        && modifierAgents == 0;
            case EFFECT:
                return powerTypes > 0
                        && effectAgents < effectLimit
                        && remaining(capacity, effectAgents, enhanceAgents, modifierAgents) > 0;
            case ENHANCE:
            case MODIFIER:
                return powerTypes > 0
                        && effectAgents > 0
                        && remaining(capacity, effectAgents, enhanceAgents, modifierAgents) > 0;
            default:
                return false;
        }
    }

    /**
     * 拒绝原因（翻译键）；能投时返回 {@code null}。
     *
     * <p>把「为什么不行」写在这里而不是散在 {@code BrewingService} 里：命令、方块、将来的漏斗
     * 自动化都读同一份判断，不会出现「界面说容量满了、实际还能投」这种两套口径。</p>
     */
    public static String rejectKey(BrewingStage stage, int powerTypes, int effectAgents,
                                  int enhanceAgents, int capacity, int effectLimit) {
        return rejectKey(stage, powerTypes, effectAgents, enhanceAgents, 0, capacity, effectLimit);
    }

    public static String rejectKey(BrewingStage stage, int powerTypes, int effectAgents,
                                  int enhanceAgents, int modifierAgents, int capacity, int effectLimit) {
        if (canInsert(stage, powerTypes, effectAgents, enhanceAgents, modifierAgents, capacity, effectLimit)) {
            return null;
        }
        switch (stage) {
            case POWER:
                if (powerTypes >= MAX_POWER_AGENTS) {
                    return "isekai.message.brewing.power_limit";
                }
                return "isekai.message.brewing.stage_closed_power";
            case EFFECT:
                if (powerTypes <= 0) {
                    return "isekai.message.brewing.need_power";
                }
                if (effectAgents >= effectLimit) {
                    return "isekai.message.brewing.effect_limit";
                }
                return "isekai.message.brewing.capacity_full";
            case ENHANCE:
            case MODIFIER:
                if (powerTypes <= 0) {
                    return "isekai.message.brewing.need_power";
                }
                if (effectAgents <= 0) {
                    return "isekai.message.brewing.need_effect";
                }
                return "isekai.message.brewing.capacity_full";
            default:
                return "isekai.message.brewing.unknown_stage";
        }
    }

    /** 能否起锅：有水、有热源由调用方判；规则层只判「至少 1 种药力 + 1 条药效」。 */
    public static boolean canBrew(int powerTypes, int effectAgents) {
        return powerTypes > 0 && effectAgents > 0;
    }

    /**
     * 水面显示档位（0..3）：一桶水 = 3 档 = 原版「一桶水装 3 瓶」的量。
     *
     * <p>总瓶数 {@code servings} 可以超过 3（等级与天赋的产量加成），此时每舀一瓶
     * 降 {@code 3/servings} 档——<b>每瓶等量降低</b>，而不是每瓶固定一档。
     * 用向上取整：只要还有剩，水面就至少 1 档，不会出现「显示空了还能舀」。</p>
     */
    public static int displayLevel(int servings, int served) {
        int total = Math.max(1, servings);
        int remaining = Math.max(0, total - Math.max(0, served));
        if (remaining == 0) {
            return 0;
        }
        return Math.min(3, (remaining * 3 + total - 1) / total);
    }

    /** 一锅出几瓶。基础 3 瓶（与原版酿造台一致），高等级炼药师 +1，天赋再 +（{@code talentBonus}）。 */
    public static int potionsPerBrew(int alchemistLevel, int talentBonus) {
        int base;
        if (alchemistLevel >= 6) {
            base = 5;
        } else if (alchemistLevel >= 3) {
            base = 4;
        } else {
            base = 3;
        }
        return Math.max(1, base + Math.max(0, talentBonus));
    }

    // ------------------------------------------------------------------
    // 矿工跨职业催化剂（地脉矿盐，无机催化剂）
    // ------------------------------------------------------------------

    /** 地脉矿盐的物品 id：矿工跨职业投进炼药锅的无机催化剂。 */
    public static final String LEYLINE_SALT_ID = "isekai_life:leyline_mineral_salt";

    /** 每份矿盐提供的稳定度上限加成。 */
    public static final int SALT_STABILITY_PER_ITEM = 15;

    /** 矿盐提供的稳定度上限加成封顶。 */
    public static final int SALT_STABILITY_CAP = 45;

    /** 每份矿盐降低炸釜风险的比例。 */
    public static final double SALT_RISK_REDUCTION_PER_ITEM = 0.25D;

    /** 炸釜风险倍率下限（最多减到 25%）。 */
    public static final double SALT_RISK_FLOOR = 0.25D;

    /** 是否为可识别的无机催化剂（同时接受完整 id 与裸路径）。 */
    public static boolean isInorganicCatalyst(String itemId) {
        return itemId != null
                && (LEYLINE_SALT_ID.equals(itemId) || "leyline_mineral_salt".equals(itemId));
    }

    /** 投入 {@code saltCount} 份矿盐后的稳定度上限加成：每份 +15，封顶 +45（负数按 0）。 */
    public static int stabilityBonusForCatalyst(int saltCount) {
        return Math.min(SALT_STABILITY_CAP, Math.max(0, saltCount) * SALT_STABILITY_PER_ITEM);
    }

    /**
     * 投入 {@code saltCount} 份矿盐后的炸釜风险倍率：每份线性降低 25%，
     * 最低 0.25（负数按 0 份处理）。
     */
    public static double explosionRiskMultiplier(int saltCount) {
        double multiplier = 1.0D - SALT_RISK_REDUCTION_PER_ITEM * Math.max(0, saltCount);
        return Math.max(SALT_RISK_FLOOR, multiplier);
    }
}
