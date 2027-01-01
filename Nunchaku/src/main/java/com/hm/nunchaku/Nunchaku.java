package com.hm.nunchaku;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.*;
import yesman.epicfight.api.animation.AnimationManager.*;
import yesman.epicfight.api.collider.MultiOBBCollider;
import yesman.epicfight.api.forgeevent.WeaponCapabilityPresetRegistryEvent;
import yesman.epicfight.gameasset.EpicFightSounds;
import yesman.epicfight.particle.EpicFightParticles;
import yesman.epicfight.world.capabilities.item.*;
import yesman.epicfight.world.capabilities.item.CapabilityItem.Styles;

@Mod(Nunchaku.ID)
public class Nunchaku {
    public static final String ID = "efnunchaku";
    static ResourceLocation id(String path) { return new ResourceLocation(ID, path); }
    static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, ID);
    static final RegistryObject<Item> IRON = ITEMS.register("iron_nunchaku",
        () -> new SwordItem(Tiers.IRON, (int)Beat.DAMAGE - 3, Beat.SPEED - 4, new Item.Properties()));

    public enum Category implements WeaponCategory {
        NUNCHAKU;
        private final int ordinalId = WeaponCategory.ENUM_MANAGER.assign(this);
        public int universalOrdinal() { return ordinalId; }
    }

    private static AnimationAccessor<Swing> cross, back, drop;
    public Nunchaku() {
        var bus = FMLJavaModLoadingContext.get().getModEventBus();
        ITEMS.register(bus);
        WeaponCategory.ENUM_MANAGER.registerEnumCls(ID, Category.class);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.COMBAT) e.accept(IRON.get());
        });
        bus.addListener((AnimationRegistryEvent e) -> e.newBuilder(ID, b -> {
            cross = b.nextAccessor("biped/cross", Swing::new);
            back = b.nextAccessor("biped/back", Swing::new);
            drop = b.nextAccessor("biped/drop", Swing::new);
        }));
        bus.addListener((WeaponCapabilityPresetRegistryEvent e) ->
            e.getTypeEntry().put(id("nunchaku"), item -> WeaponCapability.builder()
                .category(Category.NUNCHAKU)
                .styleProvider(p -> Styles.ONE_HAND)
                .collider(new MultiOBBCollider(4, .32, .32, .55, 0, 0, -.48))
                .hitSound(EpicFightSounds.BLUNT_HIT.get())
                .hitParticle(EpicFightParticles.HIT_BLUNT.get())
                .newStyleCombo(Styles.ONE_HAND, cross, back, drop, cross, drop)));
        Rhythm.register();
    }
}
