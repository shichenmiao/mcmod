package com.example.isekai_life.guild.mainline;

import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineObjective;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineQuest;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineReward;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineSnapshot;
import com.example.isekai_life.guild.mainline.MainlineModels.RewardType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 主线数据安全校验器。
 *
 * <p>校验只依赖纯 Java 模型，不读取文件、不接触客户端网络或 Minecraft 类。</p>
 */
public final class MainlineValidator {

    public static final int MAX_QUESTS = 128;
    public static final int MAX_OBJECTIVES = 8;
    public static final int MAX_REWARDS = 8;

    private MainlineValidator() {
    }

    /** 校验结果；即使校验失败，也会尽量带上可查看的 proposed 快照。 */
    public record ValidationResult(boolean ok, List<String> errors, MainlineSnapshot snapshot) {

        public ValidationResult {
            errors = errors == null ? List.of() : List.copyOf(errors);
            snapshot = snapshot == null ? MainlineSnapshot.empty() : snapshot;
        }
    }

    /**
     * 校验章节、任务、目标、奖励、引用完整性，并用 DFS 检查任务依赖环。
     */
    public static ValidationResult validateAndBuild(List<MainlineChapter> chapters) {
        List<String> errors = new ArrayList<>();
        List<MainlineChapter> safeChapters = chapters == null ? List.of() : chapters;
        if (chapters == null) {
            errors.add("章节列表为 null");
        }

        Set<String> chapterIds = new HashSet<>();
        Map<String, MainlineQuest> questById = new LinkedHashMap<>();
        List<MainlineQuest> allQuests = new ArrayList<>();
        int questCount = 0;

        for (MainlineChapter chapter : safeChapters) {
            if (chapter == null) {
                errors.add("章节条目为 null");
                continue;
            }
            String chapterId = chapter.id();
            if (chapterId.isBlank()) {
                errors.add("章节 ID 不能为空");
            } else if (!chapterIds.add(chapterId)) {
                errors.add("章节 ID 重复: " + chapterId);
            }
            if (chapter.title().isBlank()) {
                errors.add("章节标题不能为空: " + labelId(chapterId));
            }

            for (MainlineQuest quest : chapter.quests()) {
                if (quest == null) {
                    errors.add("任务条目为 null（章节 " + labelId(chapterId) + "）");
                    continue;
                }
                questCount++;
                allQuests.add(quest);
                String questId = quest.id();
                if (questId.isBlank()) {
                    errors.add("任务 ID 不能为空（章节 " + labelId(chapterId) + "）");
                } else if (questById.containsKey(questId)) {
                    errors.add("任务 ID 全局重复: " + questId);
                } else {
                    questById.put(questId, quest);
                }
                if (quest.title().isBlank()) {
                    errors.add("任务标题不能为空: " + labelId(questId));
                }
                validateObjectives(quest, errors);
                validateRewards(quest, errors);
            }
        }

        if (questCount > MAX_QUESTS) {
            errors.add("主线任务总数超过上限 " + MAX_QUESTS + "（实际 " + questCount + "）");
        }

        // 先收集完全部任务 ID，才能准确判断跨章节引用是否悬空。
        for (MainlineChapter chapter : safeChapters) {
            if (chapter == null) {
                continue;
            }
            for (String reference : chapter.requiredQuests()) {
                if (reference == null || reference.isBlank()) {
                    errors.add("章节 " + labelId(chapter.id()) + " 的 requiredQuests 存在空引用");
                } else if (!questById.containsKey(reference)) {
                    errors.add("章节 " + labelId(chapter.id())
                            + " 的 requiredQuests 引用了不存在的任务: " + reference);
                }
            }
        }
        for (MainlineQuest quest : allQuests) {
            for (String reference : quest.requires()) {
                if (reference == null || reference.isBlank()) {
                    errors.add("任务 " + labelId(quest.id()) + " 的 requires 存在空引用");
                } else if (!questById.containsKey(reference)) {
                    errors.add("任务 " + labelId(quest.id())
                            + " 的 requires 引用了不存在的任务: " + reference);
                }
            }
        }

        // Bound recursive traversal even for invalid disk configurations.
        if (questCount <= MAX_QUESTS) {
            checkCycles(questById, errors);
        }

        MainlineSnapshot snapshot = MainlineSnapshot.of(safeChapters, errors);
        return new ValidationResult(errors.isEmpty(), errors, snapshot);
    }

    private static void validateObjectives(MainlineQuest quest, List<String> errors) {
        int size = quest.objectives().size();
        if (size < 1 || size > MAX_OBJECTIVES) {
            errors.add("任务目标数量必须在 1~" + MAX_OBJECTIVES + " 之间: "
                    + labelId(quest.id()) + "（实际 " + size + "）");
        }
        for (int index = 0; index < size; index++) {
            MainlineObjective objective = quest.objectives().get(index);
            String where = labelId(quest.id()) + " 第 " + (index + 1) + " 个目标";
            if (objective == null) {
                errors.add("任务目标为 null: " + where);
                continue;
            }
            if (objective.type() == null) {
                errors.add("任务目标类型为空或未知: " + where);
            }
            if (objective.count() < 1) {
                errors.add("任务目标 count 必须 >= 1: " + where
                        + "（实际 " + objective.count() + "）");
            }
        }
    }

