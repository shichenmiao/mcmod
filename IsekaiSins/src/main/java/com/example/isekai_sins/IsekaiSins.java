package com.example.isekai_sins;

import com.example.isekai_life.api.IsekaiDlcHooks;
import com.example.isekai_life.curios.GlobalDamagePipelineHandler;
import com.example.isekai_life.curios.SinCurioValidator;
import com.example.isekai_sins.compat.epicfight.SinBossEpicFightCompat;
import com.example.isekai_sins.curios.sins.BewitchingVenomHandler;
import com.example.isekai_sins.curios.sins.CrownOfPermafrostHandler;
import com.example.isekai_sins.curios.sins.EndlessHungerHandler;
import com.example.isekai_sins.curios.sins.NineLivesCatTailHandler;
import com.example.isekai_sins.curios.sins.SinCombat;
import com.example.isekai_sins.curios.sins.TrueDelusionHandler;
import com.example.isekai_sins.entity.boss.AbstractSinBossEntity;
import com.example.isekai_sins.entity.boss.ai.BossCombatHookRegistry;
import com.example.isekai_sins.network.SinNetworkHandler;
import com.example.isekai_sins.registry.SinBlocks;
import com.example.isekai_sins.registry.SinCreativeTabs;
import com.example.isekai_sins.registry.SinEntities;
import com.example.isekai_sins.registry.SinItems;
import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * 异世界生活：七宗罪 — 独立 DLC 主入口。
 */
@Mod(IsekaiSins.MOD_ID)
public class IsekaiSins {

    public static final String MOD_ID = "isekai_sins";
    public static final Logger LOGGER = LogUtils.getLogger();

    public IsekaiSins() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        SinItems.register(modBus);
        SinBlocks.register(modBus);
        SinEntities.register(modBus);
        SinCreativeTabs.register(modBus);

        if (ModList.get().isLoaded("epicfight")) {
            SinBossEpicFightCompat.register(modBus);
        }

        ModLoadingContext.get().registerConfig(ModConfig.Type.COMMON, SinConfig.SPEC);
        modBus.addListener(this::commonSetup);
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(SinNetworkHandler::register);

        // 1) 把 DLC 的七件罪饰品登记进本体的饰品校验表。
        SinCurioValidator.registerHead(SinItems.CROWN_OF_PERMAFROST);
        SinCurioValidator.registerHead(SinItems.TRUE_DELUSION);
        SinCurioValidator.registerUnique(SinItems.ENDLESS_HUNGER);
        SinCurioValidator.registerUnique(SinItems.FURNACE_OF_WRATH);
        SinCurioValidator.registerUnique(SinItems.GAMBLER_ABYSS);
        SinCurioValidator.registerUnique(SinItems.BEWITCHING_VENOM);
        SinCurioValidator.registerUnique(SinItems.NINE_LIVES_CAT_TAIL);

        // 2) DLC 大罪 Boss 自带底座钳制，绕过本体的 Boss 单次伤害钳制。
        GlobalDamagePipelineHandler.registerBossClampBypass(e -> e instanceof AbstractSinBossEntity);

        // 3) 本体伤害管线回调 → DLC 七宗罪饰品。
        GlobalDamagePipelineHandler.registerHook(new GlobalDamagePipelineHandler.DamageHook() {
            @Override
            public boolean onShield(ServerPlayer p, LivingAttackEvent e) {
                return NineLivesCatTailHandler.protectedNow(p);
            }

            @Override
            public boolean onPlayerPreDamageCancel(ServerPlayer p, LivingDamageEvent e) {
                return NineLivesCatTailHandler.protectedNow(p);
            }

            @Override
            public float getPlayerIncomingMultiplier(ServerPlayer p, LivingDamageEvent e) {
                return (CrownOfPermafrostHandler.wearing(p) ? 2.0F : 1.0F)
                        * (BewitchingVenomHandler.vulnerable(p) ? 1.25F : 1.0F);
            }

            @Override
            public void onPlayerAfterClamp(ServerPlayer p, LivingDamageEvent e) {
                EndlessHungerHandler.onDamageAbsorb(e);
            }

            @Override
            public boolean onPlayerSaveFromDamage(ServerPlayer p, LivingDamageEvent e) {
                return TrueDelusionHandler.incoming(p, e.getAmount())
                        || (e.getAmount() >= p.getHealth() && NineLivesCatTailHandler.save(p));
            }

            @Override
            public void onPlayerOutgoingDamage(ServerPlayer attacker, LivingEntity victim, LivingDamageEvent e) {
                TrueDelusionHandler.record(attacker, victim, Math.min(e.getAmount(), victim.getHealth()));
                if (!e.getSource().is(SinCombat.SPIRIT) && e.getSource().getDirectEntity() == attacker) {
                    BewitchingVenomHandler.strike(attacker, victim);
                }
            }
        });

        // 4) 本体完美格挡/闪避 → DLC 魅惑剧毒激活；完美格挡额外触发永冻王冠招架并转发给 16 格内大罪 Boss。
        IsekaiDlcHooks.registerPerfectActionHook((player, isBlock, elapsed) -> {
            BewitchingVenomHandler.activate(player);
            if (!isBlock) {
                return;
            }
            CrownOfPermafrostHandler.parry(player);

            AbstractSinBossEntity bestBoss = null;
            boolean bestTargetingPlayer = false;
            double bestDistanceSqr = Double.MAX_VALUE;
            for (AbstractSinBossEntity boss : player.level().getEntitiesOfClass(
                    AbstractSinBossEntity.class,
                    player.getBoundingBox().inflate(16.0D),
                    candidate -> candidate != null && candidate.isAlive() && !candidate.isDeadOrDying())) {
                double distanceSqr = boss.distanceToSqr(player);
                if (distanceSqr > 16.0D * 16.0D) {
                    continue;
                }
                boolean targetingPlayer = boss.getTarget() == player;
                if (bestBoss == null
                        || (targetingPlayer && !bestTargetingPlayer)
                        || (targetingPlayer == bestTargetingPlayer && distanceSqr < bestDistanceSqr)) {
                    bestBoss = boss;
                    bestTargetingPlayer = targetingPlayer;
                    bestDistanceSqr = distanceSqr;
                }
            }
            if (bestBoss != null) {
                BossCombatHookRegistry.dispatchParry(player, bestBoss,
                        BossCombatHookRegistry.ParryType.PERFECT_PARRY);
            }
        });

        LOGGER.info("[{}] 异世界生活：七宗罪 DLC 已加载", MOD_ID);
    }
}
