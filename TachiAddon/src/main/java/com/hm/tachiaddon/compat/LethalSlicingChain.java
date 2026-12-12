package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import net.corruptdog.cdm.gameasset.CorruptAnimations;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;

import java.util.UUID;

/**
 * 原版固有技 LETHAL_SLICING 的三段串接。
 *
 * <p>cdmoveset 的 {@code LethalSlicingSkill} 是在自己的 {@code onInitiate} 里监听
 * {@code ATTACK_ANIMATION_END_EVENT}，把 start → once →（命中 ≥ 2 个目标时）twice 串起来的。
 * 我们的连招树只负责「播 start」，少了这个监听就只剩第一刀。</p>
 *
 * <p>这里给每个服务端玩家挂同一个监听器（我们自己持有，不依赖 cdmoveset 的技能实例），
 * 判定条件与 cdmoveset 完全一致：</p>
 * <ul>
 *   <li>LETHAL_SLICING_START 播完 → 接 LETHAL_SLICING_ONCE</li>
 *   <li>ONCE 播完且这一段实际命中 ≥ 2 个实体 → 接 LETHAL_SLICING_TWICE</li>
 * </ul>
 *
 * <p>监听器按 UUID 注册在 {@code PlayerEventListener} 里，重复注册会覆盖同一 UUID，所以登录/重生/克隆
 * 各挂一次是安全的。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class LethalSlicingChain {

    /** 固定 UUID：同一玩家只会保留一份监听器 */
    private static final UUID LISTENER_ID = UUID.fromString("7b2f4d10-5c3a-4f11-9a6e-1d0c2b3a4f55");

    private LethalSlicingChain() {
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        attach(event.getEntity());
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        attach(event.getEntity());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        attach(event.getEntity());
    }

    private static void attach(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        EpicFightCapabilities.getUnparameterizedEntityPatch(serverPlayer, ServerPlayerPatch.class).ifPresent(patch ->
                patch.getEventListener().addEventListener(
                        PlayerEventListener.EventType.ATTACK_ANIMATION_END_EVENT,
                        LISTENER_ID,
                        event -> {
                            ServerPlayerPatch playerPatch = event.getPlayerPatch();

                            if (CorruptAnimations.LETHAL_SLICING_START.equals(event.getAnimation())) {
                                playerPatch.reserveAnimation(CorruptAnimations.LETHAL_SLICING_ONCE);
                            } else if (CorruptAnimations.LETHAL_SLICING_ONCE.equals(event.getAnimation())
                                    && playerPatch.getCurrentlyActuallyHitEntities().size() >= 2) {
                                playerPatch.reserveAnimation(CorruptAnimations.LETHAL_SLICING_TWICE);
                            }
                        }));
    }
}
