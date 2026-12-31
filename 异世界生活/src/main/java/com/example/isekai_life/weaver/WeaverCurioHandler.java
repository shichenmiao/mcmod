package com.example.isekai_life.weaver;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.curios.sins.CuriosLookup;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.profession.ProfessionTalentData;
import com.example.isekai_life.profession.WeaverRules;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 编织工 4 款饰品（暗影披风 / 星界披风 / 厚重战意披风 / 疾风箭袋）的战斗钩子，
 * 以及 B1 魔力经纬、B3 活性药囊两条天赋的被动表现。
 *
 * <p>印记品质来自物品上的 {@link WeaverStamp}，tier 越高数值越强；所有事件都在服务端处理。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class WeaverCurioHandler {

    @SubscribeEvent
    public static void onLogout(net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            SHADOW_DODGE_UNTIL.remove(player.getUUID());
            ASTRAL_COOLDOWN_UNTIL.remove(player.getUUID());
            LAST_COMBAT_TICK.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopped(net.minecraftforge.event.server.ServerStoppedEvent event) {
        SHADOW_DODGE_UNTIL.clear();
        ASTRAL_COOLDOWN_UNTIL.clear();
        LAST_COMBAT_TICK.clear();
    }

    private static final Map<UUID, Long> SHADOW_DODGE_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> ASTRAL_COOLDOWN_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> LAST_COMBAT_TICK = new HashMap<>();

    private WeaverCurioHandler() {
    }

    // ------------------------------------------------------------------
    // SHADOW_CLOAK：潜行降仇恨 + 破隐/受击闪避
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (!(event.getNewTarget() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getEntity() instanceof Mob mob)) {
            return;
        }
        if (!player.isShiftKeyDown()) {
            return;
        }
        if (!CuriosLookup.isWearing(player, ModItems.SHADOW_CLOAK.get())) {
            return;
        }
        int tier = stampTier(player, ModItems.SHADOW_CLOAK.get());
        double radius = 6.0D + tier;
        if (mob.distanceToSqr(player) > radius * radius) {
            event.setNewTarget(null);
        }
    }

    @SubscribeEvent
    public static void onShadowAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!CuriosLookup.isWearing(player, ModItems.SHADOW_CLOAK.get())) {
            return;
        }
        long now = player.level().getGameTime();
        long until = SHADOW_DODGE_UNTIL.getOrDefault(player.getUUID(), -1L);
        if (now >= until) {
            // 受击/破隐给予 2 秒闪避窗口
            SHADOW_DODGE_UNTIL.put(player.getUUID(), now + 40L);
        }
        int tier = stampTier(player, ModItems.SHADOW_CLOAK.get());
        double chance = Math.min(0.30D, 0.15D + 0.05D * tier);
        if (player.getRandom().nextDouble() < chance) {
            event.setCanceled(true);
            SHADOW_DODGE_UNTIL.put(player.getUUID(), now + 40L);
            player.displayClientMessage(Component.literal("暗影潜行：闪避了攻击"), true);
        }
    }

    // ------------------------------------------------------------------
    // ASTRAL_CLOAK：法术/攻击消耗时回流魔力或给予 2 秒回复
    // ------------------------------------------------------------------

    /**
     * 公开静态入口：法术施放或攻击消耗后触发星界回流。
     * 法师（MAGICIAN）优先返还 Ars Nouveau 魔力；牧师（PRIEST）或没有 Ars 时给予 2 秒生命/饱和回复。
     */
    public static void onSpellCast(Player player) {
        if (player == null || player.level().isClientSide) {
            return;
        }
        if (!CuriosLookup.isWearing(player, ModItems.ASTRAL_CLOAK.get())) {
            return;
        }
        BloodOath oath = PlayerData.getOath(player);
        if (oath != BloodOath.MAGICIAN && oath != BloodOath.PRIEST) {
            return;
        }
        int tier = stampTier(player, ModItems.ASTRAL_CLOAK.get());
        if (oath == BloodOath.MAGICIAN && restoreMana(player, tier)) {
            return;
        }
        grantRecovery(player);
    }

    @SubscribeEvent
    public static void onAstralRightClick(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!astralReady(player)) {
            return;
        }
        if (CuriosLookup.isWearing(player, ModItems.ASTRAL_CLOAK.get())) {
            onSpellCast(player);
        }
    }

    private static boolean astralReady(Player player) {
        long now = player.level().getGameTime();
        long until = ASTRAL_COOLDOWN_UNTIL.getOrDefault(player.getUUID(), -1L);
        if (now < until) {
            return false;
        }
        ASTRAL_COOLDOWN_UNTIL.put(player.getUUID(), now + 40L);
        return true;
    }

    private static void grantRecovery(Player player) {
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 40, 0, true, true));
        player.addEffect(new MobEffectInstance(MobEffects.SATURATION, 40, 0, true, true));
    }

    private static boolean restoreMana(Player player, int tier) {
        if (!ModList.get().isLoaded("ars_nouveau")) {
            return false;
        }
        try {
            Class<?> registry = Class.forName("com.hollingsworth.arsnouveau.setup.registry.CapabilityRegistry");
            Object lazy = registry.getMethod("getMana", LivingEntity.class).invoke(null, player);
            if (!(lazy instanceof LazyOptional<?> optional) || !optional.isPresent()) {
                return false;
            }
            Object cap = optional.resolve().orElse(null);
            if (cap == null) {
                return false;
            }
            double max = 0.0D;
            try {
                Object maxObj = cap.getClass().getMethod("getMaxMana").invoke(cap);
                if (maxObj instanceof Number number) {
                    max = number.doubleValue();
                }
            } catch (Throwable ignored) {
                // 没有 getMaxMana 时退回固定回蓝量
            }
            double amount = max > 0.0D ? max * (0.04D + 0.01D * tier) : 5.0D * (1 + tier);
            cap.getClass().getMethod("addMana", double.class).invoke(cap, amount);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // HEAVY_BATTLE_CLOAK：背后攻击减伤 + 缩短格挡/架势恢复
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        long now = event.getEntity().level().getGameTime();
        if (event.getEntity() instanceof ServerPlayer victim) {
            LAST_COMBAT_TICK.put(victim.getUUID(), now);
        }
        if (event.getSource().getEntity() instanceof ServerPlayer attacker) {
            LAST_COMBAT_TICK.put(attacker.getUUID(), now);
            if (attacker != event.getEntity() && CuriosLookup.isWearing(attacker, ModItems.SHADOW_CLOAK.get())) {
                // 主动出手破隐：给予 2 秒闪避窗口
                SHADOW_DODGE_UNTIL.put(attacker.getUUID(), now + 40L);
            }
            if (CuriosLookup.isWearing(attacker, ModItems.ASTRAL_CLOAK.get()) && astralReady(attacker)) {
                onSpellCast(attacker);
            }
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!CuriosLookup.isWearing(player, ModItems.HEAVY_BATTLE_CLOAK.get())) {
            return;
        }
        if (event.getSource().getEntity() instanceof LivingEntity attacker && attacker != player) {
            Vec3 toAttacker = attacker.position().subtract(player.position());
            if (toAttacker.lengthSqr() > 1.0E-6D) {
                double dot = player.getLookAngle().normalize().dot(toAttacker.normalize());
                if (dot < -0.1D) {
                    int tier = stampTier(player, ModItems.HEAVY_BATTLE_CLOAK.get());
                    float reduction = (float) Math.min(0.30D, 0.20D + 0.05D * tier);
                    event.setAmount(event.getAmount() * (1.0F - reduction));
                }
            }
        }
        shortenStanceRecovery(player);
    }

    private static void shortenStanceRecovery(ServerPlayer player) {
        player.getCooldowns().removeCooldown(Items.SHIELD);
        ItemStack offhand = player.getOffhandItem();
        if (!offhand.isEmpty()) {
            player.getCooldowns().removeCooldown(offhand.getItem());
        }
        // 背击减伤后给予短暂攻速补偿（不直接改 protected 字段）
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 40, 0, false, false, true));
    }

    // ------------------------------------------------------------------
    // GALE_QUIVER：射箭概率不消耗箭矢
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onArrowLoose(ArrowLooseEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (player.isCreative()) {
            return;
        }
        if (!CuriosLookup.isWearing(player, ModItems.GALE_QUIVER.get())) {
            return;
        }
        int tier = stampTier(player, ModItems.GALE_QUIVER.get());
        double chance = Math.min(0.30D, 0.15D + 0.05D * tier);
        if (player.getRandom().nextDouble() >= chance) {
            return;
        }
        ItemStack refund = new ItemStack(Items.ARROW);
        if (!player.getInventory().add(refund)) {
            player.drop(refund, false);
        }
    }

    // ------------------------------------------------------------------
    // B1_MANA_WEFT / B3_ACTIVE_SACHET
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        long now = player.level().getGameTime();
        if (now % 100L == 0L) {
            tickManaWeft(player);
        }
        if (now % 300L == 0L) {
            tickActiveSachet(player);
        }
    }

    private static void tickManaWeft(ServerPlayer player) {
        if (!WeaverRules.hasManaWeft(ProfessionTalentData.learned(player))) {
            return;
        }
        List<ItemStack> targets = new ArrayList<>();
        for (ItemStack stack : player.getInventory().items) {
            targets.add(stack);
        }
        for (ItemStack stack : player.getArmorSlots()) {
            targets.add(stack);
        }
        targets.add(player.getOffhandItem());
        for (ItemStack stack : targets) {
            repairWeaverItem(player, stack);
        }
        repairCurios(player);
    }

    private static void repairCurios(ServerPlayer player) {
        if (!ModList.get().isLoaded("curios")) {
            return;
        }
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Object lazy = api.getMethod("getCuriosInventory", LivingEntity.class).invoke(null, player);
            if (!(lazy instanceof LazyOptional<?> optional) || !optional.isPresent()) {
                return;
            }
            Object handler = optional.resolve().orElse(null);
            if (handler == null) {
                return;
            }
            Class<?> handlerInterface = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            Object equipped = handlerInterface.getMethod("getEquippedCurios").invoke(handler);
            if (!(equipped instanceof IItemHandler itemHandler)) {
                return;
            }
            for (int slot = 0; slot < itemHandler.getSlots(); slot++) {
                ItemStack stack = itemHandler.getStackInSlot(slot);
                if (!isRepairableWeaverItem(stack) || !stack.isDamaged()) {
                    continue;
                }
                int amount = 1 + player.getRandom().nextInt(2);
                stack.setDamageValue(Math.max(0, stack.getDamageValue() - amount));
                try {
                    itemHandler.getClass().getMethod("setStackInSlot", int.class, ItemStack.class)
                            .invoke(itemHandler, slot, stack);
                } catch (Throwable ignored) {
                    // Curios 实现不暴露 setStackInSlot 时，直接改栈引用也能生效
                }
            }
        } catch (Throwable ignored) {
            // 软依赖：Curios 不可用时不修 Curios 槽
        }
    }

    private static void repairWeaverItem(ServerPlayer player, ItemStack stack) {
        if (!isRepairableWeaverItem(stack) || !stack.isDamaged()) {
            return;
        }
        int amount = 1 + player.getRandom().nextInt(2);
        stack.setDamageValue(Math.max(0, stack.getDamageValue() - amount));
    }

    private static boolean isRepairableWeaverItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.getItem() instanceof ItemWeaverCurio || WeaverStamp.read(stack).isPresent();
    }

    private static void tickActiveSachet(ServerPlayer player) {
        if (!WeaverRules.hasActiveSachet(ProfessionTalentData.learned(player))) {
            return;
        }
        if (com.example.isekai_life.item.ItemPotionPouch.equipped(player).isEmpty()) return;
        long now = player.level().getGameTime();
        boolean inCombat = now - LAST_COMBAT_TICK.getOrDefault(player.getUUID(), -1000L) <= 100L;
        if (inCombat) {
            return;
        }
        if (PlayerData.getOath(player)!=BloodOath.MAGICIAN || !restoreMana(player,1)) player.heal(1.0F);
    }

    // ------------------------------------------------------------------
    // 印记品质读取与 Curios 槽扫描
    // ------------------------------------------------------------------

    private static int stampTier(Player player, Item item) {
        int best = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (stack.is(item)) {
                best = Math.max(best, tierOf(stack));
            }
        }
        for (ItemStack stack : player.getArmorSlots()) {
            if (stack.is(item)) {
                best = Math.max(best, tierOf(stack));
            }
        }
        if (player.getOffhandItem().is(item)) {
            best = Math.max(best, tierOf(player.getOffhandItem()));
        }
        for (ItemStack stack : curioStacks(player)) {
            if (stack.is(item)) {
                best = Math.max(best, tierOf(stack));
            }
        }
        return best;
    }

    private static int tierOf(ItemStack stack) {
        return WeaverStamp.read(stack).map(WeaverStamp::tier).orElse(0);
    }

    private static List<ItemStack> curioStacks(Player player) {
        List<ItemStack> result = new ArrayList<>();
        if (!ModList.get().isLoaded("curios")) {
            return result;
        }
        try {
            Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
            Object lazy = api.getMethod("getCuriosInventory", LivingEntity.class).invoke(null, player);
            if (!(lazy instanceof LazyOptional<?> optional) || !optional.isPresent()) {
                return result;
            }
            Object handler = optional.resolve().orElse(null);
            if (handler == null) {
                return result;
            }
            Class<?> handlerInterface = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
            Object equipped = handlerInterface.getMethod("getEquippedCurios").invoke(handler);
            if (equipped instanceof IItemHandler itemHandler) {
                for (int slot = 0; slot < itemHandler.getSlots(); slot++) {
                    ItemStack stack = itemHandler.getStackInSlot(slot);
                    if (!stack.isEmpty()) {
                        result.add(stack);
                    }
                }
            }
        } catch (Throwable ignored) {
            // 软依赖：Curios 不可用时只读背包/装备栏
        }
        return result;
    }
}
