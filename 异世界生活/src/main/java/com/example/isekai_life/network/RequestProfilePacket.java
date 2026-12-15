package com.example.isekai_life.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record RequestProfilePacket() {
    public void encode(FriendlyByteBuf b) {}
    public static RequestProfilePacket decode(FriendlyByteBuf b) { return new RequestProfilePacket(); }
    public void handle(Supplier<NetworkEvent.Context> ctx) {
        var p=ctx.get().getSender();
        if (p!=null) SyncProfilePacket.send(p);
        ctx.get().setPacketHandled(true);
    }
}
