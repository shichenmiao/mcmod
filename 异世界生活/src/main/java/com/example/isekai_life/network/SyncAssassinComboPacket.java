package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientAssassinComboData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：把刺客连击流的「影子点 / 上限 / 残影 / 影舞剩余」推给本人。
 *
 * <p>与 {@link SyncBerserkerPacket} 完全同构（同样只发本人、节流交给 handler 的脏标记），
 * 差别只是载荷换成连击流的资源。</p>
 *
 * <p>⚠ 坑（与血池包同一个）：{@link #handle} 里必须走
 * {@link DistExecutor#unsafeRunWhenOn}，不能在方法体里直接引用
 * {@code ClientAssassinComboData} 之外的客户端类。专用服务端上类加载器没有客户端类，
 * 直接引用会在<b>类解析阶段</b>抛 {@code NoClassDefFoundError}——
 * 而且是服务端一启动就崩，不是进游戏才崩，排查时很容易误当成注册代码写错。</p>
 */
public record SyncAssassinComboPacket(int shadowPoints, int maxShadowPoints,
                                      int mirageCount, boolean mirageProtected,
                                      int shadowDanceTicks) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.shadowPoints);
        buffer.writeVarInt(this.maxShadowPoints);
        buffer.writeVarInt(this.mirageCount);
        buffer.writeBoolean(this.mirageProtected);
        buffer.writeVarInt(this.shadowDanceTicks);
    }

    public static SyncAssassinComboPacket decode(FriendlyByteBuf buffer) {
        return new SyncAssassinComboPacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readBoolean(),
                buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        // 用 unsafeRunWhenOn 而不是直接 import 客户端类：见类注释里的 NoClassDefFoundError 坑。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientAssassinComboData.apply(
                this.shadowPoints,
                this.maxShadowPoints,
                this.mirageCount,
                this.mirageProtected,
                this.shadowDanceTicks));
        context.setPacketHandled(true);
    }
}
