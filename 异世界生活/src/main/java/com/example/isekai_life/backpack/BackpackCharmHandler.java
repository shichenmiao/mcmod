package com.example.isekai_life.backpack;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.curios.sins.CuriosLookup;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingFallEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Task B3：行囊饰品挂扣系统与 5 款新探索挂件运行时处理器。
 *
 * <p>判定口径：挂在已装备行囊的【饰品挂扣槽】内，<b>或</b>直接佩戴在 Curios {@code charm} 槽内均视为生效，
 * 且同类效果只取一份、不可叠乘。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BackpackCharmHandler {

    private static final UUID WIND_BELL_SPEED_UUID =
            UUID.fromString("7d64e993-21b3-4e28-8e4c-77f1d9c15a01");
    private static final UUID WIND_BELL_STEP_UUID =
            UUID.fromString("7d64e993-21b3-4e28-8e4c-77f1d9c15a02");
    private static final UUID LUCKY_CAT_LUCK_UUID =
            UUID.fromString("7d64e993-21b3-4e28-8e4c-77f1d9c15a03");

    private static final AttributeModifier WIND_SPEED_MOD = new AttributeModifier(
            WIND_BELL_SPEED_UUID, "Backpack wind bell speed",
            BackpackRules.WIND_BELL_SPEED_BONUS, AttributeModifier.Operation.MULTIPLY_TOTAL);
    private static final AttributeModifier WIND_STEP_MOD = new AttributeModifier(
            WIND_BELL_STEP_UUID, "Backpack wind bell step height",
            BackpackRules.WIND_BELL_STEP_BONUS, AttributeModifier.Operation.ADDITION);
    private static final AttributeModifier LUCKY_CAT_MOD = new AttributeModifier(
            LUCKY_CAT_LUCK_UUID, "Backpack lucky cat luck",
            BackpackRules.LUCKY_CAT_LUCK_BONUS, AttributeModifier.Operation.ADDITION);

    private static final Map<UUID, Long> LAST_COMBAT_TICK = new HashMap<>();

    private BackpackCharmHandler() {
    }

    /** 查询玩家是否激活了某款行囊专属挂件（支持行囊挂扣槽或直接佩戴饰品槽）。 */
    public static boolean isActive(Player player, BackpackCharmType type) {
        if (player == null || type == null) {
            return false;
        }
        ItemStack pack = ItemBackpack.equipped(player);
        if (!pack.isEmpty() && BackpackData.hasCharm(pack, type)) {
            return true;
        }
        Item charmItem = switch (type) {
            case WIND_BELL -> ModItems.CHARM_WIND_BELL.get();
            case MINER_LANTERN -> ModItems.CHARM_MINER_LANTERN.get();
            case LUCKY_CAT_BELL -> ModItems.CHARM_LUCKY_CAT_BELL.get();
            case SENIOR_BADGE -> ModItems.CHARM_SENIOR_BADGE.get();
            case FEATHER_CLASP -> ModItems.CHARM_FEATHER_CLASP.get();
        };
        return CuriosLookup.isWearing(player, charmItem);
    }

    /** 判断玩家当前是否处于脱战状态（距上次造成或受到伤害 >= 5 秒）。 */
    public static boolean isOutOfCombat(Player player) {
        long now = player.level().getGameTime();
        long last = LAST_COMBAT_TICK.getOrDefault(player.getUUID(), -BackpackRules.OUT_OF_COMBAT_TICKS - 1L);
        return now - last >= BackpackRules.OUT_OF_COMBAT_TICKS;
    }

    public static void markCombat(Player player) {
        if (player != null && !player.level().isClientSide) {
            LAST_COMBAT_TICK.put(player.getUUID(), player.level().getGameTime());
            // 进战瞬间剥离旅人风向铃加成，杜绝战斗风筝收益
            syncModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), WIND_SPEED_MOD, false);
            syncModifier(player.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get()), WIND_STEP_MOD, false);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_COMBAT_TICK.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0.0F) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer victim) {
            markCombat(victim);
        }
        if (event.getSource().getEntity() instanceof ServerPlayer attacker && attacker != event.getEntity()) {
            markCombat(attacker);
        }
    }

    @SubscribeEvent
    public static void onFall(LivingFallEvent event) {
        if (event.getEntity() instanceof Player player && !player.level().isClientSide) {
            if (isActive(player, BackpackCharmType.FEATHER_CLASP)) {
                event.setDamageMultiplier(BackpackRules.applyFeatherFallDamage(event.getDamageMultiplier(), true));
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (!player.isAlive()) {
            return;
        }
        if (player.tickCount % 10 == 0) {
            boolean windActive = !player.isSpectator()
                    && isActive(player, BackpackCharmType.WIND_BELL)
                    && isOutOfCombat(player);
            syncModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), WIND_SPEED_MOD, windActive);
            syncModifier(player.getAttribute(ForgeMod.STEP_HEIGHT_ADDITION.get()), WIND_STEP_MOD, windActive);

            boolean luckActive = !player.isSpectator() && isActive(player, BackpackCharmType.LUCKY_CAT_BELL);
            syncModifier(player.getAttribute(Attributes.LUCK), LUCKY_CAT_MOD, luckActive);
        }

        if (player.tickCount % 20 == 0 && !player.isSpectator()
                && isActive(player, BackpackCharmType.MINER_LANTERN)) {
            int light = player.level().getMaxLocalRawBrightness(player.blockPosition());
            if (light <= BackpackRules.MINER_LANTERN_LIGHT_THRESHOLD) {
                // 持续时间给 260 tick（> 200 tick）避免原版夜视低于 10 秒时产生高频频闪
                MobEffectInstance cur = player.getEffect(MobEffects.NIGHT_VISION);
                if (cur == null || cur.getDuration() < 240) {
                    player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 260, 0, true, false, true));
                }
            }
        }
    }

    private static void syncModifier(AttributeInstance instance, AttributeModifier modifier, boolean shouldHave) {
        if (instance == null) {
            return;
        }
        boolean present = instance.hasModifier(modifier);
        if (shouldHave && !present) {
            instance.addTransientModifier(modifier);
        } else if (!shouldHave && present) {
            instance.removeModifier(modifier.getId());
        }
    }
}
