package com.hm.tachiaddon.compat;

import com.mojang.blaze3d.platform.InputConstants;
import com.hm.tachiaddon.Tachiaddon;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 本模组自己的按键：纳刀 / 收刀。
 *
 * <p>不走无坚不摧的 KEY_4 —— 本整合包的 Nightfall 用 Mixin 覆写了它的输入层，
 * 实测侧键按下只到得了 Forge 的 {@code InputEvent.MouseButton}，发不出连招包。
 * 所以这里注册一个真正属于自己的 {@link KeyMapping}（可在「按键设置」里改），
 * 客户端轮询到点击后自己给服务端发 Epic Fight 的 {@code CPSkillRequest}。</p>
 *
 * <p>默认绑到鼠标第一个侧键（GLFW 3，MC 里显示为「鼠标按键 4」）。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TachiKeyMappings {

    /** 纳刀 / 收刀 */
    public static final KeyMapping SHEATH = new KeyMapping(
            "key.tachiaddon.sheath",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_4,
            "key.tachiaddon.category");

    private TachiKeyMappings() {
    }

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(SHEATH);
    }
}