    private static void validateRewards(MainlineQuest quest, List<String> errors) {
        int size = quest.rewards().size();
        if (size < 0 || size > MAX_REWARDS) {
            errors.add("任务奖励数量必须在 0~" + MAX_REWARDS + " 之间: "
                    + labelId(quest.id()) + "（实际 " + size + "）");
        }
        for (int index = 0; index < size; index++) {
            MainlineReward reward = quest.rewards().get(index);
            if (reward == null) {
                errors.add("任务奖励为 null: " + labelId(quest.id())
                        + " 第 " + (index + 1) + " 个奖励");
                continue;
            }
            if (reward.type() == null) {
                errors.add("任务奖励类型为空或未知: " + labelId(quest.id())
                        + " 第 " + (index + 1) + " 个奖励");
            }
        }
    }

    // ------------------------------------------------------------------
    // DFS 环检测
    // ------------------------------------------------------------------

    private static void checkCycles(Map<String, MainlineQuest> questById, List<String> errors) {
        Map<String, Integer> state = new HashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        Set<String> reportedCycles = new HashSet<>();
        List<String> ids = new ArrayList<>(questById.keySet());
        ids.sort(String::compareTo);
        for (String id : ids) {
            if (state.getOrDefault(id, 0) == 0) {
                visitForCycle(id, questById, state, stack, reportedCycles, errors);
            }
        }
    }

    private static void visitForCycle(
            String id,
            Map<String, MainlineQuest> questById,
            Map<String, Integer> state,
            Deque<String> stack,
            Set<String> reportedCycles,
            List<String> errors) {
        state.put(id, 1);
        stack.addLast(id);
        MainlineQuest quest = questById.get(id);
        if (quest != null) {
            for (String dependency : quest.requires()) {
                if (dependency == null || !questById.containsKey(dependency)) {
                    continue;
                }
                int dependencyState = state.getOrDefault(dependency, 0);
                if (dependencyState == 0) {
                    visitForCycle(dependency, questById, state, stack, reportedCycles, errors);
                } else if (dependencyState == 1) {
                    List<String> cycle = new ArrayList<>();
                    boolean collecting = false;
                    for (String node : stack) {
                        if (!collecting && node.equals(dependency)) {
                            collecting = true;
                        }
                        if (collecting) {
                            cycle.add(node);
                        }
                    }
                    cycle.add(dependency);
                    String canonical = canonicalCycle(cycle);
                    if (reportedCycles.add(canonical)) {
                        errors.add("任务前置依赖存在环: " + String.join(" -> ", cycle));
                    }
                }
            }
        }
        stack.removeLast();
        state.put(id, 2);
    }

    private static String canonicalCycle(List<String> cycle) {
        int nodeCount = cycle.size() - 1;
        if (nodeCount <= 0) {
            return String.join(" -> ", cycle);
        }
        int start = 0;
        for (int index = 1; index < nodeCount; index++) {
            if (cycle.get(index).compareTo(cycle.get(start)) < 0) {
                start = index;
            }
        }
        StringBuilder builder = new StringBuilder();
        for (int offset = 0; offset < nodeCount; offset++) {
            if (offset > 0) {
                builder.append(" -> ");
            }
            builder.append(cycle.get((start + offset) % nodeCount));
        }
        builder.append(" -> ").append(cycle.get(start));
        return builder.toString();
    }

    // ------------------------------------------------------------------
    // OP2 客户端编辑安全校验
    // ------------------------------------------------------------------

