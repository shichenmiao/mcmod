package com.hm.tachiaddon.network;

import com.hm.tachiaddon.Tachiaddon;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/**
 * 本模组的 Forge {@link SimpleChannel}：通道名 {@code tachiaddon:main}，协议版本 {@code "1"}。
 */
public final class TachiNetwork {

    public static final String PROTOCOL_VERSION = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(Tachiaddon.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            version -> PROTOCOL_VERSION.equals(version),
            version -> PROTOCOL_VERSION.equals(version));

    private static int nextMessageId;
    private static boolean registered;

    private TachiNetwork() {
    }

    /** 在 common setup 中调用一次；重复调用是空操作。 */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        CHANNEL.registerMessage(nextMessageId++, GreatswordChargePacket.class,
                GreatswordChargePacket::encode,
                GreatswordChargePacket::decode,
                GreatswordChargePacket::handle);
        CHANNEL.registerMessage(nextMessageId++, EclipseScythePacket.class,
                EclipseScythePacket::encode,
                EclipseScythePacket::decode,
                EclipseScythePacket::handle);
        CHANNEL.registerMessage(nextMessageId++, StaffBranchPacket.class,
                StaffBranchPacket::encode, StaffBranchPacket::decode, StaffBranchPacket::handle,
                java.util.Optional.of(net.minecraftforge.network.NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }
}
