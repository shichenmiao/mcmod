package com.example.isekai_life.cooking;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.registry.ModEffects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 「盛宴」效果的结算与持续收益。
 *
 * <p>光盘结算给 8 格内吃过的人发盛宴效果（幅度/时长按宴席等级与天赋算），
 * 丰盛大宴还会让 6 格内未进食的队友至少获得盛宴 I；
 * 持有盛宴时每秒（20 tick）结算一次持续收益。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FeastEffectHandler {

    private static final int BASE_DURATION = 18000;
    private static final int DURATION_STEP = 4000;
    private static final double EATER_RADIUS = 8.0D;
    private static final double GRAND_RADIUS = 6.0D;

    private FeastEffectHandler() {
    }

    public static void applyFeastSettlement(ServerLevel level, BlockPos pos,
                                            ChefFeastSavedData.FeastEntry entry, ServerPlayer finisher) {
        if (level == null || pos == null || entry == null) {
            return;
        }
        MobEffect feast = ModEffects.FEAST.get();
        int feastLevel = Math.max(1, Math.min(4, entry.feastLevel()));
        int baseDuration = BASE_DURATION + (feastLevel - 1) * DURATION_STEP;
        if (entry.slowBraise()) {
            baseDuration = (int) (baseDuration * 1.5D);
        }
        int amp = Math.min(3, Math.max(0, feastLevel - 1 + (entry.grandFeast() ? 1 : 0)));
        Vec3 center = Vec3.atCenterOf(pos);
        double eatRangeSq = EATER_RADIUS * EATER_RADIUS;
        double grandRangeSq = GRAND_RADIUS * GRAND_RADIUS;
        for (ServerPlayer player : level.getPlayers(p -> p.distanceToSqr(center) <= eatRangeSq)) {
            if (player.isSpectator()) {
                continue;
            }
            boolean ate = entry.eaters().contains(player.getUUID());
            if (ate) {
                int duration = baseDuration;
                if (finisher != null && player.getUUID().equals(finisher.getUUID())) {
                    duration = (int) (duration * 1.2D);
                }
                player.addEffect(new MobEffectInstance(feast, duration, amp, false, true, true));
            } else if (entry.grandFeast() && player.distanceToSqr(center) <= grandRangeSq) {
                player.addEffect(new MobEffectInstance(feast, baseDuration, 0, false, true, true));
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        MobEffect feast = ModEffects.FEAST.get();
        if (!player.hasEffect(feast)) {
            return;
        }
        if (player.tickCount % 20 != 0) {
            return;
        }
        // 脱战每 2 秒回 1 点生命
        boolean outOfCombat = player.tickCount - player.getLastHurtByMobTimestamp() > 100
                && player.tickCount - player.getLastHurtMobTimestamp() > 100;
        if (outOfCombat && player.tickCount % 40 == 0) {
            player.heal(1.0F);
        }
        // 饥饿消耗减半
        FoodData food = player.getFoodData();
        food.setExhaustion(food.getExhaustionLevel() * 0.5F);
        // 有害效果时长缩短
        shortenHarmful(player);
        // 史诗战斗耐力恢复（反射，未装静默跳过）
        tryRestoreStamina(player);
    }

    private static void shortenHarmful(ServerPlayer player) {
        List<MobEffectInstance> harmful = new ArrayList<>();
        for (MobEffectInstance instance : player.getActiveEffects()) {
            if (instance.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                harmful.add(instance);
            }
        }
        for (int i = 0; i < harmful.size(); i++) {
            MobEffectInstance instance = harmful.get(i);
            if (instance.isInfiniteDuration()) {
                continue;
            }
            int remaining = instance.getDuration();
            if (remaining <= 0) {
                continue;
            }
            // 每秒额外扣 4~6 tick
            int cut = 4 + (i % 3);
            int next = remaining - cut;
            MobEffect effect = instance.getEffect();
            player.removeEffect(effect);
            if (next > 0) {
                player.addEffect(new MobEffectInstance(
                        effect, next, instance.getAmplifier(),
                        instance.isAmbient(), instance.isVisible(), instance.showIcon()));
            }
        }
    }

    private static void tryRestoreStamina(ServerPlayer player) {
        if (!ModList.get().isLoaded("epicfight")) {
            return;
        }
        try {
            Class<?> capabilities = Class.forName("yesman.epicfight.world.capabilities.EpicFightCapabilities");
            Class<?> playerPatchClass = Class.forName(
                    "yesman.epicfight.world.capabilities.entitypatch.player.PlayerPatch");
            Method getEntityPatch = capabilities.getMethod("getEntityPatch", Entity.class, Class.class);
            Object patch = getEntityPatch.invoke(null, player, playerPatchClass);
            if (patch == null) {
                return;
            }
            Method getStamina = playerPatchClass.getMethod("getStamina");
            Method setStamina = playerPatchClass.getMethod("setStamina", float.class);
            float current = ((Number) getStamina.invoke(patch)).floatValue();
            float max;
            try {
                Method getMaxStamina = playerPatchClass.getMethod("getMaxStamina");
                max = ((Number) getMaxStamina.invoke(patch)).floatValue();
            } catch (NoSuchMethodException ignored) {
                max = current + 2.0F;
            }
            float target = Math.min(max, current + 2.0F);
            if (target > current) {
                setStamina.invoke(patch, target);
            }
        } catch (Throwable ignored) {
            // 未安装史诗战斗或版本差异：静默跳过
        }
    }
}
