package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.AddonAnimations;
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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 拔刀斩的格挡 / 完美格挡判定（全部绑定在动画时间上，不看右键）。
 *
 * <h3>时间轴（从按下左键、拔刀斩开始播那一刻起算）</h3>
 * <pre>
 * 0t ──────────── 8t（0.4s）──────────── 动画结束（约 11~12t）
 * │   完美格挡 ×1.5   │        普通格挡 ×1.2      │
 * └──── 挡下即完美 ───┴──── 挡下只是普通 ──────────┘
 * </pre>
 *
 * <ul>
 *   <li><b>完美格挡</b>：{@code elapsed < perfectTicks}（默认 8 tick = 0.4 秒，从 efperfectblock 配置读）
 *       → 挡下后调 {@code PerfectBlockApi.triggerPerfectAction}，复用它的「叮」+「完美格挡！」HUD；</li>
 *   <li><b>普通格挡</b>：0.4 秒之后、动画仍在播期间的挡下 → 只播 Epic Fight 的 CLASH 音效；</li>
 *   <li>动画播完（{@code battoElapsedTicks < 0}）就不再有格挡判定，什么都不挡。</li>
 * </ul>
 *
 * <h3>为什么不再看右键</h3>
 * <p>上一版靠「玩家有原生格挡姿态就放手给 EF」来触发完美档，实际手感变成「必须举盾」，
 * 与「拔刀瞬间自带格挡」的定位冲突。现在两档都由本模组在 {@link LivingAttackEvent} 里按时间判，
 * Epic Fight 的原生格挡逻辑一行没改（它照旧处理其它动作）。</p>
 *
 * <h3>为什么不会重复触发 / 丢显示</h3>
 * <p>本模组在 {@code LivingAttackEvent}(HIGHEST) 就把这一击取消掉，EF 的 {@code tryHurt} 不会跑，
 * 因此 PerfectBlock 自己不会再对同一击判一次 —— 完美档只由我们主动上报一次，
 * 「叮」与 HUD 都只出一次；没装 PerfectBlock 时降级为 CLASH 高音，不会静默。</p>
 *
 * <h3>生效范围</h3>
 * <p>倍率只挂在「本次拔刀斩打出去的那一下」：{@link LivingHurtEvent} 里要求攻击者是玩家本人、
 * 且玩家此刻仍在播 {@code BATTOJUTSU}，消费一次即清除；每次 {@code begin()} 还会清一次残留。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BattoParry {

    /** 倍率有效期：40 tick（2 秒），覆盖动画 + 判定窗口 */
    private static final int BONUS_DURATION_TICKS = 40;

    /** 玩家 UUID → 本次拔刀斩待生效的档位 */
    private static final Map<UUID, Mark> MARKS = new ConcurrentHashMap<>();

    private record Mark(BattoParryWindow.Tier tier, long expireAt) {
    }

    private BattoParry() {
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        MARKS.remove(event.getEntity().getUUID());
    }

    // ------------------------------------------------------------------ 格挡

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

        int elapsed = battoElapsedTicks(player);

        // 不在拔刀斩动画里：完全静默（普通挨打不该刷日志，也不该被这里挡）
        if (elapsed < 0) {
            return;
        }

        if (!isBlockable(event.getSource())) {
            Tachiaddon.LOGGER.info("[tachiaddon] batto parry ignored: elapsed={}t reason=unblockable source={}",
                    elapsed, event.getSource().getMsgId());
            return;
        }
        if (!isFromFront(player, event.getSource())) {
            Tachiaddon.LOGGER.info("[tachiaddon] batto parry ignored: elapsed={}t reason=behind", elapsed);
            return;
        }

        int perfectTicks = PerfectBlockBridge.windowTicks();
        BattoParryWindow.Tier tier = BattoParryWindow.tierAt(elapsed, perfectTicks);

        event.setCanceled(true);
        mark(player, tier);

        if (tier == BattoParryWindow.Tier.PERFECT) {
            boolean fired = player instanceof ServerPlayer serverPlayer
                    && PerfectBlockBridge.firePerfectBlock(serverPlayer, elapsed, event.getSource());

            if (!fired) {
                // 没装 PerfectBlock（或它拒收）：至少给一个可分辨的高音，别静默。
                // ⚠ 必须走 level().playSound(...)：ServerPlayer#playSound 在 1.20.1 会把玩家本人
                //   排除在广播之外，服务端调用时自己听不到 CLASH（只有旁边的人听得到）。
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        EpicFightSounds.CLASH.get(), SoundSource.PLAYERS, 1.0F, 1.15F);
            }
        } else {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    EpicFightSounds.CLASH.get(), SoundSource.PLAYERS, 1.0F, 0.95F);
        }

        Tachiaddon.LOGGER.info("[tachiaddon] batto {} block at {}t (perfect window {}t) -> x{}", tier, elapsed,
                perfectTicks, BattoParryWindow.multiplier(tier));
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

        Mark mark = MARKS.get(player.getUUID());

        if (mark == null) {
            return;
        }
        if (player.level().getGameTime() > mark.expireAt()) {
            MARKS.remove(player.getUUID(), mark);
            return;
        }
        if (battoElapsedTicks(player) < 0) {
            return;
        }

        MARKS.remove(player.getUUID(), mark);

        float before = event.getAmount();
        event.setAmount(before * BattoParryWindow.multiplier(mark.tier()));
        Tachiaddon.LOGGER.info("[tachiaddon] batto parry {} bonus applied: {} -> {} (x{})", mark.tier(),
                String.format("%.2f", before), String.format("%.2f", event.getAmount()),
                BattoParryWindow.multiplier(mark.tier()));
    }

    // ------------------------------------------------------------------ 工具

    private static void mark(Player player, BattoParryWindow.Tier tier) {
        Mark previous = MARKS.get(player.getUUID());
        BattoParryWindow.Tier merged = previous == null ? tier
                : BattoParryWindow.merge(previous.tier(), tier);

        MARKS.put(player.getUUID(), new Mark(merged, player.level().getGameTime() + BONUS_DURATION_TICKS));
    }

    /** 新一次拔刀斩开始：清掉上一刀残留的档位，保证倍率只属于本次动作。 */
    public static void resetSession(Player player) {
        MARKS.remove(player.getUUID());
    }

    /**
     * 玩家此刻是否正在播拔刀斩；是则返回已过 tick 数，否则 -1。
     *
     * <p>用 {@code getPlayerFor(null)} 取主层当前动画播放器；用 {@code getRealAnimation()} 比 accessor
     * （同一个静态实例），不要拿动画名去比字符串。</p>
     */
    private static int battoElapsedTicks(Player player) {
        if (AddonAnimations.BATTOJUTSU == null) {
            return -1;
        }

        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);

        if (patch == null) {
            return -1;
        }

        AnimationPlayer animationPlayer = patch.getAnimator().getPlayerFor(null);

        if (animationPlayer == null || !AddonAnimations.BATTOJUTSU.equals(animationPlayer.getRealAnimation())) {
            return -1;
        }
        return BattoParryWindow.ticksOf(animationPlayer.getElapsedTime());
    }

    /** 挡不住的伤害：穿无敌、穿甲、爆炸、EF 标记为不可格挡的 */
    private static boolean isBlockable(DamageSource source) {
        return !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && !source.is(DamageTypeTags.BYPASSES_ARMOR)
                && !source.is(DamageTypeTags.IS_EXPLOSION)
                && !source.is(EpicFightDamageTypeTags.UNBLOCKALBE);
    }

    /**
     * 只招架正面来的攻击。
     * 命令伤害 / 环境伤害没有来源坐标（{@code getSourcePosition()} 为 null），按「正面」处理，
     * 否则用 {@code /damage} 测试时永远招架不到。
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
