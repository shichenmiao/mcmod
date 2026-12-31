package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.AddonAnimations;
import com.hm.tachiaddon.network.GreatswordChargePacket;
import com.hm.tachiaddon.network.TachiNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.skill.SkillSlot;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;
import yesman.epicfight.world.entity.eventlistener.SkillCastEvent;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 大剑蓄力斩客户端输入：轮询 GLFW 左键物理状态，按住达到门槛发 START、松开发 RELEASE，
 * 离开战斗模式 / 切走大剑 / 打开 UI 时发 CANCEL 并重置本地状态。
 *
 * <p>同时在 {@link LocalPlayerPatch} 上懒挂 {@code SKILL_CAST_EVENT} 监听：手持大剑且长按已过 2 tick
 * （或正在蓄力）时取消 {@link SkillSlots#WEAPON_INNATE} 施放，避免长按左键触发大剑原版固有技。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GreatswordChargeInputHandler {

    private static final UUID LISTENER_ID = UUID.nameUUIDFromBytes(
            "tachiaddon:greatsword_charge_client_listener".getBytes(StandardCharsets.UTF_8));

    /** 客户端长按否决固有技的门槛（tick）：达到后即视为蓄力意图。 */
    private static final int INNATE_CANCEL_HOLD_TICKS = 2;

    private static boolean leftWasDown;
    private static int holdTicks;
    private static boolean charging;
    private static LocalPlayerPatch attachedPatch;

    private GreatswordChargeInputHandler() {
    }

    /** 当前本地长按 tick 数（供调试 / 自检观察）。 */
    public static int holdTicks() {
        return holdTicks;
    }

    /** 是否已发出 START 且尚未松开 / 取消。 */
    public static boolean isCharging() {
        return charging;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            resetLocal();
            attachedPatch = null;
            return;
        }

        LocalPlayerPatch playerPatch = EpicFightCapabilities.getEntityPatch(player, LocalPlayerPatch.class);
        ensureClientListener(playerPatch);

        boolean uiBlocked = minecraft.screen != null || minecraft.getConnection() == null;
        boolean canCharge = !uiBlocked && player.isAlive() && player.hurtTime <= 0
                && playerPatch != null && playerPatch.isEpicFightMode()
                && !playerPatch.getEntityState().hurt()
                && isHoldingGreatsword(player);

        if (!canCharge) {
            if (charging && minecraft.getConnection() != null) {
                TachiNetwork.sendToServer(new GreatswordChargePacket(GreatswordChargePacket.Action.CANCEL));
            }
            resetLocal();
            SheathLockClient.releaseGreatswordChargeLock(player);
            return;
        }

        long window = minecraft.getWindow().getWindow();
        boolean leftDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS
                || minecraft.options.keyAttack.isDown();

        if (!leftDown) {
            if (charging) {
                TachiNetwork.sendToServer(new GreatswordChargePacket(GreatswordChargePacket.Action.RELEASE));
            }
            resetLocal();
            SheathLockClient.releaseGreatswordChargeLock(player);
            return;
        }

        if (!leftWasDown) {
            holdTicks = 0;
            charging = false;
        }
        leftWasDown = true;
        holdTicks++;

        if (!charging && holdTicks >= GreatswordChargeLogic.CHARGE_START_TICKS) {
            charging = true;
            TachiNetwork.sendToServer(new GreatswordChargePacket(GreatswordChargePacket.Action.START));
        }
    }

    /** 蓄力斩空中慢放镜头拉近：跟随客户端动画播放进度平滑缩放 FOV，砸地瞬间微弹后恢复。 */
    @SubscribeEvent
    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov() || AddonAnimations.GREATSWORD_CHARGE_SLASH == null) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            return;
        }
        LocalPlayerPatch playerPatch = EpicFightCapabilities.getEntityPatch(player, LocalPlayerPatch.class);
        if (playerPatch == null || playerPatch.getAnimator() == null) {
            return;
        }
        AnimationPlayer animPlayer = playerPatch.getAnimator().getPlayerFor(null);
        if (animPlayer == null || animPlayer.isEnd()
                || !AddonAnimations.GREATSWORD_CHARGE_SLASH.equals(animPlayer.getRealAnimation())) {
            return;
        }
        float cur = animPlayer.getElapsedTime();
        float prev = animPlayer.getPrevElapsedTime();
        if (prev > cur || prev < 0.0F) {
            prev = cur;
        }
        float elapsed = Mth.lerp((float) event.getPartialTick(), prev, cur);
        double mult = GreatswordChargeLogic.slashFovMultiplier(elapsed);
        if (Math.abs(mult - 1.0D) > 1.0E-4D) {
            event.setFOV(event.getFOV() * mult);
        }
    }

    /** 懒挂到当前 LocalPlayerPatch；只在 patch 实例变化时重挂一次。 */
    private static void ensureClientListener(LocalPlayerPatch playerPatch) {
        if (playerPatch == null || playerPatch == attachedPatch) {
            return;
        }
        PlayerEventListener listener = playerPatch.getEventListener();
        listener.removeListener(PlayerEventListener.EventType.SKILL_CAST_EVENT, LISTENER_ID);
        listener.addEventListener(PlayerEventListener.EventType.SKILL_CAST_EVENT, LISTENER_ID,
                GreatswordChargeInputHandler::onSkillCast);
        attachedPatch = playerPatch;
    }

    /** 手持大剑且长按已过 2 tick 或正在蓄力：取消武器固有技施放。 */
    private static void onSkillCast(SkillCastEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || event.getSkillContainer() == null) {
            return;
        }
        SkillSlot slot = event.getSkillContainer().getSlot();
        if (slot != SkillSlots.WEAPON_INNATE) {
            return;
        }
        boolean physicalLeftDown = GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(),
                GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS
                || minecraft.options.keyAttack.isDown();
        if (isHoldingGreatsword(player) && (holdTicks >= INNATE_CANCEL_HOLD_TICKS || charging
                || (physicalLeftDown && holdTicks >= 1))) {
            event.setCanceled(true);
        }
    }

    private static boolean isHoldingGreatsword(LocalPlayer player) {
        CapabilityItem capability = EpicFightCapabilities.getItemStackCapability(player.getMainHandItem());
        return capability != null
                && capability.getWeaponCategory() == CapabilityItem.WeaponCategories.GREATSWORD;
    }

    private static void resetLocal() {
        leftWasDown = false;
        holdTicks = 0;
        charging = false;
    }
}
