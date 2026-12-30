package com.example.isekai_sins.compat.epicfight;

import com.example.isekai_sins.IsekaiSins;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.loading.FMLEnvironment;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.forgeevent.EntityPatchRegistryEvent;
import yesman.epicfight.gameasset.Armatures;
import yesman.epicfight.model.armature.HumanoidArmature;

/** Loaded only behind IsekaiSins's epicfight presence gate. */
public final class SinBossEpicFightCompat {
    /**
     * 暴怒魔匠（M1）的骨架，仅供 {@code SinBossAnimations} 构造动画资源引用。
     * 渲染已改由 GeckoLib 的 {@code WrathBossRenderer} 接管，不再绑定到实体。
     */
    public static final AssetAccessor<HumanoidArmature> WRATH_ARMATURE = Armatures.getOrCreate(
            ResourceLocation.fromNamespaceAndPath("isekai_sins", "entity/wrath_blacksmith"),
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
        // 暴怒魔匠已改用 Blockbench/GeckoLib 独立建模，渲染由 WrathBossRenderer（GeoEntityRenderer）负责；
        // 此处不再注册 WrathBossPatch / WRATH_ARMATURE，避免 EpicFight 补丁渲染器抢走 GeckoLib 渲染器。
        // M4 的纯人形 Boss 若需 EpicFight 动作/渲染接管，再按需在此追加 Patch 与 Armature 注册。
    }
}
