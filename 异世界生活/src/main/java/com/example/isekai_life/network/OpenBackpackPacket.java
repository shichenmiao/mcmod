package com.example.isekai_life.network;

import com.example.isekai_life.backpack.ItemBackpack;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：按下行囊快捷键（默认 B）请求打开当前已装备的行囊。
 */
public final class OpenBackpackPacket {

    public OpenBackpackPacket() {
    }

    public static void encode(OpenBackpackPacket packet, FriendlyByteBuf buf) {
    }

    public static OpenBackpackPacket decode(FriendlyByteBuf buf) {
        return new OpenBackpackPacket();
    }

    public static void handle(OpenBackpackPacket packet, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ServerPlayer sender = ctx.getSender();
        if (sender != null) {
            ItemBackpack.open(sender, -1);
        }
        ctx.setPacketHandled(true);
    }
}
