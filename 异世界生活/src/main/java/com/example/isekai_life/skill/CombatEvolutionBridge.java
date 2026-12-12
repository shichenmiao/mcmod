package com.example.isekai_life.skill;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;

/**
 * 「CombatEvolution」（`net.shelmarow.combat_evolution`）处决通道的反射桥。
 *
 * <h2>为什么改用它</h2>
 * 本模组原来的处决动画有三条路，都不理想：
 * <ol>
 *   <li>EF 本体的 {@code BLADE_RUSH_EXECUTE_BIPED}——是 Blade Rush 第二段，单独播会把人扔上天（已废弃）；</li>
 *   <li>重生的 {@code Execute#executeTarget}——要求目标当前动画恰好是 {@code BIPED_KNEEL}，
 *       真机上目标永远停在 LinkAnimation 过渡里，于是静默不播；</li>
 *   <li>手动播重生的 {@code *_EXECUTE}——能播，但位置全靠自己算（跨格处决会穿模）。</li>
 * </ol>
 *
 * <p>CombatEvolution 的处决系统把这四件事都做完了：选动画（按武器类别）、算站位
 * （{@code calculateExecutionPosition} + {@code canStandHere}）、播动画、动画命中帧结算伤害。
 * 它暴露了 {@code ExecutionHandler.entityForceExecute(LivingEntity, LivingEntity, boolean)}，
 * 我们只需要「判定通过就递过去」。</p>
 *
 * <h2>⚠ 为什么 boss 不能走 {@link #forceExecute}</h2>
 * 它的处决是<b>真处决</b>（动画命中帧致死），boss 会被直接打死；而本模组对 boss 的口径是
 * 「攻击力 ×3、不处决」。所以 boss 只调 {@link #playExecutionAnimationOnly}
 * （用它的 {@code DAGGER_TYPE} 两段动画播个样子，伤害仍由我们结算）。
 *
 * <h2>反射而不是编译依赖</h2>
 * 与 EpicFight / 重生一样保持零编译期依赖：模组升级、缺失、改名都只让 {@link #isAvailable()} 变 false，
 * 调用方自动退回旧路径。
 */
