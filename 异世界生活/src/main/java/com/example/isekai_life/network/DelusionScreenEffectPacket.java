package com.example.isekai_life.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record DelusionScreenEffectPacket(int ticks) {
    public void encode(FriendlyByteBuf b) { b.writeVarInt(ticks); }
    public static DelusionScreenEffectPacket decode(FriendlyByteBuf b) { return new DelusionScreenEffectPacket(b.readVarInt()); }
    public void handle(Supplier<NetworkEvent.Context> c) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
            ()->()->com.example.isekai_life.client.WorkshopKeys.dream(ticks));
        c.get().setPacketHandled(true);
    }
}
