package com.example.isekai_life.skill;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.entity.ThrownDagger;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.CalamityDaggerFxPacket;
import com.example.isekai_life.network.SyncAssassinStealthPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.AssassinRules.ExtremeSlashOutcome;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectCategory;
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

import java.util.ArrayList;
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
 * 右键背刺、瞬影杀斩杀和反制共用处决调度。Boss 只播玩家动作。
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

    // 服务端主线程独占。双方 UUID 指向同一笔处决，调用第三方事件前先占位。
    private static final Map<UUID, Execution> ACTIVE_EXECUTIONS = new HashMap<>();
    /** 正在手动结算 Boss 3 倍处决伤害的玩家 UUID（仅放行这一发精准伤害，吞掉演出动画自带的攻击判定帧）。 */
    private static UUID applyingBossDamagePlayer;
    /** 当前正在结算的 Boss 处决分段精确伤害值（在 LivingHurtEvent LOWEST 锁回，防止 EF ExecuteAnimation 的 Phase 修改器覆写）。 */
    private static float applyingBossDamageAmount;

    private static final class Execution {
        final ServerPlayer player;
        final LivingEntity target;
        final double anchorY;
        final long start;
        final boolean keepStealth;
        long end;
        boolean nativeTask;
        boolean suppressAnimDamage;
        float[] bossHitDamages;
        float bossTotalDamage;
        int bossHitsDelivered;
        float bossDamageRemaining;
        long lastBossHitTick = -100L;

        Execution(ServerPlayer player, LivingEntity target, boolean keepStealth) {
            this.player = player;
            this.target = target;
            this.keepStealth = keepStealth;
            anchorY = Math.max(player.getY(), target.getY());
            start = player.level().getGameTime();
        }

        void release() {
            ACTIVE_EXECUTIONS.remove(player.getUUID(), this);
            ACTIVE_EXECUTIONS.remove(target.getUUID(), this);
        }
    }

    /**
     * 瞬影杀斩杀或改投飞刀后的「真死验证」：uuid(玩家) → (目标 id, 截止刻)。
     *
     * <p>击杀分支过去用 {@code isLethal} 预判就刷新冷却；改投飞刀后伤害由飞刀在 1–4 tick 后结算，
     * 预判不再等于事实，所以等目标真的死了才刷新冷却（见 {@link #tickBlinkKillWatch}）。</p>
     */
    private static final Map<UUID, BlinkKillWatch> BLINK_KILL_WATCH = new HashMap<>();

    /** 一次待验证的瞬影杀击杀（等待命中帧或飞刀结算）。 */
    private record BlinkKillWatch(int targetEntityId, long expireTick) {
    }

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
        tickExecution(player);
        if (player.level().isClientSide || player.isSpectator()) {
            EXTREME_SLASHES.remove(player.getUUID());
            return;
        }
        releaseDeadOmen(player);
        tickBlinkKillWatch(player);
        if (!player.isAlive()) {
            BLINK_KILL_WATCH.remove(player.getUUID());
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

        // 必须放在下面「显形 → return」之前：这个技能的一生都在显形状态里。
        tickExtremeSlash(player);

        // 潜行移速 +50% 是「暗杀专家」常驻被动，与是否开启影子形态/隐身无关。
        if (player.isShiftKeyDown()) {
            AssassinAttributes.applySneakSpeed(player, SkillEffects.ASSASSIN_SNEAK_SPEED_BONUS);
        } else {
            AssassinAttributes.removeSneakSpeed(player);
        }

        // ---- 隐身激活条件 = 影子形态（常驻开关） 或 暗影天性（一次，出手即破） ----
        if (!isStealthActive(player)) {
            return;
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
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME, net.minecraft.sounds.SoundSource.PLAYERS, 0.7F, 1.35F);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH, player.getX(), player.getY() + 1.0D, player.getZ(), 8, 0.35D, 0.45D, 0.35D, 0.04D);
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

        switch (AssassinRules.resolveShadowKey(shadowForm, PlayerData.isInstinctActive(player), charges, inCombat)) {
            case CLOSE_SHADOW -> {
                // 常驻影子形态或暗影天性隐身中：侧键只负责退出（两者一并关闭），次数一动不动
                transitionStealth(player, false, false);
                player.displayClientMessage(Component.translatable("isekai.message.assassin_shadow_off"), true);
                LOGGER.info("[assassin] 侧键：关闭影子形态 player={} charges={} 未消耗",
                        player.getGameProfile().getName(), charges);
            }
            case USE_INSTINCT -> {
                PlayerData.setShadowCharges(player, charges - 1);
                transitionStealth(player, false, true);
                player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.ILLUSIONER_MIRROR_MOVE, net.minecraft.sounds.SoundSource.PLAYERS, 0.65F, 1.3F);
                player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH, player.getX(), player.getY() + 1.0D, player.getZ(), 10, 0.35D, 0.55D, 0.35D, 0.05D);
                player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.SQUID_INK, player.getX(), player.getY() + 0.9D, player.getZ(), 6, 0.3D, 0.4D, 0.3D, 0.03D);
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
        return player.isAlliedTo(candidate) || TeamRules.isAlliedCompanion(player, candidate)
                || !AssassinRules.isCalamityVictim(self, otherPlayer, owned, hostile);
    }

    /** 身后判定：位置 + 目标视线，全部走 {@link AssassinRules}（客户端/服务端同一份口径）。 */
    public static boolean canExecute(Player player, LivingEntity target) {
        double dx = player.getX() - target.getX();
        double dz = player.getZ() - target.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        Vec3 look = target.getLookAngle();
        return AssassinRules.isBehind(dx, dz, look.x, look.z, distance);
    }

    private static final Map<UUID, Long> EXTREME_SLASHES = new HashMap<>();

    public static boolean hasExtremeSlash(ServerPlayer player) {
        return SkillTreeData.has(player, SkillNode.EXTREME_SLASH);
    }

    public static void extremeSlashByKey(ServerPlayer player) {
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        if (!isSkillUsable(player)) {
            return;   // 非刺客 / 武器不符：静默，不打扰
        }
        if (!player.isAlive() || player.isSpectator() || ACTIVE_EXECUTIONS.containsKey(player.getUUID())) return;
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
        EXTREME_SLASHES.put(player.getUUID(), now);
        PlayerData.setExtremeSlashReady(player, now + AssassinRules.EXTREME_SLASH_COOLDOWN_TICKS);
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.SHIELD_BLOCK,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.7F);
        stanceParticles(player);
        notify(player, "isekai.message.extreme_slash_started");
    }

    private static void stanceParticles(ServerPlayer player) {
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL,
                player.getX(), player.getY() + 1, player.getZ(), 16, 0.4, 0.5, 0.4, 0.12);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBossExecutionAnimAttack(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker)) return;
        Execution run = ACTIVE_EXECUTIONS.get(attacker.getUUID());
        if (run != null && run.suppressAnimDamage && !attacker.getUUID().equals(applyingBossDamagePlayer)) {
            event.setCanceled(true);
            if (run.bossHitDamages != null && event.getEntity() == run.target && run.target.isAlive()
                    && run.bossHitsDelivered < run.bossHitDamages.length) {
                long now = attacker.level().getGameTime();
                if (now - run.lastBossHitTick >= 2L) {
                    int idx = run.bossHitsDelivered++;
                    float segDamage = run.bossHitDamages[idx];
                    run.bossDamageRemaining = Math.max(0.0F, run.bossDamageRemaining - segDamage);
                    run.lastBossHitTick = now;
                    boolean finisher = run.bossHitsDelivered >= run.bossHitDamages.length;
                    LOGGER.info("[assassin] Boss 处决随刀结算第 {}/{} 段 player={} target={} seg={} rem={}",
                            idx + 1, run.bossHitDamages.length, attacker.getGameProfile().getName(),
                            run.target.getType(), segDamage, run.bossDamageRemaining);
                    deliverBossExecutionDamage(attacker, run.target, segDamage, finisher, run.bossTotalDamage);
                    return;
                }
            }
            LOGGER.info("[assassin] 拦截 Boss 处决演出动画多余伤害(Attack) player={} target={} amount={}",
                    attacker.getGameProfile().getName(), event.getEntity().getType(), event.getAmount());
        }
    }

    private static void deliverBossExecutionDamage(
            ServerPlayer player, LivingEntity target, float damage, boolean finisher, float totalDamage) {
        if (damage <= 0.0F || !target.isAlive()) return;
        // EF 处决连段间隔可能短于原版 10 tick 无敌帧，清零以防后续刀刃被无敌帧吞伤。
        target.invulnerableTime = 0;
        applyingBossDamagePlayer = player.getUUID();
        applyingBossDamageAmount = damage;
        try {
            target.hurt(player.damageSources().playerAttack(player), damage);
        } finally {
            applyingBossDamagePlayer = null;
            applyingBossDamageAmount = 0.0F;
        }
        if (finisher) {
            playExecutionEffects(player, target);
            player.displayClientMessage(Component.translatable("isekai.message.assassin_boss_hit",
                    target.getDisplayName(), String.format("%.1f", totalDamage)), true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBossExecutionAnimHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker)) return;
        Execution run = ACTIVE_EXECUTIONS.get(attacker.getUUID());
        if (run != null && run.suppressAnimDamage && !attacker.getUUID().equals(applyingBossDamagePlayer)) {
            LOGGER.info("[assassin] 拦截 Boss 处决演出动画自带伤害(Hurt) player={} target={} amount={}",
                    attacker.getGameProfile().getName(), event.getEntity().getType(), event.getAmount());
            event.setCanceled(true);
        }
    }

    /**
     * EpicFight 在 LivingHurtEvent(NORMAL) 中会读取攻击者当前播放的 {@code ExecuteAnimation} Phase 修改器
     * （例如前几刀 {@code setter(1.0f)}、终结刀附带 15% 最大生命值真伤），即使伤害源是普通 {@code playerAttack}
     * 也会被覆写。此处在 {@code LOWEST}（护甲/抗性结算前）将本段 Boss 处决伤害锁回精确分段值。
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBossExecutionDamageLock(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer attacker)) return;
        if (attacker.getUUID().equals(applyingBossDamagePlayer) && applyingBossDamageAmount > 0.0F) {
            event.setAmount(applyingBossDamageAmount);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onExtremeSlashAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getAmount() <= 0) return;
        Long start = EXTREME_SLASHES.get(player.getUUID());
        if (start == null || !player.isAlive() || player.isSpectator() || isStealthActive(player)
                || !isSkillUsable(player) || !hasExtremeSlash(player)
                || !(event.getSource().getEntity() instanceof LivingEntity attacker)
                || !attacker.isAlive() || attacker.level() != player.level() || attacker.isSpectator()
                || attacker instanceof Player || player.isAlliedTo(attacker)
                || TeamRules.isAlliedCompanion(player, attacker)
                || (attacker instanceof OwnableEntity pet && pet.getOwnerUUID() != null)) return;
        ExtremeSlashOutcome outcome = AssassinRules.extremeSlashOutcome(player.level().getGameTime() - start);
        if (outcome == ExtremeSlashOutcome.EXPIRED) return;

        // 先消耗架势再调用第三方，嵌套伤害事件不能重复反制。
        EXTREME_SLASHES.remove(player.getUUID());
        event.setCanceled(true);
        boolean perfect = outcome == ExtremeSlashOutcome.PERFECT;
        boolean started = dispatchExecution(player, attacker, perfect);
        if (perfect) transitionStealth(player, true, false);
        if (started) notify(player, perfect ? "isekai.message.extreme_slash_perfect"
                : "isekai.message.extreme_slash_parry");
    }

    private static void tickExtremeSlash(ServerPlayer player) {
        Long start = EXTREME_SLASHES.get(player.getUUID());
        if (start == null) return;
        long elapsed = player.level().getGameTime() - start;
        if (AssassinRules.extremeSlashOutcome(elapsed) == ExtremeSlashOutcome.EXPIRED) {
            EXTREME_SLASHES.remove(player.getUUID());
            PlayerData.setExtremeSlashReady(player, start + AssassinRules.EXTREME_SLASH_COOLDOWN_TICKS / 2);
            notify(player, "isekai.message.extreme_slash_timeout");
        } else if (elapsed % 3 == 0) {
            stanceParticles(player);
        }
    }

    public static String extremeSlashState(ServerPlayer player) {
        if (!hasExtremeSlash(player)) {
            return "未学";
        }
        long now = player.level().getGameTime();
        long ready = PlayerData.getExtremeSlashReady(player);
        if (EXTREME_SLASHES.containsKey(player.getUUID())) return "反制架势";
        if (now < ready) {
            return "冷却" + AssassinRules.cooldownSeconds(ready - now) + "s";
        }
        return "ready";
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
        if (busy(player, target)) return;
        LAST_EXECUTION.put(id, now);
        breakStealth(player, "execute");

        // 灾兆群袭（0.5.14）：与死兆互斥的另一条分支——<b>隐身右键背刺与瞬影杀斩杀</b>换成飞刀。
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

        dispatchExecution(player, target, false);
    }

    private static boolean busy(ServerPlayer player, LivingEntity target) {
        if (!ACTIVE_EXECUTIONS.containsKey(player.getUUID())
                && !ACTIVE_EXECUTIONS.containsKey(target.getUUID())) return false;
        notify(player, "isekai.message.execution_busy");
        return true;
    }

    private static boolean dispatchExecution(ServerPlayer player, LivingEntity target, boolean keepStealth) {
        if (!target.isAlive() || busy(player, target)) return false;
        Execution run = new Execution(player, target, keepStealth);
        ACTIVE_EXECUTIONS.put(player.getUUID(), run);
        ACTIVE_EXECUTIONS.put(target.getUUID(), run);
        try {
            EpicFightBridge.ensureBattleMode(player);
            if (isExecutionBoss(target)) {
                // 不创建 CE 任务，也不给异形 Boss 套受刑者骨架；随玩家侧演出动画的每一刀真实命中帧分段出伤，总伤精准等于 3× 攻击力。
                float attackDamage = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
                float totalDamage = AssassinRules.bossExecutionDamage(attackDamage);
                int phases = EpicFightBridge.playPlayerExecutionAnimationPhases(player);
                applyOmenOnExecution(player, target);
                if (phases > 0) {
                    run.suppressAnimDamage = true;
                    run.bossHitDamages = AssassinRules.bossExecutionHitDamages(attackDamage, phases);
                    run.bossTotalDamage = totalDamage;
                    run.bossDamageRemaining = totalDamage;
                    run.end = run.start + 65L;
                } else {
                    run.end = run.start + 5L;
                    deliverBossExecutionDamage(player, target, totalDamage, true, totalDamage);
                }
                return true;
            }

            int ticks = CombatEvolutionBridge.forceExecute(player, target);
            if (ticks == CombatEvolutionBridge.REJECTED) {
                notify(player, "isekai.message.execution_blocked");
                return false;
            }
            if (ticks == CombatEvolutionBridge.UNSUPPORTED) {
                playExecutionEffects(player, target);
                target.hurt(player.damageSources().playerAttack(player), target.getHealth() + 1000.0F);
            } else {
                run.nativeTask = true;
                run.end = run.start + ticks + 5L;
            }
            applyOmenOnExecution(player, target);
            player.displayClientMessage(Component.translatable(
                    "isekai.message.assassin_executed", target.getDisplayName()), true);
            return true;
        } finally {
            if (run.end == 0 || !target.isAlive()) run.release();
        }
    }

    private static void tickExecution(ServerPlayer player) {
        Execution run = ACTIVE_EXECUTIONS.get(player.getUUID());
        if (run == null) return;
        long now = player.level().getGameTime();
        if (!player.isAlive() || player.isSpectator() || run.player != player || !run.target.isAlive()
                || run.target.isRemoved() || run.target.level() != player.level() || now >= run.end
                || (run.nativeTask && now > run.start + 1 && !CombatEvolutionBridge.executing(player, run.target))) {
            // 若 Boss 处决动画自然结束但因位移导致部分挥砍挥空，在收尾帧兜底补齐剩余伤害，确保总伤不亏损。
            if (now >= run.end && run.bossHitDamages != null && run.bossDamageRemaining > 0.01F
                    && player.isAlive() && !player.isSpectator()
                    && run.target.isAlive() && !run.target.isRemoved() && run.target.level() == player.level()) {
                float remaining = run.bossDamageRemaining;
                run.bossDamageRemaining = 0.0F;
                run.bossHitsDelivered = run.bossHitDamages.length;
                LOGGER.info("[assassin] Boss 处决动画结束兜底补齐剩余伤害 player={} target={} rem={}",
                        player.getGameProfile().getName(), run.target.getType(), remaining);
                deliverBossExecutionDamage(player, run.target, remaining, true, run.bossTotalDamage);
            }
            run.release();
            return;
        }
        guardHeight(player, run.anchorY);
        guardHeight(run.target, run.anchorY);
    }

    private static void guardHeight(LivingEntity entity, double anchorY) {
        Vec3 velocity = entity.getDeltaMovement();
        double rise = entity.getY() - anchorY;
        if (rise <= 1.5 && velocity.y <= 0.8) return;
        if (rise > 1.5 && !entity.level().getBlockCollisions(entity,
                entity.getBoundingBox().move(0, -0.15, 0)).iterator().hasNext()) {
            double drop = Math.min(0.75, rise);
            if (!entity.level().getBlockCollisions(entity,
                    entity.getBoundingBox().expandTowards(0, -drop, 0)).iterator().hasNext()) {
                entity.teleportTo(entity.getX(), entity.getY() - drop, entity.getZ());
                entity.fallDistance = 0;
            }
        } else if (velocity.y <= 0.8) return;
        if (velocity.y > 0) {
            entity.setDeltaMovement(velocity.x, 0, velocity.z);
            entity.hurtMarked = true;
        }
    }

    private static void playExecutionEffects(ServerPlayer player, LivingEntity target) {
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, true);
        player.level().playSound(null, target.blockPosition(),
                net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_CRIT,
                net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.55F);
        if (player.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            serverLevel.sendParticles(new net.minecraft.core.particles.BlockParticleOption(
                    net.minecraft.core.particles.ParticleTypes.BLOCK,
                    net.minecraft.world.level.block.Blocks.REDSTONE_BLOCK.defaultBlockState()),
                    target.getX(), target.getY() + target.getBbHeight() * 0.6D, target.getZ(),
                    18, 0.25D, 0.3D, 0.25D, 0.12D);
        }
    }

    // ------------------------------------------------------------------
    // 灾兆群袭（死兆的互斥分支，0.5.14）：非 boss 处决 → 5 格内所有单位各吃一把飞刀
    // ------------------------------------------------------------------

    private static int calamitySwarm(ServerPlayer player) {
        float damage = AssassinRules.calamityDamage((float) player.getAttributeValue(Attributes.ATTACK_DAMAGE));
        EpicFightBridge.ensureBattleMode(player);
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

        List<CalamityDaggerFxPacket.Target> shots = new ArrayList<>(targets.size());
        for (LivingEntity target : targets) {
            ThrownDagger knife = new ThrownDagger(player.level());
            knife.throwFrom(player, dagger, target, damage);
            if (!player.level().addFreshEntity(knife)) continue;
            Vec3 center = target.getBoundingBox().getCenter();
            shots.add(new CalamityDaggerFxPacket.Target(target.getId(), center.x, center.y, center.z,
                    AssassinRules.calamityFlightTicks(knife.position().distanceTo(center)),
                    shots.size() % 2 == 0 ? 1F : -1F));
        }
        NetworkHandler.CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> player),
                new CalamityDaggerFxPacket(player.getId(), dagger, ThrownDagger.HOVER_TICKS, shots));
        return shots.size();
    }

    // ------------------------------------------------------------------
    // 瞬影杀（第三个天赋，主动技能）
    // ------------------------------------------------------------------

    /**
     * 瞬影杀 / 处决动画期间的「保护窗口」：uuid → 到期刻。
     *
     * <p>击杀分支要求「本次飞刀不破除隐身」，而 {@link #onDealDamage} 会在任意伤害后破影。
     * 飞刀伤害可能落在后续 tick，所以这里存的是<b>到期刻</b>而不是一个同步开关：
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
     *   <li>若这次伤害足以击杀目标 → 尝试处决，保留隐身，确认目标死亡后清零冷却；</li>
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

        if (busy(player, target)) return;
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
            if (dispatchExecution(player, target, true)) {
                Execution run = ACTIVE_EXECUTIONS.get(player.getUUID());
                if (run != null) {
                    // 覆盖整段处决动画窗口，防止挥刀擦伤旁边小怪意外打破「瞬影杀击杀保留隐身」。
                    protectStealth(player, run.end);
                }
                BLINK_KILL_WATCH.put(player.getUUID(), new BlinkKillWatch(target.getId(),
                        run == null ? now + 1 : run.end));
            }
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

        List<MobEffectInstance> harmful = new ArrayList<>();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                harmful.add(effect);
            }
        }
        boolean wasOnFire = player.isOnFire();
        boolean wasFrozen = player.getTicksFrozen() > 0;
        if (!AssassinRules.isCloakUseful(isStealthActive(player), harmful.size(), wasOnFire, wasFrozen)) {
            player.displayClientMessage(Component.translatable("isekai.message.cloak_unnecessary"), true);
            return;
        }

        int cleared = clearHarmfulEffects(player);
        // 立刻进入隐身：直接开启常驻影子形态，复用既有实现（隐身 / 破影 / 处决 / HUD 同一条链路）
        transitionStealth(player, true, PlayerData.isInstinctActive(player));
        PlayerData.setCloakReady(player, now + AssassinRules.CLOAK_COOLDOWN_TICKS);
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.ILLUSIONER_CAST_SPELL, net.minecraft.sounds.SoundSource.PLAYERS, 0.85F, 0.95F);
        player.level().playSound(null, player.blockPosition(), net.minecraft.sounds.SoundEvents.PHANTOM_FLAP, net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 0.8F);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.DRAGON_BREATH, player.getX(), player.getY() + 0.95D, player.getZ(), 18, 0.45D, 0.55D, 0.45D, 0.06D);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH, player.getX(), player.getY() + 1.0D, player.getZ(), 16, 0.45D, 0.6D, 0.45D, 0.08D);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0D, player.getZ(), 16, 0.4D, 0.6D, 0.4D, 0.12D);
        player.displayClientMessage(
                Component.translatable("isekai.message.cloak_activated", cleared), true);
        LOGGER.info("[assassin] 暗影斗篷发动 player={} 清除负面效果={} 已进入影子形态 冷却={}t",
                player.getGameProfile().getName(), cleared, AssassinRules.CLOAK_COOLDOWN_TICKS);
    }

    /** 清掉所有「有害」分类的药水效果、着火与冻伤，返回清掉的个数。 */
    private static int clearHarmfulEffects(ServerPlayer player) {
        List<MobEffectInstance> harmful = new ArrayList<>();
        for (MobEffectInstance effect : player.getActiveEffects()) {
            if (effect.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                harmful.add(effect);
            }
        }
        boolean wasOnFire = player.isOnFire();
        boolean wasFrozen = player.getTicksFrozen() > 0;
        for (MobEffectInstance effect : harmful) {
            player.removeEffect(effect.getEffect());
        }
        int cleared = harmful.size();
        if (wasOnFire) {
            player.clearFire();
            cleared++;
        }
        if (wasFrozen) {
            player.setTicksFrozen(0);
            cleared++;
        }
        return cleared;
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
     * 死兆：标记准星目标；标记挂上后锁定到自然结束，不会因再次按键而取消。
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

        releaseDeadOmen(player);
        OmenMark mark = OMEN_MARKS.get(player.getUUID());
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

        LivingEntity target = selectBlinkTarget(player);
        if (target == null) {
            player.displayClientMessage(Component.translatable("isekai.message.death_omen_no_target"), true);
            LOGGER.info("[assassin] 死兆：准星没有可标记的目标 player={}",
                    player.getGameProfile().getName());
            return;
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
        player.level().playSound(null, target.blockPosition(),
                net.minecraft.sounds.SoundEvents.RESPAWN_ANCHOR_CHARGE,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.75F, 0.65F);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH,
                target.getX(), target.getY() + target.getBbHeight() * 0.6D, target.getZ(),
                14, 0.35D, 0.45D, 0.35D, 0.06D);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.CRIMSON_SPORE,
                target.getX(), target.getY() + target.getBbHeight() * 0.6D, target.getZ(),
                18, 0.4D, 0.5D, 0.4D, 0.05D);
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
     * <p>处决伤害可能是异步结算的（CE 动画命中帧），所以不能只在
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
        int stacks = DeathOmen.addStack(target, mark.expireTick());
        player.level().playSound(null, target.blockPosition(),
                net.minecraft.sounds.SoundEvents.WITHER_HURT,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.6F, 1.35F);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.DAMAGE_INDICATOR,
                target.getX(), target.getY() + target.getBbHeight() * 0.6D, target.getZ(),
                6, 0.3D, 0.35D, 0.3D, 0.05D);
        player.serverLevel().sendParticles(net.minecraft.core.particles.ParticleTypes.WITCH,
                target.getX(), target.getY() + target.getBbHeight() * 0.6D, target.getZ(),
                8, 0.3D, 0.35D, 0.3D, 0.04D);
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
        // 高频受击路径：降为 debug，避免正常战斗刷屏；排查时再按需开启
        LOGGER.debug("[assassin] 死兆易伤放大 target={} 层数={} 倍率={} {}->{}",
                event.getEntity().getType(), stacks,
                String.format("%.2f", multiplier),
                String.format("%.1f", before), String.format("%.1f", after));
    }

    /**
     * 准星选取：视线锥 ±60°、16 格内、有视线、排除友善单位，按<b>准星夹角优先</b>（夹角接近时优先近处）选目标。
     *
     * <p>排除玩家：瞬影杀是刺客的 PvE 收割手段，对玩家用会让这东西变成 PvP 秒杀技能。</p>
     */
    private static LivingEntity selectBlinkTarget(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        LivingEntity best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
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
            double dot = to.normalize().dot(look);
            if (!AssassinRules.withinBlinkCone(dot)) {
                continue;
            }
            if (!player.hasLineOfSight(candidate)) {
                continue;
            }
            // 准星指向占主导权重，距离只做 0.15 轻量平局修正，避免边缘近怪抢掉准星正对的残血目标。
            double score = dot - (distance / AssassinRules.BLINK_RANGE) * 0.15D;
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    /** 把玩家安全挪到目标背后（带防穿墙碰撞探测 + 起止点暗影粒子与瞬步音效），并转成面向目标。 */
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
        double bx = dx / length;
        double bz = dz / length;

        // 起步点暗影残影与音效
        spawnBlinkParticles(player.serverLevel(), player.getX(), player.getY(), player.getZ());
        player.level().playSound(null, player.blockPosition(),
                net.minecraft.sounds.SoundEvents.ENDERMAN_TELEPORT,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.65F, 1.35F);

        Vec3 dest = findSafeBlinkSpot(player, target, bx, bz);
        // 朝向换算：原版 yaw 以 -Z 为 0°，atan2(dz, dx) 出来的角度要减 90°
        double faceDx = target.getX() - dest.x;
        double faceDz = target.getZ() - dest.z;
        float yaw = (faceDx * faceDx + faceDz * faceDz > 1.0E-4D)
                ? (float) Math.toDegrees(Math.atan2(faceDz, faceDx)) - 90.0F
                : target.getYRot();
        player.teleportTo(player.serverLevel(), dest.x, dest.y, dest.z, yaw, 0.0F);
        player.fallDistance = 0.0F;
        spawnBlinkParticles(player.serverLevel(), dest.x, dest.y, dest.z);
        LOGGER.info("[assassin] 瞬影杀瞬移 player={} target={} to=({}, {}, {})",
                player.getGameProfile().getName(), target.getType(),
                String.format("%.2f", dest.x), String.format("%.2f", dest.y), String.format("%.2f", dest.z));
    }

    /** 依次探测背后/近距背后/侧后方/台阶等安全无碰撞落点，全被封死时兜底落到目标同位置不穿墙。 */
    private static Vec3 findSafeBlinkSpot(ServerPlayer player, LivingEntity target, double bx, double bz) {
        double[][] candidates = {
                {0.0D, AssassinRules.BLINK_BEHIND_OFFSET, 0.0D},
                {0.0D, 0.8D, 0.0D},
                {0.0D, AssassinRules.BLINK_BEHIND_OFFSET, 1.0D},
                {Math.toRadians(35.0D), 1.1D, 0.0D},
                {Math.toRadians(-35.0D), 1.1D, 0.0D},
                {Math.toRadians(35.0D), 1.1D, 1.0D},
                {Math.toRadians(-35.0D), 1.1D, 1.0D},
                {Math.toRadians(70.0D), 1.0D, 0.0D},
                {Math.toRadians(-70.0D), 1.0D, 0.0D}
        };
        net.minecraft.world.phys.AABB baseBox = player.getBoundingBox();
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();
        for (double[] c : candidates) {
            double cos = Math.cos(c[0]);
            double sin = Math.sin(c[0]);
            double rx = bx * cos - bz * sin;
            double rz = bx * sin + bz * cos;
            double cx = target.getX() + rx * c[1];
            double cy = target.getY() + c[2];
            double cz = target.getZ() + rz * c[1];
            net.minecraft.world.phys.AABB box = baseBox.move(cx - px, cy - py, cz - pz);
            if (player.serverLevel().noCollision(player, box)) {
                return new Vec3(cx, cy, cz);
            }
        }
        return new Vec3(target.getX(), target.getY(), target.getZ());
    }

    private static void spawnBlinkParticles(net.minecraft.server.level.ServerLevel level, double x, double y, double z) {
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.PORTAL,
                x, y + 0.9D, z, 14, 0.25D, 0.45D, 0.25D, 0.08D);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.SQUID_INK,
                x, y + 0.9D, z, 8, 0.2D, 0.35D, 0.2D, 0.03D);
    }

    /** 仅实际死亡刷新瞬影杀，不把 CE 拒绝或超时算作击杀。 */
    private static void tickBlinkKillWatch(ServerPlayer player) {
        UUID id = player.getUUID();
        BlinkKillWatch watch = BLINK_KILL_WATCH.get(id);
        if (watch == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (!(player.level().getEntity(watch.targetEntityId()) instanceof LivingEntity target)) {
            BLINK_KILL_WATCH.remove(id);
            return;
        }
        if (target.isAlive()) {
            if (now < watch.expireTick()) {
                return;
            }
            BLINK_KILL_WATCH.remove(id);
            LOGGER.info("[assassin] 瞬影杀击杀验证：目标仍存活，冷却按普通规则走 player={}",
                    player.getGameProfile().getName());
            return;
        }
        // 目标已死→ 击杀成立，冷却清零
        BLINK_KILL_WATCH.remove(id);
        PlayerData.setBlinkReady(player, now);
        if (isStealthActive(player)) {
            player.displayClientMessage(Component.translatable("isekai.message.blink_kill", target.getDisplayName()), true);
        }
        LOGGER.info("[assassin] 瞬影杀击杀验证通过（目标已死）→ 冷却清零 player={}",
                player.getGameProfile().getName());
    }

    // 补齐 CE 的 Forge Boss 标签和本服配置，不改变其它职业共用的血量规则。
    static boolean isExecutionBoss(LivingEntity target) {
        return target.getType().is(net.minecraftforge.common.Tags.EntityTypes.BOSSES)
                || BossProgressionHandler.isBossEntity(target);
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
            Execution run = ACTIVE_EXECUTIONS.get(player.getUUID());
            if (run != null && run.keepStealth && run.target == event.getEntity()) return;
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
            EXTREME_SLASHES.remove(player.getUUID());
            if (!before) {
                clearTargets(player);
            }
            maintainStealth(player);
        } else if (before) {
            releaseInvisibility(player);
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
        if (player.tickCount % 5 == 0) {
            clearTargets(player);
        }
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
        if (!hasDeathOmen(player)) {
            OMEN_MARKS.remove(player.getUUID());
        }
        if (isSkillUsable(player)) {
            AssassinAttributes.applyArmorEfficiency(player, SkillEffects.ASSASSIN_ARMOR_EFFICIENCY);
            if (!hasShadowInstinct(player)) {
                if (PlayerData.getShadowCharges(player) > 0) {
                    PlayerData.setShadowCharges(player, 0);
                }
                if (PlayerData.isInstinctActive(player)) {
                    transitionStealth(player, PlayerData.isShadowForm(player), false);
                }
            }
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
        Execution run = ACTIVE_EXECUTIONS.get(id);
        if (run != null) run.release();
        BLINK_KILL_WATCH.remove(id);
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
        ACTIVE_EXECUTIONS.clear();
        BLINK_KILL_WATCH.clear();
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
