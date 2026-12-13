package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.EpicFightBattleModeCompat;
import com.example.isekai_life.skill.CameraTransitionMath;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Boss 过场「平滑拉镜」的客户端执行器。
 *
 * <h2>三段式：起手 → 逐帧插值 → 交还控制</h2>
 * <ol>
 *   <li><b>起手</b>：收到 {@code BossCutsceneTransitionPacket} 就记下起点（玩家当前眼位与朝向）
 *       和终点（服务端给的绝对坐标与朝向），把 {@code active} 打开；</li>
 *   <li><b>逐帧插值</b>：tick 里推进 {@code elapsedTicks}，渲染回调
 *       {@code ComputeCameraAngles} 里用 {@code (elapsedTicks + partialTick) / totalTicks}
 *       算出连续进度，角度与坐标都走 {@link CameraTransitionMath} 的缓出插值；</li>
 *   <li><b>交还控制</b>：最后一 tick 把玩家朝向直接设成终点朝向再关掉 {@code active}——
 *       否则镜头一松手就会弹回玩家原来的视角，玩家会觉得"过场白看了"。</li>
 * </ol>
 *
 * <h2>为什么要锁玩家视角</h2>
 * 过场期间玩家仍然能甩鼠标（服务端并没有冻结移动）。如果放任不管，{@code Camera.setup} 会先用
 * 玩家自己的 yaw/pitch 算一次基准，再由我们覆盖——两个来源打架，画面就会抖。这里每 tick 把
 * 玩家视角钳在起始朝向附近一个很小的窗口里（{@link #MAX_YAW_DRIFT} / {@link #MAX_PITCH_DRIFT}），
 * 并同步 {@code yRotO / xRotO} 消除渲染插值抖动。
 *
 * <h2>⛔ 生产环境的坑：{@code Camera#setPosition} 是 protected 且会被重映射</h2>
 * 1.20.1 的 {@code Camera#setPosition(double,double,double)} 是 <b>protected</b>，必须
 *    {@code setAccessible(true)}；
 * 2. 生产环境里它叫 {@code m_90575_}，{@code getDeclaredMethod("setPosition", …)} 会失败，
 *    而开发环境里又只有原名。
 * 所以取法是「先按名字，失败后按<b>签名</b>扫」：{@code Camera} 里参数为
 * {@code (double,double,double)}、返回 {@code void}、非静态的方法只有它一个，签名比名字可靠。
 * 拿不到就降级为「只插值角度」，过场照常可看。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT)
public final class ClientCameraTransitionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/boss_cutscene");

    /**
     * 过场期间允许玩家把视角甩离起始朝向的窗口（度）。
     *
     * <p>不是完全锁死：完全锁死会让鼠标出现"粘住"的手感；给 6° / 4° 的余量，既保留一点点
     * "我还能看"的反馈，又足以让 {@code Camera.setup} 的基准不漂。</p>
     */
    private static final float MAX_YAW_DRIFT = 6.0F;
    private static final float MAX_PITCH_DRIFT = 4.0F;

    // ---- 起点（拉镜开始时玩家的眼位与朝向）----
    private static volatile double startX;
    private static volatile double startY;
    private static volatile double startZ;
    private static volatile float startYaw;
    private static volatile float startPitch;

    // ---- 终点（服务端下发）----
    private static volatile double targetX;
    private static volatile double targetY;
    private static volatile double targetZ;
    private static volatile float targetYaw;
    private static volatile float targetPitch;

    // ---- 运行状态 ----
    private static volatile boolean active;
    private static volatile int totalTicks;
    private static volatile int elapsedTicks;
    private static volatile boolean forceBattleMode;

    /** 视角锁定基准（起手时的玩家朝向）。 */
    private static volatile float lockedYaw;
    private static volatile float lockedPitch;

    /**
     * 是否已经用真实相机位置覆盖过起点。
     *
     * <p>起手时只能拿玩家眼位（主线程拿不到渲染线程的 {@code Camera}）；第三人称下眼位与相机
     * 实际位置差一截，直接用它当起点会让第一帧明显跳一下。所以在渲染回调第一次进来时，
     * 用相机当前位置替换起点——这一跳就消失了。</p>
     */
    private static volatile boolean capturedCameraOrigin;

    // ---- 相机位置反射（一次性探测）----
    private static volatile boolean cameraSetterProbed;
    private static volatile Method cameraSetPosition;
    private static volatile boolean cameraReflectionWarned;

    private ClientCameraTransitionHandler() {
    }

    // ==================================================================
    // 对外接口
    // ==================================================================

    /**
     * 开始一次拉镜。
     *
     * @param x               终点相机 X（绝对坐标）
     * @param y               终点相机 Y（绝对坐标）
     * @param z               终点相机 Z（绝对坐标）
     * @param yaw             终点朝向 yaw（度）
     * @param pitch           终点朝向 pitch（度）
     * @param durationTicks   拉镜时长；<b>已在服务端钳制过</b>，这里只做 {@code >= 1} 的防御
     * @param forceBattleMode 拉镜过程中/结束时是否同步 Epic Fight 战斗模式
     */
    public static void startTransition(double x, double y, double z, float yaw, float pitch,
                                       int durationTicks, boolean forceBattleMode) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            // 还在加载画面 / 断线瞬间：这次拉镜直接丢弃，不留下半激活状态
            reset();
            return;
        }

        Vec3 eye = player.getEyePosition(1.0F);
        startX = eye.x;
        startY = eye.y;
        startZ = eye.z;
        startYaw = player.getYRot();
        startPitch = player.getXRot();

        targetX = x;
        targetY = y;
        targetZ = z;
        targetYaw = yaw;
        targetPitch = pitch;

        lockedYaw = startYaw;
        lockedPitch = startPitch;

        // ⚠ 不要在这里套 CameraTransitionMath.clampDuration(…, false)：服务端可能已经给出
        // SKIP_TICKS=8，再钳一次会被 MIN_TICKS=16 抬回去，"快速收镜"就失效了。
        totalTicks = Math.max(1, durationTicks);
        elapsedTicks = 0;
        capturedCameraOrigin = false;
        ClientCameraTransitionHandler.forceBattleMode = forceBattleMode;
        active = true;

        LOGGER.debug("[boss-cutscene] 拉镜开始 ticks={} target=({}, {}, {}) yaw={} pitch={} battle={}",
                totalTicks, x, y, z, yaw, pitch, forceBattleMode);
    }

    /**
     * 快速收镜：把剩余时长压到 {@link CameraTransitionMath#SKIP_TICKS}（0.4s），并立刻补一次
     * 战斗模式同步。
     *
     * <p>玩家按 ESC 的语义是"我看够了"：此时若直接跳到终点会有硬切感，继续慢慢拉又让人等；
     * 0.4s 是两者之间的折中。已经快结束时（剩余 &lt;= SKIP_TICKS）不再压缩，只补同步——
     * 免得把剩余 2 tick 反而"延长"到 8 tick。</p>
     */
    public static void requestFastSkip() {
        if (!active) {
            return;
        }
        int remaining = totalTicks - elapsedTicks;
        if (remaining > CameraTransitionMath.SKIP_TICKS) {
            totalTicks = elapsedTicks + CameraTransitionMath.SKIP_TICKS;
            LOGGER.debug("[boss-cutscene] 玩家跳过过场，剩余压缩到 {} tick", totalTicks - elapsedTicks);
        }
        // 不论是否压缩都要"立刻确保"：玩家在过场里已经等了一会，切回控制时不能还是脱离战斗。
        EpicFightBattleModeCompat.forceClientBattleMode();
    }

    /** 是否正在拉镜（给 HUD / 其它 handler 判断"此刻镜头不归玩家"）。 */
    public static boolean isActive() {
        return active;
    }

    /** 强制中止并清理状态（掉线重连、异常兜底用）。 */
    public static void reset() {
        active = false;
        elapsedTicks = 0;
        totalTicks = 0;
        capturedCameraOrigin = false;
        forceBattleMode = false;
    }

    // ==================================================================
    // tick：推进进度 + 锁视角 + 收尾
    // ==================================================================

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !active) {
            return;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            reset();
            return;
        }

        elapsedTicks++;
        holdPlayerView(player);

        if (elapsedTicks >= totalTicks) {
            finish(player);
        }
    }

    /**
     * 过场结束：先把玩家朝向设成终点，再关 {@code active}，最后补一次战斗模式同步。
     *
     * <p>顺序不能反：{@code active = false} 之后渲染回调就不再覆盖角度了，此时若玩家朝向还没
     * 设成终点，下一帧镜头会瞬间弹回原视角。所以「设朝向」必须发生在关闭激活<b>之前</b>的直接
     * 影响是：下一帧的 {@code Camera.setup} 用玩家自己的 yaw/pitch 算基准，正好等于终点，
     * 画面无缝衔接。</p>
     */
    private static void finish(LocalPlayer player) {
        boolean shouldSyncBattle = forceBattleMode;

        player.setYRot(CameraTransitionMath.wrapDegrees(targetYaw));
        player.setXRot(targetPitch);
        player.yRotO = player.getYRot();
        player.xRotO = player.getXRot();

        active = false;
        elapsedTicks = totalTicks;

        if (shouldSyncBattle) {
            // 最后一次同步：拖到最后才切的玩家（EF 体力没回满 / 状态不满足）在这里补上，
            // 保证"过场结束 = 已在战斗模式"这个承诺。
            EpicFightBattleModeCompat.forceClientBattleMode();
        }
        LOGGER.debug("[boss-cutscene] 拉镜结束，已交还控制");
    }

    /**
     * 把玩家视角钳在起始朝向附近，并同步渲染用的上一帧角度。
     *
     * <p>为什么还要动 {@code yRotO / xRotO}：渲染时实体朝向是
     * {@code lerp(partialTick, yRotO, yRot)} 插值出来的。只改 {@code yRot} 而不改 {@code yRotO}，
     * 每帧插值都会从旧值往新值走一小段，画面上就是高频抖动。</p>
     */
    private static void holdPlayerView(LocalPlayer player) {
        float yawDrift = CameraTransitionMath.wrapDegrees(player.getYRot() - lockedYaw);
        if (yawDrift > MAX_YAW_DRIFT) {
            player.setYRot(lockedYaw + MAX_YAW_DRIFT);
        } else if (yawDrift < -MAX_YAW_DRIFT) {
            player.setYRot(lockedYaw - MAX_YAW_DRIFT);
        }

        float pitchDrift = player.getXRot() - lockedPitch;
        if (pitchDrift > MAX_PITCH_DRIFT) {
            player.setXRot(lockedPitch + MAX_PITCH_DRIFT);
        } else if (pitchDrift < -MAX_PITCH_DRIFT) {
            player.setXRot(lockedPitch - MAX_PITCH_DRIFT);
        }

        player.yRotO = player.getYRot();
        player.xRotO = player.getXRot();
    }

    // ==================================================================
    // ESC：快速收镜
    // ==================================================================

    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {
        if (!active) {
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        if (event.getKey() != GLFW.GLFW_KEY_ESCAPE) {
            return;
        }
        requestFastSkip();
    }

    // ==================================================================
    // 渲染：角度 + 坐标插值
    // ==================================================================

    @SubscribeEvent
    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        if (!active) {
            return;
        }
        Camera camera = event.getCamera();
        captureCameraOriginOnce(camera);

        double progress = progress(event.getPartialTick());

        // 角度：走最短弧插值，跨 ±180 不会绕圈
        event.setYaw(CameraTransitionMath.lerpAngleDegrees(startYaw, targetYaw, progress));
        event.setPitch(CameraTransitionMath.lerpAngleDegrees(startPitch, targetPitch, progress));

        // 坐标：反射调 Camera#setPosition。失败只影响位移，角度已经在上面生效。
        applyCameraPosition(camera, progress);
    }

    /** 首次渲染帧用真实相机位置替换起点，消除第三人称下的第一帧跳变。 */
    private static void captureCameraOriginOnce(Camera camera) {
        if (capturedCameraOrigin || camera == null) {
            return;
        }
        capturedCameraOrigin = true;
        try {
            Vec3 position = camera.getPosition();
            if (position != null) {
                startX = position.x;
                startY = position.y;
                startZ = position.z;
            }
        } catch (Throwable error) {
            // 读相机位置都失败说明状态异常，保留 eye position 起点即可（只是第一帧可能微跳）
            LOGGER.debug("[boss-cutscene] 读取相机初始位置失败，沿用玩家眼位: {}",
                    error.getClass().getSimpleName());
        }
    }

    /**
     * 连续进度 {@code (elapsedTicks + partialTick) / totalTicks}，钳在 {@code [0, 1]}。
     *
     * <p>用 partialTick 而不是只用整 tick：拉镜只有 16~24 tick，按 tick 跳变（每秒 20 次）在
     * 60fps 下会明显"卡帧"，必须让渲染帧里也有连续进度。</p>
     */
    private static double progress(double partialTick) {
        int total = totalTicks;
        if (total <= 0) {
            return 1.0D;
        }
        double raw = (elapsedTicks + partialTick) / (double) total;
        if (raw < 0.0D) {
            return 0.0D;
        }
        if (raw > 1.0D) {
            return 1.0D;
        }
        return raw;
    }

    private static void applyCameraPosition(Camera camera, double progress) {
        if (camera == null) {
            return;
        }
        Method setter = cameraPositionSetter();
        if (setter == null) {
            return;
        }
        try {
            setter.invoke(camera,
                    CameraTransitionMath.lerp(startX, targetX, progress),
                    CameraTransitionMath.lerp(startY, targetY, progress),
                    CameraTransitionMath.lerp(startZ, targetZ, progress));
        } catch (Throwable error) {
            // 一次性降级：方法失效就把句柄置空，后续帧直接跳过（不刷屏）
            cameraSetPosition = null;
            if (!cameraReflectionWarned) {
                cameraReflectionWarned = true;
                LOGGER.warn("[boss-cutscene] 相机位置插值不可用（过场只剩角度插值）: {}: {}",
                        error.getClass().getSimpleName(), error.getMessage());
            }
        }
    }

    /**
     * 取 {@code Camera#setPosition(double,double,double)} 的句柄（一次性探测）。
     *
     * <p>两条路：按名字（dev 环境）→ 按签名（生产环境，名字被重映射成 {@code m_90575_}）。
     * 不依赖 {@code ObfuscationReflectionHelper}，也就不会因为 Forge 版本的包路径变化而编不过。</p>
     */
    private static Method cameraPositionSetter() {
        if (cameraSetterProbed) {
            return cameraSetPosition;
        }
        synchronized (ClientCameraTransitionHandler.class) {
            if (cameraSetterProbed) {
                return cameraSetPosition;
            }
            cameraSetterProbed = true;

            // 1) 直接按名字（开发环境）
            try {
                Method named = Camera.class.getDeclaredMethod(
                        "setPosition", double.class, double.class, double.class);
                named.setAccessible(true);
                cameraSetPosition = named;
                return cameraSetPosition;
            } catch (Throwable ignored) {
                // 生产环境成员名被重映射，走签名扫描
            }

            // 2) 按签名扫描：非静态、返回 void、参数 (double, double, double) —— Camera 里唯一
            for (Method candidate : Camera.class.getDeclaredMethods()) {
                if (Modifier.isStatic(candidate.getModifiers())) {
                    continue;
                }
                if (candidate.getReturnType() != void.class) {
                    continue;
                }
                Class<?>[] parameters = candidate.getParameterTypes();
                if (parameters.length != 3
                        || parameters[0] != double.class
                        || parameters[1] != double.class
                        || parameters[2] != double.class) {
                    continue;
                }
                try {
                    candidate.setAccessible(true);
                } catch (Throwable ignored) {
                    continue;
                }
                cameraSetPosition = candidate;
                LOGGER.info("[boss-cutscene] 相机位置入口按签名就绪: Camera#{}", candidate.getName());
                return cameraSetPosition;
            }

            if (!cameraReflectionWarned) {
                cameraReflectionWarned = true;
                LOGGER.warn("[boss-cutscene] 找不到 Camera#setPosition（过场只剩角度插值，镜头不位移）");
            }
            return null;
        }
    }
}
