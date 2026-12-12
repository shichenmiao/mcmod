package com.example.isekai_life.network;

import com.example.isekai_life.berserker.BerserkerHandler;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：请求刻印 / 取消一条血誓。
 *
 * <p><b>服务端权威</b>：客户端只说「我想做什么」，点数够不够、这条血誓存不存在、
 * 是不是已经刻过，全部由服务端重新校验一遍再决定。客户端传来的任何数值都不采信。</p>
 */
public record RequestOathPacket(int action, byte oathIndex) {

    /** 刻印。 */
    public static final int ACTION_SIGN = 0;
    /** 取消已刻印的血誓（退还技能点）。 */
    public static final int ACTION_CLEAR = 1;

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.action);
        buffer.writeByte(this.oathIndex);
    }

    public static RequestOathPacket decode(FriendlyByteBuf buffer) {
        return new RequestOathPacket(buffer.readVarInt(), buffer.readByte());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> {
                if (this.action == ACTION_SIGN) {
                    BloodOath oath = BloodOath.byIndex(this.oathIndex);
                    BerserkerHandler.signOath(player, oath);
                } else if (this.action == ACTION_CLEAR) {
                    BerserkerHandler.clearOath(player);
                } else {
                    player.displayClientMessage(
                            Component.translatable("isekai.message.unknown_action"), true);
                }
            });
        }
        context.setPacketHandled(true);
    }
}
