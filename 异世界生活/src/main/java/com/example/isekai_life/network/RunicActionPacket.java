package com.example.isekai_life.network;

import com.example.isekai_life.enchanting.RunicEnchantMenu;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Origin -1 selects the weapon, otherwise it is a player inventory index. */
public record RunicActionPacket(int container, Action action, int index, int origin, int part) {
    public enum Action { HIT, RESET, EXTRACT, SOCKET, REMOVE, GEM_SOCKET, GEM_REMOVE }

    public void encode(FriendlyByteBuf buf) {
        buf.writeVarInt(container).writeEnum(action).writeByte(index).writeByte(origin).writeByte(part);
    }

    public static RunicActionPacket decode(FriendlyByteBuf buf) {
        return new RunicActionPacket(buf.readVarInt(), buf.readEnum(Action.class), buf.readByte(), buf.readByte(), buf.readByte());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        var ctx = supplier.get();
        var p = ctx.getSender();
        if (p != null && p.containerMenu instanceof RunicEnchantMenu menu && menu.containerId == container
                && menu.stillValid(p) && menu.getCarried().isEmpty()) menu.act(p, this);
        ctx.setPacketHandled(true);
    }
}
