package com.example.isekai_life.guild.npc;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.List;
import java.util.function.Supplier;

/**
 * 委托板聚焦包（S2C）：告诉客户端「看哪一块 2×2 委托板、从哪个正面中心点看、板上有哪些委托」。
 *
 * <p>镜头控制、双手与扯纸动画在客户端下一波实现；本波 {@code handle} 只把数据交给
 * {@code GuildBoardScreen.openBoard} 做兼容显示。</p>
 *
 * @param boardOriginPos 2×2 木板左下角方块坐标（BlockPos.asLong）
 * @param centerX        木板正面精确中心 X
 * @param centerY        木板正面精确中心 Y
 * @param centerZ        木板正面精确中心 Z
 * @param facing2D       水平朝向（0=SOUTH 1=WEST 2=NORTH 3=EAST）
 * @param entries        当前板面上的委托条目
 * @param initialOpen    是否为刚右键板子时的首次打开（false 表示摘取后的刷新）
 */
public record BoardFocusPacket(long boardOriginPos, double centerX, double centerY, double centerZ,
                               int facing2D, List<Entry> entries, boolean initialOpen) {

    /** 板面上的单条委托。boardKey 是板面槽位键（take 时提交它），commissionId 是模板 id。 */
    public record Entry(String boardKey, String commissionId, String title, String rank,
                        int count, int reward, int chisels, boolean eligible) {
    }

    public void encode(FriendlyByteBuf b) {
        b.writeLong(boardOriginPos);
        b.writeDouble(centerX);
        b.writeDouble(centerY);
        b.writeDouble(centerZ);
        b.writeInt(facing2D);
        b.writeCollection(entries, (buf, e) -> {
            buf.writeUtf(e.boardKey());
            buf.writeUtf(e.commissionId());
            buf.writeUtf(e.title());
            buf.writeUtf(e.rank());
            buf.writeInt(e.count());
            buf.writeInt(e.reward());
            buf.writeInt(e.chisels());
            buf.writeBoolean(e.eligible());
        });
        b.writeBoolean(initialOpen);
    }

    public static BoardFocusPacket decode(FriendlyByteBuf b) {
        long origin = b.readLong();
        double cx = b.readDouble();
        double cy = b.readDouble();
        double cz = b.readDouble();
        int facing = b.readInt();
        List<Entry> entries = b.readList(buf -> new Entry(
                buf.readUtf(), buf.readUtf(), buf.readUtf(), buf.readUtf(),
                buf.readInt(), buf.readInt(), buf.readInt(), buf.readBoolean()));
        return new BoardFocusPacket(origin, cx, cy, cz, facing, entries, b.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> ctx) {
        net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT,
                () -> () -> com.example.isekai_life.client.gui.GuildBoardScreen.openBoard(this));
        ctx.get().setPacketHandled(true);
    }
}
