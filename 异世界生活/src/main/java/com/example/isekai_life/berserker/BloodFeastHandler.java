package com.example.isekai_life.berserker;

import com.example.isekai_life.Config;
import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.skill.SkillEffects;
import com.example.isekai_life.skill.SkillTreeData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 血之狂宴（血魔流第三层，主动技能）的服务端结算。
 *
 * <h2>状态怎么表达</h2>
 * 「正在施法中」用自定义药水效果 {@link ModEffects#BLOOD_FEAST}（10 秒）承载，不另开同步包：
 * MobEffect 本身就是同步字段，客户端据此画法阵/粒子/红线，剩余时长也自动同步（法阵可按时长淡出）。
 *
 * <h2>每 1 秒结算一次，怎么触发</h2>
 * 用「效果剩余时长的整点」判定：{@code duration % 20 == 0}。
 * 200 → 20 一共 10 个整点，正好 10 次，效果结束的那一 tick 就是第 10 次。
 * 不用 {@code player.tickCount % 20}：效果可能在中途被加上，相位不确定，会多算或少算一次。
 *
 * <h2>⚠ 为什么这里只造成伤害、不回血</h2>
 * 伤害走 {@code target.hurt(DamageSource.magic(), 2)}，它会触发原版 {@code LivingDamageEvent}，
 * 而 {@link BerserkerHandler#onLivingDamage} 已经挂在那个事件上——它会把「实际伤害 × 50% × 鲜血代偿倍率」
 * 转成治疗，并把溢出量按猩红残影转成血盾。
 *
 * <p>所以<b>结算链只有一条</b>：血之狂宴负责「打」，血魔之怒负责「吸」。
 * 如果这里再自己 {@code player.heal(...)} 一次，同一份伤害会被结算两次
 * （实测过一次双倍：打 2 点回 2 点而不是 1 点），而且会绕过猩红残影的溢出判定。</p>
 *
 * <h2>冷却为什么放内存</h2>
 * 存 {@code Map<UUID, Long>} 而不是写进玩家 NBT：重登后冷却清零是「宽容」的失败方向；
 * 反过来存档里带一个旧的时间戳、跨维度/跨存档读出负数剩余，会变成永久冷却或直接崩。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BloodFeastHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/blood_feast");

    /** 玩家 UUID → 冷却结束的游戏刻。 */
    private static final Map<UUID, Long> READY_AT = new HashMap<>();

    private BloodFeastHandler() {
    }

    /**
     * 施法入口（服务端）。
     *
     * <p>职业不符时<b>静默</b>返回：V 键是暗影斗篷与血之狂宴共用的，
     * 刺客按 V 会由客户端分流去发斗篷包，服务端这条路径不该给刺客弹「没学会血之狂宴」。</p>
     */
    public static void cast(ServerPlayer player) {
        if (player.level().isClientSide) {
            return;
        }
        if (PlayerData.getOath(player) != BloodOath.BERSERKER) {
            return;
        }
        Set<String> learned = SkillTreeData.learned(player);
        if (!SkillEffects.hasBloodFeast(learned)) {
            player.displayClientMessage(
                    Component.translatable("isekai.message.blood_feast_not_learned"), true);
            return;
        }

        long now = player.level().getGameTime();
        Long ready = READY_AT.get(player.getUUID());
        if (ready != null && now < ready) {
            long remainSeconds = (ready - now + 19L) / 20L;
            player.displayClientMessage(
                    Component.translatable("isekai.message.blood_feast_cooldown", remainSeconds), true);
            return;
        }

        // 重复施放 = 重新计时（覆盖旧效果），不做叠加：否则连点 V 能把 10 次结算叠成 30 次
        player.addEffect(new MobEffectInstance(ModEffects.BLOOD_FEAST.get(),
                SkillEffects.BLOOD_FEAST_DURATION_TICKS, 0, false, false, true));
        READY_AT.put(player.getUUID(), now + SkillEffects.BLOOD_FEAST_COOLDOWN_TICKS);

        player.displayClientMessage(Component.translatable("isekai.message.blood_feast_started",
                String.format(Locale.ROOT, "%.0f", SkillEffects.bloodFeastDamage())), true);
        LOGGER.info("[blood-feast] cast player={} duration={}t interval={}t radius={} dmg={}",
                player.getGameProfile().getName(), SkillEffects.BLOOD_FEAST_DURATION_TICKS,
                SkillEffects.BLOOD_FEAST_INTERVAL_TICKS, SkillEffects.BLOOD_FEAST_RADIUS,
                SkillEffects.bloodFeastDamage());
    }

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
        MobEffectInstance instance = player.getEffect(ModEffects.BLOOD_FEAST.get());
        if (instance == null) {
            return;
        }
        if (instance.getDuration() % SkillEffects.BLOOD_FEAST_INTERVAL_TICKS != 0) {
            return;
        }
        settle(player);
    }

    /** 一次「吸取」：对 5 格内所有活着的生物各打 1 次伤害，回血交给 {@link BerserkerHandler}。 */
    private static void settle(ServerPlayer player) {
        double radius = SkillEffects.BLOOD_FEAST_RADIUS;
        AABB box = player.getBoundingBox().inflate(radius);
        List<LivingEntity> targets = player.level().getEntitiesOfClass(LivingEntity.class, box,
                e -> e != player && e.isAlive() && e.distanceTo(player) <= radius);

        int hit = 0;
        double actualTotal = 0.0D;
        for (LivingEntity target : targets) {
            // ⚠ 先清无敌帧，否则每秒只能打出「差额」而不是完整的 2 点。
            //   MC 的 hurt() 会设 invulnerableTime = 20（1 秒），而我们的间隔正好也是 20 tick，
            //   只要目标还挨过别的伤害（火/摔落/别的怪），结算时 invulnerableTime 仍 > 10，
            //   hurt() 就会走「只补差额」分支：实测日志里 damage 在 1.0 与 2.0 之间跳。
            //   invulnerableTime 是 public 字段，直接清零最省事（不改 hurt 的重写面）。
            target.invulnerableTime = 0;
            float before = target.getHealth();
            // ⚠ 必须是「带归属的魔法伤害」：
            //   player.damageSources().magic()      → DamageSource.getEntity() == null，
            //                                         LivingDamageEvent 里 attacker 判不出来，
            //                                         血魔之怒的吸血与猩红残影全都不触发（0.5.30 踩过）。
            //   player.damageSources().indirectMagic(player, player) → getEntity() == player，
            //                                         既保留魔法伤害类型，又能让 grantRecovery 认到施法者。
            target.hurt(player.damageSources().indirectMagic(player, player),
                    (float) SkillEffects.bloodFeastDamage());
            float actual = before - target.getHealth();
            if (actual > 0.0F) {
                actualTotal += actual;
                hit++;
            }
        }

        if (hit > 0 && Config.DEBUG_LOG.get()) {
            LOGGER.info("[blood-feast] settle player={} targets={} damage={} health={} absorption={}",
                    player.getGameProfile().getName(), hit, actualTotal,
                    player.getHealth(), player.getAbsorptionAmount());
        }
    }

    /**
     * 断线/停服/换维度时清掉冷却表。
     *
     * <p>⚠ 不清会出大事：{@code level().getGameTime()} 是<b>每个存档独立的</b>，
     * 从存档 A（已跑到 20 万刻）切到存档 B（从 0 开始）时，表里留着的
     * {@code readyAt = 200000} 会让新存档里的冷却变成「还要 2.7 小时」。
     * 这类 bug 只在切换存档时出现，单人测试很容易漏。</p>
     */
    public static void reset() {
        READY_AT.clear();
    }

    /**
     * 登出：只摘掉这名玩家的冷却条目（别人的表照旧，不做整体 reset）。
     *
     * <p>顺带把「切存档后冷却还剩几小时」的窗口再收窄一层：单人也可能在退出世界时
     * 不触发 {@code ServerStoppedEvent}（例如直接断开），登出清理是最后一道保险。</p>
     */
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        READY_AT.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        reset();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        // 只认服务端世界：客户端也会收到 Unload，清错地方没有副作用但没必要
        if (!event.getLevel().isClientSide()) {
            reset();
        }
    }
}
