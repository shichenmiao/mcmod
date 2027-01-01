package com.example.isekai_life.skill;

import com.example.isekai_life.berserker.BerserkerHandler;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.glyph.GlyphHandler;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.SyncSkillTreePacket;
import com.example.isekai_life.oath.BloodOath;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Set;

/**
 * 技能树的服务端入口：校验 → 落库 → 让效果立刻生效 → 同步回客户端。
 *
 * <p>规则判定全部在 {@link SkillTreeRules}（纯函数，可被 selfCheck 跑），这里只做三件 MC 侧的事：
 * 取数据、写数据、把结果说给玩家听。</p>
 *
 * <h2>为什么学完要立刻 {@code reapplySkills}</h2>
 * 学了「铁皮」之后池上限要 ×1.10。如果只改数据不重算，玩家要等下一次护甲采样（10 tick）才看到
 * 上限变化——而技能树界面就开在脸上，这 0.5 秒的「点了没反应」足够让人再点一次。
 */
public final class SkillTreeHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/skill");

    private SkillTreeHandler() {
    }

    /** 处理一次学习请求。所有失败路径都「只提示、不改状态」。 */
    public static void requestLearn(ServerPlayer player, String nodeId) {
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);

        SkillNode node = SkillNode.byId(nodeId);
        BloodOath oath = PlayerData.getOath(player);
        Set<String> learned = SkillTreeData.learned(player);
        int points = SkillTreeData.points(player);

        // P3-2：先把玩家手里的 Boss 印记喂给规则层。门禁没生效时这份集合被完全忽略
        // （SkillUnlockRequirement.isUnlocked 的第一句就是「门禁关 → 放行」）。
        Set<String> marks = BossProgressionHandler.getUnlockedMarks(player);
        SkillTreeRules.Check check = SkillTreeRules.canLearn(node, oath, learned, points, marks);

        // 缺印记 → 先试着用「职业秘典」顶一次：背包里有对应职业秘典（或万能秘典）就消耗一本、
        // 写入印记，然后<b>重读印记重判</b>，而不是直接把结果改成「通过」。
        //
        // 为什么要重判：tryConsumeCodexForNode 的放行条件与 canLearn 的门禁条件必须始终是同一份
        // 判定（都走 SkillUnlockRequirement）。在这里「假定通过」等于手写第二份口径，
        // 将来谁改了映射表就会分叉成「书被吃了但技能还是学不了」。
        if (check.failure() == SkillTreeRules.Failure.BOSS_GATE_LOCKED
                && BossProgressionHandler.tryConsumeCodexForNode(player, node)) {
            marks = BossProgressionHandler.getUnlockedMarks(player);
            check = SkillTreeRules.canLearn(node, oath, learned, points, marks);
            LOGGER.info("[skill] player={} 用职业秘典顶替 Boss 印记 node={}",
                    player.getGameProfile().getName(), node == null ? "<null>" : node.id());
        }

        if (!check.ok()) {
            player.displayClientMessage(failureMessage(check, node, points), true);
            return;
        }
        if (!SkillTreeData.learn(player, node)) {
            return;
        }

        // 效果立刻生效：池上限倍率变了要马上重算，否则界面上的数字会滞后半秒
        if (node == SkillNode.BEAST_PACT) BeastStableHandler.sync(player);
        reapplyEffects(player);
        sync(player);
        player.displayClientMessage(
                Component.translatable("isekai.message.skill_learned", node.displayName()), true);

        LOGGER.info("[skill] player={} learned={} remaining={}",
                player.getGameProfile().getName(), node.id(), SkillTreeData.points(player));
    }

    /** 把技能树状态推给本人。登录、重生、学习、命令调点数后都要调。 */
    public static void sync(ServerPlayer player) {
        // 印记与节点同包下发：界面上「封印中」这个显示态需要两者在同一帧对齐，
        // 拆包会出现「先到新印记、后到旧节点」的中间帧，闪一次错误的封印态。
        NetworkHandler.sendToPlayer(player, new SyncSkillTreePacket(
                new ArrayList<>(SkillTreeData.learned(player)),
                SkillTreeData.points(player),
                new ArrayList<>(BossProgressionHandler.getUnlockedMarks(player))));
    }

    /**
     * 技能变化后重算所有职业的效果。
     *
     * <p>各 handler 自己判断「我是不是当前职业 / 有没有学我的节点」，不是的话会把修饰器清干净——
     * 所以这里无脑全部调一遍，比在调用点按职业分支更不容易漏（换职业时也正好靠它清理上一职业的残留）。</p>
     */
    public static void guildReset(ServerPlayer p) {
        int points=SkillTreeData.resetTree(p);
        reapplyEffects(p);
        sync(p);
        p.sendSystemMessage(Component.literal("演武场已返还 "+points+" 技能点"));
    }

    private static void reapplyEffects(ServerPlayer player) {
        BeastStableHandler.stashIfIneligible(player);
        BerserkerHandler.reapplySkills(player);
        AssassinHandler.reapplySkills(player);
        RangerHandler.reapplySkills(player);
        if (!RangerTrapHandler.isTrapRanger(player)) RangerTrapHandler.clearAndSync(player);
        PriestHandler.reapplySkills(player);
        SwordsmanHandler.reapplySkills(player);
        // 魔法师：它没有「生效中的属性修饰器」，但有一份要主动推给新生魔艺法术书的状态——
        // 定位魔符的解锁与否。学/忘 magician_glyph_locate 时必须当场重算，
        // 否则法术书里的魔符要等下次登录才出现（或该消失的没消失）。
        GlyphHandler.reapplySkills(player);
    }

    /**
     * 处理一次遗忘请求。
     *
     * <p>级联范围由 {@link SkillTreeRules#forgetPlan} 决定（只沿前置连线往下走），
     * 退还点数按实际被移除的节点逐个累加。忘完立刻 {@code reapplySkills}：
     * 形态可能从 {@code ARMOR_TO_POOL}/{@code BLOOD_DEMON} 掉回 {@code NONE}，
     * 护甲修饰器、池上限、回填系数都要当场还原，不能等下一个 tick。</p>
     */
    public static void requestForget(ServerPlayer player, String nodeId) {
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);

        SkillNode node = SkillNode.byId(nodeId);
        Set<String> learned = SkillTreeData.learned(player);
        SkillTreeRules.ForgetPlan plan = SkillTreeRules.forgetPlan(node, learned);

        if (plan.isEmpty()) {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.skill_forget_not_learned",
                    node == null ? Component.empty() : node.displayName()), true);
            return;
        }

        int refund = SkillTreeData.forgetNodes(player, plan.nodes());
        reapplyEffects(player);
        sync(player);

        if (plan.nodes().size() == 1) {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.skill_forgotten", node.displayName(), refund), true);
        } else {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.skill_forgotten_cascade",
                    node.displayName(), plan.nodes().size() - 1, refund), true);
        }

        LOGGER.info("[skill] player={} forgot={} cascade={} refund={}",
                player.getGameProfile().getName(), node.id(), plan.nodes().size() - 1, refund);
    }

    /** 把 {@link SkillTreeRules.Failure} 翻成一句玩家能读懂的话。 */
    private static Component failureMessage(SkillTreeRules.Check check, SkillNode node, int points) {
        SkillNode other = check.other();
        return switch (check.failure()) {
            case WRONG_JOB -> Component.translatable("isekai.message.skill_wrong_job",
                    node == null ? Component.translatable("isekai.oath.none") : node.displayName());
            case ALREADY_LEARNED -> Component.translatable("isekai.message.skill_already",
                    node.displayName());
            case MISSING_PREREQUISITE -> {
                // 「二选一」前置（极限切割：死兆 或 灾兆群袭）要说清是哪一个都能满足，
                // 只显示 requiredId 会让选了另一条分支的玩家以为「必须先学死兆」。
                if (node != null && node.hasAlternatePrerequisite()) {
                    SkillNode alternate = node.alternateRequired();
                    yield Component.translatable("isekai.message.skill_missing_any",
                            node.displayName(),
                            other == null ? Component.empty() : other.displayName(),
                            alternate == null ? Component.empty() : alternate.displayName());
                }
                yield Component.translatable("isekai.message.skill_missing",
                        other == null ? Component.empty() : other.displayName());
            }
            case EXCLUSIVE_CONFLICT -> Component.translatable("isekai.message.skill_exclusive",
                    node.displayName(), other == null ? Component.empty() : other.displayName());
            case NOT_ENOUGH_POINTS -> Component.translatable("isekai.message.skill_points",
                    node == null ? 0 : node.cost(), points);
            case BOSS_GATE_LOCKED -> Component.translatable("isekai.message.skill_boss_locked",
                    node == null ? Component.empty() : node.displayName());
            default -> Component.translatable("isekai.message.unknown_action");
        };
    }
}
