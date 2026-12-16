package com.example.isekai_life.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record ProspectingPulsePacket(BlockPos from,BlockPos to,int color) {
    public void encode(FriendlyByteBuf b){b.writeBlockPos(from).writeBlockPos(to).writeInt(color);}
    public static ProspectingPulsePacket decode(FriendlyByteBuf b){return new ProspectingPulsePacket(b.readBlockPos(),b.readBlockPos(),b.readInt());}
    public void handle(Supplier<NetworkEvent.Context> c){
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
            ()->()->com.example.isekai_life.client.renderer.MinerWeakpointRenderer.pulse(this));
        c.get().setPacketHandled(true);
    }
}
