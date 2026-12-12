package com.example.isekai_life.network;

import com.example.isekai_life.profession.Profession;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 服务端 → 客户端：当前副职业 + 熟练度进度 + 已学天赋 + 可用天赋点。
 *
 * <p>等级、经验上下限、可用点数都由服务端算好再发，客户端<b>不</b>自己套曲线或再算一遍点数。
 * 理由与血誓那份缓存一致：曲线/点数是会调的东西，两边各算一遍就会出现
 * 「客户端显示 Lv.3、服务端按 Lv.2 给产量」这类分叉。</p>
 *
 * <p>天赋表随这个包一起发（而不是单开一个包）：数据量是几个短 id，合并之后
 * 「职业状态变化」只有一条推送路径，界面永远不会出现「等级更新了、天赋没更新」的中间态。</p>
 */
public record SyncProfessionPacket(byte professionIndex, int xp, int level, int floorXp, int ceilXp,
                                  int talentPoints, List<String> talents) {

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeByte(this.professionIndex);
        buffer.writeVarInt(this.xp);
        buffer.writeVarInt(this.level);
        buffer.writeVarInt(this.floorXp);
        buffer.writeVarInt(this.ceilXp);
        buffer.writeVarInt(this.talentPoints);
        buffer.writeVarInt(this.talents.size());
        for (String id : this.talents) {
            buffer.writeUtf(id);
        }
    }

    public static SyncProfessionPacket decode(FriendlyByteBuf buffer) {
        byte professionIndex = buffer.readByte();
        int xp = buffer.readVarInt();
        int level = buffer.readVarInt();
        int floorXp = buffer.readVarInt();
        int ceilXp = buffer.readVarInt();
        int points = buffer.readVarInt();
        int count = buffer.readVarInt();
        List<String> talents = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            talents.add(buffer.readUtf());
        }
        return new SyncProfessionPacket(professionIndex, xp, level, floorXp, ceilXp, points, talents);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.example.isekai_life.client.ClientProfessionData.apply(
                Profession.byIndex(this.professionIndex), this.xp, this.level, this.floorXp, this.ceilXp,
                this.talentPoints, this.talents));
        context.setPacketHandled(true);
    }
}
