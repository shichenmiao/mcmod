package com.example.isekai_life.command;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.brewing.BrewingCauldronBlock;
import com.example.isekai_life.brewing.BrewingCauldronBlockEntity;
import com.example.isekai_life.brewing.BrewingCatalog;
import com.example.isekai_life.brewing.BrewingRules;
import com.example.isekai_life.brewing.BrewingService;
import com.example.isekai_life.brewing.CauldronHeat;
import com.example.isekai_life.profession.AlchemistRules;
import com.example.isekai_life.profession.Profession;
import com.example.isekai_life.profession.ProfessionData;
import com.example.isekai_life.profession.ProfessionHandler;
import com.example.isekai_life.profession.ProfessionRules;
import com.example.isekai_life.profession.ProfessionTalent;
import com.example.isekai_life.profession.ProfessionTalentData;
import com.example.isekai_life.profession.TalentCatalog;
import com.example.isekai_life.berserker.BerserkerAttributes;
import com.example.isekai_life.berserker.BerserkerHandler;
import com.example.isekai_life.berserker.BerserkerMath;
import com.example.isekai_life.data.PlayerData;
import com.example.isekai_life.glyph.GlyphHandler;
import com.example.isekai_life.glyph.GlyphRules;
import com.example.isekai_life.glyph.IsekaiGlyph;
import com.example.isekai_life.intro.WorldIntroCutsceneHandler;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.AssassinHandler;
import com.example.isekai_life.skill.MagicianEffects;
import com.example.isekai_life.skill.SkillEffects;
import com.example.isekai_life.skill.SkillNode;
import com.example.isekai_life.skill.SkillTreeData;
import com.example.isekai_life.skill.SkillTreeHandler;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;

