package com.example.isekai_life.network;

import com.example.isekai_life.client.AssassinRender;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record SyncAssassinStealthPacket(UUID playerId, boolean stealthed) {
    public void encode(FriendlyByteBuf buffer) {
        buffer.writeUUID(playerId);
        buffer.writeBoolean(stealthed);
    }

    public static SyncAssassinStealthPacket decode(FriendlyByteBuf buffer) {
        return new SyncAssassinStealthPacket(buffer.readUUID(), buffer.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        // NetworkHandler.register 使用 consumerMainThread。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> AssassinRender.update(playerId, stealthed));
        supplier.get().setPacketHandled(true);
    }
}
