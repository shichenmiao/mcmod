package com.example.isekai_life.mixin.common;

import com.example.isekai_life.skill.SkillEffects;
import com.example.isekai_life.skill.SkillTreeData;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 免费背刺全局关闭。正面破防处决仅为灾兆群袭让路。 */
@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets = "net.shelmarow.combat_evolution.execution.ExecutionHandler", remap = false)
public abstract class CombatEvolutionAssassinateMixin {

    @Inject(method = "tryAssassinate", at = @At("HEAD"), cancellable = true, remap = false)
    private static void isekaiLife$skipAssassinate(ServerPlayer player,
                                                   CallbackInfoReturnable<Boolean> callback) {
        callback.setReturnValue(false);
    }

    @Inject(method = "tryExecute", at = @At("HEAD"), cancellable = true, remap = false)
    private static void isekaiLife$skipExecute(ServerPlayer player,
                                               CallbackInfoReturnable<Boolean> callback) {
        if (shouldBlock(player)) {
            callback.setReturnValue(false);
        }
    }

    private static boolean shouldBlock(ServerPlayer player) {
        return player != null
                && !player.level().isClientSide
                && SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player));
    }
}
