package com.example.isekai_life.client;

import net.minecraft.client.Minecraft;

/**
 * 客户端类加载的收口点。
 *
 * <p>网络包的 handler 里通过 {@code DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> ClientScreens::openOathScreen)}
 * 调用这里。写成独立方法引用而不是内联 lambda，是为了让「客户端类」只在这个方法被真正调用时
 * 才被 JVM 解析——专用服务端上永远不会走到这里。</p>
 */
public final class ClientScreens {

    private ClientScreens() {
    }

    public static void openOathScreen() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        AdventurerCredentialScreen.open(AdventurerCredentialScreen.TAB_PROFILE);
    }

    /** 「冒险者凭证」的副职业页（Shift + 右键冒险者凭证，或职业页右上角的切换按钮）。 */
    public static void openProfessionScreen() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return;
        }
        AdventurerCredentialScreen.open(AdventurerCredentialScreen.TAB_PROFESSION);
    }
}
