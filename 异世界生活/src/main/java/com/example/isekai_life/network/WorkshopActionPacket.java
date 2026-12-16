package com.example.isekai_life.network;

import com.example.isekai_life.curios.sins.*;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record WorkshopActionPacket(int action) {
    public void encode(FriendlyByteBuf b){b.writeByte(action);}
    public static WorkshopActionPacket decode(FriendlyByteBuf b){return new WorkshopActionPacket(b.readByte());}
    public void handle(Supplier<NetworkEvent.Context> c) {
        var p=c.get().getSender();
        if (p!=null && p.isAlive() && !p.isSpectator() && p.containerMenu==p.inventoryMenu) switch(action){
            case 0 -> { if (CrownOfPermafrostHandler.wearing(p)) CrownOfPermafrostHandler.activate(p);
                        else TrueDelusionHandler.activate(p); }
            case 1 -> BewitchingVenomHandler.activate(p);
            case 2 -> com.example.isekai_life.profession.MinerProspectingService.sight(p);
        }
        c.get().setPacketHandled(true);
    }
}
