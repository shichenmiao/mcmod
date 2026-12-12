package com.hm.efperfectblock;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import yesman.epicfight.api.utils.AttackResult;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.gameasset.EpicFightSkills;
import yesman.epicfight.skill.Skill;
import yesman.epicfight.skill.SkillContainer;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.skill.modules.HoldableSkill;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener.EventType;

/**
 * 自测用调试命令（配置 {@code debugCommands = true} 时可用）。
 *
 * <p>为什么需要它：「按住格挡后 0.4 秒内被攻击」这个条件无法用打字/命令精确复现——命令之间隔着网络往返，
 * 早就不在 8 tick 的窗口里了。所以把动作拆成由服务端 tick 精确驱动的脚本：</p>
 * <ul>
 *   <li>{@code /efperfectblock debug mode} —— 进 Epic Fight 战斗模式；</li>
 *   <li>{@code /efperfectblock debug hold <holdTicks> <strikeAfter>} —— 模拟「按住格挡 holdTicks 个 tick」，
 *       并在第 strikeAfter 个 tick 发起一次正面攻击；两条逻辑都挂在
 *       {@link PerfectBlockHandler#onPlayerTick} 的 tick 里，所以时序精确到 tick；</li>
 *   <li>{@code /efperfectblock debug release} —— 松开格挡；</li>
 *   <li>{@code /efperfectblock debug strike [delayTicks]} —— 只发起一次 {@code tryHurt}；</li>
 *   <li>{@code /efperfectblock debug hit [delayTicks]} —— 走原版 {@code hurt}（真实路径，需要 EF 的 mixin 正常注入）。</li>
 * </ul>
 *
 * <p>攻击方统一是「玩家正前方两格临时生成的无 AI 僵尸」：这样 {@code DamageSource} 带来源实体，
 * GuardSkill 的「攻击来自正面」判定才会成立。命令本身不参与任何玩法逻辑，默认关闭。</p>
 */
public final class PerfectBlockDebugCommand {
    /** 模拟「第三方防御技能」用的监听器句柄。 */
    private static final UUID FAKE_DEFENSE_UUID = UUID.fromString("5d0c1a44-2b6f-4e1a-9a1d-33c7f0e5b2aa");

    /** 模拟按住的会话（正常游戏里永远为空）。 */
    private static final Map<UUID, HoldSession> HOLD_SESSIONS = new HashMap<>();
    /** 待执行的定时动作，按玩家 tick 计数。 */
    private static final Map<UUID, List<Pending>> PENDING = new HashMap<>();

    private static final class HoldSession {
        private int remainingTicks;
    }

    private static final class Pending {
        private final int atTick;
        private final Runnable action;

        private Pending(int atTick, Runnable action) {
            this.atTick = atTick;
            this.action = action;
        }
    }

