package com.example.isekai_life.guild.mainline;

import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineQuest;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineSnapshot;
import com.example.isekai_life.network.NetworkHandler;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import io.netty.handler.codec.DecoderException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 主线系统（Phase 2A）的网络包与服务端同步入口。
 *
 * <p>包都在 {@link NetworkHandler} 里按协议版本 34 注册。服务端只负责下发「已计算好的
 * 进度视图」（是否完成 / 可领奖 / 是否解锁），客户端缓存照单展示；任何写操作都回到
 * 服务端重判，客户端提交的只有意图与排版坐标。</p>
 *
 * <p>⚠ 坑 1：章节 JSON 超过默认 {@code writeUtf} 的 32767 字符上限，全量同步必须显式
 * 传 262144 上限（encode/decode 都要），否则章节一多就会在编码阶段抛异常。</p>
 * <p>⚠ 坑 2：静态块里的回调绑定只有在本类被初始化时才生效，所以
 * {@link NetworkHandler#register()} 开头要主动调用 {@link #init()}；不能只引用嵌套 record，
 * 那不会触发外层类的静态初始化。</p>
 */
@Mod.EventBusSubscriber(modid = "isekai_life")
public final class MainlinePackets {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/mainline");

    /** 章节 JSON 上限：与 encode/decode 的 writeUtf/readUtf 保持一致。 */
    private static final int MAX_CHAPTERS_JSON = 262144;
    private static final int MAX_ACTION_LENGTH = 64;
    private static final int MAX_PAYLOAD_LENGTH = 1024;
    private static final int MAX_ID_LENGTH = 256;
    private static final int MAX_PROGRESS_ENTRIES = 8192;
    private static final int MAX_LAYOUT_ENTRIES = 4096;
    private static final int MAX_COUNT_LENGTH = 1024;

    static {
        // 重载成功后全量推给所有在线玩家；进度变化只推给当事玩家一个任务的增量。
        MainlineConfigManager.onReloaded = MainlinePackets::syncAll;
        MainlineProgressService.onProgressChanged = MainlinePackets::pushProgress;
    }

    private MainlinePackets() {
    }

    /**
     * 主动触发类初始化，确保上面的静态回调绑定在网络层注册阶段就完成
     * （只引用嵌套 record 不会初始化外层类）。
     */
    public static void init() {
    }

    // ------------------------------------------------------------------
    // 服务端同步入口
    // ------------------------------------------------------------------

    /** 登录后把全量主线数据同步给该玩家（不主动弹界面）。 */
    @SubscribeEvent
    public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            syncToPlayer(player, false);
        }
    }

    /** 给单个玩家下发全量主线快照 + 其个人进度；{@code openScreen} 由服务端决定是否弹界面。 */
    public static void syncToPlayer(ServerPlayer p, boolean openScreen) {
        if (p == null) {
            return;
        }
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();

        JsonArray chapterArray = new JsonArray();
        for (MainlineChapter chapter : snapshot.chapters()) {
            chapterArray.add(MainlineCodec.toJson(chapter));
        }
        String chaptersJson = chapterArray.toString();

        Map<String, QuestProgressDto> progress = new LinkedHashMap<>();
        for (MainlineQuest quest : snapshot.questById().values()) {
            progress.put(quest.id(), progressOf(p, quest));
        }

        CompoundTag person = Guild.person(p);
        CompoundTag hall = GuildHallSavedData.get(p).find(p.getUUID());
        int hallLevel = hall == null ? 0 : hall.getInt("level");
        String rank = person.getString("rank");
        if (rank == null || rank.isBlank()) {
            rank = "F";
        }

        NetworkHandler.sendToPlayer(p, new SyncMainlinePacket(
                chaptersJson,
                progress,
                hallLevel,
                rank,
                p.hasPermissions(2),
                canExportGlobal(p),
                FtbQuestsCompat.isLoaded(),
                openScreen));
    }

    /** 全量推给服务器上所有在线玩家（配置重载 / 世界覆盖变化后调用）。 */
    public static void syncAll(MinecraftServer server) {
        if (server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            try {
                syncToPlayer(player, false);
            } catch (RuntimeException ex) {
                LOGGER.warn("主线下发失败: player={} error={}", player.getGameProfile().getName(), ex.toString());
            }
        }
    }

    /** 单任务进度增量推送（由 {@link MainlineProgressService#onProgressChanged} 触发）。 */
    public static void pushProgress(ServerPlayer p, String questId) {
        if (p == null || questId == null || questId.isBlank()) {
            return;
        }
        MainlineQuest quest = MainlineConfigManager.snapshot().questById().get(questId);
        if (quest == null) {
            // 任务已被重载移除，客户端没有对应节点，无需推送。
            return;
        }
        QuestProgressDto dto = progressOf(p, quest);
        NetworkHandler.sendToPlayer(p, new SyncMainlineProgressPacket(
                quest.id(),
                dto.completed(),
                dto.claimedVersion(),
                dto.counts(),
                dto.unlocked(),
                dto.canClaim()));
    }

    private static QuestProgressDto progressOf(ServerPlayer p, MainlineQuest quest) {
        // 顺序有讲究：先走 ProgressService 的读取触发旧档迁移，再直接读 NBT 里的 claimedVersion。
        boolean completed = MainlineProgressService.isCompleted(p, quest.id());
        int[] counts = MainlineProgressService.progressCounts(p, quest);
        int claimedVersion = claimedVersion(p, quest.id());
        boolean unlocked = MainlineProgressService.questUnlocked(p, quest);
        boolean canClaim = MainlineProgressService.canClaim(p, quest);
        return new QuestProgressDto(completed, claimedVersion,
                counts == null ? new int[0] : counts, unlocked, canClaim);
    }

    private static int claimedVersion(ServerPlayer p, String questId) {
        CompoundTag quests = Guild.child(Guild.child(Guild.person(p), "mainline"), "quests");
        if (!quests.contains(questId, Tag.TAG_COMPOUND)) {
            return 0;
        }
        return Math.max(0, quests.getCompound(questId).getInt("claimedVersion"));
    }

    private static boolean canExportGlobal(ServerPlayer p) {
        return p.hasPermissions(4)
                || (p.server != null && p.server.isSingleplayerOwner(p.getGameProfile()));
    }

    // ------------------------------------------------------------------
    // 编码辅助
    // ------------------------------------------------------------------

    private static void writeProgressMap(FriendlyByteBuf b, Map<String, QuestProgressDto> progress) {
        Map<String, QuestProgressDto> safe = progress == null ? Map.of() : progress;
        b.writeVarInt(safe.size());
        for (Map.Entry<String, QuestProgressDto> entry : safe.entrySet()) {
            QuestProgressDto dto = entry.getValue() == null ? QuestProgressDto.empty() : entry.getValue();
            b.writeUtf(entry.getKey() == null ? "" : entry.getKey(), MAX_ID_LENGTH);
            b.writeBoolean(dto.completed());
            b.writeVarInt(dto.claimedVersion());
            writeInts(b, dto.counts());
            b.writeBoolean(dto.unlocked());
            b.writeBoolean(dto.canClaim());
        }
    }

    private static Map<String, QuestProgressDto> readProgressMap(FriendlyByteBuf b) {
        int size = b.readVarInt();
        if (size < 0 || size > MAX_PROGRESS_ENTRIES) {
            throw new DecoderException("主线进度条目数非法: " + size);
        }
        Map<String, QuestProgressDto> map = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            String id = b.readUtf(MAX_ID_LENGTH);
            boolean completed = b.readBoolean();
            int claimedVersion = b.readVarInt();
            int[] counts = readInts(b);
            boolean unlocked = b.readBoolean();
            boolean canClaim = b.readBoolean();
            map.put(id, new QuestProgressDto(completed, claimedVersion, counts, unlocked, canClaim));
        }
        return map;
    }

    private static void writeInts(FriendlyByteBuf b, int[] values) {
        int[] safe = values == null ? new int[0] : values;
        b.writeVarInt(safe.length);
        for (int value : safe) {
            b.writeInt(value);
        }
    }

    private static int[] readInts(FriendlyByteBuf b) {
        int length = b.readVarInt();
        if (length < 0 || length > MAX_COUNT_LENGTH) {
            throw new DecoderException("主线进度计数长度非法: " + length);
        }
        int[] values = new int[length];
        for (int i = 0; i < length; i++) {
            values[i] = b.readInt();
        }
        return values;
    }

    private static Map<String, QuestProgressDto> copyProgress(Map<String, QuestProgressDto> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, QuestProgressDto> copy = new LinkedHashMap<>();
        for (Map.Entry<String, QuestProgressDto> entry : source.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            copy.put(entry.getKey(), entry.getValue() == null ? QuestProgressDto.empty() : entry.getValue());
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Map<String, int[]> copyPositions(Map<String, int[]> source) {
        if (source == null || source.isEmpty()) {
            return Map.of();
        }
        Map<String, int[]> copy = new LinkedHashMap<>();
        for (Map.Entry<String, int[]> entry : source.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue().length < 2) {
                continue;
            }
            copy.put(entry.getKey(), new int[]{entry.getValue()[0], entry.getValue()[1]});
        }
        return Collections.unmodifiableMap(copy);
    }

    private static String joinErrors(List<String> errors) {
        if (errors == null || errors.isEmpty()) {
            return "未知错误";
        }
        return String.join("；", errors);
    }

    private static String errorMessage(Throwable ex) {
        String message = ex.getMessage();
        return message == null || message.isBlank() ? ex.getClass().getSimpleName() : message;
    }

    // ------------------------------------------------------------------
    // 1. 全量同步（S2C）
    // ------------------------------------------------------------------

    /** 客户端缓存展示用的单个任务进度视图（全部由服务端算好）。 */
    public record QuestProgressDto(boolean completed, int claimedVersion, int[] counts,
                                   boolean unlocked, boolean canClaim) {

        public QuestProgressDto {
            counts = counts == null ? new int[0] : counts.clone();
        }

        public static QuestProgressDto empty() {
            return new QuestProgressDto(false, 0, new int[0], false, false);
        }
    }

    /**
     * 服务端 → 客户端：章节定义（JSON 字符串）+ 每任务进度 + 大厅等级/评级/权限标记。
     *
     * @param chaptersJson     {@code JsonArray} 序列化后的全部章节
     * @param progress         任务 ID → 进度视图
     * @param hallLevel        玩家所属大厅等级（未入大厅为 0）
     * @param rank             玩家评级（空则 F）
     * @param canEdit          是否 OP2+（可保存排版/重载/重置）
     * @param canExportGlobal  是否 OP4 或单机房主
     * @param ftbLoaded        FTB Quests 是否已加载
     * @param openScreen       收到后是否主动打开主线界面
     */
    public record SyncMainlinePacket(String chaptersJson, Map<String, QuestProgressDto> progress,
                                     int hallLevel, String rank, boolean canEdit,
                                     boolean canExportGlobal, boolean ftbLoaded, boolean openScreen) {

        public SyncMainlinePacket {
            chaptersJson = chaptersJson == null ? "[]" : chaptersJson;
            progress = copyProgress(progress);
            rank = rank == null || rank.isBlank() ? "F" : rank;
        }

        public void encode(FriendlyByteBuf b) {
            b.writeUtf(this.chaptersJson, MAX_CHAPTERS_JSON);
            writeProgressMap(b, this.progress);
            b.writeVarInt(this.hallLevel);
            b.writeUtf(this.rank, MAX_ACTION_LENGTH);
            b.writeBoolean(this.canEdit);
            b.writeBoolean(this.canExportGlobal);
            b.writeBoolean(this.ftbLoaded);
            b.writeBoolean(this.openScreen);
        }

        public static SyncMainlinePacket decode(FriendlyByteBuf b) {
            String chaptersJson = b.readUtf(MAX_CHAPTERS_JSON);
            Map<String, QuestProgressDto> progress = readProgressMap(b);
            int hallLevel = b.readVarInt();
            String rank = b.readUtf(MAX_ACTION_LENGTH);
            boolean canEdit = b.readBoolean();
            boolean canExportGlobal = b.readBoolean();
            boolean ftbLoaded = b.readBoolean();
            boolean openScreen = b.readBoolean();
            return new SyncMainlinePacket(chaptersJson, progress, hallLevel, rank,
                    canEdit, canExportGlobal, ftbLoaded, openScreen);
        }

        public void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
                com.example.isekai_life.client.gui.ClientMainlineCache.applyFullSync(this);
                if (this.openScreen) {
                    com.example.isekai_life.client.gui.MainlineTreeScreen.openFromSync();
                }
            });
            context.setPacketHandled(true);
        }
    }

    // ------------------------------------------------------------------
    // 2. 单任务进度增量（S2C）
    // ------------------------------------------------------------------

    /** 服务端 → 客户端：只更新一个任务的进度视图。 */
    public record SyncMainlineProgressPacket(String questId, boolean completed, int claimedVersion,
                                             int[] counts, boolean unlocked, boolean canClaim) {

        public SyncMainlineProgressPacket {
            questId = questId == null ? "" : questId;
            counts = counts == null ? new int[0] : counts.clone();
        }

        public void encode(FriendlyByteBuf b) {
            b.writeUtf(this.questId, MAX_ID_LENGTH);
            b.writeBoolean(this.completed);
            b.writeVarInt(this.claimedVersion);
            writeInts(b, this.counts);
            b.writeBoolean(this.unlocked);
            b.writeBoolean(this.canClaim);
        }

        public static SyncMainlineProgressPacket decode(FriendlyByteBuf b) {
            String questId = b.readUtf(MAX_ID_LENGTH);
            boolean completed = b.readBoolean();
            int claimedVersion = b.readVarInt();
            int[] counts = readInts(b);
            boolean unlocked = b.readBoolean();
            boolean canClaim = b.readBoolean();
            return new SyncMainlineProgressPacket(questId, completed, claimedVersion,
                    counts, unlocked, canClaim);
        }

        public void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> com.example.isekai_life.client.gui.ClientMainlineCache.applyProgressUpdate(this));
            context.setPacketHandled(true);
        }
    }

    // ------------------------------------------------------------------
    // 3. 主线操作意图（C2S）
    // ------------------------------------------------------------------

    /**
     * 客户端 → 服务端：主线界面上的操作意图。所有权限与奖励判定都在服务端执行。
     *
     * @param action  open | claim | reload | export | reset | ftb_edit
     * @param payload claim 时为任务 ID，其余动作留空
     */
    public record MainlineActionPacket(String action, String payload) {

        public MainlineActionPacket {
            action = action == null ? "" : action;
            payload = payload == null ? "" : payload;
        }

        public void encode(FriendlyByteBuf b) {
            b.writeUtf(this.action, MAX_ACTION_LENGTH);
            b.writeUtf(this.payload, MAX_PAYLOAD_LENGTH);
        }

        public static MainlineActionPacket decode(FriendlyByteBuf b) {
            return new MainlineActionPacket(b.readUtf(MAX_ACTION_LENGTH), b.readUtf(MAX_PAYLOAD_LENGTH));
        }

        public void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            ServerPlayer p = context.getSender();
            if (p != null) {
                try {
                    perform(p, this.action, this.payload);
                } catch (RuntimeException ex) {
                    LOGGER.warn("主线操作包执行异常: action={} error={}", this.action, ex.toString());
                    Guild.say(p, "主线操作失败：" + errorMessage(ex));
                }
            }
            context.setPacketHandled(true);
        }

        private static void perform(ServerPlayer p, String action, String payload) {
            String normalized = action == null ? "" : action.trim().toLowerCase(Locale.ROOT);
            switch (normalized) {
                case "open" -> syncToPlayer(p, true);
                case "claim" -> claim(p, payload == null ? "" : payload.trim());
                case "reload" -> reload(p);
                case "export" -> export(p);
                case "reset" -> reset(p);
                case "ftb_edit" -> ftbEdit(p);
                default -> Guild.say(p, "未知主线操作：" + action);
            }
        }

        private static void claim(ServerPlayer p, String questId) {
            if (!p.isAlive() || p.isSpectator()) return;
            if (questId.isBlank()) {
                Guild.say(p, "领取失败：缺少任务 ID");
                return;
            }
            MainlineQuest quest = MainlineConfigManager.snapshot().questById().get(questId);
            if (MainlineProgressService.submitAndClaim(p, questId)) {
                String title = quest == null || quest.title().isBlank() ? questId : quest.title();
                Guild.say(p, "已领取主线任务奖励：「" + title + "」");
                syncToPlayer(p, false);
                return;
            }
            Guild.say(p, "领取失败：任务未解锁、尚未完成或奖励已领取（" + questId + "）");
        }

        private static void reload(ServerPlayer p) {
            if (!p.hasPermissions(2)) {
                Guild.say(p, "仅管理员可重载主线配置");
                return;
            }
            MinecraftServer server = p.server;
            boolean ok = MainlineConfigManager.reloadFromDisk(server);
            if (!ok) {
                Guild.say(p, "主线重载失败，已保留旧配置：" + joinErrors(MainlineConfigManager.lastErrors()));
            } else {
                MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
                Guild.say(p, "主线配置已重载：章节 " + snapshot.chapters().size()
                        + "，任务 " + snapshot.questById().size());
                if (!snapshot.warnings().isEmpty()) {
                    Guild.say(p, "重载提示：" + String.join("；", snapshot.warnings()));
                }
            }
            syncAll(server);
        }

        private static void export(ServerPlayer p) {
            if (!canExportGlobal(p)) {
                Guild.say(p, "仅服主或单机房主可导出全局配置");
                return;
            }
            int count = MainlineConfigManager.exportToGlobalConfig(p.server);
            if (count < 0) {
                Guild.say(p, "导出全局配置失败：" + joinErrors(MainlineConfigManager.lastErrors()));
                return;
            }
            Guild.say(p, "已导出 " + count + " 个章节到全局配置");
        }

        private static void reset(ServerPlayer p) {
            if (!p.hasPermissions(2)) {
                Guild.say(p, "仅管理员可重置世界主线覆盖");
                return;
            }
            MinecraftServer server = p.server;
            boolean ok = MainlineConfigManager.resetWorldOverride(server);
            if (!ok) {
                Guild.say(p, "重置世界主线覆盖失败：" + joinErrors(MainlineConfigManager.lastErrors()));
            } else {
                Guild.say(p, "已重置世界主线覆盖，恢复为全局配置/数据包层");
            }
            syncAll(server);
        }

        private static void ftbEdit(ServerPlayer p) {
            if (!FtbQuestsCompat.openFtbEditingMode(p)) {
                Guild.say(p, "进入 FTB Quests 编辑模式失败：请确认已安装 FTB Quests 且拥有 OP2 权限");
            }
        }
    }

    // ------------------------------------------------------------------
    // 4. 保存主线排版（C2S）
    // ------------------------------------------------------------------

    /**
     * 客户端 → 服务端：提交各任务节点的排版坐标。只改非 COMMAND 奖励节点的
     * {@code treeX/treeY}，其余字段与 COMMAND 节点整节点原样保留。
     */
    public record SaveMainlineLayoutPacket(Map<String, int[]> positions) {

        public SaveMainlineLayoutPacket {
            positions = copyPositions(positions);
        }

        public void encode(FriendlyByteBuf b) {
            b.writeVarInt(this.positions.size());
            for (Map.Entry<String, int[]> entry : this.positions.entrySet()) {
                b.writeUtf(entry.getKey(), MAX_ID_LENGTH);
                b.writeInt(entry.getValue()[0]);
                b.writeInt(entry.getValue()[1]);
            }
        }

        public static SaveMainlineLayoutPacket decode(FriendlyByteBuf b) {
            int size = b.readVarInt();
            if (size < 0 || size > MAX_LAYOUT_ENTRIES) {
                throw new DecoderException("主线排版包条目数非法: " + size);
            }
            Map<String, int[]> positions = new LinkedHashMap<>();
            for (int i = 0; i < size; i++) {
                String questId = b.readUtf(MAX_ID_LENGTH);
                positions.put(questId, new int[]{b.readInt(), b.readInt()});
            }
            return new SaveMainlineLayoutPacket(positions);
        }

        public void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            ServerPlayer p = context.getSender();
            if (p != null) {
                try {
                    apply(p, this.positions);
                } catch (RuntimeException ex) {
                    LOGGER.warn("保存主线排版异常: error={}", ex.toString());
                    Guild.say(p, "主线排版保存失败：" + errorMessage(ex));
                }
            }
            context.setPacketHandled(true);
        }

        private static void apply(ServerPlayer p, Map<String, int[]> positions) {
            if (!p.hasPermissions(2)) {
                Guild.say(p, "仅管理员可保存主线排版");
                return;
            }
            MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
            List<MainlineChapter> proposed = new ArrayList<>();
            for (MainlineChapter chapter : snapshot.chapters()) {
                List<MainlineQuest> quests = new ArrayList<>(chapter.quests().size());
                for (MainlineQuest quest : chapter.quests()) {
                    int[] pos = positions.get(quest.id());
                    // 含 COMMAND 奖励的节点整节点冻结：即使客户端带了坐标也不改。
                    if (quest.hasCommandReward() || pos == null) {
                        quests.add(quest);
                        continue;
                    }
                    quests.add(new MainlineQuest(
                            quest.id(), quest.chapterId(), quest.title(), quest.description(),
                            quest.icon(), pos[0], pos[1], quest.requires(), quest.requireMode(),
                            quest.autoClaim(), quest.rewardVersion(), quest.objectives(), quest.rewards()));
                }
                proposed.add(new MainlineChapter(
                        chapter.id(), chapter.order(), chapter.title(), chapter.subtitle(),
                        chapter.icon(), chapter.minHallLevel(), chapter.minRank(),
                        chapter.requiredQuests(), quests));
            }

            boolean ok = MainlineConfigManager.saveWorldOverride(p.server, proposed, false);
            if (!ok) {
                Guild.say(p, "主线排版保存失败：" + joinErrors(MainlineConfigManager.lastErrors()));
                return;
            }
            Guild.say(p, "主线排版已保存至当前世界配置");
            syncAll(p.server);
        }
    }

    // ------------------------------------------------------------------
    // 5. 全量章节保存（C2S）
    // ------------------------------------------------------------------

    /**
     * 客户端 → 服务端：提交整份章节 JSON。先校验 OP2 权限，再经
     * {@link MainlineConfigManager#saveWorldOverride} 内的严格编辑校验（含 DFS 环检测）
     * 后写入当前世界的覆写层；失败时只向玩家回传前 3 条错误。
     */
    public record SaveMainlineChaptersPacket(String chaptersJson) {

        public void encode(FriendlyByteBuf b) {
            b.writeUtf(this.chaptersJson == null ? "[]" : this.chaptersJson, 262144);
        }

        public static SaveMainlineChaptersPacket decode(FriendlyByteBuf b) {
            return new SaveMainlineChaptersPacket(b.readUtf(262144));
        }

        public void handle(Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            ServerPlayer p = context.getSender();
            if (p == null || p.server == null) {
                context.setPacketHandled(true);
                return;
            }
            try {
                if (!p.hasPermissions(2)) {
                    Guild.say(p, "仅管理员可编辑主线");
                    return;
                }
                JsonElement root = JsonParser.parseString(
                        this.chaptersJson == null ? "[]" : this.chaptersJson);
                if (!root.isJsonArray()) {
                    Guild.say(p, "保存失败：章节数据不是 JSON 数组");
                    return;
                }
                List<MainlineChapter> proposed = new ArrayList<>();
                for (JsonElement elem : root.getAsJsonArray()) {
                    proposed.add(MainlineCodec.parseChapter("", elem.getAsJsonObject()));
                }
                // 现有 Manager 返回 boolean（内部已走 validateClientEdit），失败详情从 lastErrors() 取前 3 条。
                boolean ok = MainlineConfigManager.saveWorldOverride(p.server, proposed, false);
                if (ok) {
                    Guild.say(p, "主线配置已保存至当前世界覆写（点击「导出JSON」可同步至全局配置）");
                    syncAll(p.server);
                } else {
                    List<String> errors = MainlineConfigManager.lastErrors();
                    if (errors == null || errors.isEmpty()) {
                        Guild.say(p, "保存失败：未知错误");
                    } else {
                        Guild.say(p, "保存失败：" + String.join("；",
                                errors.subList(0, Math.min(3, errors.size()))));
                    }
                }
            } catch (RuntimeException ex) {
                LOGGER.warn("保存主线章节异常: error={}", ex.toString());
                Guild.say(p, "保存失败：" + errorMessage(ex));
            } finally {
                context.setPacketHandled(true);
            }
        }
    }
}
