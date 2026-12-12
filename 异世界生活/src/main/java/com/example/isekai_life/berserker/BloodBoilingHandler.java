package com.example.isekai_life.berserker;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.BerserkerArms;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.SkillEffects;
import com.example.isekai_life.skill.SkillNode;
import com.example.isekai_life.skill.SkillTreeData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 血液沸腾（血魔流第四层，主动技能）的服务端状态机。
 *
 * <h2>它自己几乎不做逻辑</h2>
 * 「吸血转真实伤害」写在 {@link BerserkerHandler#grantRecovery}——那是吸血结算的唯一入口。
 * 本类只负责三件事：施放、状态、冷却。
 *
 * <h2>冷却为什么从「状态结束」才开始</h2>
 * 需求明确：30 秒状态期间冷却不推进，结束后才走 60 秒。
 * 所以 {@link #cast} 里<b>不写</b>冷却时间戳；改为每 tick 检测「上一 tick 有状态、这一 tick 没有」，
 * 那一刻才把 {@code READY_AT} 设成 {@code now + 1200}。
 *
 * <p>这样也顺带覆盖了「玩家用牛奶/被清除效果提前结束」的情况：状态一没，冷却就开始走。</p>
 *
 * <h2>为什么冷却表放内存</h2>
 * 与 {@link BloodFeastHandler} 同一个理由：存进玩家 NBT 会在切换存档时读到别的世界的时间戳
 * （{@code level().getGameTime()} 是每个存档独立的），表现为「冷却几小时」或直接负数。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BloodBoilingHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/blood_boiling");

    /** 玩家 UUID → 冷却结束的游戏刻。 */
    private static final Map<UUID, Long> READY_AT = new HashMap<>();
    /** 玩家 UUID → 上一 tick 是否处于沸腾状态（用于检测「刚刚结束」）。 */
    private static final Map<UUID, Boolean> WAS_ACTIVE = new HashMap<>();

    private BloodBoilingHandler() {
    }

    /**
     * 施法入口（服务端）。职业不符时静默返回，免得给刺客弹狂战士的提示。
     */
    public static void cast(ServerPlayer player) {
        if (player.level().isClientSide) {
            return;
        }
        if (PlayerData.getOath(player) != BloodOath.BERSERKER) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!SkillEffects.hasBloodBoiling(learned)) {
            player.displayClientMessage(
                    Component.translatable("isekai.message.blood_boiling_not_learned"), true);
            return;
        }
        // 武器限制的<b>最终判定</b>：客户端在按键前已经预判过一次，但那条路径可被绕过
        // （别的模组 / 手改包 / 只发 packet），所以这里必须再判。口径见 BerserkerWeaponRules：
        // 大剑、双持剑、副手空的单手斧、镰刀；太刀/长剑/空手等一律拒。
        if (!BerserkerArms.allowsBloodBoiling(player, true)) {
            player.displayClientMessage(
                    Component.translatable("isekai.message.blood_boiling_weapon"), true);
            return;
        }
        if (player.hasEffect(ModEffects.BLOOD_BOILING.get())) {
            player.displayClientMessage(
                    Component.translatable("isekai.message.blood_boiling_active"), true);
            return;
        }

        long now = player.level().getGameTime();
        Long ready = READY_AT.get(player.getUUID());
        if (ready != null && now < ready) {
            long remainSeconds = (ready - now + 19L) / 20L;
            player.displayClientMessage(
                    Component.translatable("isekai.message.blood_boiling_cooldown", remainSeconds), true);
            return;
        }

        player.addEffect(new MobEffectInstance(ModEffects.BLOOD_BOILING.get(),
                SkillEffects.BLOOD_BOILING_DURATION_TICKS, 0, false, false, true));
        WAS_ACTIVE.put(player.getUUID(), true);
        // ⚠ 这里不设 READY_AT：冷却要等状态结束才开始（见类注释）

        player.displayClientMessage(
                Component.translatable("isekai.message.blood_boiling_started",
                        String.format(Locale.ROOT, "%.0f",
                                SkillEffects.BLOOD_BOILING_DURATION_TICKS / 20.0D)), true);
        LOGGER.info("[blood-boiling] cast player={} duration={}t cooldownStartsAfterEnd={}t",
                player.getGameProfile().getName(), SkillEffects.BLOOD_BOILING_DURATION_TICKS,
                SkillEffects.BLOOD_BOILING_COOLDOWN_TICKS);
    }

    /**
     * 每 tick 检查「状态是否刚刚结束」，是的话启动冷却。
     *
     * <p>用 END 阶段而不是 START：END 时效果时长已经减过，能第一时间看到 duration 归零。</p>
     */
    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }

        UUID id = player.getUUID();
        boolean active = player.hasEffect(ModEffects.BLOOD_BOILING.get());
        boolean was = Boolean.TRUE.equals(WAS_ACTIVE.get(id));

        if (was && !active) {
            long now = player.level().getGameTime();
            READY_AT.put(id, now + SkillEffects.BLOOD_BOILING_COOLDOWN_TICKS);
            LOGGER.info("[blood-boiling] 状态结束 → 冷却开始 player={} now={} readyAt={} (+{}t)",
                    player.getGameProfile().getName(), now, now + SkillEffects.BLOOD_BOILING_COOLDOWN_TICKS,
                    SkillEffects.BLOOD_BOILING_COOLDOWN_TICKS);
            if (Config.DEBUG_LOG.get()) {
                player.displayClientMessage(
                        Component.translatable("isekai.message.blood_boiling_ended"), true);
            }
        }
        if (was != active) {
            WAS_ACTIVE.put(id, active);
        }
    }

    /** 剩余冷却秒数（0 表示可用）。给命令与调试看。 */
    public static long remainingCooldownSeconds(ServerPlayer player) {
        Long ready = READY_AT.get(player.getUUID());
        if (ready == null) {
            return 0L;
        }
        long now = player.level().getGameTime();
        return now >= ready ? 0L : (ready - now + 19L) / 20L;
    }

    /**
     * 生命养料（血魔流第五层，被动）：血液沸腾期间击杀生物 → 回复最大生命的 5%。
     *
     * <p><b>为什么挂在 LivingDeathEvent 而不是另开 tick 轮询</b>：「击杀」只有一个可靠信号，
     * 就是死亡事件本身。轮询只能看到「某生物消失了」，既分不清是谁杀的，也分不清是死亡还是卸载。</p>
     *
     * <p><b>判定链</b>：击杀者是服务端玩家 → 玩家身上有 {@link ModEffects#BLOOD_BOILING} →
     * 学过 {@link SkillNode#LIFE_NOURISHMENT} → 回 {@code maxHealth × 5%}。
     * 最后一下若是摔落 / 岩浆 / 别的生物，{@code source.getEntity()} 不是玩家，不给治疗——
     * 这符合「你击杀了生物」的字面口径。</p>
     *
     * <p><b>为什么不走 BerserkerHandler.grantRecovery</b>：那是「伤害 → 吸血」的换算入口，
     * 走进去会被血魔之怒的 50%、鲜血代偿倍率、血液沸腾的「转真实伤害」再处理一遍。
     * 生命养料是独立的「击杀奖励」回血，直接 heal 才是5% 的原值，与吸血链不叠加。</p>
     */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer killer)) {
            return;
        }
        if (killer.level().isClientSide) {
            return;
        }
        if (!killer.hasEffect(ModEffects.BLOOD_BOILING.get())) {
            return;
        }
        if (!SkillEffects.hasLifeNourishment(SkillTreeData.learned(killer))) {
            return;
        }
        double heal = SkillEffects.lifeNourishmentHeal(killer.getMaxHealth());
        if (heal <= 0.0D) {
            return;
        }
        killer.heal((float) heal);
        LOGGER.info("[blood-boiling] 生命养料：击杀 {} 回复 {}（maxHealth={}）",
                event.getEntity().getName().getString(),
                String.format(Locale.ROOT, "%.2f", heal),
                String.format(Locale.ROOT, "%.1f", killer.getMaxHealth()));
    }

    /**
     * 断线/停服/换维度时清表。
     *
     * <p>⚠ 与 {@link BloodFeastHandler} 同样的坑：{@code getGameTime()} 按存档独立，
     * 不清表就会出现「切存档后冷却还剩几小时」。</p>
     */
    public static void reset() {
        READY_AT.clear();
        WAS_ACTIVE.clear();
    }

    /**
     * 登出：只摘掉这名玩家的条目，别人的冷却表照旧。
     *
     * <p>不做整体 {@link #reset()}：同一服务器上其他玩家还在跑状态；登出玩家的冷却本来
     * 就不该跨会话保留（他下次进来重新计时是宽容方向，留着旧刻反而会变成超长冷却）。</p>
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        READY_AT.remove(id);
        WAS_ACTIVE.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        reset();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        if (!event.getLevel().isClientSide()) {
            reset();
        }
    }
}
