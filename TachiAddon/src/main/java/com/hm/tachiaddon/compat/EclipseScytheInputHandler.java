package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.network.EclipseScythePacket;
import com.hm.tachiaddon.network.TachiNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.skill.SkillSlot;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;
import yesman.epicfight.world.entity.eventlistener.SkillCastEvent;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * 融合镰刀「蚀月死镰」客户端输入状态机：
 * <ul>
 *   <li><b>点按侧键4（松开触发）</b>：未按过左/右键则触发 EF-Extra 抓取派生；若按住期间按过左/右键，
 *       则标记本次侧键4已消费（让位于职业系统组合键），且锁死本次左键按压周期直到松开。</li>
 *   <li><b>长按左键（≥ 5 tick，且未被侧键4组合消费）</b>：触发 WOM 弑神镰刀大风车（antitheus_lapse）；
 *       同时拦截 Epic Fight 原生长按左键触发 {@link SkillSlots#WEAPON_INNATE}。</li>
 *   <li><b>右键</b>：完全不拦截，100% 保留给 Epic Fight 防御/格挡及抓取后的吸血派生。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EclipseScytheInputHandler {

    private static final UUID LISTENER_ID = UUID.nameUUIDFromBytes(
            "tachiaddon:eclipse_scythe_client_listener".getBytes(StandardCharsets.UTF_8));

    /** 左键长按触发大风车的门槛（5 tick = 0.25s）。 */
    private static final int WHIRLWIND_HOLD_TICKS = 5;
    /** 按住持续续转的间隔（16 tick = 0.80s），松开即重置。 */
    private static final int WHIRLWIND_REPEAT_TICKS = 16;

    private static boolean side4WasDown;
    private static boolean side4Consumed;
    private static boolean leftWasDown;
    private static boolean leftConsumedUntilRelease;
    private static int leftHoldTicks;
    private static int nextWhirlwindTick;
    private static LocalPlayerPatch attachedPatch;

    private EclipseScytheInputHandler() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            resetAll();
            attachedPatch = null;
            return;
        }

        LocalPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, LocalPlayerPatch.class);
        ensureClientListener(patch);

        boolean uiBlocked = mc.screen != null || mc.getConnection() == null || !mc.isWindowActive();
        boolean active = !uiBlocked && player.isAlive()
                && patch != null && patch.isEpicFightMode()
                && EclipseScytheManager.isHoldingEclipseScythe(player);

        if (!active) {
            resetAll();
            return;
        }

        long window = mc.getWindow().getWindow();
        boolean side4Down = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_4) == GLFW.GLFW_PRESS;
        boolean leftDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS
                || mc.options.keyAttack.isDown();
        boolean rightDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS
                || mc.options.keyUse.isDown();

        // 1. 侧键4 状态机：按下挂起 → 期间按左右键消费并锁死左键 → 松开未消费则触发抓取
        if (side4Down) {
            if (!side4WasDown) {
                side4WasDown = true;
                side4Consumed = false;
            }
            if (leftDown) {
                side4Consumed = true;
                leftConsumedUntilRelease = true;
                leftHoldTicks = 0;
            }
            if (rightDown) {
                side4Consumed = true;
            }
        } else if (side4WasDown) {
            boolean shouldFireGrab = !side4Consumed && !patch.getEntityState().hurt();
            side4WasDown = false;
            side4Consumed = false;
            if (shouldFireGrab) {
                TachiNetwork.sendToServer(new EclipseScythePacket(EclipseScythePacket.Action.GRAB));
            }
        }

        // 2. 左键长按大风车状态机（抓取派生期间不抢左键，让左键正常触发斩首派生）
        if (!leftDown) {
            leftWasDown = false;
            leftConsumedUntilRelease = false;
            leftHoldTicks = 0;
            nextWhirlwindTick = WHIRLWIND_HOLD_TICKS;
            return;
        }

        if (!leftWasDown) {
            leftWasDown = true;
            leftHoldTicks = 0;
            nextWhirlwindTick = WHIRLWIND_HOLD_TICKS;
        }

        if (side4Down || leftConsumedUntilRelease || EclipseScytheManager.isInGrabSequence(patch)) {
            return;
        }

        leftHoldTicks++;
        if (leftHoldTicks >= nextWhirlwindTick) {
            nextWhirlwindTick = leftHoldTicks + WHIRLWIND_REPEAT_TICKS;
            TachiNetwork.sendToServer(new EclipseScythePacket(EclipseScythePacket.Action.WHIRLWIND));
        }
    }

    /** 拦截 Epic Fight 原生长按左键触发 WEAPON_INNATE：融合镰刀的抓取只由侧键4 触发。 */
    private static void ensureClientListener(LocalPlayerPatch patch) {
        if (patch == null || patch == attachedPatch) {
            return;
        }
        attachedPatch = patch;
        patch.getEventListener().addEventListener(
                PlayerEventListener.EventType.SKILL_CAST_EVENT,
                LISTENER_ID,
                EclipseScytheInputHandler::onSkillCast);
    }

    private static void onSkillCast(SkillCastEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !EclipseScytheManager.isHoldingEclipseScythe(player)) {
            return;
        }
        SkillSlot slot = event.getSkillContainer().getSlot();
        if (slot == SkillSlots.WEAPON_INNATE) {
            event.setCanceled(true);
        }
    }

    private static void resetAll() {
        side4WasDown = false;
        side4Consumed = false;
        leftWasDown = false;
        leftConsumedUntilRelease = false;
        leftHoldTicks = 0;
        nextWhirlwindTick = WHIRLWIND_HOLD_TICKS;
    }
}
