package com.example.isekai_life.mixin.common;

import com.example.isekai_life.skill.SkillEffects;
import com.example.isekai_life.skill.SkillTreeData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 关掉「史诗战斗：重生」自己的<b>右键实体处决</b>（灾兆群袭生效时）。
 *
 * <h2>为什么必须拦它</h2>
 * 反编译重生 0.20.12.2 的 {@code net.corruptdog.cdm.skill.identity.Execute}：
 *
 * <pre>
 * public static void onRightClickEntity(PlayerInteractEvent.EntityInteract event) {
 *     PlayerPatch patch = EpicFightCapabilities.getEntityPatch(event.getEntity(), PlayerPatch.class);
 *     if (patch == null || !CDConfig.CAN_EXECUTE.get()) return;
 *     executeTarget(event.getEntity(), event.getTarget());   // ← 完全不看 event.isCanceled()
 * }
 * </pre>
 *
 * 它自己就是 {@code EntityInteract} 的监听器，而且<b>不检查事件是否已被取消</b>。
 * 所以本模组在外面 {@code setCanceled(true)} 对它无效：只要目标当时满足它内部的
 * {@code isAnimationValid}（目标处于 {@code BIPED_KNEEL} 或某个 LongHit 动画）与
 * {@code canBasicAttack}，右键就会演一次它的处决动画。
 *
 * <p>0.5.18 起：玩家学过「灾兆群袭」时，把这条<b>右键触发的第三方处决</b>取消掉——
 * 本流派的右键是「投飞刀」，不该再叠一个处决动画。</p>
 *
 * <h2>只拦右键，不拦招架/耐力条</h2>
 * 重生的招架 / 耐力条清空处决走的是它内部其它路径，不经过这个方法；
 * 用户明确要求「第三方自己触发的处决不改」，所以这里只切右键这一个入口。
 *
 * <h2>降级</h2>
 * 没装重生 → 目标类不存在，mixin 配置是 {@code required:false} + {@code defaultRequire:0}，
 * 注入会被跳过，不影响启动；重生改版本导致方法名变化时同理（只是这条拦截失效）。
 *
 * <p>⚠ {@code remap = false} 必须写：目标类与方法是<b>第三方模组自己的名字</b>，
 * 不参与 MCP/SRG 重映射，一旦重映射就找不到目标。</p>
 */
@Mixin(targets = "net.corruptdog.cdm.skill.identity.Execute", remap = false)
public abstract class ResurrectionExecuteMixin {

    /**
     * HEAD 注入：灾兆群袭生效时直接 cancel，连它内部的 {@code executeTarget} 都不进。
     *
     * <p>为什么在 HEAD 而不是更深处：它的方法体只有「取 patch → 调 executeTarget」两步，
     * 在 HEAD 拦最省事，也不用管它的私有方法名。</p>
     */
    @Inject(method = "onRightClickEntity", at = @At("HEAD"), cancellable = true, remap = false)
    private static void isekaiLife$skipRightClickExecution(
            PlayerInteractEvent.EntityInteract event, CallbackInfo callback) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide) {
            return;
        }
        if (SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player))) {
            callback.cancel();
        }
    }
}
