package com.example.isekai_life.berserker;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.SyncBerserkerPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.SkillEffects;
import com.example.isekai_life.skill.SkillTreeData;
import com.example.isekai_life.skill.SkillTreeHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 「无惧痛苦」的全部运行时逻辑。
 *
 * <h2>伤害链路（已用 Forge 1.20.1 字节码实证，不是猜的）</h2>
 * <pre>
 * LivingEntity#actuallyHurt(source, amount):
 *   amount = ForgeHooks.onLivingHurt(...)                 ← LivingHurtEvent：护甲减免【之前】
 *   if (amount &lt;= 0) return;
 *   amount = getDamageAfterArmorAbsorb(...)                ← 护甲减免
 *   amount = getDamageAfterMagicAbsorb(...)                ← 保护附魔减免
 *   ...吸收心（金苹果）结算，得到 remaining...
 *   amount = ForgeHooks.onLivingDamage(this, source, remaining)   ← LivingDamageEvent：全部减免【之后】
 *   if (amount != 0) { setHealth(getHealth() - amount); ... }
 * </pre>
 *
 * <p>所以池子必须拦在 {@link LivingDamageEvent}：此时拿到的 {@code event.getAmount()}
 * 就是「最终要扣的血」。在这个点上扣池、把剩下的写回事件，剩余量直接进原版 {@code setHealth}，
 * 不需要接管任何原版逻辑。</p>
 *
 * <p>⚠ 坑：如果拦在 {@code LivingHurtEvent}，池子扣的是护甲和附魔减免<b>之前</b>的原始伤害，
 * 戴保护 IV 的玩家会看到「开了技能掉得比不开还快三倍」——数字全对，口径全错，日志里看不出来。</p>
 *
 * <h2>为什么所有事件都判 {@code level().isClientSide}</h2>
 * 单人游戏里客户端也跑同一套 Forge 事件总线。漏判一次就会变成「客户端也扣池子」，
 * 表现是池子掉得飞快且服务端数字对不上。这类 bug 在双端日志里都正常，只能靠纪律防。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BerserkerHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/berserker");

    /** 每秒回填上限的账本：uuid → [秒戳, 本秒已回]。perSecondCap=0 时不使用。 */
    private static final Map<UUID, double[]> SECOND_LEDGER = new HashMap<>();
    /** 脏标记：池子/上限/血誓变了就置位，下一个 tick 发同步包。 */
    private static final Set<UUID> DIRTY = new HashSet<>();
    /** 上次同步的游戏刻，用于兜底周期同步。 */
    private static final Map<UUID, Long> LAST_SYNC = new HashMap<>();

    /** 上方 {@link #LAST_SYNC} 的兜底间隔（tick）。 */
    private static final long SYNC_INTERVAL_TICKS = 20L;
    /** 池上限重算间隔（tick）。10 tick = 0.5 秒，换装备后最迟半秒跟上。 */
    private static final int CAP_RECOMPUTE_INTERVAL = 10;

    private BerserkerHandler() {
    }

    // ==================================================================
    // 血誓的授予与取消
    // ==================================================================

    /**
     * 刻印一条血誓。所有失败路径都「只提示、不改状态」。
     *
     * @return 是否真的改变了状态
     */
    public static boolean signOath(ServerPlayer player, BloodOath oath) {
        PlayerData.ensureInitialised(player);
        if (!oath.isReal()) {
            player.displayClientMessage(Component.translatable("isekai.message.oath_invalid"), true);
            return false;
        }
        // 目录里有、机制还没做（剑士/刺客/牧师/游侠）：这是硬拦截，不是 UI 提示。
        // 客户端按钮已经禁用，但「客户端说的不算」——改包或旧客户端都能绕过按钮，
        // 而一旦刻上一条没有机制的血誓，玩家会以为模组坏了。
        if (!oath.isAvailable()) {
            player.displayClientMessage(Component.translatable("isekai.message.oath_locked",
                    oath.displayName()), true);
            return false;
        }
        BloodOath current = PlayerData.getOath(player);
        if (current == oath) {
            // 幂等：重复刻同一条不扣点、不重置池子（会诊明确要求）
            player.displayClientMessage(Component.translatable("isekai.message.oath_already",
                    oath.displayName()), true);
            return false;
        }
        if (current.isReal()) {
            player.displayClientMessage(Component.translatable("isekai.message.oath_slot_taken",
                    current.displayName()), true);
            return false;
        }
        int points = PlayerData.getPoints(player);
        if (points < oath.pointCost()) {
            player.displayClientMessage(Component.translatable("isekai.message.not_enough_points",
                    oath.pointCost(), points), true);
            return false;
        }

        PlayerData.setPoints(player, points - oath.pointCost());
        PlayerData.setOath(player, oath);
        PlayerData.setPool(player, 0.0D);

        // 2.0.1：换血誓必须换掉技能树。真机上出现过「血誓切到刺客、已学里还留着狂战士的
        // unbreakable」——效果不生效但白占点数，玩家会当成 bug。这里把不属于新血誓的节点
        // 作废并退还它们的点数（同职业内的节点原样保留）。
        int staleNodes = SkillTreeData.countForeign(player, oath);
        int refunded = SkillTreeData.pruneToJob(player, oath);
        if (staleNodes > 0) {
            player.displayClientMessage(Component.translatable("isekai.message.oath_tree_pruned",
                    staleNodes, refunded), true);
        }

        // 2.0 起「护甲换血」挂在技能树的根节点上：刻印只负责解锁技能树，
        // 效果要等玩家在技能树里学了根节点才出现。这里调用 reapplySkills，
        // 它会按「是否学过根节点」决定挂不挂护甲压制。
        SkillTreeData.ensureDefaults(player);
        reapplySkills(player);
        // 魔法师的定位魔符解锁状态跟着血誓走：刻印成魔法师后要立刻出现在法术书里。
        com.example.isekai_life.glyph.GlyphHandler.reapplySkills(player);

        player.displayClientMessage(Component.translatable("isekai.message.oath_signed",
                oath.displayName()), true);
        player.displayClientMessage(Component.translatable("isekai.message.oath_signed_hint"), true);
        return true;
    }

    /** 取消当前血誓，退还点数并立刻恢复护甲减伤。 */
    public static boolean clearOath(ServerPlayer player) {
        PlayerData.ensureInitialised(player);
        BloodOath current = PlayerData.getOath(player);
        if (!current.isReal()) {
            player.displayClientMessage(Component.translatable("isekai.message.oath_none"), true);
            return false;
        }
        PlayerData.setOath(player, BloodOath.NONE);
        com.example.isekai_life.skill.RangerTrapHandler.clearAndSync(player);
        com.example.isekai_life.skill.BeastStableHandler.stashIfIneligible(player);
        PlayerData.setPoints(player, PlayerData.getPoints(player) + current.pointCost());
        PlayerData.setPool(player, 0.0D);
        PlayerData.setCap(player, 0.0D);

        // 2.0.1：撤销血誓 = 技能树作废、技能点全额退还。不清的话旧职业的节点会一直躺在
        // 已学列表里（真机：血誓是刺客，`isekai:skills` 里还有狂战士的 unbreakable），
        // 换职业后白占点数，玩家会以为「点数丢了」。
        int treeRefund = SkillTreeData.resetTree(player);
        if (treeRefund > 0) {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.oath_tree_cleared", treeRefund), true);
        }
        // 刺客那边有自己的修饰器/隐身/影子形态，换血誓后用它的入口统一摘干净
        com.example.isekai_life.skill.AssassinHandler.reapplySkills(player);
        // 取消血誓后天赋全部作废：法术书里已解锁的定位魔符要一起收回，否则留着点了不生效的格子
        com.example.isekai_life.glyph.GlyphHandler.reapplySkills(player);

        BerserkerAttributes.removeArmorNull(player);
        // P1-2：狂战士新增的移速/攻速/击退抗性修饰器一并摘掉，
        // 否则取消血誓后玩家还带着嗜血/困兽之怒的加值。
        BerserkerP1Handler.clearAttributes(player);
        markDirty(player);
        syncNow(player);

        player.displayClientMessage(Component.translatable("isekai.message.oath_cleared",
                current.displayName()), true);
        return true;
    }

    // ==================================================================
    // 核心：伤害结算
    // ==================================================================

    /**
     * 最低优先级 = 最后一个执行，读到的 {@code getAmount()} 是其它模组全部改完的最终值。
     *
     * <p>同时处理两件事，顺序有意为之：</p>
     * <ol>
     *   <li><b>先让目标玩家的池子吃伤害</b>——这一步会改写 {@code event.getAmount()}</li>
     *   <li><b>再结算攻击者的回填</b>——读的是改写后的值，所以「攻击者只按真正打掉的血回填」</li>
     * </ol>
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (event.isCanceled()) {
            return;
        }
        float amount = event.getAmount();
        if (amount <= 0.0F) {
            return;
        }
        LivingEntity target = event.getEntity();
        if (target.level().isClientSide) {
            return;
        }

        // ---- 1) 目标自己：池子先扣 ----
        if (target instanceof ServerPlayer victim) {
            absorbIntoPool(victim, event);
        }

        // ---- 2) 攻击者：按实际掉血回填 ----
        DamageSource source = event.getSource();
        Entity attacker = source.getEntity();
        if (attacker instanceof ServerPlayer striker && striker != target) {
            boolean pvpAllowed = Config.PVP_RECOVERY.get() || !(target instanceof Player);
            if (pvpAllowed) {
                grantRecovery(striker, target, event);
            }
        }
    }

    /** 池子吸收一次伤害；剩余量写回事件，继续走原版扣血。 */
    private static void absorbIntoPool(ServerPlayer player, LivingDamageEvent event) {
        // P1-2：暴食之血已经取消伤害、血爆无敌帧也不该吃伤害。这里再挡一道，
        // 避免「明明无敌，额外血池却被白扣」——数字对不上，日志里却看不出哪一步扣的。
        if (BerserkerP1Handler.isInvulnerableOrGluttonous(player)) {
            return;
        }
        if (!isSkillActive(player)) {
            return;
        }
        double pool = PlayerData.getPool(player);
        if (pool <= 0.0D) {
            return;
        }
        float damage = event.getAmount();
        double absorbed = BerserkerMath.absorb(pool, damage);
        if (absorbed <= 0.0D) {
            return;
        }
        PlayerData.setPool(player, pool - absorbed);
        event.setAmount((float) Math.max(0.0D, (double) damage - absorbed));
        markDirty(player);

        if (Config.DEBUG_LOG.get()) {
            LOGGER.info("[absorb] player={} damage={} absorbed={} remaining={} pool={}/{}",
                    player.getGameProfile().getName(), damage, absorbed, event.getAmount(),
                    pool - absorbed, PlayerData.getCap(player));
        }
    }

    /**
     * 造成伤害后的结算，按形态分流：
     * <ul>
     *   <li>无惧痛苦 → 按「实际掉血」等额回填额外血量池；</li>
     *   <li>血魔之怒 → 按「实际掉血」的 50% 直接治疗生命值（不进池子，池子在这个形态是 0）。</li>
     * </ul>
     *
     * <p>两种形态都先过同一道<b>超杀钳制</b>：目标只剩 1 点血时，40 点伤害实际只掉了 1 点。
     * 不做这一步，刷怪塔里一刀回满血/回满池，上线第一天就会被发现。</p>
     */
    private static void grantRecovery(ServerPlayer player, LivingEntity target, LivingDamageEvent event) {
        SkillEffects.Mode mode = modeOf(player);
        if (mode == SkillEffects.Mode.NONE) {
            return;
        }
        float amount = event.getAmount();
        if (amount <= 0.0F) {
            return;
        }

        // 超杀钳制：目标只剩 1 点血时，40 点伤害实际只掉了 1 点。
        // 注意这里不用再减吸收心——LivingDamageEvent 传进来的值已经扣过吸收了。
        float effective = BerserkerMath.effectiveDamage(amount, target.getHealth());
        if (effective <= 0.0F) {
            return;
        }

        Set<String> learned = SkillTreeData.learned(player);

        if (mode == SkillEffects.Mode.BLOOD_DEMON) {
            // 血魔之怒：造成伤害转化生命值；
            // 学了「鲜血代偿」后这个比例随已损失生命上浮（满血 ×1.0 → 半血 ×1.5 → 残血 ×2.0）；
            // 学了「猩红残影」后，满血时吸出来的溢出量转成血盾（上限 30% 最大生命）。
            // ⚠ 血量必须在 heal 之前采样：先 heal 再算，玩家就不算「残血」了，倍率会被自己算小；
            //   溢出量同理，heal 之后缺口变 0，血盾会一分不剩。
            // 用 heal 而不是 setHealth：heal 自己会 clamp 到最大生命，也不会产生负血/超血。
            double ratio = SkillEffects.damageToHealthRatio(learned);
            double compensation = SkillEffects.bloodCompensationMultiplier(
                    learned, player.getHealth(), player.getMaxHealth());
            double heal = (double) effective * ratio * compensation;
            if (heal > 0.0D) {
                // ---- 血液沸腾：吸血不再回血，等量转真实伤害 ----
                // 这是吸血结算的唯一入口（血之狂宴的伤害也是通过 LivingDamageEvent 走到这里），
                // 所以只改这一处就覆盖了全部吸血来源。
                if (player.hasEffect(ModEffects.BLOOD_BOILING.get())) {
                    double trueDamage = SkillEffects.bloodBoilingTrueDamage(learned, heal);
                    if (trueDamage > 0.0D && target.isAlive()) {
                        // 真实伤害：绕过护甲、抗性、无敌帧。
                        // 用 setHealth 而不是 hurt()：hurt 会被护甲/抗性/无敌帧逐层削，
                        // 达不到「不受减免」的要求；setHealth 之后 MC 会在实体 tick 里正常判定死亡。
                        float before = target.getHealth();
                        target.setHealth((float) Math.max(0.0D, (double) before - trueDamage));
                        target.hurtTime = 10;   // 红闪；只是视觉，不参与伤害计算
                        LOGGER.info("[blood-boiling] player={} target={} heal={} trueDamage={} targetHealth={}->{}",
                                player.getGameProfile().getName(), target.getType().toString(),
                                heal, trueDamage, before, target.getHealth());
                    } else {
                        // 来源已死亡/已消失：跳过（需求要求），但仍然不回血、不加盾
                        LOGGER.info("[blood-boiling] 来源已消失，跳过真实伤害 player={} heal={}",
                                player.getGameProfile().getName(), heal);
                    }
                    return;
                }

                // 猩红残影：溢出治疗量 → 血盾。用原版 absorption 承载，
                // 受伤时引擎会先扣盾再扣血，客户端血条自动画成金色心，不需要自己同步。
                double shieldGain = SkillEffects.crimsonShieldGain(
                        learned, heal, player.getHealth(), player.getMaxHealth(),
                        player.getAbsorptionAmount());
                if (shieldGain > 0.0D) {
                    player.setAbsorptionAmount((float) (player.getAbsorptionAmount() + shieldGain));
                }
                player.heal((float) heal);
                if (Config.DEBUG_LOG.get()) {
                    LOGGER.info("[blood-demon] player={} target={} effective={} ratio={} compensation={} healed={} shieldGain={} absorption={} health={}",
                            player.getGameProfile().getName(), target.getType().toString(),
                            effective, ratio, compensation, heal, shieldGain,
                            player.getAbsorptionAmount(), player.getHealth());
                }
            }
            return;
        }

        double cap = PlayerData.getCap(player);
        if (cap <= 0.0D) {
            return;
        }
        SkillEffects.Modifiers mods = SkillEffects.modifiers(learned);
        double current = PlayerData.getPool(player);
        double gain = BerserkerMath.recovery(effective, cap, current,
                Config.RECOVERY_RATIO.get() * mods.recoveryMultiplier(),
                Config.PER_HIT_POOL_CAP_RATIO.get() + mods.perHitCapBonus());
        if (gain <= 0.0D) {
            return;
        }
        gain = applySecondCap(player, gain);
        if (gain <= 0.0D) {
            return;
        }
        PlayerData.setPool(player, Math.min(cap, current + gain));
        markDirty(player);

        if (Config.DEBUG_LOG.get()) {
            LOGGER.info("[recover] player={} target={} eventAmount={} targetHealth={} effective={} gained={} pool={}/{}",
                    player.getGameProfile().getName(), target.getType().toString(), amount,
                    target.getHealth(), effective, gain, current + gain, cap);
        }
    }

    /**
     * 每秒回填上限。默认关闭（配置 0），只作为实机调参时的安全阀。
     *
     * <p>用「游戏刻 / 20」当秒戳而不是 {@code System.currentTimeMillis()}：存档暂停时游戏刻不动，
     * 用真实时间会让暂停期间白攒额度。</p>
     */
    private static double applySecondCap(ServerPlayer player, double gain) {
        double perSecond = Config.PER_SECOND_CAP.get();
        if (perSecond <= 0.0D) {
            return gain;
        }
        long second = player.level().getGameTime() / 20L;
        double[] ledger = SECOND_LEDGER.computeIfAbsent(player.getUUID(), key -> new double[]{-1.0D, 0.0D});
        if ((long) ledger[0] != second) {
            ledger[0] = second;
            ledger[1] = 0.0D;
        }
        double room = Math.max(0.0D, perSecond - ledger[1]);
        double applied = Math.min(gain, room);
        ledger[1] += applied;
        return applied;
    }

    // ==================================================================
    // 每 tick：护甲压制 reconcile + 池上限重算 + 同步节流
    // ==================================================================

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

        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);

        SkillEffects.Mode mode = modeOf(player);
        switch (mode) {
            case ARMOR_TO_POOL -> {
                // 幂等地补上修饰器：换维度、重生、其它模组重建属性实例后都会被这一行救回来
                BerserkerAttributes.applyArmorEfficiency(player, 0.0D);
                if (player.tickCount % CAP_RECOMPUTE_INTERVAL == 0) {
                    recomputeCap(player);
                }
                maybeSync(player);
            }
            case BLOOD_DEMON -> {
                // 保留 40% 护甲，没有池子；修饰器数值与换血形态不同，靠 applyArmorEfficiency 的
                // 「效率不同就重挂」保证换形态后立刻生效
                BerserkerAttributes.applyArmorEfficiency(
                        player, SkillEffects.BLOOD_DEMON_ARMOR_EFFICIENCY);
                if (PlayerData.getPool(player) != 0.0D || PlayerData.getCap(player) != 0.0D) {
                    PlayerData.setPool(player, 0.0D);
                    PlayerData.setCap(player, 0.0D);
                    markDirty(player);
                }
                maybeSync(player);
            }
            case NONE -> {
                // 没刻印 / 刻了但没学任何形态 / 换过职业 → 一律清干净。
                // 这是最恶性的一类 bug：属性上挂着护甲修饰器，数据里却没有对应血誓。
                if (BerserkerAttributes.hasArmorModifier(player)) {
                    BerserkerAttributes.removeArmorNull(player);
                    LOGGER.warn("[reconcile] removed stray armor modifier from {}",
                            player.getGameProfile().getName());
                }
                if (PlayerData.getPool(player) != 0.0D || PlayerData.getCap(player) != 0.0D) {
                    PlayerData.setPool(player, 0.0D);
                    PlayerData.setCap(player, 0.0D);
                    markDirty(player);
                }
            }
        }
    }

    /**
     * 重算池上限：{@code floor(护甲) × poolPerArmor}，上限下降时把当前值压回去。
     *
     * <p>只允许「截断」，永不「静默回满」——脱一件甲后池子跟着变短，但不会因为换回重甲
     * 就白送一段血。这条规则同时堵住了「先堆甲开技能、再换轻甲」的套利。</p>
     */
    public static void recomputeCap(ServerPlayer player) {
        double armor = BerserkerAttributes.armorWithoutSelf(player);
        // 技能树的「铁皮 / 二次呼吸」改的是每点护甲的兑换量，不是直接改池子——
        // 这样护甲变化时上限仍然跟着实时走，不会出现「上限被技能锁死、换甲不生效」。
        SkillEffects.Modifiers mods = SkillEffects.modifiers(SkillTreeData.learned(player));
        double perArmor = Config.POOL_PER_ARMOR.get() * mods.poolCapMultiplier();
        double cap = BerserkerMath.poolCap(armor, perArmor, Config.POOL_HARD_CAP.get());

        if (Math.abs(PlayerData.getCap(player) - cap) > 1.0E-6D) {
            PlayerData.setCap(player, cap);
            markDirty(player);
        }
        double pool = PlayerData.getPool(player);
        if (pool > cap) {
            PlayerData.setPool(player, cap);
            markDirty(player);
        } else if (pool < 0.0D) {
            PlayerData.setPool(player, 0.0D);
            markDirty(player);
        }
    }

    /** 当前计入的护甲值（已排除自己的归零修饰器），给命令与调试用。 */
    public static double countedArmor(ServerPlayer player) {
        return BerserkerAttributes.armorWithoutSelf(player);
    }

    /** 当前护甲韧性，给命令输出用（验收时判断「等效承伤」需要它）。 */
    public static double toughness(ServerPlayer player) {
        return BerserkerAttributes.toughness(player);
    }

    /**
     * 调试用：直接把额外血量设成指定值（自动按上限截断）。
     *
     * <p>存在的理由是<b>验收</b>：池子的正常来源只有「打怪回填」，但要验证「池子确实先于血条
     * 吸收伤害」就得先让池子里有数——不装怪、不打怪、直接注值是最快的手测路径。
     * 只有 OP 2 能调用。</p>
     */
    public static void setPoolForDebug(ServerPlayer player, double value) {
        double cap = PlayerData.getCap(player);
        PlayerData.setPool(player, Math.min(Math.max(0.0D, value), cap));
        markDirty(player);
        syncNow(player);
    }

    // ==================================================================
    // 同步
    // ==================================================================

    private static void markDirty(ServerPlayer player) {
        DIRTY.add(player.getUUID());
    }

    private static void maybeSync(ServerPlayer player) {
        long now = player.level().getGameTime();
        Long last = LAST_SYNC.get(player.getUUID());
        boolean due = last == null || now - last >= SYNC_INTERVAL_TICKS;
        if (DIRTY.remove(player.getUUID()) || due) {
            syncNow(player);
        }
    }

    /** 立刻发一次状态包。登录、刻印、取消、重生等关键节点直接调它，不等 tick。 */
    public static void syncNow(ServerPlayer player) {
        LAST_SYNC.put(player.getUUID(), player.level().getGameTime());
        NetworkHandler.sendToPlayer(player, new SyncBerserkerPacket(
                (byte) PlayerData.getOath(player).ordinal(),
                PlayerData.getPoints(player),
                (float) PlayerData.getPool(player),
                (float) PlayerData.getCap(player)));
    }

    // ==================================================================
    // 生命周期
    // ==================================================================

    @SubscribeEvent
    public static void onLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            PlayerData.ensureInitialised(player);
            SkillTreeData.ensureDefaults(player);
            reconcile(player);
            syncNow(player);
            SkillTreeHandler.sync(player);
            // 老存档迁移：已经在技能树里学过 magician_glyph_locate 的玩家，进世界这一刻就要解锁，
            // 否则法术书是空的、玩家只会以为天赋没生效（登录钩子是唯一能补这段历史状态的时机）。
            com.example.isekai_life.glyph.GlyphHandler.reapplySkills(player);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            PlayerData.ensureInitialised(player);
            SkillTreeData.ensureDefaults(player);
            // 重生后池子从 0 开始：死亡已经把它清空了，这里只是防御性重算上限
            PlayerData.setPool(player, 0.0D);
            reconcile(player);
            syncNow(player);
            SkillTreeHandler.sync(player);
            // 重生会换一个新的 ServerPlayer 实例，新生魔艺的 cap 也要在新实例上重算一次
            com.example.isekai_life.glyph.GlyphHandler.reapplySkills(player);
        }
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            // 换维度会换一个 ServerPlayer 实例（同一个 uuid），属性修饰器不带过去 → 必须 re-add
            reconcile(player);
            syncNow(player);
            SkillTreeHandler.sync(player);
            // 同上：换维度后客户端那份 cap 也跟着换实例，魔符解锁状态要重推一次
            com.example.isekai_life.glyph.GlyphHandler.reapplySkills(player);
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID id = player.getUUID();
            SECOND_LEDGER.remove(id);
            DIRTY.remove(id);
            LAST_SYNC.remove(id);
        }
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            PlayerData.setPool(player, 0.0D);
            PlayerData.setCap(player, 0.0D);
            // 注意不摘修饰器：即将到来的 Clone 会复制数据，重生的新实体会在 reconcile 里重新挂。
            // 这里摘了反而在「死亡界面停留期间」给玩家一段白送的护甲，属于不该有的例外。
        }
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        // ForgeData 不会自动跨死亡克隆复制，必须显式搬一次（会诊里点名的坑）
        PlayerData.copyFrom(event.getOriginal(), event.getEntity());
        if (event.isWasDeath()) {
            PlayerData.setPool(event.getEntity(), 0.0D);
            PlayerData.setCap(event.getEntity(), 0.0D);
        }
        if (event.getEntity() instanceof ServerPlayer player && !player.level().isClientSide) {
            reconcile(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SECOND_LEDGER.clear();
        DIRTY.clear();
        LAST_SYNC.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        // 单人游戏退出世界时清一次静态缓存，防止换存档后串号（uuid 相同但数据不同）
        if (!event.getLevel().isClientSide()) {
            SECOND_LEDGER.clear();
            DIRTY.clear();
            LAST_SYNC.clear();
        }
    }

    /**
     * 把「数据里的血誓」与「实体上的护甲抑制」对齐。所有生命周期节点都会调它。
     *
     * <p>这是本项目「永久 0 甲」的唯一防线：只要有一次 reconcile 跑过，
     * 就不会存在「没有技能却挂着 0 甲修饰器」的状态。</p>
     */
    public static void reconcile(ServerPlayer player) {
        if (player.level().isClientSide) {
            return;
        }
        // P1-2：先摘掉本类挂的属性修饰器，再按当前形态重新挂。
        // 换职业/重生/换维度/学完技能都会走这里，是「状态不残留」的唯一入口。
        BerserkerP1Handler.clearAttributes(player);
        SkillEffects.Mode mode = modeOf(player);
        if (mode == SkillEffects.Mode.NONE) {
            BerserkerAttributes.removeArmorNull(player);
            PlayerData.setPool(player, 0.0D);
            PlayerData.setCap(player, 0.0D);
            return;
        }
        double efficiency = mode == SkillEffects.Mode.ARMOR_TO_POOL
                ? 0.0D
                : SkillEffects.BLOOD_DEMON_ARMOR_EFFICIENCY;
        BerserkerAttributes.applyArmorEfficiency(player, efficiency);
        if (mode == SkillEffects.Mode.ARMOR_TO_POOL) {
            recomputeCap(player);
        } else {
            // 血魔之怒没有池子：护甲留着，伤害改成回血
            PlayerData.setPool(player, 0.0D);
            PlayerData.setCap(player, 0.0D);
        }
    }

    // ==================================================================
    // 技能树联动
    // ==================================================================

    /**
     * 当前生效的形态：{@link SkillEffects.Mode#ARMOR_TO_POOL}（护甲换血）、
     * {@link SkillEffects.Mode#BLOOD_DEMON}（血魔之怒）或 {@link SkillEffects.Mode#NONE}。
     *
     * <p>两个根节点在同一个互斥组里，正常只会学到一个；脏数据由 {@code SkillTreeRules.normalise}
     * 稳定取舍（见 {@link SkillEffects#mode}）。</p>
     */
    public static SkillEffects.Mode modeOf(ServerPlayer player) {
        if (PlayerData.getOath(player) != BloodOath.BERSERKER) {
            return SkillEffects.Mode.NONE;
        }
        return SkillEffects.mode(SkillTreeData.learned(player));
    }

    /**
     * 「护甲换血」此刻是否真的生效：刻印了狂战士，并且学过根节点「无惧痛苦」。
     *
     * <p>注意它<b>不</b>等于「技能生效中」——学了血魔之怒时这里是 false，但护甲修饰器照样挂着
     * （40% 效率）。要判形态请用 {@link #modeOf}。</p>
     */
    public static boolean isSkillActive(ServerPlayer player) {
        return modeOf(player) == SkillEffects.Mode.ARMOR_TO_POOL;
    }

    /**
     * 技能树变化后重新落状态：该挂的修饰器挂上、该撤的撤掉、池上限按新倍率重算，然后同步。
     *
     * <p>学习、洗点、职业切换、登录迁移都走这一个入口，避免每个调用点自己拼一遍顺序。</p>
     */
    public static void reapplySkills(ServerPlayer player) {
        reconcile(player);
        markDirty(player);
        syncNow(player);
    }

    /** 供命令使用：把「数据里的血誓」与实体状态对齐一次（外部改动后手动补救）。 */
    public static void reconcileNow(ServerPlayer player) {
        reconcile(player);
        syncNow(player);
    }
}
