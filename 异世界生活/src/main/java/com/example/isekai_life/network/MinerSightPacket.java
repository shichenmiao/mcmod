package com.example.isekai_life.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.List;
import java.util.function.Supplier;

public record MinerSightPacket(List<BlockPos> positions,int face) {
    public void encode(FriendlyByteBuf b){b.writeByte(face);b.writeCollection(positions,FriendlyByteBuf::writeBlockPos);}
    public static MinerSightPacket decode(FriendlyByteBuf b){
        int face=b.readByte();
        return new MinerSightPacket(b.readList(FriendlyByteBuf::readBlockPos),face);
    }
    public void handle(Supplier<NetworkEvent.Context> c){
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
            ()->()->com.example.isekai_life.client.renderer.MinerWeakpointRenderer.show(this));
        c.get().setPacketHandled(true);
    }
}
