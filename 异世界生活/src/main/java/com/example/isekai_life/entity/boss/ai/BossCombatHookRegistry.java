package com.example.isekai_life.entity.boss.ai;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.entity.boss.AbstractSinBossEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Boss 战斗交互（格挡 / 招架）的统一入口。
 *
 * <p>所有格挡类信号最终都收敛到
 * {@link #dispatchParry(ServerPlayer, LivingEntity, ParryType)}：只有攻击者是
 * {@link AbstractSinBossEntity} 时才转发给 Boss 的 {@code onParriedByPlayer}，
 * 普通怪物的格挡行为保持原样。</p>
 *
 * <p>普通举盾通过 {@link ShieldBlockEvent} 自动分发 {@link ParryType#NORMAL_BLOCK}；
 * 完美格挡 / 居合格挡由后续接入的招架判定调用 {@code dispatchParry} 显式分发。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID)
public final class BossCombatHookRegistry {

    /** 格挡类型：普通举盾 / 完美格挡 / 居合格挡。 */
    public enum ParryType {
        NORMAL_BLOCK,
        PERFECT_PARRY,
        IAI_PARRY
    }

    private BossCombatHookRegistry() {
    }

    /**
     * 向大罪 Boss 分发一次格挡 / 招架事件。
     *
     * @param player   发起格挡的玩家（非空）
     * @param attacker 攻击者；不是大罪 Boss 时静默忽略
     * @param type     格挡类型
     */
    public static void dispatchParry(ServerPlayer player, LivingEntity attacker, ParryType type) {
        if (player == null || attacker == null || type == null) {
            return;
        }
        if (attacker instanceof AbstractSinBossEntity boss) {
            boss.onParriedByPlayer(player, type);
        }
    }

    /** 普通举盾自动分发（服务端生效；客户端与服务端各跑一次 hurt 时只处理服务端那次）。 */
    @SubscribeEvent
    public static void onShieldBlock(ShieldBlockEvent event) {
        if (event == null || event.getEntity() == null) {
            return;
        }
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getDamageSource() == null) {
            return;
        }
        Entity sourceEntity = event.getDamageSource().getEntity();
        if (sourceEntity instanceof LivingEntity attacker) {
            dispatchParry(player, attacker, ParryType.NORMAL_BLOCK);
        }
    }
}
