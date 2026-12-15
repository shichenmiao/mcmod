package com.example.isekai_life.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.function.Supplier;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import static com.example.isekai_life.guild.Guild.*;
import net.minecraft.server.level.ServerPlayer;

public record SyncProfilePacket(String rank,int completed,int reputation,int friendship,boolean joined,
        int guildLevel,int dormLevel,String role,int poolSteel,int companionCount,int dispatchCount,
        int defeatedBossCount,long balance) {
    public static SyncProfilePacket snapshot(ServerPlayer p) {
        var d=person(p);
        var h=GuildHallSavedData.get(p).find(p.getUUID());
        var defeated=d.getCompound("defeated");
        int bosses=(int)defeated.getAllKeys().stream().filter(defeated::getBoolean).count();
        return new SyncProfilePacket(d.contains("rank")?d.getString("rank"):"F",d.getInt("completed"),
                d.getInt("reputation"),d.getInt("friendship"),h!=null,h==null?0:h.getInt("level"),
                h==null?0:h.getInt("dorm"),h==null?"NONE":h.getCompound("members").getString(key(p)),
                h==null?0:h.getCompound("pool").getInt("steel"),d.getCompound("companions").size(),
                d.getCompound("dispatch").size(),bosses,d.getLong("walletBalance"));
    }
    public static void send(ServerPlayer p) { NetworkHandler.sendToPlayer(p,snapshot(p)); }
    public void encode(FriendlyByteBuf b) {
        b.writeUtf(rank,8).writeInt(completed).writeInt(reputation).writeInt(friendship).writeBoolean(joined);
        b.writeInt(guildLevel).writeInt(dormLevel);
        b.writeUtf(role,16).writeInt(poolSteel).writeInt(companionCount)
                .writeInt(dispatchCount).writeInt(defeatedBossCount).writeLong(balance);
    }
    public static SyncProfilePacket decode(FriendlyByteBuf b) {
        return new SyncProfilePacket(b.readUtf(8),b.readInt(),b.readInt(),b.readInt(),b.readBoolean(),b.readInt(),
                b.readInt(),b.readUtf(16),b.readInt(),b.readInt(),b.readInt(),b.readInt(),b.readLong());
    }
    public void handle(Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                ()->()->com.example.isekai_life.client.PlayerProfileScreen.state=this);
        ctx.get().setPacketHandled(true);
    }
}
