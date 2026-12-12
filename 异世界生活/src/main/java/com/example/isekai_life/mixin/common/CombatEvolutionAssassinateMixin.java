package com.example.isekai_life.mixin.common;

import com.example.isekai_life.skill.SkillEffects;
import com.example.isekai_life.skill.SkillTreeData;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * 关掉 <b>CombatEvolution</b> 自己那套「右键处决 / 背刺」（灾兆群袭生效时）。
 *
 * <h2>为什么拦它</h2>
 * 反编译 CombatEvolution 2.3.6 得到的链路：
 *
 * <pre>
 * CEKeyMappings.EXECUTION = InputConstants.Type.MOUSE, 键值 1   ← 就是右键
 *   → CEKeyHandler.onKeyInput：consumeClick + 准星有活体 → 发 C2STryExecutionPacket
 *   → 服务端：ExecutionHandler.tryAssassinate(player)   // 背刺：背后 60°、≤2 格
 *             失败再 ExecutionHandler.tryExecute(player) // 正面处决：准星 4 格
 * </pre>
 *
 * 它<b>完全不看 Forge 的 PlayerInteractEvent</b>（走自己的网络包），所以本模组取消右键交互对它无效。
 * 玩家站在怪背后右键时，本模组投飞刀、它同时播自己的处决——两条逻辑各自独立。
 *
 * <h2>拦哪两个方法</h2>
 * 两个都要拦：`tryAssassinate` 失败后发包逻辑会继续调 `tryExecute`，
 * 而 `canExecute` 只要求「双方存活 + 目标是人形骨架 + 攻击者手持武器」——非常宽松，
 * 只拦背刺的话正面/侧面右键仍会被它处决。
 *
 * <h2>不碰什么</h2>
 * 只拦「玩家右键触发」的这两个静态入口；它内部因招架 / 耐力条清空 / 破防触发的处决
 * 走别的代码路径，不经过这两个方法，用户明确要求不改。
 *
 * <h2>降级</h2>
 * 没装 CombatEvolution 时目标类不存在，`mixins.json` 的 `required:false` +
 * `defaultRequire:0` 会让注入静默跳过，不影响启动。
 */
@Mixin(targets = "net.shelmarow.combat_evolution.execution.ExecutionHandler", remap = false)
public abstract class CombatEvolutionAssassinateMixin {

    /** 背刺入口：学了灾兆群袭 → 直接返回 false（不进入它后面那一串判定）。 */
    @Inject(method = "tryAssassinate", at = @At("HEAD"), cancellable = true, remap = false)
    private static void isekaiLife$skipAssassinate(ServerPlayer player,
                                                   CallbackInfoReturnable<Boolean> callback) {
        if (shouldBlock(player)) {
            callback.setReturnValue(false);
        }
    }

    /** 正面处决入口：同一个条件。`tryAssassinate` 返回 false 后发包逻辑会走到这里。 */
    @Inject(method = "tryExecute", at = @At("HEAD"), cancellable = true, remap = false)
    private static void isekaiLife$skipExecute(ServerPlayer player,
                                               CallbackInfoReturnable<Boolean> callback) {
        if (shouldBlock(player)) {
            callback.setReturnValue(false);
        }
    }

    /**
     * 判定：服务端玩家 + 学过灾兆群袭 → 不交给 CombatEvolution。
     *
     * <p>放纯函数在 {@code SkillEffects.hasCalamitySwarm} 里，与「本模组处决改投飞刀」同一份口径，
     * 避免出现「本模组走飞刀、它也在处决」的叠加。</p>
     */
    private static boolean shouldBlock(ServerPlayer player) {
        return player != null
                && !player.level().isClientSide
                && SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player));
    }
}
