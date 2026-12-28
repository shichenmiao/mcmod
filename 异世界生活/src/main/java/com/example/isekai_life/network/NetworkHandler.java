package com.example.isekai_life.network;
import com.example.isekai_life.guild.npc.DeskPacket;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.network.boss.BossExecutionCutscenePacket;
import com.example.isekai_life.network.boss.BossIntroCameraPacket;
import com.example.isekai_life.network.boss.BossMindControlClientPacket;
import com.example.isekai_life.network.boss.BossQteEscapePacket;
import com.example.isekai_life.network.boss.BossTelegraphZonePacket;
import com.example.isekai_life.network.boss.SyncBossStateMachinePacket;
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
     * [S2C+C2S]、精神控制 BossMindControlClientPacket、处决演出 BossExecutionCutscenePacket）。</p>
     */
    private static final String PROTOCOL = "30";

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
        int id = 0;
        register(FrozenShotPacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,
                FrozenShotPacket::encode,FrozenShotPacket::decode,FrozenShotPacket::handle);
        register(WorkshopActionPacket.class,id++,NetworkDirection.PLAY_TO_SERVER,
                WorkshopActionPacket::encode,WorkshopActionPacket::decode,WorkshopActionPacket::handle);
        register(C2SUsePouchSlotPacket.class,id++,NetworkDirection.PLAY_TO_SERVER,
                C2SUsePouchSlotPacket::encode,C2SUsePouchSlotPacket::decode,C2SUsePouchSlotPacket::handle);
        register(MinerSightPacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,
                MinerSightPacket::encode,MinerSightPacket::decode,MinerSightPacket::handle);
        register(ProspectingPulsePacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,
                ProspectingPulsePacket::encode,ProspectingPulsePacket::decode,ProspectingPulsePacket::handle);
        register(DelusionScreenEffectPacket.class,id++,NetworkDirection.PLAY_TO_CLIENT,
                DelusionScreenEffectPacket::encode,DelusionScreenEffectPacket::decode,DelusionScreenEffectPacket::handle);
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

        // ---- 极限切割招架窗口（v11 新增，PROTOCOL 已同步改成 "11"）：处决动画开始后下发窗口 ----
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

        // ---- B-01 大罪 Boss 底座（v29 新增，PROTOCOL 已同步改成 "29"）----
        register(BossIntroCameraPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossIntroCameraPacket::encode,
                BossIntroCameraPacket::decode,
                BossIntroCameraPacket::handle);
        register(SyncBossStateMachinePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                SyncBossStateMachinePacket::encode,
                SyncBossStateMachinePacket::decode,
                SyncBossStateMachinePacket::handle);
        register(BossTelegraphZonePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossTelegraphZonePacket::encode,
                BossTelegraphZonePacket::decode,
                BossTelegraphZonePacket::handle);
        // QTE 挣脱包为双向：S2C 下发 QTE 状态，C2S 上报挣脱进度（同一结构注册两个方向）
        register(BossQteEscapePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossQteEscapePacket::encode,
                BossQteEscapePacket::decode,
                BossQteEscapePacket::handle);
        register(BossQteEscapePacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                BossQteEscapePacket::encode,
                BossQteEscapePacket::decode,
                BossQteEscapePacket::handle);
        register(BossMindControlClientPacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossMindControlClientPacket::encode,
                BossMindControlClientPacket::decode,
                BossMindControlClientPacket::handle);
        register(BossExecutionCutscenePacket.class, id++, NetworkDirection.PLAY_TO_CLIENT,
                BossExecutionCutscenePacket::encode,
                BossExecutionCutscenePacket::decode,
                BossExecutionCutscenePacket::handle);

        // ---- 异世界行囊系统（v30 新增，PROTOCOL 已同步改成 "30"）----
        register(OpenBackpackPacket.class, id++, NetworkDirection.PLAY_TO_SERVER,
                OpenBackpackPacket::encode,
                OpenBackpackPacket::decode,
                OpenBackpackPacket::handle);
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
