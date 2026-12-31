package com.example.isekai_life.guild;

import com.example.isekai_life.guild.mainline.MainlineCodec;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineChapter;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineObjective;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineQuest;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineReward;
import com.example.isekai_life.guild.mainline.MainlineModels.MainlineSnapshot;
import com.example.isekai_life.guild.mainline.MainlineModels.ObjectiveType;
import com.example.isekai_life.guild.mainline.MainlineModels.RequireMode;
import com.example.isekai_life.guild.mainline.MainlineModels.RewardType;
import com.example.isekai_life.guild.mainline.MainlineValidator;
import com.example.isekai_life.guild.mainline.MainlineValidator.ValidationResult;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 冒险者大厅主线系统零依赖自检（可由 SelfCheck 直接调用 {@link #run()}）。
 *
 * <p>覆盖：JSON 往返与缺省回退、旧版 quests 自动转换、三层覆写优先级、
 * 基础结构与 DFS 环检测、悬空前置引用、OP2 命令奖励防提权、ALL/ANY 与评级解锁、
 * 以及默认第一章配置的内容与合法性。</p>
 */
public final class MainlineChecks {

    private static final String ICON = MainlineCodec.DEFAULT_ICON;
    private static final Path CONFIG_PATH = Path.of("src", "main", "resources", "data",
            "isekai_life", "isekai_mainline", "chapter_1_awakening.json");
    private static final Path LEGACY_DIR = Path.of("src", "main", "resources", "data",
            "isekai_life", "quests");

    private static int passed;
    private static int failed;

    private MainlineChecks() {
    }

    public static int run() {
        passed = 0;
        failed = 0;
        System.out.println("=== 异世界生活 · 冒险者大厅主线系统 自检 ===");

        checkEnumsAndDefaults();
        checkRoundTrip();
        checkLegacyConversion();
        checkLayerMerge();
        checkStructureValidation();
        checkCycleAndDangling();
        checkClientEditRules();
        checkUnlockRules();
        checkDefaultChapter();

        System.out.println("----------------------------------------");
        if (failed == 0) {
            System.out.println("MAINLINECHECK OK: " + passed + " 条断言全部通过");
        } else {
            System.out.println("MAINLINECHECK FAIL: 通过 " + passed + " 条，失败 " + failed + " 条");
        }
        return failed;
    }

    // ------------------------------------------------------------------
    // 枚举、缺省值与 JSON 往返
    // ------------------------------------------------------------------

    private static void checkEnumsAndDefaults() {
        boolean objectiveRoundTrip = true;
        for (ObjectiveType type : ObjectiveType.values()) {
            if (ObjectiveType.fromId(type.id()) != type) {
                objectiveRoundTrip = false;
            }
        }
        check(objectiveRoundTrip, "ObjectiveType.id()/fromId() 全量往返");
        check(ObjectiveType.fromId("complete") == ObjectiveType.COMMISSION,
                "旧 complete 别名映射为 COMMISSION");
        check(ObjectiveType.fromId("slot_build") == ObjectiveType.SLOT_BUILD,
                "slot_build 解析为 SLOT_BUILD");
        check(ObjectiveType.fromId("not_a_type") == null,
                "未知目标类型返回 null 交给校验器");

        boolean rewardRoundTrip = true;
        for (RewardType type : RewardType.values()) {
            if (RewardType.fromId(type.id()) != type) {
                rewardRoundTrip = false;
            }
        }
        check(rewardRoundTrip, "RewardType.id()/fromId() 全量往返");
        check(RewardType.fromId("not_a_reward") == null,
                "未知奖励类型返回 null 交给校验器");
        check(RequireMode.fromId("any") == RequireMode.ANY
                        && RequireMode.fromId(null) == RequireMode.ALL,
                "RequireMode 缺省回退 ALL、any 解析为 ANY");

        JsonObject minimal = JsonParser.parseString(
                "{\"order\":7,\"quests\":[{\"id\":\"q_default\",\"title\":\"缺省字段\","
                        + "\"objectives\":[{\"type\":\"kill\"}],"
                        + "\"rewards\":[{\"type\":\"coins\"}]}]}").getAsJsonObject();
        MainlineChapter chapter = MainlineCodec.parseChapter("fallback_ch", minimal);
        check("fallback_ch".equals(chapter.id()), "缺省章节 ID 回退为 fallbackId");
        check(chapter.order() == 7, "章节 order 正常解析");
        check(ICON.equals(chapter.icon()), "章节 icon 缺省为 isekai_life:isekai_ledger");
        check(chapter.quests().size() == 1, "缺省章节解析出 1 个任务");
        if (!chapter.quests().isEmpty()) {
            MainlineQuest quest = chapter.quests().get(0);
            check("fallback_ch".equals(quest.chapterId()), "任务 chapter_id 回退为所属章节 ID");
            check(ICON.equals(quest.icon()), "任务 icon 缺省为默认图标");
            check(quest.requireMode() == RequireMode.ALL, "任务 requireMode 缺省为 ALL");
            check(quest.rewardVersion() == 1, "任务 rewardVersion 缺省为 1");
            check(!quest.autoClaim(), "任务 auto_claim 缺省为 false");
            check(quest.objectives().size() == 1 && quest.objectives().get(0).count() == 1,
                    "目标 count 缺省为 1");
            check(quest.rewards().size() == 1 && quest.rewards().get(0).count() == 1,
                    "奖励 count 缺省为 1");
            check(quest.objectives().get(0).type() == ObjectiveType.KILL
                            && quest.objectives().get(0).maxY() == null
                            && !quest.objectives().get(0).requireNoSilkTouch(),
                    "缺省目标字段保持安全值");
        }

        MainlineChapter unknownTypeChapter = MainlineCodec.parseChapter("x",
                JsonParser.parseString("{\"quests\":[{\"id\":\"q\",\"title\":\"t\","
                        + "\"objectives\":[{\"type\":\"unknown_obj\"}]}]}")
                        .getAsJsonObject());
        check(!unknownTypeChapter.quests().isEmpty()
                        && unknownTypeChapter.quests().get(0).objectives().get(0).type() == null,
                "未知目标类型在解析后保持 null");

        boolean consumeFlag = new MainlineObjective(ObjectiveType.COLLECT, "minecraft:diamond",
                1, "", true, "", 0, 0, 0, 0, null, null, false, "").consume();
        check(consumeFlag, "目标 consume 字段可序列化保留");
    }

    private static void checkRoundTrip() {
        MainlineChapter original;
        try {
            original = loadChapter(CONFIG_PATH, "chapter_1_awakening");
        } catch (Exception ex) {
            check(false, "读取默认章节用于 JSON 往返: " + ex.getMessage());
            return;
        }

        JsonObject encoded = MainlineCodec.toJson(original);
        MainlineChapter decoded = MainlineCodec.parseChapter("ignored_fallback", encoded);
        check(original.equals(decoded), "JSON 往返序列化后章节结构完全一致");

        String pretty = MainlineCodec.toPrettyJson(original);
        JsonObject prettyObject = JsonParser.parseString(pretty).getAsJsonObject();
        MainlineChapter prettyDecoded = MainlineCodec.parseChapter("ignored_fallback", prettyObject);
        check(original.equals(prettyDecoded), "漂亮缩进导出解析后与原章节一致");
        check(pretty.contains("\n") && pretty.contains("\"objectives\"")
                        && pretty.contains("\"require_no_silk_touch\""),
                "漂亮缩进导出包含换行与嵌套目标字段");

        check(encoded.has("quests") && encoded.has("required_quests")
                        && encoded.has("min_hall_level") && encoded.has("min_rank"),
                "toJson 使用稳定的 snake_case 章节字段");
        JsonObject firstQuest = encoded.getAsJsonArray("quests").get(0).getAsJsonObject();
        check(firstQuest.has("tree_x") && firstQuest.has("require_mode")
                        && firstQuest.has("auto_claim") && firstQuest.has("reward_version"),
                "toJson 使用稳定的 snake_case 任务字段");
        JsonObject diamondObjective = encoded.getAsJsonArray("quests").get(1)
                .getAsJsonObject().getAsJsonArray("objectives").get(0).getAsJsonObject();
        check(diamondObjective.has("max_y") && diamondObjective.has("require_no_silk_touch"),
                "toJson 输出目标约束字段 max_y / require_no_silk_touch");
    }

    // ------------------------------------------------------------------
    // 旧版 quests/*.json 兼容转换
    // ------------------------------------------------------------------

    private static void checkLegacyConversion() {
        Map<String, JsonObject> legacy = new LinkedHashMap<>();
        try {
            // 故意倒序放入，验证转换器自行按 order 排序。
            for (String id : List.of("rank_f_to_e", "ch1_02_diamond_awakening",
                    "ch1_01_guild_foundation")) {
                legacy.put(id, readJson(LEGACY_DIR.resolve(id + ".json")));
            }
        } catch (Exception ex) {
            check(false, "读取旧版 quests/*.json: " + ex.getMessage());
            return;
        }

        MainlineChapter chapter = MainlineCodec.convertLegacyQuests(legacy);
        check("chapter_1_awakening".equals(chapter.id()),
                "旧版任务转换章节 ID 为 chapter_1_awakening");
        check(chapter.order() == 1, "旧版兼容章节 order 为 1");
        check("第一章 · 协会启程".equals(chapter.title()), "旧版兼容章节沿用第一章标题");
        check(ICON.equals(chapter.icon()), "旧版兼容章节约图标为默认图标");

        List<String> actualIds = new ArrayList<>();
        for (MainlineQuest quest : chapter.quests()) {
            actualIds.add(quest.id());
        }
        List<String> expectedIds = List.of("ch1_01_guild_foundation",
                "ch1_02_diamond_awakening", "rank_f_to_e");
        check(actualIds.equals(expectedIds), "旧任务按 order 转为 3 个有序节点");
        check(chapter.quests().size() == 3, "旧任务转换章节包含 3 个任务");
        if (chapter.quests().size() != 3) {
            return;
        }

        MainlineQuest foundation = chapter.quests().get(0);
        MainlineQuest diamond = chapter.quests().get(1);
        MainlineQuest rank = chapter.quests().get(2);

        check("协会奠基".equals(foundation.title())
                        && "钻石觉醒".equals(diamond.title())
                        && "晋升考核".equals(rank.title()),
                "旧任务映射中文标题（协会奠基 / 钻石觉醒 / 晋升考核）");
        check(foundation.requires().isEmpty(), "旧任务首节点无前置");
        check(diamond.requires().equals(List.of("ch1_01_guild_foundation")),
                "旧任务钻石觉醒前置为协会奠基");
        check(rank.requires().equals(List.of("ch1_02_diamond_awakening")),
                "旧任务晋升考核前置为钻石觉醒");
        check(chapter.quests().stream().allMatch(MainlineQuest::autoClaim),
                "旧任务转换保留完成即领取语义");
        check(chapter.quests().stream().allMatch(q -> q.requireMode() == RequireMode.ALL),
                "旧任务顺序链使用 ALL 前置模式");

        MainlineObjective foundationObjective = onlyObjective(foundation);
        check(foundationObjective != null
                        && foundationObjective.type() == ObjectiveType.COMMISSION
                        && "F".equals(foundationObjective.target())
                        && foundationObjective.count() == 2,
                "旧 complete 任务转为 commission(F) ×2");
        MainlineObjective diamondObjective = onlyObjective(diamond);
        check(diamondObjective != null
                        && diamondObjective.type() == ObjectiveType.MINE
                        && "minecraft:diamond".equals(diamondObjective.target())
                        && diamondObjective.count() == 1,
                "旧 mine 任务转为 mine(minecraft:diamond) ×1");
        MainlineObjective rankObjective = onlyObjective(rank);
        check(rankObjective != null
                        && rankObjective.type() == ObjectiveType.KILL
                        && "twilightforest:naga".equals(rankObjective.target())
                        && "minecraft:elder_guardian".equals(rankObjective.fallback())
                        && rankObjective.count() == 1,
                "旧 kill 任务保留 target / fallback / count");

        MainlineReward rankReward = firstReward(rank, RewardType.RANK);
        check(rankReward != null && "E".equals(rankReward.rank()),
                "旧 rank 字段转为 RANK(E) 奖励");
        MainlineReward milestone = firstReward(rank, RewardType.MILESTONE);
        check(milestone != null && milestone.milestone() == 2,
                "rank_f_to_e 附带 milestone 2 奖励");
        boolean onlyRankHasMilestone = true;
        for (MainlineQuest quest : chapter.quests()) {
            if (!"rank_f_to_e".equals(quest.id())
                    && firstReward(quest, RewardType.MILESTONE) != null) {
                onlyRankHasMilestone = false;
            }
        }
        check(onlyRankHasMilestone, "milestone 2 仅附加在 rank_f_to_e 上");

        ValidationResult validation = MainlineValidator.validateAndBuild(List.of(chapter));
        check(validation.ok(), "旧版任务自动转换章节通过校验"
                + (validation.ok() ? "" : ": " + errorsText(validation)));
    }

    // ------------------------------------------------------------------
    // 三层覆写优先级
    // ------------------------------------------------------------------

    private static void checkLayerMerge() {
        MainlineChapter legacyShared = chapter("shared_a", 2, "legacy-a");
        MainlineChapter configShared = chapter("shared_a", 2, "config-a");
        MainlineChapter worldShared = chapter("shared_a", 2, "world-a");
        MainlineChapter legacyConfig = chapter("config_only", 1, "legacy-b");
        MainlineChapter configConfig = chapter("config_only", 1, "config-b");
        MainlineChapter legacyOnly = chapter("legacy_only", 3, "legacy-c");
        MainlineChapter worldOnly = chapter("world_only", 0, "world-c");

        Map<String, MainlineChapter> legacy = new LinkedHashMap<>();
        legacy.put("shared_a", legacyShared);
        legacy.put("config_only", legacyConfig);
        legacy.put("legacy_only", legacyOnly);
        Map<String, MainlineChapter> config = new LinkedHashMap<>();
        config.put("shared_a", configShared);
        config.put("config_only", configConfig);
        Map<String, MainlineChapter> world = new LinkedHashMap<>();
        world.put("shared_a", worldShared);
        world.put("world_only", worldOnly);

        List<MainlineChapter> merged = MainlineCodec.mergeLayers(legacy, config, world);
        check(merged.size() == 4, "三层合并保留四个唯一章节");
        List<String> order = new ArrayList<>();
        for (MainlineChapter chapter : merged) {
            order.add(chapter.id());
        }
        check(order.equals(List.of("world_only", "config_only", "shared_a", "legacy_only")),
                "三层合并结果按 order 排序");
        MainlineChapter shared = findChapter(merged, "shared_a");
        check(shared != null && "world-a".equals(shared.title()),
                "world 层覆盖 config 与 datapack/legacy 同名章节");
        MainlineChapter configOnly = findChapter(merged, "config_only");
        check(configOnly != null && "config-b".equals(configOnly.title()),
                "config 层覆盖 datapack/legacy 同名章节");
        MainlineChapter legacyOnlyFound = findChapter(merged, "legacy_only");
        check(legacyOnlyFound != null && "legacy-c".equals(legacyOnlyFound.title()),
                "仅存在于 datapack/legacy 的章节被保留");
        MainlineChapter worldOnlyFound = findChapter(merged, "world_only");
        check(worldOnlyFound != null && "world-c".equals(worldOnlyFound.title()),
                "仅存在于 world 的章节被保留");

        List<MainlineChapter> withNullLayers = MainlineCodec.mergeLayers(legacy, null, null);
        check(withNullLayers.size() == 3 && findChapter(withNullLayers, "shared_a") == legacyShared,
                "mergeLayers 容忍 null 层并保留原始章节");
    }

    // ------------------------------------------------------------------
    // 基础结构校验
    // ------------------------------------------------------------------

    private static void checkStructureValidation() {
        MainlineQuest valid = quest("valid_q", "ch_valid", "有效任务", List.of(), RequireMode.ALL,
                List.of(objective(ObjectiveType.KILL, "minecraft:zombie", 1)), List.of(coins(10)));
        MainlineChapter validChapter = chapter("ch_valid", 1, "有效章节", List.of(valid));
        check(MainlineValidator.validateAndBuild(List.of(validChapter)).ok(),
                "合法最小章节通过基础校验");

        var names = new java.util.HashSet<String>();
        check(MainlineValidator.acceptChapterFile(names, "Act1.json")
                && !MainlineValidator.acceptChapterFile(names, "act1.json"), "拒绝章节文件大小写冲突");
        check(!MainlineValidator.acceptChapterFile(names, "CON.json")
                && !MainlineValidator.acceptChapterFile(names, "a".repeat(251) + ".json"),
                "拒绝设备名和过长文件名");

        ValidationResult duplicateChapter = MainlineValidator.validateAndBuild(List.of(
                validChapter, chapter("ch_valid", 2, "重复章节", List.of())));
        check(!duplicateChapter.ok() && errorsText(duplicateChapter).contains("章节 ID 重复"),
                "重复章节 ID 被拦截");

        MainlineQuest duplicateQuest = quest("valid_q", "ch_second", "另一个任务", List.of(),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "minecraft:zombie", 1)),
                List.of());
        ValidationResult duplicateQuestResult = MainlineValidator.validateAndBuild(List.of(
                validChapter, chapter("ch_second", 2, "第二章", List.of(duplicateQuest))));
        check(!duplicateQuestResult.ok() && errorsText(duplicateQuestResult).contains("全局重复"),
                "跨章节重复任务 ID 被拦截");

        ValidationResult blankChapterId = MainlineValidator.validateAndBuild(List.of(
                chapter("   ", 1, "空白章节", List.of())));
        check(!blankChapterId.ok() && errorsText(blankChapterId).contains("章节 ID 不能为空"),
                "空白章节 ID 被拦截");

        MainlineQuest emptyTitle = quest("q_empty_title", "ch_empty_title", "   ", List.of(),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        ValidationResult emptyTitleResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_empty_title", 1, "标题章节", List.of(emptyTitle))));
        check(!emptyTitleResult.ok() && errorsText(emptyTitleResult).contains("任务标题不能为空"),
                "空任务标题被拦截");

        MainlineQuest zeroObjectives = quest("q_zero_obj", "ch_zero_obj", "零目标", List.of(),
                RequireMode.ALL, List.of(), List.of());
        ValidationResult zeroObjectiveResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_zero_obj", 1, "零目标章节", List.of(zeroObjectives))));
        check(!zeroObjectiveResult.ok() && errorsText(zeroObjectiveResult).contains("目标数量"),
                "0 个目标的任务被拦截");

        List<MainlineObjective> nineObjectives = new ArrayList<>();
        for (int index = 0; index < 9; index++) {
            nineObjectives.add(objective(ObjectiveType.KILL, "x", 1));
        }
        MainlineQuest tooManyObjectives = quest("q_nine_obj", "ch_nine_obj", "九目标", List.of(),
                RequireMode.ALL, nineObjectives, List.of());
        ValidationResult nineObjectivesResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_nine_obj", 1, "九目标章节", List.of(tooManyObjectives))));
        check(!nineObjectivesResult.ok() && errorsText(nineObjectivesResult).contains("目标数量"),
                "超过 8 个目标的任务被拦截");

        List<MainlineReward> nineRewards = new ArrayList<>();
        for (int index = 0; index < 9; index++) {
            nineRewards.add(coins(1));
        }
        MainlineQuest tooManyRewards = quest("q_nine_reward", "ch_nine_reward", "九奖励", List.of(),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 1)), nineRewards);
        ValidationResult nineRewardsResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_nine_reward", 1, "九奖励章节", List.of(tooManyRewards))));
        check(!nineRewardsResult.ok() && errorsText(nineRewardsResult).contains("奖励数量"),
                "超过 8 个奖励的任务被拦截");

        MainlineQuest zeroCount = quest("q_zero_count", "ch_zero_count", "零计数", List.of(),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 0)), List.of());
        ValidationResult zeroCountResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_zero_count", 1, "零计数章节", List.of(zeroCount))));
        check(!zeroCountResult.ok() && errorsText(zeroCountResult).contains("count"),
                "目标 count < 1 被拦截");

        MainlineQuest unknownObjective = quest("q_unknown_obj", "ch_unknown_obj", "未知目标",
                List.of(), RequireMode.ALL, List.of(objective(null, "x", 1)), List.of());
        ValidationResult unknownObjectiveResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_unknown_obj", 1, "未知目标章节", List.of(unknownObjective))));
        check(!unknownObjectiveResult.ok()
                        && errorsText(unknownObjectiveResult).contains("类型为空或未知"),
                "未知目标类型被拦截");

        MainlineQuest unknownReward = quest("q_unknown_reward", "ch_unknown_reward", "未知奖励",
                List.of(), RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 1)),
                List.of(new MainlineReward(null, "", 1, "", 0L, 0, "", 0, "", "")));
        ValidationResult unknownRewardResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_unknown_reward", 1, "未知奖励章节", List.of(unknownReward))));
        check(!unknownRewardResult.ok()
                        && errorsText(unknownRewardResult).contains("类型为空或未知"),
                "未知奖励类型被拦截");

        List<MainlineQuest> manyQuests = new ArrayList<>();
        for (int index = 0; index < 129; index++) {
            String id = "many_" + index;
            manyQuests.add(quest(id, "ch_many", "任务" + index, List.of(), RequireMode.ALL,
                    List.of(objective(ObjectiveType.KILL, "x", 1)), List.of()));
        }
        List<MainlineQuest> deep = new ArrayList<>();
        for (int i = 0; i < 10000; i++) {
            deep.add(quest("deep_" + i, "deep", "深链", i == 9999 ? List.of() : List.of("deep_" + (i + 1)),
                    RequireMode.ALL, manyQuests.get(0).objectives(), List.of()));
        }
        check(!MainlineValidator.validateAndBuild(List.of(chapter("deep", 1, "越界链", deep))).ok(),
                "超长前置链在递归前拒绝");
        ValidationResult manyQuestsResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_many", 1, "任务上限章节", manyQuests)));
        check(!manyQuestsResult.ok() && errorsText(manyQuestsResult).contains("128"),
                "全局任务总数超过 128 被拦截");
    }

    // ------------------------------------------------------------------
    // DFS 环检测与悬空引用
    // ------------------------------------------------------------------

    private static void checkCycleAndDangling() {
        MainlineQuest cycleA = quest("cycle_a", "ch_cycle", "环A", List.of("cycle_b"),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        MainlineQuest cycleB = quest("cycle_b", "ch_cycle", "环B", List.of("cycle_c"),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        MainlineQuest cycleC = quest("cycle_c", "ch_cycle", "环C", List.of("cycle_a"),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        ValidationResult cycleResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_cycle", 1, "循环章节", List.of(cycleA, cycleB, cycleC))));
        String cycleErrors = errorsText(cycleResult);
        check(!cycleResult.ok(), "DFS 环检测拒绝任务依赖环");
        check(cycleErrors.contains("任务前置依赖存在环")
                        && cycleErrors.contains("cycle_a -> cycle_b -> cycle_c -> cycle_a"),
                "环检测错误包含完整环路径");

        MainlineQuest selfLoop = quest("self_loop", "ch_self", "自环", List.of("self_loop"),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        ValidationResult selfLoopResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_self", 1, "自环章节", List.of(selfLoop))));
        check(!selfLoopResult.ok() && errorsText(selfLoopResult).contains("self_loop -> self_loop"),
                "DFS 环检测拦截自依赖");

        MainlineQuest danglingQuest = quest("dangling_q", "ch_dangling", "悬空前置",
                List.of("missing_prereq"), RequireMode.ALL,
                List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        ValidationResult danglingResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_dangling", 1, "悬空章节", List.of(danglingQuest))));
        String danglingErrors = errorsText(danglingResult);
        check(!danglingResult.ok() && danglingErrors.contains("requires")
                        && danglingErrors.contains("missing_prereq"),
                "悬空任务前置引用被拦截");

        MainlineQuest existing = quest("existing_q", "ch_req", "现有任务", List.of(),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        ValidationResult chapterRequiredResult = MainlineValidator.validateAndBuild(List.of(
                chapter("ch_req", 1, "章节前置", List.of("missing_chapter_prereq"),
                        List.of(existing))));
        String chapterRequiredErrors = errorsText(chapterRequiredResult);
        check(!chapterRequiredResult.ok()
                        && chapterRequiredErrors.contains("requiredQuests")
                        && chapterRequiredErrors.contains("missing_chapter_prereq"),
                "悬空章节前置引用被拦截");
    }

    // ------------------------------------------------------------------
    // OP2 客户端编辑：COMMAND 防护
    // ------------------------------------------------------------------

    private static void checkClientEditRules() {
        MainlineQuest pre = quest("q_pre", "ch_client", "准备任务", List.of(), RequireMode.ALL,
                List.of(objective(ObjectiveType.KILL, "minecraft:zombie", 1)), List.of(coins(10)));
        MainlineQuest pre2 = quest("q_pre2", "ch_client", "替代前置", List.of(), RequireMode.ALL,
                List.of(objective(ObjectiveType.KILL, "minecraft:skeleton", 1)), List.of(coins(10)));
        MainlineReward command = commandReward("say mainline-command");
        MainlineQuest commandQuest = quest("q_cmd", "ch_client", "命令节点", List.of("q_pre"),
                RequireMode.ALL, false, 1,
                List.of(objective(ObjectiveType.KILL, "minecraft:zombie", 1)),
                List.of(command, coins(20)));
        MainlineChapter active = chapter("ch_client", 1, "客户端章节",
                List.of(pre, pre2, commandQuest));
        ValidationResult activeResult = MainlineValidator.validateAndBuild(List.of(active));
        check(activeResult.ok(), "客户端编辑测试基线通过校验");
        if (!activeResult.ok()) {
            return;
        }
        MainlineSnapshot current = activeResult.snapshot();

        ValidationResult unchanged = MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, active.quests())), false);
        check(unchanged.ok(), "OP2 原样提交主线可通过");

        MainlineChapter gated = new MainlineChapter(active.id(), active.order(), active.title(),
                active.subtitle(), active.icon(), 9, "A", List.of(), active.quests());
        MainlineSnapshot locked = MainlineValidator.validateAndBuild(List.of(gated)).snapshot();
        check(!MainlineValidator.validateClientEdit(locked, List.of(active), false).ok(),
                "OP2 不可绕过命令节点的章节门槛");
        MainlineQuest modifiedPre = copyQuest(pre, pre.requires(), pre.requireMode(), pre.autoClaim(),
                pre.rewardVersion(), pre2.objectives(), pre.rewards());
        check(!MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, replaceQuest(active.quests(), modifiedPre))), false).ok(),
                "OP2 不可替换命令节点的前置目标");

        MainlineQuest addedCommand = quest("q_added_cmd", "ch_client", "新增命令任务", List.of(),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "minecraft:zombie", 1)),
                List.of(commandReward("say added")));
        List<MainlineQuest> withAddedCommand = new ArrayList<>(active.quests());
        withAddedCommand.add(addedCommand);
        ValidationResult addedCommandResult = MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, withAddedCommand)), false);
        check(!addedCommandResult.ok()
                        && errorsText(addedCommandResult).contains("COMMAND"),
                "OP2 拦截新增含 COMMAND 奖励的任务");

        MainlineQuest preWithCommand = copyQuest(pre, pre.requires(), pre.requireMode(),
                pre.autoClaim(), pre.rewardVersion(), pre.objectives(),
                List.of(coins(10), commandReward("say pre-command")));
        List<MainlineQuest> withPreCommand = replaceQuest(active.quests(), preWithCommand);
        ValidationResult preCommandResult = MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, withPreCommand)), false);
        check(!preCommandResult.ok()
                        && errorsText(preCommandResult).contains("COMMAND")
                        && errorsText(preCommandResult).contains("q_pre"),
                "OP2 拦截给原本无 COMMAND 的任务新增命令奖励");

        List<MainlineQuest> withoutCommandQuest = new ArrayList<>();
        for (MainlineQuest quest : active.quests()) {
            if (!"q_cmd".equals(quest.id())) {
                withoutCommandQuest.add(quest);
            }
        }
        ValidationResult deleteResult = MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, withoutCommandQuest)), false);
        check(!deleteResult.ok() && errorsText(deleteResult).contains("禁止删除")
                        && errorsText(deleteResult).contains("q_cmd"),
                "OP2 拦截删除已有 COMMAND 节点");

        MainlineQuest objectiveChanged = copyQuest(commandQuest, commandQuest.requires(),
                commandQuest.requireMode(), commandQuest.autoClaim(), commandQuest.rewardVersion(),
                List.of(objective(ObjectiveType.KILL, "minecraft:zombie", 2)),
                commandQuest.rewards());
        checkCommandMutationBlocked(current, active, objectiveChanged, "objectives",
                "OP2 拦截修改 COMMAND 节点的触发条件（目标计数 1 -> 2）");

        MainlineQuest requiresChanged = copyQuest(commandQuest, List.of("q_pre2"),
                commandQuest.requireMode(), commandQuest.autoClaim(), commandQuest.rewardVersion(),
                commandQuest.objectives(), commandQuest.rewards());
        checkCommandMutationBlocked(current, active, requiresChanged, "requires",
                "OP2 拦截修改 COMMAND 节点的前置依赖");

        MainlineQuest modeChanged = copyQuest(commandQuest, commandQuest.requires(),
                RequireMode.ANY, commandQuest.autoClaim(), commandQuest.rewardVersion(),
                commandQuest.objectives(), commandQuest.rewards());
        checkCommandMutationBlocked(current, active, modeChanged, "requireMode",
                "OP2 拦截修改 COMMAND 节点的 requireMode");

        MainlineQuest autoClaimChanged = copyQuest(commandQuest, commandQuest.requires(),
                commandQuest.requireMode(), !commandQuest.autoClaim(),
                commandQuest.rewardVersion(), commandQuest.objectives(), commandQuest.rewards());
        checkCommandMutationBlocked(current, active, autoClaimChanged, "autoClaim",
                "OP2 拦截修改 COMMAND 节点的 autoClaim");

        MainlineQuest versionChanged = copyQuest(commandQuest, commandQuest.requires(),
                commandQuest.requireMode(), commandQuest.autoClaim(),
                commandQuest.rewardVersion() + 1, commandQuest.objectives(),
                commandQuest.rewards());
        checkCommandMutationBlocked(current, active, versionChanged, "rewardVersion",
                "OP2 拦截修改 COMMAND 节点的 rewardVersion");

        List<MainlineReward> changedRewards = new ArrayList<>(commandQuest.rewards());
        changedRewards.add(coins(1));
        MainlineQuest rewardsChanged = copyQuest(commandQuest, commandQuest.requires(),
                commandQuest.requireMode(), commandQuest.autoClaim(), commandQuest.rewardVersion(),
                commandQuest.objectives(), changedRewards);
        checkCommandMutationBlocked(current, active, rewardsChanged, "rewards",
                "OP2 拦截修改 COMMAND 节点的 rewards");

        MainlineQuest normalAdded = quest("q_added_normal", "ch_client", "普通新增", List.of(),
                RequireMode.ALL, List.of(objective(ObjectiveType.KILL, "minecraft:zombie", 1)),
                List.of(coins(5)));
        List<MainlineQuest> withNormal = new ArrayList<>(active.quests());
        withNormal.add(normalAdded);
        ValidationResult normalResult = MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, withNormal)), false);
        check(normalResult.ok(), "OP2 允许新增不含 COMMAND 的普通任务");

        ValidationResult allowAdd = MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, withAddedCommand)), true);
        check(allowAdd.ok(), "allowCommandEdit=true 时允许新增含 COMMAND 的任务");

        ValidationResult allowEdit = MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, replaceQuest(active.quests(), objectiveChanged))), true);
        check(allowEdit.ok(), "allowCommandEdit=true 时允许修改 COMMAND 节点");
    }

    private static void checkCommandMutationBlocked(
            MainlineSnapshot current,
            MainlineChapter active,
            MainlineQuest mutated,
            String changedField,
            String scenario) {
        List<MainlineQuest> proposedQuests = replaceQuest(active.quests(), mutated);
        ValidationResult result = MainlineValidator.validateClientEdit(current,
                List.of(copyChapter(active, proposedQuests)), false);
        String errors = errorsText(result);
        check(!result.ok() && errors.contains("q_cmd")
                        && errors.contains("COMMAND") && errors.contains(changedField),
                scenario);
    }

    // ------------------------------------------------------------------
    // ALL / ANY、章节解锁与快照排序
    // ------------------------------------------------------------------

    private static void checkUnlockRules() {
        MainlineQuest unlockA = quest("unlock_a", "ch_unlock", List.of(), RequireMode.ALL,
                List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        MainlineQuest unlockB = quest("unlock_b", "ch_unlock", List.of(), RequireMode.ALL,
                List.of(objective(ObjectiveType.KILL, "y", 1)), List.of());
        MainlineQuest requireAll = quest("unlock_all", "ch_unlock", "全部前置",
                List.of("unlock_a", "unlock_b"), RequireMode.ALL,
                List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        MainlineQuest requireAny = quest("unlock_any", "ch_unlock", "任一前置",
                List.of("unlock_a", "unlock_b"), RequireMode.ANY,
                List.of(objective(ObjectiveType.KILL, "x", 1)), List.of());
        MainlineQuest rootAny = quest("unlock_root_any", "ch_unlock", "无条件ANY",
                List.of(), RequireMode.ANY, List.of(objective(ObjectiveType.KILL, "x", 1)),
                List.of());
        MainlineChapter lockedChapter = new MainlineChapter("ch_unlock", 1, "解锁规则", "",
                ICON, 2, "C", List.of("unlock_a"),
                List.of(unlockA, unlockB, requireAll, requireAny, rootAny));
        MainlineSnapshot snapshot = MainlineSnapshot.of(List.of(lockedChapter), List.of());

        check(!snapshot.isQuestUnlocked(requireAll, Set.of("unlock_a")),
                "ALL 前置只完成一个时未解锁");
        check(snapshot.isQuestUnlocked(requireAll, Set.of("unlock_a", "unlock_b")),
                "ALL 前置全部完成时解锁");
        check(snapshot.isQuestUnlocked(requireAny, Set.of("unlock_b")),
                "ANY 前置完成任意一个时解锁");
        check(!snapshot.isQuestUnlocked(requireAny, Set.of()),
                "ANY 前置一个都未完成时未解锁");
        check(snapshot.isQuestUnlocked(rootAny, null),
                "无前置任务无论 ALL/ANY 均解锁");
        check(!snapshot.isQuestUnlocked(requireAll, null),
                "有前置任务且完成集合为 null 时不解锁");

        check(!snapshot.isChapterUnlocked(lockedChapter, 1, "S", Set.of("unlock_a")),
                "大厅等级不足时章节未解锁");
        check(!snapshot.isChapterUnlocked(lockedChapter, 2, "D", Set.of("unlock_a")),
                "评级低于 C 时章节未解锁");
        check(!snapshot.isChapterUnlocked(lockedChapter, 2, "C", Set.of()),
                "章节前置任务未完成时未解锁");
        check(snapshot.isChapterUnlocked(lockedChapter, 2, "C", Set.of("unlock_a")),
                "大厅 2 级、C 级且章节前置完成后解锁");
        check(snapshot.isChapterUnlocked(lockedChapter, 3, "S", Set.of("unlock_a")),
                "评级高于最低要求且大厅等级达标时解锁");
        check(snapshot.isChapterUnlocked(lockedChapter, 2, "c", Set.of("unlock_a")),
                "评级判定兼容小写");
        check(!snapshot.isChapterUnlocked(lockedChapter, 5, null, Set.of("unlock_a")),
                "章节有评级要求但当前评级为空时未解锁");
        check(!snapshot.isChapterUnlocked(lockedChapter, 5, "X", Set.of("unlock_a")),
                "未知评级不能解锁有评级要求的章节");

        MainlineChapter openChapter = new MainlineChapter("ch_open", 2, "开放章节", "",
                ICON, 0, "", List.of(), List.of());
        check(snapshot.isChapterUnlocked(openChapter, 0, "F", Set.of())
                        && snapshot.isChapterUnlocked(openChapter, 0, null, Set.of()),
                "大厅/评级/章节前置均为空时默认解锁");

        String[] ranks = {"F", "E", "D", "C", "B", "A", "S"};
        MainlineChapter sGate = new MainlineChapter("ch_s_gate", 3, "S级章节", "",
                ICON, 0, "S", List.of(), List.of());
        boolean rankOrderOk = true;
        for (int index = 0; index < ranks.length; index++) {
            boolean expected = index >= 6;
            if (snapshot.isChapterUnlocked(sGate, 0, ranks[index], Set.of()) != expected) {
                rankOrderOk = false;
            }
        }
        check(rankOrderOk, "评级序 F < E < D < C < B < A < S 判定正确");

        MainlineChapter sortB = chapter("sort_b", 2, "后序章节");
        MainlineChapter sortA = chapter("sort_a", 1, "前序章节");
        MainlineSnapshot sorted = MainlineSnapshot.of(List.of(sortB, sortA), List.of("warn"));
        check(sorted.chapters().size() == 2
                        && "sort_a".equals(sorted.chapters().get(0).id())
                        && "sort_b".equals(sorted.chapters().get(1).id()),
                "快照按 order 再按 id 排序");
        MainlineChapter tieB = chapter("same_b", 1, "同序B");
        MainlineChapter tieA = chapter("same_a", 1, "同序A");
        MainlineSnapshot tied = MainlineSnapshot.of(List.of(tieB, tieA), List.of());
        check(tied.chapters().size() == 2
                        && "same_a".equals(tied.chapters().get(0).id())
                        && "same_b".equals(tied.chapters().get(1).id()),
                "相同 order 的章节按 id 排序");
        check(MainlineSnapshot.empty().chapters().isEmpty()
                        && MainlineSnapshot.empty().questById().isEmpty(),
                "empty 快照为空");
    }

    // ------------------------------------------------------------------
    // 默认第一章配置
    // ------------------------------------------------------------------

    private static void checkDefaultChapter() {
        MainlineChapter chapter;
        try {
            chapter = loadChapter(CONFIG_PATH, "chapter_1_awakening");
        } catch (Exception ex) {
            check(false, "直接加载默认第一章 JSON: " + ex.getMessage());
            return;
        }

        check("chapter_1_awakening".equals(chapter.id()), "默认章节 id 为 chapter_1_awakening");
        check(chapter.order() == 1, "默认章节 order 为 1");
        check("第一章 · 协会启程".equals(chapter.title()), "默认章节标题正确");
        check("从奠基大厅到初次晋升与同行".equals(chapter.subtitle()), "默认章节副标题正确");
        check("isekai_life:isekai_ledger".equals(chapter.icon()), "默认章节图标正确");
        check(chapter.minHallLevel() == 0 && "F".equals(chapter.minRank())
                        && chapter.requiredQuests().isEmpty(),
                "默认章节配置为大厅 0 级、F 级、无章节前置");
        check(chapter.quests().size() == 5, "默认第一章包含 5 个任务节点");

        ValidationResult validation = MainlineValidator.validateAndBuild(List.of(chapter));
        check(validation.ok(), "默认第一章配置通过合法性校验"
                + (validation.ok() ? "" : ": " + errorsText(validation)));
        MainlineSnapshot snapshot = validation.snapshot();
        check(snapshot.questById().size() == 5, "默认章节快照索引包含 5 个任务");
        check(snapshot.isChapterUnlocked(chapter, 0, "F", Set.of()),
                "默认章节在初始大厅等级/F 级解锁");

        boolean noCommand = true;
        for (MainlineQuest quest : chapter.quests()) {
            if (quest.hasCommandReward()) {
                noCommand = false;
            }
        }
        check(noCommand, "默认第一章不包含 COMMAND 奖励");

        MainlineQuest foundation = snapshot.questById().get("ch1_01_guild_foundation");
        check(foundation != null, "默认章节节点存在: ch1_01_guild_foundation");
        if (foundation != null) {
            check("chapter_1_awakening".equals(foundation.chapterId())
                            && foundation.treeX() == 0 && foundation.treeY() == 0
                            && foundation.requires().isEmpty(),
                    "协会奠基: 坐标 (0,0)、无前置");
            MainlineObjective objective = onlyObjective(foundation);
            check(objective != null && objective.type() == ObjectiveType.COMMISSION
                            && "F".equals(objective.target()) && objective.count() == 2,
                    "协会奠基目标: commission(F) ×2");
            MainlineReward coinReward = firstReward(foundation, RewardType.COINS);
            MainlineReward reputationReward = firstReward(foundation, RewardType.REPUTATION);
            check(coinReward != null && coinReward.coins() == 300L
                            && reputationReward != null && reputationReward.reputation() == 20,
                    "协会奠基奖励: 300 铜 + 20 声望");
        }

        MainlineQuest diamond = snapshot.questById().get("ch1_02_diamond_awakening");
        check(diamond != null, "默认章节节点存在: ch1_02_diamond_awakening");
        if (diamond != null) {
            check(diamond.treeX() == 120 && diamond.treeY() == 0
                            && diamond.requires().equals(List.of("ch1_01_guild_foundation")),
                    "钻石觉醒: 坐标 (120,0)、前置协会奠基");
            MainlineObjective objective = onlyObjective(diamond);
            check(objective != null && objective.type() == ObjectiveType.MINE
                            && "#minecraft:diamond_ores".equals(objective.target())
                            && objective.count() == 1
                            && Integer.valueOf(62).equals(objective.maxY())
                            && objective.requireNoSilkTouch(),
                    "钻石觉醒目标: 钻石矿标签、maxY=62、禁止精准采集");
            MainlineReward coinReward = firstReward(diamond, RewardType.COINS);
            MainlineReward reputationReward = firstReward(diamond, RewardType.REPUTATION);
            check(coinReward != null && coinReward.coins() == 500L
                            && reputationReward != null && reputationReward.reputation() == 30,
                    "钻石觉醒奖励: 500 铜 + 30 声望");
        }

        MainlineQuest rank = snapshot.questById().get("rank_f_to_e");
        check(rank != null, "默认章节节点存在: rank_f_to_e");
        if (rank != null) {
            check("晋升考核 · E级".equals(rank.title())
                            && rank.treeX() == 240 && rank.treeY() == 0
                            && rank.requires().equals(List.of("ch1_02_diamond_awakening")),
                    "晋升考核 · E级: 坐标 (240,0)、前置钻石觉醒");
            MainlineObjective objective = onlyObjective(rank);
            check(objective != null && objective.type() == ObjectiveType.KILL
                            && "twilightforest:naga".equals(objective.target())
                            && "minecraft:elder_guardian".equals(objective.fallback())
                            && objective.count() == 1,
                    "晋升考核目标: kill 娜迦 / fallback 远古守卫者 ×1");
            MainlineReward rankReward = firstReward(rank, RewardType.RANK);
            MainlineReward milestoneReward = firstReward(rank, RewardType.MILESTONE);
            MainlineReward coinReward = firstReward(rank, RewardType.COINS);
            MainlineReward reputationReward = firstReward(rank, RewardType.REPUTATION);
            check(rankReward != null && "E".equals(rankReward.rank()),
                    "晋升考核奖励: RANK(E)");
            check(milestoneReward != null && milestoneReward.milestone() == 2,
                    "晋升考核奖励: MILESTONE(2)");
            check(coinReward != null && coinReward.coins() == 1000L
                            && reputationReward != null && reputationReward.reputation() == 50,
                    "晋升考核奖励: 1000 铜 + 50 声望");
        }

        MainlineQuest warehouse = snapshot.questById().get("ch1_03_hall_warehouse");
        check(warehouse != null, "默认章节节点存在: ch1_03_hall_warehouse");
        if (warehouse != null) {
            check(warehouse.treeX() == 240 && warehouse.treeY() == 90
                            && warehouse.requires().equals(List.of("rank_f_to_e")),
                    "后勤扩容 · 公会仓库: 坐标 (240,90)、前置晋升考核");
            MainlineObjective objective = onlyObjective(warehouse);
            check(objective != null && objective.type() == ObjectiveType.SLOT_BUILD
                            && "guild_warehouse".equals(objective.target())
                            && objective.count() == 1,
                    "公会仓库目标: slot_build(guild_warehouse) ×1");
            MainlineReward coinReward = firstReward(warehouse, RewardType.COINS);
            MainlineReward reputationReward = firstReward(warehouse, RewardType.REPUTATION);
            check(coinReward != null && coinReward.coins() == 800L
                            && reputationReward != null && reputationReward.reputation() == 30,
                    "公会仓库奖励: 800 铜 + 30 声望");
        }

        MainlineQuest companion = snapshot.questById().get("ch1_04_first_companion");
        check(companion != null, "默认章节节点存在: ch1_04_first_companion");
        if (companion != null) {
            check("初次结伴".equals(companion.title())
                            && companion.treeX() == 360 && companion.treeY() == 0
                            && companion.requires().equals(List.of("rank_f_to_e")),
                    "初次结伴: 坐标 (360,0)、前置晋升考核");
            MainlineObjective objective = onlyObjective(companion);
            check(objective != null && objective.type() == ObjectiveType.COMPANION_RECRUIT
                            && "any".equals(objective.target()) && objective.count() == 1,
                    "初次结伴目标: companion_recruit(any) ×1");
            MainlineReward coinReward = firstReward(companion, RewardType.COINS);
            MainlineReward reputationReward = firstReward(companion, RewardType.REPUTATION);
            check(coinReward != null && coinReward.coins() == 800L
                            && reputationReward != null && reputationReward.reputation() == 40,
                    "初次结伴奖励: 800 铜 + 40 声望");
        }
    }

    // ------------------------------------------------------------------
    // 小型构造与断言工具
    // ------------------------------------------------------------------

    private static void check(boolean condition, String name) {
        if (condition) {
            passed++;
            System.out.println("[通过] " + name);
        } else {
            failed++;
            System.out.println("[失败] " + name);
        }
    }

    private static String errorsText(ValidationResult result) {
        return String.join(" | ", result.errors());
    }

    private static JsonObject readJson(Path path) throws IOException {
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            JsonElement element = JsonParser.parseReader(reader);
            if (element == null || !element.isJsonObject()) {
                throw new IOException("不是 JSON 对象: " + path);
            }
            return element.getAsJsonObject();
        }
    }

    private static MainlineChapter loadChapter(Path path, String fallbackId) throws IOException {
        return MainlineCodec.parseChapter(fallbackId, readJson(path));
    }

    private static MainlineChapter findChapter(List<MainlineChapter> chapters, String id) {
        for (MainlineChapter chapter : chapters) {
            if (chapter.id().equals(id)) {
                return chapter;
            }
        }
        return null;
    }

    private static MainlineChapter copyChapter(MainlineChapter base, List<MainlineQuest> quests) {
        return new MainlineChapter(base.id(), base.order(), base.title(), base.subtitle(),
                base.icon(), base.minHallLevel(), base.minRank(), base.requiredQuests(), quests);
    }

    private static MainlineQuest copyQuest(
            MainlineQuest base,
            List<String> requires,
            RequireMode requireMode,
            boolean autoClaim,
            int rewardVersion,
            List<MainlineObjective> objectives,
            List<MainlineReward> rewards) {
        return new MainlineQuest(base.id(), base.chapterId(), base.title(), base.description(),
                base.icon(), base.treeX(), base.treeY(), requires, requireMode, autoClaim,
                rewardVersion, objectives, rewards);
    }

    private static List<MainlineQuest> replaceQuest(
            List<MainlineQuest> quests,
            MainlineQuest replacement) {
        List<MainlineQuest> result = new ArrayList<>(quests);
        for (int index = 0; index < result.size(); index++) {
            if (result.get(index).id().equals(replacement.id())) {
                result.set(index, replacement);
                break;
            }
        }
        return result;
    }

    private static MainlineChapter chapter(String id, int order, String title) {
        return chapter(id, order, title, List.of(), List.of());
    }

    private static MainlineChapter chapter(
            String id,
            int order,
            String title,
            List<MainlineQuest> quests) {
        return chapter(id, order, title, List.of(), quests);
    }

    private static MainlineChapter chapter(
            String id,
            int order,
            String title,
            List<String> requiredQuests,
            List<MainlineQuest> quests) {
        return new MainlineChapter(id, order, title, "", ICON, 0, "F", requiredQuests, quests);
    }

    private static MainlineQuest quest(
            String id,
            String chapterId,
            List<String> requires,
            RequireMode requireMode,
            List<MainlineObjective> objectives,
            List<MainlineReward> rewards) {
        return quest(id, chapterId, id, requires, requireMode, false, 1, objectives, rewards);
    }

    private static MainlineQuest quest(
            String id,
            String chapterId,
            String title,
            List<String> requires,
            RequireMode requireMode,
            List<MainlineObjective> objectives,
            List<MainlineReward> rewards) {
        return quest(id, chapterId, title, requires, requireMode, false, 1, objectives, rewards);
    }

    private static MainlineQuest quest(
            String id,
            String chapterId,
            String title,
            List<String> requires,
            RequireMode requireMode,
            boolean autoClaim,
            int rewardVersion,
            List<MainlineObjective> objectives,
            List<MainlineReward> rewards) {
        return new MainlineQuest(id, chapterId, title, "", ICON, 0, 0, requires, requireMode,
                autoClaim, rewardVersion, objectives, rewards);
    }

    private static MainlineObjective objective(ObjectiveType type, String target, int count) {
        return new MainlineObjective(type, target, count, "", false, "", 0, 0, 0, 0,
                null, null, false, "");
    }

    private static MainlineReward coins(long amount) {
        return new MainlineReward(RewardType.COINS, "", 1, "", amount, 0, "", 0, "", "");
    }

    private static MainlineReward commandReward(String command) {
        return new MainlineReward(RewardType.COMMAND, "", 1, "", 0L, 0, "", 0, command, "");
    }

    private static MainlineObjective onlyObjective(MainlineQuest quest) {
        if (quest == null || quest.objectives().size() != 1) {
            return null;
        }
        return quest.objectives().get(0);
    }

    private static MainlineReward firstReward(MainlineQuest quest, RewardType type) {
        if (quest == null) {
            return null;
        }
        for (MainlineReward reward : quest.rewards()) {
            if (reward.type() == type) {
                return reward;
            }
        }
        return null;
    }
}
