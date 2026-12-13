package com.example.isekai_life.compat;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.BossCutsceneTransitionPacket;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.skill.CameraTransitionMath;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Boss 过场与服务端的联动入口——<b>外部 Boss 模组只需要调一个方法</b>：
 *
 * <pre>{@code
 * BossCutsceneBridge.triggerEndTransition(level, x, y, z, yaw, pitch, 24.0D, false);
 * }</pre>
 *
 * <h2>它替调用方做完三件事</h2>
 * <ol>
 *   <li><b>伤害保护窗</b>：把范围内的玩家登记进 {@link #PROTECTION_UNTIL}。过场刚切回控制时
 *       玩家还在重新定位鼠标，这半秒里挨一发满伤害是最典型的差评来源；</li>
 *   <li><b>服务端战斗模式</b>：{@code ServerPlayerPatch#toBattleMode(true)}，让服务端的伤害/
 *       动作判定与客户端动画层同步进战斗；</li>
 *   <li><b>通知客户端拉镜</b>：下发 {@link BossCutsceneTransitionPacket}，客户端做平滑插值，
 *       并在本地再补一次 {@code LocalPlayerPatch} 同步。</li>
 * </ol>
 *
 * <h2>为什么不用「事件」而是公开静态方法</h2>
 * 外部 Boss 模组只关心"我的过场演完了，把控制权平滑交还给玩家"。让它自己去拼包、自己算
 * 保护窗、自己调两种 patch，等于把本模组的内部协议暴露给每个用户。这里收成一个方法，
 * 参数也只有过场终点与范围——版本演进时改这里，而不是改所有调用方。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID)
public final class BossCutsceneBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/boss_cutscene");

    /**
     * 受保护玩家 → 保护窗截止 gameTime。
     *
     * <p>用 {@link ConcurrentHashMap}：写入发生在服务端主线程，但外部模组可能从别的线程
     * 调 {@code triggerEndTransition}（例如自己的网络回调），读又发生在伤害事件里。</p>
     */
    private static final Map<UUID, Long> PROTECTION_UNTIL = new ConcurrentHashMap<>();

    /** 保护窗表超过这个规模就顺手清一次过期项，避免长期运行后无限增长。 */
    private static final int PRUNE_THRESHOLD = 256;

    private static volatile boolean sendWarned;

    private BossCutsceneBridge() {
    }

    // ==================================================================
    // 公开 API
    // ==================================================================

    /**
     * 过场结束：范围内所有存活非旁观玩家进入平滑拉镜 + 战斗模式 + 伤害保护。
     *
     * @param level      过场所在的维度（只影响<b>本维度</b>玩家）
     * @param cutsceneX  终点相机 X（绝对坐标）
     * @param cutsceneY  终点相机 Y（绝对坐标）
     * @param cutsceneZ  终点相机 Z（绝对坐标）
     * @param cutsceneYaw 终点朝向 yaw
     * @param cutscenePitch 终点朝向 pitch
     * @param radius     影响半径（格，按终点坐标算距离）；传 0 或负数表示只影响坐标点上的玩家
     * @param skipped    玩家是否已要求快速收镜（true 则时长用 {@code SKIP_TICKS}）
     * @return 实际通知到的玩家数（0 表示范围内没人，调用方可以据此决定要不要播其它表现）
     */
    public static int triggerEndTransition(ServerLevel level,
                                           double cutsceneX, double cutsceneY, double cutsceneZ,
                                           float cutsceneYaw, float cutscenePitch,
                                           double radius, boolean skipped) {
        if (level == null) {
            return 0;
        }

        int duration = CameraTransitionMath.clampDuration(
                CameraTransitionMath.STANDARD_TICKS, skipped);
        long now = level.getGameTime();
        long protectUntil = now + CameraTransitionMath.PROTECTION_TICKS;

        double safeRadius = Math.max(0.0D, radius);
        double radiusSquared = safeRadius * safeRadius;

        BossCutsceneTransitionPacket packet = new BossCutsceneTransitionPacket(
                cutsceneX, cutsceneY, cutsceneZ, cutsceneYaw, cutscenePitch, duration, true);

        if (PROTECTION_UNTIL.size() > PRUNE_THRESHOLD) {
            pruneExpired(now);
        }

        int notified = 0;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) {
                continue;
            }
            if (player.distanceToSqr(cutsceneX, cutsceneY, cutsceneZ) > radiusSquared) {
                continue;
            }

            // 1) 保护窗先写：哪怕后面两步都失败，至少玩家不会在切回控制的瞬间被打断
            PROTECTION_UNTIL.put(player.getUUID(), protectUntil);

            // 2) 服务端战斗模式（反射失败只是不同步，不阻断后面的下发）
            EpicFightBattleModeCompat.forceServerBattleMode(player);

            // 3) 客户端拉镜
            if (sendTransitionPacket(player, packet)) {
                notified++;
            }
        }

        if (notified > 0) {
            LOGGER.debug("[boss-cutscene] 过场联动结束 players={} duration={} skipped={}",
                    notified, duration, skipped);
        }
        return notified;
    }

    /** 外部模组想在过场开始（而不是结束）就先挂上保护窗时用这个（不触发任何拉镜）。 */
    public static void grantProtection(ServerPlayer player, int ticks) {
        if (player == null || ticks <= 0) {
            return;
        }
        long now = gameTimeOf(player);
        PROTECTION_UNTIL.merge(player.getUUID(), now + ticks, Math::max);
    }

    /** 玩家此刻是否在过场保护窗内。 */
    public static boolean isProtected(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        UUID id = player.getUUID();
        Long until = PROTECTION_UNTIL.get(id);
        if (until == null) {
            return false;
        }
        long now = gameTimeOf(player);
        if (now < until) {
            return true;
        }
        PROTECTION_UNTIL.remove(id);
        return false;
    }

    /** 手动解除某个玩家的保护（调试命令用）。 */
    public static void clearProtection(ServerPlayer player) {
        if (player != null) {
            PROTECTION_UNTIL.remove(player.getUUID());
        }
    }

    /** 当前保护窗表大小（状态下发 / 调试用）。 */
    public static int protectionCount() {
        return PROTECTION_UNTIL.size();
    }

    // ==================================================================
    // 事件
    // ==================================================================

    /**
     * 保护窗内直接取消伤害。
     *
     * <p>用 {@link EventPriority#HIGHEST} 而不是 {@code LOWEST}：其它模组的减伤/免疫逻辑大多在
     * {@code LOWEST} 之后跑，走到我们这里时伤害已被修过一轮。HIGHEST 能保证"这一下干脆不发生"，
     * 而不是"被打掉 80% 再挡下 20%"——后者仍然会触发受击动画与击退。</p>
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (isProtected(player)) {
            event.setAmount(0.0F);
            event.setCanceled(true);
        }
    }

    /** 服务器停止时清表：静态 Map 不该跨存档/跨服实例残留。 */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PROTECTION_UNTIL.clear();
    }

    // ==================================================================
    // 内部
    // ==================================================================

    /**
     * 下发拉镜包，并吞掉"包还没注册"这类错误。
     *
     * <p>为什么要有这层兜底：本类可能比 {@code NetworkHandler.register()} 更早被外部模组调用
     * （例如它的 Boss 生成事件在本模组的 {@code FMLCommonSetupEvent} 之前）。未注册的包在
     * {@code SimpleChannel.send} 会直接抛异常——外部模组不应该因为我们没注册包就崩掉。</p>
     */
    private static boolean sendTransitionPacket(ServerPlayer player,
                                                BossCutsceneTransitionPacket packet) {
        try {
            NetworkHandler.sendToPlayer(player, packet);
            return true;
        } catch (Throwable error) {
            if (!sendWarned) {
                sendWarned = true;
                LOGGER.warn("[boss-cutscene] 拉镜包下发失败（确认 BossCutsceneTransitionPacket 已注册）: {}: {}",
                        error.getClass().getSimpleName(), error.getMessage());
            }
            return false;
        }
    }

    private static long gameTimeOf(ServerPlayer player) {
        try {
            return player.serverLevel().getGameTime();
        } catch (Throwable ignored) {
            // 极端情况（玩家已脱离 level）拿不到时间：保守返回 0，让保护窗继续有效
            return 0L;
        }
    }

    private static void pruneExpired(long now) {
        PROTECTION_UNTIL.entrySet().removeIf(entry -> entry.getValue() <= now);
    }
}
