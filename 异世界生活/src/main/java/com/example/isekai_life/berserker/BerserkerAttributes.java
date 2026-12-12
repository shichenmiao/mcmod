package com.example.isekai_life.berserker;

import com.example.isekai_life.berserker.BerserkerMath.ModifierSample;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 护甲压制的落地层：一条把 {@code generic.armor} 乘成 0 的属性修饰器。
 *
 * <h2>为什么是修饰器，而不是「把甲脱下来」</h2>
 * 卸甲方案要处理「还甲 / 死亡还甲 / 跨维度迁移 / 退出重进还原 / 复制物品」一整套，
 * 而这套逻辑本身就是刷物品 bug 的温床。修饰器方案下玩家的装备栏一秒都没变过——
 * 装备还在、附魔还在、匠魂词条还在，只是护甲点数不参与减伤计算。
 *
 * <p>代价是观感弱：护甲条变 0 但东西还在背包里，必须有 tooltip 和 HUD 说明，
 * 否则玩家会以为装备坏了。</p>
 *
 * <h2>为什么用 transient 修饰器</h2>
 * {@code addTransientModifier} 不写进玩家 NBT。这样即使出现「退出时状态没清干净」，
 * 下次进游戏也不会带着一条永久的 0 甲复活——重登就是天然的 reconcile。
 * 这是「永久 0 甲」这个恶性 bug 的最后一道防线。
 */
public final class BerserkerAttributes {

    /**
     * 归零修饰器的固定 UUID。
     *
     * <p>固定值是为了让 {@code hasModifier} / {@code removeModifier} 在任何时刻都能找到它，
     * 不用在别处存一份引用（存引用就会在重登 / 克隆时丢失）。</p>
     */
    public static final UUID ARMOR_NULL_ID = UUID.fromString("4a1b2c3d-0001-4000-8000-00000000beef");

    /** 修饰器名字，只用于 F3 调试显示。 */
    public static final String ARMOR_NULL_NAME = "isekai_berserker_armor_null";

    /**
     * MULTIPLY_TOTAL 的 -1.0：最终值 ×(1 + (-1)) = 0。
     *
     * <p>这一条对其它模组的加法/乘法修饰器<b>排列顺序不敏感</b>：无论它排在哪，
     * 乘 0 之后结果恒为 0。所以不需要跟匠魂 / 新生魔艺的属性修饰器抢优先级。</p>
     */
    public static final AttributeModifier ARMOR_NULL = new AttributeModifier(
            ARMOR_NULL_ID, ARMOR_NULL_NAME, -1.0D, AttributeModifier.Operation.MULTIPLY_TOTAL);

    /** {@code generic.armor} 的 RangedAttribute 区间是 [0, 30]，采样时按它 clamp。 */
    public static final double ARMOR_MIN = 0.0D;
    public static final double ARMOR_MAX = 30.0D;

    private BerserkerAttributes() {
    }

    /**
     * 采样「如果我不在，这个实体的护甲是多少」。
     *
     * <p>不能直接读 {@code getAttributeValue(Attributes.ARMOR)}——技能生效时它恒为 0。</p>
     */
    public static double armorWithoutSelf(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR);
        if (instance == null) {
            return 0.0D;
        }
        List<ModifierSample> samples = new ArrayList<>();
        for (AttributeModifier modifier : instance.getModifiers()) {
            samples.add(new ModifierSample(
                    modifier.getId().toString(),
                    modifier.getAmount(),
                    operationIndex(modifier.getOperation())));
        }
        return BerserkerMath.attributeValue(
                instance.getBaseValue(), samples, ARMOR_NULL_ID.toString(), ARMOR_MIN, ARMOR_MAX);
    }

    /** 护甲韧性，只用于 {@code /isekai state} 输出验收数字。 */
    public static double toughness(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR_TOUGHNESS);
        return instance == null ? 0.0D : instance.getValue();
    }

    /**
     * 把 MC 的运算枚举翻译成 {@link BerserkerMath} 的序号。
     *
     * <p>⚠ 坑：{@code Operation} 的 ordinal 恰好是 ADDITION=0 / MULTIPLY_BASE=1 /
     * MULTIPLY_TOTAL=2，但直接写 {@code operation.ordinal()} 会让代码依赖枚举顺序。
     * 显式 switch 更安全，也顺便挡住未来 MC 版本加新运算的情况。</p>
     */
    private static int operationIndex(AttributeModifier.Operation operation) {
        return switch (operation) {
            case ADDITION -> BerserkerMath.OP_ADDITION;
            case MULTIPLY_BASE -> BerserkerMath.OP_MULTIPLY_BASE;
            case MULTIPLY_TOTAL -> BerserkerMath.OP_MULTIPLY_TOTAL;
        };
    }

    /** 幂等地挂上归零修饰器（效率 0 = 护甲全部换血）；已经挂过就直接返回，不重复添加。 */
    public static void applyArmorNull(LivingEntity entity) {
        applyArmorEfficiency(entity, 0.0D);
    }

    /**
     * 按「护甲效率」挂修饰器：1.0 = 不挂（护甲正常），0.0 = 归零，0.40 = 只发挥 40%。
     *
     * <p>每次调用都先摘旧修饰器再按新效率重新挂：修饰器的数值是 {@code efficiency - 1}，
     * 换了形态却不换数值的话，会出现「已经学了血魔之怒，护甲却还是 0」——
     * 这类状态残留只能靠「先摘后挂」避免。</p>
     *
     * <p>加了一步「已经是这个效率就直接返回」：{@code onPlayerTick} 每 tick 都会调用它，
     * 无脑先摘后挂会每 tick 触发一次属性脏标记，白白让其它模组重算护甲。</p>
     */
    public static void applyArmorEfficiency(LivingEntity entity, double efficiency) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR);
        if (instance == null) {
            return;
        }
        double target = Math.max(0.0D, Math.min(1.0D, efficiency));
        if (Math.abs(armorEfficiency(entity) - target) < 1.0E-6D) {
            return;
        }
        if (instance.hasModifier(ARMOR_NULL)) {
            instance.removeModifier(ARMOR_NULL_ID);
        }
        if (target >= 1.0D) {
            return;
        }
        instance.addTransientModifier(armorModifier(target));
    }

    /** 按效率造一条 MULTIPLY_TOTAL 修饰器（数值 = 效率 - 1）。 */
    public static AttributeModifier armorModifier(double efficiency) {
        return new AttributeModifier(
                ARMOR_NULL_ID,
                ARMOR_NULL_NAME,
                BerserkerMath.armorEfficiencyModifier(efficiency),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    /** 当前这条修饰器让护甲只剩多少效率（没有修饰器时是 1.0）。 */
    public static double armorEfficiency(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR);
        if (instance == null) {
            return 1.0D;
        }
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (modifier.getId().equals(ARMOR_NULL_ID)) {
                return 1.0D + modifier.getAmount();
            }
        }
        return 1.0D;
    }

    /** 幂等地摘掉护甲效率修饰器；没有就什么都不做。 */
    public static void removeArmorNull(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR);
        if (instance != null && instance.hasModifier(ARMOR_NULL)) {
            instance.removeModifier(ARMOR_NULL_ID);
        }
    }

    /** 当前是否挂着护甲效率修饰器（换血形态或血魔之怒都会有）。 */
    public static boolean hasArmorModifier(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR);
        return instance != null && instance.hasModifier(ARMOR_NULL);
    }

    /** 旧名兼容：等价于 {@link #hasArmorModifier}。 */
    public static boolean hasArmorNull(LivingEntity entity) {
        return hasArmorModifier(entity);
    }
}