public final class CombatEvolutionBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/combatevolution");

    /** CombatEvolution 的处决处理器（modid 是 combatevolution，包名 net.shelmarow）。 */
    private static final String HANDLER_CLASS = "net.shelmarow.combat_evolution.execution.ExecutionHandler";
    private static final String TYPE_MANAGER_CLASS =
            "net.shelmarow.combat_evolution.execution.ExecutionTypeManager";

    /** `entityForceExecute(LivingEntity attacker, LivingEntity target, boolean requireGuardBreak)`。 */
    private static Method forceExecute;

    /** `tryAssassinate(ServerPlayer)`：它自带的「背刺」入口（背后 60°、≤2 格、目标没锁定玩家）。 */
    private static Method tryAssassinate;

    /** `ExecutionTypeManager.DAGGER_TYPE`：匕首类武器的处决动画组。 */
    private static Object daggerType;
    private static Method executionAnimation;
    private static Method executedAnimation;
    private static Method totalTick;

    private static boolean probed;
    private static String reason = "尚未探测";

    private CombatEvolutionBridge() {
    }

    /** 通道是否可用（`/isekai assassin` 用它显示状态）。 */
    public static boolean isAvailable() {
        probe();
        return forceExecute != null;
    }

    /** 最近一次探测失败的原因（可用时返回「可用」）。 */
    public static String failureReason() {
        probe();
        return reason;
    }

    /** 供命令/日志使用的一行状态。 */
    public static String statusLine() {
        probe();
        return forceExecute != null ? "可用" : ("不可用（" + reason + "）");
    }

    /**
     * 走它的「背刺」入口（`tryAssassinate`）——瞬影杀击杀分支专用。
     *
     * <h2>为什么瞬影杀用背刺、右键用 {@link #forceExecute}</h2>
     * 瞬影杀的语义就是「瞬移到目标背后，一击必杀」，与它的背刺（背后 60°、≤2 格）天然对齐：
     * 背刺会用它自己的 {@code getAssassinationType}（背刺专用动画组）、自己算站位与朝向、
     * 自己结算命中帧伤害。右键处决则用更通用的 {@code entityForceExecute}。
     *
     * <h2>它的前置（失败就返回 false，调用方退回原流程）</h2>
     * <ul>
     *   <li>{@code CECommonConfig.ENABLED_ASSASSINATION} 开着；</li>
     *   <li>准星 {@value #ASSASSINATION_REACH} 格内（本类常量，与它内部一致）有活体；</li>
     *   <li>玩家在 EpicFight 战斗模式，且 {@code canUseSkill() || canBasicAttack()}；</li>
     *   <li>玩家在目标背后 60° 扇区内；</li>
     *   <li>目标<b>没有锁定玩家</b>、不是 boss 标签、没有 {@code ASSASSINATION_PROTECTION} 效果。</li>
     * </ul>
     *
     * <p>⚠ 它在成功路径上会 {@code player.teleportTo(它算的站位)}——瞬影杀刚才的落点会被它再摆一次，
     * 这是它的正常行为（站到能播处决的位置），不是 bug。</p>
     *
     * @return 是否成功发起（true = 它已经接手动画与伤害，调用方不要再打自己的伤害）
     */
    public static boolean tryAssassinate(ServerPlayer player) {
        probe();
        if (tryAssassinate == null) {
            return false;
        }
        try {
            Object result = tryAssassinate.invoke(null, player);
            boolean ok = Boolean.TRUE.equals(result);
            LOGGER.info("[combatevolution] 瞬影杀走背刺入口 player={} ok={}",
                    player.getGameProfile().getName(), ok);
            return ok;
        } catch (Throwable error) {
            LOGGER.info("[combatevolution] 背刺入口调用失败: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /** 它内部背刺的准星距离（{@code ExecutionHandler.ASSASSINATION_DISTANCE}）。 */
    public static final double ASSASSINATION_REACH = 2.0D;

    /**
     * 走它的「强制处决」：动画、站位、命中帧伤害全部由它处理。
     *
     * <p>{@code force = false}：跳过它内部「目标必须处于 guard break（破防）状态」的硬检查，
     * 只保留 {@code canExecute} 的宽松条件（双方存活 / 目标是人形骨架 / 攻击者手持武器 /
     * 不在重复处决同一目标）。<b>传 true 会要求目标破防，反而更难成功。</b></p>
     *
     * @return 是否成功发起（true = 它已经接手动画与伤害，调用方不要再打伤害）
     */
    public static boolean forceExecute(ServerPlayer player, LivingEntity target) {
        probe();
        if (forceExecute == null) {
            return false;
        }
        try {
            Object result = forceExecute.invoke(null, player, target, Boolean.FALSE);
            boolean ok = Boolean.TRUE.equals(result);
            LOGGER.info("[combatevolution] 强制处决 player={} target={} ok={}",
                    player.getGameProfile().getName(), target.getType(), ok);
            return ok;
        } catch (Throwable error) {
            LOGGER.info("[combatevolution] 强制处决调用失败: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /**
     * <b>只播</b>它的处决动画（玩家 {@code executionAnimation} + 目标 {@code executedAnimation}），
     * 不进入它的处决任务、不结算任何伤害。
     *
     * <p>给 boss 用：本模组对 boss 的口径是「攻击力 ×3、不处决」，所以只要「看起来像处决」，
     * 不能真的把它处决掉。</p>
     *
     * @return 玩家侧动画是否播放成功
     */
    public static boolean playExecutionAnimationOnly(ServerPlayer player, LivingEntity target) {
        probe();
        if (daggerType == null || executionAnimation == null || executedAnimation == null) {
            return false;
        }
        try {
            Object playerAnimation = executionAnimation.invoke(daggerType);
            Object targetAnimation = executedAnimation.invoke(daggerType);
            boolean played = EpicFightBridge.playRawAnimation(player, playerAnimation);
            if (played && targetAnimation != null) {
                EpicFightBridge.playRawAnimationOn(target, targetAnimation, 0.25F);
            }
            LOGGER.info("[combatevolution] 只播处决动画（不伤害）player={} target={} played={}",
                    player.getGameProfile().getName(), target.getType(), played);
            return played;
        } catch (Throwable error) {
            LOGGER.info("[combatevolution] 只播处决动画失败: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
            return false;
        }
    }

    /**
     * 它这套处决动画的总时长（tick），用来决定兜底补刀的等待时间。
     * 探测不到时返回 {@link AssassinRules#EXECUTION_FALLBACK_TICKS}。
     */
    public static int executionTicks() {
        probe();
        if (totalTick == null || daggerType == null) {
            return AssassinRules.EXECUTION_FALLBACK_TICKS;
        }
        try {
            Object ticks = totalTick.invoke(daggerType);
            return ticks instanceof Integer value && value > 0
                    ? value : AssassinRules.EXECUTION_FALLBACK_TICKS;
        } catch (Throwable error) {
            return AssassinRules.EXECUTION_FALLBACK_TICKS;
        }
    }

    /** 探测一次（幂等；没装 CombatEvolution 时只记原因，不影响其它功能）。 */
    private static synchronized void probe() {
        if (probed) {
            return;
        }
        probed = true;
        try {
            Class<?> handler = Class.forName(HANDLER_CLASS);
            forceExecute = handler.getMethod("entityForceExecute",
                    LivingEntity.class, LivingEntity.class, boolean.class);
            tryAssassinate = handler.getMethod("tryAssassinate", ServerPlayer.class);
            reason = "可用";
            LOGGER.info("[combatevolution] 处决通道已就绪: {}#entityForceExecute + #tryAssassinate",
                    HANDLER_CLASS);
        } catch (Throwable error) {
            forceExecute = null;
            tryAssassinate = null;
            reason = error.getClass().getSimpleName() + ": " + error.getMessage();
            LOGGER.info("[combatevolution] 处决通道不可用（将退回重生 / 本地表现）: {}", reason);
        }

        // 只播动画用的资源：ExecutionTypeManager.DAGGER_TYPE 的两段动画。
        // 单独 try：拿不到类型也不该死掉「强制处决」这条主路。
        try {
            Class<?> typeManager = Class.forName(TYPE_MANAGER_CLASS);
            daggerType = typeManager.getField("DAGGER_TYPE").get(null);
            Class<?> typeClass = daggerType.getClass();
            executionAnimation = typeClass.getMethod("executionAnimation");
            executedAnimation = typeClass.getMethod("executedAnimation");
            totalTick = typeClass.getMethod("totalTick");
            LOGGER.info("[combatevolution] 匕首处决动画资源已就绪：execution/executed/totalTick");
        } catch (Throwable error) {
            daggerType = null;
            executionAnimation = null;
            executedAnimation = null;
            totalTick = null;
            LOGGER.info("[combatevolution] 匕首处决动画资源不可用（boss 只播动画的路径会退回重生）: {}",
                    error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }
}
