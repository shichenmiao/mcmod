package com.example.isekai_life.backpack;

import com.example.isekai_life.profession.Profession;

import javax.annotation.Nullable;

/**
 * 异世界行囊纯逻辑与数值规则（零 Minecraft 运行时类依赖，供 {@code SelfCheck} 直接断言）。
 *
 * <h2>为什么单格大堆叠上限取 127 而不是 128</h2>
 * 字节码核对 1.20.1 {@code FriendlyByteBuf#writeItemStack} 与 {@code readItem}：
 * 原版容器槽同步网络包直接调用 {@code writeByte(stack.getCount())} 与有符号 {@code readByte()}。
 * 一旦槽内 {@code ItemStack} 数量达到 128，有符号字节溢出为 {@code -128}，客户端反序列化后判定
 * {@code count <= 0} 变成空栈，界面图标凭空消失。封顶 {@code 127} 时完全兼容原版容器网络同步与角标渲染。
 */
public final class BackpackRules {

    /** 兼容 1.20.1 FriendlyByteBuf#writeByte 有符号正字节上限的单格绝对封顶。 */
    public static final int MAX_EXPANDED_STACK_SIZE = 127;

    /** 扩容插件倍率（64 * 2 -> 钳制到 127；16 * 2 -> 32）。 */
    public static final int STACK_PLUGIN_MULTIPLIER = 2;

    /** 炼药师【恒温炼金箱】对同药效 NBT 单瓶药剂的专属叠放上限。 */
    public static final int ALCHEMIST_POTION_STACK_LIMIT = 8;

    /** 厨师【恒鲜飨宴食盒】对野战盛宴箱（原上限 4）的专属叠放上限。 */
    public static final int CHEF_FEAST_CRATE_STACK_LIMIT = 16;

    /** 铭文师【秘法铭文匣】灵墨经验储槽上限（精确对应原版 0→30 级总经验 1395）。 */
    public static final int MAX_STORED_XP = 1395;

    /** 铭文匣拾取经验球时的凝萃比例（30%）。 */
    public static final double RUNESMITH_XP_SIPHON_RATIO = 0.30D;

    /** 编织工【星纬织造行囊】随身魔源缓冲池上限。 */
    public static final int MAX_WEAVER_SOURCE_BUFFER = 500;

    /** 编织工行囊每次修补织物饰品消耗的魔源缓冲与恢复耐久量。 */
    public static final int WEAVER_REPAIR_COST = 15;
    public static final int WEAVER_REPAIR_AMOUNT = 6;

    /** 锻造师【匠魂军械匣】脱战保养恢复耐久量。 */
    public static final int FORGESMITH_POWDER_REPAIR = 25;
    public static final int FORGESMITH_INGOT_REPAIR = 60;

    /** 厨师【恒鲜飨宴食盒】自动进食触发线与暴食反噬安全救援线（1000 tick 反噬前 4 秒 = 920 tick）。 */
    public static final int CHEF_AUTO_FEED_HUNGER = 14;
    public static final int GLUTTONY_SAFE_FEED_TICK = 920;
    public static final float CHEF_STAMP_DURATION_MULTIPLIER = 1.20F;

    /** 磁吸半径：基础 5 格，矿工包开启矿瞳期间翻倍为 10 格。 */
    public static final double BASE_MAGNET_RADIUS = 5.0D;
    public static final double MINER_SIGHT_MAGNET_RADIUS = 10.0D;

    /** 挂件常量：旅人风向铃、微光矿灯、招财黑猫铃、公会资深铭牌、羽落缓降扣。 */
    public static final int OUT_OF_COMBAT_TICKS = 100; // 5 秒
    public static final double WIND_BELL_SPEED_BONUS = 0.15D;
    public static final double WIND_BELL_STEP_BONUS = 0.5D;
    public static final int MINER_LANTERN_LIGHT_THRESHOLD = 6;
    public static final double LUCKY_CAT_LUCK_BONUS = 1.0D;
    public static final double SENIOR_BADGE_REWARD_BONUS = 0.10D;
    public static final float FEATHER_CLASP_FALL_REDUCTION = 0.25F;

    /** 过滤拾取模式：0=匹配包内已有物品，1=矿石与生产材料优先，2=暂停自动入包。 */
    public static final int FILTER_MATCH_EXISTING = 0;
    public static final int FILTER_ORES_AND_MATERIALS = 1;
    public static final int FILTER_DISABLED = 2;

    public static boolean sortedStacksFit(int requiredSlots, int availableSlots) {
        return requiredSlots <= availableSlots;
    }

    private BackpackRules() {
    }

    /** 循环切换过滤模式（0 → 1 → 2 → 0），非法输入归一化到 0。 */
    public static int normalizeFilterMode(int mode) {
        if (mode < FILTER_MATCH_EXISTING || mode > FILTER_DISABLED) {
            return FILTER_MATCH_EXISTING;
        }
        return mode;
    }

    public static int nextFilterMode(int current) {
        return (normalizeFilterMode(current) + 1) % 3;
    }

    /** 校验该玩家的副职业是否能激活给定行囊的专属被动。 */
    public static boolean isProfessionPassiveActive(@Nullable BackpackKind kind, @Nullable Profession playerProfession) {
        if (kind == null || !kind.isProfessionPack() || playerProfession == null || !playerProfession.isReal()) {
            return false;
        }
        return kind.profession() == playerProfession;
    }

