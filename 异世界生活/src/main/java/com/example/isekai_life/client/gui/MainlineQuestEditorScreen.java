package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.mainline.MainlineCodec;
import com.example.isekai_life.guild.mainline.MainlineModels;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineObjective;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineQuest;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineReward;
import com.example.isekai_life.guild.mainline.MainlineModels.ObjectiveType;
import com.example.isekai_life.guild.mainline.MainlineModels.RequireMode;
import com.example.isekai_life.guild.mainline.MainlineModels.RewardType;
import com.example.isekai_life.guild.mainline.MainlinePackets;
import com.example.isekai_life.network.NetworkHandler;
import com.google.gson.JsonArray;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import static com.example.isekai_life.client.gui.GuildUiTheme.*;

/**
 * 主线章节/任务表单编辑器：深蓝羊皮纸鎏金风格。
 *
 * <p>章节模式一页完成；任务模式拆成「基础信息 / 前置与目标 / 奖励配置」三页，
 * 切页或切换选中条目前先把输入框内容回写到内存草稿，避免丢失尚未保存的输入。</p>
 */
public class MainlineQuestEditorScreen extends Screen {

    private static final String[] RANK_OPTIONS = {"", "F", "E", "D", "C", "B", "A", "S"};
    private static final String[] REWARD_RANKS = {"E", "D", "C", "B", "A", "S"};
    private static final int[] MILESTONES = {2, 3, 4, 5};
    private static final RewardType[] SAFE_REWARD_TYPES = {
            RewardType.COINS, RewardType.ITEM, RewardType.REPUTATION,
            RewardType.RANK, RewardType.MILESTONE
    };
    private static final int LIST_ROW_H = 15;

    private final Screen parent;
    private final boolean chapterMode;
    private final MainlineChapter chapterOriginal;
    private final String questChapterId;
    private final MainlineQuest questOriginal;
    private final boolean readOnlyQuest;
    private final int treeX;
    private final int treeY;

    private int left, top, w, h;
    private int bottomBtnY;
    private int tab;
    private String notice = "";
    private boolean skipInitSync;

    // 章节草稿
    private boolean newChapter;
    private String chapterIdDraft = "";
    private String chapterTitleDraft = "";
    private String chapterSubtitleDraft = "";
    private String chapterOrderText = "0";
    private String chapterIconDraft = MainlineCodec.DEFAULT_ICON;
    private String chapterMinHallText = "0";
    private int chapterRankIndex;

    // 任务草稿
    private String questIdDraft = "";
    private String questTitleDraft = "";
    private String questDescDraft = "";
    private String questIconDraft = MainlineCodec.DEFAULT_ICON;
    private boolean autoClaim;
    private RequireMode requireMode = RequireMode.ALL;
    private final LinkedHashSet<String> requires = new LinkedHashSet<>();
    private final List<ObjectiveDraft> objectives = new ArrayList<>();
    private final List<RewardDraft> rewards = new ArrayList<>();
    private final List<ReqEntry> requirementEntries = new ArrayList<>();
    private int selectedObjective;
    private int selectedReward;
    private int reqScroll, objScroll, rewScroll;

    // 当前页输入框
    private final List<EditBox> fieldBoxes = new ArrayList<>();
    private EditBox chapterIdBox, chapterTitleBox, chapterSubtitleBox, chapterOrderBox, chapterIconBox, chapterMinHallBox;
    private EditBox questIdBox, questTitleBox, questDescBox, questIconBox;
    private EditBox objectiveTargetBox, objectiveCountBox, objectiveLabelBox;
    private EditBox rewardItemBox, rewardCountBox, rewardCoinsBox, rewardReputationBox;

    // 列表区域
    private int reqListX, reqListY, reqListW, reqListH;
    private int objListX, objListY, objListW, objListH;
    private int rewListX, rewListY, rewListW, rewListH;

    private final List<LabelPos> labels = new ArrayList<>();

    private record LabelPos(String text, int x, int y, int width, int color) {
    }

    private record ReqEntry(String id, String title) {
    }

    private record BtnSpec(String text, Style style, Runnable action) {
    }

    private static final class ObjectiveDraft {
        ObjectiveType type = ObjectiveType.KILL;
        String target = "";
        String countText = "1";
        String label = "";
        boolean consume;
        String fallback = "";
        String dimension = "";
        int x, y, z, radius;
        Integer minY, maxY;
        boolean requireNoSilkTouch;

        static ObjectiveDraft from(MainlineObjective objective) {
            ObjectiveDraft draft = new ObjectiveDraft();
            draft.type = objective.type() == null ? ObjectiveType.KILL : objective.type();
            draft.target = objective.target() == null ? "" : objective.target();
            draft.countText = String.valueOf(objective.count());
            draft.label = objective.label() == null ? "" : objective.label();
            draft.consume = objective.consume();
            draft.fallback = objective.fallback() == null ? "" : objective.fallback();
            draft.dimension = objective.dimension() == null ? "" : objective.dimension();
            draft.x = objective.x();
            draft.y = objective.y();
            draft.z = objective.z();
            draft.radius = objective.radius();
            draft.minY = objective.minY();
            draft.maxY = objective.maxY();
            draft.requireNoSilkTouch = objective.requireNoSilkTouch();
            return draft;
        }
    }

    private static final class RewardDraft {
        RewardType type = RewardType.COINS;
        String item = "";
        String countText = "1";
        String nbt = "";
        String coinsText = "100";
        String reputationText = "10";
        String rank = "E";
        String label = "";
        int milestone = 2;

        static RewardDraft from(MainlineReward reward) {
            if (reward == null || reward.type() == null || reward.type() == RewardType.COMMAND) {
                return null;
            }
            RewardDraft draft = new RewardDraft();
            draft.type = reward.type();
            draft.item = reward.item() == null ? "" : reward.item();
            draft.countText = String.valueOf(Math.max(1, reward.count()));
            draft.nbt = reward.nbt() == null ? "" : reward.nbt();
            draft.coinsText = String.valueOf(Math.max(0L, reward.coins()));
            draft.reputationText = String.valueOf(reward.reputation());
            draft.rank = normalizeRewardRank(reward.rank());
            draft.label = reward.label() == null ? "" : reward.label();
            draft.milestone = clampMilestone(reward.milestone());
            return draft;
        }
    }

    private MainlineQuestEditorScreen(Screen parent, boolean chapterMode, MainlineChapter chapterOriginal,
                                      String questChapterId, MainlineQuest questOriginal,
                                      int defaultTreeX, int defaultTreeY) {
        super(Component.literal("主线任务编辑"));
        this.parent = parent;
        this.chapterMode = chapterMode;
        this.chapterOriginal = chapterOriginal;
        this.questChapterId = questChapterId == null ? "" : questChapterId;
        this.questOriginal = questOriginal;
        this.readOnlyQuest = !chapterMode && questOriginal != null && questOriginal.hasCommandReward();
        this.treeX = questOriginal == null ? defaultTreeX : questOriginal.treeX();
        this.treeY = questOriginal == null ? defaultTreeY : questOriginal.treeY();
        if (chapterMode) {
            loadChapterDraft();
        } else {
            loadQuestDraft();
        }
    }

    /** 打开任务表单；existingOrNull 为 null 表示新建任务。 */
    public static MainlineQuestEditorScreen forQuest(Screen parent, String chapterId,
                                                     MainlineQuest existingOrNull,
                                                     int defaultTreeX, int defaultTreeY) {
        return new MainlineQuestEditorScreen(parent, false, null,
                chapterId, existingOrNull, defaultTreeX, defaultTreeY);
    }

    /** 打开章节表单；existingOrNull 为 null 表示新建章节。 */
    public static MainlineQuestEditorScreen forChapter(Screen parent, MainlineChapter existingOrNull) {
        return new MainlineQuestEditorScreen(parent, true, existingOrNull, "", null, 0, 0);
    }

    // ------------------------------------------------------------------
    // 草稿装载
    // ------------------------------------------------------------------

