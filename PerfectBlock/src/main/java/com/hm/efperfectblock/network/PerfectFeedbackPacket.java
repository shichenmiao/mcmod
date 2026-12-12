package com.hm.efperfectblock.network;

import java.util.function.Supplier;

import com.hm.efperfectblock.client.PerfectActionHud;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

/**
 * 服务端 → 客户端：让该玩家的屏幕中央显示一行提示。
 *
 * <p>文案默认是一个<b>语言 key</b>（{@code translatable = true}），由客户端按自己当前的语言翻译，
 * 这样中文/英文环境都正常，也绕开了「服务端按平台编码读 toml 导致中文乱码」的坑。
 * 玩家在配置里填了自定义文本时 {@code translatable = false}，直接显示该文本。</p>
 *
 * <p>颜色与持续时间都由服务端配置决定，客户端只负责画与淡出。连续触发时客户端只保留最后一条。</p>
 */
public final class PerfectFeedbackPacket {
    private final String text;
    private final boolean translatable;
    private final int color;
    private final int durationMs;

    public PerfectFeedbackPacket(String text, boolean translatable, int color, int durationMs) {
        this.text = text;
        this.translatable = translatable;
        this.color = color;
        this.durationMs = durationMs;
    }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeUtf(this.text, 512);
        buffer.writeBoolean(this.translatable);
        buffer.writeInt(this.color);
        buffer.writeInt(this.durationMs);
    }

    public static PerfectFeedbackPacket decode(FriendlyByteBuf buffer) {
        return new PerfectFeedbackPacket(buffer.readUtf(512), buffer.readBoolean(), buffer.readInt(), buffer.readInt());
    }

    public void handle(Supplier<NetworkEvent.Context> context) {
        NetworkEvent.Context ctx = context.get();
        // consumerMainThread 已经保证在主线程；DistExecutor 保证服务端不会类加载客户端渲染类
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> PerfectActionHud.show(this.text, this.translatable,
                this.color, this.durationMs));
        ctx.setPacketHandled(true);
    }
}
