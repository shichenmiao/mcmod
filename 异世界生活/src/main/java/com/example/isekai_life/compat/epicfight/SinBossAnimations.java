package com.example.isekai_life.compat.epicfight;

import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.AnimationManager.AnimationRegistryEvent;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.gameasset.Armatures;

/** Accessors are created by EF's builder, on both logical sides. */
public final class SinBossAnimations {
    private SinBossAnimations() {}
    public static AnimationAccessor<StaticAnimation> IDLE, WALK, SWEEP, PLANT, CLEAVE, STAGGER;
    public static void register(AnimationRegistryEvent event) {
        event.newBuilder("isekai_life", builder -> {
            IDLE = builder.nextAccessor("boss/wrath/wrath_idle", a -> new StaticAnimation(0.15F, true, a, SinBossEpicFightCompat.WRATH_ARMATURE));
            WALK = builder.nextAccessor("boss/wrath/wrath_walk", a -> new StaticAnimation(0.15F, true, a, SinBossEpicFightCompat.WRATH_ARMATURE));
            SWEEP = builder.nextAccessor("boss/wrath/wrath_heavy_sweep", a -> new StaticAnimation(0.12F, false, a, SinBossEpicFightCompat.WRATH_ARMATURE));
            PLANT = builder.nextAccessor("boss/wrath/wrath_sword_plant", a -> new StaticAnimation(0.12F, false, a, SinBossEpicFightCompat.WRATH_ARMATURE));
            CLEAVE = builder.nextAccessor("boss/wrath/wrath_overhead_cleave", a -> new StaticAnimation(0.12F, false, a, SinBossEpicFightCompat.WRATH_ARMATURE));
            STAGGER = builder.nextAccessor("boss/wrath/wrath_stagger", a -> new StaticAnimation(0.12F, false, a, SinBossEpicFightCompat.WRATH_ARMATURE));
        });
    }
}
