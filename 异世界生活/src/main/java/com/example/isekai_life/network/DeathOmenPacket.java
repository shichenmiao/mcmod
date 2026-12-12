package com.example.isekai_life.network;

import com.example.isekai_life.skill.AssassinHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：死兆（默认鼠标侧键5）。
 *
 * <p>空包：目标由服务端按准星选，客户端只说「我按了」。
 * 对同一个目标再按一次 = 取消标记。</p>
 */
public record DeathOmenPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static DeathOmenPacket decode(FriendlyByteBuf buffer) {
        return new DeathOmenPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> AssassinHandler.markDeathOmen(player));
        }
        context.setPacketHandled(true);
    }
}
