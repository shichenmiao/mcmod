package com.example.isekai_life.network;

import com.example.isekai_life.berserker.BloodFeastHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：血之狂宴（狂战士按 V）。
 *
 * <p>空包，与 {@link ShadowCloakPacket} 同构：客户端只说「我按了」，
 * 职业、是否学过、冷却、目标筛选、伤害结算全部由服务端判定——
 * 否则改客户端就能无视冷却刷 10 秒吸血。</p>
 *
 * <p>与暗影斗篷共用 V 键：分流在客户端 {@code ClientForgeEvents#onClientTick}
 * 按「当前血誓 + 是否学过血之狂宴」决定发哪个包，服务端还会再校验一次。</p>
 */
public record BloodFeastPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static BloodFeastPacket decode(FriendlyByteBuf buffer) {
        return new BloodFeastPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> BloodFeastHandler.cast(player));
        }
        context.setPacketHandled(true);
    }
}
