package com.hm.tachiaddon.gameasset;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.compat.TachiInputHandler;
import com.p1nero.invincible.api.skill.ComboNode;
import com.p1nero.invincible.api.skill.ComboType;
import com.p1nero.invincible.capability.InvinciblePlayerCapabilityProvider;
import com.p1nero.invincible.skill.ComboBasicAttack;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import io.netty.buffer.Unpooled;
import yesman.epicfight.client.events.engine.ControlEngine;
import yesman.epicfight.skill.SkillContainer;

/**
 * 连招树技能的实现类（继承无坚不摧的 {@link ComboBasicAttack}）。
 *
 * <p>它挡在两处 Epic Fight 与无坚不摧的交界上，做两件事：</p>
 *
 * <h3>1. 吞掉 Epic Fight 原生固有技通道的空包</h3>
 * <p>Epic Fight 的 {@code SkillContainer#sendCastRequest} 会用 {@code gatherArguments} 打包参数，
 * 默认返回 null（空包）；而 {@code ComboBasicAttack.executeOnServer} 第一件事就是
 * {@code args.readInt()}，于是每按一次固有技键都会在服务端抛
 * {@code BufferUnderflowException}（日志刷 "Error executing task"）。
 * 这里先校验包长，不足 16 字节直接丢弃。</p>
 *
 * <h3>2. 让「长按左键」变成原版固有技</h3>
 * <p>本整合包的按键是 {@code epicfight.weapon_innate_skill = 鼠标左键}，也就是
 * Epic Fight 的「固有技键与攻击键同键」模式：短按 = 普攻，按住超过
 * {@code epicfight-client.toml → long_press_count}（默认 2 tick）就施放固有技。
 * 这条路走的是 Epic Fight 自己的 {@code sendCastRequest}，与无坚不摧的输入层完全独立。</p>
 *
 * <p>所以这里覆写 {@link #gatherArguments}：在自己这一侧打一个「长按专用」的
 * {@link ComboNode.ComboTypes#KEY_3_4} 占位类型（无坚不摧/Nightfall 的输入层都不会发它，
 * 因为它们只从按键映射表里取 KEY_1..4 / DODGE / WEAPON_INNATE），
 * 服务端就能凭这个类型精确地走到「原版固有技」节点上，既不会和普攻抢事件，也不会被执行两次。</p>
 */
public class TachiComboAttack extends ComboBasicAttack {

    /** 无坚不摧发的包固定是 {@code int comboType + int pressedTime + long inputInterval} = 16 字节 */
    private static final int COMBO_PACKET_BYTES = 16;

    /**
     * 长按固有技的专用通道。
     *
     * <p>用现成的 {@code KEY_3_4}（两个侧键同时按的组合类型）当占位：
     * 它不在无坚不摧的 {@code TYPE_KEY_MAP} 里，Nightfall 的输入层取不到按键 id 会直接跳过，
     * 所以不会被玩家的常规操作触发；而它的 ordinals 是枚举固定顺序，客户端服务端一致。</p>
     */
    public static final ComboType LONG_PRESS_CHANNEL = ComboNode.ComboTypes.KEY_3_4;

    public TachiComboAttack(Builder builder) {
        super(builder);
    }

    /**
     * Epic Fight 原生固有技通道打包参数。
     *
     * <p>{@code @OnlyIn(CLIENT)} 是必须的：参数类型 {@code ControlEngine} 只存在于客户端。</p>
     */
    @Override
    @OnlyIn(Dist.CLIENT)
    public FriendlyByteBuf gatherArguments(SkillContainer container, ControlEngine controlEngine) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        buf.writeInt(LONG_PRESS_CHANNEL.universalOrdinal());
        buf.writeInt(1);          // pressedTime：原生通道没有按住时长概念，给 1 让它通过所有时长校验
        buf.writeLong(0L);        // inputInterval
        return buf;
    }

    @Override
    public void executeOnServer(SkillContainer container, FriendlyByteBuf args) {
        if (args == null || args.readableBytes() < COMBO_PACKET_BYTES) {
            // Epic Fight 原生通道以外的空包（例如别的模组也调用了 sendCastRequest）：忽略，避免 readInt 越界
            return;
        }

        int typeId = args.readInt();
        int pressedTime = args.readInt();
        long inputInterval = args.readLong();

        ComboType type = ComboType.ENUM_MANAGER.get(typeId);
        if (type == null) {
            return;
        }

        this.executeOnServer(container, type, pressedTime, inputInterval);
    }

    /**
     * 自家通道（纳刀 / 长按固有技）**禁止子类型回退**。
     *
     * <p><b>为什么必须覆写</b>：父类 {@code ComboBasicAttack.executeOnServer(container, type, ...)} 在
     * {@code last.getNext(type) == null} 时会遍历 {@code type.getSubTypes()} 再找一遍。
     * 我们的纳刀通道是多键组合类型，其子类型包含 {@code KEY_1}——而拔刀斩节点 {@code batto}
     * 恰好有 {@code KEY_1 → auto1} 的边。于是「拔刀斩后按侧键」会先被回退成一次普攻，
     * 下一次按侧键才真正纳刀。实测日志：{@code press type=KEY_1_2 last=77 direct=null fallbackKEY1=68}。</p>
     *
     * <p>所以这里对自家通道只认精确边：取不到就什么都不做（并留一条 warn，便于发现漏连的节点）。</p>
     */
    @Override
    public void executeOnServer(SkillContainer container, ComboType type, int pressedTime, long inputInterval) {
        if (type == TachiInputHandler.SHEATH_CHANNEL || type == LONG_PRESS_CHANNEL) {
            Player player = (Player) container.getExecutor().getOriginal();
            ComboNode last = InvinciblePlayerCapabilityProvider.get(player).getCurrentLogicNode();
            ComboNode next = last == null ? null : last.getNext(type);

            if (next == null) {
                Tachiaddon.LOGGER.warn("[tachiaddon] combo channel {} has no edge from node {}, ignored",
                        type, last == null ? "null" : last.getId());
                return;
            }

            this.executeNodeOnServer(container, next, pressedTime, inputInterval);
            return;
        }

        super.executeOnServer(container, type, pressedTime, inputInterval);
    }
}
