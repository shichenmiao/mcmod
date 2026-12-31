package com.example.isekai_life.guild.mainline;

import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineSnapshot;
import com.example.isekai_life.guild.quest.GuildQuestManager;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.server.ServerStartingEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * 主线配置加载器。章节按三层合并（后者覆盖前者）：
 * <ol>
 *   <li>数据包 {@code data/<namespace>/isekai_mainline/*.json}，无 {@code chapter_1_awakening} 时用旧
 *       {@code quests/*.json} 转换结果补入；</li>
 *   <li>全局配置 {@code config/isekai_life/mainline/*.json}；</li>
 *   <li>世界覆盖 {@code <world>/serverconfig/isekai_life/mainline/*.json}。</li>
 * </ol>
 * 校验失败时保留上一次有效的 {@link #active} 快照，并把错误写入 {@link #lastErrors()}。
 */
@Mod.EventBusSubscriber(modid = "isekai_life")
public final class MainlineConfigManager extends SimpleJsonResourceReloadListener {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/mainline");
    private static final String DATA_DIRECTORY = "isekai_mainline";
    private static final String CONFIG_SUB_DIR = "isekai_life/mainline";
    private static final Object LOCK = new Object();

    /** 最近一次数据包重载解析出的章节（按 id 索引，内容不可变）。 */
    private static volatile Map<String, MainlineChapter> datapackChapters = Map.of();
    /** 最近一次数据包重载的解析错误；手动 reload 时仍然生效，直到下一次数据包重载。 */
    private static volatile List<String> datapackErrors = List.of();

    private static volatile MainlineSnapshot active = MainlineSnapshot.empty();
    private static volatile List<String> lastErrors = List.of();
    private static volatile MinecraftServer currentServer;

    /** 重载成功后的回调（Phase 2 可在此推送快照）；仅在 server != null 时触发。 */
    public static volatile Consumer<MinecraftServer> onReloaded;

    public MainlineConfigManager() {
        super(new Gson(), DATA_DIRECTORY);
    }

    @SubscribeEvent
    public static void onAddReloadListener(AddReloadListenerEvent e) {
        e.addListener(new MainlineConfigManager());
    }

    @SubscribeEvent
    public static void onServerStarting(ServerStartingEvent e) {
        currentServer = e.getServer();
        reloadFromDisk(e.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent e) {
        currentServer = null;
    }

    /**
     * 数据包重载入口：加载 {@code isekai_mainline} 目录下所有命名空间的章节文件，
     * 以资源路径最后一段（去 .json）作为去掉 id 字段时的 fallbackId。
     */
    @Override
    protected void apply(Map<ResourceLocation, JsonElement> data, ResourceManager rm, ProfilerFiller profiler) {
        Map<String, MainlineChapter> loaded = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        List<Map.Entry<ResourceLocation, JsonElement>> entries = new ArrayList<>();
        if (data != null) {
            entries.addAll(data.entrySet());
        }
        // 固定解析顺序，避免不同命名空间提供相同章节 id 时覆盖结果不稳定。
        entries.sort(Comparator.comparing(entry -> String.valueOf(entry.getKey())));
        for (Map.Entry<ResourceLocation, JsonElement> entry : entries) {
            ResourceLocation location = entry.getKey();
            JsonElement value = entry.getValue();
            try {
                if (value == null || !value.isJsonObject()) {
                    errors.add("数据包主线 " + location + "：JSON 根节点必须是对象");
                    continue;
                }
                String fallbackId = fileName(location == null ? "" : location.getPath());
                MainlineChapter chapter = MainlineCodec.parseChapter(fallbackId, value.getAsJsonObject());
                loaded.put(chapter.id(), chapter);
            } catch (RuntimeException ex) {
                errors.add("数据包主线 " + location + "：" + errorMessage(ex));
                LOGGER.warn("解析数据包主线失败: resource={} error={}", location, ex.toString());
            }
        }
        datapackChapters = Collections.unmodifiableMap(loaded);
        datapackErrors = List.copyOf(errors);
        rebuild(currentServer);
    }

    /**
     * 按当前数据包结果、全局配置和世界覆盖重建快照。失败时保留旧 {@link #active}，
     * 并把错误写入 {@link #lastErrors()}。
     */
    private static void rebuild(MinecraftServer server) {
        List<String> errors = new ArrayList<>(datapackErrors);

        Map<String, MainlineChapter> base = new LinkedHashMap<>(datapackChapters);
        if (!base.containsKey(MainlineCodec.LEGACY_CHAPTER_ID)) {
            try {
                Map<String, JsonObject> legacyQuests = GuildQuestManager.legacyQuestsRaw();
                if (legacyQuests != null && !legacyQuests.isEmpty()) {
                    MainlineChapter legacyChapter = MainlineCodec.convertLegacyQuests(legacyQuests);
                    if (legacyChapter != null) {
                        base.put(legacyChapter.id(), legacyChapter);
                    }
                }
            } catch (RuntimeException ex) {
                errors.add("旧版任务兼容章节生成失败：" + errorMessage(ex));
                LOGGER.warn("旧版任务兼容章节生成失败: error={}", ex.toString());
            }
        }

        Map<String, MainlineChapter> globalConfig = new LinkedHashMap<>();
        readChapterDirectory(globalConfigDir(), "全局配置", globalConfig, errors);

        Map<String, MainlineChapter> worldOverride = new LinkedHashMap<>();
        if (server != null) {
            readChapterDirectory(worldOverrideDir(server), "世界覆盖", worldOverride, errors);
        }

        if (!errors.isEmpty()) {
            fail(errors);
            return;
        }

        try {
            List<MainlineChapter> merged = MainlineCodec.mergeLayers(base, globalConfig, worldOverride);
            MainlineValidator.ValidationResult result = MainlineValidator.validateAndBuild(merged);
            if (result == null || !result.ok()) {
                fail(result == null ? List.of("主线校验返回空结果") : result.errors());
                return;
            }
            synchronized (LOCK) {
                active = result.snapshot();
                lastErrors = List.of();
            }
        } catch (RuntimeException ex) {
            fail(List.of("主线配置重载异常：" + errorMessage(ex)));
            LOGGER.warn("主线配置重载异常: error={}", ex.toString());
            return;
        }

        if (server != null) {
            Consumer<MinecraftServer> callback = onReloaded;
            if (callback != null) {
                try {
                    callback.accept(server);
                } catch (RuntimeException ex) {
                    LOGGER.warn("主线重载回调执行失败: error={}", ex.toString());
                }
            }
        }
    }

    /** 读取一个覆盖层目录下的全部 *.json 章节；单个文件失败会记录错误并让本次重载整体失败。 */
    private static void readChapterDirectory(Path dir, String layer, Map<String, MainlineChapter> out,
                                             List<String> errors) {
        if (dir == null || !Files.isDirectory(dir)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .sorted(Comparator.comparing(path -> path.getFileName().toString()))
                    .toList();
        } catch (IOException | RuntimeException ex) {
            errors.add(layer + "目录读取失败（" + dir + "）：" + errorMessage(ex));
            LOGGER.warn("读取主线{}目录失败: dir={} error={}", layer, dir, ex.toString());
            return;
        }
        for (Path file : files) {
            String name = file.getFileName().toString();
            try {
                JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                if (parsed == null || !parsed.isJsonObject()) {
                    errors.add(layer + " " + name + "：JSON 根节点必须是对象");
                    continue;
                }
                MainlineChapter chapter = MainlineCodec.parseChapter(fileName(name), parsed.getAsJsonObject());
                out.put(chapter.id(), chapter);
            } catch (IOException | RuntimeException ex) {
                errors.add(layer + " " + name + "：" + errorMessage(ex));
                LOGGER.warn("解析主线{}失败: file={} error={}", layer, file, ex.toString());
            }
        }
    }

    // ------------------------------------------------------------------
    // 公开 API
    // ------------------------------------------------------------------

    public static MainlineSnapshot snapshot() {
        return active;
    }

    public static List<String> lastErrors() {
        return lastErrors;
    }

    /** 记录服务器引用并重读三层配置；返回是否成功（失败时保留旧快照，详情见 {@link #lastErrors()}）。 */
    public static boolean reloadFromDisk(MinecraftServer server) {
        if (server != null) {
            currentServer = server;
        }
        MinecraftServer target = server != null ? server : currentServer;
        rebuild(target);
        return lastErrors.isEmpty();
    }

    /**
     * 保存客户端/命令提交的章节集合到世界覆盖层。先经 {@link MainlineValidator#validateClientEdit}
     * 校验（含 COMMAND 奖励保护），通过后替换世界覆盖目录中的 *.json 并重建快照。
     */
    public static boolean saveWorldOverride(MinecraftServer server, List<MainlineChapter> proposed,
                                            boolean allowCommandEdit) {
        if (server == null) {
            fail(List.of("服务器尚未启动，世界覆盖目录不可用"));
            return false;
        }
        MainlineValidator.ValidationResult result;
        try {
            result = MainlineValidator.validateClientEdit(active, proposed == null ? List.of() : proposed,
                    allowCommandEdit);
        } catch (RuntimeException ex) {
            fail(List.of("主线编辑校验异常：" + errorMessage(ex)));
            LOGGER.warn("主线编辑校验异常: error={}", ex.toString());
            return false;
        }
        if (result == null || !result.ok()) {
            fail(result == null ? List.of("主线编辑校验返回空结果") : result.errors());
            return false;
        }

        Map<String, String> files = new LinkedHashMap<>();
        var names = new java.util.HashSet<String>();
        for (MainlineChapter chapter : result.snapshot().chapters()) {
            String fileName = safeFileName(chapter.id()) + ".json";
            if (!MainlineValidator.acceptChapterFile(names, fileName)) {
                fail(List.of("章节文件名无效或冲突：" + fileName));
                return false;
            }
            files.put(fileName, MainlineCodec.toPrettyJson(chapter));
        }

        Path dir = worldOverrideDir(server);
        try {
            Files.createDirectories(dir);
            deleteJsonFiles(dir);
            for (Map.Entry<String, String> file : files.entrySet()) {
                Files.writeString(dir.resolve(file.getKey()), file.getValue(), StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException ex) {
            fail(List.of("写入世界覆盖失败：" + errorMessage(ex)));
            LOGGER.warn("写入世界覆盖失败: dir={} error={}", dir, ex.toString());
            return false;
        }

        rebuild(server);
        return lastErrors.isEmpty();
    }

    /** 把当前生效的所有章节导出到全局配置目录；返回导出的章节数，失败返回 -1。 */
    public static int exportToGlobalConfig(MinecraftServer server) {
        Path dir = globalConfigDir();
        Map<String, String> files = new LinkedHashMap<>();
        var names = new java.util.HashSet<String>();
        for (MainlineChapter chapter : active.chapters()) {
            String fileName = safeFileName(chapter.id()) + ".json";
            if (!MainlineValidator.acceptChapterFile(names, fileName)) {
                setErrors(List.of("章节文件名无效或冲突，导出中止：" + fileName));
                return -1;
            }
            files.put(fileName, MainlineCodec.toPrettyJson(chapter));
        }
        try {
            Files.createDirectories(dir);
            for (Map.Entry<String, String> file : files.entrySet()) {
                Files.writeString(dir.resolve(file.getKey()), file.getValue(), StandardCharsets.UTF_8);
            }
            LOGGER.info("已导出主线全局配置: dir={} chapters={}", dir, files.size());
            return files.size();
        } catch (IOException | RuntimeException ex) {
            setErrors(List.of("导出全局配置失败：" + errorMessage(ex)));
            LOGGER.warn("导出主线全局配置失败: dir={} error={}", dir, ex.toString());
            return -1;
        }
    }

    /** 清空世界覆盖层并重建快照（回落到全局配置/数据包层）；返回是否成功。 */
    public static boolean resetWorldOverride(MinecraftServer server) {
        if (server == null) {
            fail(List.of("服务器尚未启动，世界覆盖目录不可用"));
            return false;
        }
        Path dir = worldOverrideDir(server);
        try {
            deleteJsonFiles(dir);
        } catch (IOException | RuntimeException ex) {
            fail(List.of("重置世界覆盖失败：" + errorMessage(ex)));
            LOGGER.warn("重置世界覆盖失败: dir={} error={}", dir, ex.toString());
            return false;
        }
        rebuild(server);
        return lastErrors.isEmpty();
    }

    // ------------------------------------------------------------------
    // 内部工具
    // ------------------------------------------------------------------

    private static Path globalConfigDir() {
        return FMLPaths.CONFIGDIR.get().resolve(CONFIG_SUB_DIR);
    }

    private static Path worldOverrideDir(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("serverconfig").resolve(CONFIG_SUB_DIR);
    }

    private static void deleteJsonFiles(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                    .toList();
        }
        for (Path file : files) {
            Files.deleteIfExists(file);
        }
    }

    /** 记录最近错误。失败时不清空 active，保证玩家仍使用上一份有效主线。 */
    private static void fail(List<String> errors) {
        List<String> copy = errors == null || errors.isEmpty()
                ? List.of("主线配置校验失败")
                : List.copyOf(errors);
        setErrors(copy);
        LOGGER.warn("主线配置重载失败，保留原快照: {}", String.join("；", copy));
    }

    private static void setErrors(List<String> errors) {
        synchronized (LOCK) {
            lastErrors = List.copyOf(errors);
        }
    }

    /** 取资源路径最后一段并去掉 .json，作为解析章节时的 fallbackId。 */
    private static String fileName(String rawPath) {
        String path = rawPath == null ? "" : rawPath.trim().replace('\\', '/');
        int slash = path.lastIndexOf('/');
        if (slash >= 0) {
            path = path.substring(slash + 1);
        }
        if (path.toLowerCase(Locale.ROOT).endsWith(".json")) {
            path = path.substring(0, path.length() - 5);
        }
        return path;
    }

    /** 文件系统安全文件名；章节 JSON 内仍保存原始 id，文件名只用于落盘与 fallback。 */
    private static String safeFileName(String id) {
        String raw = id == null ? "" : id.trim();
        String safe = raw.replaceAll("[^A-Za-z0-9._-]", "_");
        if (safe.isBlank() || safe.equals(".") || safe.equals("..")) {
            safe = "chapter";
        }
        return safe;
    }

    private static String errorMessage(Throwable ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }
}
