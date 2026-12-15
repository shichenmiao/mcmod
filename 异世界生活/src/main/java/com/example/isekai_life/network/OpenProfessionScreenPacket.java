package com.example.isekai_life.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：打开「冒险者凭证 · 副职业」页。
 *
 * <p>与 {@link OpenOathScreenPacket} 一样，只发一个「开屏」信号；界面显示的数据来自
 * {@link SyncProfessionPacket} 推的客户端缓存。两件事分开的理由：
 * 开屏不该依赖数据是否到了，反过来数据包也不该负责开界面。</p>
 */
public record OpenProfessionScreenPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static OpenProfessionScreenPacket decode(FriendlyByteBuf buffer) {
        return new OpenProfessionScreenPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> com.example.isekai_life.client.ClientScreens::openProfessionScreen);
        context.setPacketHandled(true);
    }
}
