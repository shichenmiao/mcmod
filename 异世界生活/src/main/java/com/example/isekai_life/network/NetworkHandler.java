package com.example.isekai_life.network;
import com.example.isekai_life.guild.npc.DeskPacket;
import com.example.isekai_life.guild.npc.BoardFocusPacket;
import com.example.isekai_life.guild.mainline.MainlinePackets;

import com.example.isekai_life.IsekaiLife;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import net.minecraft.network.FriendlyByteBuf;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * 三个包，覆盖「状态下发 / 打开界面 / 请求刻印」。
 *
 * <p>用 {@code SimpleChannel} 而不是自定义 payload：1.20.1 的 Forge 网络层已经处理了
 * 握手、线程切换和连接校验，手写 {@code ClientboundCustomPayload} 只会重复一遍还更容易漏。</p>
 *
 * <p>⚠ 坑：协议版本字符串必须随包结构变化。改了字段顺序/类型却不改版本号，
 * 表现是「老客户端连新服务端时静默反序列化错位」，不会崩，只会读到垃圾值。</p>
 */
public final class NetworkHandler {

    /**
     * 协议版本，改包结构时必须同步改这里。
     *
     * <p>历史：16 = 锻造师淬火印记请求包；17 = P1 共享基础层
     * （刺客连击流状态下发 + 通用施放意图包 CastSkillPacket）；
     * 18 = P2-1 剑士共享基础层（剑士状态下发 SyncSwordsmanPacket）；
     * 19 = P2-2 游侠共享基础层（陷阱意图 RangerTrapPacket + 游侠状态下发 SyncRangerPacket）；
     * <b>20 = P3 兽栏 / Boss 进度</b>（兽栏状态下发 SyncBeastStablePacket + 兽栏动作意图
     * RequestBeastActionPacket + Boss 过场拉镜 BossCutsceneTransitionPacket；
     * 同一版本里 SyncSkillTreePacket 也追加了 {@code unlockedBossMarks} 字段）；
     * <b>29 = B-01 大罪 Boss 底座</b>（开场运镜 BossIntroCameraPacket、状态同步
     * SyncBossStateMachinePacket、预警区 BossTelegraphZonePacket、QTE 挣脱 BossQteEscapePacket
     * [S2C+C2S]、精神控制 BossMindControlClientPacket、处决演出 BossExecutionCutscenePacket）；
     * <b>31 = 沉浸式委托板</b>（委托板聚焦包 BoardFocusPacket，S2C）；
     * <b>32 = 首次进入世界的苏醒过场</b>（StartWorldIntroCutscenePacket，S2C）；
     * <b>33 = 主线系统 Phase 2A</b>（全量同步 SyncMainlinePacket [S2C]、单任务进度增量
     * SyncMainlineProgressPacket [S2C]、主线操作意图 MainlineActionPacket [C2S]、
     * 主线排版保存 SaveMainlineLayoutPacket [C2S]）；
     * <b>34 = 全量章节保存</b>（SaveMainlineChaptersPacket [C2S]，仅 OP2+，整份章节 JSON
     * 保存到当前世界覆写层）。<br>
     * <b>35 = 刺客隐身同步</b>（SyncAssassinStealthPacket [S2C]，本人及追踪者）。</p>
     */
    // v36 CalamityDaggerFxPacket (S2C), appended to preserve message IDs.
    private static final String PROTOCOL = "36";

    public static final SimpleChannel CHANNEL = NetworkRegistry.ChannelBuilder
            .named(new ResourceLocation(IsekaiLife.MOD_ID, "main"))
            .networkProtocolVersion(() -> PROTOCOL)
            .clientAcceptedVersions(PROTOCOL::equals)
            .serverAcceptedVersions(PROTOCOL::equals)
            .simpleChannel();

    private NetworkHandler() {
    }

