package com.example.isekai_life.guild.mainline;

import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineObjective;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineQuest;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineReward;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineSnapshot;
import com.example.isekai_life.guild.mainline.MainlineModels.ObjectiveType;
import com.example.isekai_life.guild.mainline.MainlineModels.RewardType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

/**
 * 主线玩家进度、旧版数据迁移、目标推进、奖励发放与摘要输出。
 *
 * <p>进度全部存于 {@code Guild.person(player) -> mainline -> quests/<questId>}，
 * 并把旧版三个扁平任务键作为兼容镜像同步写回，保证已有 guildChecks 与旧界面零回归。</p>
 */
public final class MainlineProgressService {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/mainline");
    private static final String[] LEGACY_IDS = {
            "ch1_01_guild_foundation",
            "ch1_02_diamond_awakening",
            "rank_f_to_e"
    };
    private static final String RANKS = "FEDCBAS";

    /** 进度变更回调：参数为玩家与发生变更的任务 ID，供 Phase 2 增量网络推送。 */
    public static volatile BiConsumer<ServerPlayer, String> onProgressChanged;

    private MainlineProgressService() {
    }

    /** 已解锁未完成任务中的一个目标引用。 */
    public record PendingObjective(MainlineQuest quest, int index, MainlineObjective objective) {
    }

    // ------------------------------------------------------------------
    // NBT 存取与旧数据迁移
    // ------------------------------------------------------------------

    private static CompoundTag mainlineTag(ServerPlayer p) {
        CompoundTag d = Guild.person(p);
        CompoundTag mainline = Guild.child(d, "mainline");
        if (!mainline.getBoolean("migrated")) {
            migrateLegacy(p, d, mainline);
        }
        return mainline;
    }

    /**
     * 首次读取时把旧扁平键迁移到 mainline/quests/<id>。
     * 旧键本身保留（guildChecks 仍读取它们），迁移后继续镜像。
     */
    private static void migrateLegacy(ServerPlayer p, CompoundTag d, CompoundTag mainline) {
        CompoundTag quests = Guild.child(mainline, "quests");
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        for (String id : LEGACY_IDS) {
            if (quests.contains(id, Tag.TAG_COMPOUND)) {
                continue;
            }
            boolean completed = d.getBoolean(id);
            int progress = Math.max(0, d.getInt(id + "_progress"));
            MainlineQuest quest = snapshot.questById().get(id);
            int size = quest == null || quest.objectives().isEmpty() ? 1 : quest.objectives().size();
            int[] counts = new int[size];
            if (quest != null && !quest.objectives().isEmpty()) {
                for (int i = 0; i < quest.objectives().size(); i++) {
                    MainlineObjective objective = quest.objectives().get(i);
                    counts[i] = completed ? objective.count() : Math.min(progress, objective.count());
                }
            } else {
                counts[0] = progress;
            }
            CompoundTag record = Guild.child(quests, id);
            record.putBoolean("completed", completed);
            record.putInt("claimedVersion", completed ? 1 : 0);
            record.putIntArray("counts", counts);
        }
        mainline.putBoolean("migrated", true);
        if (d.getBoolean("rank_f_to_e")) {
            maintainLegacyMilestone(p);
        }
    }

    private static CompoundTag questsTag(ServerPlayer p) {
        return Guild.child(mainlineTag(p), "quests");
    }

    private static CompoundTag ensureRecord(CompoundTag quests, String questId) {
        CompoundTag record = Guild.child(quests, questId);
        if (!record.contains("completed", Tag.TAG_BYTE)) {
            record.putBoolean("completed", false);
        }
        if (!record.contains("claimedVersion", Tag.TAG_INT)) {
            record.putInt("claimedVersion", 0);
        }
        return record;
    }

    private static boolean isCompletedRecord(CompoundTag quests, String questId) {
        return quests.contains(questId, Tag.TAG_COMPOUND)
                && quests.getCompound(questId).getBoolean("completed");
    }

    private static boolean isClaimedRecord(CompoundTag quests, MainlineQuest quest) {
        return quest != null
                && quests.contains(quest.id(), Tag.TAG_COMPOUND)
                && quests.getCompound(quest.id()).getInt("claimedVersion") >= quest.rewardVersion();
    }

