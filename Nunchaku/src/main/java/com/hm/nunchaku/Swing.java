package com.hm.nunchaku;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.server.level.ServerPlayer;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.property.AnimationProperty.AttackAnimationProperty;
import yesman.epicfight.api.animation.types.*;
import yesman.epicfight.api.utils.math.ValueModifier;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageSource;

public final class Swing extends BasicAttackAnimation {
    public Swing(AnimationAccessor<Swing> accessor) {
        super(.08f, .10f, .16f, .30f, .34f, null, Armatures.BIPED.get().toolR, accessor, Armatures.BIPED);
        addProperty(AttackAnimationProperty.BASIS_ATTACK_SPEED, Beat.SPEED);
    }

    @Override public void begin(LivingEntityPatch<?> patch) {
        super.begin(patch);
        if (patch.getOriginal() instanceof ServerPlayer player && Rhythm.holding(player))
            Rhythm.start(player, super.getPlaySpeed(patch, this));
    }

    @Override public float getPlaySpeed(LivingEntityPatch<?> patch, DynamicAnimation anim) {
        return super.getPlaySpeed(patch, anim) + Rhythm.bonus(patch.getOriginal());
    }

    @Override public EpicFightDamageSource getEpicFightDamageSource(DamageSource original,
            LivingEntityPatch<?> patch, Entity target, Phase phase) {
        return super.getEpicFightDamageSource(original, patch, target, phase)
            .attachDamageModifier(ValueModifier.adder(Beat.DAMAGE * Rhythm.bonus(patch.getOriginal())));
    }
}
