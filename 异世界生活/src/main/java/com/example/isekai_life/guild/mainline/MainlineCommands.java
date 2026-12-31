package com.example.isekai_life.guild.mainline;

import com.example.isekai_life.guild.Guild;
import com.example.isekai_life.guild.currency.IsekaiCurrency;
import com.example.isekai_life.guild.data.GuildHallSavedData;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineObjective;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineQuest;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineSnapshot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code /isekai_guild mainline ...} 子命令入口，由 {@link Guild#run} 分发，
 * 因此 {@code a[0]} 固定为 {@code "mainline"}。
 */
public final class MainlineCommands {

    private static final String RANKS = "FEDCBAS";
    private static final String GRANTABLE_RANKS = "EDCBAS";

    private MainlineCommands() {
    }

    public static void execute(ServerPlayer p, String[] a) {
        if (p == null) {
            return;
        }
        String sub = a == null || a.length < 2 || a[1] == null || a[1].isBlank()
                ? "status"
                : a[1].trim().toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> status(p);
            case "open", "tree" -> MainlinePackets.syncToPlayer(p, true);
            case "claim", "submit" -> claim(p, a);
            case "reload" -> reload(p);
            case "export" -> export(p);
            case "reset" -> reset(p);
            case "grant" -> grant(p, a);
            default -> Guild.say(p, "未知主线命令：" + sub
                    + "（可用：open / status / claim <id> / submit <id> / reload / export / reset / grant <type> <value>）");
        }
    }

    // ------------------------------------------------------------------
    // status
    // ------------------------------------------------------------------

    private static void status(ServerPlayer p) {
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        StringBuilder head = new StringBuilder("主线：")
                .append(snapshot.chapters().size()).append(" 章生效 / ")
                .append(snapshot.questById().size()).append(" 个任务");
        List<String> errors = MainlineConfigManager.lastErrors();
        if (!errors.isEmpty()) {
            head.append("（最近一次重载失败，仍沿用旧快照：").append(String.join("；", errors)).append("）");
        }
        Guild.say(p, head.toString());
        Guild.say(p, "进度：" + MainlineProgressService.journalSummary(p));

        List<String> claimable = new ArrayList<>();
        for (MainlineQuest quest : snapshot.questById().values()) {
            if (MainlineProgressService.canClaim(p, quest)) {
                claimable.add(titleOf(quest) + "(" + quest.id() + ")");
            }
        }
        Guild.say(p, "可领奖任务：" + (claimable.isEmpty() ? "无" : String.join("、", claimable)));
        Guild.say(p, "领奖：/isekai_guild mainline claim <id>（提交并领奖也可用 submit <id>）");
    }

    // ------------------------------------------------------------------
    // claim / submit
    // ------------------------------------------------------------------

    private static void claim(ServerPlayer p, String[] a) {
        if (a.length < 3 || a[2] == null || a[2].isBlank()) {
            throw new IllegalArgumentException("用法：/isekai_guild mainline claim <id>（或 submit <id>）");
        }
        String id = a[2].trim();
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        MainlineQuest quest = snapshot.questById().get(id);
        if (quest == null) {
            Guild.say(p, "领取失败：未找到主线任务 " + id + "，可用 /isekai_guild mainline status 查看可领奖任务");
            return;
        }
        String title = titleOf(quest);
        boolean ok = MainlineProgressService.submitAndClaim(p, id);
        if (ok) {
            Guild.say(p, "已提交并领取主线任务「" + title + "」（" + id + "）");
            return;
        }
        Guild.say(p, "领取失败：" + denialReason(p, snapshot, quest));
    }

    /** submitAndClaim 只返回布尔值，这里按 canClaim 的检查顺序还原具体原因。 */
    private static String denialReason(ServerPlayer p, MainlineSnapshot snapshot, MainlineQuest quest) {
        MainlineChapter chapter = snapshot.chapterById().get(quest.chapterId());
        if (chapter == null) {
            return "任务所属章节 " + quest.chapterId() + " 不存在";
        }
        if (!MainlineProgressService.chapterUnlocked(p, chapter)) {
            return "章节「" + (chapter.title().isBlank() ? chapter.id() : chapter.title()) + "」尚未解锁";
        }
        if (!MainlineProgressService.questUnlocked(p, quest)) {
            return "前置任务尚未完成";
        }
        if (MainlineProgressService.isClaimed(p, quest)) {
            return "该任务奖励已领取过";
        }

        List<MainlineObjective> objectives = quest.objectives();
        int[] counts = MainlineProgressService.progressCounts(p, quest);
        for (int i = 0; i < objectives.size(); i++) {
            MainlineObjective objective = objectives.get(i);
            if (objective == null || objective.count() <= 0) {
                continue;
            }
            int have = i < counts.length ? counts[i] : 0;
            if (have < objective.count()) {
                return "目标未完成「" + objectiveLabel(objective) + "」 " + have + "/" + objective.count();
            }
        }
        if (quest.hasConsumeObjective()) {
            return "提交材料不足";
        }
        return "当前不满足领取条件";
    }

    private static String objectiveLabel(MainlineObjective objective) {
        if (!objective.label().isBlank()) {
            return objective.label();
        }
        String type = objective.type() == null ? "目标" : objective.type().id();
        return objective.target().isBlank() ? type : type + " " + objective.target();
    }

    private static String titleOf(MainlineQuest quest) {
        return quest.title().isBlank() ? quest.id() : quest.title();
    }

    // ------------------------------------------------------------------
    // reload / export / reset
    // ------------------------------------------------------------------

    private static void reload(ServerPlayer p) {
        Guild.require(p.hasPermissions(2), "仅管理员");
        boolean ok = MainlineConfigManager.reloadFromDisk(p.server);
        if (!ok) {
            Guild.say(p, "主线重载失败，已保留旧配置：" + joinErrors(MainlineConfigManager.lastErrors()));
            return;
        }
        MainlineSnapshot snapshot = MainlineConfigManager.snapshot();
        Guild.say(p, "主线配置已重载：章节 " + snapshot.chapters().size() + "，任务 " + snapshot.questById().size());
        if (!snapshot.warnings().isEmpty()) {
            Guild.say(p, "重载提示：" + String.join("；", snapshot.warnings()));
        }
    }

    private static void export(ServerPlayer p) {
        Guild.require(p.hasPermissions(4)
                        || (p.server != null && p.server.isSingleplayerOwner(p.getGameProfile())),
                "仅服主或单机房主可导出全局配置");
        int count = MainlineConfigManager.exportToGlobalConfig(p.server);
        if (count < 0) {
            Guild.say(p, "导出全局配置失败：" + joinErrors(MainlineConfigManager.lastErrors()));
            return;
        }
        Path dir = FMLPaths.CONFIGDIR.get().resolve("isekai_life/mainline");
        Guild.say(p, "已导出 " + count + " 个章节到全局配置：" + dir);
    }

    private static void reset(ServerPlayer p) {
        Guild.require(p.hasPermissions(2), "仅管理员");
        boolean ok = MainlineConfigManager.resetWorldOverride(p.server);
        if (!ok) {
            Guild.say(p, "重置世界主线覆盖失败：" + joinErrors(MainlineConfigManager.lastErrors()));
            return;
        }
        Guild.say(p, "已重置世界主线覆盖，恢复为全局配置/数据包层");
    }

    // ------------------------------------------------------------------
    // grant（供 FTB Quests 奖励命令联动）
    // ------------------------------------------------------------------

    private static void grant(ServerPlayer p, String[] a) {
        Guild.require(p.hasPermissions(2), "仅管理员");
        Guild.require(a.length >= 4 && a[2] != null && a[3] != null,
                "用法：/isekai_guild mainline grant <coins|reputation|rank|milestone> <value>");
        String type = a[2].trim().toLowerCase(Locale.ROOT);
        String raw = a[3].trim();
        switch (type) {
            case "coins" -> grantCoins(p, raw);
            case "reputation" -> grantReputation(p, raw);
            case "rank" -> grantRank(p, raw);
            case "milestone" -> grantMilestone(p, raw);
            default -> throw new IllegalArgumentException(
                    "未知授予类型：" + type + "（支持 coins / reputation / rank / milestone）");
        }
    }

    private static void grantCoins(ServerPlayer p, String raw) {
        long amount = parseLong(raw, "金币数量");
        Guild.require(amount > 0 && amount <= Integer.MAX_VALUE,
                "金币数量必须在 1.." + Integer.MAX_VALUE + " 之间");
        IsekaiCurrency.reward(p, (int) amount);
        Guild.say(p, "已发放金币 " + amount);
    }

    private static void grantReputation(ServerPlayer p, String raw) {
        int delta = parseInt(raw, "声望变化值");
        CompoundTag person = Guild.person(p);
        long next = (long) person.getInt("reputation") + delta;
        int clamped = (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, next));
        person.putInt("reputation", clamped);
        Guild.say(p, "声望已调整为 " + clamped + "（变化 " + delta + "）");
    }

    private static void grantRank(ServerPlayer p, String raw) {
        String rank = raw.toUpperCase(Locale.ROOT);
        Guild.require(rank.length() == 1 && GRANTABLE_RANKS.contains(rank),
                "评级必须是 E、D、C、B、A、S 之一");
        CompoundTag person = Guild.person(p);
        String current = person.getString("rank").trim().toUpperCase(Locale.ROOT);
        int targetIndex = RANKS.indexOf(rank);
        int currentIndex = RANKS.indexOf(current);
        if (targetIndex > currentIndex) {
            person.putString("rank", rank);
            Guild.say(p, "评级已提升至 " + rank);
        } else {
            Guild.say(p, "当前评级 " + (current.isEmpty() ? "F" : current) + " 不低于 " + rank + "，未变更");
        }
    }

    private static void grantMilestone(ServerPlayer p, String raw) {
        int target = parseInt(raw, "里程碑");
        Guild.require(target >= 1 && target <= 5, "里程碑必须在 1..5 之间");
        GuildHallSavedData data = GuildHallSavedData.get(p);
        CompoundTag hall = data.find(p.getUUID());
        if (hall == null) {
            throw new IllegalArgumentException("未找到公会大厅记录，请先创建或加入公会");
        }
        int current = hall.getInt("milestone");
        if (target > current) {
            hall.putInt("milestone", target);
            data.setDirty();
            Guild.say(p, "大厅里程碑已提升至 " + target);
        } else {
            Guild.say(p, "当前里程碑 " + current + " 不低于 " + target + "，未变更");
        }
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    private static int parseInt(String raw, String label) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(label + " 必须是整数：" + raw);
        }
    }

    private static long parseLong(String raw, String label) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(label + " 必须是整数：" + raw);
        }
    }

    private static String joinErrors(List<String> errors) {
        return errors == null || errors.isEmpty() ? "未知错误" : String.join("；", errors);
    }
}