    private static int[] readCounts(CompoundTag quests, MainlineQuest quest) {
        if (quest == null) {
            return new int[0];
        }
        int size = quest.objectives().size();
        int[] result = new int[size];
        CompoundTag record = quests.getCompound(quest.id());
        int[] raw = new int[0];
        if (record.contains("counts", Tag.TAG_INT_ARRAY)) {
            raw = record.getIntArray("counts");
        } else if (record.contains("counts", Tag.TAG_LIST)) {
            ListTag list = record.getList("counts", Tag.TAG_INT);
            raw = new int[list.size()];
            for (int i = 0; i < list.size(); i++) {
                raw[i] = list.getInt(i);
            }
        }
        for (int i = 0; i < size && i < raw.length; i++) {
            MainlineObjective objective = quest.objectives().get(i);
            int cap = objective == null ? 0 : Math.max(0, objective.count());
            result[i] = Math.max(0, Math.min(raw[i], cap));
        }
        return result;
    }

    private static void notifyProgress(ServerPlayer p, String questId) {
        BiConsumer<ServerPlayer, String> callback = onProgressChanged;
        if (callback == null) {
            return;
        }
        try {
            callback.accept(p, questId);
        } catch (RuntimeException ex) {
            LOGGER.warn("主线进度回调异常: quest={} error={}", questId, ex.toString());
        }
    }

    // ------------------------------------------------------------------
    // 查询 API
    // ------------------------------------------------------------------

    public static Set<String> completedQuestIds(ServerPlayer p) {
        CompoundTag quests = questsTag(p);
        Set<String> result = new LinkedHashSet<>();
        for (String key : quests.getAllKeys()) {
            if (isCompletedRecord(quests, key)) {
                result.add(key);
            }
        }
        return result;
    }

    public static boolean isCompleted(ServerPlayer p, String questId) {
        if (questId == null) {
            return false;
        }
        return isCompletedRecord(questsTag(p), questId);
    }

    public static boolean isClaimed(ServerPlayer p, MainlineQuest q) {
        if (q == null) {
            return false;
        }
        return isClaimedRecord(questsTag(p), q);
    }

    public static int[] progressCounts(ServerPlayer p, MainlineQuest q) {
        return readCounts(questsTag(p), q);
    }

    public static boolean chapterUnlocked(ServerPlayer p, MainlineChapter chapter) {
        if (p == null || chapter == null) {
            return false;
        }
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        return chapterUnlocked(snapshot, p, completedQuestIds(p), chapter);
    }

    public static boolean questUnlocked(ServerPlayer p, MainlineQuest quest) {
        if (p == null || quest == null) {
            return false;
        }
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        MainlineChapter chapter = snapshot.chapterById().get(quest.chapterId());
        if (chapter == null) {
            return false;
        }
        Set<String> completed = completedQuestIds(p);
        return chapterUnlocked(snapshot, p, completed, chapter)
                && snapshot.isQuestUnlocked(quest, completed);
    }

    private static boolean chapterUnlocked(
            MainlineSnapshot snapshot, ServerPlayer p, Set<String> completed, MainlineChapter chapter) {
        if (chapter == null) {
            return false;
        }
        CompoundTag d = Guild.person(p);
        CompoundTag hall = GuildHallSavedData.get(p).find(p.getUUID());
        int hallLevel = hall == null ? 0 : hall.getInt("level");
        String rank = d.getString("rank");
        if (rank.isBlank()) {
            rank = "F";
        }
        return snapshot.isChapterUnlocked(chapter, hallLevel, rank, completed);
    }

