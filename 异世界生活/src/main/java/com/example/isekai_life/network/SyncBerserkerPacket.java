package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientBerserkerData;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：把「血誓 / 技能点 / 池当前 / 池上限」推给本人。
 *
 * <p>只发给本人，不广播：这是私有状态，广播给其他玩家等于免费情报。</p>
 *
 * <p>同步节流在 {@code BerserkerHandler#maybeSync} 里做（脏标记 + 每 20 tick 兜底一次），
 * 不在这个包里做——包只负责搬运。</p>
 */
public record SyncBerserkerPacket(byte oathIndex, int points, float pool, float cap) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(this.oathIndex);
        buffer.writeVarInt(this.points);
        buffer.writeFloat(this.pool);
        buffer.writeFloat(this.cap);
    }

    public static SyncBerserkerPacket decode(FriendlyByteBuf buffer) {
        return new SyncBerserkerPacket(
                buffer.readByte(),
                buffer.readVarInt(),
                buffer.readFloat(),
                buffer.readFloat());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        // 用 unsafeRunWhenOn 而不是直接 import Minecraft：专用服务端上类加载器根本没有客户端类，
        // 直接引用会在类解析阶段抛 NoClassDefFoundError（而且是服务端启动就崩，不是进游戏才崩）。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientBerserkerData.apply(
                BloodOath.byIndex(this.oathIndex), this.points, this.pool, this.cap));
        context.setPacketHandled(true);
    }
}
