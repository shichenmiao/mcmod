package com.example.isekai_life.network.boss;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：Boss 攻击预警区域（仅本机表现，不做伤害判定）。
 *
 * <p>kind：0 = 圆形，1 = 矩形，2 = 1×1 立柱，3 = 直线钢丝。
 * 客户端渲染通过静态 {@link #setClientHandler(Consumer)} 钩子绑定，本包不 import 任何客户端类。</p>
 */
public record BossTelegraphZonePacket(
        int kind,
        double x,
        double y,
        double z,
        float yaw,
        float width,
        float length,
        int durationTicks,
        int argbColor) {

    public static final int KIND_CIRCLE = 0;
    public static final int KIND_RECTANGLE = 1;
    public static final int KIND_PILLAR_1X1 = 2;
    public static final int KIND_LINE_WIRE = 3;

    private static volatile Consumer<BossTelegraphZonePacket> clientHandler;

    /** 客户端 Handler 初始化时绑定；传 null 可解绑。 */
    public static void setClientHandler(Consumer<BossTelegraphZonePacket> handler) {
        clientHandler = handler;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(kind);
        buffer.writeDouble(x);
        buffer.writeDouble(y);
        buffer.writeDouble(z);
        buffer.writeFloat(yaw);
        buffer.writeFloat(width);
        buffer.writeFloat(length);
        buffer.writeVarInt(durationTicks);
        buffer.writeInt(argbColor);
    }

    public static BossTelegraphZonePacket decode(FriendlyByteBuf buffer) {
        return new BossTelegraphZonePacket(
                buffer.readVarInt(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readDouble(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readVarInt(),
                buffer.readInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        BossTelegraphZonePacket packet = this;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            Consumer<BossTelegraphZonePacket> handler = clientHandler;
            if (handler != null) {
                handler.accept(packet);
            }
        });
        context.setPacketHandled(true);
    }
}
