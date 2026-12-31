package com.example.isekai_life.guild.mainline;

import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineObjective;
import com.example.isekai_life.guild.mainline.MainlineModels.ObjectiveType;
import com.example.isekai_life.guild.mainline.MainlineProgressService.PendingObjective;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

/**
 * 主线目标的事件驱动追踪器。
 *
 * <p>击杀、挖掘、合成与维度切换由事件即时推进；背包收集、公会状态与探索目标
 * 在玩家 tick 中按错峰节流批量刷新。旧任务系统仍通过
 * {@link MainlineProgressService} 的同一份进度存档读写，不直接操作 NBT。</p>
 */
@Mod.EventBusSubscriber(modid = "isekai_life")
public final class MainlineEventTracker {

    private static final String RANKS = "FEDCBAS";
    private static final double EXPLORE_DISTANCE_SQR = 8.0 * 8.0;

    /** 仅缓存服务端线程写入的最近一次探索检查坐标，玩家登出时清理。 */
    private static final Map<UUID, LastPos> LAST_POS = new ConcurrentHashMap<>();

    private MainlineEventTracker() {
    }

    private record LastPos(
            ResourceKey<Level> dimension,
            int chunkX,
            int chunkZ,
            double x,
            double y,
            double z) {
    }

    // ------------------------------------------------------------------
    // 即时事件
    // ------------------------------------------------------------------

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getSource().getEntity() instanceof ServerPlayer p)) {
            return;
        }
        ResourceLocation entityId = ForgeRegistries.ENTITY_TYPES.getKey(event.getEntity().getType());
        if (entityId == null) {
            return;
        }
        MainlineProgressService.advanceObjective(
                p, ObjectiveType.KILL, entityId.toString(), 1, null);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer p)
                || p.isCreative()
                || !p.hasCorrectToolForDrops(event.getState())) {
            return;
        }
        ResourceLocation blockId = ForgeRegistries.BLOCKS.getKey(
                event.getState().getBlock());
        if (blockId == null) {
            return;
        }
        int y = event.getPos().getY();
        int silkTouch = EnchantmentHelper.getItemEnchantmentLevel(
                Enchantments.SILK_TOUCH, p.getMainHandItem());
        MainlineProgressService.advanceObjective(
                p,
                ObjectiveType.MINE,
                blockId.toString(),
                1,
                objective -> (objective.minY() == null || y >= objective.minY())
                        && (objective.maxY() == null || y <= objective.maxY())
                        && (!objective.requireNoSilkTouch() || silkTouch == 0));
    }

    @SubscribeEvent
    public static void onItemCrafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        ItemStack crafted = event.getCrafting();
        if (crafted == null || crafted.isEmpty()) {
            return;
        }
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(crafted.getItem());
        if (itemId == null) {
            return;
        }
        MainlineProgressService.advanceObjective(
                p, ObjectiveType.CRAFT, itemId.toString(), crafted.getCount(), null);
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) {
            return;
        }
        String dimensionId = event.getTo().location().toString();
        MainlineProgressService.setObjectiveProgress(
                p, ObjectiveType.DIMENSION,
                objective -> matchesDimension(objective, dimensionId), 1);
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            LAST_POS.remove(p.getUUID());
        }
    }

    // ------------------------------------------------------------------
    // 周期刷新：收集、公会状态、探索
    // ------------------------------------------------------------------

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)) {
            return;
        }
        if ((p.tickCount + Math.abs(p.getUUID().hashCode())) % 40 != 0) {
            return;
        }

        List<PendingObjective> collects =
                MainlineProgressService.pendingObjectives(p, ObjectiveType.COLLECT);
        if (!collects.isEmpty()) {
            for (PendingObjective pending : collects) {
                MainlineObjective objective = pending.objective();
                int count = MainlineProgressService.countInventory(p, objective);
                MainlineProgressService.setObjectiveProgress(
                        p, ObjectiveType.COLLECT,
                        candidate -> candidate.equals(objective), count);
            }
        }

        List<PendingObjective> guildStates = MainlineProgressService.pendingObjectives(
                p,
                ObjectiveType.HALL_BUILD,
                ObjectiveType.HALL_LEVEL,
                ObjectiveType.SLOT_BUILD,
                ObjectiveType.COMPANION_RECRUIT,
                ObjectiveType.RANK_REACH);
        if (!guildStates.isEmpty()) {
            syncGuildStates(p);
        }

        List<PendingObjective> explores = MainlineProgressService.pendingObjectives(
                p,
                ObjectiveType.DIMENSION,
                ObjectiveType.LOCATION,
                ObjectiveType.BIOME,
                ObjectiveType.STRUCTURE);
        if (explores.isEmpty()) {
            return;
        }

        ServerLevel level = p.serverLevel();
        BlockPos pos = p.blockPosition();
        int chunkX = pos.getX() >> 4;
        int chunkZ = pos.getZ() >> 4;
        ResourceKey<Level> dimension = level.dimension();
        LastPos last = LAST_POS.get(p.getUUID());
        if (last != null
                && last.dimension().equals(dimension)
                && last.chunkX() == chunkX
                && last.chunkZ() == chunkZ) {
            double dx = p.getX() - last.x();
            double dy = p.getY() - last.y();
            double dz = p.getZ() - last.z();
            double horizontalSqr = dx * dx + dz * dz;
            double distanceSqr = horizontalSqr + dy * dy;
            if (horizontalSqr < EXPLORE_DISTANCE_SQR
                    && distanceSqr < EXPLORE_DISTANCE_SQR) {
                return;
            }
        }

        LAST_POS.put(p.getUUID(),
                new LastPos(dimension, chunkX, chunkZ, p.getX(), p.getY(), p.getZ()));
        checkExploration(p, explores);
    }

    private static void checkExploration(ServerPlayer p, List<PendingObjective> pending) {
        String dimensionId = p.level().dimension().location().toString();
        BlockPos pos = p.blockPosition();
        for (PendingObjective entry : pending) {
            MainlineObjective objective = entry.objective();
            switch (objective.type()) {
                case DIMENSION -> {
                    if (matchesDimension(objective, dimensionId)) {
                        MainlineProgressService.setObjectiveProgress(
                                p, ObjectiveType.DIMENSION,
                                candidate -> candidate.equals(objective), 1);
                    }
                }
                case LOCATION -> {
                    if (atLocation(p, objective)) {
                        MainlineProgressService.setObjectiveProgress(
                                p, ObjectiveType.LOCATION,
                                candidate -> candidate.equals(objective), 1);
                    }
                }
                case BIOME -> {
                    String biomeId = p.serverLevel().getBiome(pos).unwrapKey()
                            .map(key -> key.location().toString())
                            .orElse(null);
                    if (biomeId != null && matchesTarget(objective, biomeId)) {
                        MainlineProgressService.setObjectiveProgress(
                                p, ObjectiveType.BIOME,
                                candidate -> candidate.equals(objective), 1);
                    }
                }
                case STRUCTURE -> checkStructure(p, pos, objective);
                default -> {
                }
            }
        }
    }

    private static void checkStructure(
            ServerPlayer p, BlockPos pos, MainlineObjective objective) {
        String target = MainlineProgressService.effectiveTarget(objective).trim();
        ResourceLocation id = ResourceLocation.tryParse(target);
        if (id == null) {
            return;
        }
        Structure structure = p.serverLevel().registryAccess()
                .registryOrThrow(Registries.STRUCTURE)
                .get(id);
        if (structure == null) {
            return;
        }
        if (!p.serverLevel().structureManager()
                .getStructureWithPieceAt(pos, structure).isValid()) {
            return;
        }
        MainlineProgressService.setObjectiveProgress(
                p, ObjectiveType.STRUCTURE,
                candidate -> candidate.equals(objective), 1);
    }

    private static boolean atLocation(ServerPlayer p, MainlineObjective objective) {
        if (!matchesDimension(
                objective, p.level().dimension().location().toString())) {
            return false;
        }
        double radius = Math.max(0, objective.radius());
        return p.distanceToSqr(objective.x(), objective.y(), objective.z())
                <= radius * radius;
    }

    // ------------------------------------------------------------------
    // 公会状态与静态通知入口
    // ------------------------------------------------------------------

    public static void onCommissionCompleted(ServerPlayer p, String rank) {
        MainlineProgressService.advanceObjective(
                p, ObjectiveType.COMMISSION, rank, 1, null);
    }

    public static void onHallStateChanged(ServerPlayer p, CompoundTag hall) {
        if (p == null || hall == null) {
            return;
        }
        updateState(p, ObjectiveType.HALL_BUILD,
                objective -> hallBuildProgress(hall, objective));
        updateState(p, ObjectiveType.HALL_LEVEL,
                objective -> hallLevelProgress(hall, objective));
        updateState(p, ObjectiveType.SLOT_BUILD,
                objective -> slotBuildProgress(hall, objective));
    }

    public static void onCompanionRecruited(ServerPlayer p, String companionId) {
        if (p == null) {
            return;
        }
        updateState(p, ObjectiveType.COMPANION_RECRUIT,
                objective -> companionRecruitProgress(p, objective, companionId));
    }

    public static void onRankChanged(ServerPlayer p, String newRank) {
        if (p == null) {
            return;
        }
        updateState(p, ObjectiveType.RANK_REACH,
                objective -> rankReachProgress(p, objective, newRank));
    }

    private static void syncGuildStates(ServerPlayer p) {
        CompoundTag hall = GuildHallSavedData.get(p).find(p.getUUID());
        if (hall != null) {
            onHallStateChanged(p, hall);
        }
        onCompanionRecruited(p, null);
        onRankChanged(p, Guild.person(p).getString("rank"));
    }

    private static void updateState(
            ServerPlayer p, ObjectiveType type, ToIntFunction<MainlineObjective> progress) {
        List<PendingObjective> pending =
                MainlineProgressService.pendingObjectives(p, type);
        for (PendingObjective entry : pending) {
            MainlineObjective objective = entry.objective();
            int value = Math.max(0, progress.applyAsInt(objective));
            MainlineProgressService.setObjectiveProgress(
                    p, type, candidate -> candidate.equals(objective), value);
        }
    }

    private static int hallBuildProgress(CompoundTag hall, MainlineObjective objective) {
        String target = MainlineProgressService.effectiveTarget(objective).trim();
        if (isAny(target) || "main_hall".equals(target) || "hall".equals(target)
                || "guild_hall".equals(target)) {
            return hall.getInt("level") > 0 ? 1 : 0;
        }
        return slotBuildProgress(hall, objective);
    }

    private static int hallLevelProgress(CompoundTag hall, MainlineObjective objective) {
        int level = Math.max(0, hall.getInt("level"));
        String target = MainlineProgressService.effectiveTarget(objective).trim();
        if (isAny(target)) {
            return level;
        }
        int wanted = parseLevel(target);
        if (wanted > 0 && objective.count() <= 1) {
            return level >= wanted ? 1 : 0;
        }
        return level;
    }

    private static int slotBuildProgress(CompoundTag hall, MainlineObjective objective) {
        String target = MainlineProgressService.effectiveTarget(objective).trim();
        if (isAny(target)) {
            return builtSlotCount(hall);
        }
        int count = 0;
        for (int i = 1; i <= 4; i++) {
            CompoundTag slot = hall.getCompound("slot" + i);
            if (slot.getInt("level") > 0 && target.equals(slot.getString("type"))) {
                count++;
            }
        }
        return count;
    }

    private static int builtSlotCount(CompoundTag hall) {
        int count = 0;
        for (int i = 1; i <= 4; i++) {
            if (hall.getCompound("slot" + i).getInt("level") > 0) {
                count++;
            }
        }
        return count;
    }

    private static int parseLevel(String target) {
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < target.length(); i++) {
            char c = target.charAt(i);
            if (Character.isDigit(c)) {
                digits.append(c);
            }
        }
        if (digits.length() == 0) {
            return -1;
        }
        try {
            return Integer.parseInt(digits.toString());
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static int companionRecruitProgress(
            ServerPlayer p, MainlineObjective objective, String companionId) {
        CompoundTag team = Guild.person(p).getCompound("companions");
        String target = MainlineProgressService.effectiveTarget(objective).trim();
        if (isAny(target)) {
            return team.getAllKeys().size();
        }
        boolean present = team.contains(target)
                || (companionId != null && !companionId.isBlank()
                && target.equals(companionId));
        return present ? 1 : 0;
    }

    private static int rankReachProgress(
            ServerPlayer p, MainlineObjective objective, String newRank) {
        String target = MainlineProgressService.effectiveTarget(objective).trim();
        if (isAny(target)) {
            return 1;
        }
        String current = newRank == null || newRank.isBlank()
                ? Guild.person(p).getString("rank")
                : newRank;
        int currentIndex = rankIndex(current);
        int targetIndex = rankIndex(target);
        return currentIndex >= 0 && targetIndex >= 0 && currentIndex >= targetIndex ? 1 : 0;
    }

    private static int rankIndex(String rank) {
        if (rank == null || rank.isBlank()) {
            return -1;
        }
        String normalized = rank.trim().toUpperCase(Locale.ROOT);
        return normalized.length() == 1 ? RANKS.indexOf(normalized.charAt(0)) : -1;
    }

    private static boolean matchesDimension(
            MainlineObjective objective, String dimensionId) {
        return matchesTarget(objective, dimensionId);
    }

    private static boolean matchesTarget(MainlineObjective objective, String value) {
        String target = MainlineProgressService.effectiveTarget(objective).trim();
        return isAny(target) || target.equals(value);
    }

    private static boolean isAny(String target) {
        return target == null || target.isBlank()
                || "any".equalsIgnoreCase(target) || "*".equals(target);
    }
}
