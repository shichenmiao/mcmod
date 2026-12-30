package com.example.isekai_life.backpack;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.cooking.ChefStamp;
import com.example.isekai_life.curios.sins.CuriosLookup;
import com.example.isekai_life.inventory.BackpackMenu;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionModGate;
import com.example.isekai_life.registry.ModEffects;
import com.example.isekai_life.registry.ModItems;
import com.mojang.datafixers.util.Pair;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerXpEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * Task B4：六大生产副职业专属行囊被动机制集中处理器。
 *
 * <ul>
 *   <li><b>矿工（勘探工程包）</b>：矿物直收 + 矿瞳双倍磁吸 + 防爆（协同 {@link BackpackRuntimeHandler} / {@link ItemBackpack}）；</li>
 *   <li><b>炼药师（恒温炼金箱）</b>：同药效药剂 8 瓶叠放 + 随身药袋喝空/投空自动续杯 + 空瓶回收入箱；</li>
 *   <li><b>锻造师（匠魂军械匣）</b>：脱战每 5 秒消耗矿粉/金属锭自动保养匠魂或原版受损工具；</li>
 *   <li><b>厨师（恒鲜飨宴食盒）</b>：智能自动进食 + 【暴食·无尽饥饿】反噬前自动救援喂食 + 印记料理增益延长 20%；</li>
 *   <li><b>铭文师（秘法铭文匣）</b>：拾取经验球自动凝萃 30% 灵墨经验（最高 1395 点，死亡不随玩家清空）；</li>
 *   <li><b>编织工（星纬织造行囊）</b>：3 挂扣槽 + 随身魔源经纬自动蓄能并修补披风/箭袋耐久 + 织造原料直收。</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class BackpackProfessionHandler {

    private static final String GLUTTONY_TIMER_KEY = "isekai:gluttony_timer";
    private static final String GLUTTONY_BACKLASH_CD_KEY = "isekai:gluttony_backlash_cd";

    private BackpackProfessionHandler() {
    }

    public static boolean hasActivePack(Player player, BackpackKind expectedKind) {
        if (player == null || expectedKind == null) {
            return false;
        }
        ItemStack pack = ItemBackpack.equipped(player);
        if (pack.isEmpty() || BackpackData.kindOf(pack) != expectedKind) {
            return false;
        }
        return BackpackRules.isProfessionPassiveActive(expectedKind, ProfessionData.profession(player));
    }

    // ==================================================================
    // 1. 炼药师 · 恒温炼金箱：随身药袋自动续杯 + 空瓶回收入箱
    // ==================================================================

    /** 当随身药袋某槽位耗尽时，尝试从已装备的【恒温炼金箱】补 1 份完全同药效的药剂。 */
    public static ItemStack tryRefillPotionPouch(ServerPlayer player, ItemStack consumedSample) {
        if (!hasActivePack(player, BackpackKind.ALCHEMIST)
                || consumedSample == null
                || consumedSample.isEmpty()
                || player.containerMenu instanceof BackpackMenu) {
            return ItemStack.EMPTY;
        }
        ItemStack pack = ItemBackpack.equipped(player);
        ItemStack extracted = BackpackRuntimeHandler.extractMatchingFromPack(pack, consumedSample, 1);
        if (!extracted.isEmpty()) {
            player.displayClientMessage(
                    Component.translatable("isekai.backpack.msg.alchemist_refill", extracted.getHoverName()), true);
        }
        return extracted;
    }

    /** 药袋饮用后产生的空瓶优先回收到【恒温炼金箱】，塞不下再退回玩家背包。 */
    public static ItemStack recycleEmptyBottle(ServerPlayer player, ItemStack remainder) {
        if (remainder == null || remainder.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (!hasActivePack(player, BackpackKind.ALCHEMIST) || player.containerMenu instanceof BackpackMenu) {
            return remainder;
        }
        ItemStack pack = ItemBackpack.equipped(player);
        return BackpackData.insertIntoPack(pack, player, remainder);
    }

    // ==================================================================
    // 2. 铭文师 · 秘法铭文匣：灵墨储经验（拾取经验球分流 30%）
    // ==================================================================

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPickupXp(PlayerXpEvent.PickupXp event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator() || !player.isAlive()) {
            return;
        }
        if (!hasActivePack(player, BackpackKind.RUNESMITH) || player.containerMenu instanceof BackpackMenu) {
            return;
        }
        ExperienceOrb orb = event.getOrb();
        if (orb == null || orb.value <= 0) {
            return;
        }
        ItemStack pack = ItemBackpack.equipped(player);
        int current = BackpackData.storedXp(pack);
        int[] split = BackpackRules.splitRunesmithXp(orb.value, current);
        int toPack = split[0];
        if (toPack > 0) {
            BackpackData.setStoredXp(pack, current + toPack);
            orb.value = split[1];
        }
    }

    // ==================================================================
    // 3. 厨师 · 恒鲜飨宴食盒：手动食用印记料理 +20% 增益时长
    // ==================================================================

    @SubscribeEvent
    public static void onFinishEatStampedFood(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack eaten = event.getItem();
        if (eaten.isEmpty() || !eaten.isEdible() || !ChefStamp.has(eaten)) {
            return;
        }
        if (hasActivePack(player, BackpackKind.CHEF)) {
            applyChefStampBonusEffects(player, eaten);
        }
    }

    private static void applyChefStampBonusEffects(ServerPlayer player, ItemStack foodStack) {
        FoodProperties props = foodStack.getFoodProperties(player);
        if (props != null) {
            for (Pair<MobEffectInstance, Float> pair : props.getEffects()) {
                MobEffectInstance inst = pair.getFirst();
                if (inst != null && inst.getEffect().getCategory() == MobEffectCategory.BENEFICIAL) {
                    MobEffectInstance active = player.getEffect(inst.getEffect());
                    if (active != null && !active.isInfiniteDuration()) {
                        int extra = Math.max(0, BackpackRules.scaleChefStampDuration(inst.getDuration(), true) - inst.getDuration());
                        if (extra > 0) {
                            int boosted = Math.min(36000, active.getDuration() + extra);
                            player.addEffect(new MobEffectInstance(
                                    active.getEffect(), boosted, active.getAmplifier(),
                                    active.isAmbient(), active.isVisible(), active.showIcon()));
                        }
                    }
                }
            }
        }
        // 若玩家当前带有【盛宴】Buff 或刚由厨师印记触发盛宴，为其当前剩余盛宴时长补微量恒鲜保温（上限不超 36000 tick）
        ChefStamp.Stamp stamp = ChefStamp.read(foodStack);
        if (stamp != null) {
            if (stamp.hasSaturation()) {
                player.getFoodData().eat(1, 0.5F);
            }
            MobEffectInstance feast = player.getEffect(ModEffects.FEAST.get());
            if (feast != null && !feast.isInfiniteDuration() && feast.getDuration() < 36000) {
                int extra = Math.min(1200, Math.round(feast.getDuration() * 0.05F) + 200);
                player.addEffect(new MobEffectInstance(
                        ModEffects.FEAST.get(), Math.min(36000, feast.getDuration() + extra),
                        feast.getAmplifier(), feast.isAmbient(), feast.isVisible(), feast.showIcon()));
            }
        }
    }

    // ==================================================================
    // 4. 编织工 · 星纬织造行囊：纺织原料自动入包
    // ==================================================================

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onWeaverMaterialPickup(EntityItemPickupEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player)
                || player.isSpectator() || !player.isAlive()
                || player.containerMenu instanceof BackpackMenu) {
            return;
        }
        if (!hasActivePack(player, BackpackKind.WEAVER)) {
            return;
        }
        ItemStack ground = event.getItem().getItem();
        if (!isWeaverMaterial(ground)) {
            return;
        }
        ItemStack pack = ItemBackpack.equipped(player);
        int before = ground.getCount();
        ItemStack leftover = BackpackData.insertIntoPack(pack, player, ground);
        int absorbed = before - leftover.getCount();
        if (absorbed > 0) {
            player.take(event.getItem(), absorbed);
            player.level().playSound(null, player.blockPosition(),
                    SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F, 1.5F);
        }
        if (leftover.isEmpty()) {
            event.getItem().discard();
            event.setCanceled(true);
        } else if (absorbed > 0) {
            event.getItem().setItem(leftover);
        }
    }

    private static boolean isWeaverMaterial(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.is(Items.STRING)
                || stack.is(ItemTags.WOOL)
                || stack.is(ModItems.MAGE_THREAD.get())
                || stack.is(ModItems.ASTRAL_SILK.get())
                || stack.is(ModItems.SHADOW_WEAVE.get())) {
            return true;
        }
        var key = net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        return key != null && "ars_nouveau".equals(key.getNamespace())
                && key.getPath().contains("magebloom");
    }

    // ==================================================================
    // 5. 周期性被动调度（厨师智能膳养 / 锻造师战地保养 / 编织工魔源经纬）
    // ==================================================================

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) {
            return;
        }
        if (!player.isAlive() || player.isSpectator() || player.containerMenu instanceof BackpackMenu) {
            return;
        }
        ItemStack pack = ItemBackpack.equipped(player);
        BackpackKind kind = BackpackData.kindOf(pack);
        if (kind == null || !BackpackRules.isProfessionPassiveActive(kind, ProfessionData.profession(player))) {
            return;
        }

        if (kind == BackpackKind.CHEF && player.tickCount % 20 == 0) {
            tickChefAutoFeed(player, pack);
        } else if (kind == BackpackKind.FORGESMITH && player.tickCount % 100 == 0) {
            tickForgesmithMaintenance(player, pack);
        } else if (kind == BackpackKind.WEAVER && player.tickCount % 100 == 0) {
            tickWeaverSourceRepair(player, pack);
        }
    }

    private static void tickChefAutoFeed(ServerPlayer player, ItemStack pack) {
        CompoundTag pdata = player.getPersistentData();
        boolean wearingGluttony = CuriosLookup.isWearing(player, ModItems.ENDLESS_HUNGER.get());
        boolean gluttonyEmergency = wearingGluttony
                && pdata.getInt(GLUTTONY_TIMER_KEY) >= BackpackRules.GLUTTONY_SAFE_FEED_TICK;
        boolean normalHungry = player.getFoodData().getFoodLevel() < BackpackRules.CHEF_AUTO_FEED_HUNGER;

        if (!gluttonyEmergency && !normalHungry) {
            return;
        }

        NonNullList<ItemStack> main = BackpackData.readMain(pack);
        int chosenSlot = -1;
        int bestNutrition = gluttonyEmergency ? Integer.MAX_VALUE : -1;

        for (int i = 0; i < main.size(); i++) {
            ItemStack candidate = main.get(i);
            if (candidate.isEmpty() || !candidate.isEdible()) {
                continue;
            }
            FoodProperties props = candidate.getFoodProperties(player);
            if (props == null) {
                continue;
            }
            // 不自动喂食带负面效果的食物（除非佩戴无尽饥饿免疫腐肉/蜘蛛眼负面）
            if (!wearingGluttony && hasHarmfulFoodEffect(props)) {
                continue;
            }
            int nutrition = props.getNutrition();
            if (gluttonyEmergency) {
                // 反噬救援优先挑最便宜的小食物重置计时器，不浪费大餐
                if (nutrition < bestNutrition) {
                    bestNutrition = nutrition;
                    chosenSlot = i;
                }
            } else {
                if (nutrition > bestNutrition) {
                    bestNutrition = nutrition;
                    chosenSlot = i;
                }
            }
        }

        if (chosenSlot < 0) {
            return;
        }

        ItemStack slotStack = main.get(chosenSlot);
        ItemStack singleFood = slotStack.copy();
        singleFood.setCount(1);
        boolean hadStamp = ChefStamp.has(singleFood);

        slotStack.shrink(1);
        if (slotStack.isEmpty()) {
            main.set(chosenSlot, ItemStack.EMPTY);
        }

        // 执行进食（注意：player.eat 会减少传入 stack 的数量并恢复饱食度/药效）
        int preFood = player.getFoodData().getFoodLevel();
        FoodProperties props = singleFood.getFoodProperties(player);
        player.eat(player.level(), singleFood.copy());

        // 若料理有碗等容器返还物（如蘑菇煲 -> 碗），回收到食盒或背包
        Item craftingRemaining = singleFood.getItem().getCraftingRemainingItem();
        if (craftingRemaining == null && singleFood.getItem() instanceof net.minecraft.world.item.BowlFoodItem) {
            craftingRemaining = Items.BOWL;
        }
        if (craftingRemaining != null) {
            ItemStack bowl = new ItemStack(craftingRemaining);
            BackpackData.writeMain(pack, main);
            ItemStack left = BackpackData.insertIntoPack(pack, player, bowl);
            if (!left.isEmpty()) {
                player.getInventory().placeItemBackInInventory(left);
            }
        } else {
            BackpackData.writeMain(pack, main);
        }

        if (hadStamp) {
            applyChefStampBonusEffects(player, singleFood);
        }

        if (wearingGluttony) {
            pdata.putInt(GLUTTONY_TIMER_KEY, 0);
            pdata.putInt(GLUTTONY_BACKLASH_CD_KEY, 0);
            if (preFood >= 20 && props != null && props.getNutrition() > 0) {
                player.heal(props.getNutrition() * 0.5F);
            }
        }
        player.level().playSound(null, player.blockPosition(),
                SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.7F, 1.0F);
        player.displayClientMessage(Component.translatable("isekai.backpack.msg.chef_fed"), true);
    }

    private static boolean hasHarmfulFoodEffect(FoodProperties props) {
        for (Pair<MobEffectInstance, Float> pair : props.getEffects()) {
            MobEffectInstance inst = pair.getFirst();
            if (inst != null && inst.getEffect().getCategory() == MobEffectCategory.HARMFUL) {
                return true;
            }
        }
        return false;
    }

    private static void tickForgesmithMaintenance(ServerPlayer player, ItemStack pack) {
        if (!BackpackCharmHandler.isOutOfCombat(player)) {
            return;
        }
        boolean hasTinker = ProfessionModGate.isLoaded("tconstruct");
        List<ItemStack> candidates = new ArrayList<>(6);
        candidates.add(player.getMainHandItem());
        candidates.add(player.getOffhandItem());
        candidates.addAll(player.getInventory().armor);

        ItemStack targetTool = ItemStack.EMPTY;
        boolean isTinker = false;
        for (ItemStack gear : candidates) {
            if (gear.isEmpty()) {
                continue;
            }
            if (hasTinker && com.example.isekai_life.compat.BackpackTinkerCompat.isDamagedTinkerTool(gear)) {
                targetTool = gear;
                isTinker = true;
                break;
            }
            if (gear.isDamageableItem() && gear.isDamaged()) {
                targetTool = gear;
                break;
            }
        }
        if (targetTool.isEmpty()) {
            return;
        }

        NonNullList<ItemStack> main = BackpackData.readMain(pack);
        int repairSlot = -1;
        int repairAmount = 0;
        for (int i = 0; i < main.size(); i++) {
            ItemStack mat = main.get(i);
            if (mat.isEmpty()) {
                continue;
            }
            if (mat.is(ModItems.GROUND_MINERAL_POWDER.get())) {
                repairSlot = i;
                repairAmount = BackpackRules.FORGESMITH_POWDER_REPAIR;
                break;
            }
            if (mat.is(Items.IRON_INGOT) || mat.is(ModItems.FORGE_STEEL_INGOT.get())) {
                repairSlot = i;
                repairAmount = BackpackRules.FORGESMITH_INGOT_REPAIR;
                break;
            }
        }
        if (repairSlot < 0) {
            return;
        }

        boolean repaired;
        if (isTinker) {
            repaired = com.example.isekai_life.compat.BackpackTinkerCompat.repairTinkerTool(targetTool, repairAmount);
        } else {
            targetTool.setDamageValue(Math.max(0, targetTool.getDamageValue() - repairAmount));
            repaired = true;
        }

        if (repaired) {
            ItemStack mat = main.get(repairSlot);
            mat.shrink(1);
            if (mat.isEmpty()) {
                main.set(repairSlot, ItemStack.EMPTY);
            }
            BackpackData.writeMain(pack, main);
            player.level().playSound(null, player.blockPosition(),
                    SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.25F, 1.5F);
        }
    }

    private static void tickWeaverSourceRepair(ServerPlayer player, ItemStack pack) {
        int buffer = BackpackData.sourceBuffer(pack);

        // 1. 缓冲区未满时自动从附近魔源罐或包内青金石蓄能
        if (buffer <= BackpackRules.MAX_WEAVER_SOURCE_BUFFER - 50) {
            if (ProfessionModGate.hasArsNouveau()
                    && com.example.isekai_life.compat.LoomSource.draw(player.level(), player.blockPosition(), 50)) {
                buffer = Math.min(BackpackRules.MAX_WEAVER_SOURCE_BUFFER, buffer + 50);
            } else {
                NonNullList<ItemStack> main = BackpackData.readMain(pack);
                for (int i = 0; i < main.size(); i++) {
                    ItemStack s = main.get(i);
                    if (s.is(Items.LAPIS_LAZULI)) {
                        s.shrink(1);
                        if (s.isEmpty()) {
                            main.set(i, ItemStack.EMPTY);
                        }
                        BackpackData.writeMain(pack, main);
                        buffer = Math.min(BackpackRules.MAX_WEAVER_SOURCE_BUFFER, buffer + 50);
                        break;
                    }
                }
            }
        }

        // 2. 自动修补身上穿戴的编织工披风 / 疾风箭袋耐久
        Item[] weaverCurios = {
                ModItems.SHADOW_CLOAK.get(),
                ModItems.ASTRAL_CLOAK.get(),
                ModItems.HEAVY_BATTLE_CLOAK.get(),
                ModItems.GALE_QUIVER.get()
        };
        for (Item item : weaverCurios) {
            if (buffer < BackpackRules.WEAVER_REPAIR_COST) {
                break;
            }
            ItemStack curio = CuriosLookup.worn(player, item);
            if (!curio.isEmpty() && curio.isDamaged()) {
                curio.setDamageValue(Math.max(0, curio.getDamageValue() - BackpackRules.WEAVER_REPAIR_AMOUNT));
                buffer -= BackpackRules.WEAVER_REPAIR_COST;
            }
        }

        BackpackData.setSourceBuffer(pack, buffer);
    }
}