    /** 在 {@code FMLCommonSetupEvent#enqueueWork} 里调用。 */
    public static void register() {
        // 主动初始化 MainlinePackets：它的静态块把 onReloaded / onProgressChanged 回调绑上；
        // 只引用嵌套 record 不会初始化外层类，必须显式触发一次。
        MainlinePackets.init();
        int id = 0;
        register(WorkshopActionPacket.class,id++,NetworkDirection.PLAY_TO_SERVER,
                WorkshopActionPacket::encode,WorkshopActionPacket::decode,WorkshopActionPacket::handle);
        register(C2SUsePouchSlotPacket.class,id++,NetworkDirection.PLAY_TO_SERVER,
                C2SUsePouchSlotPacket::encode,C2SUsePouchSlotPacket::decode,C2SUsePouchSlotPacket::handle);
        register(MinerSightPacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,
                MinerSightPacket::encode,MinerSightPacket::decode,MinerSightPacket::handle);
        register(ProspectingPulsePacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,
                ProspectingPulsePacket::encode,ProspectingPulsePacket::decode,ProspectingPulsePacket::handle);
        register(RequestProfilePacket.class,id++,NetworkDirection.PLAY_TO_SERVER,
                RequestProfilePacket::encode,RequestProfilePacket::decode,RequestProfilePacket::handle);
        register(SyncProfilePacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,
                SyncProfilePacket::encode,SyncProfilePacket::decode,SyncProfilePacket::handle);
        register(RunicResearchPacket.class,id++,NetworkDirection.PLAY_TO_SERVER,
                RunicResearchPacket::encode,RunicResearchPacket::decode,RunicResearchPacket::handle);
        register(RunicActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RunicActionPacket::encode, RunicActionPacket::decode, RunicActionPacket::handle);
        register(SyncBerserkerPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncBerserkerPacket::encode,
                SyncBerserkerPacket::decode,
                SyncBerserkerPacket::handle);

        register(OpenOathScreenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                OpenOathScreenPacket::encode,
                OpenOathScreenPacket::decode,
                OpenOathScreenPacket::handle);

        register(RequestOathPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RequestOathPacket::encode,
                RequestOathPacket::decode,
                RequestOathPacket::handle);

        // ---- 技能树（v2 新增，PROTOCOL 已同步改成 "2"）----
        register(SyncSkillTreePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncSkillTreePacket::encode,
                SyncSkillTreePacket::decode,
                SyncSkillTreePacket::handle);

        register(RequestLearnSkillPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RequestLearnSkillPacket::encode,
                RequestLearnSkillPacket::decode,
                RequestLearnSkillPacket::handle);

        // ---- 技能遗忘（v3 新增，PROTOCOL 已同步改成 "3"）----
        register(RequestForgetSkillPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RequestForgetSkillPacket::encode,
                RequestForgetSkillPacket::decode,
                RequestForgetSkillPacket::handle);

        // ---- 影子形态切换（v4 新增，PROTOCOL 已同步改成 "4"）：鼠标侧键 ----
        register(ToggleShadowPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                ToggleShadowPacket::encode,
                ToggleShadowPacket::decode,
                ToggleShadowPacket::handle);

        // ---- 瞬影杀（v5 新增，PROTOCOL 已同步改成 "5"）：默认 V 键 ----
        register(BlinkStrikePacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                BlinkStrikePacket::encode,
                BlinkStrikePacket::decode,
                BlinkStrikePacket::handle);

        // ---- 暗影斗篷（v6 新增，PROTOCOL 已同步改成 "6"）：V 键 ----
        register(ShadowCloakPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                ShadowCloakPacket::encode,
                ShadowCloakPacket::decode,
                ShadowCloakPacket::handle);

        // ---- 死兆（v7 新增，PROTOCOL 已同步改成 "7"）：鼠标侧键5 ----
        register(DeathOmenPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                DeathOmenPacket::encode,
                DeathOmenPacket::decode,
                DeathOmenPacket::handle);

        // ---- 极限切割（v10 新增，PROTOCOL 已同步改成 "10"）：鼠标侧键4 + 右键 ----
        register(ExtremeSlashPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                ExtremeSlashPacket::encode,
                ExtremeSlashPacket::decode,
                ExtremeSlashPacket::handle);

        // 保留 v11 的消息编号，服务端不再下发旧窗口。
        register(ExtremeSlashWindowPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                ExtremeSlashWindowPacket::encode,
                ExtremeSlashWindowPacket::decode,
                ExtremeSlashWindowPacket::handle);

        // ---- 血之狂宴（v12 新增，PROTOCOL 已同步改成 "12"）：狂战士按 V ----
        register(BloodFeastPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                BloodFeastPacket::encode,
                BloodFeastPacket::decode,
                BloodFeastPacket::handle);

        // ---- 血液沸腾（v13 新增，PROTOCOL 已同步改成 "13"）：狂战士按 G ----
        register(BloodBoilingPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                BloodBoilingPacket::encode,
                BloodBoilingPacket::decode,
                BloodBoilingPacket::handle);

        // ---- 副职业（v14 新增，PROTOCOL 已同步改成 "14"）----
        // 开屏：服务端决定「现在该不该开」；同步：把职业与熟练度推到客户端缓存；
        // 修习：客户端只发意图，判定全在 ProfessionHandler。
        register(SyncProfessionPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncProfessionPacket::encode,
                SyncProfessionPacket::decode,
                SyncProfessionPacket::handle);

        register(OpenProfessionScreenPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                OpenProfessionScreenPacket::encode,
                OpenProfessionScreenPacket::decode,
                OpenProfessionScreenPacket::handle);

        register(RequestProfessionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RequestProfessionPacket::encode,
                RequestProfessionPacket::decode,
                RequestProfessionPacket::handle);

        // ---- 副职业天赋（v15 新增）：学习 / 遗忘 ----
        register(RequestTalentPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RequestTalentPacket::encode,
                RequestTalentPacket::decode,
                RequestTalentPacket::handle);

        // ---- 锻造师淬火印记（v16 新增，PROTOCOL 已同步改成 "16"）----
        // 只发「想要的印记等级」；职业/等级/材料/手上是不是匠魂工具全由服务端重判。
        register(RequestQuenchPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RequestQuenchPacket::encode,
                RequestQuenchPacket::decode,
                RequestQuenchPacket::handle);

        // ---- P1 共享基础层（v17 新增，PROTOCOL 已同步改成 "17"）----

        // 刺客连击流状态下发：影子点 / 上限 / 残影 / 影舞剩余 tick。
        // 与 SyncBerserkerPacket 一样只发本人，节流在服务端 handler 的脏标记里做。
        register(SyncAssassinComboPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncAssassinComboPacket::encode,
                SyncAssassinComboPacket::decode,
                SyncAssassinComboPacket::handle);

        // 通用施放意图（C2S）：一个包覆盖所有主动技能。服务端按 action 查
        // CastSkillPacket.DISPATCHERS 分发，具体 Handler 由各技能自己在初始化期注册——
        // 所以 Wave 2 加技能时本文件与 CastSkillPacket 都不用改。
        register(CastSkillPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                CastSkillPacket::encode,
                CastSkillPacket::decode,
                CastSkillPacket::handle);

        // ---- P2-1 剑士共享基础层（v18 新增，PROTOCOL 已同步改成 "18"）----

        // 剑士状态下发：盾层数 / 刃层数 / 刃上限 / 余震 / 盾誓 / 不动如山。
        // 与刺客连击流包同一套口径：只发本人，节流在服务端 handler 的脏标记里做。
        register(SyncSwordsmanPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncSwordsmanPacket::encode,
                SyncSwordsmanPacket::decode,
                SyncSwordsmanPacket::handle);

        // ---- P2-2 游侠共享基础层（v19 新增，PROTOCOL 已同步改成 "19"）----

        // 陷阱选择 / 布置意图（C2S）：trapOrdinal = 轮盘第几格，deployNow = 立刻布置还是只切换。
        // 与 CastSkillPacket 同一套解耦思路：服务端处理函数由 Wave 2 的 RangerHandler 在初始化期
        // 注册到 RangerTrapPacket.HANDLER，所以本文件与包本身都不引用 Handler，Wave 1 能单独编译。
        register(RangerTrapPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RangerTrapPacket::encode,
                RangerTrapPacket::decode,
                RangerTrapPacket::handle);

        // 游侠状态下发：选中陷阱 / 已布置陷阱数 / 致命一箭就绪 tick / 野兽契约睡眠秒数。
        // 与刺客连击流、剑士包同一套口径：只发本人，节流在服务端 handler 的脏标记里做。
        register(SyncRangerPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncRangerPacket::encode,
                SyncRangerPacket::decode,
                SyncRangerPacket::handle);

        // ---- P3 兽栏 / Boss 进度（v20 新增，PROTOCOL 已同步改成 "20"）----

        // 兽栏整份状态下发（S2C）：出战槽位 / 容量 / 每只契约兽的等级、经验、技能、休眠。
        // 只发本人；包体 < 1KB，整份推而不是增量（理由见 SyncBeastStablePacket 类注释）。
        register(SyncBeastStablePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncBeastStablePacket::encode,
                SyncBeastStablePacket::decode,
                SyncBeastStablePacket::handle);

        // 兽栏动作意图（C2S）：出战 / 收起 / 放生 / 学技能 / 请求同步，五动作一个包。
        // 与 CastSkillPacket / RangerTrapPacket 同一套解耦思路：服务端处理函数由 Wave 2 的
        // BeastStableHandler 在静态块里注册到 RequestBeastActionPacket.HANDLER，
        // 所以本文件与包本身都不引用 handler。
        register(RequestBeastActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                RequestBeastActionPacket::encode,
                RequestBeastActionPacket::decode,
                RequestBeastActionPacket::handle);

        // Boss 过场结束（S2C）：终点的绝对坐标 / 朝向 / 已钳制的时长，客户端做平滑拉镜。
        // 「过场结束了吗」只有服务端知道（它驱动 Boss AI 与阶段计时），客户端不能自己猜。
        register(BossCutsceneTransitionPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossCutsceneTransitionPacket::encode,
                BossCutsceneTransitionPacket::decode,
                BossCutsceneTransitionPacket::handle);
        register(SyncWalletPacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,SyncWalletPacket::encode,SyncWalletPacket::decode,SyncWalletPacket::handle);
        register(RemoteBankActionPacket.class,id++,NetworkDirection.PLAY_TO_SERVER,RemoteBankActionPacket::encode,RemoteBankActionPacket::decode,RemoteBankActionPacket::handle);
        register(DeskPacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,DeskPacket::encode,DeskPacket::decode,DeskPacket::handle);
        register(DeskPacket.Action.class,id++,NetworkDirection.PLAY_TO_SERVER,DeskPacket.Action::encode,DeskPacket.Action::decode,DeskPacket.Action::handle);

        // ---- 异世界行囊系统（v30 新增，PROTOCOL 已同步改成 "30"）----
        register(OpenBackpackPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                OpenBackpackPacket::encode,
                OpenBackpackPacket::decode,
                OpenBackpackPacket::handle);

        // ---- 沉浸式委托板（v31 新增，PROTOCOL 已同步改成 "31"）----
        // 服务端把板面锚点、正面中心与条目列表下发给客户端，客户端先做兼容界面桥接。
        register(BoardFocusPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BoardFocusPacket::encode,
                BoardFocusPacket::decode,
                BoardFocusPacket::handle);

        // ---- 首次进入世界苏醒过场（v32 新增，PROTOCOL 已同步改成 "32"）----
        // 登录时由 WorldIntroCutsceneHandler 下发；客户端只按包决定开始/强制重播。
        register(StartWorldIntroCutscenePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                StartWorldIntroCutscenePacket::encode,
                StartWorldIntroCutscenePacket::decode,
                StartWorldIntroCutscenePacket::handle);

        // ---- 主线系统 Phase 2A（v33 新增，PROTOCOL 已同步改成 "33"）----
        // 全量同步（S2C）：章节 JSON（writeUtf 上限 262144）+ 每任务进度 + 大厅/权限标志。
        register(MainlinePackets.SyncMainlinePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                MainlinePackets.SyncMainlinePacket::encode,
                MainlinePackets.SyncMainlinePacket::decode,
                MainlinePackets.SyncMainlinePacket::handle);

        // 单任务进度增量（S2C）：进度回调只推给当事玩家一个任务。
        register(MainlinePackets.SyncMainlineProgressPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                MainlinePackets.SyncMainlineProgressPacket::encode,
                MainlinePackets.SyncMainlineProgressPacket::decode,
                MainlinePackets.SyncMainlineProgressPacket::handle);

        // 主线操作意图（C2S）：open / claim / reload / export / reset / ftb_edit。
        // 所有权限、领奖与配置判定都在服务端重做。
        register(MainlinePackets.MainlineActionPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                MainlinePackets.MainlineActionPacket::encode,
                MainlinePackets.MainlineActionPacket::decode,
                MainlinePackets.MainlineActionPacket::handle);

        // 保存排版（C2S）：仅 OP2+；只改非 COMMAND 奖励节点的 treeX/treeY。
        register(MainlinePackets.SaveMainlineLayoutPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                MainlinePackets.SaveMainlineLayoutPacket::encode,
                MainlinePackets.SaveMainlineLayoutPacket::decode,
                MainlinePackets.SaveMainlineLayoutPacket::handle);

        // 全量章节保存（C2S，v34 新增）：仅 OP2+；整份章节 JSON 走服务器严格校验后写世界覆写。
        register(MainlinePackets.SaveMainlineChaptersPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                MainlinePackets.SaveMainlineChaptersPacket::encode,
                MainlinePackets.SaveMainlineChaptersPacket::decode,
                MainlinePackets.SaveMainlineChaptersPacket::handle);

        register(SyncAssassinStealthPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncAssassinStealthPacket::encode,
                SyncAssassinStealthPacket::decode,
                SyncAssassinStealthPacket::handle);
        register(CalamityDaggerFxPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                CalamityDaggerFxPacket::encode, CalamityDaggerFxPacket::decode, CalamityDaggerFxPacket::handle);
    }

    private static <T> void register(Class<T> type, int id, NetworkDirection direction,
                                     BiConsumer<T, FriendlyByteBuf> encoder,
                                     Function<FriendlyByteBuf, T> decoder,
                                     BiConsumer<T, Supplier<NetworkEvent.Context>> handler) {
        CHANNEL.messageBuilder(type, id, direction)
                .encoder(encoder)
                .decoder(decoder)
                .consumerMainThread(handler)
                .add();
    }

    public static void sendToPlayer(ServerPlayer player, Object message) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), message);
    }

    public static void sendToServer(Object message) {
        CHANNEL.sendToServer(message);
    }
}
