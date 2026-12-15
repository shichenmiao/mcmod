package com.example.isekai_life.network;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;

public record SyncWalletPacket(long balance,long delta,int guildLevel,boolean autoDeposit,String rank){
    public void encode(FriendlyByteBuf b){
        b.writeLong(balance).writeLong(delta).writeInt(guildLevel).writeBoolean(autoDeposit);
        b.writeUtf(rank,8);
    }
    public static SyncWalletPacket decode(FriendlyByteBuf b){
        return new SyncWalletPacket(b.readLong(),b.readLong(),b.readInt(),b.readBoolean(),b.readUtf(8));
    }
    public void handle(Supplier<NetworkEvent.Context> ctx){
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
            ()->()->com.example.isekai_life.client.WalletView.receive(this));
        ctx.get().setPacketHandled(true);
    }
}
