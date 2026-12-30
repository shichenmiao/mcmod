package com.example.isekai_sins.compat;

import com.example.isekai_life.compat.EpicFightBattleModeCompat;

import com.example.isekai_life.compat.BossCutsceneBridge;

import com.example.isekai_sins.IsekaiSins;
import com.example.isekai_sins.entity.boss.AbstractSinBossEntity;
import com.example.isekai_sins.network.SinNetworkHandler;
import com.example.isekai_sins.network.boss.BossIntroCameraPacket;
import com.example.isekai_life.skill.CameraTransitionMath;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * 大罪 Boss 开场战斗模式的软依赖桥接。
 *
 * <h2>流程</h2>
 * <ol>
 *   <li>Boss 首次锁定目标时调用 {@link #triggerBossIntro(AbstractSinBossEntity, LivingEntity)}；</li>
 *   <li>向 Boss 周围 {@link #INTRO_RADIUS} 格内的玩家下发 {@link BossIntroCameraPacket} 特写运镜，
 *       同时给保护窗并调用 {@link EpicFightBattleModeCompat#forceServerBattleMode(ServerPlayer)}
 *       切入 Epic Fight 战斗姿态（未装 Epic Fight 时该方法内部安全降级返回 false）；</li>
 *   <li>{@link #INTRO_DURATION_TICKS} 后自动复用 {@link BossCutsceneBridge#triggerEndTransition}
 *       把镜头平滑拉回玩家自身视角，并补一次客户端/服务端战斗模式同步。</li>
 * </ol>
 *
 * <p>延迟收镜走服务端 tick 队列，不改客户端类、不新增网络包；客户端只认
 * {@link BossIntroCameraPacket} 的 Consumer 钩子。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID)
public final class BossCombatModeBridge {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_sins/boss_combat");

    /** 开场运镜影响的玩家范围（格）。 */
    private static final double INTRO_RADIUS = 24.0D;

    /** 开场特写运镜时长（tick）。 */
    private static final int INTRO_DURATION_TICKS = 40;

    /** 特写相机相对 Boss 的水平距离（格）。 */
    private static final double CAMERA_DISTANCE = 5.0D;

    /** 特写相机相对 Boss 眼睛的高度偏移（格）。 */
    private static final double CAMERA_HEIGHT = 1.2D;

    private record PendingEnd(ServerLevel level, ServerPlayer player, long dueGameTime) {
    }

    private static final List<PendingEnd> PENDING_ENDS = new ArrayList<>();
    private static boolean sendWarned;

    private BossCombatModeBridge() {
    }

    /**
     * 触发 Boss 开场特写运镜与战斗姿态切换。
     *
     * @param boss        发难的大罪 Boss
     * @param focusTarget 当前锁定的目标（可空，仅用于决定取景方向）
     * @return 实际通知到的玩家数
     */
    public static int triggerBossIntro(AbstractSinBossEntity boss, LivingEntity focusTarget) {
        if (boss == null || boss.level().isClientSide()) {
            return 0;
        }
        if (!(boss.level() instanceof ServerLevel level)) {
            return 0;
        }

        Vec3 cameraPos = computeIntroCameraPosition(boss, focusTarget);
        Vec3 lookAt = new Vec3(boss.getX(), boss.getEyeY(), boss.getZ());
        Vec3 delta = lookAt.subtract(cameraPos);
        float yaw = (float) (Mth.atan2(delta.z, delta.x) * (180.0D / Math.PI)) - 90.0F;
        double horizontal = Math.sqrt(delta.x * delta.x + delta.z * delta.z);
        float pitch = (float) -(Mth.atan2(delta.y, horizontal) * (180.0D / Math.PI));

        BossIntroCameraPacket packet = new BossIntroCameraPacket(
                boss.getId(), cameraPos.x, cameraPos.y, cameraPos.z, yaw, pitch, INTRO_DURATION_TICKS);

        long now = level.getGameTime();
        double radiusSquared = INTRO_RADIUS * INTRO_RADIUS;
        int notified = 0;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) {
                continue;
            }
            if (player.distanceToSqr(boss) > radiusSquared) {
                continue;
            }

            // 开场期间保护玩家，并按需切服务端 Epic Fight 战斗姿态（缺模组时内部降级）
            BossCutsceneBridge.grantProtection(
                    player, INTRO_DURATION_TICKS + CameraTransitionMath.PROTECTION_TICKS);
            EpicFightBattleModeCompat.forceServerBattleMode(player);

            if (!sendIntroPacket(player, packet)) {
                continue;
            }
            PENDING_ENDS.removeIf(pending -> pending.player == player);
            PENDING_ENDS.add(new PendingEnd(level, player, now + INTRO_DURATION_TICKS));
            notified++;
        }
        return notified;
    }

    /** 服务端 tick：到点复用现有收镜链路，把镜头拉回玩家自身眼位与朝向。 */
    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) {
            return;
        }
        if (PENDING_ENDS.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        Iterator<PendingEnd> iterator = PENDING_ENDS.iterator();
        while (iterator.hasNext()) {
            PendingEnd pending = iterator.next();
            if (pending.level != level) {
                continue;
            }
            if (pending.player.isRemoved() || !pending.player.isAlive()) {
                iterator.remove();
                continue;
            }
            if (now < pending.dueGameTime) {
                continue;
            }
            iterator.remove();
            ServerPlayer player = pending.player;
            // radius 取「眼高 + ε」：终点 y 用的是眼位，只有玩家自己落在半径内，不会把旁边玩家也拽过来
            BossCutsceneBridge.triggerEndTransition(level,
                    player.getX(), player.getEyeY(), player.getZ(),
                    player.getYRot(), player.getXRot(),
                    player.getEyeHeight() + 0.05D, false);
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        PENDING_ENDS.clear();
    }

    /** 相机放在 Boss 朝向目标的一侧，回看 Boss 眼睛。 */
    private static Vec3 computeIntroCameraPosition(AbstractSinBossEntity boss, LivingEntity focusTarget) {
        double dx = 0.0D;
        double dz = 0.0D;
        if (focusTarget != null && focusTarget != boss) {
            dx = focusTarget.getX() - boss.getX();
            dz = focusTarget.getZ() - boss.getZ();
        }
        double length = Math.sqrt(dx * dx + dz * dz);
        if (length < 1.0E-4D) {
            // 没有有效目标时沿 Boss 自身朝向的正前方取景
            float yawRad = boss.getYRot() * Mth.DEG_TO_RAD;
            dx = -Mth.sin(yawRad);
            dz = Mth.cos(yawRad);
            length = 1.0D;
        }
        double nx = dx / length;
        double nz = dz / length;
        return new Vec3(
                boss.getX() + nx * CAMERA_DISTANCE,
                boss.getEyeY() + CAMERA_HEIGHT,
                boss.getZ() + nz * CAMERA_DISTANCE);
    }

    private static boolean sendIntroPacket(ServerPlayer player, BossIntroCameraPacket packet) {
        try {
            SinNetworkHandler.sendToPlayer(player, packet);
            return true;
        } catch (Throwable error) {
            if (!sendWarned) {
                sendWarned = true;
                LOGGER.warn("[boss-combat] 开场运镜包下发失败（确认 BossIntroCameraPacket 已注册）: {}: {}",
                        error.getClass().getSimpleName(), error.getMessage());
            }
            return false;
        }
    }
}
