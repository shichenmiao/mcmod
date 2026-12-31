package com.example.isekai_life.guild.mainline;

import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineObjective;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineQuest;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineReward;
import com.example.isekai_life.guild.mainline.MainlineModels.ObjectiveType;
import com.example.isekai_life.guild.mainline.MainlineModels.RequireMode;
import com.example.isekai_life.guild.mainline.MainlineModels.RewardType;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 主线数据 JSON 编解码与多来源合并。
 *
 * <p>仅在 JSON 与 {@link MainlineModels} 之间搬运数据，不直接访问文件系统。</p>
 */
public final class MainlineCodec {

    public static final String DEFAULT_ICON = "isekai_life:isekai_ledger";
    public static final String LEGACY_CHAPTER_ID = "chapter_1_awakening";

    private static final Gson PRETTY_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private static final Map<String, String> LEGACY_TITLES = Map.of(
            "ch1_01_guild_foundation", "协会奠基",
            "ch1_02_diamond_awakening", "钻石觉醒",
            "rank_f_to_e", "晋升考核");

    private MainlineCodec() {
    }

    // ------------------------------------------------------------------
    // 章节解析
    // ------------------------------------------------------------------

    /**
     * 解析章节对象。缺失或类型不正确的字段使用安全默认值；
     * 目标/奖励类型无法识别时保留为 {@code null}，交给校验器报错。
     */
    public static MainlineChapter parseChapter(String fallbackId, JsonObject json) {
        JsonObject root = json == null ? new JsonObject() : json;
        String fallback = text(fallbackId);
        String id = string(root, "", "id").trim();
        if (id.isEmpty()) {
            id = fallback;
        }

        int order = intValue(root, 0, "order");
        String title = string(root, "", "title");
        String subtitle = string(root, "", "subtitle");
        String icon = string(root, DEFAULT_ICON, "icon").trim();
        if (icon.isEmpty()) {
            icon = DEFAULT_ICON;
        }
        int minHallLevel = intValue(root, 0, "min_hall_level", "minHallLevel");
        String minRank = string(root, "", "min_rank", "minRank").trim();
        List<String> requiredQuests = stringList(root, "required_quests", "requiredQuests");

        List<MainlineQuest> quests = new ArrayList<>();
        JsonArray questArray = array(root, "quests");
        if (questArray != null) {
            for (JsonElement element : questArray) {
                if (element != null && element.isJsonObject()) {
                    quests.add(parseQuest(element.getAsJsonObject(), id));
                }
            }
        }
        return new MainlineChapter(id, order, title, subtitle, icon,
                minHallLevel, minRank, requiredQuests, quests);
    }

    private static MainlineQuest parseQuest(JsonObject root, String fallbackChapterId) {
        String id = string(root, "", "id").trim();
        String chapterId = string(root, fallbackChapterId, "chapter_id", "chapterId").trim();
        if (chapterId.isEmpty()) {
            chapterId = text(fallbackChapterId);
        }
        String title = string(root, "", "title");
        String description = string(root, "", "description");
        String icon = string(root, DEFAULT_ICON, "icon").trim();
        if (icon.isEmpty()) {
            icon = DEFAULT_ICON;
        }
        int treeX = intValue(root, 0, "tree_x", "treeX");
        int treeY = intValue(root, 0, "tree_y", "treeY");
        List<String> requires = stringList(root, "requires");
        RequireMode requireMode = RequireMode.fromId(
                string(root, "ALL", "require_mode", "requireMode"));
        boolean autoClaim = booleanValue(root, false, "auto_claim", "autoClaim");
        int rewardVersion = intValue(root, 1, "reward_version", "rewardVersion");

        List<MainlineObjective> objectives = new ArrayList<>();
        JsonArray objectiveArray = array(root, "objectives");
        if (objectiveArray != null) {
            for (JsonElement element : objectiveArray) {
                if (element != null && element.isJsonObject()) {
                    objectives.add(parseObjective(element.getAsJsonObject()));
                }
            }
        }

        List<MainlineReward> rewards = new ArrayList<>();
        JsonArray rewardArray = array(root, "rewards");
        if (rewardArray != null) {
            for (JsonElement element : rewardArray) {
                if (element != null && element.isJsonObject()) {
                    rewards.add(parseReward(element.getAsJsonObject()));
                }
            }
        }

        return new MainlineQuest(id, chapterId, title, description, icon,
                treeX, treeY, requires, requireMode, autoClaim, rewardVersion,
                objectives, rewards);
    }

