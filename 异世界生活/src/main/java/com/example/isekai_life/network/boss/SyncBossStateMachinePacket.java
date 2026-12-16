package com.example.isekai_life.network.boss;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：同步单个 Boss 的阶段、状态机、架势条与扩展显示字段。
 *
 * <p>客户端 HUD / 渲染通过静态 {@link #setClientHandler(Consumer)} 钩子消费，
 * 服务端不引用任何客户端类。</p>
 */
public record SyncBossStateMachinePacket(
        int bossEntityId,
        int phase,
        String stateName,
        String actionId,
        float posture,
        float specialProgress,
        int visualVariant) {

    private static volatile Consumer<SyncBossStateMachinePacket> clientHandler;

    /** 客户端 Handler 初始化时绑定；传 null 可解绑。 */
    public static void setClientHandler(Consumer<SyncBossStateMachinePacket> handler) {
        clientHandler = handler;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(bossEntityId);
        buffer.writeVarInt(phase);
        buffer.writeUtf(stateName == null ? "" : stateName, 64);
        buffer.writeUtf(actionId == null ? "" : actionId, 256);
        buffer.writeFloat(posture);
        buffer.writeFloat(specialProgress);
        buffer.writeVarInt(visualVariant);
    }

    public static SyncBossStateMachinePacket decode(FriendlyByteBuf buffer) {
        return new SyncBossStateMachinePacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readUtf(),
                buffer.readUtf(),
                buffer.readFloat(),
                buffer.readFloat(),
                buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        SyncBossStateMachinePacket packet = this;
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            Consumer<SyncBossStateMachinePacket> handler = clientHandler;
            if (handler != null) {
                handler.accept(packet);
            }
        });
        context.setPacketHandled(true);
    }
}
