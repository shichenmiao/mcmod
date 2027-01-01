package com.hm.tachiaddon.network;

import com.hm.tachiaddon.compat.EclipseScytheManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 融合镰刀「蚀月死镰」输入包：
 * <ul>
 *   <li>{@link Action#WHIRLWIND}：长按左键触发 WOM 弑神镰刀大风车（antitheus_lapse）</li>
 *   <li>{@link Action#GRAB}：点按侧键4（松开且未按左右键）触发 EpicFight-Extra 镰刀抓取派生</li>
 * </ul>
 */
public final class EclipseScythePacket {

    public enum Action {
        WHIRLWIND,
        GRAB
    }

    private final Action action;

    public EclipseScythePacket(Action action) {
        this.action = action;
    }

    public Action action() {
        return this.action;
    }

    public static void encode(EclipseScythePacket packet, FriendlyByteBuf buf) {
        buf.writeEnum(packet.action);
    }

    public static EclipseScythePacket decode(FriendlyByteBuf buf) {
        return new EclipseScythePacket(buf.readEnum(Action.class));
    }

    public static void handle(EclipseScythePacket packet, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer sender = context.getSender();
            if (sender != null) {
                EclipseScytheManager.handleAction(sender, packet.action);
            }
        });
        context.setPacketHandled(true);
    }
}
