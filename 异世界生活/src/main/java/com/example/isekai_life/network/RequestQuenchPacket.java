package com.example.isekai_life.network;

import com.example.isekai_life.profession.ForgesmithHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：给主手的匠魂工具打「淬火印记」。
 *
 * <p>只传「想要的印记等级」，能不能打由 {@link ForgesmithHandler} 重新判定：
 * 职业对不对、等级够不够、手上是不是匠魂工具、材料够不够。客户端改 jar 也刷不出印记。</p>
 */
public record RequestQuenchPacket(int markLevel) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.markLevel);
    }

    public static RequestQuenchPacket decode(FriendlyByteBuf buffer) {
        return new RequestQuenchPacket(buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            // 改背包/写 NBT 必须在主线程
            context.enqueueWork(() -> ForgesmithHandler.handleQuench(player, this.markLevel));
        }
        context.setPacketHandled(true);
    }
}
