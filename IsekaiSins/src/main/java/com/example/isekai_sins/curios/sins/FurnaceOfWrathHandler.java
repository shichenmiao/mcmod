package com.example.isekai_sins.curios.sins;

import com.example.isekai_life.curios.sins.CuriosLookup;

import com.example.isekai_sins.IsekaiSins;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_sins.registry.SinItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AnvilRepairEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;

/**
 * Task G-09：【暴怒 · 焚心熔炉】。
 *
 * <p>怒气以百分比（0~100）存在玩家持久化 NBT 中。伤害结算在
 * {@link LivingHurtEvent} 里做两件事：按当前怒火放大本次伤害，并按目标护甲/韧性
 * 对「已经过原版护甲减免的伤害」做近似补偿，实现无视 50%（满怒且带淬火 55%）护甲。
 * 自身不会主动制造二次伤害，因此无需重入保护；但会跳过来源实体 == 受击者的自伤。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiSins.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FurnaceOfWrathHandler {

    private static final String NBT_RAGE = "isekai:wrath_rage";
    private static final String NBT_COMBAT_TICK = "isekai:wrath_combat_tick";
    private static final String NBT_INFERNO_UNTIL = "isekai:wrath_inferno_until";
    private static final String NBT_REPAIR_CD = "isekai:wrath_repair_cd";
    private static final String NBT_QUENCH = "isekai:wrath_quench";

    private static final float MAX_RAGE = 100.0F;
    private static final float RAGE_GAIN_MIN = 3.0F;
    private static final float RAGE_GAIN_MAX = 8.0F;
    private static final float QUENCH_RAGE_BONUS = 1.0F;
    private static final float PARRY_RAGE_GAIN = 2.0F;
    private static final float PERFECT_PARRY_RAGE_GAIN = 5.0F;
    private static final float HURT_RAGE_LOSS = 10.0F;
    private static final int COMBAT_TIMEOUT_TICKS = 100;
    private static final float DECAY_PER_SECOND = 5.0F;
    private static final int INFERNO_DURATION_TICKS = 120;
    private static final float INFERNO_MULTIPLIER = 3.0F;
    private static final float ARMOR_PENETRATION = 0.5F;
    private static final float ARMOR_PENETRATION_FULL_QUENCH = 0.55F;
    private static final int REPAIR_COOLDOWN_TICKS = 60;
    private static final int REPAIR_MIN = 3;
    private static final int REPAIR_MAX = 5;

    private static final String[] HEAVY_WEAPON_KEYWORDS = {
            "greatsword", "cleaver", "claymore", "broad_axe", "broadaxe",
            "hammer", "sledge", "battlesign", "battle_sign"
    };

    private FurnaceOfWrathHandler() {
    }

    // ------------------------------------------------------------------
    // 怒气读取/写入
    // ------------------------------------------------------------------

    private static float getRage(Player player) {
        return Mth.clamp(player.getPersistentData().getFloat(NBT_RAGE), 0.0F, MAX_RAGE);
    }

    private static void setRage(Player player, float rage) {
        player.getPersistentData().putFloat(NBT_RAGE, Mth.clamp(rage, 0.0F, MAX_RAGE));
    }

    private static void addRage(Player player, float delta) {
        setRage(player, getRage(player) + delta);
    }

    private static boolean isInfernoActive(Player player, long gameTime) {
        return gameTime < player.getPersistentData().getLong(NBT_INFERNO_UNTIL);
    }

    private static boolean isQuenched(ItemStack stack) {
        return stack != null && !stack.isEmpty()
                && stack.getTag() != null && stack.getTag().getBoolean(NBT_QUENCH);
    }

    // ------------------------------------------------------------------
    // 事件入口
    // ------------------------------------------------------------------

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
        long now = player.level().getGameTime();

        // 【焚世之怒】到期清零怒气（不要求此时仍佩戴，避免怒气残留）
        long infernoUntil = data.getLong(NBT_INFERNO_UNTIL);
        if (infernoUntil > 0L && now >= infernoUntil) {
            data.putLong(NBT_INFERNO_UNTIL, 0L);
            data.putFloat(NBT_RAGE, 0.0F);
        }

        if (!CuriosLookup.isWearing(player, SinItems.FURNACE_OF_WRATH.get())) {
            return;
        }
        if (isInfernoActive(player, now)) {
            return;
        }
        float rage = getRage(player);
        if (rage <= 0.0F) {
            return;
        }
        long lastCombat = data.getLong(NBT_COMBAT_TICK);
        if (now - lastCombat >= COMBAT_TIMEOUT_TICKS && now % 20L == 0L) {
            // 脱战 5 秒后，每秒衰减 5%
            setRage(player, Math.max(0.0F, rage - DECAY_PER_SECOND));
        }
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim == null || victim.level().isClientSide) {
            return;
        }
        float originalAmount = event.getAmount();
        if (originalAmount <= 0.0F) {
            return;
        }
        Entity attackingEntity = event.getSource().getEntity();

        // 受击方为佩戴者：扣除 10% 怒气（来源为自身的反噬/自伤不计）
        if (victim instanceof Player defender
                && attackingEntity != defender
                && CuriosLookup.isWearing(defender, SinItems.FURNACE_OF_WRATH.get())) {
            float rage = getRage(defender);
            if (rage > 0.0F) {
                setRage(defender, Math.max(0.0F, rage - HURT_RAGE_LOSS));
            }
        }

        // 攻击者为佩戴者：增伤、灼烧、积攒怒气
        if (!(attackingEntity instanceof Player attacker) || attacker == victim) {
            return;
        }
        if (attacker.level().isClientSide || !CuriosLookup.isWearing(attacker, SinItems.FURNACE_OF_WRATH.get())) {
            return;
        }
        long now = attacker.level().getGameTime();
        float rage = getRage(attacker);
        ItemStack weapon = attacker.getMainHandItem();
        boolean quenched = isQuenched(weapon);
        boolean inferno = isInfernoActive(attacker, now);

        // 总伤害倍率：焚世之怒固定 300%，否则每 1% 怒火 +1%（最高 +100%）
        float multiplier = inferno ? INFERNO_MULTIPLIER : (1.0F + rage / 100.0F);
        float penetration = (rage >= MAX_RAGE && quenched)
                ? ARMOR_PENETRATION_FULL_QUENCH
                : ARMOR_PENETRATION;
        float penetrated = applyArmorPenetration(originalAmount, victim, event.getSource(), penetration);
        event.setAmount(penetrated * multiplier);

        if (quenched) {
            // 【暴怒淬火】：攻击附加 3 秒灼烧
            victim.setSecondsOnFire(3);
        }

        // 按武器攻击冷却缩放积攒 3%~8% 怒火；淬火武器额外 +1%
        float attackScale = Mth.clamp(attacker.getAttackStrengthScale(0.5F), 0.0F, 1.0F);
        float gain = Mth.lerp(attackScale, RAGE_GAIN_MIN, RAGE_GAIN_MAX);
        if (quenched) {
            gain += QUENCH_RAGE_BONUS;
        }
        addRage(attacker, gain);
        attacker.getPersistentData().putLong(NBT_COMBAT_TICK, now);
    }

    /** 招架公开入口：普通招架 +2%，完美招架 +5%；招架后满怒则尝试修复重型武器。 */
    public static void onParry(Player player, boolean perfect) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.FURNACE_OF_WRATH.get())) {
            return;
        }
        addRage(player, perfect ? PERFECT_PARRY_RAGE_GAIN : PARRY_RAGE_GAIN);
        player.getPersistentData().putLong(NBT_COMBAT_TICK, player.level().getGameTime());
        if (getRage(player) >= MAX_RAGE) {
            tryRepairHeavyWeapon(player);
        }
    }

    @SubscribeEvent
    public static void onCriticalHit(CriticalHitEvent event) {
        Player player = event.getEntity();
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (!event.isVanillaCritical()) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.FURNACE_OF_WRATH.get())) {
            return;
        }
        player.getPersistentData().putLong(NBT_COMBAT_TICK, player.level().getGameTime());
        tryRepairHeavyWeapon(player);
    }

    @SubscribeEvent
    public static void onAnvilRepair(AnvilRepairEvent event) {
        applyForgesmithQuench(event.getEntity(), event.getOutput());
    }

    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        applyForgesmithQuench(event.getEntity(), event.getCrafting());
    }

    // ------------------------------------------------------------------
    // 宿命联动
    // ------------------------------------------------------------------

    /** 宿命联动：瞬间拉满 100% 怒气并赋予 6 秒（120 tick）【焚世之怒】，到期清零。 */
    public static void triggerCatFate(Player player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        long now = player.level().getGameTime();
        CompoundTag data = player.getPersistentData();
        data.putFloat(NBT_RAGE, MAX_RAGE);
        data.putLong(NBT_INFERNO_UNTIL, now + INFERNO_DURATION_TICKS);
        data.putLong(NBT_COMBAT_TICK, now);
    }

    public static void onNineLivesFateTrigger(Player player) {
        triggerCatFate(player);
    }

    // ------------------------------------------------------------------
    // 内部逻辑
    // ------------------------------------------------------------------

    /**
     * 对「已经过原版护甲减免」的伤害做近似补偿，抵消 penetration 比例的护甲减伤。
     *
     * <p>LivingHurtEvent 触发时原版护甲已经结算过，拿不到原始伤害 D。这里用事件中的
     * 伤害反推护甲减伤系数 r，按 {@code D' * (1 - r + r * penetration) / (1 - r)} 放大，
     * 得到与「无视该比例护甲」等价的结果。伤害源本身无视护甲时直接返回原值。</p>
     */
    private static float applyArmorPenetration(float damage, LivingEntity target,
                                               DamageSource source, float penetration) {
        if (damage <= 0.0F || source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            return damage;
        }
        float armor = target.getArmorValue();
        if (armor <= 0.0F) {
            return damage;
        }
        float toughness = (float) target.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        float divisor = 2.0F + toughness / 4.0F;
        float effectiveArmor = Mth.clamp(armor - damage / divisor, armor * 0.2F, 20.0F);
        float reduction = effectiveArmor / 25.0F;
        if (reduction <= 0.0F || reduction >= 0.95F) {
            return damage;
        }
        float factor = (1.0F - reduction * (1.0F - penetration)) / (1.0F - reduction);
        return damage * factor;
    }

    private static void tryRepairHeavyWeapon(Player player) {
        ItemStack weapon = player.getMainHandItem();
        if (weapon.isEmpty() || !isHeavyWeapon(weapon)) {
            return;
        }
        long now = player.level().getGameTime();
        CompoundTag data = player.getPersistentData();
        if (now < data.getLong(NBT_REPAIR_CD)) {
            return;
        }
        int amount = REPAIR_MIN + player.getRandom().nextInt(REPAIR_MAX - REPAIR_MIN + 1);
        boolean repaired;
        if (isTinkersTool(weapon)) {
            repaired = repairTinkersDurability(weapon, amount);
        } else if (weapon.isDamageableItem()) {
            int before = weapon.getDamageValue();
            int after = Math.max(0, before - amount);
            if (after != before) {
                weapon.setDamageValue(after);
                repaired = true;
            } else {
                repaired = false;
            }
        } else {
            repaired = false;
        }
        if (repaired) {
            data.putLong(NBT_REPAIR_CD, now + REPAIR_COOLDOWN_TICKS);
            player.displayClientMessage(
                    Component.literal("§c焚心熔炉：怒火淬炼了武器耐久 +" + amount), true);
        }
    }

    private static boolean isHeavyWeapon(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        var itemKey = ForgeRegistries.ITEMS.getKey(stack.getItem());
        String id = itemKey == null ? "" : itemKey.toString();
        String key = (id + " " + stack.getItem().getClass().getName() + " "
                + stack.getHoverName().getString()).toLowerCase(Locale.ROOT);
        for (String keyword : HEAVY_WEAPON_KEYWORDS) {
            if (key.contains(keyword)) {
                return true;
            }
        }
        // 名字/类含 axe，但排除 pickaxe / pick_axe 这类误命中
        return key.contains("axe") && !key.contains("pickaxe") && !key.contains("pick_axe");
    }

    /**
     * 匠魂工具判定走反射，未安装匠魂时 {@code Class.forName} 失败即 false，
     * 不会把匠魂类型带进编译期 class 常量池。
     */
    private static boolean isTinkersTool(ItemStack stack) {
        if (!ModList.get().isLoaded("tconstruct")) {
            return false;
        }
        try {
            Class<?> modifiable = Class.forName("slimeknights.tconstruct.library.tools.item.IModifiable");
            return modifiable.isInstance(stack.getItem());
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 反射修复匠魂工具耐久：ToolStack.from(stack) → getDamage/setDamage → updateStack。 */
    private static boolean repairTinkersDurability(ItemStack stack, int amount) {
        try {
            Class<?> toolStackClass = Class.forName(
                    "slimeknights.tconstruct.library.tools.nbt.ToolStack");
            Object tool = toolStackClass.getMethod("from", ItemStack.class).invoke(null, stack);
            if (tool == null) {
                return false;
            }
            if ((boolean) toolStackClass.getMethod("isBroken").invoke(tool)) {
                return false;
            }
            int damage = (int) toolStackClass.getMethod("getDamage").invoke(tool);
            if (damage <= 0) {
                return false;
            }
            int newDamage = Math.max(0, damage - amount);
            toolStackClass.getMethod("setDamage", int.class).invoke(tool, newDamage);
            toolStackClass.getMethod("updateStack", ItemStack.class).invoke(tool, stack);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 锻造师 + 佩戴饰品 + 产出重型武器：首次免费写入【暴怒淬火】NBT。 */
    private static void applyForgesmithQuench(Player player, ItemStack stack) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (stack == null || stack.isEmpty() || !isHeavyWeapon(stack)) {
            return;
        }
        if (!ProfessionData.has(player, Profession.FORGESMITH)) {
            return;
        }
        if (!CuriosLookup.isWearing(player, SinItems.FURNACE_OF_WRATH.get())) {
            return;
        }
        CompoundTag tag = stack.getTag();
        if (tag != null && tag.getBoolean(NBT_QUENCH)) {
            return;
        }
        stack.getOrCreateTag().putBoolean(NBT_QUENCH, true);
        player.displayClientMessage(
                Component.literal("§c焚心熔炉：锻造师之手为武器烙入【暴怒淬火】"), true);
    }
}
