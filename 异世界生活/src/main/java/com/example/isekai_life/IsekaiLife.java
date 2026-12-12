package com.example.isekai_life;

import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.registry.ModBlockEntities;
import com.example.isekai_life.registry.ModBlocks;
import com.example.isekai_life.registry.ModCreativeTabs;
import com.example.isekai_life.registry.ModItems;
import com.mojang.logging.LogUtils;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * 异世界生活 · 主入口。
 *
 * <p>1.0 交付的是「狂战士的第一条血誓：无惧痛苦」——按会诊的结论，对外叫血誓不叫职业技能系统，
 * 因为只有一个选项的职业系统在玩家眼里等于没做完。</p>
 *
 * <p>本模组<b>零第三方编译期依赖</b>：只使用 Forge 的 {@code LivingDamageEvent}、属性系统与
 * 网络层。史诗战斗 / 新生魔艺 / 匠魂 全部通过原版伤害与属性出口被覆盖，因此它们升级版本时
 * 本 jar 大概率不用重编。</p>
 */
@Mod(IsekaiLife.MOD_ID)
public class IsekaiLife {

    public static final String MOD_ID = "isekai_life";

    /** 对外暴露给其它类的 logger（目前只有加载日志用，业务日志在各自类里）。 */
    public static final Logger LOGGER = LogUtils.getLogger();

    public IsekaiLife() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();

        // 「这个职业依赖的模组在不在」的判定注入点。必须在任何界面/同步之前装好：
        // 副职业目录（catalog）会按它决定锻造师卡片显不显示（缺匠魂时隐藏）。
        com.example.isekai_life.profession.ProfessionModGate.install(
                net.minecraftforge.fml.ModList.get()::isLoaded);

        // 注意：asset_gen 会在构造器里自动插一行 ModItems.register(...)，与下面这行重复。
        // DeferredRegister 被注册两次会让同一个注册事件监听器挂两遍，启动时直接崩（物品重复注册）。
        // 这里只保留一处。
        ModItems.register(modBus);
        ModBlocks.register(modBus);
        // 熔融异界精钢：用 Forge 原生流体注册，缺匠魂时也只是没人用（见 ModFluids）
        com.example.isekai_life.registry.ModFluids.register(modBus);
        ModBlockEntities.register(modBus);
        ModCreativeTabs.register(modBus);
        com.example.isekai_life.registry.ModEffects.register(modBus);
        // 灾兆群袭的飞刀实体：只在客户端渲染，服务端负责飞行与结算
        com.example.isekai_life.registry.ModEntities.register(modBus);
        modBus.addListener(this::commonSetup);

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, Config.SPEC);

        // 「完美格挡组」的公开事件监听。必须先判模组存在，否则那个类一加载就会因为
        // 引用不存在的 PerfectActionEvent 而 NoClassDefFoundError —— 确认在装模组时才加载。
        if (net.minecraftforge.fml.ModList.get().isLoaded("efperfectblock")) {
            com.example.isekai_life.compat.PerfectBlockListener.register();
            com.example.isekai_life.skill.PerfectBlockBridge.markAttached();
            LOGGER.info("[{}] 已接入 「完美格挡组」的公开事件", MOD_ID);
        }

        // 「新生魔艺」的法术事件（牧师流派）。同样必须先判存在性：那个类 import 了它的类型，
        // 没装时只要加载就会 NoClassDefFoundError。
        if (net.minecraftforge.fml.ModList.get().isLoaded("ars_nouveau")) {
            com.example.isekai_life.compat.ArsNouveauListener.register();
            // 魔法师的自有魔符注册进它的魔符体系（必须在 mod 构造阶段：registerSpell 内部要
            // ModLoadingContext 的 activeContainer 来挂配置，见 ArsGlyphCompat 类注释）。
            com.example.isekai_life.compat.ArsGlyphCompat.register(modBus);
            LOGGER.info("[{}] 已接入 「新生魔艺」的法术事件（牧师流派）与自有魔符（魔法师）", MOD_ID);
        }

        // 细剑内置「冲击之刃」：主手是 refm:*_rapier 时把 efclash_blade:clash_blade 塞进它自己的槽，
        // 换别的武器再收回。全反射实现，未装 efclash_blade 时自动跳过（见 RapierClashGrant 类注释）。
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                com.example.isekai_life.compat.RapierClashGrant.class);
        // 原技能的判定太严（AttackAnimation + state level<3 + 动画黑名单），实测很难触发；
        // 这里补一层「主手细剑 + 最近 0.5 秒内攻击过就取消伤害」的兜底（见 RapierClashGuard 类注释）。
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(
                com.example.isekai_life.compat.RapierClashGuard.class);

        LOGGER.info("[{}] 异世界生活已加载：狂战士 · 无惧痛苦", MOD_ID);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        // 网络通道必须在 enqueueWork 里注册：直接注册会在类加载阶段触发 SimpleChannel 初始化，
        // 而那时 Forge 的网络层还没准备好（表现为服务端启动时 NPE）。
        event.enqueueWork(NetworkHandler::register);

        // 定位魔符是「增强」（AbstractAugment），必须挂进四种原生施法方式的 compatibleAugments：
        // 新生魔艺的 AugmentCompatibilityValidator 会按这个集合判定「增强能不能放这一格」，
        // 没挂上时「足下 + 定位」在法术书里就是非法组合（见 ArsGlyphCompat#attachCompatibleMethods）。
        // ⚠ 仍然先判模组存在：ArsGlyphCompat 一旦被加载就会引用新生魔艺的类型。
        //    把它放在 if 内，条件不成立时连方法引用的链接都不会发生。
        if (net.minecraftforge.fml.ModList.get().isLoaded("ars_nouveau")) {
            event.enqueueWork(com.example.isekai_life.compat.ArsGlyphCompat::attachCompatibleMethods);
        }
    }
}
