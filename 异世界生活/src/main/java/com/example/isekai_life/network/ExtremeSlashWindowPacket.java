package com.example.isekai_life.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 保留旧协议包编号，避免后续消息错位。新版反制无客户端按键窗口。 */
public record ExtremeSlashWindowPacket(int ticks) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(ticks);
    }

    public static ExtremeSlashWindowPacket decode(FriendlyByteBuf buffer) {
        return new ExtremeSlashWindowPacket(buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.setPacketHandled(true);
    }
}