    private PerfectBlockDebugCommand() {
    }

    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efperfectblock")
                .requires(source -> PerfectBlockConfig.DEBUG_COMMANDS.get())
                .then(Commands.literal("debug")
                        .then(Commands.literal("mode").executes(PerfectBlockDebugCommand::enterBattleMode))
                        .then(Commands.literal("vanilla").executes(PerfectBlockDebugCommand::enterVanillaMode))
                        .then(Commands.literal("hold")
                                .executes(context -> hold(context, 0, -1))
                                .then(Commands.argument("holdTicks", IntegerArgumentType.integer(1, 400))
                                        .executes(context -> hold(context,
                                                IntegerArgumentType.getInteger(context, "holdTicks"), -1))
                                        .then(Commands.argument("strikeAfter", IntegerArgumentType.integer(0, 400))
                                                .executes(context -> hold(context,
                                                        IntegerArgumentType.getInteger(context, "holdTicks"),
                                                        IntegerArgumentType.getInteger(context, "strikeAfter"))))))
                        .then(Commands.literal("release").executes(PerfectBlockDebugCommand::release))
                        .then(Commands.literal("dodge")
                                .executes(context -> dodge(context, -1))
                                .then(Commands.argument("strikeAfter", IntegerArgumentType.integer(0, 400))
                                        .executes(context -> dodge(context,
                                                IntegerArgumentType.getInteger(context, "strikeAfter")))))
                        .then(Commands.literal("dodgestrike")
                                .executes(context -> dodgeStrike(context, 0))
                                .then(Commands.argument("delayTicks", IntegerArgumentType.integer(0, 400))
                                        .executes(context -> dodgeStrike(context,
                                                IntegerArgumentType.getInteger(context, "delayTicks")))))
                        .then(Commands.literal("dodgehit")
                                .executes(context -> dodgeHit(context, 0))
                                .then(Commands.argument("delayTicks", IntegerArgumentType.integer(0, 400))
                                        .executes(context -> dodgeHit(context,
                                                IntegerArgumentType.getInteger(context, "delayTicks")))))
                        .then(Commands.literal("knockdown").executes(PerfectBlockDebugCommand::knockdown))
                        .then(Commands.literal("fakedefense").executes(PerfectBlockDebugCommand::fakeDefense))
                        .then(Commands.literal("strike")
                                .executes(context -> strike(context, 0))
                                .then(Commands.argument("delayTicks", IntegerArgumentType.integer(0, 400))
                                        .executes(context -> strike(context,
                                                IntegerArgumentType.getInteger(context, "delayTicks")))))
                        .then(Commands.literal("hit")
                                .executes(context -> hit(context, 0))
                                .then(Commands.argument("delayTicks", IntegerArgumentType.integer(0, 400))
                                        .executes(context -> hit(context,
                                                IntegerArgumentType.getInteger(context, "delayTicks")))))));
    }

    // ------------------------------------------------------------------ tick 驱动

    /** 由 handler 在读取格挡状态之前调用：续上「按住」状态。 */
    static void maintainHold(ServerPlayer player, ServerPlayerPatch patch) {
        HoldSession session = HOLD_SESSIONS.get(player.getUUID());

        if (session == null) {
            return;
        }

        if (session.remainingTicks-- <= 0) {
            HOLD_SESSIONS.remove(player.getUUID());
            return;
        }

        SkillContainer container = patch.getSkill(SkillSlots.GUARD);

        if (container == null || !(container.getSkill() instanceof HoldableSkill holdable)) {
            HOLD_SESSIONS.remove(player.getUUID());
            return;
        }

        if (!container.isActivated()) {
            player.startUsingItem(InteractionHand.MAIN_HAND);
            patch.startSkillHolding(holdable);
        }
    }

    /**
     * 由 handler 在**更新完格挡状态之后**调用：执行到点的定时动作。
     *
     * <p>顺序很关键——如果攻击发生在状态更新之前，监听器读到的 {@code guarding} 还是上一 tick 的值，
     * 0 tick 延迟的用例就会漏判。</p>
     */
    static void tickPending(ServerPlayer player, ServerPlayerPatch patch) {
        List<Pending> list = PENDING.get(player.getUUID());

        if (list == null) {
            return;
        }

        List<Runnable> due = new ArrayList<>();
        Iterator<Pending> iterator = list.iterator();

        while (iterator.hasNext()) {
            Pending pending = iterator.next();

            if (player.tickCount >= pending.atTick) {
                iterator.remove();
                due.add(pending.action);

                if (PerfectBlockConfig.LOG.get()) {
                    PerfectBlockMod.LOGGER.info("[{}] running scheduled task at tick={} (scheduled {})",
                            PerfectBlockMod.MOD_ID, player.tickCount, pending.atTick);
                }
            }
        }

        if (list.isEmpty()) {
            PENDING.remove(player.getUUID());
        }

        due.forEach(Runnable::run);
    }

    private static void schedule(ServerPlayer player, int delayTicks, Runnable action) {
        int atTick = player.tickCount + Math.max(0, delayTicks);
        PENDING.computeIfAbsent(player.getUUID(), uuid -> new ArrayList<>()).add(new Pending(atTick, action));

        if (PerfectBlockConfig.LOG.get()) {
            PerfectBlockMod.LOGGER.info("[{}] scheduled task at tick={} (now={}, delay={})", PerfectBlockMod.MOD_ID,
                    atTick, player.tickCount, delayTicks);
        }
    }

    // ------------------------------------------------------------------ commands

    private static ServerPlayerPatch patchOf(CommandSourceStack source, ServerPlayer player) {
        ServerPlayerPatch patch = EpicFightCapabilities.getServerPlayerPatch(player);

        if (patch == null) {
            source.sendFailure(Component.literal("[efperfectblock] 取不到 Epic Fight 的 PlayerPatch"));
        }

        return patch;
    }

    private static int enterBattleMode(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        patch.toEpicFightMode(true);
        source.sendSuccess(() -> Component.literal("[efperfectblock] mode=" + patch.getPlayerMode()), false);
        return 1;
    }

    private static int enterVanillaMode(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        patch.toVanillaMode(true);
        source.sendSuccess(() -> Component.literal("[efperfectblock] mode=" + patch.getPlayerMode()), false);
        return 1;
    }

    private static int hold(CommandContext<CommandSourceStack> context, int holdTicks, int strikeAfter) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        SkillContainer container = patch.getSkill(SkillSlots.GUARD);

        if (container == null) {
            source.sendFailure(Component.literal("[efperfectblock] 没有 GUARD 技能容器"));
            return 0;
        }

        if (container.getSkill() == null) {
            // 测试环境自愈：Epic Fight 默认只给 BASIC_ATTACK / KNOCKDOWN_WAKEUP，GUARD 槽是空的
            //（正常整合包里玩家靠技能书/技能树学）。setSkill 会走官方 onInitiate，格挡监听器才装得上。
            container.setSkill(EpicFightSkills.GUARD);
        }

        Skill skill = container.getSkill();

        if (!(skill instanceof HoldableSkill holdable)) {
            source.sendFailure(Component.literal("[efperfectblock] GUARD 槽不是可长按技能：" + skill));
            return 0;
        }

        if (holdTicks > 0) {
            HoldSession session = new HoldSession();
            session.remainingTicks = holdTicks;
            HOLD_SESSIONS.put(player.getUUID(), session);
        }

        player.startUsingItem(InteractionHand.MAIN_HAND);
        boolean ok = patch.startSkillHolding(holdable);
        source.sendSuccess(() -> Component.literal("[efperfectblock] hold=" + ok + " activated="
                + container.isActivated() + " skill=" + skill + " tick=" + player.tickCount
                + " holdTicks=" + holdTicks + " strikeAfter=" + strikeAfter), false);

        if (ok && strikeAfter >= 0) {
            schedule(player, strikeAfter, () -> performTryHurt(player, patch));
        }

        return ok ? 1 : 0;
    }

    private static int release(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        HOLD_SESSIONS.remove(player.getUUID());
        patch.resetHolding();
        source.sendSuccess(() -> Component.literal("[efperfectblock] released tick=" + player.tickCount), false);
        return 1;
    }

    private static int strike(CommandContext<CommandSourceStack> context, int delayTicks) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        schedule(player, delayTicks, () -> performTryHurt(player, patch));
        source.sendSuccess(() -> Component.literal("[efperfectblock] strike queued in " + delayTicks + " tick(s)"), false);
        return 1;
    }

    /**
     * 模拟一次闪避（翻滚）：直接播放官方的 {@code DodgeAnimation}。
     *
     * <p>为什么是动画而不是 {@code DodgeSkill#execute}：闪避技能执行需要客户端的输入参数包（移动方向），
     * 服务端造不出来；而 {@code DodgeAnimation#begin} 自己就会设置无敌帧并生成
     * {@code DodgeLocationIndicator}，与真实闪避走的是同一条链路。</p>
     */
    private static int dodge(CommandContext<CommandSourceStack> context, int strikeAfter) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        patch.playAnimationSynchronized(Animations.BIPED_STEP_FORWARD, 0.0F);
        source.sendSuccess(() -> Component.literal("[efperfectblock] dodge started tick=" + player.tickCount), false);

        if (strikeAfter >= 0) {
            schedule(player, strikeAfter, () -> performDodgeSuccess(player, patch));
        }

        return 1;
    }

    private static int dodgeStrike(CommandContext<CommandSourceStack> context, int delayTicks) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        schedule(player, delayTicks, () -> performDodgeSuccess(player, patch));
        source.sendSuccess(() -> Component.literal("[efperfectblock] dodgeSuccess queued in " + delayTicks + " tick(s)"), false);
        return 1;
    }

    /**
     * 测「直击路径」：播放官方闪避动画，然后把攻击<b>直接结算到玩家身上</b>。
     *
     * <p>这样攻击不会碰到 {@code DodgeLocationIndicator}，不会产生 {@code DODGE_SUCCESS_EVENT}；
     * 但玩家在闪避姿态里，{@code tryHurt} 会返回 MISSED、事件也不会被取消 ——
     * 正是「非 DodgeAnimation 的自定义闪避动作」会遇到的情形。</p>
     */
    private static int dodgeHit(CommandContext<CommandSourceStack> context, int delayTicks) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        patch.playAnimationSynchronized(Animations.BIPED_STEP_FORWARD, 0.0F);
        schedule(player, delayTicks, () -> performDodgeDirectHit(player, patch));
        source.sendSuccess(() -> Component.literal("[efperfectblock] dodge+directHit queued in " + delayTicks + " tick(s)"), false);
        return 1;
    }

    /**
     * 模拟「第三方模组提供的防御技能」：注册一个和 Epic Fight 武器被动 {@code LiechtenauerSkill} 完全同款的监听器
     * （{@code setCanceled(true) + setResult(BLOCKED)}，priority 0）。
     *
     * <p>配合 {@code debug knockdown}（它的动画把 {@code ATTACK_RESULT} 设成 BLOCKED，于是姿态起点来自
     * {@code STANCE_BLOCKED} 而不是 GUARD 槽）就能完整验证「非 GUARD 槽的防御判定 + 非 GUARD 槽的姿态起点」
     * 也能触发完美格挡。</p>
     */
    private static int fakeDefense(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        // priority 0：低于 GuardSkill 的 1、高于我们读取结果的 -1，和 EF 自带武器被动的层级一致
        patch.getEventListener().addEventListener(EventType.TAKE_DAMAGE_EVENT_ATTACK, FAKE_DEFENSE_UUID, event -> {
            event.setCanceled(true);
            event.setResult(AttackResult.ResultType.BLOCKED);
        }, 0);

        source.sendSuccess(() -> Component.literal("[efperfectblock] fake third-party defense armed"), false);
        return 1;
    }

    private static int knockdown(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        ServerPlayerPatch patch = patchOf(source, player);

        if (patch == null) {
            return 0;
        }

        patch.playAnimationSynchronized(Animations.BIPED_KNOCKDOWN, 0.0F);
        source.sendSuccess(() -> Component.literal("[efperfectblock] knockdown started tick=" + player.tickCount), false);
        return 1;
    }

    private static int hit(CommandContext<CommandSourceStack> context, int delayTicks) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        ServerPlayer player = source.getPlayerOrException();
        schedule(player, delayTicks, () -> performHurt(player));
        source.sendSuccess(() -> Component.literal("[efperfectblock] hit queued in " + delayTicks + " tick(s)"), false);
        return 1;
    }

    // ------------------------------------------------------------------ actions

    /** 在玩家正前方生成一只无 AI 僵尸并返回它，作为 {@code DamageSource} 的来源实体。 */
    private static Zombie spawnAttacker(ServerLevel level, ServerPlayer player) {
        Vec3 look = player.getLookAngle();
        Zombie attacker = EntityType.ZOMBIE.create(level);

        if (attacker == null) {
            return null;
        }

        attacker.moveTo(player.getX() + look.x * 2.0D, player.getY(), player.getZ() + look.z * 2.0D, 0.0F, 0.0F);
        attacker.setNoAi(true);
        attacker.setSilent(true);
        level.addFreshEntity(attacker);
        return attacker;
    }

    /** 直接走 Epic Fight 的受击入口 {@code tryHurt}：不依赖原版 {@code hurt} 的 mixin 注入。 */
    private static void performTryHurt(ServerPlayer player, ServerPlayerPatch patch) {
        if (!player.isAlive()) {
            return;
        }

        ServerLevel level = player.serverLevel();
        Zombie attacker = spawnAttacker(level, player);

        if (attacker == null) {
            return;
        }

        AttackResult result;

        try {
            result = patch.tryHurt(level.damageSources().mobAttack(attacker), 1.0F);
        } finally {
            attacker.discard();
        }

        PerfectBlockMod.LOGGER.info("[{}] tryHurt -> {} tick={}", PerfectBlockMod.MOD_ID, result.resultType, player.tickCount);
    }

    /**
     * 把攻击直接结算到玩家身上（不经过 {@code DodgeLocationIndicator}）。
     *
     * <p>玩家在闪避姿态时 {@code tryHurt} 会返回 MISSED 且事件不被取消；不在姿态时就是正常伤害。</p>
     */
    private static void performDodgeDirectHit(ServerPlayer player, ServerPlayerPatch patch) {
        if (!player.isAlive()) {
            return;
        }

        ServerLevel level = player.serverLevel();
        Zombie attacker = spawnAttacker(level, player);

        if (attacker == null) {
            return;
        }

        AttackResult result;

        try {
            result = patch.tryHurt(level.damageSources().mobAttack(attacker), 1.0F);
        } finally {
            attacker.discard();
        }

        PerfectBlockMod.LOGGER.info("[{}] dodgeDirectHit -> {} tick={}", PerfectBlockMod.MOD_ID, result.resultType,
                player.tickCount);
    }

    /** 走 Epic Fight 的官方「闪避成功」入口 {@code ServerPlayerPatch#onDodgeSuccess}。 */
    private static void performDodgeSuccess(ServerPlayer player, ServerPlayerPatch patch) {
        if (!player.isAlive()) {
            return;
        }

        ServerLevel level = player.serverLevel();
        Zombie attacker = spawnAttacker(level, player);

        if (attacker == null) {
            return;
        }

        try {
            patch.onDodgeSuccess(level.damageSources().mobAttack(attacker), player.position());
        } finally {
            attacker.discard();
        }

        PerfectBlockMod.LOGGER.info("[{}] dodgeSuccess injected tick={}", PerfectBlockMod.MOD_ID, player.tickCount);
    }

    /** 走原版 {@code hurt}（真实路径：需要 Epic Fight 的 mixin 正常注入）。 */
    private static void performHurt(ServerPlayer player) {
        if (!player.isAlive()) {
            return;
        }

        ServerLevel level = player.serverLevel();
        Zombie attacker = spawnAttacker(level, player);

        if (attacker == null) {
            return;
        }

        float before = player.getHealth();

        try {
            player.hurt(level.damageSources().mobAttack(attacker), 1.0F);
        } finally {
            attacker.discard();
        }

        PerfectBlockMod.LOGGER.info("[{}] hurt tick={} hp {} -> {}", PerfectBlockMod.MOD_ID, player.tickCount, before,
                player.getHealth());
    }
}