/**
 * {@code /isekai} 命令树。
 *
 * <h2>为什么 1.0 一定要有 {@code /isekai state}</h2>
 * 会诊的共识是：数值只能靠实机定，而调参回路（改代码 → 重启 80 秒 → 进世界 → 找怪 → 打一场 → 心算）
 * 一组要 5 分钟。把「当前护甲、池子、以及三档伤害下的等效承伤」直接打到聊天栏，
 * 这一组就变成 10 秒，而且它是唯一能证明「回填真的走的是你以为的那条链路」的东西。
 *
 * <p>命令树按「以后会有第二条血誓」的形状写：{@code sign} 接的是一个 id 参数，不是硬编码的
 * {@code berserker}。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class IsekaiCommands {

    private static final float[] REFERENCE_DAMAGES = {6.0F, 20.0F, 45.0F};

    private IsekaiCommands() {
    }

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();

        dispatcher.register(Commands.literal("isekai")
                .then(Commands.literal("state")
                        .executes(IsekaiCommands::showState))
                .then(Commands.literal("oath")
                        .executes(IsekaiCommands::showOath)
                        .then(Commands.literal("sign")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        // 补全列全部职业（含筹备中的）：玩家在聊天栏里也应当看得见还有哪些职业，
                                        // 而不是只有「界面有五个、命令只认一个」这种两套口径。
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(BloodOath.catalog())
                                                        .map(BloodOath::id),
                                                builder))
                                        .executes(IsekaiCommands::signOath)))
                        .then(Commands.literal("clear")
                                .executes(IsekaiCommands::clearOath)))
                .then(Commands.literal("skill")
                        .executes(IsekaiCommands::showSkill)
                        .then(Commands.literal("learn")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(SkillNode.values()).map(SkillNode::id),
                                                builder))
                                        .executes(IsekaiCommands::learnSkill)))
                        .then(Commands.literal("forget")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(SkillNode.values()).map(SkillNode::id),
                                                builder))
                                        .executes(IsekaiCommands::forgetSkill)))
                        // 技能树点数单独一套：验收时要能一键造出「点数不足」
                        .then(Commands.literal("points")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("amount", IntegerArgumentType.integer(0, 999))
                                                .executes(IsekaiCommands::setSkillPoints))))
                        .then(Commands.literal("reset")
                                .requires(source -> source.hasPermission(2))
                                .executes(IsekaiCommands::resetSkills)))
                .then(Commands.literal("assassin")
                        .executes(IsekaiCommands::assassinStatus)
                        // 影子形态：平时靠鼠标侧键，这条命令是「没侧键 / 测试 / 服主排查」的兜底
                        .then(Commands.literal("shadow")
                                .executes(IsekaiCommands::toggleShadow)
                                .then(Commands.literal("on").executes(context -> setShadow(context, true)))
                                .then(Commands.literal("off").executes(context -> setShadow(context, false))))
                        // 暗影天性：直接改剩余次数，用于不依赖 PerfectBlock 也能验侧键逻辑
                        .then(Commands.literal("charges")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 1))
                                        .executes(IsekaiCommands::setInstinctCharges)))
                        // 瞬影杀：没有按键 / 按键被别的模组抢了 / 验收脚本里的兜底触发
                        .then(Commands.literal("blink").executes(IsekaiCommands::blinkStrike))
                        // 暗影斗篷：清负面状态 + 立刻隐身
                        .then(Commands.literal("cloak").executes(IsekaiCommands::shadowCloak))
                        // 死兆：标记准星目标（再按一次取消）
                        .then(Commands.literal("omen").executes(IsekaiCommands::markOmen)))
                // 血之狂宴：同样的兜底——没按键 / 验收脚本里直接触发 10 秒吸血状态
                // （只做施放入口，冷却与前置仍由 BloodFeastHandler 判定，不会绕过规则）
                .then(Commands.literal("berserker")
                        .executes(IsekaiCommands::berserkerStatus)
                        .then(Commands.literal("feast").executes(IsekaiCommands::bloodFeast))
                        .then(Commands.literal("boil").executes(IsekaiCommands::bloodBoiling)))
                // 魔法师的魔符：只读状态。定位魔符现在没有待办（瞬时改目标），
                // 施放本身必须走法术书，命令不再提供旁路。
                .then(Commands.literal("glyph").executes(IsekaiCommands::glyphStatus))
                // 游侠：只读状态。闪避 / 漂移 / 待发射箭都是短命状态，
                // 真机验收时「刚射完一箭马上敲这条」比翻日志快。
                .then(Commands.literal("ranger").executes(IsekaiCommands::rangerStatus))
                // 只在整合包调试 / 自测时用：正常玩家靠初始点数
                .then(Commands.literal("points")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("add")
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 999))
                                        .executes(IsekaiCommands::addPoints)))
                        .then(Commands.literal("set")
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 999))
                                        .executes(IsekaiCommands::setPoints))))
                // 副职业：与血誓同一套「命令兜底」——界面打不开 / 服务端排查 / 验收脚本都靠它
                .then(Commands.literal("profession")
                        .executes(IsekaiCommands::showProfession)
                        .then(Commands.literal("sign")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(Profession.catalog())
                                                        .filter(Profession::isAvailable)
                                                        .map(Profession::id),
                                                builder))
                                        .executes(IsekaiCommands::signProfession)))
                        // set 与 sign 同义：新副职业（chef / weaver / miner 等）一律走 Profession.byId 自动识别
                        .then(Commands.literal("set")
                                .then(Commands.argument("id", StringArgumentType.word())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(Profession.catalog())
                                                        .filter(Profession::isAvailable)
                                                        .map(Profession::id),
                                                builder))
                                        .executes(IsekaiCommands::signProfession)))
                        .then(Commands.literal("clear")
                                .executes(IsekaiCommands::clearProfession))
                        .then(Commands.literal("xp")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(0, 99999))
                                        .executes(IsekaiCommands::setProfessionXp)))
                        // 测试命令：直接把副职业等级设为指定等级（绕过练级，方便验收矿工之眼等天赋）
                        .then(Commands.literal("level")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.argument("level", IntegerArgumentType.integer(1, 9))
                                        .executes(IsekaiCommands::setProfessionLevel)))
                        // 测试命令：天赋一键全解锁 / 清空
                        .then(Commands.literal("talent")
                                .requires(source -> source.hasPermission(2))
                                .then(Commands.literal("unlock_all")
                                        .executes(IsekaiCommands::unlockAllProfessionTalents))
                                .then(Commands.literal("clear")
                                        .executes(IsekaiCommands::clearProfessionTalents))))
                // 炼药锅：看投料表与准星锅里现在是什么。调配方/查「为什么投不进去」用。
                .then(Commands.literal("brewing")
                        .executes(IsekaiCommands::brewingLook)
                        .then(Commands.literal("catalog").executes(IsekaiCommands::brewingCatalog)))
                // 首次进入世界的苏醒过场：/isekai intro replay|reset（OP 2）
                .then(Commands.literal("intro")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("replay")
                                .executes(IsekaiCommands::replayWorldIntro))
                        .then(Commands.literal("reset")
                                .executes(IsekaiCommands::resetWorldIntro)))
                .then(Commands.literal("debug")
                        .requires(source -> source.hasPermission(2))
                        .then(Commands.literal("pool")
                                .then(Commands.argument("amount", DoubleArgumentType.doubleArg(0.0D, 10000.0D))
                                        .executes(IsekaiCommands::debugPool)))));
    }

    // ------------------------------------------------------------------
    // /isekai state
    // ------------------------------------------------------------------

    private static int showState(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);

        BloodOath oath = PlayerData.getOath(player);
        double countedArmor = BerserkerHandler.countedArmor(player);
        double finalArmor = player.getAttributeValue(Attributes.ARMOR);
        double toughness = BerserkerHandler.toughness(player);
        double pool = PlayerData.getPool(player);
        double cap = PlayerData.getCap(player);
        boolean suppressed = BerserkerAttributes.hasArmorNull(player);

        reply(context, Component.translatable("isekai.command.state.header"));
        reply(context, Component.translatable("isekai.command.state.oath",
                oath.displayName(), PlayerData.getPoints(player)));
        Component suppressedLabel = Component.translatable(
                suppressed ? "isekai.value.on" : "isekai.value.off");
        reply(context, Component.translatable("isekai.command.state.armor",
                format(countedArmor), format(finalArmor), format(toughness), suppressedLabel));
        reply(context, Component.translatable("isekai.command.state.pool",
                format(pool), format(cap)));

        // 形态与两个核心比例：验收时直接读这一行，不用靠穿甲/打怪反推。
        // 血魔之怒：护甲效率 40%（实际生效护甲 = 计入护甲 × 0.4）、伤害转生命 50%
        SkillEffects.Mode mode = BerserkerHandler.modeOf(player);
        reply(context, Component.translatable("isekai.command.state.mode", modeLabel(mode)));
        reply(context, Component.translatable("isekai.command.state.efficiency",
                format(SkillEffects.armorEfficiency(SkillTreeData.learned(player)) * 100.0D),
                format(SkillEffects.damageToHealthRatio(SkillTreeData.learned(player)) * 100.0D)));

        // 验收表：同一套装备，三档伤害下「关技能等效承伤」与「开技能总血量」的比值
        for (float damage : REFERENCE_DAMAGES) {
            double vanilla = BerserkerMath.vanillaEquivalentHealth(damage, countedArmor, toughness);
            double withSkill = 20.0D + cap;
            double ratio = vanilla <= 0.0D ? 0.0D : withSkill / vanilla;
            reply(context, Component.translatable("isekai.command.state.ttk",
                    format(damage), format(vanilla), format(withSkill), format(ratio)));
        }
        return 1;
    }

    // ------------------------------------------------------------------
    // /isekai oath
    // ------------------------------------------------------------------

    private static int showOath(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        BloodOath oath = PlayerData.getOath(player);
        int points = PlayerData.getPoints(player);
        reply(context, Component.translatable("isekai.command.oath.current",
                oath.displayName(), points));
        if (!oath.isReal()) {
            reply(context, Component.translatable("isekai.command.oath.hint", availableIds()));
        }
        return 1;
    }

    private static int signOath(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String id = StringArgumentType.getString(context, "id");
        BloodOath oath = BloodOath.byId(id);
        if (!oath.isReal()) {
            // 参数非法只回用法，不动任何状态
            reply(context, Component.translatable("isekai.command.oath.usage", id, availableIds()));
            return 0;
        }
        return BerserkerHandler.signOath(player, oath) ? 1 : 0;
    }

    private static int clearOath(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        return BerserkerHandler.clearOath(player) ? 1 : 0;
    }

    // ------------------------------------------------------------------
    // /isekai skill
    // ------------------------------------------------------------------

    private static int showSkill(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        reply(context, Component.translatable("isekai.command.skill.header"));
        reply(context, Component.translatable("isekai.command.skill.points",
                SkillTreeData.points(player)));
        String learned = SkillTreeData.learned(player).isEmpty()
                ? Component.translatable("isekai.command.skill.none").getString()
                : String.join(", ", SkillTreeData.learned(player));
        reply(context, Component.translatable("isekai.command.skill.learned", learned));
        return 1;
    }

    private static int learnSkill(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        // 复用界面走的那条服务端路径：规则判定、扣点、效果重算、同步全在 handler 里
        SkillTreeHandler.requestLearn(player, StringArgumentType.getString(context, "id"));
        return 1;
    }

    private static int forgetSkill(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        // 同上：级联范围与退点都由服务端算，命令只是另一个入口
        SkillTreeHandler.requestForget(player, StringArgumentType.getString(context, "id"));
        return 1;
    }

    private static int setSkillPoints(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        int amount = IntegerArgumentType.getInteger(context, "amount");
        SkillTreeData.setPoints(player, amount);
        SkillTreeHandler.sync(player);
        reply(context, Component.translatable("isekai.command.skill.set",
                SkillTreeData.points(player)));
        return 1;
    }

    private static int resetSkills(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);
        SkillTreeData.clear(player);
        // 洗点只做调试用途：把点数补回默认值，方便反复验收互斥与点数不足
        SkillTreeData.setPoints(player, com.example.isekai_life.skill.SkillTreeRules.DEFAULT_TREE_POINTS);
        AssassinHandler.reapplySkills(player);
        BerserkerHandler.reapplySkills(player);
        // 洗点清空技能树 → 定位魔符的解锁条件也跟着失效；不补这一行，法术书里会留着一个
        // 「点了只提示、永远不生效」的魔符（施放准入与显示判据必须同时归零）。
        com.example.isekai_life.glyph.GlyphHandler.reapplySkills(player);
        SkillTreeHandler.sync(player);
        reply(context, Component.translatable("isekai.command.skill.reset_done",
                SkillTreeData.points(player)));
        return 1;
    }

    // ------------------------------------------------------------------
    // /isekai assassin（状态自检）
    // ------------------------------------------------------------------

    /** 游侠状态：流派 / 护甲效率 / 闪避增伤 / 待发射箭 / 是否正在射箭位移。 */
    private static int rangerStatus(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);

        com.example.isekai_life.skill.RangerEffects.School school =
                com.example.isekai_life.skill.RangerEffects.school(SkillTreeData.learned(player));
        reply(context, Component.translatable("isekai.command.ranger.header"));
        reply(context, Component.translatable("isekai.command.ranger.school",
                Component.translatable(switch (school) {
                    case EXTREME -> "isekai.command.ranger.school.extreme";
                    case SWIFT -> "isekai.command.ranger.school.swift";
                    case NONE -> "isekai.command.ranger.school.none";
                })));
        reply(context, Component.translatable("isekai.command.ranger.armor",
                format(com.example.isekai_life.skill.RangerAttributes.armorEfficiency(player) * 100.0D)));
        reply(context, Component.translatable("isekai.command.ranger.buff",
                com.example.isekai_life.skill.RangerHandler.buffState(player)));
        reply(context, Component.translatable("isekai.command.ranger.arrows",
                com.example.isekai_life.skill.RangerState.extraArrows(player)));
        reply(context, Component.translatable("isekai.command.ranger.displacement",
                com.example.isekai_life.skill.RangerHandler.isInShootDisplacement(player)
                        ? Component.translatable("isekai.value.yes")
                        : Component.translatable("isekai.value.no")));
        return 1;
    }

    private static int assassinStatus(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        SkillTreeData.ensureDefaults(player);

        Set<String> learned = SkillTreeData.learned(player);
        boolean expert = AssassinHandler.isExpert(player);
        reply(context, Component.translatable("isekai.command.assassin.header"));
        reply(context, Component.translatable("isekai.command.assassin.expert",
                expert ? Component.translatable("isekai.value.yes") : Component.translatable("isekai.value.no")));
        reply(context, Component.translatable("isekai.command.assassin.armor",
                format(com.example.isekai_life.skill.AssassinAttributes.armorEfficiency(player) * 100.0D)));
        reply(context, Component.translatable("isekai.command.assassin.speed",
                format(com.example.isekai_life.skill.SkillEffects.assassinSneakSpeedBonus(learned) * 100.0D)));
        reply(context, Component.translatable("isekai.command.assassin.state",
                player.isShiftKeyDown() ? Component.translatable("isekai.value.yes") : Component.translatable("isekai.value.no"),
                player.isInvisible() ? Component.translatable("isekai.value.yes") : Component.translatable("isekai.value.no"),
                AssassinHandler.anyMobTargeting(player)
                        ? Component.translatable("isekai.value.yes") : Component.translatable("isekai.value.no")));
        reply(context, Component.translatable("isekai.command.assassin.shadow",
                com.example.isekai_life.data.PlayerData.isShadowForm(player)
                        ? Component.translatable("isekai.value.yes") : Component.translatable("isekai.value.no")));
        // 暗影天性：剩余次数 + 那一次隐身是否正在进行（没有时长，是一次性状态）
        String instinctState = com.example.isekai_life.data.PlayerData.isInstinctActive(player)
                ? "隐身中"
                : (com.example.isekai_life.skill.AssassinHandler.hasShadowInstinct(player) ? "待用" : "未学");
        reply(context, Component.translatable("isekai.command.assassin.instinct",
                com.example.isekai_life.data.PlayerData.getShadowCharges(player), instinctState));
        // 瞬影杀：未学 / ready / 冷却 Ns
        reply(context, Component.translatable("isekai.command.assassin.blink",
                com.example.isekai_life.skill.AssassinHandler.blinkState(player)));
        // 暗影斗篷：未学 / ready / 冷却 Ns
        reply(context, Component.translatable("isekai.command.assassin.cloak",
                com.example.isekai_life.skill.AssassinHandler.cloakState(player)));
        // 死兆：未学 / 未标记 / 已标记
        reply(context, Component.translatable("isekai.command.assassin.omen",
                com.example.isekai_life.skill.AssassinHandler.omenState(player)));
        // 极限切割：未学 / ready / 冷却 Ns / 处决中
        reply(context, Component.translatable("isekai.command.assassin.extreme",
                com.example.isekai_life.skill.AssassinHandler.extremeSlashState(player)));
        reply(context, Component.translatable("isekai.command.assassin.pb",
                com.example.isekai_life.skill.PerfectBlockBridge.statusLine()));
        reply(context, Component.translatable("isekai.command.assassin.ef",
                com.example.isekai_life.skill.EpicFightBridge.statusLine()));
        return 1;
    }

    /** /isekai assassin shadow（无参 = 取反）：和鼠标侧键走同一条服务端入口。 */
    private static int toggleShadow(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        AssassinHandler.toggleShadowForm(player);
        return 1;
    }

    /** /isekai assassin blink：和 V 键走同一条服务端入口，用于验收与按键冲突兜底。 */
    private static int blinkStrike(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        AssassinHandler.blinkStrike(player);
        return 1;
    }

    /** /isekai assassin cloak：和 V 键走同一条服务端入口。 */
    private static int shadowCloak(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        AssassinHandler.shadowCloak(player);
        return 1;
    }

    /** /isekai assassin omen：和鼠标侧键5 走同一条服务端入口。 */
    private static int markOmen(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        AssassinHandler.markDeathOmen(player);
        return 1;    }

    // ------------------------------------------------------------------
    // /isekai glyph（魔法师 · 自有魔符）
    // ------------------------------------------------------------------

    /** /isekai glyph：看职业与已解锁魔符。定位魔符的用法见技能描述与法术书。 */
    private static int glyphStatus(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        CommandSourceStack source = context.getSource();
        Set<String> learned = SkillTreeData.learned(player);
        BloodOath oath = PlayerData.getOath(player);
        Set<IsekaiGlyph> unlocked = GlyphRules.unlockedGlyphs(oath, learned);

        source.sendSuccess(() -> Component.literal("=== 异世界生活 · 魔法师 · 魔符 ==="), false);
        source.sendSuccess(() -> Component.literal("血誓：" + oath.id()
                + "　魔符铭刻：已学=" + MagicianEffects.hasInscription(learned)
                + "　法术伤害倍率=" + String.format(Locale.ROOT, "%.2f",
                        MagicianEffects.spellDamageMultiplier(learned))), false);
        source.sendSuccess(() -> Component.literal("已解锁魔符：" + (unlocked.isEmpty()
                ? "无（先学「魔符铭刻」与对应魔符节点）" : unlocked.toString())), false);
        source.sendSuccess(() -> Component.literal("状态：" + GlyphHandler.statusLine(player)), false);
        source.sendSuccess(() -> Component.literal(
                "用法：定位魔符把【它之后】的效果指向你脚下的方块；需要延迟就在后面接延时魔符。"), false);
        return 1;
    }

    /** /isekai berserker：狂战士状态（形态、护甲效率、吸血比例、血盾），验收时一眼看全。 */
    private static int berserkerStatus(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        var learned = SkillTreeData.learned(player);
        SkillEffects.Mode mode = BerserkerHandler.modeOf(player);
        CommandSourceStack source = context.getSource();
        source.sendSuccess(() -> Component.literal("=== 异世界生活 · 狂战士状态 ==="), false);
        source.sendSuccess(() -> Component.literal("形态：" + mode
                + "　护甲效率：" + String.format(java.util.Locale.ROOT, "%.0f%%",
                        SkillEffects.armorEfficiency(learned) * 100.0D)), false);
        source.sendSuccess(() -> Component.literal("血盾："
                + String.format(java.util.Locale.ROOT, "%.2f", player.getAbsorptionAmount())
                + " / " + String.format(java.util.Locale.ROOT, "%.2f",
                        SkillEffects.crimsonShieldCap(player.getMaxHealth()))
                + "　血之狂宴：已学=" + SkillEffects.hasBloodFeast(learned)), false);
        boolean boiling = player.hasEffect(com.example.isekai_life.registry.ModEffects.BLOOD_BOILING.get());
        source.sendSuccess(() -> Component.literal("血液沸腾：已学=" + SkillEffects.hasBloodBoiling(learned)
                + "　状态=" + (boiling ? "进行中" : "无")
                + "　剩余冷却=" + com.example.isekai_life.berserker.BloodBoilingHandler
                        .remainingCooldownSeconds(player) + "s"), false);
        // 武器判定状态：反射不可用时限制会降级（客户端放行 / 服务端拒绝），这里一行就能看出来
        source.sendSuccess(() -> Component.literal("武器判定："
                + com.example.isekai_life.compat.BerserkerArms.statusLine()
                + "　当前武器：" + (com.example.isekai_life.compat.BerserkerArms
                        .allowsBloodBoiling(player, true) ? "允许施放" : "不允许施放")), false);
        return 1;
    }

    /** /isekai berserker feast：和 V 键走同一条服务端入口（冷却与前置仍由 handler 判定）。 */
    private static int bloodFeast(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        com.example.isekai_life.berserker.BloodFeastHandler.cast(player);
        return 1;
    }

    /** /isekai berserker boil：和 G 键走同一条服务端入口。 */
    private static int bloodBoiling(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        com.example.isekai_life.berserker.BloodBoilingHandler.cast(player);
        return 1;
    }

    /** /isekai assassin charges &lt;0|1&gt;（OP 2）：直接设定「暗影天性」剩余次数。 */
    private static int setInstinctCharges(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        com.example.isekai_life.data.PlayerData.ensureInitialised(player);
        int amount = IntegerArgumentType.getInteger(context, "amount");
        com.example.isekai_life.data.PlayerData.setShadowCharges(player, amount);
        reply(context, Component.translatable("isekai.command.assassin.charges_set", amount));
        return 1;
    }

    /** /isekai assassin shadow on|off：显式设定，便于服主脚本与验收。 */
    private static int setShadow(CommandContext<CommandSourceStack> context, boolean on) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        com.example.isekai_life.data.PlayerData.ensureInitialised(player);
        if (!AssassinHandler.isExpert(player)) {
            reply(context, Component.translatable("isekai.message.assassin_shadow_denied"));
            return 0;
        }
        boolean current = com.example.isekai_life.data.PlayerData.isShadowForm(player);
        if (current != on) {
            AssassinHandler.toggleShadowForm(player);
        } else {
            reply(context, Component.translatable(
                    on ? "isekai.message.assassin_shadow_on" : "isekai.message.assassin_shadow_off"));
        }
        return 1;
    }

    // ------------------------------------------------------------------
    // /isekai points（OP）
    // ------------------------------------------------------------------

    private static int addPoints(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        int delta = IntegerArgumentType.getInteger(context, "amount");
        int next = PlayerData.getPoints(player) + delta;
        PlayerData.setPoints(player, next);
        BerserkerHandler.syncNow(player);
        reply(context, Component.translatable("isekai.command.points.set",
                PlayerData.getPoints(player)));
        return 1;
    }

    private static int setPoints(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        int amount = IntegerArgumentType.getInteger(context, "amount");
        PlayerData.setPoints(player, amount);
        BerserkerHandler.syncNow(player);
        reply(context, Component.translatable("isekai.command.points.set",
                PlayerData.getPoints(player)));
        return 1;
    }

    // ------------------------------------------------------------------
    // /isekai debug（OP，仅验收用）
    // ------------------------------------------------------------------

    private static int debugPool(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        PlayerData.ensureInitialised(player);
        double amount = DoubleArgumentType.getDouble(context, "amount");
        BerserkerHandler.setPoolForDebug(player, amount);
        reply(context, Component.translatable("isekai.command.debug.pool",
                format(PlayerData.getPool(player)), format(PlayerData.getCap(player))));
        return 1;
    }

    // ------------------------------------------------------------------
    // 工具
    // ------------------------------------------------------------------

    /** 当前形态的显示名（未激活 / 护甲换血 / 血魔之怒）。 */
    private static Component modeLabel(SkillEffects.Mode mode) {
        String key = switch (mode) {
            case NONE -> "isekai.mode.none";
            case ARMOR_TO_POOL -> "isekai.mode.pool";
            case BLOOD_DEMON -> "isekai.mode.blood_demon";
        };
        return Component.translatable(key);
    }

    /** 当前真正可刻印的血誓 id，逗号分隔。用于「可用：…」这类提示，避免把筹备中的职业写成可用。 */
    private static String availableIds() {
        return Arrays.stream(BloodOath.selectable())
                .map(BloodOath::id)
                .collect(java.util.stream.Collectors.joining(", "));
    }

    /** 两位小数，且强制用 ROOT locale——中文 Windows 的默认 locale 会把小数点打成逗号。 */
    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static void reply(CommandContext<CommandSourceStack> context, Component message) {
        context.getSource().sendSuccess(() -> message, false);
    }

    // ------------------------------------------------------------------
    // /isekai profession
    // ------------------------------------------------------------------

    private static int showProfession(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ProfessionData.ensureDefaults(player);
        Profession profession = ProfessionData.profession(player);
        int level = ProfessionData.level(player);
        int xp = ProfessionData.xp(player);
        reply(context, Component.translatable("isekai.command.profession.state",
                profession.displayName(), level, xp, ProfessionRules.levelCeilXp(profession, level)));
        if (profession == Profession.ALCHEMIST) {
            reply(context, Component.translatable("isekai.command.profession.yield",
                    BrewingRules.potionsPerBrew(level,
                            com.example.isekai_life.profession.AlchemistTalentRules.yieldBonus(
                                    com.example.isekai_life.profession.ProfessionTalentData.learned(player))),
                    AlchemistRules.xpToNextLevel(xp)));
        }
        return 1;
    }

    private static int signProfession(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        String id = StringArgumentType.getString(context, "id");
        Profession target = Profession.byId(id);
        if (!target.isAvailable()) {
            reply(context, Component.translatable("isekai.message.profession_invalid"));
            reply(context, Component.literal("可用副职业：" + availableProfessionIds()));
            return 0;
        }
        boolean ok = ProfessionHandler.sign(player, target);
        if (ok) {
            ProfessionHandler.syncNow(player);
            reply(context, Component.translatable("isekai.message.profession_signed", target.displayName()));
        }
        return ok ? 1 : 0;
    }

    private static int clearProfession(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        boolean ok = ProfessionHandler.clear(player);
        if (ok) {
            ProfessionHandler.syncNow(player);
        }
        return ok ? 1 : 0;
    }

    private static int setProfessionXp(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ProfessionData.ensureDefaults(player);
        int amount = IntegerArgumentType.getInteger(context, "amount");
        player.getPersistentData().putInt(ProfessionData.NBT_XP, amount);
        ProfessionHandler.syncNow(player);
        reply(context, Component.translatable("isekai.command.profession.xp_set", amount,
                ProfessionData.level(player)));
        return 1;
    }

    /** /isekai profession level &lt;1..9&gt;（OP 2）：直接把当前副职业熟练度设为该等级下限。 */
    private static int setProfessionLevel(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ProfessionData.ensureDefaults(player);
        Profession profession = ProfessionData.profession(player);
        if (!profession.isReal()) {
            reply(context, Component.literal("请先选择副职业：/isekai profession set <职业>（可用："
                    + availableProfessionIds() + "）"));
            return 0;
        }
        int targetLevel = IntegerArgumentType.getInteger(context, "level");
        int xp = ProfessionRules.levelFloorXp(profession, targetLevel);
        player.getPersistentData().putInt(ProfessionData.NBT_XP, xp);
        ProfessionHandler.syncNow(player);
        reply(context, Component.literal("已将「" + profession.displayName().getString()
                + "」设为 Lv." + ProfessionData.level(player) + "（熟练度 " + xp + "）"));
        return 1;
    }

    /** /isekai profession talent unlock_all（OP 2）：直接写入全部天赋并补到满级。 */
    private static int unlockAllProfessionTalents(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ProfessionData.ensureDefaults(player);
        Profession profession = ProfessionData.profession(player);
        if (!profession.isReal()) {
            reply(context, Component.literal("请先选择副职业：/isekai profession set <职业>（可用："
                    + availableProfessionIds() + "）"));
            return 0;
        }
        // 满级自动补齐：等级由熟练度推导，直接写满级下限即可
        int maxLevel = ProfessionRules.maxLevel(profession);
        int maxLevelXp = ProfessionRules.levelFloorXp(profession, maxLevel);
        if (ProfessionData.xp(player) < maxLevelXp) {
            player.getPersistentData().putInt(ProfessionData.NBT_XP, maxLevelXp);
        }
        // 调试命令跳过点数/前置校验：直接写入 ProfessionTalentData 使用的 NBT 键
        ListTag talents = new ListTag();
        for (ProfessionTalent talent : TalentCatalog.of(profession)) {
            talents.add(StringTag.valueOf(talent.id()));
        }
        if (talents.isEmpty()) {
            player.getPersistentData().remove(ProfessionTalentData.NBT_TALENTS);
        } else {
            player.getPersistentData().put(ProfessionTalentData.NBT_TALENTS, talents);
        }
        ProfessionHandler.syncNow(player);
        reply(context, Component.literal("已解锁「" + profession.displayName().getString()
                + "」全部天赋（" + talents.size() + " 个），当前 Lv." + ProfessionData.level(player)));
        return 1;
    }

    /** /isekai profession talent clear（OP 2）：清空当前副职业已学天赋并同步。 */
    private static int clearProfessionTalents(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        ProfessionData.ensureDefaults(player);
        ProfessionTalentData.clear(player);
        ProfessionHandler.syncNow(player);
        reply(context, Component.literal("已清空当前副职业的全部天赋"));
        return 1;
    }

    /** 当前真正可修习的副职业 id，逗号分隔，用于列出新职业。 */
    private static String availableProfessionIds() {
        return Arrays.stream(Profession.catalog())
                .filter(Profession::isAvailable)
                .map(Profession::id)
                .collect(java.util.stream.Collectors.joining(", "));
    }

    // ------------------------------------------------------------------
    // /isekai brewing
    // ------------------------------------------------------------------

    /** 看准星对准的炼药锅：水/热源/容量/已投材料 + 起锅预览。 */
    private static int brewingLook(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        HitResult hit = player.pick(6.0D, 0.0F, false);
        if (!(hit instanceof BlockHitResult blockHit)
                || !(player.level().getBlockEntity(blockHit.getBlockPos())
                instanceof BrewingCauldronBlockEntity cauldron)) {
            reply(context, Component.translatable("isekai.command.brewing.no_target"));
            return 0;
        }
        var state = player.level().getBlockState(blockHit.getBlockPos());
        boolean water = state.getValue(BrewingCauldronBlock.WATER);
        boolean heat = CauldronHeat.isHeat(player.level(), blockHit.getBlockPos().below());
        if (cauldron.hasPotion()) {
            reply(context, Component.translatable("isekai.command.brewing.pot",
                    cauldron.potionType().displayNameComponent(),
                    cauldron.batch(), cauldron.servings()));
            return 1;
        }
        reply(context, Component.translatable("isekai.command.brewing.state",
                water ? Component.translatable("isekai.message.brewing.status.water_yes")
                        : Component.translatable("isekai.message.brewing.status.water_no"),
                heat ? Component.translatable("isekai.message.brewing.status.heat_yes")
                        : Component.translatable("isekai.message.brewing.status.heat_no"),
                cauldron.used(), cauldron.capacity(),
                cauldron.powerAgents(), cauldron.effectAgents(),
                cauldron.enhancerAgents(), cauldron.modifierAgents()));

        var effects = BrewingService.preview(cauldron,
                com.example.isekai_life.profession.AlchemistTalentRules.durationMultiplier(
                        com.example.isekai_life.profession.ProfessionTalentData.learned(player)));
        if (!effects.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (MobEffectInstance instance : effects) {
                if (names.length() > 0) {
                    names.append(" / ");
                }
                names.append(instance.getEffect().getDisplayName().getString())
                        .append(" x").append(instance.getAmplifier() + 1)
                        .append(" (").append(instance.getDuration() / 20).append("s)");
            }
            int level = ProfessionData.level(player);
            boolean alchemist = ProfessionData.profession(player) == Profession.ALCHEMIST;
            int yieldBonus = alchemist
                    ? com.example.isekai_life.profession.AlchemistTalentRules.yieldBonus(
                    com.example.isekai_life.profession.ProfessionTalentData.learned(player)) : 0;
            reply(context, Component.translatable("isekai.command.brewing.preview",
                    names.toString(), BrewingRules.potionsPerBrew(alchemist ? level : 1, yieldBonus)));
        }
        return 1;
    }

    private static int brewingCatalog(CommandContext<CommandSourceStack> context) {
        BrewingCatalog.ensureBuilt();
        reply(context, Component.translatable("isekai.command.brewing.catalog",
                BrewingCatalog.summary().get("power"),
                BrewingCatalog.summary().get("effect"),
                BrewingCatalog.summary().get("enhance"),
                BrewingCatalog.summary().get("modifier"),
                BrewingCatalog.summary().get("items")));
        return 1;
    }

    // ------------------------------------------------------------------
    // /isekai intro（OP 2）：苏醒过场重播 / 重置
    // ------------------------------------------------------------------

    private static int replayWorldIntro(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        WorldIntroCutsceneHandler.replay(player);
        reply(context, Component.translatable("isekai.command.intro.replayed"));
        return 1;
    }

    private static int resetWorldIntro(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        WorldIntroCutsceneHandler.reset(player);
        reply(context, Component.translatable("isekai.command.intro.reset"));
        return 1;
    }
}
