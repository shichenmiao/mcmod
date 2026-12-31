package com.example.isekai_life.client.gui;

import com.example.isekai_life.guild.mainline.MainlineCodec;
import com.example.isekai_life.guild.mainline.MainlineModels;
import com.example.isekai_life.guild.mainline.MainlinePackets;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 客户端主线内存缓存：保存服务端下发的最近一份全量数据，并支持单任务进度增量更新。
 *
 * <p>所有方法都在客户端主线程（网络包 consumerMainThread）调用，{@link #onUpdated}
 * 也在主线程触发；界面只读这里的快照，不自己保存主线状态。</p>
 */
public final class ClientMainlineCache {

    private static volatile List<MainlineModels.MainlineChapter> chapters = List.of();
    private static volatile MainlineModels.MainlineSnapshot snapshot = MainlineModels.MainlineSnapshot.empty();
    private static volatile Map<String, MainlinePackets.QuestProgressDto> progress = Map.of();
    private static volatile int hallLevel;
    private static volatile String rank = "F";
    private static volatile boolean canEdit;
    private static volatile boolean canExportGlobal;
    private static volatile boolean ftbLoaded;

    /** 数据更新后的回调（主线界面可挂在这里刷新）；异常会被吞掉，避免影响网络包处理。 */
    public static volatile Runnable onUpdated;

    private ClientMainlineCache() {
    }

    // ------------------------------------------------------------------
    // 只读查询接口
    // ------------------------------------------------------------------

    public static List<MainlineModels.MainlineChapter> chapters() {
        return chapters;
    }

    public static MainlineModels.MainlineSnapshot snapshot() {
        return snapshot;
    }

    /** 返回指定任务的进度视图；缓存中没有时返回默认空对象。 */
    public static MainlinePackets.QuestProgressDto progress(String questId) {
        MainlinePackets.QuestProgressDto dto = questId == null ? null : progress.get(questId);
        return dto == null ? new MainlinePackets.QuestProgressDto(false, 0, new int[0], false, false) : dto;
    }

    public static int hallLevel() {
        return hallLevel;
    }

    public static String rank() {
        return rank;
    }

    public static boolean canEdit() {
        return canEdit;
    }

    public static boolean canExportGlobal() {
        return canExportGlobal;
    }

    public static boolean ftbLoaded() {
        return ftbLoaded;
    }

    /** 用客户端缓存的大厅等级、评级与已完成任务集合重算章节解锁状态。 */
    public static boolean isChapterUnlocked(MainlineModels.MainlineChapter ch) {
        if (ch == null) {
            return false;
        }
        Set<String> completed = new LinkedHashSet<>();
        for (Map.Entry<String, MainlinePackets.QuestProgressDto> entry : progress.entrySet()) {
            MainlinePackets.QuestProgressDto dto = entry.getValue();
            if (dto != null && dto.completed()) {
                completed.add(entry.getKey());
            }
        }
        return snapshot.isChapterUnlocked(ch, hallLevel, rank, completed);
    }

    // ------------------------------------------------------------------
    // 更新入口
    // ------------------------------------------------------------------

    /** 应用全量同步：替换章节、进度与权限标记，然后触发 {@link #onUpdated}。 */
    public static void applyFullSync(MainlinePackets.SyncMainlinePacket pkt) {
        if (pkt == null) {
            return;
        }

        // 章节 JSON 由服务端校验后发出；客户端解析失败时保留上一份有效章节，避免界面清空。
        List<MainlineModels.MainlineChapter> nextChapters = chapters;
        MainlineModels.MainlineSnapshot nextSnapshot = snapshot;
        try {
            List<MainlineModels.MainlineChapter> parsed = parseChapters(pkt.chaptersJson());
            nextChapters = List.copyOf(parsed);
            nextSnapshot = MainlineModels.MainlineSnapshot.of(parsed, List.of());
        } catch (RuntimeException ignored) {
            // 保留旧章节
        }

        Map<String, MainlinePackets.QuestProgressDto> copied = new LinkedHashMap<>();
        for (Map.Entry<String, MainlinePackets.QuestProgressDto> entry : pkt.progress().entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null) {
                continue;
            }
            MainlinePackets.QuestProgressDto dto = entry.getValue();
            int[] counts = dto.counts() == null ? new int[0] : dto.counts().clone();
            copied.put(entry.getKey(), new MainlinePackets.QuestProgressDto(
                    dto.completed(), dto.claimedVersion(), counts, dto.unlocked(), dto.canClaim()));
        }

        chapters = nextChapters;
        snapshot = nextSnapshot;
        progress = Collections.unmodifiableMap(copied);
        hallLevel = pkt.hallLevel();
        rank = pkt.rank() == null || pkt.rank().isBlank() ? "F" : pkt.rank();
        canEdit = pkt.canEdit();
        canExportGlobal = pkt.canExportGlobal();
        ftbLoaded = pkt.ftbLoaded();

        notifyUpdated();
    }

    /** 应用单任务进度增量：只替换该任务在进度表中的条目，然后触发 {@link #onUpdated}。 */
    public static void applyProgressUpdate(MainlinePackets.SyncMainlineProgressPacket pkt) {
        if (pkt == null || pkt.questId() == null || pkt.questId().isBlank()) {
            return;
        }
        Map<String, MainlinePackets.QuestProgressDto> next = new LinkedHashMap<>(progress);
        int[] counts = pkt.counts() == null ? new int[0] : pkt.counts().clone();
        next.put(pkt.questId(), new MainlinePackets.QuestProgressDto(
                pkt.completed(), pkt.claimedVersion(), counts, pkt.unlocked(), pkt.canClaim()));
        progress = Collections.unmodifiableMap(next);

        notifyUpdated();
    }

    private static void notifyUpdated() {
        Runnable callback = onUpdated;
        if (callback == null) {
            return;
        }
        try {
            callback.run();
        } catch (RuntimeException ignored) {
            // 界面回调失败不应影响后续网络包处理
        }
    }

    private static List<MainlineModels.MainlineChapter> parseChapters(String json) {
        List<MainlineModels.MainlineChapter> result = new ArrayList<>();
        if (json == null || json.isBlank()) {
            return result;
        }
        JsonElement root = JsonParser.parseString(json);
        if (root == null || !root.isJsonArray()) {
            return result;
        }
        JsonArray array = root.getAsJsonArray();
        for (int index = 0; index < array.size(); index++) {
            JsonElement element = array.get(index);
            if (element == null || !element.isJsonObject()) {
                continue;
            }
            JsonObject object = element.getAsJsonObject();
            String fallbackId = "chapter_" + index;
            JsonElement idElement = object.get("id");
            if (idElement != null && idElement.isJsonPrimitive()) {
                String explicit = idElement.getAsString();
                if (explicit != null && !explicit.isBlank()) {
                    fallbackId = explicit;
                }
            }
            result.add(MainlineCodec.parseChapter(fallbackId, object));
        }
        return result;
    }
}
