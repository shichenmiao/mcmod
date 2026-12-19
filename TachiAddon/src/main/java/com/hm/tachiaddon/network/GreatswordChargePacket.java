package com.hm.tachiaddon.network;

import com.hm.tachiaddon.compat.GreatswordChargeManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 大剑蓄力输入包：客户端按住/松开/取消时发给服务端，由 {@link GreatswordChargeManager} 驱动状态机。
 */
public final class GreatswordChargePacket {

    public enum Action {
        START,
        RELEASE,
        CANCEL
    }

    private final Action action;

    public GreatswordChargePacket(Action action) {
        this.action = action;
    }

    public Action action() {
        return this.action;
    }

    public static void encode(GreatswordChargePacket packet, FriendlyByteBuf buf) {
        buf.writeEnum(packet.action);
    }

    public static GreatswordChargePacket decode(FriendlyByteBuf buf) {
        return new GreatswordChargePacket(buf.readEnum(Action.class));
    }

    public static void handle(GreatswordChargePacket packet, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender != null) {
                GreatswordChargeManager.handleAction(sender, packet.action);
            }
        });
        context.setPacketHandled(true);
    }
}