    private static MainlineObjective parseObjective(JsonObject root) {
        ObjectiveType type = ObjectiveType.fromId(string(root, "", "type"));
        String target = string(root, "", "target").trim();
        int count = intValue(root, 1, "count");
        String fallback = string(root, "", "fallback").trim();
        boolean consume = booleanValue(root, false, "consume");
        String dimension = string(root, "", "dimension").trim();
        int x = intValue(root, 0, "x");
        int y = intValue(root, 0, "y");
        int z = intValue(root, 0, "z");
        int radius = intValue(root, 0, "radius");
        Integer minY = nullableInteger(root, "min_y", "minY");
        Integer maxY = nullableInteger(root, "max_y", "maxY");
        boolean requireNoSilkTouch = booleanValue(root, false,
                "require_no_silk_touch", "requireNoSilkTouch");
        String label = string(root, "", "label");
        return new MainlineObjective(type, target, count, fallback, consume, dimension,
                x, y, z, radius, minY, maxY, requireNoSilkTouch, label);
    }

    private static MainlineReward parseReward(JsonObject root) {
        RewardType type = RewardType.fromId(string(root, "", "type"));
        String item = string(root, "", "item").trim();
        int count = intValue(root, 1, "count");
        String nbt = string(root, "", "nbt");
        long coins = longValue(root, 0L, "coins");
        int reputation = intValue(root, 0, "reputation");
        String rank = string(root, "", "rank").trim();
        int milestone = intValue(root, 0, "milestone");
        String command = string(root, "", "command");
        String label = string(root, "", "label");
        return new MainlineReward(type, item, count, nbt, coins, reputation,
                rank, milestone, command, label);
    }

    // ------------------------------------------------------------------
    // 章节序列化
    // ------------------------------------------------------------------

    public static JsonObject toJson(MainlineChapter chapter) {
        if (chapter == null) {
            return new JsonObject();
        }
        JsonObject root = new JsonObject();
        root.addProperty("id", chapter.id());
        root.addProperty("order", chapter.order());
        root.addProperty("title", chapter.title());
        root.addProperty("subtitle", chapter.subtitle());
        root.addProperty("icon", chapter.icon());
        root.addProperty("min_hall_level", chapter.minHallLevel());
        root.addProperty("min_rank", chapter.minRank());
        root.add("required_quests", stringArray(chapter.requiredQuests()));

        JsonArray questArray = new JsonArray();
        for (MainlineQuest quest : chapter.quests()) {
            questArray.add(toJson(quest));
        }
        root.add("quests", questArray);
        return root;
    }

    public static String toPrettyJson(MainlineChapter chapter) {
        return PRETTY_GSON.toJson(toJson(chapter));
    }

    private static JsonObject toJson(MainlineQuest quest) {
        JsonObject root = new JsonObject();
        root.addProperty("id", quest.id());
        root.addProperty("chapter_id", quest.chapterId());
        root.addProperty("title", quest.title());
        root.addProperty("description", quest.description());
        root.addProperty("icon", quest.icon());
        root.addProperty("tree_x", quest.treeX());
        root.addProperty("tree_y", quest.treeY());
        root.add("requires", stringArray(quest.requires()));
        root.addProperty("require_mode", quest.requireMode().name());
        root.addProperty("auto_claim", quest.autoClaim());
        root.addProperty("reward_version", quest.rewardVersion());

        JsonArray objectiveArray = new JsonArray();
        for (MainlineObjective objective : quest.objectives()) {
            objectiveArray.add(toJson(objective));
        }
        root.add("objectives", objectiveArray);

        JsonArray rewardArray = new JsonArray();
        for (MainlineReward reward : quest.rewards()) {
            rewardArray.add(toJson(reward));
        }
        root.add("rewards", rewardArray);
        return root;
    }

    private static JsonObject toJson(MainlineObjective objective) {
        JsonObject root = new JsonObject();
        addEnumId(root, "type", objective.type() == null ? null : objective.type().id());
        root.addProperty("target", objective.target());
        root.addProperty("count", objective.count());
        root.addProperty("fallback", objective.fallback());
        root.addProperty("consume", objective.consume());
        root.addProperty("dimension", objective.dimension());
        root.addProperty("x", objective.x());
        root.addProperty("y", objective.y());
        root.addProperty("z", objective.z());
        root.addProperty("radius", objective.radius());
        addNullableInt(root, "min_y", objective.minY());
        addNullableInt(root, "max_y", objective.maxY());
        root.addProperty("require_no_silk_touch", objective.requireNoSilkTouch());
        root.addProperty("label", objective.label());
        return root;
    }

