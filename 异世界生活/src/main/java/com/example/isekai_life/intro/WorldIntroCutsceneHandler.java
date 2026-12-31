package com.example.isekai_life.intro;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.BossCutsceneBridge;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.StartWorldIntroCutscenePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 服务端：首次进入世界时给玩家挂伤害保护窗并下发苏醒过场；同时提供命令用的重播/重置入口。
 *
 * <p>「已看」标记落在 {@link PlayerData}（ForgeData）里，跨死亡保留；登录事件只在
 * 存活且非旁观时自动触发一次，避免旁观者/死亡状态误播。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID)
public final class WorldIntroCutsceneHandler {

    private WorldIntroCutsceneHandler() {
    }

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && !PlayerData.hasWatchedWorldIntro(player)
                && player.isAlive()
                && !player.isSpectator()) {
            PlayerData.setWatchedWorldIntro(player, true);
            BossCutsceneBridge.grantProtection(player, WorldIntroCutsceneMath.PROTECTION_TICKS);
            NetworkHandler.sendToPlayer(player, new StartWorldIntroCutscenePacket(false));
        }
    }

    /**
     * 强制重播：挂保护窗并下发 {@code forceReplay = true} 的包。
     * 同时把已看标记置 true，避免重播后下次登录又自动触发一遍。
     */
    public static void replay(ServerPlayer player) {
        if (player == null) {
            return;
        }
        PlayerData.setWatchedWorldIntro(player, true);
        BossCutsceneBridge.grantProtection(player, WorldIntroCutsceneMath.PROTECTION_TICKS);
        NetworkHandler.sendToPlayer(player, new StartWorldIntroCutscenePacket(true));
    }

    /** 重置「已看」标记：下次进入世界时再次自动触发。 */
    public static void reset(ServerPlayer player) {
        if (player != null) {
            PlayerData.setWatchedWorldIntro(player, false);
        }
    }
}
