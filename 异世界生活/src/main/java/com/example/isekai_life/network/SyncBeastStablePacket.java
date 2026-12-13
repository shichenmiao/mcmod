package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientBeastStableData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：整份兽栏状态下发（出战槽 / 容量 / 每条契约兽的等级、经验、技能、休眠）。
 *
 * <p>与 {@code SyncBerserkerPacket} 同一口径：<b>只发给本人</b>。兽栏是私有状态，
 * 广播给其他玩家等于把「他养了几只 Boss 魂兽」免费送人。</p>
 *
 * <p>为什么整份推而不是增量：兽栏最多 6 条、每条只有几个标量，整份包 &lt; 1KB；
 * 增量协议要维护版本号与补丁队列，收益为零、出错面却大一圈。</p>
 *
 * <p>⚠ 坑：{@code CompoundTag} 是可变对象，这里直接持有服务端状态里的同一份引用是危险的
 * （后续 tick 改了它，已编码/未发送的包会跟着变）。调用方在构造前应当传入 {@code toNetworkTag()}
 * 的<b>新副本</b>——{@code BeastStableHandler.sync} 就是这么做的。</p>
 */
public record SyncBeastStablePacket(CompoundTag stableTag, long serverTick) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeNbt(this.stableTag == null ? new CompoundTag() : this.stableTag);
        buffer.writeLong(this.serverTick);
    }

    public static SyncBeastStablePacket decode(FriendlyByteBuf buffer) {
        CompoundTag tag = buffer.readNbt();
        return new SyncBeastStablePacket(tag == null ? new CompoundTag() : tag, buffer.readLong());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        // 用 unsafeRunWhenOn 而不是直接 import Minecraft：专用服务端上类加载器没有客户端类，
        // 直接引用会在类解析阶段抛 NoClassDefFoundError（服务端启动就崩，不是进游戏才崩）。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientBeastStableData.apply(
                this.stableTag, this.serverTick));
        context.setPacketHandled(true);
    }
}
