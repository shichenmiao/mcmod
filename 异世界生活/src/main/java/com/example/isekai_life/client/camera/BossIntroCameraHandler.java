package com.example.isekai_life.client.camera;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.client.ClientCameraTransitionHandler;
import com.example.isekai_life.network.boss.BossIntroCameraPacket;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

import java.lang.reflect.Method;

/**
 * Boss 登场运镜桥接（B-01 客户端侧）。
 *
 * <h2>为什么把注册放在 MOD 总线的 FMLClientSetupEvent</h2>
 * {@code BossIntroCameraPacket} 在通用网络层里，服务端也可能加载它；真正需要
 * {@code ClientCameraTransitionHandler} 这类纯客户端类的只有客户端。所以在客户端初始化阶段
 * 才把回调挂到包上，专用服务端永远不会走到这里。用 {@code enqueueWork} 是 Forge 的纪律：
 * 触碰客户端类/选项必须等主线程进入正常客户端阶段。
 *
 * <h2>镜头怎么拉</h2>
 * 不另造一套相机插值——直接复用已有的 {@link ClientCameraTransitionHandler}：
 * <ol>
 *   <li>收到包时以玩家眼位为起点、视线反方向 {@link #PULL_BACK_DISTANCE} 格为终点，
 *       视角 yaw/pitch 保持玩家当前朝向，进行一次平滑拉镜；</li>
 *   <li>拉镜期间相机类型先保持不动（否则 {@code ClientCameraTransitionHandler} 第一帧
 *       会取到第三人称机位，起点=终点，画面就不动了）；</li>
 *   <li>拉镜结束时（{@link #INTRO_TICKS} tick 后）再切到 {@code THIRD_PERSON_BACK}，
 *       正好落在刚才插值的终点附近，不会出现硬跳；</li>
 *   <li>同时用原版标题提示「Boss 登场」。</li>
 * </ol>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class BossIntroCameraHandler {

    /** 拉镜时长（tick）。与现有过场拉镜的标准时长（24 tick）接近，稍长一点更从容。 */
    private static final int INTRO_TICKS = 26;

    /**
     * 第三人称背面机位离眼睛的距离（格）。
     *
     * <p>取 4.0 是因为原版第三人称背面默认就是沿视线后退 4 格：拉镜终点与切换后的
     * 原版机位几乎重合，切换那一帧不会跳。</p>
     */
    private static final double PULL_BACK_DISTANCE = 4.0D;

    /** 距离切第三人称还剩多少 tick；&lt; 0 表示没有待处理项。 */
    private static volatile int pendingThirdPersonTicks = -1;

    /** FORGE 总线 tick 监听只注册一次。 */
    private static volatile boolean tickHandlerRegistered;

    private BossIntroCameraHandler() {
    }

    // ==================================================================
    // MOD 总线：注册包回调 + 注册 tick 监听
    // ==================================================================

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            BossIntroCameraPacket.setClientHandler(BossIntroCameraHandler::handlePacket);
            if (!tickHandlerRegistered) {
                tickHandlerRegistered = true;
                MinecraftForge.EVENT_BUS.register(TickHandler.class);
            }
        });
    }

    // ==================================================================
    // 收到包：触发平滑拉镜 + Boss 登场提示
    // ==================================================================

    private static void handlePacket(BossIntroCameraPacket packet) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.player == null || minecraft.level == null) {
            // 还在加载/断线瞬间：丢弃这次运镜，不留下半激活状态
            return;
        }
        LocalPlayer player = minecraft.player;

        // 以玩家当前眼位与视线算第三人称背面终点。
        // 与 ClientCameraTransitionHandler 的约定一致：终点是相机的绝对坐标。
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getLookAngle();
        double targetX = eye.x - look.x * PULL_BACK_DISTANCE;
        double targetY = eye.y - look.y * PULL_BACK_DISTANCE;
        double targetZ = eye.z - look.z * PULL_BACK_DISTANCE;

        // 复用现有拉镜：它会逐帧插值位置/角度并在结束时把玩家朝向钉在目标朝向。
        // forceBattleMode=false：登场运镜不代表立刻开战，避免无谓地强制切战斗模式。
        ClientCameraTransitionHandler.startTransition(
                targetX, targetY, targetZ,
                player.getYRot(), player.getXRot(),
                INTRO_TICKS, false);
        pendingThirdPersonTicks = INTRO_TICKS;

        if (minecraft.gui != null) {
            minecraft.gui.setTimes(8, 45, 15);
            minecraft.gui.setTitle(Component.literal("Boss 登场"));
            Component bossName = readBossName(packet);
            if (bossName != null) {
                minecraft.gui.setSubtitle(bossName);
            }
        }
    }

    /**
     * 尝试从包里读取 Boss 名称作为副标题（{@code bossName()/title()/name()/boss()}）。
     *
     * <p>并行会话的包结构只要暴露其中任意一个无参方法（返回 String 或 Component），这里就能
     * 自动显示名字；都没有时保持只显示「Boss 登场」，不因为字段约定差异而编译/运行失败。</p>
     */
    private static Component readBossName(BossIntroCameraPacket packet) {
        if (packet == null) {
            return null;
        }
        for (String methodName : new String[]{"bossName", "title", "name", "boss"}) {
            try {
                Method method = packet.getClass().getMethod(methodName);
                if (method.getParameterCount() != 0) {
                    continue;
                }
                Object value = method.invoke(packet);
                if (value instanceof Component component) {
                    return component.getString().isBlank() ? null : component;
                }
                if (value instanceof String text && !text.isBlank()) {
                    return Component.literal(text);
                }
            } catch (Throwable ignored) {
                // 字段名不匹配是正常情况：继续试下一个名字，最终回落默认标题
            }
        }
        return null;
    }

    // ==================================================================
    // FORGE 总线：拉镜结束的那一 tick 切第三人称背面
    // ==================================================================

    /**
     * 独立的 FORGE 总线监听类。
     *
     * <p>外层类是 MOD 总线订阅者（只收 FMLClientSetupEvent），而 tick 属于 FORGE 总线；
     * 分开成公有静态内部类并显式 {@code MinecraftForge.EVENT_BUS.register}，既不会把
     * FMLClientSetupEvent 误挂到 FORGE 总线上，也无需依赖自动扫描对内部类的支持。</p>
     */
    public static final class TickHandler {

        private TickHandler() {
        }

        @SubscribeEvent
        public static void onClientTick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            int remaining = pendingThirdPersonTicks;
            if (remaining < 0) {
                return;
            }
            if (remaining > 0) {
                pendingThirdPersonTicks = remaining - 1;
                return;
            }
            pendingThirdPersonTicks = -1;

            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft == null || minecraft.player == null) {
                return;
            }
            if (minecraft.options.getCameraType() == CameraType.FIRST_PERSON) {
                minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
        }
    }
}
