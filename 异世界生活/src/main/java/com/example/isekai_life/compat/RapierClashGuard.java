package com.example.isekai_life.compat;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import com.example.isekai_life.IsekaiLife;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;

/**
 * 细剑的「挥击格挡」效果实现（{@link RapierClashGrant} 的兜底搭档）。
 *
 * <h2>依据（已读 efclash_blade 源码确认）</h2>
 * {@code ClashBladeSkill#onInitiate} 注册的 {@code TAKE_DAMAGE_EVENT_ATTACK} 判定条件是：
 * <pre>
 * 主手武器 category != FIST
 *   &amp;&amp; 伤害不是 MAGIC / IS_EXPLOSION / ON_FIRE / IN_FIRE / FALL
 *   &amp;&amp; playerPatch.getAnimator().getPlayerFor(null).getRealAnimation().get() instanceof AttackAnimation
 *   &amp;&amp; entityState.getLevel() &lt; 3
 *   &amp;&amp; 攻击者在玩家视线正前方（dot &gt; 0）
 * </pre>
 * 其中 {@code blacklistClashBladeAnimation} 恒返回 true（作者留的钩子），
 * {@code CLASH_CHANCE} 默认 1.0，所以挡不住人的只有「必须正在播攻击动画」和「state level &lt; 3」。
 *
 * <p>本类补的兜底去掉 {@code state level &lt; 3} 这一条（攻击动画的 contact 阶段常常就是 3，
 * 原技能在那段时间不格挡，实测里玩家因此被打死），其余判定与源码保持一致：
 * <b>主手细剑 + 最近 60 tick 内播过攻击动画 + 攻击者在正面</b> → 取消伤害。</p>
 *
 * <h2>边界</h2>
 * <ul>
 *   <li>只看主手细剑（{@code refm:*_rapier}），其它武器一律不拦；</li>
 *   <li>只在服务端取消伤害，不改动画、不动存档；</li>
 *   <li>与原技能共存：同一次伤害被取消两次没有副作用。</li>
 * </ul>
 */
public final class RapierClashGuard {

    private static boolean initialized;
    private static boolean available;

    private static Method getServerPlayerPatch;
    private static Method getAnimator;
    private static Method getPlayerFor;
    private static Method getRealAnimation;
    private static Method getAnimation;
    private static Method getEntityState;
    private static Method attacking;
    private static Class<?> attackAnimationClass;

    /** 第一次真正格挡时打一条日志，作为实机验收证据；之后不再刷屏。 */
    private static final AtomicBoolean LOGGED = new AtomicBoolean(false);

    /**
     * 每个玩家「最近一次处于攻击动画」的 tick。
     * 受击那一 tick 常常正好落在连招间隙，所以用 60 tick（3 秒）窗口而不是瞬时判定。
     */
    private static final Map<UUID, Integer> LAST_ATTACK_ANIM_TICK = new ConcurrentHashMap<>();
    private static final int ATTACK_WINDOW_TICKS = 60;

    private RapierClashGuard() {
    }

