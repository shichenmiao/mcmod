package com.example.isekai_life.backpack;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.inventory.BackpackMenu;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArrowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.ArrowLooseEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Task B2：行囊通用功能插件运行时处理器（磁吸 / 过滤拾取 / 自动补给 / 虚空溢出），
 * 并协同处理招财黑猫铃货币入账与矿工勘探工程包矿物直收。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BackpackRuntimeHandler {

    private static final String MINER_SIGHT_KEY = "isekai:sight_until";

    private record PendingRefill(InteractionHand hand, ItemStack template, long gameTime) {
    }

    private static final Map<UUID, PendingRefill> PENDING_REFILLS = new HashMap<>();
    private static final Map<UUID, Boolean> PENDING_ARROW_REFILL = new HashMap<>();

    private BackpackRuntimeHandler() {
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        PENDING_REFILLS.remove(id);
        PENDING_ARROW_REFILL.remove(id);
    }

    // ------------------------------------------------------------------
    // 1. 磁吸插件 + 待处理自动补给结算（每 tick / 每 10 tick）
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        // 打开行囊界面期间暂停后台自动改包，避免与正在编辑的容器缓存产生覆盖冲突
        if (player.containerMenu instanceof BackpackMenu) {
            return;
        }

        ItemStack pack = ItemBackpack.equipped(player);
        if (pack.isEmpty()) {
            PENDING_REFILLS.remove(player.getUUID());
            PENDING_ARROW_REFILL.remove(player.getUUID());
            return;
        }

        processPendingRefills(player, pack);

        if (player.tickCount % 10 == 0) {
            tickMagnet(player, pack);
        }
    }

    private static void tickMagnet(ServerPlayer player, ItemStack pack) {
        BackpackKind kind = BackpackData.kindOf(pack);
        if (kind == null) {
            return;
        }
        boolean profActive = BackpackRules.isProfessionPassiveActive(kind, ProfessionData.profession(player));
        boolean hasMagnet = BackpackData.hasPlugin(pack, BackpackPluginType.MAGNET);
        boolean sightActive = player.getPersistentData().getLong(MINER_SIGHT_KEY) > player.level().getGameTime();
        double radius = BackpackRules.effectiveMagnetRadius(
                kind, profActive, hasMagnet, player.isShiftKeyDown(), sightActive);
        if (radius <= 0.0D) {
            return;
        }

        boolean minerSightOnly = !hasMagnet && kind == BackpackKind.MINER && profActive && sightActive;
        List<ItemEntity> drops = player.level().getEntitiesOfClass(
                ItemEntity.class,
                player.getBoundingBox().inflate(radius),
                drop -> drop.isAlive() && !drop.hasPickUpDelay() && !drop.getItem().isEmpty()
                        && (!minerSightOnly || isMinerAutoCollectTarget(drop.getItem()))
        );
        Vec3 target = player.position().add(0.0D, 0.5D, 0.0D);
        for (ItemEntity drop : drops) {
            if (drop.distanceToSqr(player) > radius * radius) {
                continue;
            }
            Vec3 pull = target.subtract(drop.position());
            double len = pull.length();
            if (len > 0.15D) {
                Vec3 step = pull.scale(Math.min(0.45D, 0.25D / len + 0.12D));
                drop.setDeltaMovement(drop.getDeltaMovement().scale(0.4D).add(step));
                drop.hurtMarked = true;
            }
        }
    }

    // ------------------------------------------------------------------
    // 2. 拾取拦截：招财黑猫铃硬币入钱包 + 矿工包矿物直收 + 过滤插件 + 虚空溢出
    // ------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onItemPickup(EntityItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (player.containerMenu instanceof BackpackMenu) {
            return;
        }
        ItemEntity itemEntity = event.getItem();
        ItemStack groundStack = itemEntity.getItem();
        if (groundStack.isEmpty()) {
            return;
        }

        // (A) 【招财黑猫铃】：拾取货币直接折算进公会钱包
        if (groundStack.getItem() instanceof IsekaiCurrency coin
                && !groundStack.is(ModItems.STARTER.get())
                && BackpackCharmHandler.isActive(player, BackpackCharmType.LUCKY_CAT_BELL)) {
            long totalCopper = (long) coin.value * groundStack.getCount();
            if (totalCopper > 0) {
                try {
                    IsekaiCurrency.change(player, totalCopper);
                    player.take(itemEntity, groundStack.getCount());
                    itemEntity.discard();
                    player.level().playSound(null, player.blockPosition(),
                            SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.35F, 1.6F);
                    event.setCanceled(true);
                    return;
                } catch (RuntimeException ignored) {
                    // 钱包溢出异常时退回普通拾取，不吞玩家硬币
                }
            }
        }

        ItemStack pack = ItemBackpack.equipped(player);
        BackpackKind kind = BackpackData.kindOf(pack);
        if (kind == null || BackpackData.isForbiddenInMain(groundStack)) {
            return;
        }

        boolean profActive = BackpackRules.isProfessionPassiveActive(kind, ProfessionData.profession(player));
        boolean shouldIntercept = false;

        // (B) 矿工【勘探工程包】专属被动：无需过滤插件，天然矿物与伴生矿材优先入包
        if (kind == BackpackKind.MINER && profActive && isMinerAutoCollectTarget(groundStack)) {
            shouldIntercept = true;
        }

        // (C) 通用【过滤拾取插件】
        if (!shouldIntercept && BackpackData.hasPlugin(pack, BackpackPluginType.FILTER)) {
            int mode = BackpackData.filterMode(pack);
            if (mode == BackpackRules.FILTER_MATCH_EXISTING) {
                shouldIntercept = BackpackData.containsSameItem(pack, groundStack);
            } else if (mode == BackpackRules.FILTER_ORES_AND_MATERIALS) {
                shouldIntercept = isOreOrProductionMaterial(groundStack);
            }
        }

        if (!shouldIntercept) {
            // 即便没装过滤插件，若装了虚空溢出插件且包内已有满格同类普通杂物，也执行溢出清理吗？
            // 仅在玩家开启了自动入包（mode != DISABLED）且命中虚空条件时触发，防止误吞贵重物品
            if (BackpackData.filterMode(pack) != BackpackRules.FILTER_DISABLED
                    && BackpackData.shouldVoidOverflow(pack, player, groundStack)) {
                player.take(itemEntity, groundStack.getCount());
                itemEntity.discard();
                event.setCanceled(true);
            }
            return;
        }

        int before = groundStack.getCount();
        ItemStack leftover = BackpackData.insertIntoPack(pack, player, groundStack);
        if (!leftover.isEmpty() && BackpackData.shouldVoidOverflow(pack, player, leftover)) {
            leftover = ItemStack.EMPTY;
        }

        int absorbed = before - leftover.getCount();
        if (absorbed > 0) {
            player.take(itemEntity, absorbed);
            player.level().playSound(null, player.blockPosition(),
                    SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F,
                    ((player.getRandom().nextFloat() - player.getRandom().nextFloat()) * 0.7F + 1.0F) * 2.0F);
        }
        if (leftover.isEmpty()) {
            itemEntity.discard();
            event.setCanceled(true);
        } else if (absorbed > 0) {
            itemEntity.setItem(leftover);
        }
    }

    public static boolean isMinerAutoCollectTarget(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        return stack.is(Tags.Items.ORES)
                || stack.is(Tags.Items.RAW_MATERIALS)
                || stack.is(Tags.Items.GEMS)
                || stack.is(Tags.Items.DUSTS)
                || stack.is(Tags.Items.COBBLESTONE)
                || stack.is(ModItems.UNCUT_GEM_BLANK.get())
                || stack.is(ModItems.GROUND_MINERAL_POWDER.get())
                || stack.is(ModItems.QUENCHING_ORE_MARROW.get())
                || stack.is(ModItems.LEYLINE_MINERAL_SALT.get());
    }

    public static boolean isOreOrProductionMaterial(ItemStack stack) {
        if (isMinerAutoCollectTarget(stack) || BackpackData.isMetalOrOre(stack)) {
            return true;
        }
        return stack.is(ItemTags.LOGS)
                || stack.is(Tags.Items.CROPS)
                || stack.is(Tags.Items.SEEDS)
                || stack.is(Tags.Items.LEATHER)
                || stack.is(Tags.Items.STRING)
                || stack.is(ModItems.MAGE_THREAD.get())
                || stack.is(ModItems.ASTRAL_SILK.get())
                || stack.is(ModItems.SHADOW_WEAVE.get())
                || stack.is(ModItems.RUNE_GEM.get())
                || stack.is(ModItems.MONSTER_GLAND.get())
                || stack.is(ModItems.CONCENTRATED_STABILIZER.get());
    }

    // ------------------------------------------------------------------
    // 3. 自动补给插件（主手方块/火把耗尽、食物吃完、箭矢补给）
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative()) {
            return;
        }
        ItemStack held = player.getItemInHand(event.getHand());
        if (held.getCount() == 1 && held.getMaxStackSize() > 1) {
            ItemStack pack = ItemBackpack.equipped(player);
            if (!pack.isEmpty() && BackpackData.hasPlugin(pack, BackpackPluginType.REFILL)) {
                ItemStack template = held.copy();
                template.setCount(1);
                PENDING_REFILLS.put(player.getUUID(),
                        new PendingRefill(event.getHand(), template, player.level().getGameTime()));
            }
        }
    }

    @SubscribeEvent
    public static void onFinishUseItem(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative()) {
            return;
        }
        ItemStack used = event.getItem();
        ItemStack result = event.getResultStack();
        if (!used.isEmpty() && used.getMaxStackSize() > 1 && result.isEmpty()) {
            ItemStack pack = ItemBackpack.equipped(player);
            if (!pack.isEmpty() && BackpackData.hasPlugin(pack, BackpackPluginType.REFILL)) {
                InteractionHand hand = player.getUsedItemHand();
                ItemStack template = used.copy();
                template.setCount(1);
                PENDING_REFILLS.put(player.getUUID(),
                        new PendingRefill(hand, template, player.level().getGameTime()));
            }
        }
    }

    @SubscribeEvent
    public static void onArrowLoose(ArrowLooseEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isCreative()) {
            return;
        }
        ItemStack pack = ItemBackpack.equipped(player);
        if (!pack.isEmpty() && BackpackData.hasPlugin(pack, BackpackPluginType.REFILL)) {
            PENDING_ARROW_REFILL.put(player.getUUID(), Boolean.TRUE);
        }
    }

    private static void processPendingRefills(ServerPlayer player, ItemStack pack) {
        PendingRefill pending = PENDING_REFILLS.remove(player.getUUID());
        if (pending != null && player.level().getGameTime() - pending.gameTime() <= 2) {
            if (player.getItemInHand(pending.hand()).isEmpty()
                    && BackpackData.hasPlugin(pack, BackpackPluginType.REFILL)) {
                ItemStack extracted = extractMatchingFromPack(pack, pending.template(),
                        pending.template().getMaxStackSize());
                if (!extracted.isEmpty()) {
                    player.setItemInHand(pending.hand(), extracted);
                    player.displayClientMessage(Component.translatable(
                            "isekai.backpack.msg.refilled", extracted.getHoverName()), true);
                }
            }
        }

        if (Boolean.TRUE.equals(PENDING_ARROW_REFILL.remove(player.getUUID()))
                && BackpackData.hasPlugin(pack, BackpackPluginType.REFILL)) {
            boolean hasArrowsInInv = false;
            for (ItemStack s : player.getInventory().items) {
                if (!s.isEmpty() && s.getItem() instanceof ArrowItem) {
                    hasArrowsInInv = true;
                    break;
                }
            }
            if (!hasArrowsInInv && !(player.getOffhandItem().getItem() instanceof ArrowItem)) {
                ItemStack arrows = extractFirstArrowFromPack(pack, 64);
                if (!arrows.isEmpty()) {
                    player.getInventory().placeItemBackInInventory(arrows);
                    player.displayClientMessage(Component.translatable(
                            "isekai.backpack.msg.refilled", arrows.getHoverName()), true);
                }
            }
        }
    }

    public static ItemStack extractMatchingFromPack(ItemStack pack, ItemStack template, int maxToExtract) {
        NonNullList<ItemStack> main = BackpackData.readMain(pack);
        ItemStack collected = ItemStack.EMPTY;
        boolean changed = false;

        for (int i = 0; i < main.size(); i++) {
            ItemStack cur = main.get(i);
            if (cur.isEmpty() || !ItemStack.isSameItemSameTags(cur, template)) {
                continue;
            }
            int limit = Math.min(maxToExtract, template.getMaxStackSize());
            int need = collected.isEmpty() ? limit : (limit - collected.getCount());
            if (need <= 0) {
                break;
            }
            int take = Math.min(need, cur.getCount());
            if (collected.isEmpty()) {
                collected = cur.copy();
                collected.setCount(take);
            } else {
                collected.grow(take);
            }
            cur.shrink(take);
            if (cur.isEmpty()) {
                main.set(i, ItemStack.EMPTY);
            }
            changed = true;
            if (collected.getCount() >= limit) {
                break;
            }
        }

        if (changed) {
            BackpackData.writeMain(pack, main);
        }
        return collected;
    }

    private static ItemStack extractFirstArrowFromPack(ItemStack pack, int maxToExtract) {
        NonNullList<ItemStack> main = BackpackData.readMain(pack);
        for (ItemStack cur : main) {
            if (!cur.isEmpty() && cur.getItem() instanceof ArrowItem) {
                ItemStack sample = cur.copy();
                sample.setCount(1);
                return extractMatchingFromPack(pack, sample, maxToExtract);
            }
        }
        return ItemStack.EMPTY;
    }
}
