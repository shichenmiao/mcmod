package com.example.isekai_life.network;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.skill.RangerTrapType;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：游侠的「选择 / 布置陷阱」意图包。
 *
 * <h2>为什么单独一个包，而不是复用 {@link CastSkillPacket}</h2>
 * {@link CastSkillPacket} 的载荷是「{@link com.example.isekai_life.skill.KeySlotRouter.Action} + 是否潜行」，
 * 而陷阱需要额外带一个<b>陷阱种类序号</b>。塞进 CastSkillPacket 会让那个通用包多一个
 * 「只有游侠用得上」的字段，并且会把 {@code skill.RangerTrapType} 引到每个技能的分发路径上。
 * 单独一个包，两个职责各自干净。
 *
 * <h2>为什么用解耦钩子而不是直接 import Handler</h2>
 * 与 {@link CastSkillPacket#registerHandler} 完全同构的理由：Wave 1 只铺基础层，
 * 真正的布置逻辑在 Wave 2 的 {@code RangerHandler} 里。若本包直接引用 Handler，Wave 1 就<b>编译不过</b>
 * （Handler 还不存在），而 Handler 又要引用本包回发同步包，会形成循环依赖。
 * 所以这里只留一个 {@code volatile} 函数指针 + {@link #registerHandler}：
 * <pre>
 *   RangerHandler ──(静态初始化时注册)──▶  RangerTrapPacket.HANDLER
 *   RangerTrapPacket ──(运行期取指针)──▶   接口（BiConsumer），对 Handler 一无所知
 * </pre>
 *
 * <h2>两个字段的语义</h2>
 * <ul>
 *   <li>{@code trapOrdinal}：轮盘里选中的第几种陷阱，服务端<b>必须</b>用
 *       {@link RangerTrapType#byOrdinal(int)} 归一后再用（越界回退捕兽夹），
 *       不要直接 {@code values()[n]}——那是不可信输入；</li>
 *   <li>{@code deployNow}：{@code true} = 立刻布置；{@code false} = 只切换选中项
 *       （轮盘滚动时逐格发包，避免每滚一格就在地上放一个陷阱）。</li>
 * </ul>
 *
 * <h2>为什么用 ordinal 而不是 name()</h2>
 * {@link CastSkillPacket} 用 {@code name()} 是因为它的枚举会随开发在中间插值；
 * 这里的序号是「轮盘第几格」的天然索引，而且 {@code byOrdinal} 自带越界回退，
 * 脏包最坏结果是「布置错陷阱」而不是掉线。代价是枚举<b>只能追加、不能重排</b>（见
 * {@link RangerTrapType} 的类注释）。
 */
public record RangerTrapPacket(int trapOrdinal, boolean deployNow) {

    /**
     * 服务端处理函数。{@code volatile}：注册发生在初始化期（可能是另一个线程的静态块），
     * 读发生在主线程的包处理里，需要保证「注册完成」对后续读可见。
     *
     * <p>⚠ 只放一个指针（而不是 Map）：本包只有一种语义，多留 Map 只会让人以为有多个分发键。</p>
     */
    private static volatile BiConsumer<ServerPlayer, RangerTrapPacket> handler;

    /**
     * 注册处理函数（由 Wave 2 的 {@code RangerHandler} 在初始化期调用）。
     *
     * <p>重复注册<b>覆盖</b>旧值而不是报错：与 {@link CastSkillPacket#registerHandler} 同一口径，
     * 方便测试替身与热重载。</p>
     */
    public static void registerHandler(BiConsumer<ServerPlayer, RangerTrapPacket> newHandler) {
        if (newHandler == null) {
            return;
        }
        handler = newHandler;
    }

    /** 是否已经有处理函数（调试 / 自检用，别在热路径里轮询）。 */
    public static boolean hasHandler() {
        return handler != null;
    }

    /** 归一后的陷阱种类（越界自动回退 {@link RangerTrapType#BEAR_TRAP}，永远不会是 {@code null}）。 */
    public RangerTrapType trapType() {
        return RangerTrapType.byOrdinal(this.trapOrdinal);
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarInt(this.trapOrdinal);
        buffer.writeBoolean(this.deployNow);
    }

    public static RangerTrapPacket decode(FriendlyByteBuf buffer) {
        // 读取顺序必须与 #encode 完全一致：改字段顺序而忘改这里，表现是静默读错值（不崩），
        // 这就是 NetworkHandler.PROTOCOL 需要随包结构升版的原因。
        return new RangerTrapPacket(buffer.readVarInt(), buffer.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        // 先读进局部变量：注册可能在另一个线程发生，重复读 volatile 字段没有额外收益，
        // 而且「判空」与「调用」用同一个快照，避免判空之后被换成 null 的竞态窗口。
        BiConsumer<ServerPlayer, RangerTrapPacket> dispatcher = handler;
        if (player != null && dispatcher != null) {
            // 单个 Handler 抛异常不能把包处理搞崩（Forge 会把异常冒到主线程，
            // 表现是「按一次键掉一次线」）。这里兜住并记日志，保留现场。
            try {
                dispatcher.accept(player, this);
            } catch (RuntimeException e) {
                IsekaiLife.LOGGER.error("[isekai_life] RangerTrapPacket 分发失败: trap={}, deploy={}",
                        this.trapOrdinal, this.deployNow, e);
            }
        }
        context.setPacketHandled(true);
    }
}
