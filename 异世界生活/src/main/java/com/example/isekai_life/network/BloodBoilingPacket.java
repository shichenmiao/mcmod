package com.example.isekai_life.network;

import com.example.isekai_life.berserker.BloodBoilingHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：血液沸腾（狂战士按 G）。
 *
 * <p>空包，与 {@link ShadowCloakPacket} / {@link BloodFeastPacket} 同构：
 * 客户端只说「我按了」，职业、是否学过、是否已在状态中、冷却全部由服务端判定。</p>
 */
public record BloodBoilingPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static BloodBoilingPacket decode(FriendlyByteBuf buffer) {
        return new BloodBoilingPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> BloodBoilingHandler.cast(player));
        }
        context.setPacketHandled(true);
    }
}
