package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientWorldIntroCutsceneHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：开始（或强制重播）首次进入世界的苏醒过场。
 *
 * <p>登录自动触发时带 {@code forceReplay = false}（客户端若已经在播则忽略重复包）；
 * {@code /isekai intro replay} 带 {@code true}，即使正在播放也从头重来。</p>
 *
 * @param forceReplay 是否强制从头重播
 */
public record StartWorldIntroCutscenePacket(boolean forceReplay) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(forceReplay);
    }

    public static StartWorldIntroCutscenePacket decode(FriendlyByteBuf buffer) {
        return new StartWorldIntroCutscenePacket(buffer.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        StartWorldIntroCutscenePacket packet = this;

        // 专用服务器不加载客户端 handler，必须用 DistExecutor 做侧检查（同 BossCutsceneTransitionPacket）。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            ClientWorldIntroCutsceneHandler.start(packet.forceReplay);
        });

        context.setPacketHandled(true);
    }
}
