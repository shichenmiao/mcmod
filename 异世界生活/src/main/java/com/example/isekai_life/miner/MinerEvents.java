package com.example.isekai_life.miner;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.profession.MinerTalentRules;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionTalentData;
import com.example.isekai_life.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.Set;

/**
 * 矿工跨职业联动：矿石放置永久登记（防刷级）、矿工挖矿经验与矿工上游材料掉落。
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MinerEvents {

    private static final String DATA_NAME = "isekai_life_player_placed_ores";
    private static final String TAG_PLACED = "placed";

    private MinerEvents() {
    }

    /** 记录玩家手动放置过的矿石坐标，挖掉时只清标记，不给经验与副产物。 */
    public static final class PlayerPlacedSavedData extends SavedData {
        private final Set<Long> placed = new HashSet<>();

        private PlayerPlacedSavedData() {
        }

        private PlayerPlacedSavedData(CompoundTag tag) {
            long[] values = tag.getLongArray(TAG_PLACED);
            for (long value : values) {
                placed.add(value);
            }
        }

        public static PlayerPlacedSavedData load(CompoundTag tag) {
            return new PlayerPlacedSavedData(tag);
        }

        public static PlayerPlacedSavedData get(ServerLevel level) {
            return level.getServer().overworld().getDataStorage()
                    .computeIfAbsent(PlayerPlacedSavedData::load, PlayerPlacedSavedData::new, DATA_NAME);
        }

        public boolean isPlaced(BlockPos pos) {
            return placed.contains(pos.asLong());
        }

        public void mark(BlockPos pos) {
            if (placed.add(pos.asLong())) {
                setDirty();
            }
        }

        public void unmark(BlockPos pos) {
            if (placed.remove(pos.asLong())) {
                setDirty();
            }
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            tag.putLongArray(TAG_PLACED, placed.stream().mapToLong(Long::longValue).toArray());
            return tag;
        }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!isOre(event.getPlacedBlock())) {
            return;
        }
        PlayerPlacedSavedData.get(player.serverLevel()).mark(event.getPos());
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        BlockState state = event.getState();
        if (!isOre(state)) {
            return;
        }
        PlayerPlacedSavedData data = PlayerPlacedSavedData.get(player.serverLevel());
        if (data.isPlaced(event.getPos())) {
            data.unmark(event.getPos());
            return;
        }
        if (player.isCreative() || !ProfessionData.has(player, Profession.MINER)) {
            return;
        }
        Set<String> learned = ProfessionTalentData.learned(player);
        ProfessionData.addXp(player, oreXp(state));
        maybeDropByproduct(player, learned);
    }

    private static boolean isOre(BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (id == null) {
            return false;
        }
        String path = id.getPath();
        return state.is(Tags.Blocks.ORES) || path.contains("_ore") || path.equals("ancient_debris");
    }

    private static int oreXp(BlockState state) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        String path = id == null ? "" : id.getPath();
        if (path.contains("ancient_debris")) {
            return 25;
        }
        if (path.contains("emerald")) {
            return 22;
        }
        if (path.contains("diamond")) {
            return 20;
        }
        if (path.contains("redstone")) {
            return 14;
        }
        if (path.contains("lapis")) {
            return 12;
        }
        if (path.contains("gold")) {
            return 12;
        }
        if (path.contains("iron")) {
            return 10;
        }
        if (path.contains("copper")) {
            return 8;
        }
        if (path.contains("quartz")) {
            return 8;
        }
        if (path.contains("coal")) {
            return 6;
        }
        return 8;
    }

    private static void maybeDropByproduct(ServerPlayer player, Set<String> learned) {
        boolean byproductSense = MinerTalentRules.hasByproductSense(learned);
        boolean gemAppraisal = MinerTalentRules.hasGemAppraisal(learned);
        double chance = 0.15D + MinerTalentRules.byproductChance(learned) + (gemAppraisal ? 0.10D : 0.0D);
        if (player.getRandom().nextDouble() >= chance) {
            return;
        }
        int roll = player.getRandom().nextInt(100);
        int gemWeight = gemAppraisal ? 25 : 15;
        ItemStack drop;
        if (roll < gemWeight) {
            String quality = uncutGemQuality(player, gemAppraisal);
            drop = ItemUncutGemBlank.create(quality, "");
        } else if (roll < gemWeight + 15) {
            drop = new ItemStack(ModItems.QUENCHING_ORE_MARROW.get());
        } else if (roll < gemWeight + 40) {
            drop = new ItemStack(ModItems.LEYLINE_MINERAL_SALT.get());
        } else {
            drop = new ItemStack(ModItems.GROUND_MINERAL_POWDER.get());
        }
        // T1_BYPRODUCT_SENSE 提升掉率（体现在 byproductChance 上）；额外再给一份矿粉时也不破坏原掉率。
        if (byproductSense && drop.is(ModItems.GROUND_MINERAL_POWDER.get()) && player.getRandom().nextInt(4) == 0) {
            drop.grow(1);
        }
        player.getInventory().placeItemBackInInventory(drop);
    }

    private static String uncutGemQuality(ServerPlayer player, boolean gemAppraisal) {
        int roll = player.getRandom().nextInt(100);
        if (gemAppraisal) {
            if (roll < 20) {
                return ItemUncutGemBlank.QUALITY_FLAWLESS;
            }
            if (roll < 70) {
                return ItemUncutGemBlank.QUALITY_FINE;
            }
            return ItemUncutGemBlank.QUALITY_COMMON;
        }
        return roll < 25 ? ItemUncutGemBlank.QUALITY_FINE : ItemUncutGemBlank.QUALITY_COMMON;
    }
}
