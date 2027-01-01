package com.hm.tachiaddon.network;

import com.hm.tachiaddon.compat.StaffBranchManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public record StaffBranchPacket(Action action) {
    public enum Action { HOLD_START, TRIGGER, CANCEL }

    static void encode(StaffBranchPacket packet, FriendlyByteBuf buffer) {
        buffer.writeEnum(packet.action);
    }

    static StaffBranchPacket decode(FriendlyByteBuf buffer) {
        return new StaffBranchPacket(buffer.readEnum(Action.class));
    }

    static void handle(StaffBranchPacket packet, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        var sender = context.getSender();
        if (sender != null) context.enqueueWork(() -> StaffBranchManager.handle(sender, packet.action));
        context.setPacketHandled(true);
    }
}
