package com.hm.efperfectblock;

import com.mojang.logging.LogUtils;
import com.hm.efperfectblock.network.PerfectBlockNetwork;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

/**
 * Epic Fight 附属：完美格挡（Perfect Block）。
 *
 * <p>核心思路是「什么都不接管，只旁观官方已有的判定结果」：</p>
 * <ol>
 *   <li>进入格挡的时刻：每 tick 读 {@code ServerPlayerPatch.getSkill(SkillSlots.GUARD).isActivated()} 的上升沿；</li>
 *   <li>格挡是否成功：监听 Epic Fight 自己的 {@code TAKE_DAMAGE_EVENT_ATTACK}（priority = -1，永远在
 *       {@code GuardSkill} 的 priority 1 之后执行），看到 {@code isCanceled() && getResult() == BLOCKED}
 *       就说明本次攻击被格挡吞掉了；</li>
 *   <li>反馈：只在服务端播一次音效（默认广播给附近玩家），不写任何状态、不改伤害、不改动画。
 *       例外：1.5.0 起完美格挡会额外播一次 WOM 的反击动画（那是真攻击，见 {@link WomCounterIntegration}），
 *       可以用配置 {@code perfect_block.womCounterAttack} 关掉。</li>
 * </ol>
 *
 * <p>因为完全不碰 {@code GuardSkill} 的字段与流程，其它改格挡的模组（ParryingSkill / WOM PerfectBulwark /
 * guardfix 等）照常工作。</p>
 */
@Mod(PerfectBlockMod.MOD_ID)
public class PerfectBlockMod {
    public static final String MOD_ID = "efperfectblock";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** 自定义音效注册表。sounds.json 里把它指到原版音符盒「叮」的声音文件。 */
    public static final DeferredRegister<SoundEvent> SOUNDS =
            DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, MOD_ID);

    public static final RegistryObject<SoundEvent> PERFECT_BLOCK_SOUND = SOUNDS.register("perfect_block",
            () -> SoundEvent.createVariableRangeEvent(new ResourceLocation(MOD_ID, "perfect_block")));

    public PerfectBlockMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        SOUNDS.register(modBus);
        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, PerfectBlockConfig.SPEC, "efperfectblock-common.toml");

        // 判定与音效都在服务端；客户端只多一个 HUD 覆盖层（由网络包驱动）。
        MinecraftForge.EVENT_BUS.addListener(PerfectBlockHandler::onPlayerTick);
        MinecraftForge.EVENT_BUS.addListener(PerfectBlockHandler::onPlayerLoggedOut);
        MinecraftForge.EVENT_BUS.addListener(PerfectBlockHandler::onPlayerClone);
        MinecraftForge.EVENT_BUS.addListener(PerfectBlockDebugCommand::onRegisterCommands);

        modBus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> {
            PerfectBlockNetwork.register();
            LOGGER.info("[{}] ready: perfect block window = {}t, perfect dodge window = {}t", MOD_ID,
                    PerfectBlockConfig.windowTicks(PerfectActionType.PERFECT_BLOCK),
                    PerfectBlockConfig.windowTicks(PerfectActionType.PERFECT_DODGE));

            // 这里本来有一段「读 mods.toml 里 [[mixins]] 声明」的反射诊断，1.4.2 删掉了：
            // Forge 的 ModInfo 没有 getMixins()（那是 Fabric 的接口），每次启动都会打一条
            // NoSuchMethodException，看起来像 mixin 没生效，实际只是诊断写错了对象。
            // 想确认 MixinCounterAttack 是否注入，看 logs/debug.log 里的
            // "Mixing MixinCounterAttack from efperfectblock.mixins.json into reascer.wom.skill.guard.CounterAttack"。
        }));
    }
}
