package com.example.isekai_life.skill;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

import java.util.UUID;

/**
 * 游侠的属性落地层：只有护甲效率一条修饰器。
 *
 * <p>伤害侧（造成/受到）不走属性，走 {@code LivingHurtEvent}：
 * 「受到伤害翻倍」不是属性系统的语义（那是抗性/护甲做的事），
 * 而「造成伤害 +100%」如果挂 {@code generic.attack_damage}，箭矢伤害完全吃不到
 * （箭伤害来自弹射物自身）。两个都放在受伤事件里结算，口径才统一。</p>
 *
 * <p>UUID 与狂战士 / 刺客都不同：三个职业互斥、不会同时生效，但换职业时
 * 各自摘各自的修饰器，用不同 UUID 才不会互相踩踏。</p>
 */
public final class RangerAttributes {

    /** 游侠护甲效率修饰器的固定 UUID。 */
    public static final UUID ARMOR_ID = UUID.fromString("4a1b2c3d-0004-4000-8000-00000000beef");
    public static final String ARMOR_NAME = "isekai_ranger_armor";

    private RangerAttributes() {
    }

    /** 按效率挂护甲修饰器（1.0 = 不挂；0.0 = 护甲完全失效）。 */
    public static void applyArmorEfficiency(LivingEntity entity, double efficiency) {
        AttributeInstance instance = entity.getAttribute(Attributes.ARMOR);
        if (instance == null) {
            return;
        }
        double target = Math.max(0.0D, Math.min(1.0D, efficiency));
        if (Math.abs(armorEfficiency(entity) - target) < 1.0E-6D) {
            return;
        }
        if (instance.hasModifier(modifier())) {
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
        if (instance != null && instance.hasModifier(modifier())) {
            instance.removeModifier(ARMOR_ID);
        }
    }

    private static AttributeModifier modifier() {
        return new AttributeModifier(ARMOR_ID, ARMOR_NAME, 0.0D,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
    }
}
