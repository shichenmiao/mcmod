package com.example.isekai_life.skill;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.UUID;

/**
 * 刺客的属性落地层：护甲效率修饰器 + 潜行移速修饰器。
 *
 * <h2>为什么和狂战士用两条不同的 UUID</h2>
 * 两者都改 {@code generic.armor}，但职业互斥、不会同时生效。用不同 UUID 的好处是：
 * 切换职业时一边摘自己的、一边挂自己的，不会出现「狂战士摘护甲时把刺客的 20% 也一起摘掉」
 * 这种跨模块互相踩踏。{@link #applyArmorEfficiency} 内部先摘后挂，保证不残留旧倍率。
 *
 * <h2>移速</h2>
 * {@code MULTIPLY_TOTAL = +0.50} 表示「最终移速 ×1.5」。只在潜行且未被发现时挂；
 * 不潜行 / 被发现 / 遗忘技能都会摘掉——所有退出路径都必须经过 {@link #removeSneakSpeed}。
 */
public final class AssassinAttributes {

    /** 刺客护甲效率修饰器的固定 UUID（与狂战士的不同）。 */
    public static final UUID ARMOR_ID = UUID.fromString("4a1b2c3d-0002-4000-8000-00000000beef");
    public static final String ARMOR_NAME = "isekai_assassin_armor";

    /** 潜行移速修饰器的固定 UUID。 */
    public static final UUID SPEED_ID = UUID.fromString("4a1b2c3d-0003-4000-8000-00000000beef");
    public static final String SPEED_NAME = "isekai_assassin_sneak_speed";

    private AssassinAttributes() {
    }

    /**
     * 按效率挂护甲修饰器（1.0 = 不挂）。
     *
     * <p>先摘后挂 + 「已经是目标效率就直接返回」：{@code onPlayerTick} 每 tick 都会调用它，
     * 无脑重挂会每 tick 触发一次属性脏标记。</p>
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
        if (instance.hasModifier(armorModifier(0.0D))) {
            instance.removeModifier(ARMOR_ID);
        }
        if (target >= 1.0D) {
            return;
        }
        instance.addTransientModifier(new AttributeModifier(
                ARMOR_ID, ARMOR_NAME,
                com.example.isekai_life.berserker.BerserkerMath.armorEfficiencyModifier(target),
                AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    /** 当前这条修饰器让护甲只剩多少效率（没有修饰器时是 1.0）。 */
    public static double armorEfficiency(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR);
        if (instance == null) {
            return 1.0D;
        }
        for (AttributeModifier modifier : instance.getModifiers()) {
            if (modifier.getId().equals(ARMOR_ID)) {
                return 1.0D + modifier.getAmount();
            }
        }
        return 1.0D;
    }

    public static void removeArmor(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR);
        if (instance != null && instance.hasModifier(armorModifier(0.0D))) {
            instance.removeModifier(ARMOR_ID);
        }
    }

    /** 挂潜行移速（幂等）：{@code MULTIPLY_TOTAL = bonus}，+0.5 → 最终 ×1.5。 */
    public static void applySneakSpeed(LivingEntity entity, double bonus) {
        AttributeInstance instance = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        if (instance == null || bonus <= 0.0D) {
            return;
        }
        if (instance.hasModifier(speedModifier(bonus))) {
            return;
        }
        if (instance.hasModifier(speedModifier(0.0D))) {
            instance.removeModifier(SPEED_ID);
        }
        instance.addTransientModifier(speedModifier(bonus));
    }

    public static void removeSneakSpeed(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        if (instance != null && instance.hasModifier(speedModifier(0.0D))) {
            instance.removeModifier(SPEED_ID);
        }
    }

    public static boolean hasSneakSpeed(LivingEntity entity) {
        AttributeInstance instance = entity.getAttribute(Attributes.MOVEMENT_SPEED);
        return instance != null && instance.hasModifier(speedModifier(0.0D));
    }

    private static AttributeModifier armorModifier(double efficiency) {
        return new AttributeModifier(ARMOR_ID, ARMOR_NAME,
                com.example.isekai_life.berserker.BerserkerMath.armorEfficiencyModifier(efficiency),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }

    private static AttributeModifier speedModifier(double bonus) {
        return new AttributeModifier(SPEED_ID, SPEED_NAME,
                Math.max(0.0D, bonus), AttributeModifier.Operation.MULTIPLY_TOTAL);
    }
}
