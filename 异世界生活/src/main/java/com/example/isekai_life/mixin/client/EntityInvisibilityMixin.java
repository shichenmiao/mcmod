package com.example.isekai_life.mixin.client;

import com.example.isekai_life.client.AssassinRender;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 让「隐身刺客」在<b>自己</b>的客户端上仍然被渲染（淡影 + 半透明盔甲），而不是整个人消失。
 *
 * <h2>为什么需要这一层</h2>
 * 1.20.1 的 {@code Entity#isInvisibleTo(Player)} 对本地玩家也返回 {@code true}：
 * 它只排除旁观者，不排除「渲染用的相机实体自己」。于是第三人称下潜行的刺客看到的是空气
 * （实测截图 `docs/shots/50-assassin-invisible-third-person.png`，角色完全消失），
 * 而「绕到目标背后」这件事恰恰要求玩家看得见自己的朝向与位置。
 *
 * <p>{@code LivingEntityRenderer} 对「隐身但对观察者可见」的实体已经有现成分支：
 * 用 {@code itemEntityTranslucentCull} + alpha 0.15 渲染。我们只把这个判断掰回来，
 * 自己就能看到一层淡影；盔甲的 0.35 半透明再由 {@link HumanoidArmorLayerMixin} 叠上去，
 * 结果正好是「暗影里的轮廓 + 偏亮的金属甲」。</p>
 *
 * <h2>影响面</h2>
 * <ul>
 *   <li>只在<b>客户端</b>生效：本类注册在 {@code isekai_life.mixins.json} 的 {@code client} 列表，
 *       服务端不会加载它，所以怪物寻敌、AI 目标判定完全不受影响。</li>
 *   <li>只对 {@code Minecraft#player} 本人生效：别的玩家/生物调用这个方法时原样返回，
 *       不破坏「别人看不见你」这条规则。</li>
 *   <li>{@code require = 0}：注入点对不上时静默不生效（退化成原版「自己看不见」），
 *       不会因为一个纯视觉特性让游戏崩。</li>
 * </ul>
 */
@Mixin(Entity.class)
public abstract class EntityInvisibilityMixin {

    @Inject(method = "isInvisibleTo", at = @At("HEAD"), cancellable = true, require = 0)
    private void isekai$renderSelfWhileStealthed(Player player, CallbackInfoReturnable<Boolean> cir) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.player != (Object) this) {
            // 只处理「被渲染的实体就是本地玩家自己」这一种情况
            return;
        }
        if (!AssassinRender.isStealthActive()) {
            return;
        }
        cir.setReturnValue(false);
    }
}