    /**
     * 返回所有已解锁章节中已解锁且未完成任务里、指定类型的目标。
     * 未指定类型时返回空列表。
     */
    public static List<PendingObjective> pendingObjectives(ServerPlayer p, ObjectiveType... types) {
        List<PendingObjective> result = new ArrayList<>();
        if (p == null || types == null || types.length == 0) {
            return result;
        }
        Set<ObjectiveType> wanted = EnumSet.noneOf(ObjectiveType.class);
        for (ObjectiveType type : types) {
            if (type != null) {
                wanted.add(type);
            }
        }
        if (wanted.isEmpty()) {
            return result;
        }
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        if (snapshot.chapters().isEmpty()) {
            return result;
        }
        Set<String> completed = completedQuestIds(p);
        CompoundTag quests = questsTag(p);
        for (MainlineChapter chapter : snapshot.chapters()) {
            if (!chapterUnlocked(snapshot, p, completed, chapter)) {
                continue;
            }
            for (MainlineQuest quest : chapter.quests()) {
                if (isCompletedRecord(quests, quest.id())) {
                    continue;
                }
                if (!snapshot.isQuestUnlocked(quest, completed)) {
                    continue;
                }
                for (int i = 0; i < quest.objectives().size(); i++) {
                    MainlineObjective objective = quest.objectives().get(i);
                    if (objective != null && wanted.contains(objective.type())) {
                        result.add(new PendingObjective(quest, i, objective));
                    }
                }
            }
        }
        return result;
    }

    // ------------------------------------------------------------------
    // 领奖
    // ------------------------------------------------------------------

    public static boolean canClaim(ServerPlayer p, MainlineQuest q) {
        if (p == null || q == null) {
            return false;
        }
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        MainlineChapter chapter = snapshot.chapterById().get(q.chapterId());
        if (chapter == null) {
            return false;
        }
        Set<String> completed = completedQuestIds(p);
        if (!chapterUnlocked(snapshot, p, completed, chapter)) {
            return false;
        }
        if (!snapshot.isQuestUnlocked(q, completed)) {
            return false;
        }
        if (isClaimed(p, q)) {
            return false;
        }
        int[] counts = progressCounts(p, q);
        if (!allSatisfied(q, counts)) {
            return false;
        }
        return !q.hasConsumeObjective() || simulateConsume(p, q);
    }

    public static boolean submitAndClaim(ServerPlayer p, String questId) {
        if (p == null || questId == null) {
            return false;
        }
        MainlineQuest quest = MainlineConfigManager.snapshot().questById().get(questId);
        if (quest == null || !canClaim(p, quest)) {
            return false;
        }
        if (quest.hasConsumeObjective() && !consumeAll(p, quest)) {
            return false;
        }

        CompoundTag d = Guild.person(p);
        CompoundTag hall = GuildHallSavedData.get(p).find(p.getUUID());
        for (MainlineReward reward : quest.rewards()) {
            if (reward == null || reward.type() == null) {
                continue;
            }
            try {
                applyReward(p, d, hall, reward);
            } catch (RuntimeException ex) {
                // 单个奖励失败不应回滚已经完成的领奖状态，否则可能被重复领取。
                LOGGER.error("发放主线奖励失败: quest={} type={} error={}",
                        quest.id(), reward.type(), ex.toString());
            }
        }

        CompoundTag quests = questsTag(p);
        int[] counts = readCounts(quests, quest);
        CompoundTag record = ensureRecord(quests, quest.id());
        record.putIntArray("counts", counts);
        record.putBoolean("completed", true);
        record.putInt("claimedVersion", quest.rewardVersion());
        mirrorLegacy(p, quest, counts, true);
        notifyProgress(p, quest.id());
        return true;
    }

    private static void applyReward(
            ServerPlayer p, CompoundTag d, CompoundTag hall, MainlineReward reward) {
        RewardType type = reward.type();
        if (type == null) {
            return;
        }
        switch (type) {
            case COINS -> {
                if (reward.coins() > 0) {
                    long amount = Math.min(Integer.MAX_VALUE, reward.coins());
                    IsekaiCurrency.reward(p, (int) amount);
                }
            }
            case ITEM -> grantItemReward(p, reward);
            case REPUTATION -> d.putInt("reputation", d.getInt("reputation") + reward.reputation());
            case RANK -> grantRankReward(p, reward.rank());
            case MILESTONE -> grantMilestoneReward(p, hall, reward.milestone());
            case COMMAND -> grantCommandReward(p, reward.command());
        }
    }

