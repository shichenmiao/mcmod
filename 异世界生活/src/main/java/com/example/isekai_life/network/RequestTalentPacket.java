package com.example.isekai_life.network;

import com.example.isekai_life.profession.ProfessionHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：学习 / 遗忘一个炼药师天赋。
 *
 * <p>只传「动作 + 节点 id」，能不能学由 {@link ProfessionHandler} 用
 * {@code AlchemistTalentRules} 重算。客户端那份判定只为按钮状态，不参与结算。</p>
 */
public record RequestTalentPacket(byte action, String talentId) {

    public static final byte ACTION_LEARN = 0;
    public static final byte ACTION_FORGET = 1;

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(this.action);
        buffer.writeUtf(this.talentId);
    }

    public static RequestTalentPacket decode(FriendlyByteBuf buffer) {
        return new RequestTalentPacket(buffer.readByte(), buffer.readUtf());
    }

    public static RequestTalentPacket learn(String id) {
        return new RequestTalentPacket(ACTION_LEARN, id);
    }

    public static RequestTalentPacket forget(String id) {
        return new RequestTalentPacket(ACTION_FORGET, id);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            // 学习会写 ForgeData 并发消息，必须在主线程
            context.enqueueWork(() -> ProfessionHandler.handleTalentRequest(
                    player, this.action, this.talentId));
        }
        context.setPacketHandled(true);
    }
}
