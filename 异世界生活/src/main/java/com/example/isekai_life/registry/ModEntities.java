package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.entity.ThrownDagger;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 实体注册。目前只有一个：灾兆群袭的飞刀（{@link ThrownDagger}）。
 *
 * <p>⚠ 用 {@code DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, ...)} 而不是任何
 * 便捷子类：与 {@link ModItems} 同一个理由——1.20.1 的 Forge 47.x 没有那些新 API。</p>
 *
 * <p>尺寸给 0.35×0.35、{@code updateInterval(1)}：飞刀每 tick 都在移动，同步频率必须是 1 tick，
 * 否则客户端看到的是一跳一跳的残影。</p>
 */
public final class ModEntities {

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, IsekaiLife.MOD_ID);

    /** 灾兆群袭投出的飞刀。外观由同步的 ItemStack 决定，不需要额外的模型/贴图资源。 */
    public static final RegistryObject<EntityType<ThrownDagger>> THROWN_DAGGER =
            ENTITIES.register("thrown_dagger", () -> EntityType.Builder
                    .<ThrownDagger>of(ThrownDagger::new, MobCategory.MISC)
                    .sized(0.35F, 0.35F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .build("thrown_dagger"));

    public static final RegistryObject<EntityType<com.example.isekai_life.entity.MirageDecoyEntity>> MIRAGE =
            ENTITIES.register("mirage_decoy",()->EntityType.Builder.<com.example.isekai_life.entity.MirageDecoyEntity>of(
                    com.example.isekai_life.entity.MirageDecoyEntity::new,MobCategory.MISC).sized(.6f,1.8f)
                    .clientTrackingRange(8).updateInterval(1).noSave().build("mirage_decoy"));
    public static final RegistryObject<EntityType<com.example.isekai_life.entity.ThrownAlchemyFlask>> FLASK =
            ENTITIES.register("thrown_alchemy_flask",()->EntityType.Builder.<com.example.isekai_life.entity.ThrownAlchemyFlask>of(
                    com.example.isekai_life.entity.ThrownAlchemyFlask::new,MobCategory.MISC).sized(.25f,.25f)
                    .clientTrackingRange(8).updateInterval(1).noSave().build("thrown_alchemy_flask"));
    public static final RegistryObject<EntityType<com.example.isekai_life.entity.DirectionalDynamiteEntity>> DYNAMITE =
            ENTITIES.register("directional_dynamite",()->EntityType.Builder.<com.example.isekai_life.entity.DirectionalDynamiteEntity>of(
                    com.example.isekai_life.entity.DirectionalDynamiteEntity::new,MobCategory.MISC).sized(.3f,.3f)
                    .clientTrackingRange(8).updateInterval(1).noSave().build("directional_dynamite"));
    public static final RegistryObject<EntityType<com.example.isekai_life.entity.RangerTrapEntity>> RANGER_TRAP =
            ENTITIES.register("ranger_trap",()->EntityType.Builder.<com.example.isekai_life.entity.RangerTrapEntity>of(
                    com.example.isekai_life.entity.RangerTrapEntity::new,MobCategory.MISC).sized(.9f,.25f)
                    .clientTrackingRange(8).updateInterval(20).noSave().build("ranger_trap"));
    private ModEntities() {
    }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }
}