    private static JsonObject toJson(MainlineReward reward) {
        JsonObject root = new JsonObject();
        addEnumId(root, "type", reward.type() == null ? null : reward.type().id());
        root.addProperty("item", reward.item());
        root.addProperty("count", reward.count());
        root.addProperty("nbt", reward.nbt());
        root.addProperty("coins", reward.coins());
        root.addProperty("reputation", reward.reputation());
        root.addProperty("rank", reward.rank());
        root.addProperty("milestone", reward.milestone());
        root.addProperty("command", reward.command());
        root.addProperty("label", reward.label());
        return root;
    }

    private static JsonArray stringArray(List<String> values) {
        JsonArray array = new JsonArray();
        if (values != null) {
            for (String value : values) {
                array.add(new JsonPrimitive(value == null ? "" : value));
            }
        }
        return array;
    }

    private static void addEnumId(JsonObject object, String name, String id) {
        if (id == null) {
            object.add(name, JsonNull.INSTANCE);
        } else {
            object.addProperty(name, id);
        }
    }

    private static void addNullableInt(JsonObject object, String name, Integer value) {
        if (value == null) {
            object.add(name, JsonNull.INSTANCE);
        } else {
            object.addProperty(name, value);
        }
    }

    // ------------------------------------------------------------------
    // 旧版 quests/*.json 兼容转换
    // ------------------------------------------------------------------

    /**
     * 将旧版 {@code data/<namespace>/quests/*.json} 转为顺序前置链章节。
     * 旧任务完成即生效，因此兼容节点设置 {@code autoClaim = true}。
     */
    public static MainlineChapter convertLegacyQuests(Map<String, JsonObject> legacyQuests) {
        List<LegacyEntry> entries = new ArrayList<>();
        if (legacyQuests != null) {
            for (Map.Entry<String, JsonObject> entry : legacyQuests.entrySet()) {
                JsonObject json = entry.getValue() == null ? new JsonObject() : entry.getValue();
                String id = legacyQuestId(entry.getKey(), json);
                int order = intValue(json, 0, "order");
                entries.add(new LegacyEntry(order, id, json));
            }
        }
        entries.sort(Comparator.comparingInt(LegacyEntry::order).thenComparing(LegacyEntry::id));

        List<MainlineQuest> quests = new ArrayList<>();
        String previous = null;
        for (int index = 0; index < entries.size(); index++) {
            LegacyEntry entry = entries.get(index);
            JsonObject json = entry.json();

            ObjectiveType type = ObjectiveType.fromId(string(json, "", "event", "type"));
            String target = string(json, "", "target").trim();
            int count = intValue(json, 1, "count");
            String fallback = string(json, "", "fallback").trim();
            MainlineObjective objective = new MainlineObjective(type, target, count, fallback,
                    false, "", 0, 0, 0, 0, null, null, false, "");

            List<MainlineReward> rewards = new ArrayList<>();
            String rank = string(json, "", "rank").trim();
            if (!rank.isEmpty()) {
                rewards.add(new MainlineReward(RewardType.RANK, "", 1, "",
                        0L, 0, rank, 0, "", ""));
            }
            if ("rank_f_to_e".equals(entry.id())) {
                rewards.add(new MainlineReward(RewardType.MILESTONE, "", 1, "",
                        0L, 0, "", 2, "", ""));
            }

            String title = string(json, "", "title", "name").trim();
            if (title.isEmpty()) {
                title = LEGACY_TITLES.getOrDefault(entry.id(), entry.id());
            }
            List<String> requires = previous == null ? List.of() : List.of(previous);
            quests.add(new MainlineQuest(entry.id(), LEGACY_CHAPTER_ID, title, "", DEFAULT_ICON,
                    index * 120, 0, requires, RequireMode.ALL, true, 1,
                    List.of(objective), rewards));
            previous = entry.id();
        }

        return new MainlineChapter(LEGACY_CHAPTER_ID, 1,
                "第一章 · 协会启程", "从奠基大厅到初次晋升与同行", DEFAULT_ICON,
                0, "F", List.of(), quests);
    }

    private static String legacyQuestId(String key, JsonObject json) {
        String explicit = string(json, "", "id").trim();
        if (!explicit.isEmpty()) {
            return explicit;
        }
        String raw = key == null ? "" : key.trim().replace('\\', '/');
        int slash = raw.lastIndexOf('/');
        if (slash >= 0) {
            raw = raw.substring(slash + 1);
        }
        int colon = raw.lastIndexOf(':');
        if (colon >= 0) {
            raw = raw.substring(colon + 1);
        }
        if (raw.toLowerCase(Locale.ROOT).endsWith(".json")) {
            raw = raw.substring(0, raw.length() - 5);
        }
        return raw;
    }

