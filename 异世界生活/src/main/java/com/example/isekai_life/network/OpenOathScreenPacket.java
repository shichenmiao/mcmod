package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientScreens;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：打开「冒险者凭证」的血誓刻印界面。
 *
 * <p>不做 {@code Menu}（容器菜单）而直接开 {@code Screen}：这里没有任何物品槽位要同步，
 * 容器菜单会强迫我们写一个 MenuType、一个 Container、一个 MenuScreen，多三倍代码换零收益。</p>
 */
public record OpenOathScreenPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static OpenOathScreenPacket decode(FriendlyByteBuf buffer) {
        return new OpenOathScreenPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> ClientScreens::openOathScreen);
        context.setPacketHandled(true);
    }
}
