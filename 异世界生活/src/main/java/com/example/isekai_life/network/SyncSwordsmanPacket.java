package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientSwordsmanData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 服务端 → 客户端：把剑士共享基础层的「盾层数 / 刃层数 / 刃上限 / 余震 / 盾誓 / 不动如山」推给本人。
 *
 * <p>与 {@link SyncAssassinComboPacket} 完全同构（同样只发本人、节流交给 handler 的脏标记），
 * 差别只是载荷换成剑士的资源。</p>
 *
 * <p>⚠ 坑（与刺客包同一个）：{@link #handle} 里必须走
 * {@link DistExecutor#unsafeRunWhenOn}，不能在方法体里直接引用客户端类之外的任何东西。
 * 专用服务端上类加载器没有客户端类，直接引用会在<b>类解析阶段</b>抛
 * {@code NoClassDefFoundError}——而且是服务端一启动就崩，不是进游戏才崩，
 * 排查时很容易误当成注册代码写错。</p>
 *
 * <p>六个字段全是 {@code varInt}：层数与非负 tick 都不会超过 2^31，用固定宽度反而多占字节。</p>
 */
public record SyncSwordsmanPacket(int shieldStacks, int bladeStacks, int bladeMaxStacks,
                                  int aftershockTicks, int bulwarkTicks, int fortressTicks) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.shieldStacks);
        buffer.writeVarInt(this.bladeStacks);
        buffer.writeVarInt(this.bladeMaxStacks);
        buffer.writeVarInt(this.aftershockTicks);
        buffer.writeVarInt(this.bulwarkTicks);
        buffer.writeVarInt(this.fortressTicks);
    }

    public static SyncSwordsmanPacket decode(FriendlyByteBuf buffer) {
        // 读取顺序必须与 #encode 完全一致：改字段顺序而忘改这里，表现是静默读错值（不崩），
        // 这就是 NetworkHandler.PROTOCOL 需要随包结构升版的原因。
        return new SyncSwordsmanPacket(
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt(),
                buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        // 用 unsafeRunWhenOn 而不是直接 import 客户端类：见类注释里的 NoClassDefFoundError 坑。
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientSwordsmanData.apply(
                this.shieldStacks,
                this.bladeStacks,
                this.bladeMaxStacks,
                this.aftershockTicks,
                this.bulwarkTicks,
                this.fortressTicks));
        context.setPacketHandled(true);
    }
}
