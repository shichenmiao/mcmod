package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.TachiComboSkill;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 纳刀期间锁死操作：除「再按侧键收刀」「左键拔刀斩」外，移动/跳跃/下蹲都不生效。
 *
 * <h3>为什么不能只钉位置</h3>
 * <p>一开始用「每 tick 把坐标钉回锚点」，位移是没了，但**动画照样被打断**。
 * 因为 Epic Fight 选走路动画看的是速度/输入，不是坐标：
 * {@code MobPatch.commonAggressiveMobUpdateMotion} 里
 * {@code 速度平方 > 0.08 → LIVING_WALK}，而我们钉位置只改了 pos，{@code zza/xxa}
 * 在下一次 {@code LocalPlayer.aiStep()} 里又被 {@code input.tick()} 从键盘算了一遍。</p>
 *
 * <h3>做法</h3>
 * <ol>
 *   <li><b>客户端换 Input</b>（见 {@link SheathLockClient}）：纳刀时把 {@code LocalPlayer.input}
 *       换成一个恒为零的 Input 实例（{@code Input#tick} 是空实现），于是 {@code aiStep}
 *       算出 {@code zza = xxa = 0}、不产生位移，EF 判定 IDLE —— 纳刀姿态不会被走路动作顶掉；
 *       解除纳刀时换回原实例。移动、跳跃、下蹲因此全部失效，而 KeyMapping（侧键）与鼠标事件
 *       （左键）不受影响。</li>
 *   <li><b>服务端兜底</b>（本类）：每 tick 把水平位置钉回锚点（客户端没装模组 / 数据包晚到 /
 *       其它模组直接改速度的情况），并清 {@code zza/xxa} 与水平速度。</li>
 * </ol>
 *
 * <h3>为什么客户端逻辑不在这里</h3>
 * <p>本类挂着不带 {@code value} 的 {@code @Mod.EventBusSubscriber}，在独立服务端也会被加载。
 * 只要类里出现任何 {@code net.minecraft.client.*} 引用，专用服务端就会在注册事件时
 * 因为类链接失败而崩服；而且单人游戏里客户端与服务端共用同一个类，两张静态表会互相踩
 * （掉线清表会把服务端的锁一起抹掉）。所以客户端那一半拆到 {@link SheathLockClient}，
 * 两张表各管一边，只有 {@link #exempt} 这个入口按 {@code isClientSide()} 分流。</p>
 *
 * <p>判定统一走 {@link TachiComboSkill#isSheathed(Player)}（连招当前逻辑节点 == 纳刀节点），
 * 拔出/站起/换武器都会自动解锁，不会残留"卡住"状态。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SheathLock {

    /** 距离锚点超过这个距离就认为是被传送/被强制位移，重置锚点而不是拉回 */
    static final double ANCHOR_RESET_DISTANCE = 8.0D;

    /** 服务端玩家的纳刀锚点（x, z），仅锁定期间存在 */
    private static final Map<UUID, double[]> ANCHORS = new ConcurrentHashMap<>();

    /**
     * 服务端拔刀斩豁免截止时间（gameTime）。拔刀斩的位移发生在动画开头 4 个 tick，
     * 而锚点锁每 tick 会把坐标钉回去——晚一 tick 释放就会把「冲出去」吃掉。
     * 动画 begin 时登记豁免，期间既不锁也不解锁。
     */
    private static final Map<UUID, Long> EXEMPT_UNTIL = new ConcurrentHashMap<>();

    private SheathLock() {
    }

    /**
     * 让某玩家在接下来 {@code ticks} 个 tick 内不受纳刀锁约束（用于拔刀斩这类自带位移的动作）。
     * 同时清掉现有锚点，避免下一 tick 又被钉回去。
     *
     * <p>按 {@code isClientSide()} 分流写各自的表：这里只通过 {@link DistExecutor} 间接引用
     * {@link SheathLockClient}，本类自身不静态链接任何客户端类，专用服务端加载安全。</p>
     */
    public static void exempt(Player player, int ticks) {
        if (player == null) {
            return;
        }
        if (player.level().isClientSide()) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> SheathLockClient.exempt(player, ticks));
            return;
        }
        long until = player.level().getGameTime() + Math.max(1, ticks);
        EXEMPT_UNTIL.put(player.getUUID(), until);
        ANCHORS.remove(player.getUUID());
        Tachiaddon.LOGGER.info("[tachiaddon] sheath lock exempted for {} ticks (battojutsu)", ticks);
    }

    /**
     * 豁免是否仍然有效（过期即顺手清理）。抽成带 Map 参数的形式，客户端表复用同一套判定。
     */
    static boolean isExempt(Player player, Map<UUID, Long> exemptUntil) {
        Long until = exemptUntil.get(player.getUUID());
        if (until == null) {
            return false;
        }
        if (player.level().getGameTime() > until) {
            exemptUntil.remove(player.getUUID());
            return false;
        }
        return true;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Player player = event.player;
        if (player.level().isClientSide()) {
            return;
        }
        enforceServer(player);
    }

    /** 掉线：清掉该玩家在服务端表里的残留（锚点 + 豁免） */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        ANCHORS.remove(id);
        EXEMPT_UNTIL.remove(id);
    }

    /** 关服 / 退出存档：两张服务端表一起清，避免静态表跨存档残留 */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        ANCHORS.clear();
        EXEMPT_UNTIL.clear();
    }

    private static void enforceServer(Player player) {
        if (!TachiComboSkill.isSheathed(player)) {
            if (ANCHORS.remove(player.getUUID()) != null) {
                Tachiaddon.LOGGER.debug("[tachiaddon] sheath lock released: {}", player.getName().getString());
            }
            return;
        }
        if (isExempt(player, EXEMPT_UNTIL)) {
            ANCHORS.remove(player.getUUID());
            return;
        }
        enforceAnchor(player, ANCHORS);
    }

    /**
     * 水平钉在锚点：
     * <ul>
     *   <li>竖直分量保留向下、禁止向上 → 能正常落地，不能跳跃；</li>
     *   <li>距锚点 &gt; {@value #ANCHOR_RESET_DISTANCE} 格视为被传送，重置锚点而不是把玩家拽回来。</li>
     * </ul>
     *
     * <p>package-private + 显式传表：{@link SheathLockClient} 复用同一份实现，
     * 但读写的是它自己的客户端锚点表，两边互不干扰。</p>
     */
    static void enforceAnchor(Player player, Map<UUID, double[]> anchors) {
        UUID id = player.getUUID();
        double[] anchor = anchors.get(id);
        if (anchor == null) {
            anchor = new double[]{player.getX(), player.getZ()};
            anchors.put(id, anchor);
            Tachiaddon.LOGGER.info("[tachiaddon] sheath lock engaged at {} / {} (client={})",
                    String.format("%.2f", anchor[0]), String.format("%.2f", anchor[1]), player.level().isClientSide());
            return;
        }

        if (player.position().distanceToSqr(new Vec3(anchor[0], player.getY(), anchor[1]))
                > ANCHOR_RESET_DISTANCE * ANCHOR_RESET_DISTANCE) {
            anchor[0] = player.getX();
            anchor[1] = player.getZ();
            return;
        }

        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(0.0D, Math.min(motion.y, 0.0D), 0.0D);
        player.setPos(anchor[0], player.getY(), anchor[1]);
        player.setSprinting(false);
        player.zza = 0.0F;
        player.xxa = 0.0F;
    }
}
