package com.example.isekai_life.network;

import com.example.isekai_life.skill.AssassinHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：瞬影杀（「侧键4 + 左键」组合键）。
 *
 * <p>空包，不带参数：目标由服务端按「玩家准星朝向 + 16 格」自己选。
 * 客户端只说「我按了」，判定与结算全部在服务端——否则改客户端就能隔墙锁定任意实体。</p>
 *
 * <p>⚠ 这个包只在客户端判定「本次组合键属于瞬影杀」时才发（见
 * {@code AssassinRules.blinkComboAction}：刺客 + 学过瞬影杀 + 隐身）。非隐身时那次左键
 * 会被放行给 Epic Fight 的冲刺攻击，不会走到这里——所以这里的 {@code fromKeybind=true}
 * 表示「键位路径」，服务端拒绝时不再弹「需要在影子状态」的提示。</p>
 */
public record BlinkStrikePacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static BlinkStrikePacket decode(FriendlyByteBuf buffer) {
        return new BlinkStrikePacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> AssassinHandler.blinkStrike(player, true));
        }
        context.setPacketHandled(true);
    }
}
