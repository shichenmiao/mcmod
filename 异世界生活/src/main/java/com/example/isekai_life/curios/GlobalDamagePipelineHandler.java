package com.example.isekai_life.curios;

import com.example.isekai_life.skill.BossProgressionHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.entity.living.*;
import net.minecraftforge.eventbus.api.*;
import net.minecraftforge.fml.common.Mod;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

@Mod.EventBusSubscriber(modid="isekai_life")
public final class GlobalDamagePipelineHandler {

    public interface DamageHook {
        default boolean onShield(ServerPlayer player, LivingAttackEvent event) { return false; }
        default boolean onPlayerPreDamageCancel(ServerPlayer player, LivingDamageEvent event) { return false; }
        default float getPlayerIncomingMultiplier(ServerPlayer player, LivingDamageEvent event) { return 1.0F; }
        default void onPlayerAfterClamp(ServerPlayer player, LivingDamageEvent event) {}
        default boolean onPlayerSaveFromDamage(ServerPlayer player, LivingDamageEvent event) { return false; }
        default void onPlayerOutgoingDamage(ServerPlayer attacker, LivingEntity victim, LivingDamageEvent event) {}
    }

    private static final CopyOnWriteArrayList<DamageHook> HOOKS = new CopyOnWriteArrayList<>();
    private static final CopyOnWriteArrayList<Predicate<LivingEntity>> BOSS_CLAMP_BYPASSES =
            new CopyOnWriteArrayList<>();

    public static void registerHook(DamageHook hook) {
        if (hook != null) {
            HOOKS.addIfAbsent(hook);
        }
    }

    public static void registerBossClampBypass(Predicate<LivingEntity> predicate) {
        if (predicate != null) {
            BOSS_CLAMP_BYPASSES.addIfAbsent(predicate);
        }
    }

    public static boolean boss(LivingEntity e) { return !(e instanceof Player) && BossProgressionHandler.isBossEntity(e); }
    public static float clamp(float damage,float max,boolean boss) {
        return Math.min(damage,max*(boss?.15f:.85f));
    }

    private static boolean bypassesBossClamp(LivingEntity victim) {
        for (Predicate<LivingEntity> predicate : BOSS_CLAMP_BYPASSES) {
            try {
                if (predicate.test(victim)) {
                    return true;
                }
            } catch (RuntimeException ignored) {
            }
        }
        return false;
    }

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void shield(LivingAttackEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            for (DamageHook hook : HOOKS) {
                try {
                    if (hook.onShield(p, e)) {
                        e.setCanceled(true);
                        return;
                    }
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void settle(LivingDamageEvent e) {
        var victim=e.getEntity();
        if (victim.level().isClientSide || e.getAmount()<=0 || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        if (victim instanceof ServerPlayer p) {
            for (DamageHook hook : HOOKS) {
                try {
                    if (hook.onPlayerPreDamageCancel(p, e)) {
                        e.setCanceled(true);
                        return;
                    }
                } catch (RuntimeException ignored) {
                }
            }
            float mult=1.0F;
            for (DamageHook hook : HOOKS) {
                try {
                    mult*=hook.getPlayerIncomingMultiplier(p,e);
                } catch (RuntimeException ignored) {
                }
            }
            e.setAmount(clamp(e.getAmount()*mult,p.getMaxHealth(),false));
            for (DamageHook hook : HOOKS) {
                try {
                    hook.onPlayerAfterClamp(p,e);
                } catch (RuntimeException ignored) {
                }
            }
            if (e.getAmount()<=0) return;
            for (DamageHook hook : HOOKS) {
                try {
                    if (hook.onPlayerSaveFromDamage(p,e)) {
                        e.setAmount(0);
                        e.setCanceled(true);
                        return;
                    }
                } catch (RuntimeException ignored) {
                }
            }
        } else if (boss(victim) && !bypassesBossClamp(victim)) e.setAmount(clamp(e.getAmount(),victim.getMaxHealth(),true));
        if (e.getSource().getEntity() instanceof ServerPlayer p && p!=victim) {
            for (DamageHook hook : HOOKS) {
                try {
                    hook.onPlayerOutgoingDamage(p,victim,e);
                } catch (RuntimeException ignored) {
                }
            }
        }
    }
}
