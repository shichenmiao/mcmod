package com.hm.efperfectblock;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.types.DodgeAnimation;
import yesman.epicfight.api.animation.types.DynamicAnimation;
import yesman.epicfight.api.asset.AssetAccessor;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;

/**
 * 「防御姿态 / 闪避姿态」的统一追踪。
 *
 * <h2>为什么需要它</h2>
 * 1.0 只认两种起点：{@code GUARD} 技能容器被激活（格挡）与 {@code DodgeAnimation}（翻滚）。
 * 但 Epic Fight 里「带防御判定的动作」不止 GUARD 槽：例如武器被动 {@code LiechtenauerSkill}
 * 在 {@code TAKE_DAMAGE_EVENT_ATTACK} 里同样 {@code setCanceled(true) + setResult(BLOCKED)}，
 * 却挂在 WEAPON_INNATE 槽；各附属模组的自定义防御/闪避动画也不一定继承 {@code DodgeAnimation}。
 *
 * <p>所以这里改为<b>只看姿态</b>，不看具体是哪个技能哪个动画：</p>
 * <ul>
 *   <li>防御姿态 = 任意技能容器激活 <b>或</b> {@code EntityState.ATTACK_RESULT} 探针返回 {@code BLOCKED}；</li>
 *   <li>闪避姿态 = 正在播放 {@code DodgeAnimation} <b>或</b> 探针返回 {@code MISSED}。</li>
 * </ul>
 *
 * <p>触发仍然以官方结果为准（格挡＝事件被取消且结果 BLOCKED，闪避＝{@code DODGE_SUCCESS_EVENT}
 * 或「事件未取消 + 当前处于闪避姿态」），因此<b>不会</b>把倒地（{@code KnockdownAnimation} 也返回 BLOCKED，
 * 但它的攻击不会被事件取消）误判成格挡。</p>
 *
 * <p>姿态探针用的是 {@code level.damageSources().mobAttack(player)}：带来源实体、不属于爆炸/魔法/穿甲/穿无敌，
 * 正好满足 {@code DodgeAnimation} 的判定前提，也是 {@code KnockdownAnimation} 会返回 BLOCKED 的"普通伤害"。</p>
 */
public final class PerfectStance {
    /** 姿态来源，日志与外部排查用。 */
    public enum Source {
        NONE,
        /** GUARD 技能槽的容器处于激活状态（默认格挡 / 招架 / 完美壁垒…）。 */
        GUARD_SLOT,
        /** 其它技能槽有容器处于激活状态（例如武器被动 Liechtenauer）。 */
        ANY_SKILL,
        /** 当前动作状态本身就把攻击判成 BLOCKED。 */
        STANCE_BLOCKED,
        /** 正在播放 Epic Fight 的闪避动画。 */
        DODGE_ANIMATION,
        /** 当前动作状态把攻击判成 MISSED（不限于 DodgeAnimation）。 */
        STANCE_MISSED
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    private PerfectStance() {
    }

    private static final class State {
        private ServerPlayerPatch boundPatch;
        private boolean defensive;
        private int guardStartTick = -1;
        private Source guardSource = Source.NONE;
        private boolean evasive;
        private int dodgeStartTick = -1;
        private Source dodgeSource = Source.NONE;

        /** 把姿态整体清回「无防御 / 无闪避」：换 patch 与退出 Epic Fight 模式共用这一份。 */
        private void reset() {
            defensive = false;
            guardStartTick = -1;
            guardSource = Source.NONE;
            evasive = false;
            dodgeStartTick = -1;
            dodgeSource = Source.NONE;
        }
    }

