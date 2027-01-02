package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.BerserkerArms;
import com.example.isekai_life.item.ItemIsekaiLedger;
import com.example.isekai_life.network.BlinkStrikePacket;
import com.example.isekai_life.network.BloodBoilingPacket;
import com.example.isekai_life.network.BloodFeastPacket;
import com.example.isekai_life.network.CastSkillPacket;
import com.example.isekai_life.network.DeathOmenPacket;
import com.example.isekai_life.network.ExtremeSlashPacket;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.RangerTrapPacket;
import com.example.isekai_life.network.ShadowCloakPacket;
import com.example.isekai_life.network.ToggleShadowPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.AssassinRules;
import com.example.isekai_life.skill.KeySlotRouter;
import com.example.isekai_life.skill.KeySlotRouter.Action;
import com.example.isekai_life.skill.KeySlotRouter.Slot;
import com.example.isekai_life.skill.RangerHandler;
import com.example.isekai_life.skill.SkillNode;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.RenderPlayerEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;

/**
 * 客户端 FORGE 总线：断线时清缓存 + 5 槽位按键分流（无 G 键）。
 *
 * <p>不清缓存的话，从存档 A 退出、进存档 B，会看到 A 的暗红条在 B 里闪一下——典型的「看着像
 * 数据串了」的体感 bug。刺客的影点/残影缓存同理：不 reset 会在换存档后先画一帧上一局的影点。</p>
 *
 * <h2>P1 起：事件层只做「读物理输入 → 查表 → 发包」</h2>
 * <p>「哪个键归哪个技能」全部收敛在 {@link KeySlotRouter}（纯函数、可被 selfCheck 逐条钉住）。
 * 这里只补路由表看不见的<b>运行时状态</b>：是否隐身（决定瞬影杀/极限切割拦不拦）、
 * 是否显形、武器是否合格（决定血液沸腾放不放）、以及「按下 / 松开」的边沿。</p>
 *
 * <h2>侧键4 为什么被三个槽位共用</h2>
 * <p>同一个物理键承载三种语义：单按（形态开关 / 爆发）、+左键（瞬影杀 / 影舞 / 影步处决 /
 * 魔法师的剑刃风暴 / 咒剑裁决）、+右键（极限切割 / 暴食之血）。所以状态机要同时看三个槽位的归属——
 * 只要<b>任一</b>非 {@link Action#NONE} 就启用状态机；否则（剑士、未成形职业）整段不跑，
 * 把侧键4 原样留给 TachiAddon 的纳刀与别的模组。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientForgeEvents {
    @SubscribeEvent
    public static void onBowUseTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity().level().isClientSide && event.getEntity() == Minecraft.getInstance().player && !event.getEntity().isSpectator()
                && ClientBerserkerData.getOath() == BloodOath.RANGER) {
            RangerHandler.advanceBowDraw(event, ClientSkillTreeData.learned());
        }
    }


    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/client");

    /** 侧键4 是否按着（物理状态轮询；组合键需要区分「按下 / 松开」）。 */
    private static boolean shadowHeld;

    /** 本次按住侧键4 期间是否已触发过组合键（触发过，松开时就不再执行单按动作）。 */
    private static boolean comboConsumed;

    /** 左键按下的边沿是否已处理（避免按住左键每 tick 重复发瞬影杀 / 影舞）。 */
    private static boolean attackEdgeHandled;

    /** 右键按下的边沿是否已处理（侧键4 + 右键 的极限切割 / 暴食之血同样只认按下那一刻）。 */
    private static boolean useEdgeHandled;

    /**
     * 侧键5 已连续按住的 tick 数（游侠：不足 {@link #TRAP_WHEEL_HOLD_TICKS} 算短按 = 布置，
     * 达到阈值算长按 = 开陷阱轮盘）。
     *
     * <p>刺客的「死兆」不看这个字段——它仍是「点一下发一次包」的老行为。</p>
     */
    private static int side5HeldTicks;

    /**
     * 本次按住侧键5 期间是否已经打开过陷阱轮盘。
     *
     * <p>用途有两个：① 长按开过轮盘后，松开时不再补发一次「短按布置」；
     * ② 玩家用 Esc 取消轮盘但没有松手时，不会在同一个按住周期里反复弹出轮盘。</p>
     */
    private static boolean trapWheelOpened;

    /**
     * 侧键5 长按多久算「长按」= 5 tick = 0.25 秒。
     *
     * <p>与 {@code 职业系统.md} 里「短按部署，长按 ≥0.25s 呼出陷阱轮盘」的口径一致。
     * 用 tick 而不是毫秒：客户端 tick 是唯一与服务端同步的时钟，改它不会在低帧率下漂移。</p>
     */
    private static final int TRAP_WHEEL_HOLD_TICKS = 5;

    private ClientForgeEvents() {
    }

    @SubscribeEvent
    public static void onWorldUnload(LevelEvent.Unload event) {
        if (event.getLevel().isClientSide()) {
            AssassinRender.clear();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (AssassinRender.shouldCancelWholeEntityRender(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        AssassinRender.clear();
        ClientBerserkerData.reset();
        ClientSkillTreeData.reset();
        ClientProfessionData.reset();
        // 刺客连击流资源（影点 / 残影 / 影舞剩余）：与血池同生命周期，
        // 不清的话换存档后 HUD 会先闪一帧上一局的影点与残影数。
        ClientAssassinComboData.reset();
        // 剑士共享基础层资源（盾势 / 剑势 / 刃上限 / 余震 / 壁垒誓约 / 不动要塞）：与血池同生命周期。
        // 不清的话换存档后 HUD 会先闪一帧上一局的盾势与剑势格数。
        ClientSwordsmanData.reset();
        // 游侠共享基础层（选中陷阱 / 已布置数 / 致命一箭 tick / 野兽契约睡眠）：同样按存档生命周期清。
        // 不清的体感 bug 是「换存档后 HUD 先闪一下上一个存档的陷阱栏，轮盘也停在旧选择上」。
        ClientRangerData.reset();
        // P3-1 兽栏缓存：与技能树同生命周期。不清的话换存档后兽栏界面会先显示上一局收的野兽。
        ClientBeastStableData.reset();
        // P3-2 Boss 过场拉镜：active / 进度 / 起点终点全是本存档的临时状态。
        // 不清的话「过场中掉线 → 重连」会带着上一局的拉镜继续跑，镜头几秒内不受控制。
        ClientCameraTransitionHandler.reset();
        // 初次苏醒过场（112 tick）：active / 跳过快照 / 临时第一人称都是本存档的临时状态，
        // 掉线时一并清理并恢复进入过场前的相机视角。
        ClientWorldIntroCutsceneHandler.reset();
        // 侧键5 的长按计时是纯客户端边沿状态：换存档时若正按着，计数不清会让新存档的第一下
        // 按键被当成「已经按了很久」，一进游戏就弹轮盘。
        resetSide5TrapState();
    }

    /**
     * 5 个槽位的按键分发。
     *
     * <h2>侧键4 为什么延迟到「松开」才执行单按动作</h2>
     * 组合键（+左键 / +右键）与单按共用一个物理键。如果按下瞬间就执行单按动作，
     * 玩家想放组合技会先被踢出影子形态（潜行流）/ 先烧掉冷却（狂战士爆发）。所以：
     * <ul>
     *   <li>按下：只登记，<b>不发包</b>；</li>
     *   <li>按住期间按左/右键：发组合技，并标记「这次按住已消费」，松开时不再执行单按；</li>
     *   <li>没按别的键就松开：才发一次单按动作。</li>
     * </ul>
     *
     * <p>用 {@link net.minecraft.client.KeyMapping#isDown()} 轮询物理状态（而不是 {@code consumeClick}
     * 的一次性队列），因为组合键需要知道「键还按着」；同时把两个 KeyMapping 的点击队列排空，
     * 避免它继续累积、切界面回来时一次性放出来。</p>
     */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        // 分流事实只读一次：血誓 + 已学技能。整段 tick 内不重读，避免同一 tick 里
        // 两份缓存前后不一致导致「V 键判成狂宴、松开又判成斗篷」这种撕裂。
        BloodOath oath = ClientBerserkerData.getOath();
        Set<String> learned = ClientSkillTreeData.learned();

        // 兽栏（P3-1，默认 B 键）：只有「游侠 + 已学野兽契约」才开界面。
        //
        // 队列必须无条件排空：不排的话按键事件会一直堆在队列里，切到别的职业期间按下的次数
        // 会在换回游侠的那一刻一次性放出来（连弹好几次界面）。
        // 「有没有界面开着」也要判：在背包 / 聊天里按 B 不该顶掉当前 Screen。
        while (ClientKeys.OPEN_BEAST_STABLE.consumeClick()) {
            if (oath == BloodOath.RANGER
                    && ClientSkillTreeData.has(SkillNode.BEAST_PACT)
                    && minecraft.player != null
                    && minecraft.screen == null) {
                LOGGER.debug("[client] B 键：打开兽栏");
                minecraft.setScreen(new BeastStableScreen());
            }
        }

        // 三个侧键4 槽位一次查齐：单按 / +左键 / +右键。整段 tick 复用这三个结果。
        Action s1 = KeySlotRouter.route(Slot.SLOT1_SIDE4, oath, learned);
        Action s2 = KeySlotRouter.route(Slot.SLOT2_SIDE4_LEFT, oath, learned);
        Action s3 = KeySlotRouter.route(Slot.SLOT3_SIDE4_RIGHT, oath, learned);

        // 排空点击队列：侧键4 的单按动作改由「松开」时发送（否则按下就会离开影子状态）。
        // 两个 KeyMapping 绑同一个物理键，两个队列都要排空，否则没排空的那个会一直累积。
        while (ClientKeys.SHADOW_TOGGLE.consumeClick()) {
            // no-op：由下面的按下/松开状态机决定
        }
        while (ClientKeys.BLOOD_BOILING.consumeClick()) {
            // no-op：同上（血液沸腾与影子形态共用侧键4）
        }

        // V（第五槽位）：归属交给 KeySlotRouter，事件层只负责发包。
        // 刺客：弱点割裂（学了）/ 暗影斗篷（兜底）；狂战士：血爆 → 痛觉壁垒 → 血之狂宴（取第一个学过的）。
        // 三个 P1 新技能统一走 CastSkillPacket（动作 + 是否潜行），真正判定留在服务端 Handler。
        boolean sneaking = minecraft.player != null && minecraft.player.isShiftKeyDown();
        while (ClientKeys.SHADOW_CLOAK.consumeClick()) {
            Action action = KeySlotRouter.route(Slot.SLOT5_V, oath, learned);
            switch (action) {
                case BLOOD_FEAST -> {
                    LOGGER.debug("[client] V 键：血之狂宴");
                    NetworkHandler.sendToServer(new BloodFeastPacket());
                }
                case SHADOW_CLOAK -> {
                    LOGGER.debug("[client] V 键：暗影斗篷");
                    NetworkHandler.sendToServer(new ShadowCloakPacket());
                }
                case WEAKNESS_CLEAVE, PAIN_BARRIER, BLOOD_BURST -> {
                    LOGGER.debug("[client] V 键：{}", action);
                    NetworkHandler.sendToServer(new CastSkillPacket(action, sneaking));
                }
                // 剑士 4 个 V 键大招（P2-1）：壁垒誓约 / 不动要塞 / 破势突刺 / 剑意余波。
                // 与刺客、狂战士的 P1 技能走同一条路径：客户端只发「想放哪个」，冷却 / 盾势 / 剑势
                // 是否够、是否满足武器与前置，全部留在服务端 SwordsmanHandler 判定（这里拦会变成静默无反应）。
                // ⚠ 潜行位传 false：剑士没有影子形态，这个布尔是刺客的语义，别顺手复用上面的 sneaking。
                case BULWARK_VOW, IMMOVABLE_FORTRESS, STANCE_BREAKER_THRUST, BLADE_AFTERSHOCK -> {
                    LOGGER.debug("[client] V 键：{}", action);
                    NetworkHandler.sendToServer(new CastSkillPacket(action, false));
                }
                // 游侠 2 个 V 键终端（P2-2）：致命一箭（极限流 A 线）/ 疾风连射（极限流 B 线）。
                // 与剑士 V 键同一条路径：客户端只发「想放哪个」，武器门禁 / 冷却 / 是否满足前置
                // 全部留在服务端 RangerHandler 判定（这里拦会变成静默无反应）。
                // ⚠ 潜行位传 false：游侠的「屏息瞄准」看的是静止/潜行本身，与刺客的影子形态布尔无关，
                //   别顺手复用上面的 sneaking。
                case DEADEYE_SHOT, GALE_VOLLEY -> {
                    LOGGER.debug("[client] V 键：{}", action);
                    NetworkHandler.sendToServer(new CastSkillPacket(action, false));
                }
                // 牧师 4 个 V 键终端（P2-3）：神圣干预 / 圣光洗礼 / 绝望领域 / 狂热献祭。
                // 与剑士、游侠 V 键同一条路径：客户端只发「想放哪个」，武器门禁（治愈档 / 伤害档）、
                // 冷却、生命与前置条件全部留在服务端 PriestHandler 判定（这里拦会变成静默无反应）。
                // ⚠ 潜行位传 false：牧师没有影子形态，这个布尔是刺客的语义，别顺手复用上面的 sneaking。
                case DIVINE_INTERVENTION, HOLY_BAPTISM, DOMAIN_OF_DESPAIR, FANATIC_SACRIFICE -> {
                    LOGGER.debug("[client] V 键：{}", action);
                    NetworkHandler.sendToServer(new CastSkillPacket(action, false));
                }
                // 魔法师 4 个 V 键终端（P2-3）：奥术矩阵 / 奇点坍缩 / 剑刃风暴 / 咒剑裁决。
                // 剑刃风暴与咒剑裁决的主通道是「侧键4 + 左键」（见下面 SLOT2 分支），这里保留 V 键兜底
                // ——路由表对这两个动作同时给了 V 键与组合键两个入口。
                // 魔力是否够、定位锚点是否存在、双魔纹是否已压印，全部由服务端 MagicianHandler 判定。
                case ARCANE_MATRIX, SINGULARITY_COLLAPSE, ARCANE_SWORD_STORM, SPELLBLADE_JUDGMENT -> {
                    LOGGER.debug("[client] V 键：{}", action);
                    NetworkHandler.sendToServer(new CastSkillPacket(action, false));
                }
                default -> LOGGER.debug("[client] V 键不属于当前流派，放行");
            }
        }
        // 侧键5：刺客「死兆」单击即发；游侠「陷阱」按长短分成两种语义（P2-2）。
        //
        // 为什么游侠不能继续用 consumeClick：它只回答「点过」，回答不了「按了多久」，
        // 而「短按布置 / 长按开轮盘」的全部信息就在时长里。所以游侠改走物理状态轮询。
        //
        // ⚠ 这段必须留在下面「screen != null 就 return」之前：轮盘打开后 screen 非空，
        //   但「松开侧键5」这个边沿仍然只有这里能看见，否则长按周期永远收不了尾。
        Action side5 = KeySlotRouter.route(Slot.SLOT4_SIDE5, oath, learned);
        if (side5 == Action.DEATH_OMEN) {
            // 刺客：一字不改的老行为——按下那一刻就发标记请求。
            while (ClientKeys.DEATH_OMEN.consumeClick()) {
                LOGGER.debug("[client] 死兆键位触发，发送标记请求");
                NetworkHandler.sendToServer(new DeathOmenPacket());
            }
            // 切职业 / 取消学习时把游侠的长按状态清掉，避免残留计数在切回来时立刻弹轮盘。
            resetSide5TrapState();
        } else if (side5 == Action.TRAP_DEPLOY) {
            tickRangerTrapSide5(minecraft);
        } else {
            // 不归本模组的职业：排空点击队列，否则它会一直累积、切界面回来时一次性放出来。
            while (ClientKeys.DEATH_OMEN.consumeClick()) {
                // no-op
            }
            resetSide5TrapState();
        }

        if (minecraft.player == null || minecraft.screen != null) {
            shadowHeld = false;
            comboConsumed = false;
            attackEdgeHandled = false;
            useEdgeHandled = false;
            return;
        }

        // 侧键4 状态机的启用条件：三个槽位<b>任一</b>有归属。
        //   - 剑士：恒为 NONE（保护 TachiAddon 太刀纳刀）→ 整段不跑；
        //   - 狂战士承伤流只学了「无惧痛苦」：单按无动作 → 也不跑（不误发任何包）；
        //   - 狂战士血魔流（沸腾 / 猩红冲击波）、刺客潜行流（切换形态）、刺客连击流（影舞 / 影步处决）
        //     → 任一非空就启用，保证「按下 + 松开」的边沿被正确记录。
        boolean side4Owned = s1 != Action.NONE || s2 != Action.NONE || s3 != Action.NONE;
        if (!side4Owned) {
            shadowHeld = false;
            comboConsumed = false;
            attackEdgeHandled = false;
            useEdgeHandled = false;
        }

        boolean down = side4Owned && isHeld(ClientKeys.SHADOW_TOGGLE);
        boolean attackDown = isHeld(minecraft.options.keyAttack);
        boolean useDown = isHeld(minecraft.options.keyUse);

        if (down && !shadowHeld) {
            shadowHeld = true;
            comboConsumed = false;
        } else if (!down && shadowHeld) {
            // 松开且没组合过 → 这一次侧键就是「单按动作」
            if (!comboConsumed) {
                dispatchSide4Release(s1);
            }
            shadowHeld = false;
            comboConsumed = false;
        }

        // 组合键：按住侧键4 期间按左键 → 瞬影杀 / 影舞 / 影步处决。
        // 用「左键按下的边沿」触发一次，不用 InteractionKeyMappingTriggered 来判定
        // （那个事件听不到时组合键就永远不响）。
        //
        // ⚠ 键位与 Epic Fight 原版的「双持匕首 + 侧键 + 左键 = 冲刺攻击」完全重合，
        //   所以瞬影杀要按状态分配归属（0.5.13）：隐身才发瞬影杀请求，非隐身什么都不发、
        //   把这次左键留给 EF 的冲刺攻击。影舞 / 影步处决是连击流技能，不看隐身。
        //   无论归谁，这一次按住侧键都算「组合过」，松开时不再执行单按动作。
        if (shadowHeld && attackDown && !attackEdgeHandled && !comboConsumed) {
            attackEdgeHandled = true;
            comboConsumed = true;
            if (s2 == Action.BLINK_STRIKE) {
                // 潜行流：先查槽位归属，再由 shouldInterceptBlinkCombo 补运行时条件（当前是否隐身）。
                if (shouldInterceptBlinkCombo()) {
                    LOGGER.debug("[client] 侧键4 + 左键：瞬影杀");
                    NetworkHandler.sendToServer(new BlinkStrikePacket());
                } else {
                    LOGGER.debug("[client] 侧键4 + 左键：不是瞬影杀场景，放行给 Epic Fight 的冲刺攻击");
                }
            } else if (s2 == Action.SHADOW_DANCE || s2 == Action.SHADOW_STEP_EXECUTION) {
                // 连击流：影舞 / 影步处决。不传潜行状态（两种形态都与潜行无关）。
                LOGGER.debug("[client] 侧键4 + 左键：{}", s2);
                NetworkHandler.sendToServer(new CastSkillPacket(s2, false));
            } else if (s2 == Action.ARCANE_SWORD_STORM || s2 == Action.SPELLBLADE_JUDGMENT) {
                // 魔法师魔剑士（P2-3）：侧键4 + 左键是剑刃风暴 / 咒剑裁决的主通道。
                // 这两个技能本身就是「挥砍」，所以必须吃掉这次左键——onAttackKey 里同步取消普通攻击，
                // 否则会先按 EF 的普通连招砍一刀、再发技能，看起来像技能没放出来。
                // 武器档（魔剑士：主手刃类 + 副手法术书）、冷却、魔力与双魔纹状态仍由服务端判定。
                LOGGER.debug("[client] 侧键4 + 左键：{}", s2);
                NetworkHandler.sendToServer(new CastSkillPacket(s2, false));
            }
        }
        if (!attackDown) {
            attackEdgeHandled = false;
        }

        // 组合键：按住侧键4 期间按右键 → 极限切割（显形限定）/ 暴食之血（狂战士承伤流）。
        // 右键本身的取消在 onInteractionKey 里做；这里只按「按下边沿」发一次请求，
        // 避免右键按住时原版的重复使用把请求刷成很多次。
        //
        // 与左键共用 comboConsumed：一次按住侧键只消费一次组合键，松开时不再执行单按动作。
        if (shadowHeld && useDown && !useEdgeHandled && !comboConsumed) {
            useEdgeHandled = true;
            comboConsumed = true;
            if (s3 == Action.EXTREME_SLASH) {
                // 与左键同款：先查槽位归属（刺客 + 已学极限切割），再补运行时条件（显形）。
                if (shouldInterceptExtremeCombo()) {
                    LOGGER.debug("[client] 侧键4 + 右键：极限切割");
                    NetworkHandler.sendToServer(new ExtremeSlashPacket());
                } else {
                    LOGGER.debug("[client] 侧键4 + 右键：不是极限切割场景，放行普通交互");
                }
            } else if (s3 == Action.GLUTTONOUS_BLOOD) {
                LOGGER.debug("[client] 侧键4 + 右键：暴食之血");
                NetworkHandler.sendToServer(new CastSkillPacket(s3, false));
            } else if (s3 == Action.BACKSTEP_SHOT) {
                // 游侠 · 后跳射击（P2-2）：后跳 4 格 + 射出 80% 伤害的减速箭。
                // 与暴食之血同一个入口，但游侠没有显形 / 隐身的运行时条件要补——
                // 归属只由路由表（游侠 + 已学后跳射击）决定，取消右键原版交互在 onInteractionKey 里做。
                LOGGER.debug("[client] 侧键4 + 右键：后跳射击");
                NetworkHandler.sendToServer(new CastSkillPacket(Action.BACKSTEP_SHOT, false));
            }
        }
        if (!useDown) {
            useEdgeHandled = false;
        }
    }

    /**
     * 游侠侧键5 的长短按状态机：短按布置、长按开轮盘。
     *
     * <h2>为什么用「物理按下 + tick 计数」而不是按键事件</h2>
     * 键位可能被玩家改到鼠标别的键或键盘上，{@code Screen} / Forge 的按键事件在界面切换、
     * 焦点丢失、另一个模组先消费掉时都可能收不到；而 {@code KeyMapping#getKey()} 加
     * {@link #isHeld} 是直接问窗口系统，只要键还按着就一定读得到。轮盘的「松开」判定也依赖它。
     *
     * <h2>三种结局</h2>
     * <ol>
     *   <li><b>短按</b>（松手时不足 {@link #TRAP_WHEEL_HOLD_TICKS}）：发
     *       {@code RangerTrapPacket(当前选择, deployNow = true)}，布置当前选中的陷阱；</li>
     *   <li><b>长按</b>（达到阈值）：打开 {@link TrapWheelScreen}，<b>不在松开时</b>再发部署包——
     *       轮盘自己负责「改变选择」并关屏；</li>
     *   <li><b>有界面时</b>：只计数不开轮盘（避免在背包 / 聊天里误弹），松开也不发包。</li>
     * </ol>
     *
     * <p>⚠ 队列仍然要排空：长按开轮盘不靠 {@code consumeClick}，但点击事件会一直堆在队列里，
     * 不排空的话关掉轮盘回到游戏时会一次性「补点」很多下，触发一堆无关的键位行为。</p>
     */
    private static void tickRangerTrapSide5(Minecraft minecraft) {
        // 队列里的「点击」不能丢：极快的一次点按可能整段落在两次 tick 采样之间，
        // 物理状态一次都没看到 held，但 consumeClick 会命中。它等价于一次 0 tick 的短按。
        boolean clicked = false;
        while (ClientKeys.DEATH_OMEN.consumeClick()) {
            clicked = true;
        }
        boolean held = isHeld(ClientKeys.DEATH_OMEN);

        if (minecraft.screen != null) {
            // 有界面（背包 / 聊天 / 轮盘自己）时冻结计时：否则「在背包里按住侧键5 很久，
            // 一关背包就立刻弹轮盘」。松手时下面的正常路径会统一收尾。
            if (!held) {
                resetSide5TrapState();
            }
            return;
        }

        if (held) {
            side5HeldTicks++;
            if (!trapWheelOpened
                    && side5HeldTicks >= TRAP_WHEEL_HOLD_TICKS
                    && minecraft.player != null) {
                trapWheelOpened = true;
                LOGGER.debug("[client] 侧键5 长按 {} tick：打开陷阱轮盘", side5HeldTicks);
                minecraft.setScreen(new TrapWheelScreen());
            }
            return;
        }
        if (side5HeldTicks <= 0 && !clicked) {
            // 上一次就已经是「没按」且这次也没有点击：没有松开边沿，什么都不做。
            return;
        }
        // 松开边沿。短按的标准是「没到长按阈值」而不是「少于 5 tick 且没开过轮盘」：
        // 长按阈值那一下已经把 trapWheelOpened 置真，开过轮盘就绝不再补一次部署。
        if (!trapWheelOpened
                && side5HeldTicks < TRAP_WHEEL_HOLD_TICKS) {
            int index = ClientRangerData.getSelectedTrapIndex();
            LOGGER.debug("[client] 侧键5 短按 {} tick：布置陷阱 index={}", side5HeldTicks, index);
            NetworkHandler.sendToServer(new RangerTrapPacket(index, true));
        }
        resetSide5TrapState();
    }

    /** 清空侧键5 的长按计时与「已开过轮盘」标记（登出 / 切职业 / 松开边沿收尾共用）。 */
    private static void resetSide5TrapState() {
        side5HeldTicks = 0;
        trapWheelOpened = false;
    }

    /**
     * 松开侧键4 时的「单按动作」分发。
     *
     * <p>只有三种归属需要在松开时发包：切换影子形态 / 血液沸腾 / 猩红冲击波。
     * 承伤流的 {@link Action#NONE}、连击流的 {@link Action#NONE}（学了影子大师后侧键4 不切形态）
     * 都落到 default，什么都不发。</p>
     */
    private static void dispatchSide4Release(Action action) {
        switch (action) {
            case SHADOW_TOGGLE -> {
                LOGGER.debug("[client] 侧键4 松开：切换影子形态");
                NetworkHandler.sendToServer(new ToggleShadowPacket());
            }
            case BLOOD_BOILING -> {
                // 路由只回答「归谁」；「能不能放」由 shouldCastBloodBoiling 做武器预判（含本地提示）。
                if (shouldCastBloodBoiling()) {
                    LOGGER.debug("[client] 侧键4 松开：血液沸腾");
                    NetworkHandler.sendToServer(new BloodBoilingPacket());
                }
            }
            case CRIMSON_SHOCKWAVE -> {
                LOGGER.debug("[client] 侧键4 松开：猩红冲击波");
                NetworkHandler.sendToServer(new CastSkillPacket(action, false));
            }
            default -> {
                // NONE / 其它槽位的动作不会出现在 SLOT1_SIDE4 上，无需处理
            }
        }
    }

    /**
     * 这一次侧键4 该不该当「血液沸腾」发出去。
     *
     * <p><b>只判职业 + 武器，不判「是否学过 / 冷却」</b>：后两者交给服务端给提示——客户端拦下来会变成
     * 静默无反应（玩家不知道是没学、还是冷却中、还是键位没绑上）。
     * 职业分流仍然在客户端：刺客按侧键4 是影子形态，不该收到狂战士请求。</p>
     *
     * <p><b>武器为什么要预判</b>：不满足时立刻在本地 actionbar 给原因，不必等一个网络往返；
     * 但客户端判定<b>不是</b>权威——服务端 {@code BloodBoilingHandler.cast} 会再判一次（防绕过）。</p>
     */
    private static boolean shouldCastBloodBoiling() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        if (ClientBerserkerData.getOath() != BloodOath.BERSERKER) {
            return false;
        }
        if (!BerserkerArms.allowsBloodBoiling(minecraft.player, false)) {
            // debug 里留一行：真机上「按了有提示但不放」时能立刻分清是本地预判还是服务端拒绝
            LOGGER.debug("[client] 血液沸腾武器判定不通过（本地预判），本次不发包");
            minecraft.player.displayClientMessage(
                    Component.translatable("isekai.message.blood_boiling_weapon"), true);
            return false;
        }
        return true;
    }

    /**
     * 这一次「侧键4 + 左键」该不该由我们接管（取消攻击 + 请求瞬影杀）。
     *
     * <p>判定放在 {@link AssassinRules#blinkComboAction} 里（纯函数、selfCheck 钉住），
     * 这里只负责收集三个输入：<b>刺客职业</b>（血誓缓存）、<b>学过瞬影杀</b>（技能树缓存）、
     * <b>当前隐身</b>（刺客隐身）。槽位归属本身在 {@link KeySlotRouter}（同样是纯函数），
     * 这里只补路由表看不到的运行时状态（隐身）。</p>
     *
     * <p>只使用服务端同步的刺客状态，普通药水不改变按键路由。</p>
     */
    private static boolean shouldInterceptBlinkCombo() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        boolean assassin = ClientBerserkerData.getOath() == BloodOath.ASSASSIN;
        boolean learned = ClientSkillTreeData.has(SkillNode.BLINK_STRIKE);
        boolean invisible = AssassinRender.isLocalPlayerStealthed();
        return AssassinRules.blinkComboAction(assassin, learned, invisible)
                == AssassinRules.BlinkComboAction.INTERCEPT;
    }

    /**
     * 这一次「侧键4 + 右键」该不该由极限切割接管（取消右键 + 请求施放）。
     *
     * <p>三个输入与瞬影杀同源：<b>刺客职业</b>、<b>学过极限切割</b>、<b>当前显形</b>。
     * 判定在 {@link AssassinRules#extremeSlashComboAction}（纯函数、selfCheck 钉住）；
     * 这里只负责收集客户端事实。</p>
     *
     * <p>刺客隐身中/ 没学 / 非刺客一律放行：右键仍然是开箱、喂食、交易。</p>
     */
    private static boolean shouldInterceptExtremeCombo() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        boolean assassin = ClientBerserkerData.getOath() == BloodOath.ASSASSIN;
        boolean learned = ClientSkillTreeData.has(SkillNode.EXTREME_SLASH);
        boolean invisible = AssassinRender.isLocalPlayerStealthed();
        return AssassinRules.extremeSlashComboAction(assassin, learned, invisible)
                == AssassinRules.ExtremeSlashComboAction.INTERCEPT;
    }

    /**
     * 读一个键位当前的物理状态。
     *
     * <p>为什么不直接用 {@code KeyMapping#isDown()}：鼠标键的 {@code isDown} 由原版输入层维护，
     * 只在特定路径下才会被置位；而 {@code GLFW.glfwGetMouseButton} 直接问窗口系统，
     * 组合键依赖它才稳（玩家把键位改到别的鼠标键时也照样有效）。键盘键仍走 {@code InputConstants}。</p>
     *
     * <p>包内可见（而不是 private）：{@link TrapWheelScreen} 松开侧键5 的判定必须与这里同一口径，
     * 两处各写一套 GLFW 判定迟早会分叉（一处按鼠标键、一处按键盘键那种）。</p>
     */
    static boolean isHeld(net.minecraft.client.KeyMapping mapping) {
        Minecraft minecraft = Minecraft.getInstance();
        com.mojang.blaze3d.platform.InputConstants.Key key = mapping.getKey();
        long window = minecraft.getWindow().getWindow();
        if (key.getType() == com.mojang.blaze3d.platform.InputConstants.Type.MOUSE) {
            return org.lwjgl.glfw.GLFW.glfwGetMouseButton(window, key.getValue())
                    == org.lwjgl.glfw.GLFW.GLFW_PRESS;
        }
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(window, key.getValue());
    }

    /**
     * 左键：侧键4 按着、且<b>确实是本模组要接管的场景</b>时，取消这次普通攻击。
     *
     * <p>只负责「取消」，不负责「触发」——触发在 {@link #onClientTick} 里按物理状态做一次边沿判断。
     * 这样即使这个事件被别的模组先取消/吞掉，技能也照样能放出来（只是会多砍一刀）。</p>
     *
     * <ul>
     *   <li>{@link Action#SHADOW_DANCE} / {@link Action#SHADOW_STEP_EXECUTION}（连击流）：
     *       这一次左键归技能，取消普通攻击；</li>
     *   <li>{@link Action#ARCANE_SWORD_STORM} / {@link Action#SPELLBLADE_JUDGMENT}（魔剑士，P2-3）：
     *       同样是「左键即技能本体」的挥砍，取消普通攻击；</li>
     *   <li>{@link Action#BLINK_STRIKE}（潜行流）：只有「隐身」时才拦，其余放行给 EF 冲刺攻击；</li>
     *   <li>其它：一律放行。</li>
     * </ul>
     *
     * <p>⚠ 非瞬影杀场景（非隐身 / 没学节点 / 非刺客）<b>必须放行</b>：那是 Epic Fight 的
     * 「双持匕首 + 侧键 + 左键」冲刺攻击，抢它等于让刺客没有冲刺攻击可用（0.5.13 修）。</p>
     */
    @SubscribeEvent
    public static void onAttackKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || event.isCanceled()) {
            return;
        }
        if (!shadowHeld || comboConsumed) {
            return;
        }
        Action slot = KeySlotRouter.route(Slot.SLOT2_SIDE4_LEFT,
                ClientBerserkerData.getOath(), ClientSkillTreeData.learned());
        if (slot == Action.SHADOW_DANCE || slot == Action.SHADOW_STEP_EXECUTION) {
            // 连击流：影舞 / 影步处决不看隐身，只要按住侧键4 就吃掉这次左键
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (slot == Action.ARCANE_SWORD_STORM || slot == Action.SPELLBLADE_JUDGMENT) {
            // 魔剑士（P2-3）：剑刃风暴 / 咒剑裁决本身就是挥砍，按住侧键4 时这一下左键归技能。
            // 与影舞同一条纪律：路由只查「魔法师 + 已学对应终端」，运行时条件（魔力 / 双魔纹 /
            // 定位锚点）全在服务端判；这里只负责别让同一下左键先砍出一刀普通攻击。
            event.setCanceled(true);
            event.setSwingHand(false);
            return;
        }
        if (slot != Action.BLINK_STRIKE) {
            return;
        }
        // 槽位归属先过路由表（刺客 + 已学瞬影杀），再补运行时条件（隐身）。
        // 两道都过才取消攻击；任一不过都放行给 Epic Fight 的冲刺攻击。
        if (!shouldInterceptBlinkCombo()) {
            return;   // 让 EF 的冲刺攻击正常走
        }
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    /**
     * 右键：极少数场景下在客户端直接接管 / 取消。
     *
     * <h2>冒险者凭证</h2>
     * 装了 Epic Fight 之后，{@code Item#use} 可能根本不被调用：EF 在
     * {@code PlayerInteractEvent.RightClickItem} 上会取消物品使用（源码
     * {@code PlayerEvents#rightClickItemServerEvent}：动作中 {@code !canUseItem()} 直接取消，
     * 或者它自己的 {@code SERVER_ITEM_USE_EVENT} 被监听者取消）。一旦取消，服务端不会执行
     * {@code use}，也就不会发 {@code OpenOathScreenPacket}——表现就是「冒险者凭证拿在手上，右键毫无反应」。
     * 冒险者凭证只是打开一个纯客户端界面、不参与战斗，所以这里在按键阶段直接接管。
     *
     * <h2>战斗技的右键取消</h2>
     * <ul>
     *   <li>{@link Action#GLUTTONOUS_BLOOD}（狂战士承伤流）：按住侧键4 + 右键即归技能，
     *       取消这次交互，避免同一个右键又去开箱子 / 喂宠物 / 放方块；</li>
     *   <li>{@link Action#EXTREME_SLASH}（刺客潜行流）：仅在显形时取消；</li>
     * </ul>
     */
    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null) {
            return;
        }
        // 右键槽位一次查齐：后面三个分支都用同一个结果，避免同一 tick 里两次查表的口径漂移。
        Action rightSlot = KeySlotRouter.route(Slot.SLOT3_SIDE4_RIGHT,
                ClientBerserkerData.getOath(), ClientSkillTreeData.learned());

        // 暴食之血：按住侧键4 + 右键。先取消这次右键，真正的施放请求在 onClientTick 里按边沿发一次。
        if (shadowHeld && rightSlot == Action.GLUTTONOUS_BLOOD) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        // 后跳射击（游侠通用树）：按住侧键4 + 右键归技能，同样先取消这次右键的
        // 使用物品 / 交互语义，真正的施放在 onClientTick 的按下边沿发一次。
        // 与极限切割同一个坑：不取消的话同一个右键会又开后跳又开箱子 / 喂宠物。
        if (shadowHeld && rightSlot == Action.BACKSTEP_SHOT) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        // 极限切割：侧键4 按住 + 右键。先把这次右键取消，避免同一下同时打开村民交易 /
        // 给宠物喂食 / 放方块；真正的施放请求在 onClientTick 里按「右键按下边沿」发一次。
        // 只有「刺客 + 学过极限切割 + 显形」才拦，其余一律放行（右键保持原版语义）。
        // 职业/已学由路由表判，显形由 shouldInterceptExtremeCombo 补——与 onClientTick 同一套判定。
        if (shadowHeld && rightSlot == Action.EXTREME_SLASH && shouldInterceptExtremeCombo()) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        boolean holdingLedger = minecraft.player.getMainHandItem().getItem() instanceof ItemIsekaiLedger
                || minecraft.player.getOffhandItem().getItem() instanceof ItemIsekaiLedger;
        if (!holdingLedger) {
            return;
        }
        AdventurerCredentialScreen.open(minecraft.player.isShiftKeyDown() ? AdventurerCredentialScreen.TAB_PROFESSION : AdventurerCredentialScreen.TAB_PROFILE);
        event.setSwingHand(true);
        event.setCanceled(true);
    }
    @SubscribeEvent public static void walletInventory(net.minecraftforge.client.event.ScreenEvent.Render.Post e){WalletView.inventory(e);}
    @SubscribeEvent
    public static void beastSleepHud(net.minecraftforge.client.event.RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || ClientBerserkerData.getOath() != BloodOath.RANGER
                || !ClientSkillTreeData.has(SkillNode.BEAST_PACT) || !ClientRangerData.isBeastSleeping()) return;
        event.getGuiGraphics().drawString(mc.font, Component.translatable("isekai.hud.beast_sleep",
                ClientRangerData.getBeastSleepSeconds()), 8, event.getWindow().getGuiScaledHeight() - 58, 0xC5ACFF);
    }

    @SubscribeEvent public static void walletHud(net.minecraftforge.client.event.RenderGuiEvent.Post e){WalletView.hud(e);}
}