    /**
     * 计算行囊主槽对特定物品的实际最大堆叠数。
     *
     * @param kind               行囊规格
     * @param professionActive   佩戴者/打开者是否匹配该行囊的副职业
     * @param hasStackPlugin     是否安装了扩容压缩插件
     * @param vanillaMaxStack    物品原版最大堆叠（1 ~ 64）
     * @param isStackablePotion  是否为允许在炼金箱叠放的药剂（成装魔药/水晶瓶/油膏罐/原版药水）
     * @param isMetalOrOre       是否为金属锭/粗矿/矿块
     * @param isFood             是否为可食用食物
     * @param isFeastCrate       是否为厨师野战盛宴箱
     * @param isRuneGem          是否为铭文师符文宝石
     */
    public static int effectiveSlotLimit(BackpackKind kind,
                                         boolean professionActive,
                                         boolean hasStackPlugin,
                                         int vanillaMaxStack,
                                         boolean isStackablePotion,
                                         boolean isMetalOrOre,
                                         boolean isFood,
                                         boolean isFeastCrate,
                                         boolean isRuneGem) {
        int safeVanilla = Math.max(1, Math.min(64, vanillaMaxStack));
        if (kind == BackpackKind.ALCHEMIST && professionActive && isStackablePotion) {
            return Math.max(safeVanilla, ALCHEMIST_POTION_STACK_LIMIT);
        }
        if (safeVanilla <= 1) {
            return 1;
        }
        if (kind == BackpackKind.CHEF && professionActive && isFeastCrate) {
            return CHEF_FEAST_CRATE_STACK_LIMIT;
        }
        int multiplier = hasStackPlugin ? STACK_PLUGIN_MULTIPLIER : 1;
        if (professionActive) {
            if (kind == BackpackKind.FORGESMITH && isMetalOrOre) {
                multiplier = Math.max(multiplier, 2);
            } else if (kind == BackpackKind.CHEF && isFood) {
                multiplier = Math.max(multiplier, 2);
            } else if (kind == BackpackKind.RUNESMITH && isRuneGem) {
                multiplier = Math.max(multiplier, 2);
            }
        }
        return Math.min(MAX_EXPANDED_STACK_SIZE, safeVanilla * multiplier);
    }

    /** 计算当前生效的磁吸半径（潜行或未激活时返回 0）。 */
    public static double effectiveMagnetRadius(BackpackKind kind,
                                               boolean professionActive,
                                               boolean hasMagnetPlugin,
                                               boolean isSneaking,
                                               boolean minerSightActive) {
        if (isSneaking) {
            return 0.0D;
        }
        boolean minerSightBoost = kind == BackpackKind.MINER && professionActive && minerSightActive;
        if (!hasMagnetPlugin && !minerSightBoost) {
            return 0.0D;
        }
        return minerSightBoost ? MINER_SIGHT_MAGNET_RADIUS : BASE_MAGNET_RADIUS;
    }

    /**
     * 铭文师【灵墨储经验】分流计算。
     *
     * @param orbXp         本次经验球总经验
     * @param currentStored 当前行囊已存经验
     * @return 长度 2 的数组：{@code [存入行囊的经验, 留给玩家自身的经验]}，恒满足两者之和 == orbXp
     */
    public static int[] splitRunesmithXp(int orbXp, int currentStored) {
        if (orbXp <= 0) {
            return new int[]{0, Math.max(0, orbXp)};
        }
        int clampedStored = Math.max(0, Math.min(MAX_STORED_XP, currentStored));
        int capacityLeft = MAX_STORED_XP - clampedStored;
        if (capacityLeft <= 0) {
            return new int[]{0, orbXp};
        }
        int desired = (int) Math.round(orbXp * RUNESMITH_XP_SIPHON_RATIO);
        if (desired <= 0 && orbXp >= 3) {
            desired = 1;
        }
        int toPack = Math.min(capacityLeft, Math.min(orbXp, desired));
        return new int[]{toPack, orbXp - toPack};
    }

    /** 【公会资深铭牌】委托金币加成（+10%，至少 +1 铜当基数 >= 5）。 */
    public static int applySeniorBadgeBonus(int baseReward, boolean hasSeniorBadge) {
        if (baseReward <= 0 || !hasSeniorBadge) {
            return Math.max(0, baseReward);
        }
        int bonus = (int) Math.round(baseReward * SENIOR_BADGE_REWARD_BONUS);
        if (bonus <= 0 && baseReward >= 5) {
            bonus = 1;
        }
        return baseReward + bonus;
    }

    /** 【羽落缓降扣】摔落伤害折算（减免 25%）。 */
    public static float applyFeatherFallDamage(float incomingFallDamage, boolean hasFeatherClasp) {
        if (incomingFallDamage <= 0.0F) {
            return 0.0F;
        }
        if (!hasFeatherClasp) {
            return incomingFallDamage;
        }
        return incomingFallDamage * (1.0F - FEATHER_CLASP_FALL_REDUCTION);
    }

    /** 厨师食盒延长带印记料理增益时长（+20%）。 */
    public static int scaleChefStampDuration(int baseTicks, boolean active) {
        if (baseTicks <= 0 || !active) {
            return Math.max(0, baseTicks);
        }
        return Math.round(baseTicks * CHEF_STAMP_DURATION_MULTIPLIER);
    }
}
