package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientExtremeSlashWindow;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：极限切割的招架窗口打开了（处决动画已经开始播放）。
 *
 * <h2>为什么必须由服务端说「窗口开了」</h2>
 * 让客户端靠「我刚按过组合键」自己猜窗口，会在服务端拒绝时出错：冷却中 / 准星没目标 / 正在隐身，
 * 客户端都白拦 1.5 秒右键，表现是「按右键没反应」。所以窗口只认服务端这一次确认。
 *
 * <p>字段就一个 {@code ticks}（窗口长度）；客户端拿到后换算成本地 tick 截止点，
 * 只用来决定「这一次右键要不要转成招架请求」，权威判定仍在服务端。</p>
 */
public record ExtremeSlashWindowPacket(int ticks) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(ticks);
    }

    public static ExtremeSlashWindowPacket decode(FriendlyByteBuf buffer) {
        return new ExtremeSlashWindowPacket(buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ExtremeSlashWindowPacket packet = this;
        // 专用服务器上没有 ClientExtremeSlashWindow 这个类，必须走 DistExecutor 做侧检查
        // （与 OpenOathScreenPacket 同一条纪律），否则服务端加载包类时会 NoClassDefFoundError。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> ClientExtremeSlashWindow.open(packet.ticks));
        context.setPacketHandled(true);
    }
}
