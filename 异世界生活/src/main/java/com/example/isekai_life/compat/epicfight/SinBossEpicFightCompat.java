package com.example.isekai_life.compat.epicfight;

import com.example.isekai_life.registry.ModEntities;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.forgeevent.EntityPatchRegistryEvent;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.model.armature.HumanoidArmature;

/** Loaded only behind IsekaiLife's epicfight presence gate. */
public final class SinBossEpicFightCompat {
    /** 暴怒魔匠（M1）的骨架；M2~M4 的其他大罪 Boss 按同样方式在此追加常量。 */
    public static final AssetAccessor<HumanoidArmature> WRATH_ARMATURE = Armatures.getOrCreate(
            ResourceLocation.fromNamespaceAndPath("isekai_life", "entity/wrath_blacksmith"),
            HumanoidArmature::new);

    private SinBossEpicFightCompat() {}

    public static void register(IEventBus bus) {
        bus.addListener(SinBossAnimations::register);
        bus.addListener(SinBossEpicFightCompat::patches);
        // 客户端专用注册：避免专用服务端类链接到 MC 客户端类。
        if (FMLEnvironment.dist == Dist.CLIENT) {
            SinBossEpicFightClient.register(bus);
        }
    }

    private static void patches(EntityPatchRegistryEvent event) {
        event.getTypeEntry().put(ModEntities.WRATH_BOSS.get(), entity -> WrathBossPatch::new);
        Armatures.registerEntityTypeArmature(ModEntities.WRATH_BOSS.get(), WRATH_ARMATURE);
        // M2~M4: 新 Boss 的 Patch 与 Armature 绑定在此按行追加。
    }
}
