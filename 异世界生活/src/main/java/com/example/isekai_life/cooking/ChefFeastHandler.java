package com.example.isekai_life.cooking;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.profession.ChefRules;
import com.example.isekai_life.profession.ChefTalent;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionTalentData;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 厨师副职业的事件入口：烹饪/熔炼打印记、放置登记宴席、右键记 eater、
 * 下一 tick 检查光盘结算、破坏只清记录不触发 Buff、进食补饱和度。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ChefFeastHandler {

    /** 宴席方块标签：蛋糕 + 森罗物语的盛宴（未装时可选）。 */
    public static final TagKey<Block> FEAST_FOODS =
            BlockTags.create(new ResourceLocation(IsekaiLife.MOD_ID, "feast_foods"));

    private static final int BASE_COOK_XP = 12;

    /** 待检查是否光盘的右键记录（仅服务端主线程读写）。 */
    private record PendingCheck(ResourceKey<Level> dimension, BlockPos pos, UUID player) {
    }

    private static final List<PendingCheck> PENDING = new ArrayList<>();

    private ChefFeastHandler() {
    }

    /** 厨师等级 1~9 映射盛宴等级 1~4。 */
    public static int feastLevelFor(int chefLevel) {
        int lv = Math.max(1, Math.min(9, chefLevel));
        return Math.min(4, Math.max(1, (lv + 1) / 2));
    }

    // ------------------------------------------------------------------
    // 制作 / 熔炼：打印记、发经验、备餐省料
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onCrafted(PlayerEvent.ItemCraftedEvent event) {
        handleProduced(event.getEntity(), event.getCrafting());
    }

    @SubscribeEvent
    public static void onSmelted(PlayerEvent.ItemSmeltedEvent event) {
        handleProduced(event.getEntity(), event.getSmelting());
    }

    private static void handleProduced(Player player, ItemStack result) {
        if (!(player instanceof ServerPlayer sp) || result == null || result.isEmpty()) {
            return;
        }
        if (!ProfessionData.has(sp, Profession.CHEF)) {
            return;
        }
        if (!isFeastFood(result)) {
            return;
        }
        Set<String> talents = ProfessionTalentData.learned(sp);
        int chefLevel = ProfessionData.level(sp);
        int feastLevel = feastLevelFor(chefLevel);
        boolean hasSaturation = ChefRules.grantsSaturation(talents);
        ChefStamp.write(result, sp, chefLevel, feastLevel, hasSaturation);

        int gain = Math.max(1, (int) Math.round(BASE_COOK_XP * ChefRules.xpMultiplier(talents)));
        int levels = ProfessionData.addXp(sp, gain);
        if (levels > 0) {
            sp.displayClientMessage(Component.literal("厨师等级提升：Lv." + ProfessionData.level(sp)), false);
        }

        if (talents.contains(ChefTalent.PREP_SAVING.id()) && sp.getRandom().nextFloat() < 0.25F) {
            ItemStack extra = result.copy();
            extra.setCount(1);
            if (!sp.getInventory().add(extra)) {
                sp.drop(extra, false);
            }
        }
    }

    /** 可食用，或其对应方块属于宴席标签（例如蛋糕）。 */
    private static boolean isFeastFood(ItemStack stack) {
        if (stack.isEdible()) {
            return true;
        }
        Block block = Block.byItem(stack.getItem());
        return block != null && block.defaultBlockState().is(FEAST_FOODS);
    }

    // ------------------------------------------------------------------
    // tooltip
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent event) {
        ChefStamp.appendTooltip(event.getItemStack(), event.getToolTip());
    }

    // ------------------------------------------------------------------
    // 放置宴席：把带 ChefStamp 的方块登记成宴席
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer placer)) {
            return;
        }
        BlockState state = event.getPlacedBlock();
        if (!state.is(FEAST_FOODS)) {
            return;
        }
        ItemStack held = findStamped(placer);
        if (held == null) {
            return;
        }
        ChefStamp.Stamp stamp = ChefStamp.read(held);
        if (stamp == null) {
            return;
        }
        Set<String> talents = ProfessionTalentData.learned(placer);
        boolean sameChef = placer.getUUID().equals(stamp.chefUuid())
                && ProfessionData.has(placer, Profession.CHEF);
        boolean slowBraise = sameChef && talents.contains(ChefTalent.SLOW_BRAISE.id());
        boolean grandFeast = sameChef && talents.contains(ChefTalent.GRAND_FEAST.id());
        ChefFeastSavedData.FeastEntry entry = new ChefFeastSavedData.FeastEntry(
                stamp.chefUuid(), stamp.chefName(), stamp.chefLevel(), stamp.feastLevel(),
                grandFeast, slowBraise, new HashSet<>());
        ChefFeastSavedData.get(placer.serverLevel()).putFeast(event.getPos(), entry);
    }

    private static ItemStack findStamped(ServerPlayer player) {
        if (ChefStamp.has(player.getMainHandItem())) {
            return player.getMainHandItem();
        }
        if (ChefStamp.has(player.getOffhandItem())) {
            return player.getOffhandItem();
        }
        return null;
    }

    // ------------------------------------------------------------------
    // 右键：记 eater + 排入下一 tick 的光盘检查
    // ------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRightClick(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        BlockPos pos = event.getPos().immutable();
        ChefFeastSavedData data = ChefFeastSavedData.get(level);
        if (data.getFeast(pos) == null) {
            return;
        }
        data.recordEater(pos, player.getUUID());
        PENDING.add(new PendingCheck(level.dimension(), pos, player.getUUID()));
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || PENDING.isEmpty()) {
            return;
        }
        MinecraftServer server = event.getServer();
        List<PendingCheck> checks = new ArrayList<>(PENDING);
        PENDING.clear();
        for (PendingCheck check : checks) {
            ServerLevel level = server.getLevel(check.dimension());
            if (level == null) {
                continue;
            }
            BlockState state = level.getBlockState(check.pos());
            if (!isFinished(state)) {
                continue;
            }
            ChefFeastSavedData data = ChefFeastSavedData.get(level);
            ChefFeastSavedData.FeastEntry entry = data.getFeast(check.pos());
            if (entry == null) {
                continue;
            }
            ServerPlayer finisher = server.getPlayerList().getPlayer(check.player());
            FeastEffectHandler.applyFeastSettlement(level, check.pos(), entry, finisher);
            data.removeFeast(check.pos());
        }
    }

    private static boolean isFinished(BlockState state) {
        if (state.isAir()) {
            return true;
        }
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (id == null) {
            return false;
        }
        String path = id.getPath();
        return path.contains("empty") || path.contains("plate") || path.contains("bowl");
    }

    // ------------------------------------------------------------------
    // 破坏：只清记录，绝不触发 Buff
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            ChefFeastSavedData.get(level).removeFeast(event.getPos());
        }
    }

    // ------------------------------------------------------------------
    // 进食结束：带印记且 hasSaturation 的食物额外恢复 2.0f 饱和度
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onItemUseFinish(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ChefStamp.Stamp stamp = ChefStamp.read(event.getItem());
        if (stamp == null || !stamp.hasSaturation()) {
            return;
        }
        FoodData food = player.getFoodData();
        food.setSaturation(food.getSaturationLevel() + 2.0F);
    }
}
