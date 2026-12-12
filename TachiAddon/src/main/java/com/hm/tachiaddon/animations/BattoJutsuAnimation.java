package com.hm.tachiaddon.animations;

import com.hm.tachiaddon.compat.BattoParry;
import com.hm.tachiaddon.compat.SheathLock;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import yesman.epicfight.api.animation.AnimationManager;
import yesman.epicfight.api.animation.property.AnimationProperty;
import yesman.epicfight.api.animation.property.MoveCoordFunctions;
import yesman.epicfight.api.animation.types.AttackAnimation;
import yesman.epicfight.api.animation.types.DashAttackAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.gameasset.ColliderPreset;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

/**
 * 拔刀斩（冲刺版）：动画资源 = cdmoveset 的 {@code katana_sheath_dash}（0.58 秒 / 前冲 4 格）。
 *
 * <h3>位移为什么交给动画，而不是 teleportTo</h3>
 * <p>上一版在 {@code begin()} 里一帧 {@code player.teleportTo(前方 5 格)}，观感是"人没了又出现"。
 * 现在改成 Epic Fight 原生的 root motion：{@code ActionAnimation.move()} 每 tick 取动画 Root
 * 关键帧在 [上一 tick, 本 tick] 之间的位移差，再 {@code livingentity.move(...)} 推进。
 * 动画本身在 0 → 0.19 秒里把 Root 沿前向推到 4.0 格（实测 Root 世界 Y：0.001 → 4.001），
 * 换算到 20 TPS 约 4 个 tick，肉眼能看见"冲过去"的中间过程。</p>
 *
 * <p><b>必须覆盖 COORD 属性</b>：{@code AttackAnimation} 构造函数把
 * {@code COORD_SET_BEGIN/COORD_SET_TICK} 默认设成 {@code TRACE_TARGET_DISTANCE}（追目标），
 * 空挥时位移为 0 —— 这正是当初绕开它、改手写 teleport 的原因。
 * 这里改成 {@code RAW_COORD}（直接用动画 Root 轨迹）+ {@code COORD_SET_TICK = null}，
 * 做法照抄 Epic Fight 自己的 {@code Animations.SWORD_DUAL_DASH}。</p>
 *
 * <p><b>不能再有 teleportTo</b>：玩家位移只在客户端执行
 * （{@code PlayerPatch.shouldMoveOnCurrentSide()} 返回 {@code isLogicalClient()}），
 * 服务端位置靠 {@code CPSyncPlayerAnimationPosition} 回传；服务端再 {@code setPos} 会打架（回弹）。</p>
 *
 * <p><b>为什么要通知 SheathLock</b>：纳刀期间每 tick 会把水平坐标钉回锚点，
 * 而拔刀斩的位移发生在动画开头 4 个 tick —— 锚点晚一 tick 释放就会把位移吃掉。
 * 所以 begin 时给 {@link SheathLock} 打一个短豁免（12 tick ≈ 0.6 秒，覆盖整段动画）。</p>
 */
public class BattoJutsuAnimation extends DashAttackAnimation {

    public BattoJutsuAnimation(float transitionTime,
                               AnimationManager.AnimationAccessor<? extends DashAttackAnimation> accessor,
                               AssetAccessor<? extends Armature> armature,
                               AttackAnimation.Phase... phases) {
        super(transitionTime, accessor, armature, phases);

        // 按动画 Root 轨迹冲，而不是追目标（空挥也要有位移）
        this.addProperty(AnimationProperty.ActionAnimationProperty.COORD_SET_BEGIN, MoveCoordFunctions.RAW_COORD);
        this.addProperty(AnimationProperty.ActionAnimationProperty.COORD_SET_TICK,
                (MoveCoordFunctions.MoveCoordSetter) null);
    }

    @Override
    public void begin(LivingEntityPatch<?> entitypatch) {
        super.begin(entitypatch);
        // 客户端与服务端都会走到这里；两边都清锚点，避免拔刀斩位移被纳刀锁吃掉
        if (entitypatch.getOriginal() instanceof Player player) {
            SheathLock.exempt(player, 12);
            BattoParry.resetSession(player);
        }
    }

    /**
     * 单段斩击的相位，时间点照抄 cdmoveset 注册 {@code KATANA_SHEATHING_DASH} 时的取值
     * （antic 0.05 / preDelay 0.05 / contact 0.11 / recovery 0.65），
     * 只把判定体换成 EF 的 {@code ColliderPreset.BATTOJUTSU}，并把 recovery 收到 0.45
     * 以免超过 0.5833 秒的动画长度。
     *
     * <p>⚠ cdmoveset 自己注册这段动画时 collider 传的是 {@code null}（纯位移、无判定），
     * 直接引用它的 accessor 会导致"拔刀斩打不到人"，所以这里自己注册一份并带上判定。</p>
     */
    public static AttackAnimation.Phase[] defaultPhases(Armature armature) {
        return new AttackAnimation.Phase[]{
                new AttackAnimation.Phase(0.0F, 0.05F, 0.05F, 0.11F, 0.45F, Float.MAX_VALUE,
                        InteractionHand.MAIN_HAND, armature.searchJointByName("Tool_R"),
                        ColliderPreset.BATTOJUTSU)
        };
    }
}
