package com.example.isekai_life.network.boss;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：Boss 开场特写运镜。
 *
 * <p>客户端处理逻辑不直接写在本包里：通过静态 {@link #setClientHandler(Consumer)} 钩子由
 * 客户端 Handler 在初始化时绑定，服务端加载本类时不会解析到任何客户端类型。</p>
 */
public record BossIntroCameraPacket(
        int bossEntityId,
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        int durationTicks) {

    private static volatile Consumer<BossIntroCameraPacket> clientHandler;

    /** 客户端 Handler 初始化时绑定；传 null 可解绑。 */
    public static void setClientHandler(Consumer<BossIntroCameraPacket> handler) {
        clientHandler = handler;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(bossEntityId);
        buffer.writeDouble(x);
        buffer.writeDouble(y);
        buffer.writeDouble(z);
        buffer.writeFloat(yaw);
        buffer.writeFloat(pitch);
        buffer.writeVarInt(durationTicks);
    }

    public static BossIntroCameraPacket decode(FriendlyByteBuf buffer) {
        return new BossIntroCameraPacket(
                buffer.readVarInt(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        BossIntroCameraPacket packet = this;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            Consumer<BossIntroCameraPacket> handler = clientHandler;
            if (handler != null) {
                handler.accept(packet);
            }
        });
        context.setPacketHandled(true);
    }
}
