package com.example.isekai_life.network.boss;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Boss QTE 挣脱包（双向）：
 * <ul>
 *   <li>S2C：下发是否激活、当前挣脱进度、剩余 tick 与提示文本；</li>
 *   <li>C2S：上报客户端挣脱进度 / 是否已逃脱。</li>
 * </ul>
 *
 * <p>两个方向共用同一结构，分别通过 {@link #setClientHandler(Consumer)} /
 * {@link #setServerHandler(Consumer)} 钩子绑定；客户端分支由 DistExecutor 隔离。</p>
 */
public record BossQteEscapePacket(
        boolean active,
        float progress,
        int remainTicks,
        String prompt) {

    private static volatile Consumer<BossQteEscapePacket> clientHandler;
    private static volatile Consumer<BossQteEscapePacket> serverHandler;

    /** 客户端 Handler 初始化时绑定；传 null 可解绑。 */
    public static void setClientHandler(Consumer<BossQteEscapePacket> handler) {
        clientHandler = handler;
    }

    /** 服务端 Handler 初始化时绑定；传 null 可解绑。 */
    public static void setServerHandler(Consumer<BossQteEscapePacket> handler) {
        serverHandler = handler;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeBoolean(active);
        buffer.writeFloat(progress);
        buffer.writeVarInt(remainTicks);
        buffer.writeUtf(prompt == null ? "" : prompt, 256);
    }

    public static BossQteEscapePacket decode(FriendlyByteBuf buffer) {
        return new BossQteEscapePacket(
                buffer.readBoolean(),
                buffer.readFloat(),
                buffer.readVarInt(),
                buffer.readUtf());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        BossQteEscapePacket packet = this;
        if (context.getDirection() == NetworkDirection.PLAY_TO_CLIENT) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                Consumer<BossQteEscapePacket> handler = clientHandler;
                if (handler != null) {
                    handler.accept(packet);
                }
            });
        } else if (context.getDirection() == NetworkDirection.PLAY_TO_SERVER) {
            Consumer<BossQteEscapePacket> handler = serverHandler;
            if (handler != null) {
                handler.accept(packet);
            }
        }
        context.setPacketHandled(true);
    }
}
