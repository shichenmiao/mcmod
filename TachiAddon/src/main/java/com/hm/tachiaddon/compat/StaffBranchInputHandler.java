package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.network.StaffBranchPacket;
import com.hm.tachiaddon.network.StaffBranchPacket.Action;
import com.hm.tachiaddon.network.TachiNetwork;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.api.client.input.action.EpicFightInputAction;
import yesman.epicfight.client.ClientEngine;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener.EventType;
import yesman.epicfight.world.entity.eventlistener.SkillCastEvent;

import java.util.UUID;

@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, value = Dist.CLIENT)
public final class StaffBranchInputHandler {
    private static final UUID LISTENER = UUID.fromString("cf94cc31-d729-47b7-9719-0246cab67c26");
    private enum Input { IDLE, HOLDING, BUFFERED_TAP, TRIGGERED }
    private static Input input = Input.IDLE;
    private static LocalPlayerPatch attached;
    private static ItemStack staff;
    private static StaffBranchManager.Window window;
    private static int holdTicks;
    private static boolean passthroughBasicAttack;

    private static void send(Action action) {
        TachiNetwork.sendToServer(new StaffBranchPacket(action));
    }

    private static void reset() {
        if (input == Input.HOLDING && Minecraft.getInstance().getConnection() != null) send(Action.CANCEL);
        input = Input.IDLE;
        window = null;
        staff = null;
        attached = null;
    }

    @SubscribeEvent
    public static void screen(ScreenEvent.Opening event) {
        if (event.getNewScreen() != null) reset();
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        input = Input.IDLE;
        reset();
    }

    private static boolean observe(Minecraft mc) {
        var player = mc.player;
        if (player == null || mc.screen != null || !mc.isWindowActive()) {
            reset();
            return false;
        }
        var patch = EpicFightCapabilities.getEntityPatch(player, LocalPlayerPatch.class);
        if (!StaffBranchManager.eligible(player, patch)) {
            reset();
            return false;
        }
        if (attached != patch || staff != player.getMainHandItem()) {
            reset();
            staff = player.getMainHandItem();
            attached = patch;
            window = new StaffBranchManager.Window();
            patch.getEventListener().addEventListener(EventType.SKILL_CAST_EVENT, LISTENER,
                    StaffBranchInputHandler::onCast);
        }
        window.observe(patch, player.tickCount);
        return true;
    }

    // Capture the physical edge before Minecraft distributes it to both EF and vanilla mappings.
    // A press and release between two client ticks still leaves one HOLDING transition.
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void mouse(InputEvent.MouseButton.Pre event) {
        if (event.getButton() != GLFW.GLFW_MOUSE_BUTTON_LEFT || event.getAction() != GLFW.GLFW_PRESS) return;
        var mc = Minecraft.getInstance();
        if (!EpicFightInputAction.ATTACK.keyMapping().matchesMouse(event.getButton()) || !observe(mc)
                || !window.open(mc.player.tickCount, 14)) return;
        event.setCanceled(true);
        if (input == Input.IDLE) {
            input = Input.HOLDING;
            holdTicks = 0;
            send(Action.HOLD_START);
        }
    }

    private static void onCast(SkillCastEvent event) {
        if (input == Input.IDLE) return;
        var slot = event.getSkillContainer().getSlot();
        if (slot == SkillSlots.BASIC_ATTACK && passthroughBasicAttack) {
            passthroughBasicAttack = false;
        } else if (slot == SkillSlots.BASIC_ATTACK || slot == SkillSlots.WEAPON_INNATE) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        var mc = Minecraft.getInstance();
        if (!observe(mc) || input == Input.IDLE) return;
        while (mc.options.keyAttack.consumeClick()) {}
        while (EpicFightInputAction.ATTACK.keyMapping().consumeClick()) {}
        boolean down = GLFW.glfwGetMouseButton(mc.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT)
                == GLFW.GLFW_PRESS;
        if (input == Input.TRIGGERED) {
            if (!down) input = Input.IDLE;
            return;
        }
        if (window.spent) {
            reset();
            return;
        }
        if (input == Input.HOLDING) {
            if (down) {
                if (++holdTicks >= StaffBranchManager.HOLD_TICKS
                        && attached.getEntityState().canBasicAttack() && !attached.isInAir()) {
                    send(Action.TRIGGER);
                    window.consume();
                    input = Input.TRIGGERED;
                }
                return;
            }
            send(Action.CANCEL);
            input = Input.BUFFERED_TAP;
        }
        // Buffer during startup without asking EF to reserve or recast the same click.
        if (!window.open(mc.player.tickCount, 14 + StaffBranchManager.HOLD_TICKS)) {
            input = Input.IDLE;
        } else if (attached.getEntityState().canBasicAttack() && !attached.isInAir()) {
            window.consume();
            passthroughBasicAttack = true;
            try {
                var attack = attached.getSkill(SkillSlots.BASIC_ATTACK);
                if (attack.sendCastRequest(attached, ClientEngine.getInstance().controlEngine).isExecutable()) {
                    mc.player.resetAttackStrengthTicker();
                }
            } finally {
                passthroughBasicAttack = false;
                input = Input.IDLE;
            }
        }
    }
}
