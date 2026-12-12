package com.example.isekai_life.network;

import com.example.isekai_life.skill.AssassinHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：暗影斗篷（默认 V 键）。
 *
 * <p>空包：清哪些负面状态、隐身怎么给，全部由服务端判定与执行。
 * 客户端只说「我按了」，否则改客户端就能无条件清 debuff。</p>
 */
public record ShadowCloakPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static ShadowCloakPacket decode(FriendlyByteBuf buffer) {
        return new ShadowCloakPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> AssassinHandler.shadowCloak(player));
        }
        context.setPacketHandled(true);
    }
}
