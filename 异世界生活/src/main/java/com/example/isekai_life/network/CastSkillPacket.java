package com.example.isekai_life.network;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.skill.KeySlotRouter;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：通用的「我按了这个键」施放意图包。
 *
 * <h2>为什么合并成一个包，而不是每个技能一个包</h2>
 * 此前每加一个主动技能就要新开一个 Packet + 在 {@code NetworkHandler} 里加一行注册 +
 * 改一次 PROTOCOL，包号越滚越多，且每个包的 {@code handle} 里都要重复一遍
 * 「拿 player / 判断职业 / 判断冷却」。P1 起所有主动技能的「意图」都走这一个包：
 * <ul>
 *   <li><b>客户端</b>只负责给出「动作是谁」（{@link KeySlotRouter#route} 查表的结果）+ 是否潜行；</li>
 *   <li><b>服务端</b>按 {@link KeySlotRouter.Action} 查 {@link #DISPATCHERS}，把活派给对应 Handler；</li>
 *   <li>真正的判定（职业、已学、冷却、武器门禁、是否潜行够格）<b>全部留在 Handler</b> 里做——
 *       这个包只是搬运，不做任何游戏规则判断，也不持有任何状态。</li>
 * </ul>
 *
 * <h2>为什么用注册表而不是 switch</h2>
 * 直接的 {@code switch (action)} 会要求本包<b>反向引用</b>每个技能 Handler，
 * 而 Handler 又需要引用包去回发同步包——立刻形成循环依赖，且 {@code network} 包里
 * 会堆满对 {@code skill.*} / {@code handler.*} 的 import（任一 Handler 改动都牵连网络层）。
 *
 * <p>改成 {@link #registerHandler} 之后依赖是单向的：
 * <pre>
 *   Handler  ──(静态初始化时注册)──▶  CastSkillPacket.DISPATCHERS
 *   Packet   ──(运行期按 key 取)──▶   接口（BiConsumer）
 * </pre>
 * 本包对 Handler 一无所知，Handler 之间也互不知晓，所以 Wave 2 加 Handler
 * <b>不需要改这个文件一个字</b>——这是本文件能在 P1 阶段单独编译通过的原因。
 *
 * <h2>线程与可见性</h2>
 * 注册只发生在初始化期（Handler 的静态块 / {@code FMLCommonSetupEvent#enqueueWork}），
 * 而 {@link #handle} 走 {@code consumerMainThread}，读也在主线程；初始化完成后是纯读，
 * 所以 {@link EnumMap} 不加锁。若将来有人在运行期动态注册，需要改成
 * {@code ConcurrentHashMap}（这里刻意保持 EnumMap，因为它对枚举 key 是无哈希访问）。
 */
public record CastSkillPacket(KeySlotRouter.Action action, boolean sneaking) {

    /**
     * 动作 → 服务端处理函数。`Boolean` 参数 = 发包时是否潜行（部分技能靠它区分形态）。
     *
     * <p>只放「本模组要接管」的动作：{@link KeySlotRouter.Action#NONE} 永远不注册，
     * 即使客户端发了 NONE 也会在 {@link #handle} 里被直接忽略（这是「把键还回去」的语义）。</p>
     */
    private static final Map<KeySlotRouter.Action, BiConsumer<ServerPlayer, Boolean>> DISPATCHERS =
            new EnumMap<>(KeySlotRouter.Action.class);

    /**
     * 紧凑构造器：把 {@code null} 归一成 {@link KeySlotRouter.Action#NONE}。
     *
     * <p>归一放在构造器里（而不是各个方法里判空），是为了让 {@link #encode} /
     * {@link #handle} 都能安全地直接读 {@code this.action}——包括未来别人
     * {@code new CastSkillPacket(null, ...)} 手搓一个包的情况。</p>
     */
    public CastSkillPacket {
        action = action == null ? KeySlotRouter.Action.NONE : action;
    }

    /**
     * 注册一个动作的处理函数（由各 Handler 在初始化期调用）。
     *
     * <p>重复注册会<b>覆盖</b>旧值而不是报错：这让「开发时热重载 / 测试里换实现」不会炸，
     * 代价是写错了注册位置会静默生效——所以约定每个动作只在一处注册，
     * 需要覆盖时（例如测试替身）显式调用。</p>
     *
     * @param action  要接管的动作；{@code null} 或 {@code NONE} 直接忽略
     * @param handler 处理函数，第一个参数是发包玩家，第二个是发包时的潜行状态
     */
    public static void registerHandler(KeySlotRouter.Action action,
                                       BiConsumer<ServerPlayer, Boolean> handler) {
        if (action == null || action == KeySlotRouter.Action.NONE || handler == null) {
            return;
        }
        DISPATCHERS.put(action, handler);
    }

    /** 某个动作是否已经有处理函数（调试 / 自检用，别在热路径里轮询）。 */
    public static boolean hasHandler(KeySlotRouter.Action action) {
        return action != null && DISPATCHERS.containsKey(action);
    }

    public void encode(FriendlyByteBuf buffer) {
        // 用 name() 而不是 ordinal()：ordinal 会随枚举插入位置漂移，
        // 客户端/服务端版本只要差一个枚举值就会把「影舞」读成「影步处决」这种静默错位。
        buffer.writeUtf(this.action.name());
        buffer.writeBoolean(this.sneaking);
    }

    public static CastSkillPacket decode(FriendlyByteBuf buffer) {
        KeySlotRouter.Action action;
        try {
            // 字符串内容可能来自未来版本 / 被篡改的客户端，valueOf 会抛
            // IllegalArgumentException（未知名字）或 NullPointerException（读出来是 null）。
            action = KeySlotRouter.Action.valueOf(buffer.readUtf());
        } catch (RuntimeException e) {
            // 降级成 NONE 而不是让整个连接掉线：未知动作等价于「这个键不归本模组」。
            action = KeySlotRouter.Action.NONE;
        }
        return new CastSkillPacket(action, buffer.readBoolean());
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        KeySlotRouter.Action act = this.action;
        if (player != null && act != KeySlotRouter.Action.NONE) {
            BiConsumer<ServerPlayer, Boolean> dispatcher = DISPATCHERS.get(act);
            if (dispatcher != null) {
                // 单个 Handler 抛异常不能把包处理搞崩（Forge 会把异常冒到主线程，
                // 表现是「按一次键掉一次线」）。这里兜住并记日志，保留现场。
                try {
                    dispatcher.accept(player, this.sneaking);
                } catch (RuntimeException e) {
                    IsekaiLife.LOGGER.error("[isekai_life] CastSkillPacket 分发失败: action={}", act, e);
                }
            }
        }
        context.setPacketHandled(true);
    }
}
