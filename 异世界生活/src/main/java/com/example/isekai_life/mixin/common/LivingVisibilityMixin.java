package com.example.isekai_life.mixin.common;

import com.example.isekai_life.skill.AssassinHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 影子形态下把玩家的「可见度」直接归零 —— 从锁定判定的源头屏蔽，而不是调隐身参数。
 *
 * <h2>为什么必须打这个点</h2>
 * 原版 1.20.1 的隐身<b>不是绝对不可见</b>。{@code LivingEntity#getVisibilityPercent} 对隐身实体的返回值是：
 * <pre>
 * d0 *= 0.7D * max(getArmorCoverPercentage(), 0.1F)
 * </pre>
 * 也就是说：<b>身上盔甲越厚，怪物眼中的「可见度」越高</b>，最终影响
 * {@code Sensing} / {@code NearestAttackableTargetGoal} 的探测判定。
 * 这正是「穿着下界合金甲、影子状态还会被怪发现」的直接原因（用户猜对了这一条）。
 *
 * <p>但压盔甲覆盖率、或者去掉隐身效果，都只是「把它调小」——仍然是概率问题。
 * 要求是「任何生物都不锁定、不侦测」，所以直接把可见度归零：
 * 所有依赖可见度的目标选择逻辑（包括模组自己写的）全部失去输入，这是源头。</p>
 *
 * <h2>只在服务端生效</h2>
 * 判定用 {@code instanceof ServerPlayer}：客户端的 {@code LocalPlayer} 直接返回，零开销。
 * 可见度是 AI 用的量，客户端本来也不需要它。
 *
 * <h2>范围</h2>
 * 这个 mixin 注册在 {@code isekai_life.mixins.json} 的 <b>mixins</b>（通用）数组里，
 * 服务端与客户端都会加载——目标选择发生在服务端，必须两边都有这个类。
 */
@Mixin(LivingEntity.class)
public abstract class LivingVisibilityMixin {

    @Inject(method = "getVisibilityPercent", at = @At("HEAD"), cancellable = true, require = 0)
    private void isekai$zeroVisibilityWhileShadowed(Entity lookingEntity,
                                                    CallbackInfoReturnable<Double> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!(self instanceof ServerPlayer player)) {
            return;
        }
        if (!AssassinHandler.isStealthActive(player)) {
            return;
        }
        cir.setReturnValue(0.0D);
    }
}
