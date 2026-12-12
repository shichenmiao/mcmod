package com.example.isekai_life.network;

import com.example.isekai_life.client.ClientSkillTreeData;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：技能树的已学节点与技能点。
 *
 * <p>和血誓状态分开一个包，而不是往 {@link SyncBerserkerPacket} 里塞字段：
 * 那个包每 20 tick 就会因为池子变化发一次，技能数据一辈子只变几次。混在一起会让
 * 每次池子跳动都重新序列化一遍技能列表。</p>
 *
 * <p>节点用字符串 id 传，不用 ordinal：id 是稳定契约（存档也用它），ordinal 会随枚举
 * 调整而偏移。</p>
 */
public record SyncSkillTreePacket(List<String> learned, int points) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.learned.size());
        for (String id : this.learned) {
            buffer.writeUtf(id);
        }
        buffer.writeVarInt(this.points);
    }

    public static SyncSkillTreePacket decode(FriendlyByteBuf buffer) {
        int size = buffer.readVarInt();
        List<String> ids = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            ids.add(buffer.readUtf());
        }
        return new SyncSkillTreePacket(ids, buffer.readVarInt());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        // 专用服务端上没有客户端类，必须用 unsafeRunWhenOn 延迟类解析
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientSkillTreeData.apply(this.learned, this.points));
        context.setPacketHandled(true);
    }
}