    /**
     * 校验客户端提交的主线修改。不允许命令编辑时：
     * <ol>
     *   <li>不得在任意任务上新增、替换或追加 {@code COMMAND} 奖励；</li>
     *   <li>当前快照中任何带 {@code COMMAND} 奖励的任务节点都必须原样保留，
     *       删除、移动章节或修改任意字段（触发条件、前置依赖、奖励、奖励版本等）都会被拒绝。</li>
     * </ol>
     */
    public static ValidationResult validateClientEdit(
            MainlineSnapshot currentActive,
            List<MainlineChapter> proposedChapters,
            boolean allowCommandEdit) {
        ValidationResult base = validateAndBuild(proposedChapters);
        if (!base.ok() || allowCommandEdit) {
            return base;
        }

        MainlineSnapshot current = currentActive == null
                ? MainlineSnapshot.empty()
                : currentActive;
        MainlineSnapshot proposed = base.snapshot();
        List<String> errors = new ArrayList<>(base.errors());

        // 规则 2：含 COMMAND 的既有任务节点整节点冻结。
        // Claim checks include chapter gates and the completion of prerequisite quests.
        Deque<String> pending = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        for (MainlineQuest quest : current.questById().values()) {
            if (quest.hasCommandReward()) {
                pending.add(quest.id());
            }
        }
        while (!pending.isEmpty()) {
            String id = pending.removeFirst();
            if (!visited.add(id)) {
                continue;
            }
            MainlineQuest old = current.questById().get(id);
            MainlineQuest next = proposed.questById().get(id);
            if (old == null || next == null || !old.chapterId().equals(next.chapterId())
                    || !old.requires().equals(next.requires()) || old.requireMode() != next.requireMode()
                    || !old.objectives().equals(next.objectives())) {
                errors.add("禁止修改 COMMAND 奖励的解锁条件: " + id);
                continue;
            }
            MainlineChapter chapter = current.chapterById().get(old.chapterId());
            MainlineChapter replacement = proposed.chapterById().get(old.chapterId());
            if (chapter == null || replacement == null || chapter.minHallLevel() != replacement.minHallLevel()
                    || !chapter.minRank().equals(replacement.minRank())
                    || !chapter.requiredQuests().equals(replacement.requiredQuests())) {
                errors.add("禁止修改 COMMAND 奖励的章节门槛: " + old.chapterId());
                continue;
            }
            pending.addAll(old.requires());
            pending.addAll(chapter.requiredQuests());
        }

        for (MainlineQuest currentQuest : current.questById().values()) {
            if (!currentQuest.hasCommandReward()) {
                continue;
            }
            MainlineQuest proposedQuest = proposed.questById().get(currentQuest.id());
            if (proposedQuest == null) {
                errors.add("客户端编辑（OP2）禁止删除含 COMMAND 奖励的任务节点: "
                        + currentQuest.id());
                continue;
            }
            if (!currentQuest.equals(proposedQuest)) {
                List<String> changed = changedFields(currentQuest, proposedQuest);
                errors.add("客户端编辑（OP2）禁止修改含 COMMAND 奖励的任务节点: "
                        + currentQuest.id() + "（整节点必须原样保留，变更字段: "
                        + String.join(", ", changed) + "）");
            }
        }

        // 规则 1：任何任务（包括新增任务或原本无 COMMAND 的任务）都不能出现新的 COMMAND 奖励。
        for (MainlineQuest proposedQuest : proposed.questById().values()) {
            List<MainlineReward> proposedCommands = commandRewards(proposedQuest);
            if (proposedCommands.isEmpty()) {
                continue;
            }
            MainlineQuest currentQuest = current.questById().get(proposedQuest.id());
            List<MainlineReward> currentCommands = currentQuest == null
                    ? List.of()
                    : commandRewards(currentQuest);
            if (!proposedCommands.equals(currentCommands)) {
                errors.add("客户端编辑（OP2）禁止新增或变更 COMMAND 奖励: "
                        + proposedQuest.id());
            }
        }

        return new ValidationResult(errors.isEmpty(), errors, proposed);
    }

    // Preflight before removing old overrides. Windows device names also apply with extensions.
    public static boolean acceptChapterFile(Set<String> names, String fileName) {
        return fileName.length() <= 255
                && !fileName.matches("(?i)(con|prn|aux|nul|com[1-9]|lpt[1-9])[.].*")
                && names.add(fileName.toLowerCase(java.util.Locale.ROOT));
    }

    private static List<MainlineReward> commandRewards(MainlineQuest quest) {
        List<MainlineReward> commands = new ArrayList<>();
        for (MainlineReward reward : quest.rewards()) {
            if (reward != null && reward.type() == RewardType.COMMAND) {
                commands.add(reward);
            }
        }
        return commands;
    }

    private static List<String> changedFields(MainlineQuest current, MainlineQuest proposed) {
        List<String> changed = new ArrayList<>();
        if (!current.chapterId().equals(proposed.chapterId())) {
            changed.add("chapterId");
        }
        if (!current.title().equals(proposed.title())) {
            changed.add("title");
        }
        if (!current.description().equals(proposed.description())) {
            changed.add("description");
        }
        if (!current.icon().equals(proposed.icon())) {
            changed.add("icon");
        }
        if (current.treeX() != proposed.treeX()) {
            changed.add("treeX");
        }
        if (current.treeY() != proposed.treeY()) {
            changed.add("treeY");
        }
        if (!current.requires().equals(proposed.requires())) {
            changed.add("requires");
        }
        if (current.requireMode() != proposed.requireMode()) {
            changed.add("requireMode");
        }
        if (current.autoClaim() != proposed.autoClaim()) {
            changed.add("autoClaim");
        }
        if (current.rewardVersion() != proposed.rewardVersion()) {
            changed.add("rewardVersion");
        }
        if (!current.objectives().equals(proposed.objectives())) {
            changed.add("objectives");
        }
        if (!current.rewards().equals(proposed.rewards())) {
            changed.add("rewards");
        }
        if (changed.isEmpty()) {
            changed.add("整节点");
        }
        return changed;
    }

    private static String labelId(String id) {
        return id == null || id.isBlank() ? "<空ID>" : id;
    }
}
