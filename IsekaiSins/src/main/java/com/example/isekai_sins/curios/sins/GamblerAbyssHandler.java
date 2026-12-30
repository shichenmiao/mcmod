package com.example.isekai_sins.curios.sins;

import com.example.isekai_life.curios.sins.CuriosLookup;

import com.example.isekai_sins.IsekaiSins;
import com.example.isekai_sins.registry.SinItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Task G-10：【嫉妒 · 赌徒之渊】。
 *
 * <p>1d6 灵魂赌局在「被攻击」与「举盾格挡」两条路径上都会触发。举盾掷出 1 点时取消
 * 格挡事件并在 NBT 记下待生效的 2 倍倍率，等同一 tick 的 {@link LivingHurtEvent}
 * 消费（用 tick 校验防止残留误伤下一次攻击）。反弹伤害通过 {@link #ROLL_GUARD}
 * 阻止嵌套掷骰，杜绝两个都戴赌徒之渊的玩家互相无限反弹。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class GamblerAbyssHandler {

    private static final String NBT_CHEAT_UNTIL = "isekai:gambler_cheat_until";
    /** 「镜盾/护盾冷却」时间戳；掷出 6 点时清零刷新。 */
    private static final String NBT_SHIELD_CD = "isekai:gambler_shield_cd";
    private static final String NBT_PENDING_MULT = "isekai:gambler_pending_mult";
    private static final String NBT_PENDING_TICK = "isekai:gambler_pending_tick";
    private static final String NBT_LAST_ROLL_TICK = "isekai:gambler_last_roll_tick";
    private static final String NBT_LAST_ROLL_TARGET = "isekai:gambler_last_roll_target";

    private static final int CHEAT_DURATION_TICKS = 120;
    /** 大成功 1/6、大失败 1/12。 */
    private static final float CRAFT_GREAT_SUCCESS_CHANCE = 1.0F / 6.0F;
    private static final float CRAFT_GREAT_FAILURE_CHANCE = 1.0F / 12.0F;

    /** 重入保护：反弹伤害期间跳过本 Handler，避免无限互弹。 */
    private static final ThreadLocal<Boolean> ROLL_GUARD = ThreadLocal.withInitial(() -> false);

    private GamblerAbyssHandler() {
    }

    // ------------------------------------------------------------------
    // 1d6 灵魂赌局
    // ------------------------------------------------------------------

    /**
     * 公开的灵魂骰回调：返回佩戴者最终应承受的伤害（0 = 免疫/抵消，2x = 大失败）。
     * 反弹伤害与 ActionBar 提示都在这里内部结算。未佩戴饰品或处于重入保护时原样返回。
     */
    public static float rollSoulDice(Player defender, LivingEntity attacker, float incomingDamage) {
        if (defender == null || attacker == null || incomingDamage <= 0.0F) {
            return incomingDamage;
        }
        if (defender.level().isClientSide || !defender.isAlive() || attacker == defender) {
            return incomingDamage;
        }
        if (ROLL_GUARD.get()) {
            return incomingDamage;
        }
        if (!CuriosLookup.isWearing(defender, SinItems.GAMBLER_ABYSS.get())) {
            return incomingDamage;
        }

        CompoundTag data = defender.getPersistentData();
        long now = defender.level().getGameTime();
        boolean cheat = now < data.getLong(NBT_CHEAT_UNTIL);
        // 老千时刻强制锁定 6 点，否则 1~6 均匀随机
        int roll = cheat ? 6 : 1 + defender.getRandom().nextInt(6);

        copyPositiveEffect(defender, attacker);

        float finalDamage;
        String outcome;
        switch (roll) {
            case 6 -> {
                reflectDamage(defender, attacker, incomingDamage * 2.0F);
                data.putLong(NBT_SHIELD_CD, 0L);
                finalDamage = 0.0F;
                outcome = "免疫伤害并反弹 200%！";
            }
            case 5 -> {
                reflectDamage(defender, attacker, incomingDamage);
                finalDamage = 0.0F;
                outcome = "免疫伤害并反弹 100%！";
            }
            case 3, 4 -> {
                reflectDamage(defender, attacker, incomingDamage * 0.5F);
                finalDamage = 0.0F;
                outcome = "免疫伤害并反弹 50%！";
            }
            case 2 -> {
                finalDamage = 0.0F;
                outcome = "仅抵消本次伤害";
            }
            default -> {
                finalDamage = incomingDamage * 2.0F;
                outcome = "承受 200% 伤害！";
            }
        }
        String prefix = cheat ? "§6【老千时刻】灵魂赌局" : "§6灵魂赌局";
        defender.displayClientMessage(
                Component.literal(prefix + "：骰出 §e" + roll + " §6点 —— " + outcome), true);
        return finalDamage;
    }

    /** 举盾格挡路径：先掷骰，再决定全额格挡还是取消格挡让 2 倍伤害进入受击事件。 */
    @SubscribeEvent
    public static void onShieldBlock(ShieldBlockEvent event) {
        if (ROLL_GUARD.get()) {
            return;
        }
        if (!(event.getEntity() instanceof Player defender)) {
            return;
        }
        if (defender.level().isClientSide) {
            return;
        }
        if (!CuriosLookup.isWearing(defender, SinItems.GAMBLER_ABYSS.get())) {
            return;
        }
        Entity sourceEntity = event.getDamageSource().getEntity();
        if (!(sourceEntity instanceof LivingEntity attacker) || attacker == defender) {
            return;
        }
        float incoming = event.getOriginalBlockedDamage();
        if (incoming <= 0.0F) {
            return;
        }
        CompoundTag data = defender.getPersistentData();
        long now = defender.level().getGameTime();
        data.putLong(NBT_LAST_ROLL_TICK, now);
        data.putInt(NBT_LAST_ROLL_TARGET, attacker.getId());

        float result = rollSoulDice(defender, attacker, incoming);
        if (result > 0.0F) {
            // 掷出 1 点：取消格挡，把 2 倍倍率交给同 tick 的 LivingHurtEvent
            event.setCanceled(true);
            data.putFloat(NBT_PENDING_MULT, result / incoming);
            data.putLong(NBT_PENDING_TICK, now);
        } else {
            // 掷出 2~6 点：本次攻击完全格挡（反弹已在 rollSoulDice 内结算）
            event.setBlockedDamage(incoming);
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (ROLL_GUARD.get()) {
            return;
        }
        if (!(event.getEntity() instanceof Player defender)) {
            return;
        }
        if (defender.level().isClientSide) {
            return;
        }
        if (!CuriosLookup.isWearing(defender, SinItems.GAMBLER_ABYSS.get())) {
            return;
        }
        if (event.getAmount() <= 0.0F) {
            return;
        }
        CompoundTag data = defender.getPersistentData();
        long now = defender.level().getGameTime();

        // 举盾掷出 1 点留下的 2 倍倍率：只在本 tick 内有效
        float pending = data.getFloat(NBT_PENDING_MULT);
        if (pending > 0.0F) {
            long pendingTick = data.getLong(NBT_PENDING_TICK);
            data.remove(NBT_PENDING_MULT);
            data.remove(NBT_PENDING_TICK);
            if (pendingTick == now) {
                event.setAmount(event.getAmount() * pending);
                return;
            }
        }

        Entity sourceEntity = event.getSource().getEntity();
        if (!(sourceEntity instanceof LivingEntity attacker) || attacker == defender) {
            return;
        }
        // 同 tick 同一攻击者已由格挡路径结算过时，不再重复掷骰
        if (data.getLong(NBT_LAST_ROLL_TICK) == now
                && data.getInt(NBT_LAST_ROLL_TARGET) == attacker.getId()) {
            return;
        }
        data.putLong(NBT_LAST_ROLL_TICK, now);
        data.putInt(NBT_LAST_ROLL_TARGET, attacker.getId());

        float finalDamage = rollSoulDice(defender, attacker, event.getAmount());
        event.setAmount(finalDamage);
    }

    /** 复制攻击者的一个正面药水效果给佩戴者，持续 5 秒。 */
    private static void copyPositiveEffect(Player defender, LivingEntity attacker) {
        List<MobEffectInstance> positives = new ArrayList<>();
        for (MobEffectInstance instance : attacker.getActiveEffects()) {
            if (instance.getEffect().getCategory() == MobEffectCategory.BENEFICIAL) {
                positives.add(instance);
            }
        }
        if (positives.isEmpty()) {
            return;
        }
        MobEffectInstance picked = positives.get(defender.getRandom().nextInt(positives.size()));
        defender.addEffect(new MobEffectInstance(
                picked.getEffect(), 100, picked.getAmplifier(), false, true, true));
    }

    /** 反弹伤害（带重入保护）：用荆棘伤害源打回攻击者。 */
    private static void reflectDamage(Player defender, LivingEntity attacker, float amount) {
        if (amount <= 0.0F || attacker == null || attacker == defender || !attacker.isAlive()) {
            return;
        }
        boolean previous = ROLL_GUARD.get();
        ROLL_GUARD.set(true);
        try {
            attacker.hurt(defender.damageSources().thorns(defender), amount);
        } finally {
            ROLL_GUARD.set(previous);
        }
    }

    // ------------------------------------------------------------------
    // 非战斗：挖矿与生产概率
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        Player player = event.getPlayer();
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.GAMBLER_ABYSS.get())) {
            return;
        }
        BlockState state = event.getState();
        ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (blockId == null) {
            return;
        }
        String path = blockId.getPath();
        boolean ore = state.is(Tags.Blocks.ORES)
                || path.contains("_ore")
                || path.equals("ancient_debris");
        if (!ore) {
            return;
        }

        float roll = player.getRandom().nextFloat();
        if (roll < CRAFT_GREAT_SUCCESS_CHANCE) {
            // 大成功：按原掉落额外生成 1~2 倍
            List<ItemStack> drops = Block.getDrops(state, level, event.getPos(),
                    level.getBlockEntity(event.getPos()), player, player.getMainHandItem());
            if (drops.isEmpty()) {
                return;
            }
            int multiplier = 1 + player.getRandom().nextInt(2);
            for (ItemStack drop : drops) {
                if (drop.isEmpty()) {
                    continue;
                }
                ItemStack extra = drop.copy();
                extra.setCount(extra.getCount() * multiplier);
                Block.popResource(level, event.getPos(), extra);
            }
            player.displayClientMessage(
                    Component.literal("§6赌徒的深渊：大成功！矿石额外掉落 ×" + multiplier), true);
        } else if (roll > 1.0F - CRAFT_GREAT_FAILURE_CHANCE) {
            // 大失败：经验清零、取消默认掉落并移除矿石（模拟碎裂）
            event.setExpToDrop(0);
            event.setCanceled(true);
            level.setBlock(event.getPos(), Blocks.AIR.defaultBlockState(), 3);
            player.displayClientMessage(
                    Component.literal("§c赌徒的深渊：大失败！矿石碎裂，一无所获"), true);
        }
    }

    /**
     * 副职业生产 / 匠魂强化的概率辅助：
     * +1 大成功（1/6），0 正常，-1 吞噬失败（1/12）。未佩戴或客户端返回 0；
     * 老千时刻锁定 +1。
     */
    public static int rollCraftLuck(Player player) {
        if (player == null || player.level().isClientSide) {
            return 0;
        }
        if (!CuriosLookup.isWearing(player, SinItems.GAMBLER_ABYSS.get())) {
            return 0;
        }
        CompoundTag data = player.getPersistentData();
        long now = player.level().getGameTime();
        if (now < data.getLong(NBT_CHEAT_UNTIL)) {
            return 1;
        }
        float roll = player.getRandom().nextFloat();
        if (roll < CRAFT_GREAT_SUCCESS_CHANCE) {
            return 1;
        }
        if (roll > 1.0F - CRAFT_GREAT_FAILURE_CHANCE) {
            return -1;
        }
        return 0;
    }

    // ------------------------------------------------------------------
    // 宿命联动
    // ------------------------------------------------------------------

    /** 宿命联动：激活 6 秒（120 tick）【老千时刻】，期间所有灵魂骰锁定 6 点。 */
    public static void triggerCatFate(Player player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        CompoundTag data = player.getPersistentData();
        data.putLong(NBT_CHEAT_UNTIL, player.level().getGameTime() + CHEAT_DURATION_TICKS);
        data.putLong(NBT_SHIELD_CD, 0L);
        player.displayClientMessage(
                Component.literal("§6老千时刻：6 秒内所有灵魂骰锁定为 6 点"), true);
    }

    public static void onNineLivesFateTrigger(Player player) {
        triggerCatFate(player);
    }
}
