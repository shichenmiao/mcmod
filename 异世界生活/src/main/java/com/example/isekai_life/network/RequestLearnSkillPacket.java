package com.example.isekai_life.network;

import com.example.isekai_life.skill.SkillTreeHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：请求学习一个技能节点。
 *
 * <p>只传节点 id，<b>不传点数、不传是不是能学</b>：能不能学全由服务端的
 * {@code SkillTreeRules.canLearn} 重新判定。客户端按钮置灰只是体验，改包绕不过规则。</p>
 */
public record RequestLearnSkillPacket(String nodeId) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeUtf(this.nodeId);
    }

    public static RequestLearnSkillPacket decode(FriendlyByteBuf buffer) {
        return new RequestLearnSkillPacket(buffer.readUtf());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> SkillTreeHandler.requestLearn(player, this.nodeId));
        }
        context.setPacketHandled(true);
    }
}
