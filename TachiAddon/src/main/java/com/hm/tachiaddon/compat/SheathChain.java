package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.AddonAnimations;
import com.hm.tachiaddon.gameasset.TachiComboSkill;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.entity.eventlistener.AnimationEndEvent;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 纳刀的两段衔接：一次性收刀 {@link AddonAnimations#SHEATH} 播完 → 循环待机 {@link AddonAnimations#SHEATH_IDLE}。
 *
 * <h3>为什么不是"在 end 回调里 reserve"</h3>
 * <p>第一版是在 {@code ANIMATION_END_EVENT} 里直接 {@code reserveAnimation(SHEATH_IDLE)}，服务端日志能打出
 * "接上了"，但客户端看不到纳刀姿态。原因在图层：{@code sheath_idle} 的 data 声明的是
 * {@code COMPOSITE_LAYER / MIDDLE}（上半身遮罩层），而 {@code reserveAnimation} 会按动画自己的 priority
 * 落到对应 composite 层，并等**那一层自己的**动画播完才消费 {@code nextAnimation}；
 * 与此同时基座层在收刀结束的同一 tick 就回落到 living motion —— 玩家看到的就是持刀站姿。</p>
 *
 * <h3>现在怎么做</h3>
 * <p>结束回调只记一个待执行 tick，下一 tick 用 {@code playAnimationSynchronized(SHEATH_IDLE, 1.0)} 主动播一遍。
 * 这条路和"技能施放时切动画"完全一样（服务端播放 + 发同步包），不依赖任何图层的 nextAnimation 消费时机。
 * 延后一 tick（16ms）肉眼不可见。</p>
 *
 * <h3>守卫</h3>
 * <ul>
 *   <li>{@code isEnd == false}（被受击/闪避打断）→ 不接；</li>
 *   <li>执行时玩家 {@code hurt} → 不接；</li>
 *   <li>执行时连招节点已不是 {@code sheathed}（又按了站起/拔刀）→ 不接；</li>
 *   <li>任务超时 6 tick 未执行 → 丢弃。</li>
 * </ul>
 *
 * <h3>为什么不打「起播后校验」日志</h3>
 * <p>曾经在起播后 3 tick 用 {@code patch.getAnimator().getPlayerFor(null)} 读当前动画打一行校验，
 * 但 {@code getPlayerFor(null)} 取的是基座层，而 {@code SHEATH_IDLE} 落在 {@code COMPOSITE_LAYER/MIDDLE}
 * 合成层——读到的一直是 living motion，日志只会误导排查方向，所以整段删掉。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class SheathChain {

    /** 固定 UUID：同一玩家只保留一份监听器 */
    private static final UUID LISTENER_ID = UUID.fromString("2f83d1a4-7c69-4b2e-9d10-5a8b6c3e7f21");

    /** 任务最长存活 tick，超时丢弃 */
    private static final int JOB_TIMEOUT = 6;

    /** 玩家 UUID → 该执行 {@code SHEATH_IDLE} 的绝对 tick（{@code player.tickCount}） */
    private static final Map<UUID, Integer> DUE_TICK = new ConcurrentHashMap<>();

    private SheathChain() {
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        attach(event.getEntity());
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        // 死亡/换维度会换一份玩家实例：先丢掉旧实例留下的任务，再重新挂监听器
        clearJob(event.getOriginal());
        clearJob(event.getEntity());
        attach(event.getEntity());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        clearJob(event.getEntity());
        attach(event.getEntity());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        DUE_TICK.remove(event.getEntity().getUUID());
    }

    private static void clearJob(Player player) {
        if (player != null) {
            DUE_TICK.remove(player.getUUID());
        }
    }

    private static void attach(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }

        EpicFightCapabilities.getUnparameterizedEntityPatch(serverPlayer, ServerPlayerPatch.class).ifPresent(patch ->
                patch.getEventListener().addEventListener(PlayerEventListener.EventType.ANIMATION_END_EVENT,
                        LISTENER_ID, SheathChain::onAnimationEnd));
    }

    private static void onAnimationEnd(AnimationEndEvent event) {
        StaticAnimation sheath = AddonAnimations.SHEATH == null ? null : AddonAnimations.SHEATH.get();

        if (sheath == null || event.getAnimation() != sheath || !event.isEnd()) {
            return;
        }

        PlayerPatch<?> patch = event.getPlayerPatch();

        if (patch == null || patch.getEntityState().hurt()) {
            return;
        }

        LivingEntity original = patch.getOriginal();

        if (!(original instanceof Player player) || !TachiComboSkill.isSheathed(player)) {
            return;
        }

        DUE_TICK.put(player.getUUID(), player.tickCount + 1);
        Tachiaddon.LOGGER.info("[tachiaddon] sheath finished, sheath idle queued");
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }

        Integer dueTick = DUE_TICK.get(player.getUUID());

        if (dueTick == null) {
            return;
        }
        if (player.tickCount > dueTick + JOB_TIMEOUT) {
            DUE_TICK.remove(player.getUUID());
            Tachiaddon.LOGGER.warn("[tachiaddon] sheath idle job dropped: expired");
            return;
        }
        if (player.tickCount < dueTick) {
            return;
        }

        DUE_TICK.remove(player.getUUID());

        ServerPlayerPatch patch = EpicFightCapabilities.getServerPlayerPatch(player);

        if (patch == null || patch.getEntityState().hurt()) {
            return;
        }
        if (AddonAnimations.SHEATH_IDLE == null || !TachiComboSkill.isSheathed(player)) {
            return;
        }

        patch.playAnimationSynchronized(AddonAnimations.SHEATH_IDLE, 1.0F);
        Tachiaddon.LOGGER.info("[tachiaddon] sheath idle requested");
    }
}
