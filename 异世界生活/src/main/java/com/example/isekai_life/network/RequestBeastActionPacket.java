package com.example.isekai_life.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

/**
 * 客户端 → 服务端：兽栏界面上的所有主动意图。
 *
 * <p>一个包覆盖五种动作（出战 / 收起 / 放生 / 学技能 / 请求同步），由
 * {@link #HANDLER} 转发给 {@code BeastStableHandler}。这样做的理由与 {@code CastSkillPacket}
 * 完全一致：<b>包本身不引用 handler</b>，Wave 1 能单独编译，Wave 2 只要在
 * {@code NetworkHandler.register()} 里加一行注册、handler 静态块自己挂上即可。</p>
 *
 * <p>⚠ 客户端只发「意图」：槽位是否合法、技能能不能学、兽栏还有没有空位，
 * 全部由服务端重新判定。客户端置灰按钮只是体验，永远不能作为安全边界。</p>
 */
public final class RequestBeastActionPacket {

    /** 兽栏动作。ordinal 会进网络包，只能追加、不能重排。 */
    public enum Action {
        /** 让某个槽位的契约兽出战（会先收起当前出战的）。 */
        SUMMON,
        /** 收起当前出战的契约兽。 */
        RECALL,
        /** 放生某个槽位的契约兽（如果正在出战，先移除实体）。 */
        RELEASE,
        /** 学一级技能。 */
        LEARN_SKILL,
        /** 只请求一次全量同步（界面 init 时发）。 */
        REQUEST_SYNC
    }

    /**
     * 可插拔的服务端分发器，由 {@code BeastStableHandler} 在静态块里注册。
     *
     * <p>刻意用 {@link BiConsumer} 而不是自定义三参数接口：动作需要的三个参数
     * （action / slotIndex / skillId）本来就都在包对象上，再拆一个
     * {@code TriConsumer<ServerPlayer, Action, String>} 只会让注册方自己再拼回去。</p>
     *
     * <p>{@code volatile}：handler 类可能在客户端首次发包之后才被加载（静态块注册），
     * 读写线程也不保证同一个（网络线程 → 主线程）。</p>
     */
    public static volatile BiConsumer<ServerPlayer, RequestBeastActionPacket> HANDLER;

    private final Action action;
    private final int slotIndex;
    private final String skillId;

    public RequestBeastActionPacket(Action action, int slotIndex, String skillId) {
        this.action = action == null ? Action.REQUEST_SYNC : action;
        this.slotIndex = slotIndex;
        this.skillId = skillId == null ? "" : skillId;
    }

    public Action action() {
        return action;
    }

    public int slotIndex() {
        return slotIndex;
    }

    public String skillId() {
        return skillId;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeEnum(this.action);
        buffer.writeVarInt(this.slotIndex);
        buffer.writeUtf(this.skillId, 64);
    }

    public static RequestBeastActionPacket decode(FriendlyByteBuf buffer) {
        Action action = buffer.readEnum(Action.class);
        int slot = buffer.readVarInt();
        String skill = buffer.readUtf(64);
        return new RequestBeastActionPacket(action, slot, skill);
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            BiConsumer<ServerPlayer, RequestBeastActionPacket> handler = HANDLER;
            if (player != null && handler != null) {
                handler.accept(player, this);
            }
        });
        context.setPacketHandled(true);
    }
}