    private record LegacyEntry(int order, String id, JsonObject json) {
    }

    // ------------------------------------------------------------------
    // 三层合并：world > global config > datapack / legacy
    // ------------------------------------------------------------------

    public static List<MainlineChapter> mergeLayers(
            Map<String, MainlineChapter> legacyOrDatapack,
            Map<String, MainlineChapter> globalConfig,
            Map<String, MainlineChapter> worldOverride) {
        Map<String, MainlineChapter> merged = new LinkedHashMap<>();
        mergeLayer(merged, legacyOrDatapack);
        mergeLayer(merged, globalConfig);
        mergeLayer(merged, worldOverride);

        List<MainlineChapter> result = new ArrayList<>(merged.values());
        result.sort(Comparator.comparingInt(MainlineChapter::order)
                .thenComparing(MainlineChapter::id));
        return List.copyOf(result);
    }

    private static void mergeLayer(
            Map<String, MainlineChapter> target,
            Map<String, MainlineChapter> layer) {
        if (layer == null) {
            return;
        }
        for (Map.Entry<String, MainlineChapter> entry : layer.entrySet()) {
            MainlineChapter chapter = entry.getValue();
            if (chapter == null) {
                continue;
            }
            String id = chapter.id().isBlank() ? entry.getKey() : chapter.id();
            if (id == null) {
                id = "";
            }
            target.put(id, chapter);
        }
    }

    // ------------------------------------------------------------------
    // JSON 基础读取工具（容错：坏类型回退默认值）
    // ------------------------------------------------------------------

    private static JsonElement field(JsonObject object, String... names) {
        if (object == null) {
            return null;
        }
        for (String name : names) {
            if (object.has(name)) {
                JsonElement element = object.get(name);
                if (element != null && !element.isJsonNull()) {
                    return element;
                }
            }
        }
        return null;
    }

    private static String string(JsonObject object, String defaultValue, String... names) {
        JsonElement element = field(object, names);
        if (element == null || !element.isJsonPrimitive()) {
            return defaultValue;
        }
        try {
            return element.getAsString();
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
    }

    private static JsonArray array(JsonObject object, String... names) {
        JsonElement element = field(object, names);
        if (element != null && element.isJsonArray()) {
            return element.getAsJsonArray();
        }
        return null;
    }

    private static List<String> stringList(JsonObject object, String... names) {
        List<String> values = new ArrayList<>();
        JsonArray array = array(object, names);
        if (array == null) {
            return values;
        }
        for (JsonElement element : array) {
            if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
                continue;
            }
            try {
                values.add(element.getAsString().trim());
            } catch (RuntimeException ignored) {
                // 跳过无法读取的数组项，后续校验会按缺失引用处理。
            }
        }
        return values;
    }

    private static int intValue(JsonObject object, int defaultValue, String... names) {
        Integer value = parseInteger(field(object, names));
        return value == null ? defaultValue : value;
    }

    private static long longValue(JsonObject object, long defaultValue, String... names) {
        Long value = parseLong(field(object, names));
        return value == null ? defaultValue : value;
    }

    private static boolean booleanValue(JsonObject object, boolean defaultValue, String... names) {
        JsonElement element = field(object, names);
        if (element == null || !element.isJsonPrimitive()) {
            return defaultValue;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        try {
            if (primitive.isBoolean()) {
                return primitive.getAsBoolean();
            }
            if (primitive.isString()) {
                String raw = primitive.getAsString().trim();
                if ("true".equalsIgnoreCase(raw)) {
                    return true;
                }
                if ("false".equalsIgnoreCase(raw)) {
                    return false;
                }
                return defaultValue;
            }
            if (primitive.isNumber()) {
                return new BigDecimal(primitive.getAsString()).compareTo(BigDecimal.ZERO) != 0;
            }
        } catch (RuntimeException ignored) {
            return defaultValue;
        }
        return defaultValue;
    }

    private static Integer nullableInteger(JsonObject object, String... names) {
        return parseInteger(field(object, names));
    }

    private static Integer parseInteger(JsonElement element) {
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        try {
            if (primitive.isNumber()) {
                return new BigDecimal(primitive.getAsString()).intValueExact();
            }
            if (primitive.isString()) {
                return Integer.parseInt(primitive.getAsString().trim());
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static Long parseLong(JsonElement element) {
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        try {
            if (primitive.isNumber()) {
                return new BigDecimal(primitive.getAsString()).longValueExact();
            }
            if (primitive.isString()) {
                return Long.parseLong(primitive.getAsString().trim());
            }
        } catch (RuntimeException ignored) {
            return null;
        }
        return null;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
