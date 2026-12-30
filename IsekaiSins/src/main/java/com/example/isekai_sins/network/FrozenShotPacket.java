package com.example.isekai_sins.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

/** A client normally simulates arrow gravity between server corrections. */
public record FrozenShotPacket(int id,long until,double x,double y,double z) {
    public void encode(FriendlyByteBuf b){
        b.writeVarInt(id);b.writeLong(until);b.writeDouble(x);b.writeDouble(y);b.writeDouble(z);
    }
    public static FrozenShotPacket decode(FriendlyByteBuf b){
        return new FrozenShotPacket(b.readVarInt(),b.readLong(),b.readDouble(),b.readDouble(),b.readDouble());
    }
    public void handle(Supplier<NetworkEvent.Context> c){
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                ()->()->com.example.isekai_sins.client.SinClientEvents.hold(this));
        c.get().setPacketHandled(true);
    }
}
