package com.example.isekai_life.network;

import com.example.isekai_life.skill.AssassinHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 客户端 → 服务端：极限切割的两种按键，共用这一个空包。
 *
 * <ol>
 *   <li><b>发动</b>：「鼠标侧键4 + 右键」。目标由服务端用准星锥形自己选（16 格、±60°、有视线、
 *       非友善），<b>不要求背后、也不要求贴身</b>。</li>
 *   <li><b>招架</b>（0.5.28）：处决动画播放期间，窗口内再按一次右键。同样只是一个空包，
 *       服务端用 {@code EXTREME_SLASHES} 里有没有正在进行的处决来分流，并按
 *       {@code now - startTick} 重新判 0.4 / 0.7 秒分档——客户端说的「第几 tick」不作数。</li>
 * </ol>
 *
 * <p>为什么共用一个包：两次按键在客户端的语义都是「我按了右键要打极限切割」，差别只在服务端状态；
 * 另开一个包只会多一次协议版本 + 一个只发一个 bool 的类。</p>
 *
 * <p>⚠ 与 {@link BlinkStrikePacket}（侧键4 + 左键）是同一条纪律：客户端先用
 * {@code AssassinRules.extremeSlashComboAction} 筛过「刺客 + 学过 + 显形」，不满足就<b>不发包</b>、
 * 把右键放行给原版交互；服务端再做一次权威校验（学没学 / 显不显形 / 冷却 / 有没有目标）。</p>
 */
public record ExtremeSlashPacket() {

    public void encode(FriendlyByteBuf buffer) {
        // 无字段
    }

    public static ExtremeSlashPacket decode(FriendlyByteBuf buffer) {
        return new ExtremeSlashPacket();
    }

    public void handle(Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        ServerPlayer player = context.getSender();
        if (player != null) {
            context.enqueueWork(() -> AssassinHandler.extremeSlashByKey(player));
        }
        context.setPacketHandled(true);
    }
}
