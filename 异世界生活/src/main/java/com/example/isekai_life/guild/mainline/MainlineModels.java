package com.example.isekai_life.guild.mainline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 冒险者大厅主线系统的纯 Java 数据模型。
 *
 * <p>本类及其嵌套类型不依赖 Minecraft / Forge / Gson，可直接被无 MC 环境下的
 * 编解码器、校验器与自检引用。</p>
 */
public final class MainlineModels {

    private MainlineModels() {
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static <T> List<T> copyList(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    /** 前置任务满足方式：全部满足或任意一个满足。 */
    public enum RequireMode {
        ALL,
        ANY;

        public static RequireMode fromId(String raw) {
            if (raw != null && "any".equalsIgnoreCase(raw.trim())) {
                return ANY;
            }
            return ALL;
        }
    }

    /** 任务目标类型。 */
    public enum ObjectiveType {
        KILL("kill"),
        MINE("mine"),
        COLLECT("collect"),
        CRAFT("craft"),
        COMMISSION("commission"),
        HALL_BUILD("hall_build"),
        HALL_LEVEL("hall_level"),
        SLOT_BUILD("slot_build"),
        COMPANION_RECRUIT("companion_recruit"),
        RANK_REACH("rank_reach"),
        DIMENSION("dimension"),
        STRUCTURE("structure"),
        BIOME("biome"),
        LOCATION("location");

        private static final Map<String, ObjectiveType> BY_ID = new HashMap<>();

        static {
            for (ObjectiveType type : values()) {
                BY_ID.put(type.id, type);
            }
            // 旧版 quests 数据使用 "complete" 表示一次委托完成。
            BY_ID.put("complete", COMMISSION);
        }

        private final String id;

        ObjectiveType(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        /**
         * 将小写下划线 ID 解析为目标类型；未知或空白输入返回 {@code null}，
         * 由校验器报告为非法目标类型。
         */
        public static ObjectiveType fromId(String raw) {
            if (raw == null) {
                return null;
            }
            return BY_ID.get(raw.trim().toLowerCase(Locale.ROOT));
        }
    }

    /** 任务奖励类型。 */
    public enum RewardType {
        COINS("coins"),
        ITEM("item"),
        REPUTATION("reputation"),
        RANK("rank"),
        MILESTONE("milestone"),
        COMMAND("command");

        private static final Map<String, RewardType> BY_ID = new HashMap<>();

        static {
            for (RewardType type : values()) {
                BY_ID.put(type.id, type);
            }
        }

        private final String id;

        RewardType(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }

        /** 将小写下划线 ID 解析为奖励类型；未知或空白输入返回 {@code null}。 */
        public static RewardType fromId(String raw) {
            if (raw == null) {
                return null;
            }
            return BY_ID.get(raw.trim().toLowerCase(Locale.ROOT));
        }
    }

    /** 单条主线任务目标。 */
    public record MainlineObjective(
            ObjectiveType type,
            String target,
            int count,
            String fallback,
            boolean consume,
            String dimension,
            int x,
            int y,
            int z,
            int radius,
            Integer minY,
            Integer maxY,
            boolean requireNoSilkTouch,
            String label) {

        public MainlineObjective {
            target = text(target);
            fallback = text(fallback);
            dimension = text(dimension);
            label = text(label);
        }
    }

    /** 单条主线任务奖励。 */
    public record MainlineReward(
            RewardType type,
            String item,
            int count,
            String nbt,
            long coins,
            int reputation,
            String rank,
            int milestone,
            String command,
            String label) {

        public MainlineReward {
            item = text(item);
            nbt = text(nbt);
            rank = text(rank);
            command = text(command);
            label = text(label);
        }
    }

    /** 主线任务节点。 */
    public record MainlineQuest(
            String id,
            String chapterId,
            String title,
            String description,
            String icon,
            int treeX,
            int treeY,
            List<String> requires,
            RequireMode requireMode,
            boolean autoClaim,
            int rewardVersion,
            List<MainlineObjective> objectives,
            List<MainlineReward> rewards) {

        public MainlineQuest {
            id = text(id);
            chapterId = text(chapterId);
            title = text(title);
            description = text(description);
            icon = text(icon);
            requires = copyList(requires);
            requireMode = requireMode == null ? RequireMode.ALL : requireMode;
            objectives = copyList(objectives);
            rewards = copyList(rewards);
        }

        public boolean hasCommandReward() {
            for (MainlineReward reward : rewards) {
                if (reward != null && reward.type() == RewardType.COMMAND) {
                    return true;
                }
            }
            return false;
        }

        public boolean hasConsumeObjective() {
            for (MainlineObjective objective : objectives) {
                if (objective != null && objective.consume()) {
                    return true;
                }
            }
            return false;
        }
    }

    /** 主线章节。 */
    public record MainlineChapter(
            String id,
            int order,
            String title,
            String subtitle,
            String icon,
            int minHallLevel,
            String minRank,
            List<String> requiredQuests,
            List<MainlineQuest> quests) {

        public MainlineChapter {
            id = text(id);
            title = text(title);
            subtitle = text(subtitle);
            icon = text(icon);
            minRank = text(minRank);
            requiredQuests = copyList(requiredQuests);
            quests = copyList(quests);
        }
    }

    /**
     * 主线数据不可变快照。章节按 {@code order}、再按 {@code id} 排序，
     * 并同时提供章节与任务的 ID 索引。
     */
    public record MainlineSnapshot(
            List<MainlineChapter> chapters,
            Map<String, MainlineChapter> chapterById,
            Map<String, MainlineQuest> questById,
            List<String> warnings) {

        public MainlineSnapshot {
            chapters = copyList(chapters);
            chapterById = chapterById == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(chapterById));
            questById = questById == null
                    ? Map.of()
                    : Collections.unmodifiableMap(new LinkedHashMap<>(questById));
            warnings = copyList(warnings);
        }

        public static MainlineSnapshot empty() {
            return of(List.of(), List.of());
        }

        public static MainlineSnapshot of(List<MainlineChapter> chapters, List<String> warnings) {
            List<MainlineChapter> sorted = new ArrayList<>();
            if (chapters != null) {
                for (MainlineChapter chapter : chapters) {
                    if (chapter != null) {
                        sorted.add(chapter);
                    }
                }
            }
            sorted.sort(Comparator.comparingInt(MainlineChapter::order)
                    .thenComparing(MainlineChapter::id));

            Map<String, MainlineChapter> chapterById = new LinkedHashMap<>();
            Map<String, MainlineQuest> questById = new LinkedHashMap<>();
            for (MainlineChapter chapter : sorted) {
                chapterById.putIfAbsent(chapter.id(), chapter);
                for (MainlineQuest quest : chapter.quests()) {
                    if (quest != null) {
                        questById.putIfAbsent(quest.id(), quest);
                    }
                }
            }
            return new MainlineSnapshot(sorted, chapterById, questById, copyList(warnings));
        }

        /**
         * 按 {@link RequireMode} 判断任务前置是否满足；无前置任务始终解锁。
         */
        public boolean isQuestUnlocked(MainlineQuest quest, Set<String> completedQuestIds) {
            if (quest == null) {
                return false;
            }
            List<String> requires = quest.requires();
            if (requires.isEmpty()) {
                return true;
            }
            Set<String> completed = completedQuestIds == null ? Set.of() : completedQuestIds;
            if (quest.requireMode() == RequireMode.ANY) {
                for (String id : requires) {
                    if (completed.contains(id)) {
                        return true;
                    }
                }
                return false;
            }
            for (String id : requires) {
                if (!completed.contains(id)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * 判断章节是否解锁：大厅等级、当前评级（F &lt; E &lt; D &lt; C &lt; B &lt; A &lt; S）
         * 与章节前置任务必须同时满足。
         */
        public boolean isChapterUnlocked(
                MainlineChapter chapter,
                int hallLevel,
                String currentRank,
                Set<String> completedQuestIds) {
            if (chapter == null || hallLevel < chapter.minHallLevel()) {
                return false;
            }

            String requiredRank = chapter.minRank().trim().toUpperCase(Locale.ROOT);
            if (!requiredRank.isEmpty()) {
                String current = currentRank == null ? "" : currentRank.trim().toUpperCase(Locale.ROOT);
                int requiredIndex = rankIndex(requiredRank);
                int currentIndex = rankIndex(current);
                if (requiredIndex < 0 || currentIndex < requiredIndex) {
                    return false;
                }
            }

            Set<String> completed = completedQuestIds == null ? Set.of() : completedQuestIds;
            for (String questId : chapter.requiredQuests()) {
                if (!completed.contains(questId)) {
                    return false;
                }
            }
            return true;
        }

        private static int rankIndex(String rank) {
            if (rank == null || rank.length() != 1) {
                return -1;
            }
            return "FEDCBAS".indexOf(rank.charAt(0));
        }
    }
}
