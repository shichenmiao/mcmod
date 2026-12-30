package com.example.isekai_sins.network;

import com.example.isekai_sins.IsekaiSins;
import com.example.isekai_sins.network.boss.BossExecutionCutscenePacket;
import com.example.isekai_sins.network.boss.BossIntroCameraPacket;
import com.example.isekai_sins.network.boss.BossMindControlClientPacket;
import com.example.isekai_sins.network.boss.BossQteEscapePacket;
import com.example.isekai_sins.network.boss.BossTelegraphZonePacket;
import com.example.isekai_sins.network.boss.SyncBossStateMachinePacket;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * DLC 独立网络通道 {@code isekai_sins:main}。
 */
public final class SinNetworkHandler {

    /** 独立于本体的协议版本；DLC 包结构变化时同步递增。 */
    private static final String PROTOCOL = "1";

    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(IsekaiSins.MOD_ID, "main"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(PROTOCOL::equals)
            .serverAcceptedVersions(PROTOCOL::equals)
            .simpleChannel();

    private SinNetworkHandler() {
    }

    /** 在 {@code FMLCommonSetupEvent#enqueueWork} 里调用。 */
    public static void register() {
        int id = 0;

        // ---- 6 个 network.boss.* 包 ----
        register(BossIntroCameraPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossIntroCameraPacket::encode, BossIntroCameraPacket::decode, BossIntroCameraPacket::handle);
        register(SyncBossStateMachinePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncBossStateMachinePacket::encode, SyncBossStateMachinePacket::decode, SyncBossStateMachinePacket::handle);
        register(BossTelegraphZonePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossTelegraphZonePacket::encode, BossTelegraphZonePacket::decode, BossTelegraphZonePacket::handle);
        // QTE 挣脱包为双向：S2C 下发 QTE 状态，C2S 上报挣脱进度（同一结构注册两个方向）
        register(BossQteEscapePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossQteEscapePacket::encode, BossQteEscapePacket::decode, BossQteEscapePacket::handle);
        register(BossQteEscapePacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                BossQteEscapePacket::encode, BossQteEscapePacket::decode, BossQteEscapePacket::handle);
        register(BossMindControlClientPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossMindControlClientPacket::encode, BossMindControlClientPacket::decode, BossMindControlClientPacket::handle);
        register(BossExecutionCutscenePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossExecutionCutscenePacket::encode, BossExecutionCutscenePacket::decode, BossExecutionCutscenePacket::handle);

        // ---- DLC 饰品与客户端表现包 ----
        register(DelusionScreenEffectPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                DelusionScreenEffectPacket::encode, DelusionScreenEffectPacket::decode, DelusionScreenEffectPacket::handle);
        register(FrozenShotPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                FrozenShotPacket::encode, FrozenShotPacket::decode, FrozenShotPacket::handle);
        register(SinCurioActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                SinCurioActionPacket::encode, SinCurioActionPacket::decode, SinCurioActionPacket::handle);
    }

    private static <T> void register(Class<T> type, int id, NetworkDirection direction,
                                     BiConsumer<T, FriendlyByteBuf> encoder,
                                     Function<FriendlyByteBuf, T> decoder,
                                     BiConsumer<T, Supplier<NetworkEvent.Context>> handler) {
        CHANNEL.messageBuilder(type, id, direction)
                .encoder(encoder)
                .decoder(decoder)
                .consumerMainThread(handler)
                .add();
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }

    public static void sendToTrackingEntity(Object message, Entity entity) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY.with(() -> entity), message);
    }

    public static void sendToTrackingEntityAndSelf(Object message, Entity entity) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), message);
    }

    public static void sendToAll(Object message) {
        CHANNEL.send(PacketDistributor.ALL.noArg(), message);
    }
}
