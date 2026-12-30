package com.example.isekai_sins.network;

import com.example.isekai_sins.curios.sins.BewitchingVenomHandler;
import com.example.isekai_sins.curios.sins.CrownOfPermafrostHandler;
import com.example.isekai_sins.curios.sins.TrueDelusionHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * DLC 饰品主动能力键（C2S）：
 * action 0 = 头饰能力键（永冻王冠 / 真实妄想激活）；
 * action 1 = 蜃楼幻身键（魅惑剧毒激活）。
 */
public record SinCurioActionPacket(int action) {

    public void encode(FriendlyByteBuf b) {
        b.writeByte(action);
    }

    public static SinCurioActionPacket decode(FriendlyByteBuf b) {
        return new SinCurioActionPacket(b.readByte());
    }

    public void handle(Supplier<NetworkEvent.Context> c) {
        var p = c.get().getSender();
        if (p != null && p.isAlive() && !p.isSpectator() && p.containerMenu == p.inventoryMenu) {
            switch (action) {
                case 0 -> {
                    CrownOfPermafrostHandler.activate(p);
                    TrueDelusionHandler.activate(p);
                }
                case 1 -> BewitchingVenomHandler.activate(p);
                default -> {
                }
            }
        }
        c.get().setPacketHandled(true);
    }
}
