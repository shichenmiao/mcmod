package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.item.TachiItems;
import com.hm.tachiaddon.network.EclipseScythePacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

/**
 * 融合镰刀「蚀月死镰」服务端权威执行器：
 * <ul>
 *   <li>长按左键 → 释放 WOM 弑神镰刀大风车（{@code wom:biped/skill/antitheus_lapse}）</li>
 *   <li>点按侧键4 → 通过 {@link SkillSlots#WEAPON_INNATE} 释放 EpicFight-Extra 原版 60 能量抓取派生</li>
 * </ul>
 */
public final class EclipseScytheManager {

    private static final ResourceLocation EFN_HARVEST_ID = new ResourceLocation("efn", "biped/scythe/skill/scythe_harvest");
    private static final float WHIRLWIND_STAMINA_COST = 2.5F;

    private EclipseScytheManager() {
    }

    public static void handleAction(ServerPlayer player, EclipseScythePacket.Action action) {
        if (player == null || !player.isAlive() || !isHoldingEclipseScythe(player)) {
            return;
        }
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch == null || !patch.isEpicFightMode() || patch.getEntityState().hurt()) {
            return;
        }

        if (action == EclipseScythePacket.Action.GRAB) {
            triggerGrab(patch);
        } else if (action == EclipseScythePacket.Action.WHIRLWIND) {
            triggerWhirlwind(player, patch);
        }
    }

    private static void triggerGrab(ServerPlayerPatch patch) {
        SkillContainer container = patch.getSkill(SkillSlots.WEAPON_INNATE);
        if (container == null || container.getSkill() == null) {
            return;
        }
        // 完全沿用 EpicFight-Extra ScytheSkill 的 60 能量充能条与原生执行流程
        container.requestCasting(patch, new FriendlyByteBuf(Unpooled.buffer()));
    }

    private static void triggerWhirlwind(ServerPlayer player, ServerPlayerPatch patch) {
        if (isInGrabSequence(patch)) {
            return;
        }
        // 避免在不可行动帧（硬直/倒地/正在放大风车中）强行重播
        if (!patch.getEntityState().canBasicAttack() && !isLapseRecovering(patch)) {
            return;
        }

        AnimationManager.AnimationAccessor<StaticAnimation> harvest = AnimationManager.byKey(EFN_HARVEST_ID);
        if (harvest == null) {
            Tachiaddon.LOGGER.warn("[tachiaddon] EFN animation not found: {}", EFN_HARVEST_ID);
            return;
        }

        if (!player.isCreative()) {
            if (!patch.hasStamina(WHIRLWIND_STAMINA_COST)) {
                return;
            }
            patch.consumeForSkill(null, yesman.epicfight.skill.Skill.Resource.STAMINA, WHIRLWIND_STAMINA_COST);
        }
        patch.playAnimationSynchronized(harvest, 0.0F);
    }

    private static boolean isLapseRecovering(ServerPlayerPatch patch) {
        AnimationPlayer animPlayer = patch.getAnimator().getPlayerFor(null);
        if (animPlayer == null || animPlayer.isEnd()) {
            return false;
        }
        ResourceLocation name = animPlayer.getRealAnimation().registryName();
        return EFN_HARVEST_ID.equals(name) && animPlayer.getElapsedTime() >= animPlayer.getRealAnimation().get().getTotalTime() * 0.72F;
    }

    static boolean isInGrabSequence(yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch<?> patch) {
        if (patch == null || patch.getAnimator() == null) {
            return false;
        }
        AnimationPlayer animPlayer = patch.getAnimator().getPlayerFor(null);
        if (animPlayer == null || animPlayer.isEnd() || animPlayer.getRealAnimation() == null) {
            return false;
        }
        ResourceLocation name = animPlayer.getRealAnimation().registryName();
        return name != null && name.getPath().contains("scythe_skill_01_grab");
    }

    public static boolean isHoldingEclipseScythe(net.minecraft.world.entity.LivingEntity entity) {
        return entity != null && entity.getMainHandItem().is(TachiItems.ECLIPSE_SCYTHE.get());
    }
}
