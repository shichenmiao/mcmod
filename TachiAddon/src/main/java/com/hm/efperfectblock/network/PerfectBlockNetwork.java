package com.hm.efperfectblock.network;

import com.hm.efperfectblock.PerfectActionType;
import com.hm.efperfectblock.PerfectBlockConfig;
import com.hm.efperfectblock.PerfectBlockMod;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 本模组唯一的网络通道（1.20.1 Forge {@code SimpleChannel}）。
 *
 * <p>只有一个 S→C 包：完美动作的屏幕提示。服务端如果没有装本模组，客户端不会收到任何包；
 * 客户端没装时服务端发送会被 Forge 丢弃（不会踢人）。</p>
 */
public final class PerfectBlockNetwork {
    private static final String PROTOCOL = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(PerfectBlockMod.MOD_ID, "main"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(PROTOCOL::equals)
            .serverAcceptedVersions(PROTOCOL::equals)
            .simpleChannel();

    private PerfectBlockNetwork() {
    }

    public static void register() {
        int id = 0;
        CHANNEL.messageBuilder(PerfectFeedbackPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(PerfectFeedbackPacket::encode)
                .decoder(PerfectFeedbackPacket::decode)
                .consumerMainThread((message, context) -> message.handle(context))
                .add();
    }

    /** 把「该放什么字、什么颜色、淡出多久」发给这一个玩家。 */
    public static void sendHud(ServerPlayer player, PerfectActionType type) {
        if (player.connection == null) {
            return;
        }

        String text = PerfectBlockConfig.hudText(type);
        boolean translatable = PerfectBlockConfig.hudTranslatable(type);
        int color = PerfectBlockConfig.hudColor(type);
        int duration = PerfectBlockConfig.HUD_FADE_MS.get();

        if (text == null || text.isEmpty() || duration <= 0) {
            return;
        }

        try {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                    new PerfectFeedbackPacket(text, translatable, color, duration));
        } catch (RuntimeException ignored) {
            // 客户端没装本模组（通道不存在）时不必打断游戏，HUD 提示自然也没有。
        }
    }
}
