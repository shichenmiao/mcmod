package com.example.isekai_life.network;

import com.example.isekai_life.enchanting.RunicResearchMenu;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

public record RunicResearchPacket(int id,Action action,int index) {
    public enum Action { SELECT_ENTRY, RESEARCH_XP, RESEARCH_BOOK, RESEARCH_DONOR, EXPAND_TOME }
    public void encode(FriendlyByteBuf b) { b.writeVarInt(id).writeEnum(action).writeByte(index); }
    public static RunicResearchPacket decode(FriendlyByteBuf b) {
        return new RunicResearchPacket(b.readVarInt(),b.readEnum(Action.class),b.readByte());
    }
    public void handle(Supplier<NetworkEvent.Context> context) {
        var p=context.get().getSender();
        if (p!=null && p.containerMenu instanceof RunicResearchMenu m && m.containerId==id && m.getCarried().isEmpty())
            m.act(p,action,index);
        context.get().setPacketHandled(true);
    }
}
