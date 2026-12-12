package com.example.isekai_life.network;

import com.example.isekai_life.skill.AssassinHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：切换刺客的「影子形态」（鼠标侧键）。
 *
 * <p>空包，不带参数：切换方向由服务端读当前状态决定，客户端只管「我按了一下」。
 * 这样即使按键连点、丢包重发，服务端也只会做一次幂等的取反，不会出现「客户端认为开着、
 * 服务端认为关着」的分叉——判定永远只有服务端那一份。</p>
 *
 * <p>为什么不做成「客户端告诉服务端要开还是关」：客户端不知道服务端刚做的自动关闭
 * （死亡、换职业、被发现太久），它手里的状态随时可能是旧的。</p>
 */
public record ToggleShadowPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static ToggleShadowPacket decode(FriendlyByteBuf buffer) {
        return new ToggleShadowPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> AssassinHandler.toggleShadowForm(player));
        }
        context.setPacketHandled(true);
    }
}
