package com.example.isekai_sins.registry;

import com.example.isekai_sins.IsekaiSins;
import com.example.isekai_sins.entity.MirageDecoyEntity;
import com.example.isekai_sins.entity.boss.WrathBlacksmithBossEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * DLC 实体注册：蜃楼幻身与暴怒 · 焚炉魔匠。
 */
@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SinEntities {

    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, IsekaiSins.MOD_ID);

    public static final RegistryObject<EntityType<MirageDecoyEntity>> MIRAGE =
            ENTITIES.register("mirage_decoy", () -> EntityType.Builder
                    .<MirageDecoyEntity>of(MirageDecoyEntity::new, MobCategory.MISC)
                    .sized(0.6F, 1.8F)
                    .clientTrackingRange(8)
                    .updateInterval(1)
                    .noSave()
                    .build("mirage_decoy"));

    /** 暴怒 · 焚炉魔匠：七宗罪 Boss（尺寸 1.1 × 2.7，MONSTER 分类）。 */
    public static final RegistryObject<EntityType<WrathBlacksmithBossEntity>> WRATH_BOSS =
            ENTITIES.register("wrath_blacksmith_boss", () -> EntityType.Builder
                    .<WrathBlacksmithBossEntity>of(WrathBlacksmithBossEntity::new, MobCategory.MONSTER)
                    .sized(1.1F, 2.7F)
                    .clientTrackingRange(10)
                    .updateInterval(2)
                    .build("wrath_blacksmith_boss"));

    private SinEntities() {
    }

    public static void register(IEventBus bus) {
        ENTITIES.register(bus);
    }

    /** 注册暴怒 · 焚炉魔匠的属性（320 血 / 14 攻 / 12 甲 / 0.9 抗击退）。MIRAGE 属性由实体类自身注册。 */
    @SubscribeEvent
    public static void onEntityAttributes(EntityAttributeCreationEvent event) {
        event.put(WRATH_BOSS.get(), WrathBlacksmithBossEntity.createAttributes().build());
    }
}
