package com.example.isekai_life.skill;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.entity.ThrownDagger;
import com.example.isekai_life.network.ExtremeSlashWindowPacket;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.SyncAssassinStealthPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.AssassinRules.ExtremeSlashOutcome;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 刺客「暗杀专家」的全部运行时逻辑（服务端权威）。
 *
 * 常驻影子形态与暗影天性任一开启即隐身。进入时及每 tick 清除锁定并维护原版效果，
 * 新锁定由 LivingVisibilityMixin 和 onChangeTarget 拦截。潜行只影响移速。
 *
 * <h2>处决</h2>
 * <b>影子形态开着</b> + 右键实体 + 在目标背后 120° 锥形内 + 水平距离 ≤3 格 → 触发：
 * <ul>
 *   <li>普通生物：把整套交给「史诗战斗：重生」的 {@code Execute#executeTarget}
 *       （它自己播 {@code *_EXECUTE} / {@code *_EXECUTED} 并结算伤害），
 *       1 秒（{@link AssassinRules#EXECUTION_FALLBACK_TICKS}）后目标还活着就补刀；
 *       没装重生时退回<b>原地挥击 + 暴击音 + 血粒子</b> + 致命伤害；</li>
 *   <li>boss（末影龙 / 凋灵 / 最大生命 ≥100）：不处决，改为「攻击力 ×3」的伤害；
 *       <b>0.5.12 起先播玩家侧的处决动作</b>（{@link EpicFightBridge#playPlayerExecutionAnimation}），
 *       不再只有数字没有动作。boss 不播 {@code *_EXECUTED}：它多半不是 EF 的 biped 骨架。</li>
 * </ul>
 *
 * <p>⚠ boss 分支的动画是「只给玩家播」，不要顺手改成 {@code playExecutionAnimation(player, target)}：
 * 那会给末影龙/凋灵/整合包 boss 套一个「被匕首处决」的姿态，穿模且语义是假的。</p>
 *
 * <p>所有判定都走 {@link AssassinRules}（纯逻辑）。客户端不参与判定，改包最多收到一条拒绝消息。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class AssassinHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/assassin");

    /** 隐身的刷新间隔与持续时长（tick）：1 秒刷一次、给 3 秒余量，避免每 tick 刷效果。 */
    private static final int INVISIBILITY_REFRESH = 20;
    private static final int INVISIBILITY_DURATION = 60;

    /** 提示节流：uuid → 上次提示的游戏刻。 */
    private static final Map<UUID, Long> LAST_NOTIFY = new HashMap<>();

    /** 上次处决的游戏刻（去重：Forge 对一次右键会派发两次 EntityInteract）。 */
    private static final Map<UUID, Long> LAST_EXECUTION = new HashMap<>();

    /** 交给「史诗战斗：重生」之后的兜底：uuid(玩家) → 目标 + 到期刻。见 {@link #tickPendingFinish}。 */
    private static final Map<UUID, PendingFinish> PENDING_FINISH = new HashMap<>();

    /**
     * 瞬影杀击杀分支改投飞刀后的「真死验证」：uuid(玩家) → (目标 id, 截止刻)。
     *
     * <p>击杀分支过去用 {@code isLethal} 预判就刷新冷却；改投飞刀后伤害由飞刀在 1–4 tick 后结算，
     * 预判不再等于事实，所以等目标真的死了才刷新冷却（见 {@link #tickBlinkKillWatch}）。</p>
     */
    private static final Map<UUID, BlinkKillWatch> BLINK_KILL_WATCH = new HashMap<>();

    /** 一次待验证的瞬影杀击杀（飞刀打出后，等目标死亡）。 */
    private record BlinkKillWatch(int targetEntityId, long expireTick) {
    }

    /** 一次待兜底的处决（重生接了但可能没生效）。{@code keepStealth} = 补刀时也要保住隐身。 */
    private record PendingFinish(int targetEntityId, long expireTick, boolean keepStealth) {
    }

    /**
     * 瞬影杀击杀后「延后 1 tick 再交重生处决」的预约。
     *
     * <p>为什么不在同一 tick 调：瞬影杀先 {@code teleportTo} 到目标背后，紧接着调重生的处决，
     * EF 侧还在处理这次位置同步，动画会被打断——真机上表现就是「传送到背后、砍了一刀、
     * 没有处决动作」。隔 1 tick 再调，位置同步已经完成，重生的 *_execute 动画就能正常播。</p>
     */
    private record PendingBlinkExecute(int targetEntityId, long dueTick, long expireTick, boolean kneelStarted) {
    }

    private static final Map<UUID, PendingBlinkExecute> PENDING_BLINK_EXEC = new HashMap<>();

    private AssassinHandler() {
    }

    /** 这名玩家此刻是否拥有「暗杀专家」的全部效果（刻印刺客 + 学过节点）。 */
    public static boolean isExpert(ServerPlayer player) {
        return PlayerData.getOath(player) == BloodOath.ASSASSIN
                && SkillEffects.hasAssassinationExpert(SkillTreeData.learned(player));
    }

    /**
     * 刺客技能此刻是否<b>可用</b> = 学过暗杀专家 + 当前武器满足刺客要求。
     *
     * <p>这是「武器/技能可用性」的统一入口：tick、侧键、右键处决三处都只问它，
     * 不在各处各写一份武器判断。武器要求见 {@link com.example.isekai_life.compat.AssassinArms}：
     * 主手匕首、副手空或匕首（单持 / 双持匕首），其余组合一律不可用。</p>
     *
     * <p>没装 EF 或反射失败时 {@code AssassinArms} 会返回 true（不限制），
     * 所以这里不会因为探测失败把职业锁死。</p>
     */
    public static boolean isSkillUsable(ServerPlayer player) {
        return isExpert(player) && com.example.isekai_life.compat.AssassinArms.isAllowed(player);
    }

    // ------------------------------------------------------------------
    // 完美格挡组（efperfectblock 1.3.0）的公开事件
    // ------------------------------------------------------------------

    /**
     * 完美闪避 → 攒一次「暗影天性」机会。
     *
     * <p>为什么只认闪避：刺客的可用武器只有单持 / 双持匕首，而匕首不能格挡——
     * 所以刺客路径上根本走不到完美格挡。完美格挡的事件我们不订阅，
     * 非刺客 / 非匕首玩家的完美格挡保持那个模组的原样（不取消、不改反馈、不加机会）。</p>
     *
     * <p>筛选口径（任一不满足就<b>完全不管</b>，那个模组自己的音效与提示照旧）：</p>
     * <ol>
     *   <li>必须是刺客且学过「暗影天性」；</li>
     *   <li>武器必须满足刺客要求（{@link com.example.isekai_life.compat.AssassinArms}）——
     *       手里不是匕首时技能本身不可用，自然也不发机会。</li>
     * </ol>
     */
    public static void onPerfectDodge(ServerPlayer player, int elapsedTicks) {
        if (!AssassinRules.perfectActionCounts(true)) {
            return;   // 单一口径：只有闪避算机会（见 perfectActionCounts 的注释）
        }
        if (!isExpert(player)) {
            return;   // 没刻印刺客 / 没学暗杀专家：与我们无关，保持那个模组的原样
        }
        if (!hasShadowInstinct(player)) {
            // 不静默：真机上「闪避了但没机会」十有八九就是天赋还没点
            LOGGER.info("[assassin] 完美闪避但未学「暗影天性」，不发机会 player={}",
                    player.getGameProfile().getName());
            return;
        }
        if (!com.example.isekai_life.compat.AssassinArms.isAllowed(player)) {
            LOGGER.info("[assassin] 完美闪避但武器不符刺客要求，不发机会 player={} arms={}",
                    player.getGameProfile().getName(),
                    com.example.isekai_life.compat.AssassinArms.statusLine());
            return;
        }
        grantInstinctCharge(player);
        LOGGER.info("[assassin] 完美闪避 → 暗影天性机会 player={} elapsed={}t",
                player.getGameProfile().getName(), elapsedTicks);
    }

    // ------------------------------------------------------------------
    // 每 tick
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || player.isSpectator()) {
            return;
        }
        // 交给重生的处决若没生效（它内部有前置条件），到点补刀
        tickPendingBlinkExecute(player);
        tickPendingFinish(player);
        releaseDeadOmen(player);
        tickBlinkKillWatch(player);
        if (!player.isAlive()) {
            PENDING_FINISH.remove(player.getUUID());
            BLINK_KILL_WATCH.remove(player.getUUID());
            // 显形处决是「动作开始 → 1.5 秒后结算」的异步流程，死亡时直接作废
            EXTREME_SLASHES.remove(player.getUUID());
            return;
        }
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);

        // ---- 完美动作 → 攒一次「暗影天性」机会 ----
        // 0.5.5 起由「完美格挡组」的公开事件驱动（PerfectBlockListener → onPerfectDodge），
        // 只认完美闪避：刺客只能用匕首，匕首不能格挡。不再每 tick 轮询它的内部字段
        // （那个字段在 1.3.0 重构后改名了，反射桥已失效）。

        // 技能是否可用 = 学过暗杀专家 + 当前武器满足刺客要求（单持匕首 / 双持匕首）
        if (!isSkillUsable(player)) {
            // 没学 / 换职业 / 遗忘 / 武器不符：把三条修饰器与隐身全部摘干净，并把影子形态关掉
            // （不关的话，玩家重新学会技能的那一瞬间会「突然又隐身」，看起来像 bug）
            if (isStealthActive(player)) {
                transitionStealth(player, false, false);
                notifyThrottled(player, "isekai.message.assassin_wrong_weapon");
            }
            AssassinAttributes.removeArmor(player);
            AssassinAttributes.removeSneakSpeed(player);
            EXTREME_SLASHES.remove(player.getUUID());
            return;
        }

        AssassinAttributes.applyArmorEfficiency(player, SkillEffects.ASSASSIN_ARMOR_EFFICIENCY);

        // ---- 极限切割：显形处决的 0.7 秒窗口与 1.5 秒后结算 ----
        // 必须放在下面「显形 → return」之前：这个技能的一生都在显形状态里。
        tickExtremeSlash(player);

        // ---- 隐身激活条件 = 影子形态（常驻开关） 或 暗影天性（一次，出手即破） ----
        if (!isStealthActive(player)) {
            AssassinAttributes.removeSneakSpeed(player);
            return;
        }

        if (player.isShiftKeyDown()) {
            AssassinAttributes.applySneakSpeed(player, SkillEffects.ASSASSIN_SNEAK_SPEED_BONUS);
        } else {
            AssassinAttributes.removeSneakSpeed(player);
        }

        // ---- 0.5.2：不再「被锁定就破影」----
        // 源头已经处理：LivingVisibilityMixin 把可见度归零 + LivingChangeTargetEvent 阻断设目标。
        // 这里只做兜底清理——有些模组会直接 mob.setTarget(...) 绕过事件，
        // 我们每 tick 把零星目标清掉，但<b>不</b>因为「发现有目标」就判定失败。
        maintainStealth(player);
    }

    /** 这名玩家是否学过「暗影天性」（刺客的第二天赋）。 */
    public static boolean hasShadowInstinct(ServerPlayer player) {
        return SkillTreeData.has(player, SkillNode.SHADOW_INSTINCT);
    }

    /**
     * 发放一次「暗影天性」机会（完美闪避触发）。
     *
     * <p>上限 {@link AssassinRules#INSTINCT_MAX_CHARGES}（=1），不叠加；已经有次数时直接返回，
     * 避免每次闪避都刷屏。</p>
     */
    private static void grantInstinctCharge(ServerPlayer player) {
        int before = PlayerData.getShadowCharges(player);
        if (before >= AssassinRules.INSTINCT_MAX_CHARGES) {
            return;   // 已经满格：不叠加，也不刷提示
        }
        PlayerData.setShadowCharges(player, AssassinRules.INSTINCT_MAX_CHARGES);
        player.displayClientMessage(Component.translatable("isekai.message.shadow_instinct_ready"), true);
        LOGGER.info("[assassin] 完美闪避 → 获得暗影天性机会 player={} charges={}->{}",
                player.getGameProfile().getName(), before, AssassinRules.INSTINCT_MAX_CHARGES);
    }

    /**
     * 鼠标侧键：切换影子形态 / 使用暗影天性（{@code ToggleShadowPacket} → 这里）。
     *
     * <h2>优先级（0.5.2 重定，互不覆盖）</h2>
     * 由 {@link AssassinRules#resolveShadowKey(boolean, int)} 决定，三条互斥：
     * <ol>
     *   <li><b>常驻影子形态开着</b> → 只关掉它，<b>不消耗</b>暗影天性次数
     *       （这就是「影子状态期间禁用侧键隐身」：侧键只能退出，不能再叠一次隐身）；</li>
     *   <li>形态关着、手里有次数 → 消耗 1 次，进入限时隐身；</li>
     *   <li>都没 → 打开常驻影子形态。</li>
     * </ol>
     *
     * <p>没学会技能就拒绝并给一行提示，不静默失败——玩家按了半天没反应最容易判成 bug。</p>
     *
     * <p>按键、技能与破影统一通过 transitionStealth 提交状态。</p>
     */
    public static void toggleShadowForm(ServerPlayer player) {
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        if (!isSkillUsable(player)) {
            // 分清是「没学」还是「武器不对」，两种拒绝给不同提示
            player.displayClientMessage(Component.translatable(
                    isExpert(player) ? "isekai.message.assassin_wrong_weapon"
                            : "isekai.message.assassin_shadow_denied"), true);
            return;
        }

        boolean shadowForm = PlayerData.isShadowForm(player);
        // 次数要按「有没有这个天赋」折算：遗忘「暗影天性」后退还技能点，残留的次数不该还能用
        int storedCharges = PlayerData.getShadowCharges(player);
        int charges = AssassinRules.effectiveCharges(hasShadowInstinct(player), storedCharges);
        if (charges != storedCharges) {
            PlayerData.setShadowCharges(player, charges);   // 天赋已遗忘：把残留次数作废
            LOGGER.info("[assassin] 天赋已遗忘，作废残留的暗影天性次数 player={} {}->0",
                    player.getGameProfile().getName(), storedCharges);
        }
        boolean inCombat = anyMobTargeting(player);

        switch (AssassinRules.resolveShadowKey(shadowForm, charges, inCombat)) {
            case CLOSE_SHADOW -> {
                // 影子形态中：侧键只负责退出，次数一动不动
                transitionStealth(player, false, PlayerData.isInstinctActive(player));
                player.displayClientMessage(Component.translatable("isekai.message.assassin_shadow_off"), true);
                LOGGER.info("[assassin] 侧键：关闭影子形态 player={} charges={} 未消耗",
                        player.getGameProfile().getName(), charges);
            }
            case USE_INSTINCT -> {
                PlayerData.setShadowCharges(player, charges - 1);
                transitionStealth(player, false, true);
                player.displayClientMessage(Component.translatable("isekai.message.shadow_instinct_used"), true);
                LOGGER.info("[assassin] 暗影天性发动 player={} charges={}->{} 一次隐身 出手即破",
                        player.getGameProfile().getName(), charges, charges - 1);
            }
            case DENY_IN_COMBAT -> {
                // 战斗中不能现开常驻形态：这正是「暗影天性」存在的理由。
                // ⚠ 没学天赋时别再说「战斗中」——那会把玩家引到错误方向（他去打怪也永远开不了），
                //   真机就遇到过：任务栏提示「战斗中无法进入」，其实是「暗影天性」还没点。
                boolean instinctLearned = hasShadowInstinct(player);
                player.displayClientMessage(Component.translatable(instinctLearned
                        ? "isekai.message.assassin_shadow_denied_combat"
                        : "isekai.message.shadow_instinct_not_learned"), true);
                LOGGER.info("[assassin] 侧键被拒 player={} charges=0 inCombat=true instinctLearned={}",
                        player.getGameProfile().getName(), instinctLearned);
            }
            case OPEN_SHADOW -> {
                transitionStealth(player, true, PlayerData.isInstinctActive(player));
                player.displayClientMessage(Component.translatable("isekai.message.assassin_shadow_on"), true);
                LOGGER.info("[assassin] 侧键：开启影子形态 player={}", player.getGameProfile().getName());
            }
        }
    }

    // ------------------------------------------------------------------
    // 右键处决
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || player.isSpectator()) {
            return;
        }
        if (!(event.getTarget() instanceof LivingEntity target) || target == player) {
            return;
        }
        // 技能可用（刺客 + 匕首）。不可用时静默——非刺客玩家右键本来就不该被我们插话。
        if (!isSkillUsable(player)) {
            return;
        }
        // Forge 对一次右键会派发两次 EntityInteract：第一次处决成功并破影（出手即暴露），
        // 第二次就会落到「没隐身」分支。这里按处决去重窗口提前吞掉第二次，
        // 免得任何后续分支（提示/交互）被重复派发误触。
        Long lastExecution = LAST_EXECUTION.get(player.getUUID());
        if (lastExecution != null
                && AssassinRules.isDuplicateExecution(player.level().getGameTime(), lastExecution)) {
            return;
        }
        // 处决只在「隐身中」可用（常驻影子形态 或 暗影天性那一次，都是同一套隐身实现）。
        // 蹲着右键不再触发——那是误触的主要来源：潜行是走位常态、右键又是交易/喂食/开箱的通用动作。
        // ⚠ 0.5.23：这里**不再提示**「需要影子形态」。原因是处决成功会立刻破影，
        //   同一次右键的第二次派发必然处于「没隐身」状态——那条提示 100% 会误报。
        //
        // 0.5.25：显形处决改由「鼠标侧键4 + 右键」组合键触发（ExtremeSlashPacket → extremeSlashByKey）。
        // 显形状态下的一次普通右键恢复成纯交互（开箱 / 喂食 / 交易），不再直接处决——
        // 否则「右键」在显形刺客手里又变成一个高风险的处决键，和 0.4.0 修掉的问题同形。
        if (!isStealthActive(player)) {
            return;
        }
        // 友善单位右键 = 普通交互（村民交易、给宠物喂食照常）。
        // 0.5.15 起「宠物、队友这种友善单位」不接受处决/飞刀伤害，见 AssassinRules.isCalamityVictim。
        if (isFriendlyTarget(target, player)) {
            return;
        }
        if (!canExecute(player, target)) {
            // 隐身了但站位不对：同样给一次提示，否则「右键没反应」还是难查
            notifyHint(player, "isekai.message.calamity_hint_position");
            return;
        }
        // 拦掉默认交互（村民交易、给动物喂食…），右键在刺客手里是处决键
        event.setCanceled(true);
        performExecution(player, target);
    }

    /**
     * 给「右键没反应」一个解释，带节流（{@link AssassinRules#NOTIFY_INTERVAL_TICKS}）。
     *
     * <p>只在「刺客 + 学了灾兆群袭」时调用——其他人右键实体是正常交互，不该被我们提示。</p>
     */
    private static void notifyHint(ServerPlayer player, String translationKey) {
        if (!SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player))) {
            return;
        }
        long now = player.level().getGameTime();
        Long last = LAST_NOTIFY.get(player.getUUID());
        if (last != null && now - last < AssassinRules.NOTIFY_INTERVAL_TICKS) {
            return;
        }
        LAST_NOTIFY.put(player.getUUID(), now);
        player.displayClientMessage(Component.translatable(translationKey), true);
        LOGGER.info("[assassin] 处决提示 player={} key={}", player.getGameProfile().getName(), translationKey);
    }

    /**
     * 这个单位算不算「友善」：处决 / 瞬影杀 / 飞刀群袭 三条路径都不该伤到它。
     *
     * <p>判据交给 {@link AssassinRules#isCalamityVictim}（纯函数、selfCheck 钉住），
     * 这里只负责把「玩家 / 有主生物 / 敌对」三个事实读出来：</p>
     * <ul>
     *   <li>玩家（含队友）→ 友善；</li>
     *   <li>有主人 UUID 的生物（狼/猫/马/鹦鹉……）→ 友善；</li>
     *   <li>不是 {@code Enemy} 标记、也不是 {@code MobCategory.MONSTER}（动物/村民/水生/环境生物）→ 友善。</li>
     * </ul>
     */
    private static boolean isFriendlyTarget(LivingEntity candidate, ServerPlayer player) {
        boolean self = candidate == player;
        boolean otherPlayer = candidate instanceof Player;
        boolean owned = candidate instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null;
        boolean hostile = candidate instanceof Enemy
                || candidate.getType().getCategory() == MobCategory.MONSTER;
        return !AssassinRules.isCalamityVictim(self, otherPlayer, owned, hostile);
    }

    /** 身后判定：位置 + 目标视线，全部走 {@link AssassinRules}（客户端/服务端同一份口径）。 */
    public static boolean canExecute(Player player, LivingEntity target) {
        double dx = player.getX() - target.getX();
        double dz = player.getZ() - target.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        Vec3 look = target.getLookAngle();
        return AssassinRules.isBehind(dx, dz, look.x, look.z, distance);
    }

    // ------------------------------------------------------------------
    // 极限切割（第七天赋，0.5.24）：显形状态下的半额处决 + 0.7 秒招架窗口
    // ------------------------------------------------------------------

    /**
     * 一次正在进行的显形处决。
     *
     * <p>做成可变对象而不是 record：判定结果会在 0.7 秒窗口内被「窗口内被攻击 / 完美事件」逐步升级
     * （HALF → PARRY → PERFECT），而且只升不降。用不可变 record 每次都替换会多出一堆
     * 「拿旧的还是新的」的分支。</p>
     */
    private static final class ExtremeSlash {
        private final int targetEntityId;
        /** 处决动作开始的游戏刻：所有窗口 / 结算都相对它算。 */
        private final long startTick;
        /** 结算伤害的游戏刻（动画结束之后）。 */
        private final long settleTick;

        private ExtremeSlashOutcome outcome = ExtremeSlashOutcome.HALF;
        /** 窗口内收到的「被攻击」次数（诊断用：结算日志里打出来，一眼看出 0.7 秒内到底有没有挨打）。 */
        private int hits;
        private boolean settled;

        private ExtremeSlash(int targetEntityId, long startTick, long settleTick) {
            this.targetEntityId = targetEntityId;
            this.startTick = startTick;
            this.settleTick = settleTick;
        }
    }

    /** 玩家 → 他正在进行的那一次显形处决。离线/死亡时由 tick 与生命周期清掉。 */
    private static final Map<UUID, ExtremeSlash> EXTREME_SLASHES = new HashMap<>();

    /** 这名玩家是否学过「极限切割」。 */
    public static boolean hasExtremeSlash(ServerPlayer player) {
        return SkillTreeData.has(player, SkillNode.EXTREME_SLASH);
    }

    /**
     * 「鼠标侧键4 + 右键」组合键的极限切割入口（服务端权威）。
     *
     * <p>与右键处决（{@code performExecution}）的区别：这条路径不经过 {@code EntityInteract}——
     * 客户端在按键阶段就把这次右键取消了（见 {@code ClientForgeEvents#onInteractionKey}），
     * 只发一个空包过来。目标由服务端用<b>准星锥形</b>选（与瞬影杀 {@code selectBlinkTarget} 同一套：
     * 16 格、±60°、有视线、非友善），<b>不要求背后、也不要求贴身</b>——用户口径是「直接播放处决动画」，
     * 不要「必须在身后」这类限制；站位/朝向的判定在这里不存在。</p>
     *
     * <p>拒绝分支：未学 / 当前隐身（技能是显形限定）/ 冷却 / 准星没有目标。
     * 冷却给提示；未学与隐身静默（客户端已经按同一份组合键口径筛过，走到这里是状态不同步）。</p>
     */
    public static void extremeSlashByKey(ServerPlayer player) {
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        if (!isSkillUsable(player)) {
            return;   // 非刺客 / 武器不符：静默，不打扰
        }
        // 已经有一次处决在播：这一次按键是「窗口内招架」，不是重新发动。
        // 必须放在最前面——发动时已经进了 10 秒冷却，走后面的冷却分支会把招架请求当场吃掉
        // （这正是真机两次处决全 HALF 时看不到任何招架日志的原因之一）。
        if (tryExtremeSlashParry(player)) {
            return;
        }
        long now = player.level().getGameTime();
        switch (AssassinRules.extremeSlashDenial(hasExtremeSlash(player), isStealthActive(player),
                PlayerData.getExtremeSlashReady(player), now)) {
            case NOT_LEARNED -> {
                LOGGER.info("[assassin] 极限切割键位被拒：未学节点 player={}",
                        player.getGameProfile().getName());
                return;
            }
            case NOT_VISIBLE -> {
                LOGGER.info("[assassin] 极限切割键位被拒：当前在影子状态（显形限定）player={}",
                        player.getGameProfile().getName());
                return;
            }
            case COOLDOWN -> {
                int seconds = AssassinRules.cooldownSeconds(PlayerData.getExtremeSlashReady(player) - now);
                player.displayClientMessage(
                        Component.translatable("isekai.message.extreme_slash_cooldown", seconds), true);
                LOGGER.info("[assassin] 极限切割键位被拒：冷却剩余 {}s player={}", seconds,
                        player.getGameProfile().getName());
                return;
            }
            case NONE -> {
                // 可以施放
            }
        }
        // 不要求站位：与瞬影杀共用「准星 16 格锥形 + 视线 + 非友善」的选目标。
        // 选中后直接播放处决动画（startExtremeSlash），动画本身不结算伤害，判定在窗口里做。
        LivingEntity target = selectBlinkTarget(player);
        if (target == null) {
            player.displayClientMessage(
                    Component.translatable("isekai.message.extreme_slash_no_aim"), true);
            LOGGER.info("[assassin] 极限切割键位：准星没有可选取的目标 player={}",
                    player.getGameProfile().getName());
            return;
        }
        startExtremeSlash(player, target);
    }

    /**
     * 一次「窗口内招架」按键（0.5.28）：处决动画正在播时，玩家又按了一次右键。
     *
     * <h2>为什么要这条输入</h2>
     * 处决动画是 Epic Fight 的 {@code AttackAnimation}，状态里 {@code INACTION=true}，
     * 那 0.7 秒里玩家<b>按不出格挡姿态</b>——姿态探针与完美格挡组的事件都到不了；而
     * 「窗口内被攻击」这个信号在单目标处决时也拿不到（目标自己被处决动画锁着，不会反击）。
     * 真机日志（2026-11-21 21:10 两次处决）就是全 HALF、零招架信号。所以改成这条一定能发生的
     * 主动输入：<b>窗口内再按一次右键</b>，0.4 秒内按到算完美，0.7 秒内算招架成功。
     *
     * <p>按键本身不改判定结果的方向：只看「在第几 tick 按的」，分档交给
     * {@link AssassinRules#extremeSlashOutcome(int, boolean)}（纯函数，selfCheck 钉住边界）。</p>
     *
     * <p>窗口外按到只记一行日志、不改判定——别把玩家的误触升级成全额处决。</p>
     *
     * @return {@code true} 表示这次按键已经按「招架」消费掉了（调用方不要再当发起动）；
     *         {@code false} 表示当前没有正在进行的处决，按键照常走「发动」流程
     */
    private static boolean tryExtremeSlashParry(ServerPlayer player) {
        ExtremeSlash pending = EXTREME_SLASHES.get(player.getUUID());
        if (pending == null || pending.settled) {
            return false;
        }
        long now = player.level().getGameTime();
        int since = (int) (now - pending.startTick);
        // perfect 传「这次按键是否落在 0.4 秒内」：主动招架没有「完美格挡组」的判定可引用，
        // 用同一个 0.4 秒窗口当「反应够快」的判据，与完美招架的直觉一致。
        ExtremeSlashOutcome outcome = AssassinRules.extremeSlashOutcome(since,
                since <= AssassinRules.EXTREME_SLASH_PERFECT_WINDOW_TICKS);
        if (outcome == ExtremeSlashOutcome.HALF) {
            LOGGER.info("[assassin] 极限切割：招架按键落在 0.7 秒窗口外（{}t > {}t），不改判定 player={}",
                    since, AssassinRules.EXTREME_SLASH_PARRY_WINDOW_TICKS,
                    player.getGameProfile().getName());
            return true;
        }
        ExtremeSlashOutcome upgraded = AssassinRules.betterOf(pending.outcome, outcome);
        if (upgraded != pending.outcome) {
            pending.outcome = upgraded;
            announceExtremeOutcome(player, upgraded, since);
        }
        LOGGER.info("[assassin] 极限切割：窗口内按右键招架 → 判定 {} since={}t（{} 秒）player={}",
                upgraded, since, String.format("%.2f", since / 20.0D),
                player.getGameProfile().getName());
        return true;
    }

    /**
     * 从玩家背后 3 格内选一个可处决目标（最近的那个）。
     *
     * <p>⚠ 0.5.26 起<b>不再使用</b>：极限切割去掉「必须站背后」的限制，改用
     * {@link #selectBlinkTarget} 的准星锥形选目标。这个方法保留只是为了记录旧口径，
     * 不要在别处调用。</p>
     *
     * @deprecated 用 {@link #selectBlinkTarget(ServerPlayer)}；极限切割不再要求背后/贴身。
     */
    @Deprecated
    private static LivingEntity selectExtremeSlashTarget(ServerPlayer player) {
        List<LivingEntity> candidates = player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(AssassinRules.EXECUTION_RANGE),
                candidate -> candidate != player
                        && candidate.isAlive()
                        && !isFriendlyTarget(candidate, player)
                        && canExecute(player, candidate));
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            double distance = candidate.distanceToSqr(player);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    /**
     * 开始一次显形处决：播既有的处决动画（只播、不伤害），记下 0.7 秒窗口与结算时刻。
     *
     * <p><b>动作复用</b>：与「对 boss 背后右键」完全相同的两行调用顺序 ——
     * CombatEvolution 的匕首处决资源（{@code playExecutionAnimationOnly}，只播动画）优先，
     * 退回重生的 {@code DAGGER_EXECUTE}（{@code playPlayerExecutionAnimation}）。
     * 两者都只作用于玩家侧，<b>不会结算伤害</b>，所以「动画不做伤害」是天然的；
     * 也绝不调 {@code forceExecute}（那套是真处决，会自己把目标打死）。</p>
     */
    private static void startExtremeSlash(ServerPlayer player, LivingEntity target) {
        UUID id = player.getUUID();
        long now = player.level().getGameTime();

        // 与 performExecution 共用同一次右键的去重记录：Forge 对一次右键派发两次 EntityInteract，
        // 第二次在入口处就会被 isDuplicateExecution 吞掉。
        LAST_EXECUTION.put(id, now);
        // 「勉强一次」：立刻进入 10 秒冷却（绝对刻，重进世界也有效）
        PlayerData.setExtremeSlashReady(player, now + AssassinRules.EXTREME_SLASH_COOLDOWN_TICKS);

        EpicFightBridge.ensureBattleMode(player);
        boolean animation = CombatEvolutionBridge.playExecutionAnimationOnly(player, target)
                || EpicFightBridge.playPlayerExecutionAnimation(player);

        EXTREME_SLASHES.put(id, new ExtremeSlash(target.getId(), now,
                now + AssassinRules.EXTREME_SLASH_SETTLE_TICKS));
        // 告诉客户端「窗口开了」：处决动画期间 EF 锁动作、按不出格挡，招架改成窗口内按右键；
        // 客户端不知道窗口就不敢拦右键（服务端拒绝时白拦 1.5 秒，表现是「右键没反应」）。
        NetworkHandler.sendToPlayer(player,
                new ExtremeSlashWindowPacket(AssassinRules.EXTREME_SLASH_SETTLE_TICKS));
        player.displayClientMessage(
                Component.translatable("isekai.message.extreme_slash_started"), true);
        LOGGER.info("[assassin] 极限切割发动（显形）player={} target={} animation={} parryWindow={}t settle={}t",
                player.getGameProfile().getName(), target.getType(), animation,
                AssassinRules.EXTREME_SLASH_PARRY_WINDOW_TICKS, AssassinRules.EXTREME_SLASH_SETTLE_TICKS);
    }

    /**
     * 极限切割的「招架」信号（0.5.27）：处决窗口内<b>被攻击</b>算招架。
     *
     * <h2>为什么不用「防御姿态」</h2>
     * 真机日志（2026-11-21 20:53–20:56，测试实例）7 次极限切割全是 HALF：CombatEvolution 的处决动画是
     * EF 的 {@code AttackAnimation}，状态里写死 {@code CAN_SKILL_EXECUTION=false} /
     * {@code CAN_BASIC_ATTACK=false} / {@code INACTION=true}（epicfight-src/AttackAnimation.java），
     * 处决那 0.7 秒里玩家<b>激活不了格挡/闪避</b>——姿态探针与完美格挡组的事件都不可能到达。
     * 所以招架改成「窗口内挨了一下」这个一定能发生的信号：0.4 秒内挨打 = 完美，0.7 秒内 = 招架成功。
     *
     * <p>只认「被别的生物攻击」：{@code source.getEntity()} 必须是另一个 LivingEntity；
     * 摔落/岩浆/窒息这类没有攻击者的伤害不算，自伤也不算。</p>
     */
    @SubscribeEvent
    public static void onExtremeSlashHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.level().isClientSide) {
            return;
        }
        ExtremeSlash pending = EXTREME_SLASHES.get(player.getUUID());
        if (pending == null || pending.settled) {
            return;   // 不在显形处决里：普通受击，不插话
        }
        if (!(event.getSource().getEntity() instanceof LivingEntity attacker) || attacker == player) {
            return;   // 环境伤害 / 自伤：不算招架
        }
        pending.hits++;
        long now = player.level().getGameTime();
        int since = (int) (now - pending.startTick);
        ExtremeSlashOutcome outcome = AssassinRules.extremeSlashOutcome(since, true);
        if (outcome == ExtremeSlashOutcome.HALF) {
            LOGGER.info("[assassin] 极限切割：被攻击落在 0.7 秒窗口外，保持半额 since={}t attacker={} player={}",
                    since, attacker.getType(), player.getGameProfile().getName());
            return;
        }
        ExtremeSlashOutcome upgraded = AssassinRules.betterOf(pending.outcome, outcome);
        if (upgraded != pending.outcome) {
            pending.outcome = upgraded;
            announceExtremeOutcome(player, upgraded, since);
        }
        LOGGER.info("[assassin] 极限切割：窗口内被攻击 → 判定 {} since={}t attacker={} player={}",
                upgraded, since, attacker.getType(), player.getGameProfile().getName());
    }

    /**
     * 「完美格挡组」的完美格挡 / 完美闪避落到极限切割窗口里时调用（保留的额外信号）。
     *
     * <p>那个模组自己负责姿态、窗口、朝向与同一次动作的去重，我们只把它的事件时刻映射回
     * 「处决动作开始后第几 tick」，再交给 {@link AssassinRules#extremeSlashOutcome} 分档。
     * 不在本模组重写完美判定。</p>
     *
     * <p>⚠ 处决动画期间玩家被 EF 锁动作，这个事件在真机上通常<b>不会</b>落在窗口里；
     * 0.5.27 起主信号是 {@link #onExtremeSlashHurt}（窗口内被攻击），这里保留作为「玩家真的挡下/闪开」时的加分信号。</p>
     *
     * <p>⚠ {@code elapsedTicks} 是「格挡/闪避开始 → 这次受击」的 tick 数（由它算），
     * <b>不是</b>相对处决开始的；窗口归属一律用 {@code now - startTick}。</p>
     */
    public static void onPerfectParry(ServerPlayer player, int elapsedTicks, boolean perfectBlock) {
        ExtremeSlash pending = EXTREME_SLASHES.get(player.getUUID());
        if (pending == null || pending.settled) {
            return;   // 不在显形处决里：完美格挡/闪避照常走它自己的反馈，我们不插话
        }
        long now = player.level().getGameTime();
        int since = (int) (now - pending.startTick);
        ExtremeSlashOutcome outcome = AssassinRules.extremeSlashOutcome(since, true);
        if (outcome == ExtremeSlashOutcome.HALF) {
            LOGGER.info("[assassin] 极限切割：完美{}落在 0.7 秒窗口外，不改判定 since={}t elapsed={}t player={}",
                    perfectBlock ? "格挡" : "闪避", since, elapsedTicks,
                    player.getGameProfile().getName());
            return;
        }
        ExtremeSlashOutcome upgraded = AssassinRules.betterOf(pending.outcome, outcome);
        if (upgraded != pending.outcome) {
            pending.outcome = upgraded;
            announceExtremeOutcome(player, upgraded, since);
        }
    }

    /**
     * 每 tick 推进一次显形处决：到 1.5 秒结算。
     *
     * <p>窗口内的判定<b>不在这里</b>——招架由 {@link #onExtremeSlashHurt}（窗口内被攻击）与
     * {@link #onPerfectParry}（完美格挡组的完美事件）事件驱动；tick 只负责「到点结算」。
     * 必须在 {@code onPlayerTick} 的「显形 → return」之前调用——极限切割的整个生命周期
     * 都在显形状态里，放在 return 之后等于永远不推进。</p>
     */
    private static void tickExtremeSlash(ServerPlayer player) {
        UUID id = player.getUUID();
        ExtremeSlash pending = EXTREME_SLASHES.get(id);
        if (pending == null || pending.settled) {
            return;
        }
        long now = player.level().getGameTime();
        if (now >= pending.settleTick) {
            pending.settled = true;
            EXTREME_SLASHES.remove(id);
            settleExtremeSlash(player, pending);
        }
    }

    /** 把判定结果说给玩家听（动作栏）+ 写一行日志。 */
    private static void announceExtremeOutcome(ServerPlayer player, ExtremeSlashOutcome outcome,
            int elapsedTicks) {
        String seconds = String.format("%.2f", elapsedTicks / 20.0D);
        switch (outcome) {
            case PERFECT -> player.displayClientMessage(
                    Component.translatable("isekai.message.extreme_slash_perfect", seconds), true);
            case PARRY -> player.displayClientMessage(
                    Component.translatable("isekai.message.extreme_slash_parry", seconds), true);
            case HALF -> {
                return;
            }
        }
        LOGGER.info("[assassin] 极限切割判定升级 player={} outcome={} elapsed={}t",
                player.getGameProfile().getName(), outcome, elapsedTicks);
    }

    /**
     * 动画结束后结算这次显形处决。
     *
     * <ul>
     *   <li>未招架（HALF）：{@code 攻击力 × 1.5}（正常处决 3.0 的一半）；</li>
     *   <li>招架成功（PARRY）：{@code 攻击力 × 3}；</li>
     *   <li>完美招架（PERFECT）：{@code 攻击力 × 3}，并且结算后进入隐身；</li>
     *   <li>学了灾兆群袭：不直接 hurt，改成沿用它那套投掷飞刀
     *       （HALF = 每把 {@code 攻击力 × 1}，PARRY/PERFECT = 每把 {@code 攻击力 × 2}）。</li>
     * </ul>
     */
    private static void settleExtremeSlash(ServerPlayer player, ExtremeSlash pending) {
        long now = player.level().getGameTime();
        if (!(player.level().getEntity(pending.targetEntityId) instanceof LivingEntity target)
                || !target.isAlive()) {
            player.displayClientMessage(
                    Component.translatable("isekai.message.extreme_slash_no_target"), true);
            LOGGER.info("[assassin] 极限切割结算：目标已消失 player={} outcome={}",
                    player.getGameProfile().getName(), pending.outcome);
            return;
        }

        boolean calamity = SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player));
        float attack = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        boolean perfect = pending.outcome == ExtremeSlashOutcome.PERFECT;

        if (calamity) {
            float each = AssassinRules.extremeSlashCalamityDamage(attack, pending.outcome);
            // 完美招架要在结算后进入隐身，而飞刀命中会走「出手即暴露」（onDealDamage）。
            // 先开一个覆盖飞刀飞行时间的保护窗口，别让本次处决的刀把自己打现身。
            if (perfect) {
                protectStealth(player, now + AssassinRules.CALAMITY_WATCH_TICKS);
            }
            int thrown = calamitySwarm(player, each);
            player.displayClientMessage(Component.translatable("isekai.message.extreme_slash_calamity",
                    thrown, String.format("%.1f", each)), true);
            LOGGER.info("[assassin] 极限切割结算（灾兆群袭）player={} target={} thrown={} each={} outcome={} hits={}",
                    player.getGameProfile().getName(), target.getType(), thrown, each, pending.outcome, pending.hits);
        } else {
            float damage = AssassinRules.extremeSlashDamage(attack, pending.outcome);
            target.hurt(player.damageSources().playerAttack(player), damage);
            player.displayClientMessage(Component.translatable("isekai.message.extreme_slash_hit",
                    target.getDisplayName(), String.format("%.1f", damage)), true);
            LOGGER.info("[assassin] 极限切割结算 player={} target={} attack={} damage={} outcome={} hits={}",
                    player.getGameProfile().getName(), target.getType(), attack, damage, pending.outcome, pending.hits);
        }

        if (perfect) {
            // 完美招架 → 进入隐身：复用常驻影子形态那一套（隐身效果 / 出手破影 / 右键处决 / HUD）。
            // 结算伤害已经发生在隐身之前，所以不存在「刚隐身就被自己这一刀破掉」。
            transitionStealth(player, true, false);
            player.displayClientMessage(
                    Component.translatable("isekai.message.extreme_slash_shadow"), true);
            LOGGER.info("[assassin] 极限切割：完美招架 → 进入隐身 player={}",
                    player.getGameProfile().getName());
        }
    }

    /** 极限切割的状态行（给 {@code /isekai assassin} 用）：未学 / ready / 冷却 Ns / 处决中。 */
    public static String extremeSlashState(ServerPlayer player) {
        if (!hasExtremeSlash(player)) {
            return "未学";
        }
        long now = player.level().getGameTime();
        long ready = PlayerData.getExtremeSlashReady(player);
        if (now < ready) {
            return "冷却" + AssassinRules.cooldownSeconds(ready - now) + "s";
        }
        return EXTREME_SLASHES.containsKey(player.getUUID()) ? "处决中" : "ready";
    }

    private static void performExecution(ServerPlayer player, LivingEntity target) {
        UUID id = player.getUUID();
        long now = player.level().getGameTime();

        // Forge 1.20.1 对一次右键会派发两次 EntityInteract（实测日志每处处决打印两行、差 1ms）。
        // 不去重的话动画会双播、伤害会打两次，位移也会被叠加。
        Long lastExecution = LAST_EXECUTION.get(id);
        if (lastExecution != null && AssassinRules.isDuplicateExecution(now, lastExecution)) {
            LOGGER.debug("[assassin] 重复派发，已忽略 player={} target={}", player.getGameProfile().getName(), target);
            return;
        }
        LAST_EXECUTION.put(id, now);

        // 出手即暴露：处决是攻击行为，影子状态当场破除（0.5.2 新规则）
        breakStealth(player, "execute");

        boolean boss = isBoss(target);

        // 灾兆群袭（0.5.14）：与死兆互斥的另一条分支——<b>本流派的所有处决</b>换成飞刀。
        // 0.5.17 起不再按 boss 区分（用户口径：灾兆群袭下右键 boss 也应为丢飞刀），
        // 所以这一支放在 boss 分支之前，且不看 isBoss。
        if (AssassinRules.executionRoute(SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player)))
                == AssassinRules.ExecutionRoute.CALAMITY_SWARM) {
            int thrown = calamitySwarm(player);
            float each = AssassinRules.calamityDamage(
                    (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE));
            player.displayClientMessage(Component.translatable(
                    "isekai.message.calamity_swarm", thrown, String.format("%.1f", each)), true);
            LOGGER.info("[assassin] 灾兆群袭发动 player={} target={} thrown={} damageEach={}",
                    player.getGameProfile().getName(), target.getType(), thrown, each);
            return;
        }

        if (boss) {
            // 没学灾兆群袭时的 boss 处理（处决打不动 boss）：只播玩家侧的处决动画，
            // boss 多半不是 EF 的 biped 骨架，不播被处决动作；随后照常结算 3 倍攻击力伤害。
            // 0.5.19：动画优先用 CombatEvolution 的匕首处决资源（它的站位/动画更完整），
            // 但**只播动画、不进它的处决任务**——它那套是真处决，会把 boss 直接打死。
            // 动画播不出来（没装 EF / 反射失败）也不影响伤害——animation=false 只是日志。
            // ⚠ 学了灾兆群袭就走上面的飞刀分支，永远到不了这里（0.5.17）。
            EpicFightBridge.ensureBattleMode(player);
            boolean animation = CombatEvolutionBridge.playExecutionAnimationOnly(player, target)
                    || EpicFightBridge.playPlayerExecutionAnimation(player);
            float attackDamage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            float damage = AssassinRules.bossExecutionDamage(attackDamage);
            target.hurt(player.damageSources().playerAttack(player), damage);
            // BOSS 的处决伤害也算「一次处决」：它不会死，易伤层数正好对后续输出生效
            applyOmenOnExecution(player, target);
            player.displayClientMessage(Component.translatable(
                    "isekai.message.assassin_boss_hit", target.getDisplayName(), String.format("%.1f", damage)), true);
            LOGGER.info("[assassin] boss hit player={} target={} attack={} damage={} animation={}",
                    player.getGameProfile().getName(), target.getType(), attackDamage, damage, animation);
            return;
        }

        // ================================================================
        // 普通生物处决：优先交给 CombatEvolution 的处决通道，其次「史诗战斗：重生」
        // ================================================================
        // 0.5.19：CombatEvolution（net.shelmarow.combat_evolution）的
        // ExecutionHandler#entityForceExecute 把「选动画 + 算站位 + 命中帧伤害」都做完了，
        // 而且它的 canExecute 很宽松（存活 + 目标人形骨架 + 手持武器），不像重生的
        // executeTarget 要求目标停在 BIPED_KNEEL——那条在真机上几乎永远不成立。
        //
        // ⚠ 它接手的处决会自己结算伤害，所以成功后**不能再打一次**我们的致命伤害。
        boolean byCombatEvolution = CombatEvolutionBridge.forceExecute(player, target);
        if (byCombatEvolution) {
            // 它的处决动画时长可能比重生的兜底窗口长，按它的 totalTick 再加 10 tick 兜底
            int fallback = Math.max(AssassinRules.EXECUTION_FALLBACK_TICKS,
                    CombatEvolutionBridge.executionTicks() + 10);
            PENDING_FINISH.put(id, new PendingFinish(target.getId(), now + fallback, false));
            LOGGER.info("[assassin] 处决已交给 CombatEvolution player={} target={} fallback={}t",
                    player.getGameProfile().getName(), target.getType(), fallback);
        } else {
            // 退回重生：它自己做完整套（设抓取目标 → 挪到目标身前 → 挑 *_execute 动画 → 结算）
            boolean handed = EpicFightBridge.execute(player, target);
            if (handed) {
                PENDING_FINISH.put(id, new PendingFinish(target.getId(),
                        now + AssassinRules.EXECUTION_FALLBACK_TICKS, false));
                LOGGER.info("[assassin] 处决已交给重生 player={} target={} fallback={}t",
                        player.getGameProfile().getName(), target.getType(),
                        AssassinRules.EXECUTION_FALLBACK_TICKS);
            } else {
                // 两个通道都不可用：走本模组自己的表现（原地挥击 + 音效 + 粒子 + 致命伤害）
                playExecutionEffects(player, target);
                target.hurt(player.damageSources().playerAttack(player), target.getHealth() + 1000.0F);
                LOGGER.info("[assassin] 处决通道都不可用，走本模组处决 player={} target={} resurrection={} combatevolution={}",
                        player.getGameProfile().getName(), target.getType(),
                        EpicFightBridge.statusLine(), CombatEvolutionBridge.statusLine());
            }
        }

        // 死兆：对标记目标完成一次处决 → 叠一层易伤 + 减暗影斗篷 5 秒冷却
        applyOmenOnExecution(player, target);
        player.displayClientMessage(Component.translatable(
                "isekai.message.assassin_executed", target.getDisplayName()), true);
        LOGGER.info("[assassin] executed player={} target={} combatevolution={} resurrection={}",
                player.getGameProfile().getName(), target.getType(),
                byCombatEvolution, EpicFightBridge.isResurrectionLoaded());
    }

    /**
     * 处决的「表现层」：挥手 + 暴击音 + 血粒子。
     *
     * <p>抽出来是为了让右键处决与瞬影杀共用同一套表现（用户要求复用既有处决口径，
     * 不新造第二套）。伤害与提示语由调用方决定——右键处决是致命伤害，瞬影杀是攻击力伤害。</p>
     */
    private static void playExecutionEffects(ServerPlayer player, LivingEntity target) {
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        player.level().playSound(null, target.blockPosition(),
                net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_CRIT,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.55F);
        if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            serverLevel.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,
                    target.getX(), target.getY() + target.getBbHeight() * 0.6D, target.getZ(),
                    18, 0.25D, 0.3D, 0.25D, 0.12D);
        }
    }

    // ------------------------------------------------------------------
    // 灾兆群袭（死兆的互斥分支，0.5.14）：非 boss 处决 → 5 格内所有单位各吃一把飞刀
    // ------------------------------------------------------------------

    /**
     * 投出飞刀群：向玩家周围 {@link AssassinRules#CALAMITY_RADIUS} 格内的所有活着的生物
     * 各生成一把 {@link ThrownDagger}，每把在<b>命中时</b>结算 {@code 攻击力 × 2} 的伤害。
     *
     * <h2>为什么复用右键处决入口，而不是另写一个技能</h2>
     * 用户口径是「处决不再对非 boss 造成处决效果，改为投飞刀」。也就是说判定（隐身 / 背后 /
     * 3 格内 / 去重 / 破影）全部沿用现成的 {@code performExecution}，只在「打完会发生什么」
     * 这一层分叉——所以这里只做「投刀」这一件事，不重复任何判定代码。
     *
     * <h2>为什么伤害由飞刀结算</h2>
     * 「每把飞刀造成伤害」比「投掷瞬间全打出去」更符合观感：刀到才见血。5 格内最远 4 tick
     * 就到（{@link ThrownDagger} 的速度常量），人眼看不出延迟；目标中途消失则这把刀作废。
     *
     * @return 投出的飞刀数（0 = 范围内没有别的生物，动作照放、不掉伤害到玩家自己）
     */
    private static int calamitySwarm(ServerPlayer player) {
        return calamitySwarm(player, AssassinRules.calamityDamage(
                (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE)));
    }

    /**
     * 同一次投掷，但<b>每把刀的伤害由调用方决定</b>（极限切割的半额 / 全额要用到）。
     *
     * <p>只把「伤害怎么算」参数化，投掷动作、范围、友善过滤、飞刀实体全部与原来同一条实现——
     * 不为了一个新技能复制一份群袭代码。</p>
     *
     * @param damage 每把飞刀命中时结算的伤害
     */
    private static int calamitySwarm(ServerPlayer player, float damage) {
        // 表现层：先试重生的投掷动作（不同版本字段名不一致，探测不到就退回原版挥臂），
        // 再补一记「嗖」的音效。动画与音效都不影响伤害结算。
        // 表现层：投掷动作是 EF 的动作资源（0.5.21 起用重生的 THROW_SKILL / EF 的标枪投掷），
        // 播之前要先把玩家切进 EF 战斗模式，否则 playAnimationSynchronized 可能被静默忽略。
        // 拿不到任何投掷动画时才退回原版挥臂（swing 在 EF 战斗模式下通常看不到，所以是最后手段）。
        EpicFightBridge.ensureBattleMode(player);
        boolean threw = EpicFightBridge.playDaggerThrowAnimation(player);
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        player.level().playSound(null, player.blockPosition(),
                net.minecraft.sounds.SoundEvents.TRIDENT_THROW,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.9F, 1.35F);

        ItemStack dagger = player.getMainHandItem().copy();
        double radiusSqr = AssassinRules.CALAMITY_RADIUS * AssassinRules.CALAMITY_RADIUS;

        // AABB 只是粗筛（快），真正的范围判定用球形距离——否则墙角的怪会被「方盒子」框进来。
        // 0.5.15：再叠一层「友善单位不挨打」——宠物、队友、村民、动物全部跳过
        // （用户口径：宠物/队友这种友善单位不造成伤害）。
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(AssassinRules.CALAMITY_RADIUS),
                candidate -> candidate.isAlive()
                        && candidate.distanceToSqr(player) <= radiusSqr
                        && !isFriendlyTarget(candidate, player));

        for (LivingEntity target : targets) {
            ThrownDagger knife = new ThrownDagger(player.level());
            knife.throwFrom(player, dagger, target, damage);
            player.level().addFreshEntity(knife);
        }
        return targets.size();
    }

    // ------------------------------------------------------------------
    // 瞬影杀（第三个天赋，主动技能）
    // ------------------------------------------------------------------

    /**
     * 瞬影杀 / 处决动画期间的「保护窗口」：uuid → 到期刻。
     *
     * <p>击杀分支要求「本次处决不破除隐身」，而 {@link #onDealDamage} 会在任意伤害后破影。
     * 处决动画的伤害可能落在后续 tick，所以这里存的是<b>到期刻</b>而不是一个同步开关：
     * 窗口内那个监听器让路，过期自然失效（不会因为异常把玩家永久变成免破影）。</p>
     */
    private static final Map<UUID, Long> BLINK_IN_PROGRESS = new HashMap<>();

    /** 这名玩家是否学过「瞬影杀」。 */
    public static boolean hasBlinkStrike(ServerPlayer player) {
        return SkillTreeData.has(player, SkillNode.BLINK_STRIKE);
    }

    /**
     * 瞬影杀：瞬移到准星目标背后，造成一次等同于攻击力的伤害。
     *
     * <h2>逐条行为（与需求一一对应）</h2>
     * <ol>
     *   <li>把玩家直接瞬移到准星瞄准目标的背后；</li>
     *   <li>对目标造成一次等同于玩家攻击力的伤害；</li>
     *   <li>若这次伤害足以击杀目标 → 触发处决表现、<b>不破除隐身</b>、冷却清零（可立即再用）；</li>
     *   <li>若不足以击杀 → 走既有「造成伤害致影子状态破除」的 {@link #breakStealth} 路径与提示。</li>
     * </ol>
     *
     * <p>前置：学过节点 + 满足刺客武器要求 + 处于影子状态 + 不在冷却。</p>
     *
     * <p>两个入口：命令 {@code /isekai assassin blink}（{@code fromKeybind=false}）与
     * 「侧键4 + 左键」组合键（{@code fromKeybind=true}）。组合键的归属由客户端
     * {@code AssassinRules.blinkComboAction} 先筛过一遍——只有隐身时才拦攻击并发这个请求，
     * 非隐身时那次左键留给 Epic Fight 的冲刺攻击。所以键位路径上的「不在影子状态」
     * <b>不再弹提示</b>（用户口径：非隐身按组合键不该看到这行字），只留日志。</p>
     */
    public static void blinkStrike(ServerPlayer player) {
        blinkStrike(player, false);
    }

    /** @param fromKeybind true = 来自「侧键4 + 左键」组合键（客户端已筛过隐身，拒绝时静默） */
    public static void blinkStrike(ServerPlayer player, boolean fromKeybind) {
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        long now = player.level().getGameTime();

        if (!isSkillUsable(player)) {
            player.displayClientMessage(Component.translatable(isExpert(player)
                    ? "isekai.message.assassin_wrong_weapon"
                    : "isekai.message.assassin_shadow_denied"), true);
            return;
        }

        switch (AssassinRules.blinkDenial(hasBlinkStrike(player), isStealthActive(player),
                PlayerData.getBlinkReady(player), now)) {
            case NOT_LEARNED -> {
                player.displayClientMessage(Component.translatable("isekai.message.blink_not_learned"), true);
                LOGGER.info("[assassin] 瞬影杀被拒：未学节点 player={}", player.getGameProfile().getName());
                return;
            }
            case NOT_STEALTH -> {
                // 组合键路径不弹提示：客户端已经按「隐身才拦」筛过，走到这里通常意味着
                // 服务端已破影而客户端尚未收到同步包，提示只会让玩家困惑。
                if (!fromKeybind) {
                    player.displayClientMessage(Component.translatable("isekai.message.blink_no_stealth"), true);
                }
                LOGGER.info("[assassin] 瞬影杀被拒：不在影子状态 player={} fromKeybind={}",
                        player.getGameProfile().getName(), fromKeybind);
                return;
            }
            case COOLDOWN -> {
                int seconds = AssassinRules.cooldownSeconds(
                        PlayerData.getBlinkReady(player) - now);
                player.displayClientMessage(
                        Component.translatable("isekai.message.blink_cooldown", seconds), true);
                LOGGER.info("[assassin] 瞬影杀被拒：冷却剩余 {}s player={}", seconds,
                        player.getGameProfile().getName());
                return;
            }
            case NONE -> {
                // 可以施放
            }
        }

        LivingEntity target = selectBlinkTarget(player);
        if (target == null) {
            player.displayClientMessage(Component.translatable("isekai.message.blink_no_target"), true);
            LOGGER.info("[assassin] 瞬影杀：准星没有可选取的目标 player={}",
                    player.getGameProfile().getName());
            return;
        }

        // 先进入冷却；击杀分支会把它刷新成「立刻可用」（需求第 3 条）
        PlayerData.setBlinkReady(player, now + AssassinRules.BLINK_COOLDOWN_TICKS);

        teleportBehind(player, target);

        float damage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
        boolean lethal = AssassinRules.isLethal(target.getHealth(), damage);

        if (lethal) {
            // 0.5.17：学过灾兆群袭 → 瞬影杀击杀也不处决（含 boss），改投飞刀群袭。
            // 路由与右键处决共用 AssassinRules.executionRoute，几条路径不会各写一份判定。
            if (AssassinRules.executionRoute(
                    SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player)))
                    == AssassinRules.ExecutionRoute.CALAMITY_SWARM) {
                // 保护窗口覆盖飞刀飞行 + 命中（飞刀最长 20 tick）；
                // 冷却不再「预判即刷新」——等目标真的死了再清零（tickBlinkKillWatch）。
                protectStealth(player, now + AssassinRules.CALAMITY_WATCH_TICKS);
                int thrown = calamitySwarm(player);
                BLINK_KILL_WATCH.put(player.getUUID(),
                        new BlinkKillWatch(target.getId(), now + AssassinRules.CALAMITY_WATCH_TICKS));
                player.displayClientMessage(Component.translatable(
                        "isekai.message.calamity_swarm", thrown,
                        String.format("%.1f", AssassinRules.calamityDamage(damage))), true);
                LOGGER.info("[assassin] 瞬影杀击杀 → 灾兆群袭 player={} target={} thrown={} 冷却待目标真死",
                        player.getGameProfile().getName(), target.getType(), thrown);
                return;
            }
            // 0.5.20：击杀分支走 CombatEvolution 的「背刺」入口（tryAssassinate）——
            // 瞬影杀的语义就是「瞬移到目标背后一击必杀」，与它的背刺（背后 60°、≤2 格）天然对齐：
            // 用它自带的 getAssassinationType 动画组、自己算站位与朝向、自己结算命中帧伤害。
            // ⚠ 它要求玩家在 EF 战斗模式且 canUseSkill/canBasicAttack，所以先 ensureBattleMode。
            // 失败（目标已锁定玩家 / 不是人形骨架 / 通道缺失）就退回下面的原流程。
            EpicFightBridge.ensureBattleMode(player);
            if (CombatEvolutionBridge.tryAssassinate(player)) {
                int guard = Math.max(AssassinRules.CALAMITY_WATCH_TICKS,
                        CombatEvolutionBridge.executionTicks() + 10);
                protectStealth(player, now + guard);
                PENDING_FINISH.put(player.getUUID(), new PendingFinish(target.getId(),
                        now + Math.max(AssassinRules.EXECUTION_FALLBACK_TICKS,
                                CombatEvolutionBridge.executionTicks() + 10), true));
                PlayerData.setBlinkReady(player, now);   // 击杀分支奖励（lethal 预判，兜底会验尸）
                player.displayClientMessage(Component.translatable(
                        "isekai.message.blink_kill", target.getDisplayName()), true);
                LOGGER.info("[assassin] 瞬影杀击杀 → CombatEvolution 背刺 player={} target={} 保护窗口={}t",
                        player.getGameProfile().getName(), target.getType(), guard);
                return;
            }
            // 足以击杀 → 交给「史诗战斗：重生」的处决：它会挑 *_execute 动画、给目标播
            // *_executed 并在命中帧结算伤害，也就是玩家看到的「处决动画」。
            // 保护窗口覆盖整个兜底时长：处决伤害可能落在后续 tick，不能只包住这一次调用。
            protectStealth(player, now + AssassinRules.EXECUTION_FALLBACK_TICKS);
            // ⚠ 延迟 1 tick 再调：刚才的 teleportTo 会让 EF 侧的位置同步还没完成，
            //   同一 tick 调处决的话动画会被打断（真机：只有传送 + 一刀，没有处决动作）。
            PENDING_BLINK_EXEC.put(player.getUUID(), new PendingBlinkExecute(
                    target.getId(), now + 1L, now + AssassinRules.EXECUTION_FALLBACK_TICKS, false));
            PlayerData.setBlinkReady(player, now);
            player.displayClientMessage(Component.translatable(
                    "isekai.message.blink_kill", target.getDisplayName()), true);
            LOGGER.info("[assassin] 瞬影杀击杀 player={} target={} damage={} 影子状态保持 冷却已刷新",
                    player.getGameProfile().getName(), target.getType(), damage);
            LOGGER.info("[assassin] 瞬影杀处决已排入下一 tick player={} target={}",
                    player.getGameProfile().getName(), target.getType());
        } else {
            // 不足以击杀：一次普通伤害；破影交给既有路径（窗口只留 1 tick，恰好覆盖这次 hurt）
            protectStealth(player, now + 1L);
            try {
                player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
                target.hurt(player.damageSources().playerAttack(player), damage);
            } finally {
                BLINK_IN_PROGRESS.remove(player.getUUID());
            }
            breakStealth(player, "damage");
            player.displayClientMessage(Component.translatable(
                    "isekai.message.blink_hit", target.getDisplayName()), true);
            LOGGER.info("[assassin] 瞬影杀未击杀 player={} target={} damage={} 已按 damage 路径破影",
                    player.getGameProfile().getName(), target.getType(), damage);
        }
    }

    /**
     * 打开「这段时间内造成或受到伤害不破影」的保护窗口。
     *
     * <p>用来让瞬影杀的击杀分支保住隐身；窗口用绝对刻，过期自然失效，
     * 调用方不需要成对关闭（也就不会因为异常把玩家永久变成免破影）。</p>
     */
    private static void protectStealth(ServerPlayer player, long untilTick) {
        BLINK_IN_PROGRESS.put(player.getUUID(), untilTick);
    }

    // ------------------------------------------------------------------
    // 暗影斗篷（第四个天赋，主动技能）：清负面状态 + 立刻隐身
    // ------------------------------------------------------------------

    /** 这名玩家是否学过「暗影斗篷」。 */
    public static boolean hasShadowCloak(ServerPlayer player) {
        return SkillTreeData.has(player, SkillNode.SHADOW_CLOAK);
    }

    /**
     * 暗影斗篷：清除身上所有负面状态，并立刻进入隐身。
     *
     * <p>「进入隐身」直接复用常驻影子形态（由 transitionStealth 统一处理），
     * 所以隐身、出手破影、右键处决、HUD 全部走既有那一条链路，没有第二套状态。
     * 冷却是独立的 120 秒，存 {@code iskai:cloak_ready}。</p>
     */
    public static void shadowCloak(ServerPlayer player) {
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        long now = player.level().getGameTime();

        if (!isSkillUsable(player)) {
            player.displayClientMessage(Component.translatable(isExpert(player)
                    ? "isekai.message.assassin_wrong_weapon"
                    : "isekai.message.assassin_shadow_denied"), true);
            return;
        }

        switch (AssassinRules.cloakDenial(hasShadowCloak(player), PlayerData.getCloakReady(player), now)) {
            case NOT_LEARNED -> {
                player.displayClientMessage(Component.translatable("isekai.message.cloak_not_learned"), true);
                LOGGER.info("[assassin] 暗影斗篷被拒：未学节点 player={}",
                        player.getGameProfile().getName());
                return;
            }
            case COOLDOWN -> {
                int seconds = AssassinRules.cooldownSeconds(
                        PlayerData.getCloakReady(player) - now);
                player.displayClientMessage(
                        Component.translatable("isekai.message.cloak_cooldown", seconds), true);
                LOGGER.info("[assassin] 暗影斗篷被拒：冷却剩余 {}s player={}", seconds,
                        player.getGameProfile().getName());
                return;
            }
            case NONE -> {
                // 可以施放
            }
        }

        int cleared = clearHarmfulEffects(player);
        // 立刻进入隐身：直接开启常驻影子形态，复用既有实现（隐身 / 破影 / 处决 / HUD 同一条链路）
        transitionStealth(player, true, PlayerData.isInstinctActive(player));
        PlayerData.setCloakReady(player, now + AssassinRules.CLOAK_COOLDOWN_TICKS);
        player.displayClientMessage(
                Component.translatable("isekai.message.cloak_activated", cleared), true);
        LOGGER.info("[assassin] 暗影斗篷发动 player={} 清除负面效果={} 已进入影子形态 冷却={}t",
                player.getGameProfile().getName(), cleared, AssassinRules.CLOAK_COOLDOWN_TICKS);
    }

    /** 清掉所有「有害」分类的药水效果，返回清掉的个数。 */
    private static int clearHarmfulEffects(ServerPlayer player) {
        List<MobEffectInstance> harmful = new java.util.ArrayList<>();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (effect.getEffect().getCategory() == net.minecraft.world.effect.MobEffectCategory.HARMFUL) {
                harmful.add(effect);
            }
        }
        for (MobEffectInstance effect : harmful) {
            player.removeEffect(effect.getEffect());
        }
        return harmful.size();
    }

    // ------------------------------------------------------------------
    // 死兆（第五个天赋，主动标记）：处决叠易伤 + 减斗篷冷却
    // ------------------------------------------------------------------

    /**
     * 一条死兆记录：目标 + 标记到期刻 + 冷却结束刻。
     *
     * <p>取消标记或目标被处决死亡后，记录<b>不删</b>，只是把 {@code expireTick} 设为当前刻——
     * 用它承载「从标记结束那一刻起 60 秒冷却」。冷却走完这条记录才允许再次施放。</p>
     */
    private record OmenMark(int entityId, long expireTick, long cooldownEnd) {
    }

    private static final Map<UUID, OmenMark> OMEN_MARKS = new HashMap<>();

    /** 这名玩家是否学过「死兆」。 */
    public static boolean hasDeathOmen(ServerPlayer player) {
        return SkillTreeData.has(player, SkillNode.DEATH_OMEN);
    }

    /**
     * 死兆：标记准星目标；对已标记的同一个目标再按一次 = 取消标记。
     *
     * <p>目标选取复用瞬影杀那套（16 格、±60° 锥形、有视线、最近的非玩家生物），
     * 保证「准星指着谁就标记谁」的口径只有一份。</p>
     */
    public static void markDeathOmen(ServerPlayer player) {
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        long now = player.level().getGameTime();

        if (!isSkillUsable(player)) {
            player.displayClientMessage(Component.translatable(isExpert(player)
                    ? "isekai.message.assassin_wrong_weapon"
                    : "isekai.message.assassin_shadow_denied"), true);
            return;
        }
        if (!hasDeathOmen(player)) {
            player.displayClientMessage(Component.translatable("isekai.message.death_omen_not_learned"), true);
            LOGGER.info("[assassin] 死兆被拒：未学节点 player={}", player.getGameProfile().getName());
            return;
        }

        LivingEntity target = selectBlinkTarget(player);
        if (target == null) {
            player.displayClientMessage(Component.translatable("isekai.message.death_omen_no_target"), true);
            LOGGER.info("[assassin] 死兆：准星没有可标记的目标 player={}",
                    player.getGameProfile().getName());
            return;
        }

        OmenMark mark = OMEN_MARKS.get(player.getUUID());
        if (mark != null) {
            // 标记目标已死亡/已移除 → 标记结束并进入 60 秒冷却（按用户口径：目标死了就转冷却），
            // 否则换目标时会一直提示「仍在标记中」。处决伤害可能异步结算，所以这里也要兜一次。
            if (mark.entityId() >= 0 && !isOmenTargetValid(player, mark)) {
                OMEN_MARKS.put(player.getUUID(), new OmenMark(
                        -1, now, now + AssassinRules.OMEN_COOLDOWN_TICKS));
                mark = OMEN_MARKS.get(player.getUUID());
                LOGGER.info("[assassin] 死兆目标已失效，标记结束并进入 {}t 冷却 player={}",
                        AssassinRules.OMEN_COOLDOWN_TICKS, player.getGameProfile().getName());
            }
        }
        if (mark != null) {
            AssassinRules.OmenState state = AssassinRules.omenState(
                    true, isOmenTargetValid(player, mark),
                    mark.expireTick(), mark.cooldownEnd(), now);
            if (state == AssassinRules.OmenState.MARKED) {
                // 不做「再按一次取消」：标记一旦打上就锁到自然结束，避免误触把自己刚挂的标记撤掉
                player.displayClientMessage(Component.translatable(
                        "isekai.message.death_omen_marking"), true);
                return;
            }
            if (state == AssassinRules.OmenState.COOLDOWN) {
                int seconds = AssassinRules.cooldownSeconds(mark.cooldownEnd() - now);
                player.displayClientMessage(
                        Component.translatable("isekai.message.death_omen_cooldown", seconds), true);
                LOGGER.info("[assassin] 死兆被拒：冷却剩余 {}s player={}", seconds,
                        player.getGameProfile().getName());
                return;
            }
        }

        long expire = now + AssassinRules.OMEN_MARK_TICKS;
        // 冷却结束刻预先是「标记到期 + 60 秒」；目标被处决死亡时会把 expireTick 改成当前刻，冷却随之提前
        OMEN_MARKS.put(player.getUUID(), new OmenMark(
                target.getId(), expire, expire + AssassinRules.OMEN_COOLDOWN_TICKS));
        // 标记的可视化全部挂在目标身上，不占用玩家屏幕：
        // 1) 发光：白色描边，最容易在怪堆里认出被标记的那只；
        // 2) 自定义「死兆」效果：给目标一个能看见名字与图标的负面效果，
        //    不是原版失明——失明会顺带关掉怪物 AI 索敌，副作用太大。
        target.addEffect(new MobEffectInstance(
                MobEffects.GLOWING, AssassinRules.OMEN_MARK_TICKS, 0, false, false));
        target.addEffect(new MobEffectInstance(
                com.example.isekai_life.registry.ModEffects.OMEN.get(),
                AssassinRules.OMEN_MARK_TICKS, 0, false, false));
        player.displayClientMessage(Component.translatable(
                "isekai.message.death_omen_marked", target.getDisplayName()), true);
        LOGGER.info("[assassin] 死兆标记 player={} target={} 持续={}t 之后冷却={}t",
                player.getGameProfile().getName(), target.getType(),
                AssassinRules.OMEN_MARK_TICKS, AssassinRules.OMEN_COOLDOWN_TICKS);
    }

    /**
     * 标记记录指向的目标是否仍在同维度且存活。
     *
     * <p>冷却记录（entityId &lt; 0）没有目标，视为有效。目标被移除时 {@code getEntity} 返回 null，
     * 与「已死亡」一样按失效处理。</p>
     */
    private static boolean isOmenTargetValid(ServerPlayer player, OmenMark mark) {
        if (mark.entityId() < 0) {
            return true;
        }
        return player.level().getEntity(mark.entityId()) instanceof LivingEntity living && living.isAlive();
    }

    /**
     * 标记目标死亡/被移除时结束标记并转入冷却。
     *
     * <p>处决伤害可能是异步结算的（重生动画命中帧、瞬影杀延迟结算），所以不能只在
     * 「调处决的那一刻」判断目标死没死；每 tick 兜一次才能保证「僵尸处决完 → 换焰魔」时
     * 状态不是卡在标记中，而是变成 60 秒冷却（按用户口径：目标死亡即进入冷却）。</p>
     *
     * <p>只对「未过期且目标已失效」的记录生效；自然过期的记录保持原样（它本来就承载冷却）。</p>
     */
    private static void releaseDeadOmen(ServerPlayer player) {
        OmenMark mark = OMEN_MARKS.get(player.getUUID());
        if (mark == null || mark.entityId() < 0) {
            return;   // 没有标记，或这是纯冷却记录
        }
        long now = player.level().getGameTime();
        if (now > mark.expireTick()) {
            return;   // 自然过期的记录交给状态机（它要承载 60 秒冷却）
        }
        if (!isOmenTargetValid(player, mark)) {
            // 目标死亡/被移除：标记结束，从这一刻开始 60 秒冷却
            OMEN_MARKS.put(player.getUUID(), new OmenMark(
                    -1, now, now + AssassinRules.OMEN_COOLDOWN_TICKS));
            LOGGER.info("[assassin] 死兆目标已失效，标记结束并进入 {}t 冷却 player={} entityId={}",
                    AssassinRules.OMEN_COOLDOWN_TICKS,
                    player.getGameProfile().getName(), mark.entityId());
        }
    }

    /** 死兆状态（给命令与状态行共用）。 */    public static String omenState(ServerPlayer player) {
        if (!hasDeathOmen(player)) {
            return "未学";
        }
        OmenMark mark = OMEN_MARKS.get(player.getUUID());
        long now = player.level().getGameTime();
        if (mark == null) {
            return "未标记";
        }
        return switch (AssassinRules.omenState(
                true, isOmenTargetValid(player, mark),
                mark.expireTick(), mark.cooldownEnd(), now)) {
            case MARKED -> "已标记";
            case COOLDOWN -> "冷却" + AssassinRules.cooldownSeconds(mark.cooldownEnd() - now) + "s";
            case READY -> "未标记";
        };
    }

    /**
     * 对标记目标完成一次处决：给目标叠一层易伤，并减少暗影斗篷 5 秒冷却。
     */
    private static void applyOmenOnExecution(ServerPlayer player, LivingEntity target) {
        OmenMark mark = OMEN_MARKS.get(player.getUUID());
        long now = player.level().getGameTime();
        if (mark == null || !AssassinRules.omenMatches(
                mark.entityId(), target.getId(), mark.expireTick(), now)) {
            return;
        }
        int stacks = DeathOmen.addStack(target);
        long ready = PlayerData.getCloakReady(player);
        if (ready > now) {
            PlayerData.setCloakReady(player,
                    Math.max(now, ready - AssassinRules.OMEN_CLOAK_CD_REDUCTION_TICKS));
        }
        // 层数的可视化：给目标挂自定义「死兆易伤」效果，等级 = 层数 - 1
        // （1 层无等级数字、2 层显示 II、3 层显示 III……）。时长与标记剩余同步，结束时一起消失。
        int remaining = (int) Math.max(20L, mark.expireTick() - now);
        target.addEffect(new MobEffectInstance(
                com.example.isekai_life.registry.ModEffects.OMEN_VULNERABILITY.get(),
                remaining, Math.max(0, stacks - 1), false, false));
        player.displayClientMessage(Component.translatable(
                "isekai.message.death_omen_stack", target.getDisplayName(), stacks), true);
        LOGGER.info("[assassin] 死兆处决 player={} target={} 易伤层数={} 斗篷冷却-{}t",
                player.getGameProfile().getName(), target.getType(), stacks,
                AssassinRules.OMEN_CLOAK_CD_REDUCTION_TICKS);
        if (!target.isAlive()) {
            // 目标被这次处决打死：标记结束，从这一刻开始 60 秒冷却
            OMEN_MARKS.put(player.getUUID(), new OmenMark(
                    -1, now, now + AssassinRules.OMEN_COOLDOWN_TICKS));
            LOGGER.info("[assassin] 死兆目标被处决击杀，标记结束并进入 {}t 冷却 player={}",
                    AssassinRules.OMEN_COOLDOWN_TICKS, player.getGameProfile().getName());
        }
    }

    /**
     * 死兆易伤：目标身上每层让任何来源的伤害放大 50%（加算）。
     *
     * <p>刻意不限制「必须由刺客造成」——它是挂在目标身上的易伤状态，
     * 队友的伤害也该吃到；限制来源反而会让人以为是 bug。</p>
     */
    @SubscribeEvent
    public static void onOmenVulnerability(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        int stacks = DeathOmen.stacks(event.getEntity());
        if (stacks <= 0) {
            return;
        }
        float before = event.getAmount();
        double multiplier = AssassinRules.omenVulnerability(stacks);
        float after = (float) (before * multiplier);
        event.setAmount(after);
        // 每次受伤都记一条：验收时直接看「层数 / 倍率 / 前后数值」就能确认增伤有没有真的生效
        LOGGER.info("[assassin] 死兆易伤放大 target={} 层数={} 倍率={} {}->{}",
                event.getEntity().getType(), stacks,
                String.format("%.2f", multiplier),
                String.format("%.1f", before), String.format("%.1f", after));
    }

    /**
     * 准星选取：视线锥 ±60°、16 格内、有视线、最近的存活生物。
     *
     * <p>排除玩家：瞬影杀是刺客的 PvE 收割手段，对玩家用会让这东西变成 PvP 秒杀技能。</p>
     */
    private static LivingEntity selectBlinkTarget(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        LivingEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (LivingEntity candidate : player.level().getEntitiesOfClass(LivingEntity.class,
                player.getBoundingBox().inflate(AssassinRules.BLINK_RANGE))) {
            if (!candidate.isAlive() || candidate.isSpectator()) {
                continue;
            }
            // 友善单位不做目标：宠物、队友、村民、动物（0.5.15，与飞刀/处决同一份判定）
            if (isFriendlyTarget(candidate, player)) {
                continue;
            }
            Vec3 to = candidate.getBoundingBox().getCenter().subtract(eye);
            double distance = to.length();
            if (distance < 1.0E-3D || distance > AssassinRules.BLINK_RANGE) {
                continue;
            }
            if (!AssassinRules.withinBlinkCone(to.normalize().dot(look))) {
                continue;
            }
            if (!player.hasLineOfSight(candidate)) {
                continue;
            }
            if (distance < bestDistance) {
                bestDistance = distance;
                best = candidate;
            }
        }
        return best;
    }

    /** 把玩家挪到目标背后（沿目标视线反方向 1.2 格），并转成面向目标。 */
    private static void teleportBehind(ServerPlayer player, LivingEntity target) {
        Vec3 look = target.getLookAngle();
        double dx = -look.x;
        double dz = -look.z;
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4D) {
            // 目标垂直看天/看地时没有有效的水平朝向：沿「玩家→目标」的方向退到背后
            dx = player.getX() - target.getX();
            dz = player.getZ() - target.getZ();
            length = Math.sqrt(dx * dx + dz * dz);
            if (length < 1.0E-4D) {
                dx = 0.0D;
                dz = 1.0D;
                length = 1.0D;
            }
        }
        double x = target.getX() + dx / length * AssassinRules.BLINK_BEHIND_OFFSET;
        double z = target.getZ() + dz / length * AssassinRules.BLINK_BEHIND_OFFSET;
        double y = target.getY();

        // 朝向换算：原版 yaw 以 -Z 为 0°，atan2(dz, dx) 出来的角度要减 90°
        float yaw = (float) Math.toDegrees(Math.atan2(target.getZ() - z, target.getX() - x)) - 90.0F;
        player.teleportTo(player.serverLevel(), x, y, z, yaw, 0.0F);
        LOGGER.info("[assassin] 瞬影杀瞬移 player={} target={} to=({}, {}, {})",
                player.getGameProfile().getName(), target.getType(),
                String.format("%.2f", x), String.format("%.2f", y), String.format("%.2f", z));
    }

    /**
     * 处理「瞬影杀击杀 → 延后 1 tick 交重生处决」的预约。
     *
     * <p>隔这一 tick 是为了等 EF 处理完瞬移的位置同步；同一 tick 调处决会被打断成普通攻击。</p>
     */
    private static void tickPendingBlinkExecute(ServerPlayer player) {
        UUID id = player.getUUID();
        PendingBlinkExecute pending = PENDING_BLINK_EXEC.get(id);
        if (pending == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (now < pending.dueTick()) {
            return;
        }
        // ⚠ 只有「超时」与「目标没了」才丢弃预约。「玩家还不能出招」必须保留、下一 tick 重试，
        //   否则一次不 ready 就把这次处决永久丢掉——真机就是这么静默消失的（日志停在「已让目标进入跪地」）。
        if (now > pending.expireTick()) {
            PENDING_BLINK_EXEC.remove(id);
            return;
        }
        if (!(player.level().getEntity(pending.targetEntityId()) instanceof LivingEntity target)
                || !target.isAlive()) {
            PENDING_BLINK_EXEC.remove(id);
            return;   // 目标已经被别的伤害收掉，不用再演
        }
        // 0.5.16：排队期间玩家可能刚学会灾兆群袭（命令 / 技能点卷轴）。
        // 以「真正执行这一刻」的路由为准——本流派自己的处决（右键 / 瞬影杀击杀 / 这里排队的）
        // 一律换成飞刀（0.5.17 起含 boss）；第三方（重生因耐力条清空自己触发的处决）
        // 不经过这个方法，所以不受影响。
        if (AssassinRules.executionRoute(
                SkillEffects.hasCalamitySwarm(SkillTreeData.learned(player)))
                == AssassinRules.ExecutionRoute.CALAMITY_SWARM) {
            PENDING_BLINK_EXEC.remove(id);
            protectStealth(player, now + AssassinRules.CALAMITY_WATCH_TICKS);
            int thrown = calamitySwarm(player);
            BLINK_KILL_WATCH.put(id, new BlinkKillWatch(target.getId(),
                    now + AssassinRules.CALAMITY_WATCH_TICKS));
            float each = AssassinRules.calamityDamage(
                    (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE));
            player.displayClientMessage(Component.translatable(
                    "isekai.message.calamity_swarm", thrown, String.format("%.1f", each)), true);
            LOGGER.info("[assassin] 排队中的处决改走灾兆群袭 player={} target={} thrown={} damageEach={}",
                    player.getGameProfile().getName(), target.getType(), thrown, each);
            return;
        }
        // 玩家可能还停在上一刀的挥砍动作里：EF 的 canBasicAttack() 为 false 时
        // executeTarget 会直接 return（静默），表现就是「只砍一刀、没有处决」。
        if (!EpicFightBridge.isReadyToAct(player)) {
            return;   // 保留预约、下一 tick 重试
        }

        // 先让目标跪地并停掉 AI，等过渡结束（2 tick）再调处决：
        // 1) EF 播动画会先挂 LinkAnimation 过渡，同一 tick 读到的不是 StaticAnimation；
        // 2) 僵尸 AI 每 tick 覆盖姿态，不停 AI 的话 kneel 永远进不去。
        if (!pending.kneelStarted()) {
            EpicFightBridge.makeExecutable(target);
            PENDING_BLINK_EXEC.put(id, new PendingBlinkExecute(
                    target.getId(), now + 2L, pending.expireTick(), true));
            LOGGER.info("[assassin] 已让目标进入跪地，等过渡结束后演处决 player={} target={}",
                    player.getGameProfile().getName(), target.getType());
            return;
        }
        PENDING_BLINK_EXEC.remove(id);

        // ⚠ 这里绝对不能再调 makeExecutable：刚等完过渡又重播一次，等于把动画重新打成
        //   LinkAnimation（真机就是因此在 kneelStarted 之后仍然 kneelMatch=false）。
        if (EpicFightBridge.isKneeling(target)) {
            // 条件齐了：切战斗模式后交给重生，让它自己挑动画并结算伤害
            EpicFightBridge.ensureBattleMode(player);
            LOGGER.info("[assassin] 处决前置诊断 {}", EpicFightBridge.diagnose(player, target));
            boolean handed = EpicFightBridge.execute(player, target);
            if (handed) {
                applyOmenOnExecution(player, target);
                PENDING_FINISH.put(id, new PendingFinish(target.getId(),
                        now + AssassinRules.EXECUTION_FALLBACK_TICKS, true));
                LOGGER.info("[assassin] 瞬影杀处决动画已发起 player={} target={} fallback={}t 影子状态保持",
                        player.getGameProfile().getName(), target.getType(),
                        AssassinRules.EXECUTION_FALLBACK_TICKS);
                return;
            }
            LOGGER.info("[assassin] 重生处决调用失败，改为手动播动画 player={} target={}",
                    player.getGameProfile().getName(), target.getType());
        }

        // 重生前置始终不满足（真机：目标永远停在 LinkAnimation，isAnimationValid 恒 false）
        // → 直接播它注册好的处决动画，自己结算伤害。视觉与右键处决同一套资源。
        EpicFightBridge.ensureBattleMode(player);
        applyOmenOnExecution(player, target);
        boolean played = EpicFightBridge.playExecutionAnimation(player, target);
        LOGGER.warn("[assassin] 重生前置未满足，手动播处决动画 player={} target={} played={}",
                player.getGameProfile().getName(), target.getType(), played);
        if (!played) {
            playExecutionEffects(player, target);
        }
        // 伤害延后到动画快结束时结算：立刻打死会让处决动作被打断。
        // keepStealth=true：补刀也不破影。
        PENDING_FINISH.put(id, new PendingFinish(target.getId(), now + 20L, true));
    }

    /**
     * 瞬影杀击杀分支「改投飞刀」之后的真死验证：目标在窗口内死了 → 冷却清零（可立即再用）。
     *
     * <p>为什么不能沿用「lethal 预判即清零」：{@code AssassinRules.isLethal} 只是<b>下界估算</b>
     * （目标有护甲/抗性时实际伤害更低），而飞刀还要再走一次 {@code hurt}。预判成功但目标没死时
     * 刷新冷却等于白送一次瞬影杀。这里等飞刀真的打到再说：窗口（{@link AssassinRules#CALAMITY_WATCH_TICKS}）
     * 内目标死亡就刷新，没死就按普通冷却走。</p>
     */
    private static void tickBlinkKillWatch(ServerPlayer player) {
        UUID id = player.getUUID();
        BlinkKillWatch watch = BLINK_KILL_WATCH.get(id);
        if (watch == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (player.level().getEntity(watch.targetEntityId()) instanceof LivingEntity target && target.isAlive()) {
            if (now < watch.expireTick()) {
                return;   // 飞刀还在飞
            }
            BLINK_KILL_WATCH.remove(id);
            LOGGER.info("[assassin] 瞬影杀击杀验证：目标仍存活，冷却按普通规则走 player={}",
                    player.getGameProfile().getName());
            return;
        }
        // 目标已死（或已被移除）→ 击杀成立，冷却清零
        BLINK_KILL_WATCH.remove(id);
        PlayerData.setBlinkReady(player, now);
        LOGGER.info("[assassin] 瞬影杀击杀验证通过（目标已死）→ 冷却清零 player={}",
                player.getGameProfile().getName());
    }

    /**
     * 兜底：重生处决「接了但没生效」时补刀。
     *
     * <p>重生的 {@code executeTarget} 是 void 且内部有前置条件（最常见的是玩家不在 EF 战斗状态，
     * {@code getEntityState().canBasicAttack()} 为 false），不满足就静默什么都不做。这里在
     * {@link AssassinRules#EXECUTION_FALLBACK_TICKS} 之后检查一次：目标还活着就自己补一刀，
     * 保证「按了处决一定有结果」。目标已经死了就什么都不做——让它把动画播完。</p>
     */
    private static void tickPendingFinish(ServerPlayer player) {
        UUID id = player.getUUID();
        PendingFinish pending = PENDING_FINISH.get(id);
        if (pending == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (now < pending.expireTick()) {
            return;
        }
        PENDING_FINISH.remove(id);
        if (!(player.level().getEntity(pending.targetEntityId()) instanceof LivingEntity target)) {
            return;
        }
        if (!target.isAlive()) {
            return;   // 重生已经处决掉了，正常路径
        }
        // 瞬影杀的处决要保隐身：补刀同样开一个 1 tick 的保护窗口，别让这一刀把影子状态破掉
        if (pending.keepStealth()) {
            protectStealth(player, now + 1L);
        }
        target.hurt(player.damageSources().playerAttack(player), target.getHealth() + 1000.0F);
        player.displayClientMessage(Component.translatable(
                "isekai.message.assassin_executed", target.getDisplayName()), true);
        if (pending.keepStealth()) {
            // 瞬影杀手动播完处决动画后的收尾结算：不是「重生失效」，别打误导性的 WARN
            LOGGER.info("[assassin] 瞬影杀处决收尾：动画结束，结算击杀 target={}", target.getType());
        } else {
            LOGGER.warn("[assassin] 重生处决未生效（多半是玩家不在 EF 战斗状态），已补刀 target={}",
                    target.getType());
        }
    }



    /** boss 判定：末影龙 / 凋灵，或最大生命达到阈值。 */
    public static boolean isBoss(LivingEntity entity) {
        return entity instanceof EnderDragon
                || entity instanceof WitherBoss
                || AssassinRules.isBossByHealth(entity.getMaxHealth());
    }

    // ------------------------------------------------------------------
    // 隐身与目标抑制
    // ------------------------------------------------------------------

    /**
     * 这名玩家当前是否「隐身中」：常驻影子形态 或 暗影天性限时，<b>共用同一套隐身实现</b>。
     *
     * <p>判定放在这里而不是各写一遍，是为了让 mixin（可见度归零）、事件（阻断锁目标）、
     * 处决入口、tick 全部走同一份口径——三处各判一次是这类功能最常见的分叉来源。</p>
     */
    public static boolean isStealthActive(ServerPlayer player) {
        return PlayerData.isShadowForm(player) || PlayerData.isInstinctActive(player);
    }

    /**
     * 出手即暴露：处决目标或对任何生物造成伤害时，把影子状态当场破除（0.5.2 新规则）。
     *
     * <p>两种隐身一起破：潜行类能力通识是「攻击就现身」，否则会变成永动隐身。
     * 只改数据 + 清效果，不碰任何别的东西。</p>
     */
    private static void breakStealth(ServerPlayer player, String reason) {
        boolean wasShadow = PlayerData.isShadowForm(player);
        boolean wasInstinct = PlayerData.isInstinctActive(player);
        if (!wasShadow && !wasInstinct) {
            return;
        }
        transitionStealth(player, false, false);
        player.displayClientMessage(Component.translatable("isekai.message.assassin_shadow_broken"), true);
        LOGGER.info("[assassin] 影子状态破除 player={} reason={} wasShadow={} wasInstinct={}",
                player.getGameProfile().getName(), reason, wasShadow, wasInstinct);
    }

    /**
     * 阻断「怪物锁定隐身玩家」——这是目标设置的唯一入口，从源头拦，不靠事后清。
     *
     * <p>只挡「新目标就是隐身玩家」这一种；其它目标照常设置，不干扰原版与世界里的其它模组。</p>
     */
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getNewTarget() instanceof ServerPlayer target)) {
            return;
        }
        if (!isStealthActive(target)) {
            return;
        }
        event.setNewTarget(null);
    }

    // 保留出手时机。受击只在实际扣血时处理，避免被取消的招架打破隐身。
    @SubscribeEvent
    public static void onDealDamage(LivingHurtEvent event) {
        if (event.getSource().getEntity() instanceof ServerPlayer player && event.getEntity() != player) {
            breakUnlessProtected(player, "damage");
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onStealthDamaged(LivingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getAmount() > 0
                && event.getSource().getEntity() != player) {
            breakUnlessProtected(player, "hurt");
        }
    }

    private static void breakUnlessProtected(ServerPlayer player, String reason) {
        Long until = BLINK_IN_PROGRESS.get(player.getUUID());
        if (until == null || player.level().getGameTime() > until) {
            breakStealth(player, reason);
        }
    }

    // 两个来源可以共存。侧键关闭常驻形态时，仍保留未破除的暗影天性。
    private static void transitionStealth(ServerPlayer player, boolean shadow, boolean instinct) {
        boolean before = isStealthActive(player);
        PlayerData.setShadowForm(player, shadow);
        PlayerData.setInstinctActive(player, instinct);
        boolean active = isStealthActive(player);
        if (active) {
            maintainStealth(player);
        } else if (before) {
            releaseInvisibility(player);
            AssassinAttributes.removeSneakSpeed(player);
            BLINK_IN_PROGRESS.remove(player.getUUID());
        }
        if (before != active) {
            broadcastStealth(player);
        }
    }

    // 只记本机制添加的效果实例，不以药水推导刺客状态。原版可能在原实例上延长药水。
    private static final Map<UUID, MobEffectInstance> OWN_EFFECTS = new HashMap<>();

    private static boolean ownsEffect(ServerPlayer player, MobEffectInstance effect) {
        return effect != null && effect == OWN_EFFECTS.get(player.getUUID())
                && effect.getAmplifier() == 0 && !effect.isInfiniteDuration()
                && effect.getDuration() <= INVISIBILITY_DURATION && !effect.isVisible();
    }

    private static void maintainStealth(ServerPlayer player) {
        clearTargets(player);
        MobEffectInstance effect = player.getEffect(MobEffects.INVISIBILITY);
        if (effect == null || (ownsEffect(player, effect) && player.tickCount % INVISIBILITY_REFRESH == 0)) {
            player.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY,
                    INVISIBILITY_DURATION, 0, false, false));
            MobEffectInstance applied = player.getEffect(MobEffects.INVISIBILITY);
            if (applied != null) {
                OWN_EFFECTS.put(player.getUUID(), applied);
            }
        } else if (!ownsEffect(player, effect)) {
            OWN_EFFECTS.remove(player.getUUID());
        }
        if (!player.isInvisible()) {
            player.setInvisible(true);
        }
    }

    private static void releaseInvisibility(ServerPlayer player) {
        if (ownsEffect(player, player.getEffect(MobEffects.INVISIBILITY))) {
            player.removeEffect(MobEffects.INVISIBILITY);
        }
        OWN_EFFECTS.remove(player.getUUID());
        if (!player.hasEffect(MobEffects.INVISIBILITY) && !player.isSpectator()) {
            player.setInvisible(false);
        }
    }

    private static void broadcastStealth(ServerPlayer player) {
        NetworkHandler.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new SyncAssassinStealthPacket(player.getUUID(), isStealthActive(player)));
    }

    private static void syncLifecycle(PlayerEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (isStealthActive(player)) {
                if (!isSkillUsable(player)) {
                    transitionStealth(player, false, false);
                    return;
                }
                maintainStealth(player);
            }
            broadcastStealth(player);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        syncLifecycle(event);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        OWN_EFFECTS.remove(event.getEntity().getUUID());
        BLINK_IN_PROGRESS.remove(event.getEntity().getUUID());
        syncLifecycle(event);
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        syncLifecycle(event);
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
            NetworkHandler.sendToPlayer(viewer, new SyncAssassinStealthPacket(target.getUUID(), isStealthActive(target)));
        }
    }

    @SubscribeEvent
    public static void onStopTracking(PlayerEvent.StopTracking event) {
        if (event.getEntity() instanceof ServerPlayer viewer && event.getTarget() instanceof ServerPlayer target) {
            NetworkHandler.sendToPlayer(viewer, new SyncAssassinStealthPacket(target.getUUID(), false));
        }
    }

    public static boolean anyMobTargeting(ServerPlayer player) {
        List<Mob> mobs = player.level().getEntitiesOfClass(Mob.class,
                player.getBoundingBox().inflate(AssassinRules.DETECT_RADIUS));
        for (Mob mob : mobs) {
            if (mob.isAlive() && mob.getTarget() == player) {
                return true;
            }
        }
        return false;
    }

    /** 把零星锁定清掉（隐身的「不被发现」靠这一步兜底）。 */
    private static void clearTargets(ServerPlayer player) {
        List<Mob> mobs = player.level().getEntitiesOfClass(Mob.class,
                player.getBoundingBox().inflate(AssassinRules.DETECT_RADIUS));
        for (Mob mob : mobs) {
            if (mob.getTarget() == player) {
                mob.setTarget(null);
            }
        }
    }

    // ------------------------------------------------------------------
    // 提示 & 生命周期
    // ------------------------------------------------------------------

    private static void notify(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(key), true);
        LAST_NOTIFY.put(player.getUUID(), player.level().getGameTime());
    }

    private static void notifyThrottled(ServerPlayer player, String key) {
        long now = player.level().getGameTime();
        Long last = LAST_NOTIFY.get(player.getUUID());
        if (last == null || now - last >= AssassinRules.NOTIFY_INTERVAL_TICKS) {
            notify(player, key);
        }
    }

    /** 技能树变化（学习/遗忘/洗点）后立刻重算状态。 */
    public static void reapplySkills(ServerPlayer player) {
        if (isSkillUsable(player)) {
            AssassinAttributes.applyArmorEfficiency(player, SkillEffects.ASSASSIN_ARMOR_EFFICIENCY);
        } else {
            AssassinAttributes.removeArmor(player);
            AssassinAttributes.removeSneakSpeed(player);
            if (isStealthActive(player)) {
                transitionStealth(player, false, false);
            }
        }
    }

    /**
     * 按 UUID 清掉本类全部静态记录（登出时调用）。
     *
     * <p>这些表都只在「当前在线玩家的当前生命周期」里有意义：处决窗口、飞刀验尸、
     * 瞬影杀冷却验证、死兆标记、提示节流……重登后拿到的只会是过期数据
     * （{@code gameTime} 属于同一个存档，但玩家跨维度 / 重连后目标 id 早已被复用）。</p>
     */
    public static void clearPlayer(UUID id) {
        OWN_EFFECTS.remove(id);
        LAST_NOTIFY.remove(id);
        LAST_EXECUTION.remove(id);
        PENDING_FINISH.remove(id);
        BLINK_KILL_WATCH.remove(id);
        PENDING_BLINK_EXEC.remove(id);
        EXTREME_SLASHES.remove(id);
        BLINK_IN_PROGRESS.remove(id);
        OMEN_MARKS.remove(id);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isStealthActive(player)) {
            transitionStealth(player, false, false);
        }
        clearPlayer(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        // 停服 / 退出世界：全部清空。gameTime 按存档独立，留着只会让下一个存档读到旧刻。
        OWN_EFFECTS.clear();
        LAST_NOTIFY.clear();
        LAST_EXECUTION.clear();
        PENDING_FINISH.clear();
        BLINK_KILL_WATCH.clear();
        PENDING_BLINK_EXEC.clear();
        EXTREME_SLASHES.clear();
        BLINK_IN_PROGRESS.clear();
        OMEN_MARKS.clear();
    }

    /** 给命令用的状态快照。 */
    public static String statusLine(ServerPlayer player) {
        Set<String> learned = SkillTreeData.learned(player);
        return String.format(
                "expert=%s shadow=%s charges=%d instinct=%s blink=%s cloak=%s omen=%s armorEff=%.2f sneakSpeed=%s invisible=%s witnessed=%s pb=%s resurrection=%s",
                isExpert(player),
                PlayerData.isShadowForm(player),
                PlayerData.getShadowCharges(player),
                PlayerData.isInstinctActive(player) ? "active" : "off",
                blinkState(player),
                cloakState(player),
                omenState(player),
                AssassinAttributes.armorEfficiency(player),
                AssassinAttributes.hasSneakSpeed(player),
                player.isInvisible(),
                anyMobTargeting(player),
                PerfectBlockBridge.statusLine(),
                EpicFightBridge.statusLine());
    }

    /** 瞬影杀的冷却状态（给命令与状态行共用一份口径）。 */
    public static String blinkState(ServerPlayer player) {
        if (!hasBlinkStrike(player)) {
            return "未学";
        }
        long now = player.level().getGameTime();
        long ready = PlayerData.getBlinkReady(player);
        return now >= ready ? "ready" : ("冷却" + AssassinRules.cooldownSeconds(ready - now) + "s");
    }

    /** 暗影斗篷的冷却状态（给命令与状态行共用一份口径）。 */
    public static String cloakState(ServerPlayer player) {
        if (!hasShadowCloak(player)) {
            return "未学";
        }
        long now = player.level().getGameTime();
        long ready = PlayerData.getCloakReady(player);
        return now >= ready ? "ready" : ("冷却" + AssassinRules.cooldownSeconds(ready - now) + "s");
    }
}
