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
 * 服务端 → 客户端：技能树的已学节点、技能点，以及已持有的 Boss 印记（P3-2）。
 *
 * <p>和血誓状态分开一个包，而不是往 {@link SyncBerserkerPacket} 里塞字段：
 * 那个包每 20 tick 就会因为池子变化发一次，技能数据一辈子只变几次。混在一起会让
 * 每次池子跳动都重新序列化一遍技能列表。</p>
 *
 * <p>节点用字符串 id 传，不用 ordinal：id 是稳定契约（存档也用它），ordinal 会随枚举
 * 调整而偏移。印记同理——它在玩家 NBT 里本来就是 {@code ListTag<StringTag>}。</p>
 *
 * <h2>为什么印记跟技能树一个包</h2>
 * 印记的唯一用途是「画技能树上哪些终极技能被封印了」。两者必须<b>同一次更新</b>到达客户端：
 * 拆成两个包就会出现「先收到新印记、后收到旧节点」的中间帧，界面上一瞬间会闪出错误的封印态。
 * 同时 {@code BossProgressionHandler} 在写印记后调用的就是这个 {@code SkillTreeHandler#sync}，
 * 天然同一次触发。
 *
 * <p>⚠ 协议版本必须跟着改：第 20 版追加了 {@code unlockedBossMarks}，老客户端连新服务端会在
 * 这里读到「节点数」之后错位（见 {@code NetworkHandler#PROTOCOL}）。</p>
 */
public record SyncSkillTreePacket(List<String> learned, int points, List<String> unlockedBossMarks) {

    /**
     * 旧口径的 2 参构造器：等价于「没有任何印记」。
     *
     * <p>保留它是为了让既有调用点（命令、测试、其它 handler）不必全改；真正的门禁判定在
     * 服务端 {@code SkillTreeRules.canLearn(5 参)}，客户端拿空集合只会把终极节点显示成
     * 「封印中」——而这种调用点在门禁未生效时根本走不到（{@code isUnlocked} 恒 true）。</p>
     */
    public SyncSkillTreePacket(List<String> learned, int points) {
        this(learned, points, List.of());
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.learned.size());
        for (String id : this.learned) {
            buffer.writeUtf(id);
        }
        buffer.writeVarInt(this.points);
        // 印记列表：null 一律当空表处理。record 的字段理论上不会为 null（这里是网络反序列化的
        // 对称结构），但调用方可能手塞 null，一个空判比在客户端 NPE 便宜。
        List<String> marks = this.unlockedBossMarks == null ? List.of() : this.unlockedBossMarks;
        buffer.writeVarInt(marks.size());
        for (String mark : marks) {
            buffer.writeUtf(mark);
        }
    }

    public static SyncSkillTreePacket decode(FriendlyByteBuf buffer) {
        int size = buffer.readVarInt();
        List<String> ids = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            ids.add(buffer.readUtf());
        }
        int points = buffer.readVarInt();
        int markCount = buffer.readVarInt();
        List<String> marks = new ArrayList<>(markCount);
        for (int i = 0; i < markCount; i++) {
            marks.add(buffer.readUtf());
        }
        return new SyncSkillTreePacket(ids, points, marks);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        // 专用服务端上没有客户端类，必须用 unsafeRunWhenOn 延迟类解析
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () ->
                ClientSkillTreeData.apply(this.learned, this.points, this.unlockedBossMarks));
        context.setPacketHandled(true);
    }
}
