package com.example.isekai_life.skill;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.WeaponGate;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.glyph.GlyphHandler;
import com.example.isekai_life.network.CastSkillPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.WeaponRules.WeaponProfile;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * 魔法师两条流派 + 通用树的运行时逻辑（服务端权威）。
 *
 * <h2>秘法魔符流（{@link MagicianEffects.School#GLYPH}）</h2>
 * <ul>
 *   <li><b>奥术法阵</b>（V）：8 秒蓄势，下一次法术伤害在目标点铺 3 次微型法阵连爆；</li>
 *   <li><b>奇点坍缩</b>（V）：在定位锚点 / 准星前方生成 3 秒引力奇点，牵引后引爆；</li>
 *   <li>连锁弹射、过载增伤由 {@code ArsNouveauListener} 在法术事件里消费本类的纯函数。</li>
 * </ul>
 *
 * <h2>魔纹剑士流（{@link MagicianEffects.School#SPELLBLADE}）</h2>
 * <ul>
 *   <li>护甲效率 80%、符文疾风攻速 +20%；</li>
 *   <li>近战命中按内置 CD 通过 {@link SpellbladeTriggerHook} 甩出副手法术书的法术链；</li>
 *   <li><b>剑刃风暴</b>（10 秒）：挥砍时向前方 6 格发射穿透剑气；</li>
 *   <li><b>咒剑裁决</b>：扣 30% 最大魔力，5 格扇形重斩 + 双魔纹 + 2 秒麻痹。</li>
 * </ul>
 *
 * <h2>为什么本类零 {@code ars_nouveau} import</h2>
 * 没装新生魔艺的整合包里，本类仍会被 Forge 加载（{@code @EventBusSubscriber} 会扫到它）。
 * 只要 import 一个 Ars 类型，加载即 {@code NoClassDefFoundError}，整包起不来。
 * 所以「读法术书 / 读写魔力 / 执行 SpellResolver」全部通过下面两个<b>函数式钩子</b>注入，
 * 由 {@code compat.ArsNouveauListener} 在确认模组存在后注册；钩子为 {@code null} 时：
 * <ul>
 *   <li>剑击不再甩法术，但低魔力惩罚 / 暴击 / 剑气等纯本模组逻辑照常；</li>
 *   <li>法力屏障 / 咒剑裁决的魔力部分直接跳过（没有可扣的魔力池）；</li>
 *   <li>不抛异常、不刷日志，玩家只会觉得「这个整合包没有副手法术书体系」。</li>
 * </ul>
 *
 * <h2>⚠ 三条会直接造成事故的硬约束</h2>
 * <ol>
 *   <li><b>法术递归</b>：剑击甩出的法术伤害会再次进入 {@link LivingHurtEvent}，若不加守卫，
 *       「剑击 → 法术 → 剑击 → …」会无限递归直到 {@code StackOverflowError}。
 *       {@link #IN_SPELLBLADE_CAST} 由兼容层在施放法术时置位，本类所有入口先查它。</li>
 *   <li><b>自身 AOE 递归</b>：法阵 / 奇点 / 剑气 / 共鸣追加伤害都是本类自己发起的
 *       {@code LivingHurtEvent}，必须用 {@link #IN_MAGIC_DAMAGE} 包住，
 *       否则它们会被当成「近战命中」再触发一次剑击链。</li>
 *   <li><b>友军过滤</b>：所有扫怪都走 {@link TeamRules} 的统一口径，
 *       漏掉宠物这一条，玩家的狗会被自己的法阵炸死。</li>
 * </ol>
 *
 * <h2>状态为什么放内存</h2>
 * 冷却、内置 CD、连爆队列都只是在线会话的状态。写进 NBT 会在换存档时读到别的时间戳
 * （{@code level().getGameTime()} 每个存档独立），表现是「冷却几小时」。登出 / 停服都清表。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MagicianHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/magician");

    // ==================================================================
    // Ars Nouveau 桥：两个函数式钩子（零 import，缺模组时恒为 null）
    // ==================================================================

    /**
     * 魔力读写桥。由 {@code compat.ArsNouveauListener} 用
     * {@code CapabilityRegistry.getMana(player)} 实现并注册。
     *
     * <p>拆成四个最小方法而不是直接暴露 {@code IManaCap}：本类只需要「读上限 / 读当前 /
     * 扣 / 回」四件事，暴露 cap 会让本类与 Ars 的 cap 生命周期（LazyOptional 失效）耦合。</p>
     */
    public interface ManaBridgeHook {

        /** 当前魔力；读不到时返回 {@code 0}。 */
        double currentMana(ServerPlayer player);

        /** 最大魔力；读不到时返回 {@code 0}（调用方据此跳过一切需要魔力的逻辑）。 */
        double maxMana(ServerPlayer player);

        /** 扣魔力；余额不足返回 {@code false} 且不扣。 */
        boolean spendMana(ServerPlayer player, double amount);

        /** 回魔力（溢出由 cap 自己封顶）。 */
        void restoreMana(ServerPlayer player, double amount);
    }

    /**
     * 副手法术书触发器。由 {@code compat.ArsNouveauListener} 实现：
     * 读副手 {@code SpellBook} 的 {@code ISpellCaster}，在
     * {@link #enterSpellbladeCast(UUID)} 守卫内以正常耗蓝执行 {@code SpellResolver}。
     */
    public interface SpellbladeTriggerHook {

        /**
         * 触发一次副手魔纹。
         *
         * @param player      施法玩家
         * @param target      近战命中的目标（作为法术的命中实体）
         * @param bothGlyphs  是否同时甩出第 1 与第 2 槽（符文过载时）
         * @return 是否至少成功施放了一条法术（决定是否给回蓝 / 触发通用树）
         */
        boolean triggerFromOffhand(ServerPlayer player, LivingEntity target, boolean bothGlyphs);
    }

    private static ManaBridgeHook manaBridge;
    private static SpellbladeTriggerHook spellbladeTrigger;

    /** 由兼容层注册（只注册一次；重复调用覆盖旧值，便于调试替身）。 */
    public static void installManaBridge(ManaBridgeHook hook) {
        manaBridge = hook;
    }

    /** 由兼容层注册。 */
    public static void installSpellbladeTrigger(SpellbladeTriggerHook hook) {
        spellbladeTrigger = hook;
    }

    // ==================================================================
    // 防递归守卫
    // ==================================================================

    /**
     * 正在由兼容层施放副手魔纹的玩家。
     *
     * <p>由 {@code ArsNouveauListener} 在调用 {@code SpellResolver} 前后
     * {@link #enterSpellbladeCast(UUID)} / {@link #exitSpellbladeCast(UUID)}。
     * 不可重入：已在集合里时 enter 返回 {@code false}，兼容层据此跳过本次施放。</p>
     */
    private static final Set<UUID> IN_SPELLBLADE_CAST = new HashSet<>();

    /** 正在结算本类自己发起的伤害（法阵 / 奇点 / 剑气 / 共鸣追加 / 咒剑重斩）。 */
    private static final Set<UUID> IN_MAGIC_DAMAGE = new HashSet<>();

    /** 进入「副手魔纹施放」守卫；返回 {@code false} = 已经在递归里，调用方应放弃。 */
    public static boolean enterSpellbladeCast(UUID id) {
        return id != null && IN_SPELLBLADE_CAST.add(id);
    }

    /** 退出守卫（必须在 {@code finally} 里调用）。 */
    public static void exitSpellbladeCast(UUID id) {
        if (id != null) {
            IN_SPELLBLADE_CAST.remove(id);
        }
    }

    public static boolean inSpellbladeCast(UUID id) {
        return id != null && IN_SPELLBLADE_CAST.contains(id);
    }

    // ==================================================================
    // 属性修饰器 UUID（魔法师独立固定 UUID，不与其他职业冲突）
    // ==================================================================

    /** 护甲效率：魔纹剑士 80%（{@code MULTIPLY_TOTAL -0.20}）。 */
    private static final UUID ARMOR_EFFICIENCY_ID = UUID.fromString("6d1f2a43-1010-4c00-9a00-00000000cc01");
    /** 符文疾风：攻速 +20%。 */
    private static final UUID FLURRY_ASPD_ID = UUID.fromString("6d1f2a43-1010-4c00-9a00-00000000cc02");

    private static final String NAME_ARMOR_EFFICIENCY = "isekai_magician_armor_efficiency";
    private static final String NAME_FLURRY_ASPD = "isekai_magician_flurry_attack_speed";

    // ==================================================================
    // 提示文案 key（语言层由 Wave 1 维护；缺失时只显示 key，不会崩）
    // ==================================================================

    private static final String MSG_GLYPH_WEAPON = "isekai.message.magician_glyph_weapon";
    private static final String MSG_SPELLBLADE_WEAPON = "isekai.message.magician_spellblade_weapon";
    private static final String MSG_COOLDOWN = "isekai.message.skill_cooldown";
    private static final String MSG_SKILL_MISSING = "isekai.message.skill_missing";
    private static final String MSG_NO_MANA = "isekai.message.magician_no_mana";

    // ==================================================================
    // 本类私有的行为参数（数值常量都在 MagicianEffects，这里只放「节奏」）
    // ==================================================================

    /** 奥术法阵的蓄势窗口：160t = 8 秒。 */
    private static final int ARCANE_MATRIX_WINDOW_TICKS = 160;
    /** 法阵每次爆炸的半径（格）：微型法阵只覆盖目标点附近。 */
    private static final double ARCANE_MATRIX_RADIUS = 3.0D;
    /** 奇点每 4t 牵引一次。 */
    private static final int SINGULARITY_PULL_INTERVAL_TICKS = 4;
    /** 每次牵引给目标叠加的速度（格/tick）。 */
    private static final double SINGULARITY_PULL_STRENGTH = 0.35D;
    /** 奇点基础伤害 = 攻击力 × 2.5（再乘引爆与过载加成）。 */
    private static final double SINGULARITY_ATTACK_RATIO = 2.5D;
    /** 剑刃风暴剑气伤害 = 攻击力 × 0.5。 */
    private static final double SWORD_STORM_BEAM_RATIO = 0.50D;
    /** 剑气锥角（度），只打视线前方而不是整圈。 */
    private static final double SWORD_STORM_BEAM_ANGLE_DEGREES = 15.0D;
    /** 咒剑裁决重斩伤害 = 攻击力 × 2.0。 */
    private static final double JUDGMENT_ATTACK_RATIO = 2.0D;
    /** 咒剑裁决扇形半角（度）：±60°，与剑士盾反扇形同一口径。 */
    private static final double JUDGMENT_FAN_ANGLE_DEGREES = 60.0D;

    // ==================================================================
    // 运行时状态表（全部由 clearRuntimeState / onServerStopped 统一清理）
    // ==================================================================

    /** 4 个主动技的冷却截止刻。 */
    private static final Map<UUID, Long> MATRIX_READY = new HashMap<>();
    private static final Map<UUID, Long> SINGULARITY_READY = new HashMap<>();
    private static final Map<UUID, Long> STORM_READY = new HashMap<>();
    private static final Map<UUID, Long> JUDGMENT_READY = new HashMap<>();

    /** 魔纹剑士下一次可触发副手魔纹的刻。 */
    private static final Map<UUID, Long> NEXT_ICD = new HashMap<>();

    /** 符文疾风的连续命中计数（达到 3 时无视 CD 并清零）。 */
    private static final Map<UUID, Integer> FLURRY_HITS = new HashMap<>();

    /** 奥术法阵的连爆队列：玩家 UUID → 尚未引爆的批次。 */
    private static final Map<UUID, List<MatrixBurst>> MATRIX_BURSTS = new HashMap<>();

    /** 奇点：玩家 UUID → 当前奇点（同一玩家同时只保留一个，新的覆盖旧的）。 */
    private static final Map<UUID, Singularity> SINGULARITIES = new HashMap<>();

    /** 上一 tick 是魔法师的玩家：用于「换职业时摘掉修饰器」只做一次。 */
    private static final Set<UUID> LAST_KNOWN_MAGICIAN = new HashSet<>();

    /**
     * 一次法阵爆炸。
     *
     * @param center    爆炸中心
     * @param damage    每次爆炸的伤害（已经乘过法阵比例与过载）
     * @param overload  是否吃过过载铭文（决定后续爆炸的伤害就不再变）
     * @param remaining 还剩几次（含当前这次）
     * @param nextTick  下一次引爆的刻
     */
    private record MatrixBurst(ResourceKey<Level> dimension, Vec3 center, double damage, boolean overload, int remaining, long nextTick) {
    }

    /**
     * 一个引力奇点。
     *
     * @param center       中心
     * @param expireAt     到期刻（到点引爆）
     * @param nextPullTick 下一次牵引的刻
     * @param overload     是否吃过过载铭文（范围 +50% / 伤害 +60%）
     */
    private record Singularity(ResourceKey<Level> dimension, Vec3 center, long expireAt, long nextPullTick, boolean overload) {
    }

    private static final double BEAM_MIN_DOT = Math.cos(Math.toRadians(SWORD_STORM_BEAM_ANGLE_DEGREES));
    private static final double JUDGMENT_MIN_DOT = Math.cos(Math.toRadians(JUDGMENT_FAN_ANGLE_DEGREES));

    private MagicianHandler() {
    }

    static {
        // P2-3 的 4 个主动技。注册只发生在初始化期，CastSkillPacket 只读这份表。
        // 顺序与 KeySlotRouter 的优先级无关：路由层已经决定发哪个 Action，这里只做分派。
        CastSkillPacket.registerHandler(KeySlotRouter.Action.ARCANE_MATRIX,
                (p, sneak) -> castArcaneMatrix(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.SINGULARITY_COLLAPSE,
                (p, sneak) -> castSingularityCollapse(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.ARCANE_SWORD_STORM,
                (p, sneak) -> castArcaneSwordStorm(p));
        CastSkillPacket.registerHandler(KeySlotRouter.Action.SPELLBLADE_JUDGMENT,
                (p, sneak) -> castSpellbladeJudgment(p));
    }

    // ==================================================================
    // 基础读取
    // ==================================================================

    private static boolean isMagician(ServerPlayer player) {
        return PlayerData.getOath(player) == BloodOath.MAGICIAN;
    }

    private static Set<String> learned(ServerPlayer player) {
        return SkillTreeData.learned(player);
    }

    /** 按互斥组归一后的有效节点集合（脏存档里同组两个都学过时只留先学的那个）。 */
    private static Set<String> effectiveLearned(ServerPlayer player) {
        return SkillTreeRules.normalise(SkillTreeData.learned(player));
    }

    private static boolean usable(ServerPlayer player) {
        return player != null && !player.level().isClientSide
                && !player.isSpectator() && isMagician(player);
    }

    private static long now(ServerPlayer player) {
        return player.level().getGameTime();
    }

    private static boolean isFriendly(ServerPlayer player, LivingEntity target) {
        return BeastStableHandler.friendly(player, target);
    }

    private static boolean ready(Map<UUID, Long> table, ServerPlayer player) {
        Long at = table.get(player.getUUID());
        return at == null || now(player) >= at;
    }

    private static void startCooldown(Map<UUID, Long> table, ServerPlayer player, int ticks) {
        table.put(player.getUUID(), now(player) + MagicianEffects.cooldownTicks(
                ticks, Config.GLOBAL_SKILL_COOLDOWN_MULTIPLIER.get()));
    }

    private static void notifyCooldown(ServerPlayer player, Map<UUID, Long> table) {
        Long at = table.get(player.getUUID());
        long current = now(player);
        long seconds = at == null ? 0L : Math.max(0L, (at - current + 19L) / 20L);
        player.displayClientMessage(Component.translatable(MSG_COOLDOWN, seconds), true);
    }

    private static void notifyMissing(ServerPlayer player, SkillNode node) {
        player.displayClientMessage(Component.translatable(MSG_SKILL_MISSING, node.displayName()), true);
    }

    private static boolean checkWeapon(ServerPlayer player, WeaponProfile profile, String messageKey) {
        if (WeaponGate.allows(player, profile, true)) {
            return true;
        }
        player.displayClientMessage(Component.translatable(messageKey), true);
        LOGGER.debug("[magician/weapon] blocked player={} profile={}",
                player.getGameProfile().getName(), profile);
        return false;
    }

    // ==================================================================
    // 每 tick：队列推进 / 修饰器维护 / 状态清理
    // ==================================================================

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        UUID id = player.getUUID();

        // 换职业 / 旁观：摘掉修饰器并清运行时状态（只做一次）
        if (!isMagician(player) || player.isSpectator()) {
            if (LAST_KNOWN_MAGICIAN.remove(id)) {
                removeAllModifiers(player);
                clearRuntimeState(id);
            }
            return;
        }
        LAST_KNOWN_MAGICIAN.add(id);

        // 队列先推进：即使玩家已经死亡，已经铺出去的法阵 / 奇点也应该走完（伤害由施法者结算）
        tickMatrixBursts(player);
        tickSingularity(player);

        if (!player.isAlive()) {
            return;
        }
        updateModifiers(player, effectiveLearned(player));
    }

    /** 护甲 80% 与符文疾风攻速：每 tick 幂等重算，只有流派变化时才真的摘挂。 */
    private static void updateModifiers(ServerPlayer player, Set<String> learned) {
        MagicianEffects.School school = MagicianEffects.school(learned);

        if (school == MagicianEffects.School.SPELLBLADE) {
            // 效率 0.80 → MULTIPLY_TOTAL 增量 -0.20
            applyModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID, NAME_ARMOR_EFFICIENCY,
                    MagicianEffects.armorEfficiency(learned) - 1.0D,
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
        } else {
            removeModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID);
        }

        if (school == MagicianEffects.School.SPELLBLADE && MagicianEffects.hasRuneFlurry(learned)) {
            applyModifier(player, Attributes.ATTACK_SPEED, FLURRY_ASPD_ID, NAME_FLURRY_ASPD,
                    MagicianEffects.RUNE_FLURRY_ASPD_BONUS,
                    AttributeModifier.Operation.MULTIPLY_TOTAL);
        } else {
            removeModifier(player, Attributes.ATTACK_SPEED, FLURRY_ASPD_ID);
        }
    }

    /** 幂等挂修饰器：先比数值，只有变了才摘-挂（理由见 BerserkerP1Handler 同名方法）。 */
    private static void applyModifier(LivingEntity entity, Attribute attribute, UUID id,
                                      String name, double amount,
                                      AttributeModifier.Operation operation) {
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance == null) {
            return;
        }
        AttributeModifier existing = instance.getModifier(id);
        if (existing != null) {
            if (existing.getOperation() == operation
                    && Math.abs(existing.getAmount() - amount) < 1.0E-9D) {
                return;
            }
            instance.removeModifier(id);
        }
        instance.addTransientModifier(new AttributeModifier(id, name, amount, operation));
    }

    private static void removeModifier(LivingEntity entity, Attribute attribute, UUID id) {
        if (entity == null) {
            return;
        }
        AttributeInstance instance = entity.getAttribute(attribute);
        if (instance != null && instance.getModifier(id) != null) {
            instance.removeModifier(id);
        }
    }

    private static void removeAllModifiers(ServerPlayer player) {
        removeModifier(player, Attributes.ARMOR, ARMOR_EFFICIENCY_ID);
        removeModifier(player, Attributes.ATTACK_SPEED, FLURRY_ASPD_ID);
    }

    // ==================================================================
    // 奥术法阵：8 秒蓄势 → 目标点 3 次连爆
    // ==================================================================

    /** 奥术法阵（V 键，魔符流）：8 秒蓄势，45 秒 CD。 */
    public static void castArcaneMatrix(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!MagicianEffects.hasArcaneMatrix(learned)) {
            notifyMissing(player, SkillNode.ARCANE_MATRIX);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.MAGICIAN_GLYPH, MSG_GLYPH_WEAPON)) {
            return;
        }
        if (!ready(MATRIX_READY, player)) {
            notifyCooldown(player, MATRIX_READY);
            return;
        }
        player.addEffect(new MobEffectInstance(ModEffects.ARCANE_MATRIX.get(),
                ARCANE_MATRIX_WINDOW_TICKS, 0, false, false, true));
        startCooldown(MATRIX_READY, player, MagicianEffects.ARCANE_MATRIX_CD_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.arcane_matrix_ready"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.ENCHANTMENT_TABLE_USE,
                SoundSource.PLAYERS, 0.8F, 1.1F);
        player.serverLevel().sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);
        LOGGER.info("[magician] 奥术法阵蓄势 player={} window={}t",
                player.getGameProfile().getName(), ARCANE_MATRIX_WINDOW_TICKS);
    }

    /**
     * 由兼容层在「蓄势中的下一次法术伤害」时调用：消耗蓄势并铺下连爆队列。
     *
     * @param player     施法者
     * @param center     目标点（法术命中的实体位置）
     * @param baseDamage 本次法术伤害（作为法阵伤害的基数）
     */
    public static void spawnArcaneMatrix(ServerPlayer player, Vec3 center, double baseDamage) {
        if (player == null || center == null || !usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        boolean overload = MagicianEffects.hasOverloadGlyph(learned);
        double damage = MagicianEffects.arcaneMatrixDamage(baseDamage, overload);
        if (damage <= 0.0D) {
            return;
        }
        MATRIX_BURSTS.computeIfAbsent(player.getUUID(), key -> new ArrayList<>())
                .add(new MatrixBurst(player.level().dimension(), center, damage, overload,
                        MagicianEffects.ARCANE_MATRIX_BURSTS, now(player)));
        LOGGER.info("[magician] 奥术法阵铺开 player={} center={} damage={} bursts={}",
                player.getGameProfile().getName(), center, damage,
                MagicianEffects.ARCANE_MATRIX_BURSTS);
    }

    /** 推进法阵队列：到点引爆一次，剩下的 16t 后再来一次。 */
    private static void tickMatrixBursts(ServerPlayer player) {
        UUID id = player.getUUID();
        List<MatrixBurst> bursts = MATRIX_BURSTS.get(id);
        if (bursts == null || bursts.isEmpty()) {
            return;
        }
        long current = now(player);
        for (int i = 0; i < bursts.size(); i++) {
            MatrixBurst burst = bursts.get(i);
            if (!player.level().dimension().equals(burst.dimension())) {
                bursts.remove(i--);
                continue;
            }
            if (current < burst.nextTick()) {
                continue;
            }
            explodeMatrix(player, burst);
            int remaining = burst.remaining() - 1;
            if (remaining <= 0) {
                bursts.remove(i);
                i--;
            } else {
                bursts.set(i, new MatrixBurst(burst.dimension(), burst.center(), burst.damage(), burst.overload(),
                        remaining, current + MagicianEffects.ARCANE_MATRIX_INTERVAL_TICKS));
            }
        }
        if (bursts.isEmpty()) {
            MATRIX_BURSTS.remove(id);
        }
    }

    /** 一次法阵爆炸：3 格内非友军，清无敌帧 + 间接魔法伤害。 */
    private static void explodeMatrix(ServerPlayer player, MatrixBurst burst) {
        if (burst.damage() <= 0.0D) {
            return;
        }
        Vec3 center = burst.center();
        player.serverLevel().sendParticles(ParticleTypes.WITCH, center.x, center.y, center.z,
                18, 1.1, 0.65, 1.1, 0.15);
        player.serverLevel().sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z,
                3, 0.55, 0.4, 0.55, 0);
        player.serverLevel().playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 0.45F, 0.75F);
        AABB box = new AABB(burst.center(), burst.center()).inflate(ARCANE_MATRIX_RADIUS);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate.isAlive() && !isFriendly(player, candidate));
        if (targets.isEmpty()) {
            return;
        }
        withMagicGuard(player.getUUID(), () -> {
            for (LivingEntity target : targets) {
                target.invulnerableTime = 0;
                target.hurt(player.damageSources().indirectMagic(player, player),
                        (float) burst.damage());
            }
        });
        LOGGER.info("[magician] 奥术法阵爆炸 player={} center={} hit={} damage={}",
                player.getGameProfile().getName(), burst.center(), targets.size(), burst.damage());
    }

    // ==================================================================
    // 奇点坍缩：3 秒牵引 + 结束引爆
    // ==================================================================

    /**
     * 奇点坍缩（V 键，魔符流）：在「定位锚点」或「准星前方 8 格」生成 3 秒引力奇点，45 秒 CD。
     *
     * <p>锚点优先：定位魔符的语义就是「下一次法术去这里」，奇点作为魔符流终端应该尊重它。
     * 锚点不存在或跨维度时才退回准星落点——跨维度时坐标没有意义，不能把奇点丢到另一个维度。</p>
     */
    public static void castSingularityCollapse(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!MagicianEffects.hasSingularityCollapse(learned)) {
            notifyMissing(player, SkillNode.SINGULARITY_COLLAPSE);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.MAGICIAN_GLYPH, MSG_GLYPH_WEAPON)) {
            return;
        }
        if (!ready(SINGULARITY_READY, player)) {
            notifyCooldown(player, SINGULARITY_READY);
            return;
        }

        Vec3 center = singularityCenter(player);
        boolean overload = MagicianEffects.hasOverloadGlyph(learned);
        long current = now(player);
        SINGULARITIES.put(player.getUUID(), new Singularity(player.level().dimension(), center,
                current + MagicianEffects.SINGULARITY_DURATION_TICKS,
                current,
                overload));
        startCooldown(SINGULARITY_READY, player, MagicianEffects.SINGULARITY_CD_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.singularity_collapse_cast"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.PORTAL_TRIGGER,
                SoundSource.PLAYERS, 0.5F, 0.8F);
        LOGGER.info("[magician] 奇点坍缩 player={} center={} radius={} overload={}",
                player.getGameProfile().getName(), center,
                MagicianEffects.singularityRadius(overload), overload);
    }

    /** 锚点优先、其次准星落点、最后视线尽头（永远不会返回 null）。 */
    private static Vec3 singularityCenter(ServerPlayer player) {
        Optional<GlyphHandler.Anchor> anchor = GlyphHandler.readAnchor(player);
        if (anchor.isPresent()) {
            String dimension = player.level().dimension().location().toString();
            if (anchor.get().dimension().equals(dimension)) {
                return Vec3.atCenterOf(anchor.get().pos());
            }
        }
        HitResult hit = player.pick(8.0D, 0.0F, false);
        if (hit.getType() != HitResult.Type.MISS) {
            return hit.getLocation();
        }
        return player.getEyePosition().add(player.getLookAngle().scale(8.0D));
    }

    /** 推进奇点：每 4t 牵引一次，到期引爆。 */
    private static void tickSingularity(ServerPlayer player) {
        UUID id = player.getUUID();
        Singularity singularity = SINGULARITIES.get(id);
        if (singularity == null) {
            return;
        }
        if (!player.level().dimension().equals(singularity.dimension())) {
            SINGULARITIES.remove(id);
            return;
        }
        long current = now(player);
        if (current >= singularity.expireAt()) {
            detonateSingularity(player, singularity);
            SINGULARITIES.remove(id);
            return;
        }
        if (current >= singularity.nextPullTick()) {
            pullTowardSingularity(player, singularity);
            SINGULARITIES.put(id, new Singularity(singularity.dimension(), singularity.center(),
                    singularity.expireAt(),
                    current + SINGULARITY_PULL_INTERVAL_TICKS,
                    singularity.overload()));
        }
    }

    /** 把半径内的非友军朝中心拉：只改速度 + 标记同步，不改 position（避免穿墙/掉虚空）。 */
    private static void pullTowardSingularity(ServerPlayer player, Singularity singularity) {
        double radius = MagicianEffects.singularityRadius(singularity.overload());
        Vec3 center = singularity.center();
        player.serverLevel().sendParticles(ParticleTypes.PORTAL, center.x, center.y, center.z,
                14, 0.6, 0.6, 0.6, 0.8);
        AABB box = new AABB(singularity.center(), singularity.center()).inflate(radius);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate.isAlive() && !isFriendly(player, candidate));
        for (LivingEntity target : targets) {
            Vec3 pull = singularity.center().subtract(target.position());
            double distance = pull.length();
            if (distance < 1.0E-4D) {
                continue;
            }
            Vec3 motion = target.getDeltaMovement()
                    .add(pull.normalize().scale(SINGULARITY_PULL_STRENGTH));
            target.setDeltaMovement(motion.x, Math.min(0.5D, motion.y + 0.05D), motion.z);
            target.hurtMarked = true;
        }
    }

    /** 奇点结束：半径内非友军吃一次高额奥术坍缩伤害。 */
    private static void detonateSingularity(ServerPlayer player, Singularity singularity) {
        double base = Math.max(player.getAttributeValue(Attributes.ATTACK_DAMAGE),
                MagicianEffects.SPELL_BASE_ATTACK) * SINGULARITY_ATTACK_RATIO;
        double damage = MagicianEffects.singularityDamage(base, singularity.overload());
        if (damage <= 0.0D) {
            return;
        }
        Vec3 center = singularity.center();
        player.serverLevel().sendParticles(ParticleTypes.DRAGON_BREATH, center.x, center.y, center.z,
                46, 1.1, 0.65, 1.1, 0.15);
        player.serverLevel().sendParticles(ParticleTypes.EXPLOSION, center.x, center.y, center.z,
                3, 0.55, 0.4, 0.55, 0);
        player.serverLevel().playSound(null, center.x, center.y, center.z, SoundEvents.GENERIC_EXPLODE,
                SoundSource.PLAYERS, 0.95F, 0.55F);
        double radius = MagicianEffects.singularityRadius(singularity.overload());
        AABB box = new AABB(singularity.center(), singularity.center()).inflate(radius);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate.isAlive() && !isFriendly(player, candidate));
        if (targets.isEmpty()) {
            return;
        }
        withMagicGuard(player.getUUID(), () -> {
            for (LivingEntity target : targets) {
                target.invulnerableTime = 0;
                target.hurt(player.damageSources().indirectMagic(player, player), (float) damage);
            }
        });
        LOGGER.info("[magician] 奇点引爆 player={} center={} radius={} hit={} damage={}",
                player.getGameProfile().getName(), singularity.center(), radius,
                targets.size(), damage);
    }

    // ==================================================================
    // 剑刃风暴：10 秒内挥砍发射穿透剑气
    // ==================================================================

    /** 剑刃风暴（魔纹剑士 A 线终端，侧键4 + 左键）：10 秒窗口，45 秒 CD。 */
    public static void castArcaneSwordStorm(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!MagicianEffects.hasSwordStorm(learned)) {
            notifyMissing(player, SkillNode.ARCANE_SWORD_STORM);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.MAGICIAN_SPELLBLADE, MSG_SPELLBLADE_WEAPON)) {
            return;
        }
        if (!ready(STORM_READY, player)) {
            notifyCooldown(player, STORM_READY);
            return;
        }
        player.addEffect(new MobEffectInstance(ModEffects.ARCANE_SWORD_STORM.get(),
                MagicianEffects.SWORD_STORM_DURATION_TICKS, 0, false, false, true));
        startCooldown(STORM_READY, player, MagicianEffects.SWORD_STORM_CD_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.arcane_sword_storm_cast"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.TRIDENT_RIPTIDE_1,
                SoundSource.PLAYERS, 0.8F, 1.1F);
        LOGGER.info("[magician] 剑刃风暴 player={} duration={}t",
                player.getGameProfile().getName(), MagicianEffects.SWORD_STORM_DURATION_TICKS);
    }

    /** 剑气：视线前方 ±15°、6 格内的非友军各吃一次穿透伤害。 */
    private static void swordStormBeam(ServerPlayer player) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 eye = player.getEyePosition();
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.PLAYER_ATTACK_SWEEP,
                SoundSource.PLAYERS, 0.65F, 1.25F);
        for (int step = 1; step <= MagicianEffects.SWORD_STORM_RANGE; step++) {
            Vec3 point = eye.add(look.scale(step));
            player.serverLevel().sendParticles(step % 3 == 0 ? ParticleTypes.SWEEP_ATTACK : ParticleTypes.ELECTRIC_SPARK,
                    point.x, point.y, point.z, 1, 0.08, 0.08, 0.08, 0.02);
        }
        AABB box = player.getBoundingBox().inflate(MagicianEffects.SWORD_STORM_RANGE);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                candidate -> candidate.isAlive()
                        && !isFriendly(player, candidate)
                        && inBeam(eye, look, candidate, MagicianEffects.SWORD_STORM_RANGE));
        if (targets.isEmpty()) {
            return;
        }
        double damage = player.getAttributeValue(Attributes.ATTACK_DAMAGE) * SWORD_STORM_BEAM_RATIO;
        if (damage <= 0.0D) {
            return;
        }
        withMagicGuard(player.getUUID(), () -> {
            for (LivingEntity target : targets) {
                target.invulnerableTime = 0;
                target.hurt(player.damageSources().indirectMagic(player, player), (float) damage);
            }
        });
        LOGGER.info("[magician] 剑刃风暴剑气 player={} hit={} damage={}",
                player.getGameProfile().getName(), targets.size(), damage);
    }

    private static boolean inBeam(Vec3 eye, Vec3 look, LivingEntity target, double range) {
        Vec3 to = target.position()
                .add(0.0D, target.getBbHeight() * 0.5D, 0.0D)
                .subtract(eye);
        double distance = to.length();
        if (distance < 1.0E-4D || distance > range + target.getBbWidth()) {
            return false;
        }
        return look.dot(to.normalize()) >= BEAM_MIN_DOT;
    }

    // ==================================================================
    // 咒剑裁决：30% 最大魔力 → 5 格扇形重斩 + 双魔纹 + 麻痹
    // ==================================================================

    /**
     * 咒剑裁决（魔纹剑士 B 线终端，侧键4 + 左键）：40 秒 CD。
     *
     * <p>结算顺序有语义：先扣魔力（扣不起就不放），再伤害，再挂麻痹，最后甩双魔纹。
     * 若先甩魔纹再伤害，魔纹造成的法术伤害会在敌人满血时就把内置 CD 花掉，
     * 玩家看到的「审判」就会时强时弱。</p>
     */
    public static void castSpellbladeJudgment(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!MagicianEffects.hasJudgment(learned)) {
            notifyMissing(player, SkillNode.SPELLBLADE_JUDGMENT);
            return;
        }
        if (!checkWeapon(player, WeaponProfile.MAGICIAN_SPELLBLADE, MSG_SPELLBLADE_WEAPON)) {
            return;
        }
        if (!ready(JUDGMENT_READY, player)) {
            notifyCooldown(player, JUDGMENT_READY);
            return;
        }

        // 魔力：没有 Ars 桥时没有魔力池可扣，技能照放（否则没装 Ars 的整合包里技能永久不可用）
        ManaBridgeHook bridge = manaBridge;
        if (bridge != null) {
            double cost = MagicianEffects.judgmentManaCost(bridge.maxMana(player));
            if (cost > 0.0D && !bridge.spendMana(player, cost)) {
                player.displayClientMessage(Component.translatable(MSG_NO_MANA), true);
                return;
            }
        }

        List<LivingEntity> targets = judgmentTargets(player);
        double damage = player.getAttributeValue(Attributes.ATTACK_DAMAGE) * JUDGMENT_ATTACK_RATIO;
        if (!targets.isEmpty() && damage > 0.0D) {
            withMagicGuard(player.getUUID(), () -> {
                for (LivingEntity target : targets) {
                    target.invulnerableTime = 0;
                    target.hurt(player.damageSources().playerAttack(player), (float) damage);
                    // 麻痹：缓慢 V（amplifier 4）+ 虚弱 IV（amplifier 3），2 秒
                    target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN,
                            MagicianEffects.JUDGMENT_PARALYZE_TICKS, 4, false, true, true));
                    target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,
                            MagicianEffects.JUDGMENT_PARALYZE_TICKS, 3, false, true, true));
                }
            });
        }
        startCooldown(JUDGMENT_READY, player, MagicianEffects.JUDGMENT_CD_TICKS);
        player.displayClientMessage(Component.translatable("isekai.message.spellblade_judgment_cast"), true);
        player.serverLevel().playSound(null, player.blockPosition(), SoundEvents.TRIDENT_THUNDER,
                SoundSource.PLAYERS, 0.55F, 0.9F);
        player.serverLevel().sendParticles(ParticleTypes.CRIT, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);
        player.serverLevel().sendParticles(ParticleTypes.ENCHANTED_HIT, player.getX(), player.getY() + 1, player.getZ(),
                26, 0.85, 0.6, 0.85, 0.1);

        // 依次触发双魔纹：只在有真实目标、且副手有法术书时才有意义
        LivingEntity primary = targets.isEmpty() ? null : targets.get(0);
        SpellbladeTriggerHook trigger = spellbladeTrigger;
        if (primary != null && trigger != null) {
            trigger.triggerFromOffhand(player, primary, true);
        }
        LOGGER.info("[magician] 咒剑裁决 player={} targets={} damage={} doubleGlyph={}",
                player.getGameProfile().getName(), targets.size(), damage, trigger != null);
    }

    /** 5 格、±60° 扇形内的非友军。 */
    private static List<LivingEntity> judgmentTargets(ServerPlayer player) {
        Vec3 look = player.getLookAngle().normalize();
        Vec3 eye = player.getEyePosition();
        AABB box = player.getBoundingBox().inflate(MagicianEffects.JUDGMENT_RANGE);
        List<LivingEntity> result = new ArrayList<>();
        for (LivingEntity candidate : player.level().getEntitiesOfClass(LivingEntity.class, box,
                entity -> entity.isAlive() && !isFriendly(player, entity))) {
            Vec3 to = candidate.position()
                    .add(0.0D, candidate.getBbHeight() * 0.5D, 0.0D)
                    .subtract(eye);
            double distance = to.length();
            if (distance < 1.0E-4D || distance > MagicianEffects.JUDGMENT_RANGE
                    + candidate.getBbWidth()) {
                continue;
            }
            if (look.dot(to.normalize()) >= JUDGMENT_MIN_DOT) {
                result.add(candidate);
            }
        }
        return result;
    }

    // ==================================================================
    // 魔纹剑士：近战命中 → 内置 CD → 甩副手魔纹
    // ==================================================================

    /**
     * 魔纹剑士近战轴（{@link EventPriority#LOW}）。
     *
     * <p>优先级用 LOW 而不是默认：{@code LivingHurtEvent} 之后才是护甲结算
     * （{@code LivingDamageEvent}），在 LOW 改 {@code amount} 仍然生效，
     * 且能排在其它模组的增伤之后，避免我们的乘区被它们的「重置伤害」覆盖。</p>
     *
     * <p>结算顺序与任务书一致：低魔力惩罚 → 过载暴击 → 共鸣追加 → 剑气 → 内置 CD → 魔纹。</p>
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onSpellbladeHurt(LivingHurtEvent event) {
        // LivingHurtEvent#getEntity() 的静态类型已经是 LivingEntity，
        // Java 17 不允许「同类型模式匹配」（instanceof LivingEntity target 会报错），直接赋值即可。
        LivingEntity target = event.getEntity();
        if (target == null) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player == target || player.level().isClientSide) {
            return;
        }
        if (!usable(player)) {
            return;
        }
        UUID id = player.getUUID();
        // 防递归：兼容层正在甩副手魔纹 / 本类正在结算自身 AOE 时，任何伤害都不算近战
        if (IN_SPELLBLADE_CAST.contains(id) || IN_MAGIC_DAMAGE.contains(id)) {
            return;
        }
        if (!isMeleeHit(player, event)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!MagicianEffects.isSpellbladeSchool(learned)) {
            return;
        }
        if (!WeaponGate.allows(player, WeaponProfile.MAGICIAN_SPELLBLADE, true)) {
            return;
        }
        if (event.getAmount() <= 0.0F) {
            return;
        }

        long current = now(player);
        float original = event.getAmount();

        // ---- 1) 低魔力物理惩罚 ----
        double manaMax = manaBridge == null ? 0.0D : manaBridge.maxMana(player);
        boolean lowMana = manaMax > 0.0D
                && MagicianEffects.isLowMana(manaBridge.currentMana(player), manaMax);
        double amount = MagicianEffects.lowManaPhysicalDamage(original, lowMana);

        // ---- 2) 符文过载：剑击 ×1.5 暴击 ----
        if (MagicianEffects.hasRuneOverload(learned)) {
            amount *= MagicianEffects.RUNE_OVERLOAD_CRIT_MULT;
        }
        if (Math.abs(amount - original) > 1.0E-6D) {
            event.setAmount((float) amount);
        }

        // ---- 3) 符文共鸣：物理命中追加 50% 法伤 ----
        if (MagicianEffects.hasRuneResonance(learned)) {
            double bonus = original * MagicianEffects.RUNE_RESONANCE_PHYS_FROM_SPELL;
            if (bonus > 0.0D) {
                withMagicGuard(id, () -> {
                    target.invulnerableTime = 0;
                    target.hurt(player.damageSources().indirectMagic(player, player), (float) bonus);
                });
            }
        }

        // ---- 4) 剑刃风暴：挥砍发射穿透剑气 ----
        boolean storm = player.hasEffect(ModEffects.ARCANE_SWORD_STORM.get());
        if (storm && MagicianEffects.hasSwordStorm(learned)) {
            swordStormBeam(player);
        }

        // ---- 5) 内置 CD（符文疾风：每连中 3 次无视一次） ----
        boolean flurryBypass = false;
        if (MagicianEffects.hasRuneFlurry(learned)) {
            int hits = FLURRY_HITS.getOrDefault(id, 0) + 1;
            if (hits >= MagicianEffects.RUNE_FLURRY_HITS) {
                FLURRY_HITS.put(id, 0);
                flurryBypass = true;
            } else {
                FLURRY_HITS.put(id, hits);
            }
        }
        Long readyAt = NEXT_ICD.get(id);
        boolean offCooldown = readyAt == null || current >= readyAt;
        if (!offCooldown && !flurryBypass) {
            return;
        }
        NEXT_ICD.put(id, current + MagicianEffects.spellbladeIcdTicks(learned, storm));

        // ---- 6) 甩出副手法术书 + 回蓝 + 通用树反馈 ----
        SpellbladeTriggerHook trigger = spellbladeTrigger;
        boolean cast = trigger != null
                && trigger.triggerFromOffhand(player, target,
                        MagicianEffects.hasRuneOverload(learned));
        if (!cast) {
            return;
        }
        if (manaBridge != null) {
            manaBridge.restoreMana(player, MagicianEffects.spellbladeManaRestore(manaBridge.maxMana(player)));
        }
        onSpellCastFeedback(player);
        LOGGER.info("[magician] 魔纹剑士触发 player={} target={} lowMana={} overload={} flurry={} storm={}",
                player.getGameProfile().getName(), target.getName().getString(), lowMana,
                MagicianEffects.hasRuneOverload(learned), flurryBypass, storm);
    }

    /**
     * 是不是「近战命中」：直接实体与来源实体都是玩家，且不是弹射物 / 爆炸。
     *
     * <p>法术伤害同样是「玩家来源」，所以光靠这个判据不够——真正的隔离靠
     * {@link #IN_SPELLBLADE_CAST} 与 {@link #IN_MAGIC_DAMAGE}：
     * 本类与兼容层自己发起的伤害都在守卫内，进不来。</p>
     */
    private static boolean isMeleeHit(ServerPlayer player, LivingHurtEvent event) {
        return event.getSource().getDirectEntity() == player
                && event.getSource().getEntity() == player
                && !event.getSource().is(DamageTypeTags.IS_PROJECTILE)
                && !event.getSource().is(DamageTypeTags.IS_EXPLOSION);
    }

    // ==================================================================
    // 通用树：法力屏障
    // ==================================================================

    /**
     * 法力屏障（通用树）：按 {@link MagicianEffects#manaBarrierMitigation} 最多减免 30% 伤害。
     *
     * <p>放在 LOW 优先级、且用读-扣-改的原子顺序：<b>先扣蓝再改伤害</b>。
     * 若先改伤害再扣蓝，扣蓝失败时玩家已经白赚了减伤。</p>
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onManaBarrierHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide || !usable(player)) {
            return;
        }
        if (event.getAmount() <= 0.0F) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (!MagicianEffects.hasManaBarrier(learned)) {
            return;
        }
        ManaBridgeHook bridge = manaBridge;
        if (bridge == null) {
            return;
        }
        MagicianEffects.BarrierResult result = MagicianEffects.manaBarrierMitigation(
                event.getAmount(), bridge.currentMana(player), bridge.maxMana(player));
        if (result.blockedDamage() <= 0.0D) {
            return;
        }
        if (!bridge.spendMana(player, result.manaSpent())) {
            return;
        }
        float before = event.getAmount();
        event.setAmount((float) Math.max(0.0D, before - result.blockedDamage()));
        LOGGER.info("[magician] 法力屏障 player={} {} -> {} blocked={} mana={}",
                player.getGameProfile().getName(), before, event.getAmount(),
                result.blockedDamage(), result.manaSpent());
    }

    // ==================================================================
    // 通用树：施法反馈（奥术流转 / 快速咏唱）
    // ==================================================================

    /**
     * 每次成功施法后的反馈，由兼容层在 {@code SpellDamageEvent.Pre} 与剑击触发后调用。
     *
     * <p>只挂「学过」的那一个：奥术流转是通用树根（两条流派都能点），
     * 快速咏唱与法力屏障互斥，所以同一时刻最多各有一个在生效。</p>
     */
    public static void onSpellCastFeedback(ServerPlayer player) {
        if (!usable(player)) {
            return;
        }
        Set<String> learned = effectiveLearned(player);
        if (MagicianEffects.hasArcaneFlow(learned)) {
            player.addEffect(new MobEffectInstance(ModEffects.ARCANE_FLOW.get(),
                    MagicianEffects.ARCANE_FLOW_TICKS, 0, false, false, true));
        }
        if (MagicianEffects.hasQuickCasting(learned)) {
            // 没有专用 MobEffect：直接用原版速度效果承载 2 秒移速窗口（HUD 上显示为「速度」）
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED,
                    MagicianEffects.QUICK_CASTING_SPD_TICKS, 0, false, false, true));
        }
    }

    // ==================================================================
    // 防递归工具
    // ==================================================================

    /** 在「自身伤害」守卫内执行一段结算；已在守卫里时直接跳过（防递归）。 */
    private static void withMagicGuard(UUID id, Runnable action) {
        if (id == null || !IN_MAGIC_DAMAGE.add(id)) {
            return;
        }
        try {
            action.run();
        } finally {
            IN_MAGIC_DAMAGE.remove(id);
        }
    }

    // ==================================================================
    // 清理
    // ==================================================================

    public static void clearPlayer(UUID id) {
        clearRuntimeState(id);
    }

    private static void clearRuntimeState(UUID id) {
        if (id == null) {
            return;
        }
        MATRIX_READY.remove(id);
        SINGULARITY_READY.remove(id);
        STORM_READY.remove(id);
        JUDGMENT_READY.remove(id);
        NEXT_ICD.remove(id);
        FLURRY_HITS.remove(id);
        MATRIX_BURSTS.remove(id);
        SINGULARITIES.remove(id);
        IN_SPELLBLADE_CAST.remove(id);
        IN_MAGIC_DAMAGE.remove(id);
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            removeAllModifiers(player);
            clearPlayer(player.getUUID());
            LAST_KNOWN_MAGICIAN.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        // gameTime 按存档独立：留到下一个存档里就是「还剩几小时的冷却 / 很久没推进的队列」
        MATRIX_READY.clear();
        SINGULARITY_READY.clear();
        STORM_READY.clear();
        JUDGMENT_READY.clear();
        NEXT_ICD.clear();
        FLURRY_HITS.clear();
        MATRIX_BURSTS.clear();
        SINGULARITIES.clear();
        LAST_KNOWN_MAGICIAN.clear();
        IN_SPELLBLADE_CAST.clear();
        IN_MAGIC_DAMAGE.clear();
    }

    /** 诊断行（命令 / 日志用）。 */
    public static String statusLine(ServerPlayer player) {
        Set<String> learned = effectiveLearned(player);
        UUID id = player.getUUID();
        long current = now(player);
        Long icd = NEXT_ICD.get(id);
        return String.format(
                "school=%s armor=%s icdIn=%s flurry=%d/%d matrix=%d singularity=%s storm=%s",
                MagicianEffects.school(learned),
                MagicianEffects.armorEfficiency(learned),
                icd == null ? "-" : String.valueOf(Math.max(0L, icd - current)),
                FLURRY_HITS.getOrDefault(id, 0), MagicianEffects.RUNE_FLURRY_HITS,
                MATRIX_BURSTS.getOrDefault(id, List.of()).size(),
                SINGULARITIES.containsKey(id) ? "active" : "-",
                player.hasEffect(ModEffects.ARCANE_SWORD_STORM.get()));
    }
}
