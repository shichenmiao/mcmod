package com.example.isekai_life.network.boss;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：Boss 精神控制类表现（色欲幻觉 / 嫉妒魅惑 / 怠惰沉睡）的启停与目标。
 *
 * <p>mode：0 = 清除，1 = 色欲幻觉，2 = 嫉妒魅惑，3 = 怠惰沉睡。
 * 客户端处理通过静态 {@link #setClientHandler(Consumer)} 钩子绑定。</p>
 */
public record BossMindControlClientPacket(
        int mode,
        int durationTicks,
        int targetEntityId) {

    public static final int MODE_CLEAR = 0;
    public static final int MODE_LUST_HALLUCINATION = 1;
    public static final int MODE_JEALOUSY_CHARM = 2;
    public static final int MODE_SLOTH_SLEEP = 3;

    private static volatile Consumer<BossMindControlClientPacket> clientHandler;

    /** 客户端 Handler 初始化时绑定；传 null 可解绑。 */
    public static void setClientHandler(Consumer<BossMindControlClientPacket> handler) {
        clientHandler = handler;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(mode);
        buffer.writeVarInt(durationTicks);
        buffer.writeVarInt(targetEntityId);
    }

    public static BossMindControlClientPacket decode(FriendlyByteBuf buffer) {
        return new BossMindControlClientPacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        BossMindControlClientPacket packet = this;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            Consumer<BossMindControlClientPacket> handler = clientHandler;
            if (handler != null) {
                handler.accept(packet);
            }
        });
        context.setPacketHandled(true);
    }
}
