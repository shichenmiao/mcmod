package com.example.isekai_life.compat;

import com.example.isekai_life.entity.boss.AbstractSinBossEntity;
import com.example.isekai_life.entity.boss.ai.BossCombatHookRegistry;
import com.example.isekai_life.skill.AssassinHandler;
import com.hm.efperfectblock.PerfectActionEvent;
import com.hm.efperfectblock.PerfectActionType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/**
 * 「完美格挡组」（efperfectblock）的公开事件监听器。
 *
 * <h2>为什么从反射改成事件</h2>
 * 1.0.0 时代那个模组没有任何对外 API，我们只能反射它内部的
 * {@code PerfectBlockHandler.STATES[uuid].lastFeedbackTick}。1.3.0 重构后：
 * <ul>
 *   <li>那个字段改名为 {@code firedStartTick} 且语义变了（是「已评价的姿态起点 tick」，不是「上次反馈的 tick」），
 *       反射桥当场失效；</li>
 *   <li>新增了公开事件 {@link PerfectActionEvent} 与 {@link PerfectActionType#PERFECT_DODGE} —— 官方给了入口。</li>
 * </ul>
 * 所以这里改成老老实实订阅事件，不再碰任何内部字段。
 *
 * <h2>为什么不在类上加 {@code @Mod.EventBusSubscriber}</h2>
 * 那样 Forge 会在启动时扫描这个类的方法签名，而 {@code PerfectActionEvent} 来自另一个模组——
 * 没装那个模组时扫描就会 {@code NoClassDefFoundError} 把游戏带崩。
 * 所以注册是手动的、并且由调用方先判 {@code ModList.isLoaded("efperfectblock")}，
 * 保证「没装就完全不加载这个类」。
 */
public final class PerfectBlockListener {

    private PerfectBlockListener() {
    }

    /** 由 {@code IsekaiLife} 在确认模组存在后调用（只注册一次）。 */
    public static void register() {
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(PerfectBlockListener.class);
    }

    /**
     * 完美动作的统一入口。
     *
     * <p>两个用途，互不干扰：</p>
     * <ul>
     *   <li><b>完美闪避 → 暗影天性机会</b>：只订阅闪避、不碰完美格挡。刺客的可用武器只有单持 /
     *       双持匕首，而匕首不能格挡，所以刺客路径上只会出现完美闪避。</li>
     *   <li><b>完美格挡 / 完美闪避 → 极限切割的「完美招架」</b>：两种类型都转发，但只有玩家正在
     *       一次显形处决的 0.7 秒窗口里才会有作用（不在窗口里时 {@code onPerfectParry} 直接返回）。
     *       判定本身仍然由这个模组做，我们只读事件。</li>
     * </ul>
     *
     * <p>不取消事件、不改 {@code feedbackEnabled}：那个模组自己的音效与屏幕提示保持原样，
     * 我们只是「旁听」并决定要不要给刺客发机会 / 升级处决判定。</p>
     */
    @SubscribeEvent
    public static void onPerfectAction(PerfectActionEvent event) {
        {
            var p=event.getPlayer();
            com.example.isekai_life.curios.sins.BewitchingVenomHandler.activate(p);
            if (event.getType()==PerfectActionType.PERFECT_BLOCK) {
                com.example.isekai_life.curios.sins.CrownOfPermafrostHandler.parry(p);
                p.getPersistentData().putLong("isekai:ore_parry",p.level().getGameTime()+5);
            }
        }
        if (event.getType() == PerfectActionType.PERFECT_DODGE) {
            AssassinHandler.onPerfectDodge(event.getPlayer(), event.getElapsedTicks());
            // 游侠：完美闪避 → 极限流派升到 2 倍增伤 / 迅捷流派多留 2 支箭。
            // 这里不判武器：弓类（P1nero 的墨提斯、匠魂长弓）与近战走的是同一个 DodgeSkill，
            // 武器差异只在「额外箭」那一步用得上（见 RangerHandler.onArrowLoose）。
            com.example.isekai_life.skill.RangerHandler.onPerfectDodge(event.getPlayer());
        }
        // 剑士（P2-1）：完美格挡 → 剑势流的「完美招架」结算（叠剑势 / 精准拆招窗口 /
        // 剑心澄明缩 CD / 压迫优势回血）。只在已经确认装了 efperfectblock 时才会加载本类，
        // 所以这里直接引用 SwordsmanHandler 不会引入新的可选依赖。
        // 完美闪避不转发：闪避没挡下任何东西，不给「拆招」窗口。
        if (event.getType() == PerfectActionType.PERFECT_BLOCK) {
            com.example.isekai_life.enchanting.RunicEvents.block(event.getPlayer());
            com.example.isekai_life.skill.SwordsmanHandler.onPerfectParry(event.getPlayer(), true);
        }
        // 极限切割：完美格挡与完美闪避都算「完美招架」信号。
        // 不在显形处决窗口内时它什么也不做（不消耗、不改任何状态）。
        AssassinHandler.onPerfectParry(event.getPlayer(), event.getElapsedTicks(),
                event.getType() == PerfectActionType.PERFECT_BLOCK);
        com.example.isekai_life.skill.AssassinComboHandler.onPerfectAction(event.getPlayer(), event.getType() == PerfectActionType.PERFECT_BLOCK);

        // 大罪 Boss 完美招架：完美格挡发生时，转发给 16 格内存活的大罪 Boss（优先当前以该玩家为目标且最近者）。
        if (event.getType() == PerfectActionType.PERFECT_BLOCK && event.getPlayer() != null) {
            ServerPlayer sp = event.getPlayer();
            AbstractSinBossEntity bestBoss = null;
            boolean bestTargetingPlayer = false;
            double bestDistanceSqr = Double.MAX_VALUE;
            for (AbstractSinBossEntity boss : sp.level().getEntitiesOfClass(
                    AbstractSinBossEntity.class,
                    sp.getBoundingBox().inflate(16.0D),
                    candidate -> candidate != null && candidate.isAlive() && !candidate.isDeadOrDying())) {
                double distanceSqr = boss.distanceToSqr(sp);
                if (distanceSqr > 16.0D * 16.0D) {
                    continue;
                }
                boolean targetingPlayer = boss.getTarget() == sp;
                if (bestBoss == null
                        || (targetingPlayer && !bestTargetingPlayer)
                        || (targetingPlayer == bestTargetingPlayer && distanceSqr < bestDistanceSqr)) {
                    bestBoss = boss;
                    bestTargetingPlayer = targetingPlayer;
                    bestDistanceSqr = distanceSqr;
                }
            }
            if (bestBoss != null) {
                BossCombatHookRegistry.dispatchParry(sp, bestBoss, BossCombatHookRegistry.ParryType.PERFECT_PARRY);
            }
        }
    }
}
