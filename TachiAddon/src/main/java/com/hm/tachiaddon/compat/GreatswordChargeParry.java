package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.compat.GreatswordChargeLogic.ParryResult;
import com.hm.tachiaddon.gameasset.AddonAnimations;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.gameasset.EpicFightSounds;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.damagesource.EpicFightDamageTypeTags;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 大剑蓄力斩的招架与倍率结算（全部绑定在蓄力斩动画时间上）。
 *
 * <ul>
 *   <li><b>招架</b>：{@link LivingAttackEvent}(HIGHEST) 中，玩家正在播 {@code GREATSWORD_CHARGE_SLASH}
 *       且存在未过期会话时，按与 {@link BattoParry} 相同的可格挡 / 正面判定过滤，再用
 *       {@link BattoParryWindow#tierAt(int, int)} 定档：完美 → {@code PERFECT}，否则 {@code NORMAL}。
 *       伤害被取消，会话的招架结果用 {@link GreatswordChargeLogic#mergeParry} 合并（完美优先、只升不降、不叠加）。</li>
 *   <li><b>倍率</b>：{@link LivingHurtEvent}(LOWEST) 中，只要攻击者是持有未过期会话且正在播蓄力斩的玩家，
 *       就按 {@link GreatswordChargeLogic#multiplier(int, ParryResult)} 放大伤害；同一刀命中多个目标都生效，
 *       不会在第一个目标后清除会话（会话保留到动画结束、超时或新一次 {@link #beginSlash} 重置）。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GreatswordChargeParry {

    /** 蓄力斩会话有效期：60 tick，覆盖 1.60s 动画与收招余量。 */
    private static final int SESSION_DURATION_TICKS = 60;

    /** 玩家 UUID → 本次蓄力斩会话。 */
    private static final Map<UUID, SlashSession> SESSIONS = new ConcurrentHashMap<>();

    /**
     * 本次蓄力斩会话：阶段（1..3）、已累积的招架结果、过期 gameTime。
     */
    public record SlashSession(int stage, ParryResult parry, long expireAt) {
    }

    private GreatswordChargeParry() {
    }

    /** 记录本次蓄力斩会话：阶段 stage、招架 NONE、45 tick 后过期。新会话直接覆盖旧会话。 */
    public static void beginSlash(Player player, int stage) {
        if (player == null) {
            return;
        }
        SESSIONS.put(player.getUUID(),
                new SlashSession(stage, ParryResult.NONE, player.level().getGameTime() + SESSION_DURATION_TICKS));
    }

    public static void clearSession(Player player) {
        if (player != null) {
            SESSIONS.remove(player.getUUID());
        }
    }

    /**
     * 当前玩家蓄力斩会话的阶段：会话存在且未过期返回阶段（1..3），否则返回 1。
     */
    public static int activeStage(Player player) {
        if (player == null) {
            return 1;
        }
        SlashSession session = SESSIONS.get(player.getUUID());
        if (session != null && player.level().getGameTime() <= session.expireAt()) {
            return session.stage();
        }
        return 1;
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        SESSIONS.remove(event.getEntity().getUUID());
    }

    // ------------------------------------------------------------------ 招架

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (event.getAmount() <= 0.0F) {
            return;
        }

        UUID uuid = player.getUUID();
        SlashSession session = SESSIONS.get(uuid);
        if (session == null) {
            return;
        }
        long now = player.level().getGameTime();
        if (now > session.expireAt()) {
            SESSIONS.remove(uuid, session);
            return;
        }

        int elapsed = slashElapsedTicks(player);
        if (elapsed < 0) {
            return;
        }

        if (!isBlockable(event.getSource())) {
            Tachiaddon.LOGGER.info("[tachiaddon] greatsword charge parry ignored: elapsed={}t reason=unblockable source={}",
                    elapsed, event.getSource().getMsgId());
            return;
        }
        if (!isFromFront(player, event.getSource())) {
            Tachiaddon.LOGGER.info("[tachiaddon] greatsword charge parry ignored: elapsed={}t reason=behind", elapsed);
            return;
        }

        int perfectTicks = PerfectBlockBridge.windowTicks();
        BattoParryWindow.Tier tier = BattoParryWindow.tierAt(elapsed, perfectTicks);
        ParryResult incoming = tier == BattoParryWindow.Tier.PERFECT ? ParryResult.PERFECT : ParryResult.NORMAL;

        event.setCanceled(true);

        ParryResult merged = GreatswordChargeLogic.mergeParry(session.parry(), incoming);
        SlashSession updated = new SlashSession(session.stage(), merged, session.expireAt());
        SESSIONS.put(uuid, updated);

        if (tier == BattoParryWindow.Tier.PERFECT) {
            boolean fired = player instanceof ServerPlayer serverPlayer
                    && PerfectBlockBridge.firePerfectBlock(serverPlayer, elapsed, event.getSource());
            if (!fired) {
                // 没装 PerfectBlock（或调用失败）时的兜底高音；必须走 level().playSound
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        EpicFightSounds.CLASH.get(), SoundSource.PLAYERS, 1.0F, 1.2F);
            }
        } else {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    EpicFightSounds.CLASH.get(), SoundSource.PLAYERS, 1.0F, 0.95F);
        }

        float multiplier = GreatswordChargeLogic.multiplier(updated.stage(), merged);
        String messageKey = incoming == ParryResult.PERFECT
                ? "message.tachiaddon.greatsword_charge.parry_perfect"
                : "message.tachiaddon.greatsword_charge.parry_normal";
        player.displayClientMessage(Component.translatable(messageKey,
                String.format(Locale.ROOT, "%.1f", multiplier)), true);

        Tachiaddon.LOGGER.info(
                "[tachiaddon] greatsword charge {} parry at {}t (perfect window {}t): stage={} stageParry={} -> x{}",
                incoming, elapsed, perfectTicks, updated.stage(), merged,
                String.format(Locale.ROOT, "%.2f", multiplier));
    }

    // ------------------------------------------------------------------ 倍率

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity().level().isClientSide()) {
            return;
        }

        Entity attacker = event.getSource().getEntity();
        if (!(attacker instanceof Player player)) {
            return;
        }

        UUID uuid = player.getUUID();
        SlashSession session = SESSIONS.get(uuid);
        if (session == null) {
            return;
        }
        if (player.level().getGameTime() > session.expireAt()) {
            SESSIONS.remove(uuid, session);
            return;
        }
        if (slashElapsedTicks(player) < 0) {
            // 动画已结束（会话还挂在表里但不再生效）；保留到 beginSlash 覆盖也无用，顺手清掉
            SESSIONS.remove(uuid, session);
            return;
        }

        float multiplier = GreatswordChargeLogic.multiplier(session.stage(), session.parry());
        if (multiplier == 1.0F) {
            return;
        }
        float before = event.getAmount();
        if (before <= 0.0F) {
            return;
        }
        event.setAmount(before * multiplier);

        Tachiaddon.LOGGER.info(
                "[tachiaddon] greatsword charge bonus applied: stage={} parry={} {} -> {} (x{})",
                session.stage(), session.parry(), String.format(Locale.ROOT, "%.2f", before),
                String.format(Locale.ROOT, "%.2f", event.getAmount()),
                String.format(Locale.ROOT, "%.2f", multiplier));
    }

    // ------------------------------------------------------------------ 工具

    /**
     * 玩家此刻是否正在播蓄力斩；是则返回已过 tick 数，否则 -1。
     * 与 {@link BattoParry} 一样比较 accessor 实例而非动画名字符串。
     */
    private static int slashElapsedTicks(Player player) {
        if (AddonAnimations.GREATSWORD_CHARGE_SLASH == null) {
            return -1;
        }
        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);
        if (patch == null) {
            return -1;
        }
        AnimationPlayer animationPlayer = patch.getAnimator().getPlayerFor(null);
        if (animationPlayer == null
                || !AddonAnimations.GREATSWORD_CHARGE_SLASH.equals(animationPlayer.getRealAnimation())) {
            return -1;
        }
        return BattoParryWindow.ticksOf(animationPlayer.getElapsedTime());
    }

    /** 挡不住的伤害：穿无敌、穿甲、爆炸、EF 标记为不可格挡的（逻辑与 BattoParry 一致）。 */
    private static boolean isBlockable(DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && !source.is(DamageTypeTags.BYPASSES_ARMOR)
                && !source.is(DamageTypeTags.IS_EXPLOSION)
                && !source.is(EpicFightDamageTypeTags.UNBLOCKALBE);
    }

    /**
     * 只招架正面来的攻击；无来源坐标（命令 / 环境伤害）按正面处理（逻辑与 BattoParry 一致）。
     */
    private static boolean isFromFront(Player player, DamageSource source) {
        Vec3 position = source.getSourcePosition();
        if (position == null) {
            return true;
        }
        Vec3 toSource = position.subtract(player.position());
        if (toSource.lengthSqr() < 1.0E-6D) {
            return true;
        }
        return toSource.normalize().dot(player.getViewVector(1.0F)) > 0.0D;
    }
}