    /** 每 tick 记录一次「玩家此刻在不在攻击动画里」。 */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || event.player.level().isClientSide()) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }

        ensureInit();

        if (available && isPlayingAttackAnimation(player)) {
            LAST_ATTACK_ANIM_TICK.put(player.getUUID(), player.tickCount);
        }
    }

    /** 受击时判定：细剑 + 最近播过攻击动画 + 攻击者在正面 → 取消伤害。 */
    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getAmount() <= 0.0F) {
            return;
        }
        if (!RapierClashGrant.isRapier(player.getMainHandItem())) {
            return;
        }

        ensureInit();

        if (!available || !wasRecentlyAttacking(player)) {
            return;
        }

        // 与源码一致：只挡正面的攻击
        if (event.getSource().getEntity() instanceof LivingEntity attacker) {
            double dot = attacker.position()
                    .subtract(player.getEyePosition())
                    .normalize()
                    .dot(player.getViewVector(1.0F));

            if (dot <= 0.0D) {
                return;
            }

            // 挥击过程中 + 正面：取消这次伤害
            event.setCanceled(true);

            if (LOGGED.compareAndSet(false, true)) {
                IsekaiLife.LOGGER.info("[{}] 细剑挥击格挡生效：取消了 {} 点伤害（player={}, attacker={}）",
                        IsekaiLife.MOD_ID, event.getAmount(), player.getName().getString(),
                        attacker.getName().getString());
            }

            // 轻微击退，让「格挡住了」有可见反馈；不造成伤害
            attacker.knockback(0.4D, player.getX() - attacker.getX(), player.getZ() - attacker.getZ());
        }
    }

    /** 最近 {@link #ATTACK_WINDOW_TICKS} tick 内是否播过攻击动画。 */
    private static boolean wasRecentlyAttacking(ServerPlayer player) {
        Integer lastTick = LAST_ATTACK_ANIM_TICK.get(player.getUUID());

        return lastTick != null && player.tickCount - lastTick <= ATTACK_WINDOW_TICKS;
    }

    // ------------------------------------------------------------------
    // 生命周期
    // ------------------------------------------------------------------

    /**
     * 登出：摘掉这名玩家的「最近攻击动画」时间戳。
     *
     * <p>记的是 {@code player.tickCount}，重连后它会从 0 重新走，留着旧值只会算出差值
     * 为负（被当成「刚刚攻击过」而凭空挡伤）。清掉之后最坏也只是漏一次挡伤。</p>
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_ATTACK_ANIM_TICK.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LAST_ATTACK_ANIM_TICK.clear();
    }

    /**
     * 玩家此刻在不在攻击动作里。
     *
     * <p>两个来源取或：</p>
     * <ol>
     *   <li>{@code PlayerPatch#getEntityState().attacking()} —— EF 的通用判定；</li>
     *   <li>当前动画 {@code instanceof AttackAnimation} —— 原技能用的判定。</li>
     * </ol>
     * 只留第二条是不够的：refm 的细剑用的是它自己的动画类（不一定继承 {@code AttackAnimation}），
     * 实测里原技能对细剑几乎不触发，这也是本兜底存在的原因。
     */
    private static boolean isPlayingAttackAnimation(ServerPlayer player) {
        try {
            Object patch = getServerPlayerPatch.invoke(null, player);

            if (patch == null) {
                return false;
            }

            Object state = getEntityState.invoke(patch);

            if (state != null && Boolean.TRUE.equals(attacking.invoke(state))) {
                return true;
            }

            Object animator = getAnimator.invoke(patch);

            if (animator == null) {
                return false;
            }

            // getPlayerFor(null) = 当前正在播放的动画（源码同款调用）
            Object animationPlayer = getPlayerFor.invoke(animator, new Object[] { null });

            if (animationPlayer == null) {
                return false;
            }

            Object accessor = getRealAnimation.invoke(animationPlayer);

            if (accessor == null) {
                return false;
            }

            Object animation = getAnimation.invoke(accessor);

            return animation != null && attackAnimationClass.isInstance(animation);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isBatto(ServerPlayer p) {
        ensureInit();
        if (!available || !ModList.get().isLoaded("tachiaddon")) return false;
        try {
            Object patch = getServerPlayerPatch.invoke(null,p);
            if (patch == null) return false;
            Object track = getPlayerFor.invoke(getAnimator.invoke(patch), new Object[] { null });
            Object batto = Class.forName("com.hm.tachiaddon.gameasset.AddonAnimations").getField("BATTOJUTSU").get(null);
            return track != null && batto != null && batto.equals(getRealAnimation.invoke(track));
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return false;
        }
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }

        initialized = true;

        if (!ModList.get().isLoaded("epicfight")) {
            return;
        }

        try {
            Class<?> capabilitiesClass = Class.forName("yesman.epicfight.world.capabilities.EpicFightCapabilities");
            getServerPlayerPatch = capabilitiesClass.getMethod("getServerPlayerPatch", ServerPlayer.class);

            Class<?> patchClass = Class.forName(
                    "yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch");
            getAnimator = patchClass.getMethod("getAnimator");

            Class<?> animatorClass = Class.forName("yesman.epicfight.api.animation.Animator");
            Class<?> assetAccessorClass = Class.forName("yesman.epicfight.api.asset.AssetAccessor");
            getPlayerFor = animatorClass.getMethod("getPlayerFor", assetAccessorClass);

            Class<?> animationPlayerClass = Class.forName("yesman.epicfight.api.animation.AnimationPlayer");
            getRealAnimation = animationPlayerClass.getMethod("getRealAnimation");

            Class<?> accessorClass = Class.forName("yesman.epicfight.api.asset.AssetAccessor");
            getAnimation = accessorClass.getMethod("get");

            getEntityState = patchClass.getMethod("getEntityState");
            Class<?> stateClass = Class.forName("yesman.epicfight.api.animation.types.EntityState");
            attacking = stateClass.getMethod("attacking");

            attackAnimationClass = Class.forName("yesman.epicfight.api.animation.types.AttackAnimation");
            available = true;

            IsekaiLife.LOGGER.info("[{}] 细剑挥击格挡已就绪（判定：AttackAnimation + 正面 + {}t 窗口）",
                    IsekaiLife.MOD_ID, ATTACK_WINDOW_TICKS);
        } catch (Throwable problem) {
            available = false;
            IsekaiLife.LOGGER.warn("[{}] 细剑挥击格挡的反射链初始化失败，效果只由原技能提供",
                    IsekaiLife.MOD_ID, problem);
        }
    }
}
