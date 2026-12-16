package com.example.isekai_life.network.boss;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：Boss 处决演出（Boss 本体、受害者、演出风格 ID、时长）。
 *
 * <p>客户端表现通过静态 {@link #setClientHandler(Consumer)} 钩子绑定。</p>
 */
public record BossExecutionCutscenePacket(
        int bossEntityId,
        int victimEntityId,
        String styleId,
        int durationTicks) {

    private static volatile Consumer<BossExecutionCutscenePacket> clientHandler;

    /** 客户端 Handler 初始化时绑定；传 null 可解绑。 */
    public static void setClientHandler(Consumer<BossExecutionCutscenePacket> handler) {
        clientHandler = handler;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(bossEntityId);
        buffer.writeVarInt(victimEntityId);
        buffer.writeUtf(styleId == null ? "" : styleId, 128);
        buffer.writeVarInt(durationTicks);
    }

    public static BossExecutionCutscenePacket decode(FriendlyByteBuf buffer) {
        return new BossExecutionCutscenePacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readUtf(),
                buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        BossExecutionCutscenePacket packet = this;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            Consumer<BossExecutionCutscenePacket> handler = clientHandler;
            if (handler != null) {
                handler.accept(packet);
            }
        });
        context.setPacketHandled(true);
    }
}
