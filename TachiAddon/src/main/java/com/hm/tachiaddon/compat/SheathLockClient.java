package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.TachiComboSkill;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 纳刀锁的客户端那一半：换掉 {@code LocalPlayer.input} 让输入恒为零，并把坐标钉在客户端锚点上。
 *
 * <h3>为什么单独一个类</h3>
 * <ul>
 *   <li>{@link SheathLock} 不带 {@code value} 的订阅器在专用服务端也会加载，里面出现
 *       {@code net.minecraft.client.*} 会让独立服务端在事件注册阶段直接崩；</li>
 *   <li>单人游戏客户端与服务端共用一个 JVM，静态表原本是同一份——客户端掉线清表会把
 *       服务端的锚点/豁免一起抹掉。拆开后各持一张表，只在 {@link #exempt} 里被按侧分流调用。</li>
 * </ul>
 *
 * <h3>做法</h3>
 * <p>纳刀时把 {@code LocalPlayer.input} 换成一个恒为零的 {@link Input} 实例（{@code Input#tick}
 * 是空实现，字段永远是 false/0），于是 {@code aiStep} 算出 {@code zza = xxa = 0}、不产生位移，
 * Epic Fight 判定 IDLE —— 纳刀姿态不会被走路动作顶掉；解除纳刀时换回原实例。
 * 锚点约束复用 {@link SheathLock#enforceAnchor(Player, Map)}，只是表是客户端自己那张。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SheathLockClient {

    /** 恒为零的输入：Input#tick 是空实现，字段永远是 false / 0 */
    private static final Input NO_INPUT = new Input();

    /** 客户端玩家的纳刀锚点（x, z），仅锁定期间存在 */
    private static final Map<UUID, double[]> CLIENT_ANCHORS = new ConcurrentHashMap<>();

    /** 客户端拔刀斩豁免截止时间（gameTime），与服务端表完全独立 */
    private static final Map<UUID, Long> CLIENT_EXEMPT_UNTIL = new ConcurrentHashMap<>();

    /** 被替换 Input 的客户端玩家与其原 Input（换成单人/掉线时清理） */
    private static LocalPlayer lockedPlayer;
    private static Input originalInput;

    private SheathLockClient() {
    }

    /**
     * 客户端侧登记拔刀斩豁免：只写客户端表，不动服务端那张（服务端由
     * {@link SheathLock#exempt(Player, int)} 自己写）。
     */
    static void exempt(Player player, int ticks) {
        long until = player.level().getGameTime() + Math.max(1, ticks);
        CLIENT_EXEMPT_UNTIL.put(player.getUUID(), until);
        CLIENT_ANCHORS.remove(player.getUUID());
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null) {
            restoreInput();
            return;
        }
        if (minecraft.screen != null) {
            // 开着界面时不改 Input（避免在 GUI 里把玩家"卡"成零输入后恢复错实例）
            return;
        }
        if (!TachiComboSkill.isSheathed(player)) {
            restoreInput();
            CLIENT_ANCHORS.remove(player.getUUID());
            return;
        }
        if (SheathLock.isExempt(player, CLIENT_EXEMPT_UNTIL)) {
            // 拔刀斩正在放：位移交给 EF 的 root motion，别钉坐标
            return;
        }

        lockClientInput(player);
        SheathLock.enforceAnchor(player, CLIENT_ANCHORS);
    }

    /** 掉线 / 换存档时把 Input 还回去，避免把原实例带进下一个玩家 */
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        restoreInput();
        CLIENT_ANCHORS.clear();
        CLIENT_EXEMPT_UNTIL.clear();
    }

    // ---------------- 零输入 ----------------

    private static void lockClientInput(LocalPlayer player) {
        if (lockedPlayer == player && player.input == NO_INPUT) {
            return;
        }
        if (lockedPlayer != player) {
            restoreInput();
            lockedPlayer = player;
            originalInput = player.input;
        }
        player.input = NO_INPUT;
        // 只在状态变化时打一条，方便真机确认"客户端确实锁上了"
        Tachiaddon.LOGGER.info("[tachiaddon] client input locked for sheath (was {})", originalInput.getClass().getSimpleName());
    }

    private static void restoreInput() {
        if (lockedPlayer != null && originalInput != null) {
            lockedPlayer.input = originalInput;
        }
        lockedPlayer = null;
        originalInput = null;
    }
}
