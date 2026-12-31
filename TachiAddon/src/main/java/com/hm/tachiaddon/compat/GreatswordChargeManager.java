package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.gameasset.AddonAnimations;
import com.hm.tachiaddon.network.GreatswordChargePacket;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import yesman.epicfight.api.animation.AnimationPlayer;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.gameasset.EpicFightSounds;
import yesman.epicfight.skill.SkillSlot;
import yesman.epicfight.skill.SkillSlots;
import yesman.epicfight.world.capabilities.EpicFightCapabilities;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch;
import yesman.epicfight.world.capabilities.entitypatch.player.ServerPlayerPatch;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.entity.eventlistener.AnimationEndEvent;
import yesman.epicfight.world.entity.eventlistener.PlayerEventListener;
import yesman.epicfight.world.entity.eventlistener.SkillCastEvent;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 大剑蓄力斩服务端状态机（只处理 GREATSWORD 类别的 Epic Fight 武器，且仅在战斗模式下生效）。
 *
 * <h3>阶段切换动作衔接</h3>
 * <ol>
 *   <li>进入阶段（开始蓄力 / 升阶）时立即播一次性顿挫动作 {@code GREATSWORD_CHARGE_PULSE}；</li>
 *   <li>监听 {@link PlayerEventListener.EventType#ANIMATION_END_EVENT}，等它自然结束（{@code isEnd()}）
 *       且玩家仍在蓄力，记下 {@code DUE_HOLD_TICK = player.tickCount + 1}；</li>
 *   <li>下一 tick 在 {@link TickEvent.PlayerTickEvent} 中主动 {@code playAnimationSynchronized} 切到循环的
 *       {@code GREATSWORD_CHARGE_HOLD}（不用 {@code reserveAnimation}）。</li>
 * </ol>
 *
 * <p>会话与挂起任务都按玩家 UUID 存于服务端静态表；玩家退出 / 克隆 / 重生时清理。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GreatswordChargeManager {

    private static final UUID LISTENER_ID = UUID.nameUUIDFromBytes(
            "tachiaddon:greatsword_charge_listener".getBytes(StandardCharsets.UTF_8));

    /** 服务端蓄力会话：玩家 UUID → 当前阶段（1..3）与已蓄 tick 数。 */
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    /** 阶段顿挫动作自然结束后，下一 tick 切回循环保持动作的到期 tick。 */
    private static final Map<UUID, Integer> DUE_HOLD_TICK = new ConcurrentHashMap<>();

    /** 每个玩家当前已挂载监听的 PlayerEventListener 实例，用于换 patch（重生/克隆）后识别并重挂。 */
    private static final Map<UUID, PlayerEventListener> ATTACHED = new ConcurrentHashMap<>();

    /** 大剑蓄力期间独立的服务端水平锚点（与太刀纳刀锁彻底隔离，避免跨技能豁免泄漏或释放回拉）。 */
    private static final Map<UUID, double[]> CHARGE_ANCHORS = new ConcurrentHashMap<>();

    private static final class Session {
        int stage;
        int chargeTicks;

        Session(int stage, int chargeTicks) {
            this.stage = stage;
            this.chargeTicks = chargeTicks;
        }
    }

    private GreatswordChargeManager() {
    }

    // ------------------------------------------------------------------ 监听器挂载 / 清理

    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            resetSession(player.getUUID());
            attachListener(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            resetSession(player.getUUID());
            attachListener(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            resetSession(uuid);
            ATTACHED.remove(uuid);
            attachListener(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            UUID uuid = player.getUUID();
            resetSession(uuid);
            ATTACHED.remove(uuid);
            ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
            if (patch != null) {
                removeListeners(patch.getEventListener());
            }
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        SESSIONS.clear();
        DUE_HOLD_TICK.clear();
        ATTACHED.clear();
        CHARGE_ANCHORS.clear();
    }

    private static void resetSession(UUID uuid) {
        SESSIONS.remove(uuid);
        DUE_HOLD_TICK.remove(uuid);
        CHARGE_ANCHORS.remove(uuid);
    }

    /** 服务端权威判定：该玩家当前是否处于大剑蓄力会话中。 */
    public static boolean isCharging(Player player) {
        return player != null && SESSIONS.containsKey(player.getUUID());
    }

    private static void attachListener(ServerPlayer player) {
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch != null) {
            attachListener(player, patch);
        }
    }

    private static void attachListener(ServerPlayer player, ServerPlayerPatch patch) {
        PlayerEventListener listener = patch.getEventListener();
        removeListeners(listener);
        listener.addEventListener(PlayerEventListener.EventType.ANIMATION_END_EVENT, LISTENER_ID,
                event -> onAnimationEnd(player, event));
        listener.addEventListener(PlayerEventListener.EventType.SKILL_CAST_EVENT, LISTENER_ID,
                event -> onSkillCast(player, event));
        ATTACHED.put(player.getUUID(), listener);
    }

    private static void removeListeners(PlayerEventListener listener) {
        listener.removeListener(PlayerEventListener.EventType.ANIMATION_END_EVENT, LISTENER_ID);
        listener.removeListener(PlayerEventListener.EventType.SKILL_CAST_EVENT, LISTENER_ID);
    }

    // ------------------------------------------------------------------ 事件回调

    /** 顿挫动作自然结束：记下下一 tick 切回保持动作。 */
    private static void onAnimationEnd(ServerPlayer player, AnimationEndEvent event) {
        if (!event.isEnd() || AddonAnimations.GREATSWORD_CHARGE_PULSE == null) {
            return;
        }
        StaticAnimation pulse = AddonAnimations.GREATSWORD_CHARGE_PULSE.get();
        if (pulse == null || event.getAnimation() != pulse) {
            return;
        }
        UUID uuid = player.getUUID();
        if (SESSIONS.containsKey(uuid)) {
            DUE_HOLD_TICK.put(uuid, player.tickCount + 1);
        }
    }

    /** 蓄力中拦截武器固有技与基础攻击的技能施放。 */
    private static void onSkillCast(ServerPlayer player, SkillCastEvent event) {
        if (!SESSIONS.containsKey(player.getUUID()) || event.getSkillContainer() == null) {
            return;
        }
        SkillSlot slot = event.getSkillContainer().getSlot();
        if (slot == SkillSlots.WEAPON_INNATE || slot == SkillSlots.BASIC_ATTACK) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        UUID uuid = player.getUUID();
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch == null) {
            return;
        }

        // 登录 / 克隆时 patch 尚未就绪的兜底：下一 tick 补挂监听器
        if (ATTACHED.get(uuid) != patch.getEventListener()) {
            attachListener(player, patch);
        }

        // 顿挫动作结束后的下一 tick，主动切到循环保持动作
        Integer dueHold = DUE_HOLD_TICK.get(uuid);
        if (dueHold != null && player.tickCount >= dueHold) {
            DUE_HOLD_TICK.remove(uuid, dueHold);
            if (SESSIONS.containsKey(uuid)) {
                patch.playAnimationSynchronized(AddonAnimations.GREATSWORD_CHARGE_HOLD, 0.0F);
            }
        }

        Session session = SESSIONS.get(uuid);
        if (session == null) {
            return;
        }

        if (!player.isAlive() || !patch.isEpicFightMode() || !isHoldingGreatsword(player)
                || patch.getEntityState().hurt() || player.hurtTime > 0) {
            cancelCharge(player);
            return;
        }

        // 蓄力期间服务端锚点兜底（与太刀纳刀锚点隔离，不吃拔刀斩豁免）
        SheathLock.enforceAnchor(player, CHARGE_ANCHORS);

        session.chargeTicks++;
        int newStage = GreatswordChargeLogic.stageForTicks(session.chargeTicks);
        if (newStage > session.stage) {
            session.stage = newStage;
            onStageEntered(player, patch, newStage);
        }
    }

    // ------------------------------------------------------------------ 状态机入口

    /** 主手物品的 Epic Fight 武器类别是否为 GREATSWORD。 */
    public static boolean isHoldingGreatsword(Player player) {
        if (player == null) {
            return false;
        }
        ItemStack stack = player.getMainHandItem();
        CapabilityItem capability = EpicFightCapabilities.getItemStackCapability(stack);
        return capability != null
                && capability.getWeaponCategory() == CapabilityItem.WeaponCategories.GREATSWORD;
    }

    /** 网络包入口（已在主线程）：按动作驱动状态机。 */
    public static void handleAction(ServerPlayer player, GreatswordChargePacket.Action action) {
        if (player == null || action == null) {
            return;
        }
        switch (action) {
            case START -> startCharge(player);
            case RELEASE -> releaseCharge(player);
            case CANCEL -> cancelCharge(player);
        }
    }

    /** 开始蓄力：校验通过后建立一蓄会话并进入阶段表现（顿挫动作 + 音效 + 粒子 + 提示）。 */
    public static void startCharge(ServerPlayer player) {
        if (player == null) {
            return;
        }
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch == null || !patch.isEpicFightMode() || !isHoldingGreatsword(player)) {
            return;
        }
        if (!player.isAlive() || patch.getEntityState().hurt() || player.hurtTime > 0) {
            return;
        }
        if (isSlashPlaying(player)) {
            return;
        }
        UUID uuid = player.getUUID();
        DUE_HOLD_TICK.remove(uuid);
        CHARGE_ANCHORS.remove(uuid);
        Session session = new Session(1, 0);
        SESSIONS.put(uuid, session);
        SheathLock.enforceAnchor(player, CHARGE_ANCHORS);
        onStageEntered(player, patch, session.stage);
    }

    /** 松开释放：取出当前阶段，清理会话与挂起任务，登记蓄力斩招架会话并播放重劈。 */
    public static void releaseCharge(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        Session session = SESSIONS.remove(uuid);
        DUE_HOLD_TICK.remove(uuid);
        CHARGE_ANCHORS.remove(uuid);
        if (session == null) {
            return;
        }
        int stage = session.stage;
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        GreatswordChargeParry.beginSlash(player, stage);
        if (patch != null) {
            stopChargeAnimations(patch);
            patch.playAnimationSynchronized(AddonAnimations.GREATSWORD_CHARGE_SLASH, 0.0F);
        }
    }

    /** 取消蓄力：清除会话与挂起任务，回到待机动作退出蓄力姿势。 */
    public static void cancelCharge(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        Session removed = SESSIONS.remove(uuid);
        DUE_HOLD_TICK.remove(uuid);
        CHARGE_ANCHORS.remove(uuid);
        if (removed == null) {
            return;
        }
        ServerPlayerPatch patch = EpicFightCapabilities.getEntityPatch(player, ServerPlayerPatch.class);
        if (patch != null) {
            stopChargeAnimations(patch);
            if (player.isAlive()) {
                patch.playAnimationSynchronized(Animations.BIPED_IDLE, 0.0F);
            }
        }
    }

    // ------------------------------------------------------------------ 内部工具

    /**
     * 停掉 COMPOSITE_LAYER / HIGH 合成层上的循环蓄力姿态与阶段顿挫动作，
     * 避免取消蓄力或挥斩后上半身一直卡在蓄力姿势。
     */
    private static void stopChargeAnimations(ServerPlayerPatch patch) {
        if (AddonAnimations.GREATSWORD_CHARGE_HOLD != null) {
            patch.stopPlaying(AddonAnimations.GREATSWORD_CHARGE_HOLD);
        }
        if (AddonAnimations.GREATSWORD_CHARGE_PULSE != null) {
            patch.stopPlaying(AddonAnimations.GREATSWORD_CHARGE_PULSE);
        }
    }

    /** 进入某阶段：播顿挫动作、按阶段递增音高播放音效、发粒子、ActionBar 提示。 */
    private static void onStageEntered(ServerPlayer player, PlayerPatch<?> patch, int stage) {
        patch.playAnimationSynchronized(AddonAnimations.GREATSWORD_CHARGE_PULSE, 0.0F);

        // 必须走 level().playSound：ServerPlayer#playSound 在 1.20.1 会把玩家本人排除在广播之外
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                EpicFightSounds.SWORD_IN.get(), SoundSource.PLAYERS, 1.0F, 0.8F + 0.2F * (stage - 1));

        if (player.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.ENCHANT, player.getX(), player.getY() + 1.1D, player.getZ(),
                    6 + stage * 4, 0.55D, 0.45D, 0.55D, 0.05D);
        }

        player.displayClientMessage(
                Component.translatable("message.tachiaddon.greatsword_charge.stage" + stage), true);
    }

    /** 玩家主层当前是否正在播放蓄力斩重劈。 */
    private static boolean isSlashPlaying(ServerPlayer player) {
        if (AddonAnimations.GREATSWORD_CHARGE_SLASH == null) {
            return false;
        }
        LivingEntityPatch<?> patch = EpicFightCapabilities.getEntityPatch(player, LivingEntityPatch.class);
        if (patch == null) {
            return false;
        }
        AnimationPlayer animationPlayer = patch.getAnimator().getPlayerFor(null);
        return animationPlayer != null
                && AddonAnimations.GREATSWORD_CHARGE_SLASH.equals(animationPlayer.getRealAnimation());
    }
}