    /** 由 {@link PerfectBlockHandler#onPlayerTick} 每 tick 调用（必须在「模拟按住」之后）。 */
    static void onPlayerTick(ServerPlayer player, ServerPlayerPatch patch) {
        State state = STATES.computeIfAbsent(player.getUUID(), uuid -> new State());

        if (state.boundPatch != patch) {
            state.boundPatch = patch;
            state.reset();
        }

        // 只在 Epic Fight 战斗模式里做完美判定：原版模式下不追踪姿态，两个 handler 自然都拿不到起点。
        // 切换模式（EPICFIGHT -> VANILLA）时会把已有姿态一并清掉，避免切回去时用旧的起点误判。
        if (!patch.isEpicFightMode()) {
            if ((state.defensive || state.evasive) && PerfectBlockConfig.LOG.get()) {
                PerfectBlockMod.LOGGER.info("[{}] vanilla mode: stance cleared tick={}", PerfectBlockMod.MOD_ID,
                        player.tickCount);
            }

            state.reset();
            return;
        }

        boolean guardSlotActive = isGuardSlotActive(patch);
        // 已命中 GUARD 槽就不再流式遍历全部技能容器
        boolean anySkillActive = !guardSlotActive && anySkillContainerActive(patch);
        boolean dodgeAnimation = isDodgeAnimation(patch);
        // 已经有确定姿态（技能激活 / 闪避动画）时不必每 tick 构造 DamageSource 去问 EntityState
        AttackResult.ResultType stance = (!guardSlotActive && !anySkillActive) || !dodgeAnimation
                ? probeAttackResult(player, patch)
                : AttackResult.ResultType.SUCCESS;

        boolean defensive = guardSlotActive || anySkillActive || stance == AttackResult.ResultType.BLOCKED;
        Source guardSource = guardSlotActive ? Source.GUARD_SLOT
                : anySkillActive ? Source.ANY_SKILL
                : stance == AttackResult.ResultType.BLOCKED ? Source.STANCE_BLOCKED : Source.NONE;

        boolean evasive = dodgeAnimation || stance == AttackResult.ResultType.MISSED;
        Source dodgeSource = dodgeAnimation ? Source.DODGE_ANIMATION
                : stance == AttackResult.ResultType.MISSED ? Source.STANCE_MISSED : Source.NONE;

        boolean wasDefensive = state.defensive;
        boolean wasEvasive = state.evasive;

        if (defensive && !wasDefensive) {
            state.guardStartTick = player.tickCount;
            state.guardSource = guardSource;
        } else if (!defensive) {
            state.guardStartTick = -1;
            state.guardSource = Source.NONE;
        }

        state.defensive = defensive;

        if (evasive && !wasEvasive) {
            state.dodgeStartTick = player.tickCount;
            state.dodgeSource = dodgeSource;
        } else if (!evasive) {
            state.dodgeStartTick = -1;
            state.dodgeSource = Source.NONE;
        }

        state.evasive = evasive;

        if (PerfectBlockConfig.LOG.get() && (defensive != wasDefensive || evasive != wasEvasive)) {
            PerfectBlockMod.LOGGER.info("[{}] stance defensive {}->{} [{}] evasive {}->{} [{}] tick={}",
                    PerfectBlockMod.MOD_ID, wasDefensive, defensive, guardSource, wasEvasive, evasive, dodgeSource,
                    player.tickCount);
        }
    }

    // ------------------------------------------------------------------ 查询

    /** 防御姿态起点 tick；<0 表示当前没有防御姿态。 */
    static int guardStartTick(ServerPlayer player) {
        State state = STATES.get(player.getUUID());
        return state == null ? -1 : state.guardStartTick;
    }

    /** 闪避姿态起点 tick；<0 表示当前没有闪避姿态。 */
    static int dodgeStartTick(ServerPlayer player) {
        State state = STATES.get(player.getUUID());
        return state == null ? -1 : state.dodgeStartTick;
    }

    static Source guardSource(ServerPlayer player) {
        State state = STATES.get(player.getUUID());
        return state == null ? Source.NONE : state.guardSource;
    }

    static Source dodgeSource(ServerPlayer player) {
        State state = STATES.get(player.getUUID());
        return state == null ? Source.NONE : state.dodgeSource;
    }

    static void clear(UUID uuid) {
        STATES.remove(uuid);
    }

    // ------------------------------------------------------------------ 探测

    private static boolean isGuardSlotActive(ServerPlayerPatch patch) {
        SkillContainer container = patch.getSkill(SkillSlots.GUARD);

        return container != null && container.getSkill() != null && container.isActivated();
    }

    /** 任意技能槽有容器激活即算「有防御类动作在进行」（覆盖武器被动等不在 GUARD 槽的防御）。 */
    private static boolean anySkillContainerActive(ServerPlayerPatch patch) {
        try {
            return patch.getSkillCapability().listSkillContainers()
                    .anyMatch(container -> container.getSkill() != null && container.isActivated());
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static boolean isDodgeAnimation(ServerPlayerPatch patch) {
        AnimationPlayer animationPlayer = patch.getAnimator().getPlayerFor(null);

        if (animationPlayer == null) {
            return false;
        }

        AssetAccessor<? extends DynamicAnimation> animation = animationPlayer.getAnimation();

        return animation != null && animation.get() instanceof DodgeAnimation;
    }

    /**
     * 用「最普通的一次攻击」当探针，问当前动作状态：这次攻击会不会被挡住 / 闪开。
     *
     * <p>探针必须带来源实体（{@code DodgeAnimation} 的判定器要求 {@code getEntity() != null}），
     * 且不能是爆炸/魔法/穿甲/穿无敌，否则会被那些判定器直接排除掉、拿不到真实姿态。</p>
     */
    private static AttackResult.ResultType probeAttackResult(ServerPlayer player, ServerPlayerPatch patch) {
        try {
            DamageSource probe = player.damageSources().mobAttack(player);
            AttackResult.ResultType result = patch.getEntityState().attackResult(probe);

            return result == null ? AttackResult.ResultType.SUCCESS : result;
        } catch (RuntimeException ignored) {
            return AttackResult.ResultType.SUCCESS;
        }
    }
}
