package com.example.isekai_life.network;

import com.example.isekai_life.skill.SkillTreeHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：请求遗忘一个已学技能节点。
 *
 * <p>只传节点 id：退多少点、要不要级联忘掉下游，全部由服务端用 {@code SkillTreeRules.forgetPlan}
 * 重新算。客户端不参与任何状态变更——按钮点两次只是体验层的二次确认，改包最多收到一条拒绝消息。</p>
 */
public record RequestForgetSkillPacket(String nodeId) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeUtf(this.nodeId);
    }

    public static RequestForgetSkillPacket decode(FriendlyByteBuf buffer) {
        return new RequestForgetSkillPacket(buffer.readUtf());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> SkillTreeHandler.requestForget(player, this.nodeId));
        }
        context.setPacketHandled(true);
    }
}
