package com.example.isekai_life.network;

import com.example.isekai_life.skill.AssassinHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 侧键4 + 右键申请进入架势。反制只由服务端受击事件触发。 */
public record ExtremeSlashPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static ExtremeSlashPacket decode(FriendlyByteBuf buffer) {
        return new ExtremeSlashPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> AssassinHandler.extremeSlashByKey(player));
        }
        context.setPacketHandled(true);
    }
}
