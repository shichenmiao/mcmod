package com.hm.tachiaddon.animations;

import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.property.AnimationProperty.ActionAnimationProperty;
import yesman.epicfight.api.animation.property.AnimationProperty.AttackPhaseProperty;
import yesman.epicfight.api.animation.property.MoveCoordFunctions;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.collider.MultiOBBCollider;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.damagesource.StunType;

public final class StaffFengChuanHuaAnimation extends AttackAnimation {
    public static final float BASE_DAMAGE = 1.3F;

    public StaffFengChuanHuaAnimation(AnimationAccessor<StaffFengChuanHuaAnimation> accessor) {
        super(0.05F, accessor, Armatures.BIPED,
                new Phase(0.0F, 0.40F, 0.42F, 0.56F, 0.85F, Armatures.BIPED.get().toolR,
                        new MultiOBBCollider(4, 0.36D, 0.36D, 1.30D, 0.0D, 0.0D, -0.85D))
                        .addProperty(AttackPhaseProperty.DAMAGE_MODIFIER, ValueModifier.multiplier(BASE_DAMAGE))
                        .addProperty(AttackPhaseProperty.ARMOR_NEGATION_MODIFIER, ValueModifier.adder(20.0F))
                        .addProperty(AttackPhaseProperty.IMPACT_MODIFIER, ValueModifier.multiplier(1.25F))
                        .addProperty(AttackPhaseProperty.MAX_STRIKES_MODIFIER, ValueModifier.setter(2))
                        .addProperty(AttackPhaseProperty.STUN_TYPE, StunType.SHORT));
        addProperty(ActionAnimationProperty.COORD_SET_BEGIN, MoveCoordFunctions.RAW_COORD);
        addProperty(ActionAnimationProperty.COORD_SET_TICK, MoveCoordFunctions.RAW_COORD);
    }
}
