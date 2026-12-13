package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientRangerData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：把游侠共享基础层的「当前选中陷阱 / 已布置陷阱数 / 致命一箭就绪 tick /
 * 野兽契约睡眠秒数」推给本人。
 *
 * <p>与 {@link SyncSwordsmanPacket} / {@link SyncAssassinComboPacket} 完全同构
 * （同样只发本人、节流交给 Wave 2 handler 的脏标记），差别只是载荷换成游侠的资源。</p>
 *
 * <p>⚠ 坑（与前两个同步包同一个）：{@link #handle} 里必须走
 * {@link DistExecutor#unsafeRunWhenOn}。专用服务端上类加载器没有客户端类
 * （{@code ClientRangerData} 在 {@code client} 包里），直接引用会在<b>类解析阶段</b>抛
 * {@code NoClassDefFoundError}——而且是服务端一启动就崩，不是进游戏才崩，
 * 排查时很容易误当成注册代码写错。</p>
 *
 * <p>四个字段全是 {@code varInt}：陷阱序号 / 数量 / tick / 秒都不会超过 2^31，
 * 用固定宽度反而多占字节。</p>
 */
public record SyncRangerPacket(int selectedTrap, int activeTrapCount,
                               int deadeyeTicks, int beastSleepSeconds) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.selectedTrap);
        buffer.writeVarInt(this.activeTrapCount);
        buffer.writeVarInt(this.deadeyeTicks);
        buffer.writeVarInt(this.beastSleepSeconds);
    }

    public static SyncRangerPacket decode(FriendlyByteBuf buffer) {
        // 读取顺序必须与 #encode 完全一致：改字段顺序而忘改这里，表现是静默读错值（不崩），
        // 这就是 NetworkHandler.PROTOCOL 需要随包结构升版的原因。
        return new SyncRangerPacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        // 用 unsafeRunWhenOn 而不是直接 import 客户端类：见类注释里的 NoClassDefFoundError 坑。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientRangerData.apply(
                this.selectedTrap,
                this.activeTrapCount,
                this.deadeyeTicks,
                this.beastSleepSeconds));
        context.setPacketHandled(true);
    }
}
