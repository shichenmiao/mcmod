package com.example.isekai_life.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record C2SUsePouchSlotPacket(int index) {
    public void encode(FriendlyByteBuf b) { b.writeByte(index); }
    public static C2SUsePouchSlotPacket decode(FriendlyByteBuf b) { return new C2SUsePouchSlotPacket(b.readByte()); }
    public void handle(Supplier<NetworkEvent.Context> c) {
        var p=c.get().getSender();
        if (p!=null) com.example.isekai_life.item.ItemPotionPouch.quick(p,index);
        c.get().setPacketHandled(true);
    }
}
