package com.example.isekai_sins.curios.sins;

import com.example.isekai_life.curios.sins.CuriosLookup;

import com.example.isekai_sins.IsekaiSins;
import com.example.isekai_sins.registry.SinItems;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Task G-08：【暴食 · 无尽饥饿】。
 *
 * <p>所有逻辑都在服务端结算；事件入口先判佩戴者，未佩戴时除了清掉残留的暴食计时外
 * 不做任何事。暴食反噬用独立的 {@link DamageTypes#GENERIC}（来源实体记为玩家自己）打出：
 * 它无视护甲，且其他两个饰品 Handler 会按「来源实体 == 受击者」识别为自伤而跳过，
 * 不会触发二次反伤或怒气转移。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class EndlessHungerHandler {

    private static final String TIMER_KEY = "isekai:gluttony_timer";
    private static final String BACKLASH_CD_KEY = "isekai:gluttony_backlash_cd";
    /** 开始进食前记录的饱食度，用于 Finish 时估算“溢出营养”。 */
    private static final String PRE_FOOD_KEY = "isekai:gluttony_pre_food";

    private static final int MIN_FOOD_LEVEL = 6;
    private static final int THRESHOLD_TICKS = 1000;       // 50 秒
    private static final int BACKLASH_INTERVAL_TICKS = 40; // 每 2 秒
    private static final float BACKLASH_DAMAGE = 1.0F;
    private static final float FEAST_BACKLASH_DAMAGE = 0.5F;
    private static final float HUNGER_DAMAGE_TRANSFER_RATIO = 0.6F;
    /** 每 2 点伤害扣 1 点饱食度。 */
    private static final float DAMAGE_PER_FOOD_POINT = 2.0F;

    /** 重入保护：反噬伤害调用 player.hurt 时，嵌套的 LivingDamageEvent 直接跳过本 Handler。 */
    private static final ThreadLocal<Boolean> BACKLASH_GUARD = ThreadLocal.withInitial(() -> false);

    private EndlessHungerHandler() {
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Player player = event.player;
        if (player.level().isClientSide) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        if (!CuriosLookup.isWearing(player, SinItems.ENDLESS_HUNGER.get())) {
            // 摘下饰品：暴食计时与临时进食记录都清掉，避免重新戴上后立刻反噬
            if (data.getInt(TIMER_KEY) != 0) {
                data.putInt(TIMER_KEY, 0);
            }
            data.putInt(BACKLASH_CD_KEY, 0);
            data.remove(PRE_FOOD_KEY);
            return;
        }

        boolean feast = CuriosLookup.hasFeastEffect(player);
        FoodData food = player.getFoodData();
        // 饱食锁定：免疫自然饥饿消耗，并保证不低于 6 点
        food.setExhaustion(0.0F);
        if (food.getFoodLevel() < MIN_FOOD_LEVEL) {
            food.setFoodLevel(MIN_FOOD_LEVEL);
        }

        // 暴食计时器：有【盛宴】时推进速度减半（每 2 tick 只 +1）
        int timer = data.getInt(TIMER_KEY);
        if (timer < THRESHOLD_TICKS) {
            int gain = feast ? ((player.tickCount % 2 == 0) ? 1 : 0) : 1;
            timer = Math.min(THRESHOLD_TICKS, timer + gain);
            data.putInt(TIMER_KEY, timer);
        }

        if (timer >= THRESHOLD_TICKS) {
            int cooldown = data.getInt(BACKLASH_CD_KEY) - 1;
            if (cooldown <= 0) {
                cooldown = BACKLASH_INTERVAL_TICKS;
                applyBacklash(player, feast ? FEAST_BACKLASH_DAMAGE : BACKLASH_DAMAGE);
                player.displayClientMessage(
                        Component.literal("§4胃袋躁动！急需进食平息暴食反噬"), true);
            }
            data.putInt(BACKLASH_CD_KEY, cooldown);
        } else {
            data.putInt(BACKLASH_CD_KEY, 0);
        }
    }

    /** 饱食锁定的伤害转移（60%）+ 暴食反噬本身不转移。 */
    public static void onDamageAbsorb(LivingDamageEvent event) {
        if (BACKLASH_GUARD.get()) {
            return;
        }
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        if (event.getAmount() <= 0.0F) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.ENDLESS_HUNGER.get())) {
            return;
        }
        DamageSource source = event.getSource();
        // 饥饿伤害与自伤/反噬不参与饱食转移
        if (source.is(DamageTypes.STARVE)) {
            return;
        }
        Entity attacker = source.getEntity();
        if (attacker == player) {
            return;
        }

        FoodData food = player.getFoodData();
        int foodLevel = food.getFoodLevel();
        if (foodLevel <= MIN_FOOD_LEVEL) {
            return;
        }
        float requested = event.getAmount() * HUNGER_DAMAGE_TRANSFER_RATIO;
        if (requested <= 0.0F) {
            return;
        }
        int availableFood = foodLevel - MIN_FOOD_LEVEL;
        float capacity = availableFood * DAMAGE_PER_FOOD_POINT;
        float absorb = Math.min(requested, capacity);
        if (absorb <= 0.0F) {
            return;
        }
        int foodCost = Math.min(availableFood,
                Math.max(1, (int) Math.ceil(absorb / DAMAGE_PER_FOOD_POINT)));
        float actualAbsorb = Math.min(absorb, foodCost * DAMAGE_PER_FOOD_POINT);
        if (actualAbsorb <= 0.0F) {
            return;
        }
        food.setFoodLevel(foodLevel - foodCost);
        event.setAmount(Math.max(0.0F, event.getAmount() - actualAbsorb));
    }

    /** 满腹（foodLevel >= 20）仍允许开始进食。 */
    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        if (player.level().isClientSide) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.ENDLESS_HUNGER.get())) {
            return;
        }
        ItemStack stack = event.getItemStack();
        FoodProperties food = stack.getItem().getFoodProperties(stack, player);
        if (food == null) {
            return;
        }
        if (player.getFoodData().getFoodLevel() >= 20) {
            player.startUsingItem(event.getHand());
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
        }
    }

    /** 进食速度 +30%（持续时间的 70%），并记录进食前饱食度。 */
    @SubscribeEvent
    public static void onItemUseStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.ENDLESS_HUNGER.get())) {
            return;
        }
        ItemStack stack = event.getItem();
        if (stack.getItem().getFoodProperties(stack, player) == null) {
            return;
        }
        event.setDuration(Math.max(1, (int) (event.getDuration() * 0.7F)));
        player.getPersistentData().putInt(PRE_FOOD_KEY, player.getFoodData().getFoodLevel());
    }

    /** 进食完成：清除饥饿/中毒、满腹溢出转回血/护盾，并重置暴食计时。 */
    @SubscribeEvent
    public static void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (player.level().isClientSide) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.ENDLESS_HUNGER.get())) {
            return;
        }
        ItemStack stack = event.getItem();
        FoodProperties food = stack.getItem().getFoodProperties(stack, player);
        if (food == null) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        int beforeFood = data.contains(PRE_FOOD_KEY)
                ? data.getInt(PRE_FOOD_KEY)
                : player.getFoodData().getFoodLevel();
        data.remove(PRE_FOOD_KEY);

        // 腐肉 / 蜘蛛眼 / 生鸡肉等带来的饥饿与中毒在进食完成后一并清除
        player.removeEffect(MobEffects.HUNGER);
        player.removeEffect(MobEffects.POISON);

        int nutrition = Math.max(0, food.getNutrition());
        int afterFood = player.getFoodData().getFoodLevel();
        if (beforeFood >= 20 || afterFood >= 20) {
            // 按营养值比例（每点营养回 0.5 点生命）转为即时回血
            float heal = nutrition * 0.5F;
            if (heal > 0.0F) {
                player.heal(heal);
            }
            if (CuriosLookup.hasFeastEffect(player)) {
                int overflow = beforeFood >= 20
                        ? nutrition
                        : Math.max(0, beforeFood + nutrition - 20);
                if (overflow > 0) {
                    // 溢出营养额外转为临时吸收护盾
                    float shield = overflow * 0.5F;
                    player.setAbsorptionAmount(player.getAbsorptionAmount() + shield);
                }
            }
        }

        // 进食立刻平息胃袋躁动
        data.putInt(TIMER_KEY, 0);
        data.putInt(BACKLASH_CD_KEY, 0);
    }

    /** 击杀敌对生物回饱（2~4），满腹时回 1~2 生命，并把暴食计时器往后推 5 秒。 */
    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity() instanceof Monster)) {
            return;
        }
        if (event.getEntity().level().isClientSide) {
            return;
        }
        if (!(event.getSource().getEntity() instanceof Player player)) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.ENDLESS_HUNGER.get())) {
            return;
        }
        FoodData food = player.getFoodData();
        if (food.getFoodLevel() >= 20) {
            player.heal(1.0F + player.getRandom().nextInt(2));
        } else {
            int restore = 2 + player.getRandom().nextInt(3);
            food.setFoodLevel(Math.min(20, food.getFoodLevel() + restore));
        }
        CompoundTag data = player.getPersistentData();
        int timer = Math.max(0, data.getInt(TIMER_KEY) - 100);
        data.putInt(TIMER_KEY, timer);
        if (timer < THRESHOLD_TICKS) {
            data.putInt(BACKLASH_CD_KEY, 0);
        }
    }

    /** 宿命联动：猫之宿命 / 九命触发时回满生命与饱食度（20 点 + 20.0 饱和度），清空暴食计时。 */
    public static void triggerCatFate(Player player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        player.setHealth(player.getMaxHealth());
        FoodData food = player.getFoodData();
        food.setFoodLevel(20);
        food.setSaturation(20.0F);
        food.setExhaustion(0.0F);
        CompoundTag data = player.getPersistentData();
        data.putInt(TIMER_KEY, 0);
        data.putInt(BACKLASH_CD_KEY, 0);
        data.remove(PRE_FOOD_KEY);
    }

    public static void onNineLivesFateTrigger(Player player) {
        triggerCatFate(player);
    }

    /** 真实伤害：无视护甲、来源实体记为玩家自己（让其他 Handler 识别为自伤跳过）。 */
    private static void applyBacklash(Player player, float amount) {
        if (amount <= 0.0F || !player.isAlive()) {
            return;
        }
        boolean previous = BACKLASH_GUARD.get();
        BACKLASH_GUARD.set(true);
        try {
            Holder<DamageType> holder = player.level().registryAccess()
                    .registryOrThrow(Registries.DAMAGE_TYPE)
                    .getHolderOrThrow(DamageTypes.GENERIC);
            player.hurt(new DamageSource(holder, player), amount);
        } finally {
            BACKLASH_GUARD.set(previous);
        }
    }
}
