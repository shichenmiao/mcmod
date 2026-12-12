package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.TachiComboAttack;
import com.hm.tachiaddon.item.TachiItem;
import com.p1nero.invincible.api.skill.ComboNode;
import com.p1nero.invincible.api.skill.ComboType;
import com.p1nero.invincible.skill.ComboBasicAttack;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import yesman.epicfight.client.world.capabilites.entitypatch.player.LocalPlayerPatch;
import yesman.epicfight.network.EpicFightNetworkManager;
import yesman.epicfight.network.client.CPSkillRequest;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;

/**
 * 客户端输入：纳刀（侧键）与长按固有技（按住左键）。
 *
 * <h3>为什么全部自己做，而不是交给无坚不摧 / Epic Fight 的输入层</h3>
 * <ul>
 *   <li>本整合包装了 Nightfall，它用 Mixin 覆写了 {@code invincible.client.InputManager}：
 *       长按会被改写成 {@code pressedTime = 1}，侧键连包都发不出来（实测只有按下的
 *       {@code InputEvent.MouseButton} 到达 Forge）。</li>
 *   <li>Epic Fight 自己的同键长按分支要求 {@code canPlayAttackAnimation()}，
 *       而连招技能会取消 {@code BASIC_ATTACK}，那条分支实际走不到。</li>
 * </ul>
 *
 * <p>所以这里只做两件很确定的事：轮询自己的 {@link TachiKeyMappings#SHEATH}，
 * 以及用 GLFW 的物理鼠标状态量长按时长；命中后直接构造 Epic Fight 的 {@code CPSkillRequest}
 * （格式与无坚不摧完全一致：{@code int comboType + int pressedTime + long inputInterval}），
 * 用两个「输入层不会自发使用」的占位 ComboType 精确路由到纳刀 / 固有技节点。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TachiInputHandler {

    /** 长按判定：10 tick = 0.5 秒 */
    private static final int LONG_PRESS_TICKS = 10;

    /**
     * 纳刀 / 收刀的通道。
     *
     * <p>必须挑一个「子类型里没有任何连招边」的组合类型：父类在精确边取不到时会回退到子类型，
     * 而 {@code KEY_1} 在各攻击节点上都有边——用 {@code KEY_1_2} 当通道时，
     * 「拔刀斩后按侧键」会被回退成一次普攻（实测日志 last=77 direct=null fallbackKEY1=68）。
     * {@code KEY_2_3} 的子类型是右键 KEY_2 与侧键 KEY_3，树里都没有边，回退必然落空。</p>
     */
    public static final ComboType SHEATH_CHANNEL = ComboNode.ComboTypes.KEY_2_3;

    private static boolean lastLeftDown;
    private static int attackHoldTicks;
    private static boolean longPressFired;

    private TachiInputHandler() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;

        // UI 打开 / 未进世界：不能操作
        boolean uiBlocked = player == null || minecraft.screen != null || minecraft.getConnection() == null;

        LocalPlayerPatch playerPatch = null;
        boolean combatReady = false;
        if (!uiBlocked) {
            playerPatch = EpicFightCapabilities.getEntityPatch(player, LocalPlayerPatch.class);
            combatReady = playerPatch != null
                    && playerPatch.isEpicFightMode()
                    && player.getMainHandItem().getItem() instanceof TachiItem;
        }

        // ---- 侧键：纳刀 / 收刀 ----
        // ⚠ 必须先于「左键状态」判定：上一版把左键检查提到这里之前，
        //    导致不按左键时整个 tick 提前 return，侧键点击永远轮询不到（纳刀"完全没反应"）。
        // 另外无论能否施放都把点击吃掉，避免在非战斗状态攒一堆点击、下次进战斗一次性连放。
        while (TachiKeyMappings.SHEATH.consumeClick()) {
            if (combatReady) {
                sendCombo(playerPatch, SHEATH_CHANNEL);
            }
        }

        if (!combatReady) {
            resetHold();
            lastLeftDown = false;
            return;
        }

        // ---- 左键长按：原版固有技 ----
        // 直接读 GLFW 的物理鼠标状态：
        // 不用 KeyMapping.isDown()（Epic Fight 战斗模式接管左键后 vanilla 的 keyAttack 状态不可靠）；
        // 也不能靠 InputEvent.MouseButton 的松开事件（实测合成鼠标事件只送来按下、没有松开）。
        long window = minecraft.getWindow().getWindow();
        boolean leftDown = GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;

        if (!leftDown) {
            lastLeftDown = false;
            resetHold();
            return;
        }

        if (!lastLeftDown) {
            attackHoldTicks = 0;
            longPressFired = false;
        }
        lastLeftDown = true;

        if (longPressFired) {
            return;
        }
        if (++attackHoldTicks >= LONG_PRESS_TICKS) {
            longPressFired = true;
            sendCombo(playerPatch, TachiComboAttack.LONG_PRESS_CHANNEL);
        }
    }

    private static void sendCombo(LocalPlayerPatch playerPatch, ComboType type) {
        SkillContainer container = playerPatch.getSkill(SkillSlots.WEAPON_INNATE);
        if (!(container.getSkill() instanceof ComboBasicAttack)) {
            return;
        }

        FriendlyByteBuf body = new FriendlyByteBuf(Unpooled.buffer());
        body.writeInt(type.universalOrdinal());
        body.writeInt(1);
        body.writeLong(0L);

        CPSkillRequest packet = new CPSkillRequest(container.getSlot());
        packet.getBuffer().writeBytes(body);
        EpicFightNetworkManager.sendToServer(packet);

        // INFO：每次按键只一条，量很小；出问题时用户直接把日志发来就能定位是哪条通道没生效
        Tachiaddon.LOGGER.info("[tachiaddon] combo input sent: {}", type);
    }

    private static void resetHold() {
        attackHoldTicks = 0;
        longPressFired = false;
    }
}
