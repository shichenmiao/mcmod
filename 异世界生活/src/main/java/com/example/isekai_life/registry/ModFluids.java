package com.example.isekai_life.registry;

import com.example.isekai_life.IsekaiLife;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * 流体的注册。目前只有一种：<b>熔融异界精钢</b>（{@code molten_forge_steel}）。
 *
 * <h2>为什么用 Forge 原生流体而不是匠魂的 {@code FluidObject}</h2>
 * 匠魂的 {@code FluidDeferredRegister} 来自 Mantle，而 Mantle 是匠魂的前置——一旦用它，
 * 本模组就"没有 Mantle 就加载不了"，连炼药那边都会跟着崩。这里只用 Forge 的
 * {@link ForgeFlowingFluid}，缺匠魂时本体照常启动，只是没人会用这个流体。
 *
 * <h2>为什么没有 {@code block()} 和桶</h2>
 * 熔融精钢只该存在于冶炼厂/铸件台里，能拿在手上倒来倒去反而破坏「必须在冶炼厂里干活」
 * 的设计。所以不注册液体方块、不注册桶——{@code .block()} 与 {@code .bucket()} 都不调。
 *
 * <p>⚠ 流体本体注册在 {@code minecraft:fluid} 注册表里，键名是 {@code isekai_life:molten_forge_steel}，
 * 与 {@code data/tconstruct/recipes/smeltery/melting/metal/forge_steel/ingot.json} 里写的
 * fluid tag 必须对得上。改名字要同时改配方。</p>
 */
public final class ModFluids {

    private static final ResourceLocation STILL_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(IsekaiLife.MOD_ID, "block/molten_forge_steel_still");
    private static final ResourceLocation FLOWING_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(IsekaiLife.MOD_ID, "block/molten_forge_steel_flow");

    /** 流体类型的注册表（Forge 自定义的 registry key）。 */
    public static final DeferredRegister<FluidType> FLUID_TYPES =
            DeferredRegister.create(ForgeRegistries.Keys.FLUID_TYPES, IsekaiLife.MOD_ID);

    /** 流体本体。 */
    public static final DeferredRegister<Fluid> FLUIDS =
            DeferredRegister.create(ForgeRegistries.FLUIDS, IsekaiLife.MOD_ID);

    /**
     * 熔融异界精钢的属性。
     *
     * <p>温度 1500 与匠魂的熔融铁（1200 左右）相当：低于这个温度在冶炼厂里会凝固。
     * 密度/粘度照抄金属的取值，让它在管道里流得慢一点。</p>
     */
    public static final RegistryObject<FluidType> MOLTEN_FORGE_STEEL_TYPE = FLUID_TYPES.register(
            "molten_forge_steel",
            () -> new FluidType(FluidType.Properties.create()
                    .density(2000)
                    .viscosity(10000)
                    .temperature(1500)
                    .lightLevel(10)) {
                @Override
                public void initializeClient(Consumer<IClientFluidTypeExtensions> consumer) {
                    consumer.accept(new IClientFluidTypeExtensions() {
                        @Override
                        public ResourceLocation getStillTexture() {
                            return STILL_TEXTURE;
                        }

                        @Override
                        public ResourceLocation getFlowingTexture() {
                            return FLOWING_TEXTURE;
                        }

                        @Override
                        public int getTintColor() {
                            return 0xFFFFFFFF;
                        }
                    });
                }
            });

    public static final RegistryObject<FlowingFluid> MOLTEN_FORGE_STEEL = FLUIDS.register(
            "molten_forge_steel",
            () -> new ForgeFlowingFluid.Source(properties()));

    public static final RegistryObject<FlowingFluid> FLOWING_FORGE_STEEL = FLUIDS.register(
            "flowing_molten_forge_steel",
            () -> new ForgeFlowingFluid.Flowing(properties()));

    private ModFluids() {
    }

    /** 源/流动两个流体共用同一份属性；延迟取 RegistryObject，避免类初始化时的自引用。 */
    private static ForgeFlowingFluid.Properties properties() {
        return new ForgeFlowingFluid.Properties(
                MOLTEN_FORGE_STEEL_TYPE, MOLTEN_FORGE_STEEL, FLOWING_FORGE_STEEL)
                .slopeFindDistance(2)
                .levelDecreasePerBlock(3)
                .tickRate(20);
    }

    public static void register(IEventBus modBus) {
        FLUID_TYPES.register(modBus);
        FLUIDS.register(modBus);
    }
}
