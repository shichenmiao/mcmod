package com.example.isekai_life.compat.epicfight;

import com.example.isekai_life.registry.ModEntities;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.api.distmarker.Dist;
import yesman.epicfight.api.forgeevent.EntityPatchRegistryEvent;
import yesman.epicfight.gameasset.Armatures;

/** Loaded only behind IsekaiLife's epicfight presence gate. */
public final class SinBossEpicFightCompat {
    public static final yesman.epicfight.api.asset.AssetAccessor<yesman.epicfight.model.armature.HumanoidArmature> WRATH_ARMATURE =
            Armatures.getOrCreate(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                    "isekai_life", "entity/wrath_blacksmith"), yesman.epicfight.model.armature.HumanoidArmature::new);
    private SinBossEpicFightCompat() {}
    public static void register(IEventBus bus) {
        bus.addListener(SinBossAnimations::register);
        bus.addListener(SinBossEpicFightCompat::patches);
        if (FMLEnvironment.dist == Dist.CLIENT) SinBossEpicFightClient.register(bus);
    }
    private static void patches(EntityPatchRegistryEvent event) {
        event.getTypeEntry().put(ModEntities.WRATH_BOSS.get(), entity -> WrathBossPatch::new);
        Armatures.registerEntityTypeArmature(ModEntities.WRATH_BOSS.get(), WRATH_ARMATURE);
    }
}