    private void loadChapterDraft() {
        if (chapterOriginal == null) {
            newChapter = true;
            String base = "chapter_" + (ClientMainlineCache.chapters().size() + 1);
            Set<String> used = new LinkedHashSet<>();
            for (MainlineChapter chapter : ClientMainlineCache.chapters()) {
                if (chapter != null) {
                    used.add(chapter.id());
                }
            }
            int n = ClientMainlineCache.chapters().size() + 1;
            String candidate = base;
            while (used.contains(candidate)) {
                n++;
                candidate = "chapter_" + n;
            }
            chapterIdDraft = candidate;
            chapterOrderText = String.valueOf(ClientMainlineCache.chapters().size() + 1);
            chapterTitleDraft = "";
            chapterSubtitleDraft = "";
            chapterIconDraft = MainlineCodec.DEFAULT_ICON;
            chapterMinHallText = "0";
            chapterRankIndex = 0;
        } else {
            newChapter = false;
            chapterIdDraft = chapterOriginal.id();
            chapterTitleDraft = chapterOriginal.title();
            chapterSubtitleDraft = chapterOriginal.subtitle();
            chapterOrderText = String.valueOf(chapterOriginal.order());
            chapterIconDraft = chapterOriginal.icon() == null || chapterOriginal.icon().isBlank()
                    ? MainlineCodec.DEFAULT_ICON : chapterOriginal.icon();
            chapterMinHallText = String.valueOf(Math.max(0, chapterOriginal.minHallLevel()));
            chapterRankIndex = rankIndex(chapterOriginal.minRank());
        }
    }

    private void loadQuestDraft() {
        if (questOriginal == null) {
            questIdDraft = generateQuestId();
            questTitleDraft = "";
            questDescDraft = "";
            questIconDraft = MainlineCodec.DEFAULT_ICON;
            autoClaim = false;
            requireMode = RequireMode.ALL;
            objectives.add(new ObjectiveDraft());
            return;
        }
        questIdDraft = questOriginal.id();
        questTitleDraft = questOriginal.title();
        questDescDraft = questOriginal.description();
        questIconDraft = questOriginal.icon() == null || questOriginal.icon().isBlank()
                ? MainlineCodec.DEFAULT_ICON : questOriginal.icon();
        autoClaim = questOriginal.autoClaim();
        requireMode = questOriginal.requireMode() == null ? RequireMode.ALL : questOriginal.requireMode();

        Set<String> valid = allQuestIds();
        valid.remove(questIdDraft);
        for (String id : questOriginal.requires()) {
            if (id != null && !id.isBlank() && valid.contains(id)) {
                requires.add(id);
            }
        }
        for (MainlineObjective objective : questOriginal.objectives()) {
            if (objective != null) {
                objectives.add(ObjectiveDraft.from(objective));
            }
        }
        if (objectives.isEmpty()) {
            objectives.add(new ObjectiveDraft());
        }
        for (MainlineReward reward : questOriginal.rewards()) {
            RewardDraft draft = RewardDraft.from(reward);
            if (draft != null) {
                rewards.add(draft);
            }
        }
    }

    private String generateQuestId() {
        String base = questChapterId.isBlank() ? "chapter" : questChapterId;
        Set<String> used = allQuestIds();
        MainlineChapter chapter = findChapter(ClientMainlineCache.chapters(), questChapterId);
        int n = chapter == null ? 1 : chapter.quests().size() + 1;
        String candidate = base + "_q" + n;
        while (used.contains(candidate)) {
            n++;
            candidate = base + "_q" + n;
        }
        return candidate;
    }

    private static Set<String> allQuestIds() {
        Set<String> ids = new LinkedHashSet<>();
        for (MainlineChapter chapter : ClientMainlineCache.chapters()) {
            if (chapter == null) {
                continue;
            }
            for (MainlineQuest quest : chapter.quests()) {
                if (quest != null) {
                    ids.add(quest.id());
                }
            }
        }
        return ids;
    }

    private static MainlineChapter findChapter(List<MainlineChapter> chapters, String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        for (MainlineChapter chapter : chapters) {
            if (chapter != null && id.equals(chapter.id())) {
                return chapter;
            }
        }
        return null;
    }

    private static int findChapterIndex(List<MainlineChapter> chapters, String id) {
        if (id == null || id.isBlank()) {
            return -1;
        }
        for (int i = 0; i < chapters.size(); i++) {
            MainlineChapter chapter = chapters.get(i);
            if (chapter != null && id.equals(chapter.id())) {
                return i;
            }
        }
        return -1;
    }

    // ------------------------------------------------------------------
    // 界面构建
    // ------------------------------------------------------------------

    @Override
    protected void init() {
        if (!skipInitSync) {
            syncInputsToDraft();
        }
        skipInitSync = false;

        w = Math.max(200, Math.min(width - 20, 440));
        h = Math.max(170, Math.min(height - 20, 290));
        left = (width - w) / 2;
        top = (height - h) / 2;
        bottomBtnY = top + h - 25;

        fieldBoxes.clear();
        labels.clear();
        clearBoxRefs();
        reqListX = reqListY = reqListW = reqListH = 0;
        objListX = objListY = objListW = objListH = 0;
        rewListX = rewListY = rewListW = rewListH = 0;

        if (!chapterMode) {
            rebuildRequirementEntries();
        }
        if (readOnlyQuest) {
            buildBottomBar();
            return;
        }
        if (chapterMode) {
            buildChapterPage();
        } else {
            buildTabs();
            if (tab == 0) {
                buildQuestBasePage();
            } else if (tab == 1) {
                buildObjectivePage();
            } else {
                buildRewardPage();
            }
        }
        buildBottomBar();
    }

    private void clearBoxRefs() {
        chapterIdBox = chapterTitleBox = chapterSubtitleBox = chapterOrderBox = chapterIconBox = chapterMinHallBox = null;
        questIdBox = questTitleBox = questDescBox = questIconBox = null;
        objectiveTargetBox = objectiveCountBox = objectiveLabelBox = null;
        rewardItemBox = rewardCountBox = rewardCoinsBox = rewardReputationBox = null;
    }

    private void rebuildRequirementEntries() {
        requirementEntries.clear();
        String selfId = questIdDraft == null ? "" : questIdDraft.trim();
        for (MainlineChapter chapter : ClientMainlineCache.chapters()) {
            if (chapter == null) {
                continue;
            }
            for (MainlineQuest quest : chapter.quests()) {
                if (quest == null || selfId.equals(quest.id())) {
                    continue;
                }
                String title = quest.title() == null || quest.title().isBlank()
                        ? quest.id() : quest.title().trim();
                requirementEntries.add(new ReqEntry(quest.id(), title));
            }
        }
    }

