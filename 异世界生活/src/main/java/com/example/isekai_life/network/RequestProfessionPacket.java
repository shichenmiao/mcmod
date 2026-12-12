package com.example.isekai_life.network;

import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：修习 / 取消副职业。
 *
 * <p>只传「想干什么 + 哪个副职业」，能不能做由 {@link ProfessionHandler} 判。
 * 客户端说了不算，改 jar 也刷不出一个没实现的副职业。</p>
 */
public record RequestProfessionPacket(byte action, byte professionIndex) {

    // 动作常量放在包里而不是服务端 handler 里：客户端界面要引用它们，
    // 而客户端不该为了两个字节去 import 一个挂着 Forge 事件监听的类。
    public static final byte ACTION_NONE = 0;
    public static final byte ACTION_SIGN = 1;
    public static final byte ACTION_CLEAR = 2;

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(this.action);
        buffer.writeByte(this.professionIndex);
    }

    public static RequestProfessionPacket decode(FriendlyByteBuf buffer) {
        return new RequestProfessionPacket(buffer.readByte(), buffer.readByte());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            // enqueueWork：方块/聊天栏操作必须在主线程做，网络线程直接碰会偶发 CME
            context.enqueueWork(() -> ProfessionHandler.handleRequest(
                    player, this.action, this.professionIndex));
        }
        context.setPacketHandled(true);
    }

    /** 便捷构造：按枚举序号打包。 */
    public static RequestProfessionPacket of(byte action, Profession profession) {
        return new RequestProfessionPacket(action, (byte) (profession == null ? 0 : profession.ordinal()));
    }
}