    private static void grantItemReward(ServerPlayer p, MainlineReward reward) {
        if (reward.item().isBlank() || reward.count() <= 0) {
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(reward.item());
        if (id == null) {
            LOGGER.warn("主线奖励物品 ID 无效: {}", reward.item());
            return;
        }
        Item item = ForgeRegistries.ITEMS.getValue(id);
        if (item == null) {
            LOGGER.warn("主线奖励物品不存在: {}", reward.item());
            return;
        }
        ItemStack base = new ItemStack(item);
        if (!reward.nbt().isBlank()) {
            try {
                base.setTag(TagParser.parseTag(reward.nbt()));
            } catch (Exception ex) {
                LOGGER.warn("主线奖励物品 NBT 解析失败: item={} error={}", reward.item(), ex.getMessage());
            }
        }
        int remaining = reward.count();
        int max = Math.max(1, base.getMaxStackSize());
        while (remaining > 0) {
            int give = Math.min(max, remaining);
            ItemStack stack = base.copy();
            stack.setCount(give);
            // Guild.give 在背包满时自动转入邮箱。
            Guild.give(p, stack);
            remaining -= give;
        }
    }

    private static void grantRankReward(ServerPlayer p, String rawRank) {
        String rank = rawRank == null ? "" : rawRank.trim().toUpperCase(Locale.ROOT);
        int target = RANKS.indexOf(rank);
        if (rank.length() != 1 || target < 0) {
            return;
        }
        CompoundTag d = Guild.person(p);
        int current = RANKS.indexOf(d.getString("rank").trim().toUpperCase(Locale.ROOT));
        if (target > current) {
            d.putString("rank", rank);
        }
    }

    private static void grantMilestoneReward(ServerPlayer p, CompoundTag hall, int milestone) {
        if (hall == null) {
            return;
        }
        int target = Math.max(1, Math.min(5, milestone));
        if (hall.getInt("milestone") < target) {
            hall.putInt("milestone", target);
            GuildHallSavedData.get(p).setDirty();
        }
    }

    private static void grantCommandReward(ServerPlayer p, String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return;
        }
        MinecraftServer server = p.server;
        if (server == null) {
            return;
        }
        String command = rawCommand.replace("{player}", p.getGameProfile().getName());
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput().withPermission(2), command);
    }

    // ------------------------------------------------------------------
    // 目标推进
    // ------------------------------------------------------------------

    public static void advanceObjective(
            ServerPlayer p,
            ObjectiveType type,
            String value,
            int delta,
            Predicate<MainlineObjective> extraFilter) {
        if (p == null || type == null || value == null || delta == 0) {
            return;
        }
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        if (snapshot.chapters().isEmpty()) {
            return;
        }
        Set<String> completed = completedQuestIds(p);
        CompoundTag quests = questsTag(p);
        Set<String> touched = new LinkedHashSet<>();

        for (MainlineChapter chapter : snapshot.chapters()) {
            if (!chapterUnlocked(snapshot, p, completed, chapter)) {
                continue;
            }
            for (MainlineQuest quest : chapter.quests()) {
                if (isCompletedRecord(quests, quest.id())) {
                    continue;
                }
                if (!snapshot.isQuestUnlocked(quest, completed)) {
                    continue;
                }
                int[] counts = readCounts(quests, quest);
                boolean changed = false;
                for (int i = 0; i < quest.objectives().size(); i++) {
                    MainlineObjective objective = quest.objectives().get(i);
                    if (objective == null || objective.type() != type) {
                        continue;
                    }
                    if (!matchesTarget(objective, value)) {
                        continue;
                    }
                    if (extraFilter != null && !extraFilter.test(objective)) {
                        continue;
                    }
                    int next = Math.min(objective.count(), counts[i] + Math.max(0, delta));
                    if (next != counts[i]) {
                        counts[i] = next;
                        changed = true;
                    }
                }
                if (!changed) {
                    continue;
                }
                ensureRecord(quests, quest.id()).putIntArray("counts", counts);
                touched.add(quest.id());
                if (allSatisfied(quest, counts)) {
                    ensureRecord(quests, quest.id()).putBoolean("completed", true);
                    mirrorLegacy(p, quest, counts, true);
                    if (quest.autoClaim() && !quest.hasConsumeObjective()
                            && submitAndClaim(p, quest.id())) {
                        touched.remove(quest.id());
                    }
                } else {
                    mirrorLegacy(p, quest, counts, false);
                }
            }
        }
        for (String questId : touched) {
            notifyProgress(p, questId);
        }
    }

    public static void setObjectiveProgress(
            ServerPlayer p,
            ObjectiveType type,
            Predicate<MainlineObjective> matcher,
            int value) {
        if (p == null || type == null || matcher == null) {
            return;
        }
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        if (snapshot.chapters().isEmpty()) {
            return;
        }
        Set<String> completed = completedQuestIds(p);
        CompoundTag quests = questsTag(p);
        Set<String> touched = new LinkedHashSet<>();

        for (MainlineChapter chapter : snapshot.chapters()) {
            if (!chapterUnlocked(snapshot, p, completed, chapter)) {
                continue;
            }
            for (MainlineQuest quest : chapter.quests()) {
                if (isCompletedRecord(quests, quest.id())) {
                    continue;
                }
                if (!snapshot.isQuestUnlocked(quest, completed)) {
                    continue;
                }
                int[] counts = readCounts(quests, quest);
                boolean changed = false;
                for (int i = 0; i < quest.objectives().size(); i++) {
                    MainlineObjective objective = quest.objectives().get(i);
                    if (objective == null || objective.type() != type) {
                        continue;
                    }
                    if (!matcher.test(objective)) {
                        continue;
                    }
                    int next = Math.max(0, Math.min(objective.count(), value));
                    if (next != counts[i]) {
                        counts[i] = next;
                        changed = true;
                    }
                }
                if (!changed) {
                    continue;
                }
                ensureRecord(quests, quest.id()).putIntArray("counts", counts);
                touched.add(quest.id());
                if (allSatisfied(quest, counts)) {
                    ensureRecord(quests, quest.id()).putBoolean("completed", true);
                    mirrorLegacy(p, quest, counts, true);
                    if (quest.autoClaim() && !quest.hasConsumeObjective()
                            && submitAndClaim(p, quest.id())) {
                        touched.remove(quest.id());
                    }
                } else {
                    mirrorLegacy(p, quest, counts, false);
                }
            }
        }
        for (String questId : touched) {
            notifyProgress(p, questId);
        }
    }

    // ------------------------------------------------------------------
    // 目标匹配与物品消耗
    // ------------------------------------------------------------------

    /**
     * 计算目标实际使用的 target：若 target 的命名空间未加载且配置了 fallback，则使用 fallback。
     */
    public static String effectiveTarget(MainlineObjective objective) {
        if (objective == null) {
            return "";
        }
        String target = objective.target() == null ? "" : objective.target();
        String raw = target.startsWith("#") ? target.substring(1) : target;
        int colon = raw.indexOf(':');
        String namespace = colon > 0 ? raw.substring(0, colon) : raw;
        if (!namespaceLoaded(namespace) && !objective.fallback().isBlank()) {
            return objective.fallback();
        }
        return target;
    }

    private static boolean namespaceLoaded(String namespace) {
        if (namespace == null || namespace.isEmpty()) {
            return true;
        }
        if ("minecraft".equals(namespace) || "isekai_life".equals(namespace)) {
            return true;
        }
        return ModList.get().isLoaded(namespace);
    }

    private static boolean matchesTarget(MainlineObjective objective, String value) {
        String target = effectiveTarget(objective);
        if (target.isEmpty() || "any".equalsIgnoreCase(target)) {
            return true;
        }
        if (target.startsWith("#")) {
            return matchesTag(objective.type(), target.substring(1), value);
        }
        return target.equals(value);
    }

    private static boolean matchesTag(ObjectiveType type, String tagId, String value) {
        if (type == null || tagId == null || value == null) {
            return false;
        }
        ResourceLocation tagRl = ResourceLocation.tryParse(tagId);
        ResourceLocation valueRl = ResourceLocation.tryParse(value);
        if (tagRl == null || valueRl == null) {
            return false;
        }
        if (type == ObjectiveType.MINE) {
            var block = ForgeRegistries.BLOCKS.getValue(valueRl);
            return block != null && block.defaultBlockState().is(TagKey.create(
                    net.minecraft.core.registries.Registries.BLOCK, tagRl));
        }
        if (type == ObjectiveType.CRAFT || type == ObjectiveType.COLLECT) {
            Item item = ForgeRegistries.ITEMS.getValue(valueRl);
            return item != null && new ItemStack(item).is(TagKey.create(
                    net.minecraft.core.registries.Registries.ITEM, tagRl));
        }
        return false;
    }

    private static boolean matchesStack(ItemStack stack, String target) {
        if (stack == null || stack.isEmpty() || target == null || target.isEmpty()) {
            return false;
        }
        if (target.startsWith("#")) {
            ResourceLocation tagRl = ResourceLocation.tryParse(target.substring(1));
            return tagRl != null && stack.is(TagKey.create(
                    net.minecraft.core.registries.Registries.ITEM, tagRl));
        }
        ResourceLocation itemRl = ResourceLocation.tryParse(target);
        if (itemRl == null) {
            return false;
        }
        ResourceLocation stackRl = ForgeRegistries.ITEMS.getKey(stack.getItem());
        return itemRl.equals(stackRl);
    }

    /** 背包（含副手）中匹配目标（物品 ID 或 #tag）的实际数量。 */
    public static int countInventory(ServerPlayer p, MainlineObjective objective) {
        if (p == null || objective == null) {
            return 0;
        }
        String target = effectiveTarget(objective);
        int total = 0;
        for (ItemStack stack : p.getInventory().items) {
            if (matchesStack(stack, target)) {
                total += stack.getCount();
            }
        }
        for (ItemStack stack : p.getInventory().offhand) {
            if (matchesStack(stack, target)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    private static boolean simulateConsume(ServerPlayer p, MainlineQuest quest) {
        List<ItemStack> simulated = new ArrayList<>();
        for (ItemStack stack : p.getInventory().items) {
            if (!stack.isEmpty()) {
                simulated.add(stack.copy());
            }
        }
        for (ItemStack stack : p.getInventory().offhand) {
            if (!stack.isEmpty()) {
                simulated.add(stack.copy());
            }
        }
        for (MainlineObjective objective : quest.objectives()) {
            if (objective == null || objective.type() != ObjectiveType.COLLECT || !objective.consume()) {
                continue;
            }
            int need = objective.count();
            String target = effectiveTarget(objective);
            for (ItemStack stack : simulated) {
                if (need <= 0) {
                    break;
                }
                if (!matchesStack(stack, target)) {
                    continue;
                }
                int take = Math.min(need, stack.getCount());
                stack.shrink(take);
                need -= take;
            }
            if (need > 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean consumeAll(ServerPlayer p, MainlineQuest quest) {
        if (!simulateConsume(p, quest)) {
            return false;
        }
        for (MainlineObjective objective : quest.objectives()) {
            if (objective == null || objective.type() != ObjectiveType.COLLECT || !objective.consume()) {
                continue;
            }
            int need = objective.count();
            String target = effectiveTarget(objective);
            for (ItemStack stack : p.getInventory().items) {
                if (need <= 0) {
                    break;
                }
                if (!matchesStack(stack, target)) {
                    continue;
                }
                int take = Math.min(need, stack.getCount());
                stack.shrink(take);
                need -= take;
            }
            for (ItemStack stack : p.getInventory().offhand) {
                if (need <= 0) {
                    break;
                }
                if (!matchesStack(stack, target)) {
                    continue;
                }
                int take = Math.min(need, stack.getCount());
                stack.shrink(take);
                need -= take;
            }
            if (need > 0) {
                LOGGER.error("主线消耗物品数量不一致: quest={} target={} remaining={}",
                        quest.id(), target, need);
            }
        }
        p.getInventory().setChanged();
        return true;
    }

    private static boolean allSatisfied(MainlineQuest quest, int[] counts) {
        if (quest == null || counts == null) {
            return false;
        }
        if (counts.length < quest.objectives().size()) {
            return false;
        }
        for (int i = 0; i < quest.objectives().size(); i++) {
            MainlineObjective objective = quest.objectives().get(i);
            if (objective == null || counts[i] < objective.count()) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    // 旧版兼容镜像
    // ------------------------------------------------------------------

    private static boolean isLegacyId(String id) {
        for (String legacy : LEGACY_IDS) {
            if (legacy.equals(id)) {
                return true;
            }
        }
        return false;
    }

    private static void mirrorLegacy(
            ServerPlayer p, MainlineQuest quest, int[] counts, boolean completed) {
        if (quest == null || !isLegacyId(quest.id())) {
            return;
        }
        CompoundTag d = Guild.person(p);
        int progress = counts != null && counts.length > 0 ? counts[0] : 0;
        d.putBoolean(quest.id(), completed);
        d.putInt(quest.id() + "_progress", progress);
        if ("rank_f_to_e".equals(quest.id()) && completed) {
            maintainLegacyMilestone(p);
        }
    }

    private static void maintainLegacyMilestone(ServerPlayer p) {
        CompoundTag d = Guild.person(p);
        CompoundTag hall = GuildHallSavedData.get(p).find(p.getUUID());
        if (hall == null) {
            return;
        }
        int milestone = Math.min(5, 2 + d.getInt("completed") / 5);
        if (hall.getInt("milestone") < milestone) {
            hall.putInt("milestone", milestone);
            GuildHallSavedData.get(p).setDirty();
        }
    }

    // ------------------------------------------------------------------
    // 摘要
    // ------------------------------------------------------------------

    public static String journalSummary(ServerPlayer p) {
        CompoundTag d = Guild.person(p);
        String rank = d.getString("rank");
        if (rank.isBlank()) {
            rank = "F";
        }
        StringBuilder builder = new StringBuilder();
        builder.append("评级 ").append(rank)
                .append(" 声望 ").append(d.getInt("reputation")).append(" | ");

        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        if (snapshot.chapters().isEmpty()) {
            return builder.append("主线未加载").toString();
        }

        Set<String> completed = completedQuestIds(p);
        CompoundTag quests = questsTag(p);
        List<String> claimable = new ArrayList<>();
        MainlineQuest pending = null;
        int[] pendingCounts = null;
        boolean anyUnlockedQuest = false;

        for (MainlineChapter chapter : snapshot.chapters()) {
            if (!chapterUnlocked(snapshot, p, completed, chapter)) {
                continue;
            }
            for (MainlineQuest quest : chapter.quests()) {
                if (!snapshot.isQuestUnlocked(quest, completed)) {
                    continue;
                }
                anyUnlockedQuest = true;
                boolean done = isCompletedRecord(quests, quest.id());
                boolean claimed = isClaimedRecord(quests, quest);
                if (done && !claimed) {
                    claimable.add(questTitle(quest));
                }
                if (!done && pending == null) {
                    pending = quest;
                    pendingCounts = readCounts(quests, quest);
                }
            }
        }

        if (!claimable.isEmpty()) {
            return builder.append("可领奖：").append(String.join(" · ", claimable)).toString();
        }
        if (pending != null) {
            int index = firstIncompleteIndex(pending, pendingCounts);
            if (index < 0) {
                index = 0;
            }
            MainlineObjective objective = pending.objectives().get(index);
            return builder.append(questTitle(pending)).append(' ')
                    .append(pendingCounts[index]).append('/')
                    .append(objective.count()).toString();
        }
        if (anyUnlockedQuest) {
            return builder.append("本章完成").toString();
        }
        return builder.append("章节未解锁").toString();
    }

    private static String questTitle(MainlineQuest quest) {
        return quest.title().isBlank() ? quest.id() : quest.title();
    }

    private static int firstIncompleteIndex(MainlineQuest quest, int[] counts) {
        for (int i = 0; i < quest.objectives().size() && i < counts.length; i++) {
            MainlineObjective objective = quest.objectives().get(i);
            if (objective != null && counts[i] < objective.count()) {
                return i;
            }
        }
        return -1;
    }
}