    private void buildTabs() {
        String[] names = {"基础信息", "前置与目标", "奖励配置"};
        int gap = 3;
        int tw = Math.max(40, (w - 20 - gap * 2) / 3);
        int x = left + 10;
        int y = top + 21;
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            addButton(x, y, tw, names[i], tab == i ? Style.SELECTED : Style.NORMAL, () -> switchTab(index));
            x += tw + gap;
        }
    }

    private void buildChapterPage() {
        int contentTop = top + 26;
        int contentBottom = bottomBtnY - 4;
        int step = Math.max(18, Math.min(25, (contentBottom - contentTop) / 7));
        int labelX = left + 10;
        int labelW = 56;
        int boxX = left + 70;
        int boxW = Math.max(80, w - 80);
        int y = contentTop + 1;

        int boxY = y + (step - 13) / 2;
        chapterIdBox = addField(boxX, boxY, boxW, chapterIdDraft, 64, newChapter);
        addLabel("章节 ID", labelX, boxY + 2, labelW, MUTED);
        y += step;

        boxY = y + (step - 13) / 2;
        chapterTitleBox = addField(boxX, boxY, boxW, chapterTitleDraft, 128, true);
        addLabel("章节标题", labelX, boxY + 2, labelW, MUTED);
        y += step;

        boxY = y + (step - 13) / 2;
        chapterSubtitleBox = addField(boxX, boxY, boxW, chapterSubtitleDraft, 128, true);
        addLabel("副标题", labelX, boxY + 2, labelW, MUTED);
        y += step;

        boxY = y + (step - 13) / 2;
        chapterOrderBox = addField(boxX, boxY, Math.min(90, boxW), chapterOrderText, 12, true);
        addLabel("排序号", labelX, boxY + 2, labelW, MUTED);
        y += step;

        boxY = y + (step - 13) / 2;
        int pickerW = 54;
        int iconW = Math.max(40, boxW - pickerW - 4);
        chapterIconBox = addField(boxX, boxY, iconW, chapterIconDraft, 128, true);
        addLabel("图标 ID", labelX, boxY + 2, labelW, MUTED);
        addButton(boxX + iconW + 4, y + (step - 18) / 2, pickerW, "选图标", Style.NORMAL,
                () -> openItemPicker(value -> chapterIconDraft = value));
        y += step;

        boxY = y + (step - 13) / 2;
        chapterMinHallBox = addField(boxX, boxY, Math.min(90, boxW), chapterMinHallText, 12, true);
        addLabel("最低大厅等级", labelX, boxY + 2, labelW, MUTED);
        y += step;

        int btnY = y + (step - 18) / 2;
        addButton(boxX, btnY, Math.min(180, boxW), rankButtonText(chapterRankIndex), Style.NORMAL,
                () -> applyRebuild(() -> {
                    chapterRankIndex = (chapterRankIndex + 1) % RANK_OPTIONS.length;
                    notice = "";
                }));
        addLabel("最低评级", labelX, btnY + 5, labelW, MUTED);
    }

    private void buildQuestBasePage() {
        int contentTop = top + 44;
        int contentBottom = bottomBtnY - 4;
        int step = Math.max(18, Math.min(25, (contentBottom - contentTop) / 7));
        int labelX = left + 10;
        int labelW = 58;
        int boxX = left + 74;
        int boxW = Math.max(80, w - 84);
        int y = contentTop + 1;

        int boxY = y + (step - 13) / 2;
        questIdBox = addField(boxX, boxY, boxW, questIdDraft, 64, questOriginal == null);
        addLabel("任务 ID", labelX, boxY + 2, labelW, MUTED);
        y += step;

        boxY = y + (step - 13) / 2;
        questTitleBox = addField(boxX, boxY, boxW, questTitleDraft, 128, true);
        addLabel("标题", labelX, boxY + 2, labelW, MUTED);
        y += step;

        boxY = y + (step - 13) / 2;
        questDescBox = addField(boxX, boxY, boxW, questDescDraft, 512, true);
        addLabel("描述", labelX, boxY + 2, labelW, MUTED);
        y += step;

        boxY = y + (step - 13) / 2;
        int pickerW = 54;
        int iconW = Math.max(40, boxW - pickerW - 4);
        questIconBox = addField(boxX, boxY, iconW, questIconDraft, 128, true);
        addLabel("图标 ID", labelX, boxY + 2, labelW, MUTED);
        addButton(boxX + iconW + 4, y + (step - 18) / 2, pickerW, "选图标", Style.NORMAL,
                () -> openItemPicker(value -> questIconDraft = value));
        y += step;

        addLabel("节点坐标", labelX, y + (step - 9) / 2, labelW, MUTED);
        addLabel("X: " + treeX + "    Y: " + treeY, boxX, y + (step - 9) / 2, boxW, GOLD);
        y += step;

        int btnY = y + (step - 18) / 2;
        addButton(boxX, btnY, boxW, "达标自动领奖：" + (autoClaim ? "开" : "关"),
                autoClaim ? Style.SELECTED : Style.NORMAL,
                () -> applyRebuild(() -> {
                    autoClaim = !autoClaim;
                    notice = "";
                }));
        addLabel("自动领奖", labelX, btnY + 5, labelW, MUTED);
        y += step;

        btnY = y + (step - 18) / 2;
        addButton(boxX, btnY, boxW, "前置模式：" + (requireMode == RequireMode.ALL ? "全部满足" : "任意满足"),
                requireMode == RequireMode.ANY ? Style.SELECTED : Style.NORMAL,
                () -> applyRebuild(() -> {
                    requireMode = requireMode == RequireMode.ALL ? RequireMode.ANY : RequireMode.ALL;
                    notice = "";
                }));
        addLabel("前置模式", labelX, btnY + 5, labelW, MUTED);
    }

    private void buildObjectivePage() {
        int contentTop = top + 44;
        int contentBottom = bottomBtnY - 4;
        int avail = Math.max(70, contentBottom - contentTop);
        int innerW = Math.max(160, w - 20);
        int reqW = Math.max(88, Math.min(132, (innerW - 12) * 32 / 100));
        int reqX = left + 10;
        reqListX = reqX;
        reqListY = contentTop + 14;
        reqListW = reqW;
        reqListH = Math.max(24, contentBottom - reqListY);
        addLabel("前置任务", reqX, contentTop + 3, reqW, GOLD);

        int rightX = reqX + reqW + 8;
        int rightW = Math.max(100, left + w - 10 - rightX);
        int btnW = Math.max(40, Math.min(72, (rightW - 3) / 2));
        int addX = rightX + rightW - (btnW * 2 + 3);
        addButton(addX, contentTop, btnW, "+ 添加目标", Style.NORMAL, this::addObjective);
        addButton(addX + btnW + 3, contentTop, btnW, "- 删除目标", Style.NORMAL, this::removeObjective);
        addLabel("目标 " + (objectives.isEmpty() ? 0 : selectedObjective + 1) + "/" + objectives.size(),
                rightX, contentTop + 5, Math.max(20, addX - rightX - 3), GOLD);

        int rowStep = avail >= 190 ? 23 : 21;
        int listTop = contentTop + 21;
        int listH = Math.max(20, Math.min(72, avail - 21 - rowStep * 4 - 6));
        objListX = rightX;
        objListY = listTop;
        objListW = rightW;
        objListH = listH;
        int y = listTop + listH + 4;
        ObjectiveDraft draft = currentObjective();
        if (draft == null) {
            return;
        }

        int labelX = rightX;
        int fieldX = rightX + 40;
        int fieldW = Math.max(40, rightW - 40);

        int btnY = y + (rowStep - 18) / 2;
        addButton(fieldX, btnY, fieldW, "类型：" + objectiveLabel(draft.type), Style.NORMAL,
                () -> applyRebuild(() -> {
                    ObjectiveDraft current = currentObjective();
                    if (current != null) {
                        current.type = nextObjectiveType(current.type);
                    }
                    notice = "";
                }));
        addLabel("类型", labelX, btnY + 5, 36, MUTED);
        y += rowStep;

        int boxY = y + (rowStep - 13) / 2;
        boolean pick = hasItemPicker(draft.type);
        int pickW = 48;
        int boxW = fieldW - (pick ? pickW + 3 : 0);
        objectiveTargetBox = addField(fieldX, boxY, Math.max(30, boxW), draft.target, 128, true);
        addLabel("目标值", labelX, boxY + 2, 36, MUTED);
        if (pick) {
            final ObjectiveDraft picked = draft;
            addButton(fieldX + boxW + 3, y + (rowStep - 18) / 2, pickW, "选物品", Style.NORMAL,
                    () -> openItemPicker(value -> picked.target = value));
        }
        y += rowStep;

        boxY = y + (rowStep - 13) / 2;
        objectiveCountBox = addField(fieldX, boxY, 44, draft.countText, 12, true);
        addLabel("数量", labelX, boxY + 2, 36, MUTED);
        if (draft.type == ObjectiveType.COLLECT && fieldW > 100) {
            int consumeX = fieldX + 50;
            int consumeW = Math.max(50, fieldX + fieldW - consumeX);
            addButton(consumeX, y + (rowStep - 18) / 2, consumeW,
                    "交付扣除：" + (draft.consume ? "开" : "关"),
                    draft.consume ? Style.SELECTED : Style.NORMAL,
                    () -> applyRebuild(() -> {
                        ObjectiveDraft current = currentObjective();
                        if (current != null && current.type == ObjectiveType.COLLECT) {
                            current.consume = !current.consume;
                        }
                        notice = "";
                    }));
        }
        y += rowStep;

        boxY = y + (rowStep - 13) / 2;
        objectiveLabelBox = addField(fieldX, boxY, fieldW, draft.label, 128, true);
        addLabel("显示名", labelX, boxY + 2, 36, MUTED);
    }

    private void buildRewardPage() {
        int contentTop = top + 44;
        int contentBottom = bottomBtnY - 4;
        int avail = Math.max(70, contentBottom - contentTop);
        int innerW = Math.max(160, w - 20);
        int btnW = Math.max(40, Math.min(76, (innerW - 3) / 2));
        int addX = left + w - 10 - (btnW * 2 + 3);
        addButton(addX, contentTop, btnW, "+ 添加奖励", Style.NORMAL, this::addReward);
        addButton(addX + btnW + 3, contentTop, btnW, "- 删除奖励", Style.NORMAL, this::removeReward);
        addLabel("奖励列表 " + (rewards.isEmpty() ? 0 : selectedReward + 1) + "/" + rewards.size(),
                left + 10, contentTop + 5, Math.max(20, addX - left - 13), GOLD);

        RewardDraft draft = currentReward();
        int rowStep = avail >= 190 ? 23 : 21;
        int dynamicRows = draft != null && draft.type == RewardType.ITEM ? 2 : 1;
        int listTop = contentTop + 21;
        int listH = Math.max(24, Math.min(84, avail - 21 - rowStep * (1 + dynamicRows) - 6));
        rewListX = left + 10;
        rewListY = listTop;
        rewListW = innerW;
        rewListH = listH;
        int y = listTop + listH + 4;
        if (draft == null) {
            addLabel("暂无奖励，点击右上角添加", left + 10, y + 4, innerW, MUTED);
            return;
        }

        int labelX = left + 10;
        int fieldX = left + 72;
        int fieldW = Math.max(60, innerW - 62);

        int btnY = y + (rowStep - 18) / 2;
        addButton(fieldX, btnY, fieldW, "奖励类型：" + rewardLabel(draft.type), Style.NORMAL,
                () -> applyRebuild(() -> {
                    RewardDraft current = currentReward();
                    if (current != null) {
                        current.type = nextRewardType(current.type);
                    }
                    notice = "";
                }));
        addLabel("奖励类型", labelX, btnY + 5, 58, MUTED);
        y += rowStep;

        if (draft.type == RewardType.COINS) {
            int boxY = y + (rowStep - 13) / 2;
            rewardCoinsBox = addField(fieldX, boxY, Math.min(180, fieldW), draft.coinsText, 12, true);
            addLabel("铜币数量", labelX, boxY + 2, 58, MUTED);
        } else if (draft.type == RewardType.ITEM) {
            int boxY = y + (rowStep - 13) / 2;
            int pickW = 48;
            int boxW = Math.max(30, fieldW - pickW - 3);
            rewardItemBox = addField(fieldX, boxY, boxW, draft.item, 128, true);
            addLabel("物品 ID", labelX, boxY + 2, 58, MUTED);
            final RewardDraft picked = draft;
            addButton(fieldX + boxW + 3, y + (rowStep - 18) / 2, pickW, "选物品", Style.NORMAL,
                    () -> openItemPicker(value -> picked.item = value));
            y += rowStep;

            boxY = y + (rowStep - 13) / 2;
            rewardCountBox = addField(fieldX, boxY, 70, draft.countText, 12, true);
            addLabel("数量", labelX, boxY + 2, 58, MUTED);
        } else if (draft.type == RewardType.REPUTATION) {
            int boxY = y + (rowStep - 13) / 2;
            rewardReputationBox = addField(fieldX, boxY, Math.min(180, fieldW), draft.reputationText, 12, true);
            addLabel("声望值", labelX, boxY + 2, 58, MUTED);
        } else if (draft.type == RewardType.RANK) {
            addButton(fieldX, y + (rowStep - 18) / 2, Math.min(160, fieldW),
                    "目标评级：" + normalizeRewardRank(draft.rank), Style.NORMAL,
                    () -> applyRebuild(() -> {
                        RewardDraft current = currentReward();
                        if (current != null) {
                            current.rank = nextRewardRank(current.rank);
                        }
                        notice = "";
                    }));
            addLabel("晋升评级", labelX, y + (rowStep - 9) / 2, 58, MUTED);
        } else {
            addButton(fieldX, y + (rowStep - 18) / 2, Math.min(180, fieldW),
                    "大厅里程碑 " + clampMilestone(draft.milestone) + " 级", Style.NORMAL,
                    () -> applyRebuild(() -> {
                        RewardDraft current = currentReward();
                        if (current != null) {
                            current.milestone = nextMilestone(current.milestone);
                        }
                        notice = "";
                    }));
            addLabel("里程碑等级", labelX, y + (rowStep - 9) / 2, 58, MUTED);
        }
    }

    private void buildBottomBar() {
        List<BtnSpec> specs = new ArrayList<>();
        if (readOnlyQuest) {
            specs.add(new BtnSpec("返回", Style.NORMAL, this::backToParent));
        } else if (chapterMode) {
            specs.add(new BtnSpec("保存章节", Style.PRIMARY, this::saveChapter));
            if (chapterOriginal != null) {
                specs.add(new BtnSpec(confirmDeleteChapter ? "确认删除章节？" : "删除章节",
                        confirmDeleteChapter ? Style.SELECTED : Style.NORMAL, this::clickDeleteChapter));
            }
            specs.add(new BtnSpec("取消", Style.NORMAL, this::backToParent));
        } else {
            specs.add(new BtnSpec("保存任务", Style.PRIMARY, this::saveQuest));
            if (questOriginal != null && !questOriginal.hasCommandReward()) {
                specs.add(new BtnSpec(confirmDeleteQuest ? "确认删除任务？" : "删除任务",
                        confirmDeleteQuest ? Style.SELECTED : Style.NORMAL, this::clickDeleteQuest));
            }
            specs.add(new BtnSpec("返回", Style.NORMAL, this::backToParent));
        }
        int gap = 4;
        int n = specs.size();
        int usable = Math.max(80, w - 20);
        int bw = Math.min(104, Math.max(46, (usable - gap * (n - 1)) / Math.max(1, n)));
        int total = bw * n + gap * (n - 1);
        int x = left + (w - total) / 2;
        for (BtnSpec spec : specs) {
            addButton(x, bottomBtnY, bw, spec.text, spec.style, spec.action);
            x += bw + gap;
        }
    }

    private GoldButton addButton(int x, int y, int width, String text, Style style, Runnable action) {
        GoldButton button = new GoldButton(x, y, Math.max(20, width), text, style, action);
        addRenderableWidget(button);
        return button;
    }

    private EditBox addField(int x, int y, int width, String value, int maxLength, boolean editable) {
        EditBox box = new EditBox(font, x, y, Math.max(20, width), 13, Component.empty());
        box.setBordered(false);
        box.setMaxLength(maxLength);
        box.setEditable(editable);
        box.setValue(value == null ? "" : value);
        box.setTextColor(PAPER);
        box.setTextColorUneditable(MUTED);
        addRenderableWidget(box);
        fieldBoxes.add(box);
        return box;
    }

    private void addLabel(String text, int x, int y, int width, int color) {
        labels.add(new LabelPos(text == null ? "" : text, x, y, Math.max(1, width), color));
    }

    // ------------------------------------------------------------------
    // 输入回写与状态切换
    // ------------------------------------------------------------------

    private void syncInputsToDraft() {
        if (readOnlyQuest) {
            return;
        }
        if (chapterMode) {
            if (chapterIdBox != null) {
                chapterIdDraft = chapterIdBox.getValue();
                chapterTitleDraft = chapterTitleBox.getValue();
                chapterSubtitleDraft = chapterSubtitleBox.getValue();
                chapterOrderText = chapterOrderBox.getValue();
                chapterIconDraft = chapterIconBox.getValue();
                chapterMinHallText = chapterMinHallBox.getValue();
            }
            return;
        }
        if (questIdBox != null) {
            questIdDraft = questIdBox.getValue();
            questTitleDraft = questTitleBox.getValue();
            questDescDraft = questDescBox.getValue();
            questIconDraft = questIconBox.getValue();
        }
        if (tab == 1) {
            ObjectiveDraft draft = currentObjective();
            if (draft != null) {
                if (objectiveTargetBox != null) {
                    draft.target = objectiveTargetBox.getValue();
                }
                if (objectiveCountBox != null) {
                    draft.countText = objectiveCountBox.getValue();
                }
                if (objectiveLabelBox != null) {
                    draft.label = objectiveLabelBox.getValue();
                }
            }
        } else if (tab == 2) {
            RewardDraft draft = currentReward();
            if (draft != null) {
                if (rewardItemBox != null) {
                    draft.item = rewardItemBox.getValue();
                }
                if (rewardCountBox != null) {
                    draft.countText = rewardCountBox.getValue();
                }
                if (rewardCoinsBox != null) {
                    draft.coinsText = rewardCoinsBox.getValue();
                }
                if (rewardReputationBox != null) {
                    draft.reputationText = rewardReputationBox.getValue();
                }
            }
        }
    }

    /** 先回写当前输入，再变更草稿状态并重建控件；init 不再用旧控件覆盖新选中项。 */
    private void applyRebuild(Runnable change) {
        syncInputsToDraft();
        change.run();
        skipInitSync = true;
        rebuildWidgets();
    }

    private void switchTab(int next) {
        if (next == tab) {
            return;
        }
        applyRebuild(() -> {
            tab = next;
            confirmDeleteChapter = false;
            confirmDeleteQuest = false;
            notice = "";
        });
    }

    private void openItemPicker(Consumer<String> onPicked) {
        syncInputsToDraft();
        skipInitSync = true;
        // 传空过滤词：打开即是全量物品列表，当前值不在选择器中预先筛掉其他物品。
        Minecraft.getInstance().setScreen(new MainlineItemPickerScreen(this, "", value -> {
            if (value != null && !value.isBlank()) {
                onPicked.accept(value.trim());
            }
        }));
    }

    private ObjectiveDraft currentObjective() {
        if (selectedObjective < 0 || selectedObjective >= objectives.size()) {
            return null;
        }
        return objectives.get(selectedObjective);
    }

    private RewardDraft currentReward() {
        if (selectedReward < 0 || selectedReward >= rewards.size()) {
            return null;
        }
        return rewards.get(selectedReward);
    }

    private boolean confirmDeleteChapter;
    private boolean confirmDeleteQuest;

    private void addObjective() {
        if (objectives.size() >= 8) {
            notice = "最多添加 8 条目标";
            return;
        }
        applyRebuild(() -> {
            objectives.add(new ObjectiveDraft());
            selectedObjective = objectives.size() - 1;
            objScroll = Math.max(0, selectedObjective * LIST_ROW_H - objListH + LIST_ROW_H);
            notice = "";
        });
    }

    private void removeObjective() {
        if (objectives.size() <= 1) {
            notice = "至少保留 1 条目标";
            return;
        }
        applyRebuild(() -> {
            if (selectedObjective >= 0 && selectedObjective < objectives.size()) {
                objectives.remove(selectedObjective);
            }
            selectedObjective = Math.max(0, Math.min(selectedObjective, objectives.size() - 1));
            objScroll = Math.max(0, selectedObjective * LIST_ROW_H - objListH + LIST_ROW_H);
            notice = "";
        });
    }

    private void addReward() {
        if (rewards.size() >= 8) {
            notice = "最多添加 8 条奖励";
            return;
        }
        applyRebuild(() -> {
            rewards.add(new RewardDraft());
            selectedReward = rewards.size() - 1;
            rewScroll = Math.max(0, selectedReward * LIST_ROW_H - rewListH + LIST_ROW_H);
            notice = "";
        });
    }

    private void removeReward() {
        if (rewards.isEmpty()) {
            notice = "暂无可删除的奖励";
            return;
        }
        applyRebuild(() -> {
            if (selectedReward >= 0 && selectedReward < rewards.size()) {
                rewards.remove(selectedReward);
            }
            selectedReward = rewards.isEmpty() ? 0 : Math.max(0, Math.min(selectedReward, rewards.size() - 1));
            rewScroll = Math.max(0, selectedReward * LIST_ROW_H - rewListH + LIST_ROW_H);
            notice = "";
        });
    }

    private void backToParent() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public void onClose() {
        backToParent();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------
    // 保存 / 删除
    // ------------------------------------------------------------------

    private void saveChapter() {
        syncInputsToDraft();
        String id = newChapter ? chapterIdDraft.trim() : chapterOriginal.id();
        if (id.isBlank()) {
            notice = "请填写章节 ID";
            return;
        }
        String title = chapterTitleDraft.trim();
        if (title.isBlank()) {
            notice = "请填写章节标题";
            return;
        }
        List<MainlineChapter> current = ClientMainlineCache.chapters();
        List<MainlineChapter> next = new ArrayList<>();
        int replaceIndex = -1;
        for (MainlineChapter chapter : current) {
            if (chapter == null) {
                continue;
            }
            if (!newChapter && chapter.id().equals(chapterOriginal.id())) {
                replaceIndex = next.size();
            }
            next.add(chapter);
        }
        if (newChapter) {
            for (MainlineChapter chapter : next) {
                if (id.equals(chapter.id())) {
                    notice = "章节 ID 已存在";
                    return;
                }
            }
        } else if (replaceIndex < 0) {
            notice = "章节已不存在";
            return;
        }

        int order = parseInt(chapterOrderText, 0);
        int minHall = Math.max(0, parseInt(chapterMinHallText, 0));
        String icon = chapterIconDraft == null || chapterIconDraft.isBlank()
                ? MainlineCodec.DEFAULT_ICON : chapterIconDraft.trim();
        String rank = RANK_OPTIONS[Math.max(0, Math.min(RANK_OPTIONS.length - 1, chapterRankIndex))];
        MainlineChapter built;
        if (newChapter) {
            built = new MainlineChapter(id, order, title, chapterSubtitleDraft.trim(), icon,
                    minHall, rank, List.of(), List.of());
            next.add(built);
        } else {
            MainlineChapter base = next.get(replaceIndex);
            built = new MainlineChapter(id, order, title, chapterSubtitleDraft.trim(), icon,
                    minHall, rank, base.requiredQuests(), base.quests());
            next.set(replaceIndex, built);
        }
        sendChapters(next);
    }

    private void clickDeleteChapter() {
        if (chapterOriginal == null) {
            return;
        }
        if (ClientMainlineCache.chapters().size() <= 1) {
            notice = "至少保留一个章节";
            return;
        }
        if (!confirmDeleteChapter) {
            applyRebuild(() -> {
                confirmDeleteChapter = true;
                confirmDeleteQuest = false;
                notice = "";
            });
            return;
        }
        List<MainlineChapter> current = ClientMainlineCache.chapters();
        if (current.size() <= 1) {
            notice = "至少保留一个章节";
            return;
        }
        List<MainlineChapter> next = new ArrayList<>();
        boolean removed = false;
        for (MainlineChapter chapter : current) {
            if (chapter == null) {
                continue;
            }
            if (chapter.id().equals(chapterOriginal.id())) {
                removed = true;
                continue;
            }
            next.add(chapter);
        }
        if (!removed) {
            notice = "章节已不存在";
            return;
        }
        sendChapters(next);
    }

    private void saveQuest() {
        syncInputsToDraft();
        String questId = questOriginal == null ? questIdDraft.trim() : questOriginal.id();
        if (questId.isBlank()) {
            notice = "请填写任务 ID";
            return;
        }
        String title = questTitleDraft.trim();
        if (title.isBlank()) {
            notice = "请填写任务标题";
            return;
        }
        if (objectives.isEmpty()) {
            notice = "至少需要 1 条目标";
            return;
        }
        List<MainlineChapter> current = ClientMainlineCache.chapters();
        int chapterIndex = findChapterIndex(current, questChapterId);
        if (chapterIndex < 0) {
            notice = "所属章节已不存在";
            return;
        }
        for (MainlineChapter chapter : current) {
            if (chapter == null) {
                continue;
            }
            for (MainlineQuest quest : chapter.quests()) {
                if (quest == null) {
                    continue;
                }
                if (questOriginal != null && quest.id().equals(questOriginal.id())) {
                    continue;
                }
                if (quest.id().equals(questId)) {
                    notice = "任务 ID 已存在";
                    return;
                }
            }
        }
        for (RewardDraft reward : rewards) {
            if (reward.type == RewardType.ITEM && (reward.item == null || reward.item.isBlank())) {
                notice = "请填写奖励物品 ID";
                return;
            }
        }

        Set<String> validIds = allQuestIds();
        validIds.remove(questId);
        if (questOriginal != null) {
            validIds.remove(questOriginal.id());
        }
        requires.removeIf(id -> id == null || id.equals(questId) || !validIds.contains(id));

        String icon = questIconDraft == null || questIconDraft.isBlank()
                ? MainlineCodec.DEFAULT_ICON : questIconDraft.trim();
        int rewardVersion = questOriginal == null ? 1 : Math.max(1, questOriginal.rewardVersion());
        MainlineQuest built = new MainlineQuest(questId, questChapterId, title, questDescDraft.trim(),
                icon, treeX, treeY, new ArrayList<>(requires), requireMode, autoClaim, rewardVersion,
                buildObjectives(), buildRewards());

        MainlineChapter chapter = current.get(chapterIndex);
        List<MainlineQuest> nextQuests = new ArrayList<>();
        boolean replaced = false;
        for (MainlineQuest quest : chapter.quests()) {
            if (quest == null) {
                continue;
            }
            if (questOriginal != null && quest.id().equals(questOriginal.id())) {
                nextQuests.add(built);
                replaced = true;
            } else {
                nextQuests.add(quest);
            }
        }
        if (questOriginal != null && !replaced) {
            notice = "任务已不存在";
            return;
        }
        if (questOriginal == null) {
            nextQuests.add(built);
        }
        MainlineChapter nextChapter = new MainlineChapter(chapter.id(), chapter.order(), chapter.title(),
                chapter.subtitle(), chapter.icon(), chapter.minHallLevel(), chapter.minRank(),
                chapter.requiredQuests(), nextQuests);
        List<MainlineChapter> next = new ArrayList<>(current);
        next.set(chapterIndex, nextChapter);
        sendChapters(next);
    }

    private List<MainlineObjective> buildObjectives() {
        List<MainlineObjective> built = new ArrayList<>();
        for (ObjectiveDraft draft : objectives) {
            ObjectiveType type = draft.type == null ? ObjectiveType.KILL : draft.type;
            int count = Math.max(1, parseInt(draft.countText, 1));
            built.add(new MainlineObjective(
                    type,
                    draft.target == null ? "" : draft.target.trim(),
                    count,
                    draft.fallback == null ? "" : draft.fallback,
                    type == ObjectiveType.COLLECT && draft.consume,
                    draft.dimension == null ? "" : draft.dimension,
                    draft.x, draft.y, draft.z, draft.radius,
                    draft.minY, draft.maxY, draft.requireNoSilkTouch,
                    draft.label == null ? "" : draft.label.trim()));
        }
        return built;
    }

    private List<MainlineReward> buildRewards() {
        List<MainlineReward> built = new ArrayList<>();
        for (RewardDraft draft : rewards) {
            RewardType type = draft.type == null ? RewardType.COINS : draft.type;
            if (type == RewardType.COMMAND) {
                type = RewardType.COINS;
            }
            int count = Math.max(1, parseInt(draft.countText, 1));
            long coins = Math.max(0L, parseLong(draft.coinsText, 0L));
            int reputation = parseInt(draft.reputationText, 0);
            String rank = normalizeRewardRank(draft.rank);
            int milestone = clampMilestone(draft.milestone);
            String label = draft.label == null ? "" : draft.label.trim();
            String item = draft.item == null ? "" : draft.item.trim();
            switch (type) {
                case ITEM -> built.add(new MainlineReward(type, item, count,
                        draft.nbt == null ? "" : draft.nbt, 0L, 0, "", 0, "", label));
                case REPUTATION -> built.add(new MainlineReward(type, "", 1, "", 0L,
                        reputation, "", 0, "", label));
                case RANK -> built.add(new MainlineReward(type, "", 1, "", 0L,
                        0, rank, 0, "", label));
                case MILESTONE -> built.add(new MainlineReward(type, "", 1, "", 0L,
                        0, "", milestone, "", label));
                case COINS -> built.add(new MainlineReward(type, "", 1, "",
                        coins, 0, "", 0, "", label));
                default -> built.add(new MainlineReward(RewardType.COINS, "", 1, "",
                        coins, 0, "", 0, "", label));
            }
        }
        return built;
    }

    private void clickDeleteQuest() {
        if (questOriginal == null || questOriginal.hasCommandReward()) {
            return;
        }
        if (!confirmDeleteQuest) {
            applyRebuild(() -> {
                confirmDeleteQuest = true;
                confirmDeleteChapter = false;
                notice = "";
            });
            return;
        }
        List<MainlineChapter> current = ClientMainlineCache.chapters();
        List<MainlineChapter> next = new ArrayList<>();
        boolean removed = false;
        for (MainlineChapter chapter : current) {
            if (chapter == null) {
                continue;
            }
            List<MainlineQuest> quests = new ArrayList<>();
            for (MainlineQuest quest : chapter.quests()) {
                if (quest == null) {
                    continue;
                }
                if (chapter.id().equals(questChapterId) && quest.id().equals(questOriginal.id())) {
                    removed = true;
                    continue;
                }
                List<String> reqs = quest.requires();
                if (reqs.contains(questOriginal.id())) {
                    List<String> nextReqs = new ArrayList<>(reqs);
                    nextReqs.removeIf(id -> questOriginal.id().equals(id));
                    quests.add(new MainlineQuest(quest.id(), quest.chapterId(), quest.title(),
                            quest.description(), quest.icon(), quest.treeX(), quest.treeY(),
                            nextReqs, quest.requireMode(), quest.autoClaim(), quest.rewardVersion(),
                            quest.objectives(), quest.rewards()));
                } else {
                    quests.add(quest);
                }
            }
            next.add(new MainlineChapter(chapter.id(), chapter.order(), chapter.title(),
                    chapter.subtitle(), chapter.icon(), chapter.minHallLevel(), chapter.minRank(),
                    chapter.requiredQuests(), quests));
        }
        if (!removed) {
            notice = "任务已不存在";
            return;
        }
        sendChapters(next);
    }

    private void sendChapters(List<MainlineChapter> chapters) {
        JsonArray array = new JsonArray();
        for (MainlineChapter chapter : chapters) {
            if (chapter != null) {
                array.add(MainlineCodec.toJson(chapter));
            }
        }
        NetworkHandler.sendToServer(new MainlinePackets.SaveMainlineChaptersPacket(array.toString()));
        Minecraft.getInstance().setScreen(parent);
    }

    // ------------------------------------------------------------------
    // 渲染
    // ------------------------------------------------------------------

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        frame(g, left, top, w, h);
        drawTitle(g);
        if (readOnlyQuest) {
            g.drawCenteredString(font, "该任务包含指令奖励，仅支持查看与排版", left + w / 2, top + h / 2 - 8, MUTED);
            g.drawCenteredString(font, "指令节点只读", left + w / 2, top + h / 2 + 6, GOLD);
            super.render(g, mouseX, mouseY, partialTick);
            return;
        }
        if (chapterMode) {
            for (LabelPos label : labels) {
                line(g, label.text, label.x, label.y, label.width, label.color);
            }
        } else if (tab == 0) {
            for (LabelPos label : labels) {
                line(g, label.text, label.x, label.y, label.width, label.color);
            }
        } else if (tab == 1) {
            drawObjectiveLists(g, mouseX, mouseY);
            for (LabelPos label : labels) {
                line(g, label.text, label.x, label.y, label.width, label.color);
            }
        } else {
            drawRewardList(g, mouseX, mouseY);
            for (LabelPos label : labels) {
                line(g, label.text, label.x, label.y, label.width, label.color);
            }
        }
        for (EditBox box : fieldBoxes) {
            if (box.visible) {
                slot(g, box.getX() - 3, box.getY() - 2, box.getWidth() + 6, box.getHeight() + 4, box.isFocused());
            }
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    private void drawTitle(GuiGraphics g) {
        String title;
        if (readOnlyQuest) {
            title = "任务编辑";
        } else if (chapterMode) {
            title = newChapter ? "新建章节" : "编辑章节";
        } else {
            title = "任务编辑 · " + switch (tab) {
                case 1 -> "前置与目标";
                case 2 -> "奖励配置";
                default -> "基础信息";
            };
        }
        int titleX = left + 10;
        int titleY = top + 9;
        int maxW = w - 20;
        if (!notice.isEmpty()) {
            String shown = font.plainSubstrByWidth(notice, Math.max(32, w / 2));
            int nx = left + w - 10 - font.width(shown);
            g.drawString(font, shown, nx, titleY, 0xffffb0b0);
            maxW = Math.max(20, nx - 6 - titleX);
        }
        line(g, title, titleX, titleY, maxW, GOLD);
    }

    private void drawObjectiveLists(GuiGraphics g, int mouseX, int mouseY) {
        drawListPanel(g, reqListX, reqListY, reqListW, reqListH);
        int totalReq = requirementEntries.size() * LIST_ROW_H;
        int maxReqScroll = Math.max(0, totalReq - reqListH);
        reqScroll = Math.max(0, Math.min(reqScroll, maxReqScroll));
        boolean inReq = inRect(mouseX, mouseY, reqListX, reqListY, reqListW, reqListH);
        g.enableScissor(reqListX, reqListY, reqListX + reqListW, reqListY + reqListH);
        try {
            if (requirementEntries.isEmpty()) {
                g.drawString(font, "暂无其他任务", reqListX + 4, reqListY + 4, MUTED);
            }
            for (int i = 0; i < requirementEntries.size(); i++) {
                int ry = reqListY - reqScroll + i * LIST_ROW_H;
                if (ry + LIST_ROW_H <= reqListY || ry >= reqListY + reqListH) {
                    continue;
                }
                ReqEntry entry = requirementEntries.get(i);
                boolean checked = requires.contains(entry.id);
                boolean hover = inReq && mouseY >= ry && mouseY < ry + LIST_ROW_H;
                String text = (checked ? "[✓] " : "[ ] ") + entry.title;
                drawListRow(g, reqListX + 1, ry, reqListW - 4, LIST_ROW_H, text, checked, hover);
            }
        } finally {
            g.disableScissor();
        }
        drawScrollbar(g, reqListX + reqListW - 3, reqListY, 3, reqListH, totalReq, reqScroll);

        drawListPanel(g, objListX, objListY, objListW, objListH);
        int totalObj = objectives.size() * LIST_ROW_H;
        int maxObjScroll = Math.max(0, totalObj - objListH);
        objScroll = Math.max(0, Math.min(objScroll, maxObjScroll));
        boolean inObj = inRect(mouseX, mouseY, objListX, objListY, objListW, objListH);
        g.enableScissor(objListX, objListY, objListX + objListW, objListY + objListH);
        try {
            if (objectives.isEmpty()) {
                g.drawString(font, "暂无目标", objListX + 4, objListY + 4, MUTED);
            }
            for (int i = 0; i < objectives.size(); i++) {
                int ry = objListY - objScroll + i * LIST_ROW_H;
                if (ry + LIST_ROW_H <= objListY || ry >= objListY + objListH) {
                    continue;
                }
                ObjectiveDraft draft = objectives.get(i);
                boolean selected = i == selectedObjective;
                boolean hover = inObj && mouseY >= ry && mouseY < ry + LIST_ROW_H;
                drawListRow(g, objListX + 1, ry, objListW - 4, LIST_ROW_H,
                        (i + 1) + ". " + objectiveSummary(draft), selected, hover);
            }
        } finally {
            g.disableScissor();
        }
        drawScrollbar(g, objListX + objListW - 3, objListY, 3, objListH, totalObj, objScroll);
    }

    private void drawRewardList(GuiGraphics g, int mouseX, int mouseY) {
        drawListPanel(g, rewListX, rewListY, rewListW, rewListH);
        int total = rewards.size() * LIST_ROW_H;
        int maxScroll = Math.max(0, total - rewListH);
        rewScroll = Math.max(0, Math.min(rewScroll, maxScroll));
        boolean inside = inRect(mouseX, mouseY, rewListX, rewListY, rewListW, rewListH);
        g.enableScissor(rewListX, rewListY, rewListX + rewListW, rewListY + rewListH);
        try {
            if (rewards.isEmpty()) {
                g.drawString(font, "暂无奖励", rewListX + 4, rewListY + 4, MUTED);
            }
            for (int i = 0; i < rewards.size(); i++) {
                int ry = rewListY - rewScroll + i * LIST_ROW_H;
                if (ry + LIST_ROW_H <= rewListY || ry >= rewListY + rewListH) {
                    continue;
                }
                RewardDraft draft = rewards.get(i);
                boolean selected = i == selectedReward;
                boolean hover = inside && mouseY >= ry && mouseY < ry + LIST_ROW_H;
                drawListRow(g, rewListX + 1, ry, rewListW - 4, LIST_ROW_H,
                        (i + 1) + ". " + rewardSummary(draft), selected, hover);
            }
        } finally {
            g.disableScissor();
        }
        drawScrollbar(g, rewListX + rewListW - 3, rewListY, 3, rewListH, total, rewScroll);
    }

    private static void drawListPanel(GuiGraphics g, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        g.fill(x - 1, y - 1, x + width + 1, y + height + 1, 0xff53657b);
        g.fillGradient(x, y, x + width, y + height, 0xff050c17, 0xff14263b);
    }

    private void drawListRow(GuiGraphics g, int x, int y, int width, int height,
                             String text, boolean selected, boolean hover) {
        if (selected) {
            card(g, x, y, width, height, TEAL, 0xff24485a, 0xff14263b);
        } else if (hover) {
            g.fill(x, y, x + width, y + height, 0x22ffffff);
        }
        line(g, text, x + 3, y + Math.max(2, (height - 9) / 2), width - 6, selected ? GOLD : PAPER);
    }

    private static void drawScrollbar(GuiGraphics g, int x, int y, int width, int height,
                                      int contentHeight, int scroll) {
        if (contentHeight <= height || height <= 0) {
            return;
        }
        g.fill(x, y, x + width, y + height, 0xff423b32);
        int thumb = Math.max(8, height * height / contentHeight);
        int maxScroll = contentHeight - height;
        int offset = maxScroll <= 0 ? 0 : (height - thumb) * scroll / maxScroll;
        offset = Math.max(0, Math.min(offset, height - thumb));
        g.fillGradient(x, y + offset, x + width, y + offset + thumb, GOLD, EDGE);
    }

    // ------------------------------------------------------------------
    // 鼠标事件
    // ------------------------------------------------------------------

    private static boolean inRect(double mx, double my, int x, int y, int width, int height) {
        return width > 0 && height > 0 && mx >= x && mx < x + width && my >= y && my < y + height;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && !chapterMode && !readOnlyQuest) {
            if (tab == 1) {
                if (inRect(mx, my, reqListX, reqListY, reqListW, reqListH)) {
                    syncInputsToDraft();
                    int index = (int) Math.floor((my - reqListY + reqScroll) / LIST_ROW_H);
                    if (index >= 0 && index < requirementEntries.size()) {
                        String id = requirementEntries.get(index).id;
                        if (!requires.remove(id)) {
                            requires.add(id);
                        }
                        notice = "";
                        playClick();
                    }
                    return true;
                }
                if (inRect(mx, my, objListX, objListY, objListW, objListH)) {
                    int index = (int) Math.floor((my - objListY + objScroll) / LIST_ROW_H);
                    if (index >= 0 && index < objectives.size()) {
                        playClick();
                        applyRebuild(() -> {
                            selectedObjective = index;
                            notice = "";
                        });
                    }
                    return true;
                }
            } else if (tab == 2 && inRect(mx, my, rewListX, rewListY, rewListW, rewListH)) {
                int index = (int) Math.floor((my - rewListY + rewScroll) / LIST_ROW_H);
                if (index >= 0 && index < rewards.size()) {
                    playClick();
                    applyRebuild(() -> {
                        selectedReward = index;
                        notice = "";
                    });
                }
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (delta != 0 && !chapterMode && !readOnlyQuest) {
            if (tab == 1) {
                if (inRect(mx, my, reqListX, reqListY, reqListW, reqListH)) {
                    int max = Math.max(0, requirementEntries.size() * LIST_ROW_H - reqListH);
                    reqScroll = Math.max(0, Math.min(max,
                            reqScroll - (int) Math.round(delta * LIST_ROW_H)));
                    return true;
                }
                if (inRect(mx, my, objListX, objListY, objListW, objListH)) {
                    int max = Math.max(0, objectives.size() * LIST_ROW_H - objListH);
                    objScroll = Math.max(0, Math.min(max,
                            objScroll - (int) Math.round(delta * LIST_ROW_H)));
                    return true;
                }
            } else if (tab == 2 && inRect(mx, my, rewListX, rewListY, rewListW, rewListH)) {
                int max = Math.max(0, rewards.size() * LIST_ROW_H - rewListH);
                rewScroll = Math.max(0, Math.min(max,
                        rewScroll - (int) Math.round(delta * LIST_ROW_H)));
                return true;
            }
        }
        return super.mouseScrolled(mx, my, delta);
    }

    // ------------------------------------------------------------------
    // 中文枚举与显示辅助
    // ------------------------------------------------------------------

    private static String objectiveLabel(ObjectiveType type) {
        if (type == null) {
            return "击杀生物";
        }
        return switch (type) {
            case KILL -> "击杀生物";
            case MINE -> "挖掘方块";
            case COLLECT -> "收集物品";
            case CRAFT -> "合成物品";
            case COMMISSION -> "完成委托";
            case HALL_BUILD -> "建成大厅";
            case HALL_LEVEL -> "大厅等级";
            case SLOT_BUILD -> "建造设施";
            case COMPANION_RECRUIT -> "招募同伴";
            case RANK_REACH -> "达到评级";
            case DIMENSION -> "前往维度";
            case STRUCTURE -> "发现结构";
            case BIOME -> "探索群系";
            case LOCATION -> "抵达坐标";
        };
    }

    private static String objectiveSummary(ObjectiveDraft draft) {
        if (draft == null) {
            return "";
        }
        String target = draft.target == null ? "" : draft.target.trim();
        String count = draft.countText == null || draft.countText.isBlank() ? "1" : draft.countText.trim();
        return objectiveLabel(draft.type) + (target.isEmpty() ? "" : " · " + target) + " ×" + count;
    }

    private static String rewardLabel(RewardType type) {
        if (type == null) {
            return "铜币";
        }
        return switch (type) {
            case COINS -> "铜币";
            case ITEM -> "物品";
            case REPUTATION -> "声望";
            case RANK -> "晋升评级";
            case MILESTONE -> "大厅里程碑";
            default -> "铜币";
        };
    }

    private static String rewardSummary(RewardDraft draft) {
        if (draft == null) {
            return "";
        }
        return switch (draft.type) {
            case COINS -> "铜币 +" + safeText(draft.coinsText, "0");
            case ITEM -> "物品 " + (draft.item == null || draft.item.isBlank() ? "（待选）" : draft.item.trim())
                    + " ×" + safeText(draft.countText, "1");
            case REPUTATION -> "声望 " + safeText(draft.reputationText, "0");
            case RANK -> "晋升评级 " + normalizeRewardRank(draft.rank);
            case MILESTONE -> "大厅里程碑 " + clampMilestone(draft.milestone) + " 级";
            default -> "铜币 +" + safeText(draft.coinsText, "0");
        };
    }

    private static String safeText(String raw, String fallback) {
        return raw == null || raw.isBlank() ? fallback : raw.trim();
    }

    private static boolean hasItemPicker(ObjectiveType type) {
        return type == ObjectiveType.COLLECT || type == ObjectiveType.CRAFT || type == ObjectiveType.MINE;
    }

    private static ObjectiveType nextObjectiveType(ObjectiveType current) {
        ObjectiveType[] all = ObjectiveType.values();
        if (current == null) {
            return all[0];
        }
        for (int i = 0; i < all.length; i++) {
            if (all[i] == current) {
                return all[(i + 1) % all.length];
            }
        }
        return all[0];
    }

    private static RewardType nextRewardType(RewardType current) {
        for (int i = 0; i < SAFE_REWARD_TYPES.length; i++) {
            if (SAFE_REWARD_TYPES[i] == current) {
                return SAFE_REWARD_TYPES[(i + 1) % SAFE_REWARD_TYPES.length];
            }
        }
        return SAFE_REWARD_TYPES[0];
    }

    private static String normalizeRewardRank(String raw) {
        if (raw != null) {
            String upper = raw.trim().toUpperCase(java.util.Locale.ROOT);
            for (String rank : REWARD_RANKS) {
                if (rank.equals(upper)) {
                    return rank;
                }
            }
        }
        return REWARD_RANKS[0];
    }

    private static String nextRewardRank(String current) {
        String normalized = normalizeRewardRank(current);
        for (int i = 0; i < REWARD_RANKS.length; i++) {
            if (REWARD_RANKS[i].equals(normalized)) {
                return REWARD_RANKS[(i + 1) % REWARD_RANKS.length];
            }
        }
        return REWARD_RANKS[0];
    }

    private static int clampMilestone(int value) {
        if (value <= MILESTONES[0]) {
            return MILESTONES[0];
        }
        for (int milestone : MILESTONES) {
            if (milestone == value) {
                return value;
            }
        }
        return MILESTONES[MILESTONES.length - 1];
    }

    private static int nextMilestone(int current) {
        int normalized = clampMilestone(current);
        for (int i = 0; i < MILESTONES.length; i++) {
            if (MILESTONES[i] == normalized) {
                return MILESTONES[(i + 1) % MILESTONES.length];
            }
        }
        return MILESTONES[0];
    }

    private static int rankIndex(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0;
        }
        String upper = raw.trim().toUpperCase(java.util.Locale.ROOT);
        for (int i = 1; i < RANK_OPTIONS.length; i++) {
            if (RANK_OPTIONS[i].equals(upper)) {
                return i;
            }
        }
        return 0;
    }

    private static String rankButtonText(int index) {
        int safe = Math.max(0, Math.min(RANK_OPTIONS.length - 1, index));
        return safe == 0 ? "无限制" : "评级 " + RANK_OPTIONS[safe];
    }

    private static int parseInt(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static long parseLong(String raw, long fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }
}
