package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.example.isekai_life.compat.BerserkerArms;
import com.example.isekai_life.item.ItemIsekaiLedger;
import com.example.isekai_life.network.BlinkStrikePacket;
import com.example.isekai_life.network.BloodBoilingPacket;
import com.example.isekai_life.network.BloodFeastPacket;
import com.example.isekai_life.network.DeathOmenPacket;
import com.example.isekai_life.network.ExtremeSlashPacket;
import com.example.isekai_life.network.NetworkHandler;
import com.example.isekai_life.network.ShadowCloakPacket;
import com.example.isekai_life.network.ToggleShadowPacket;
import com.example.isekai_life.oath.BloodOath;
import com.example.isekai_life.skill.AssassinRules;
import com.example.isekai_life.skill.KeySlotRouter;
import com.example.isekai_life.skill.KeySlotRouter.Action;
import com.example.isekai_life.skill.KeySlotRouter.Slot;
import com.example.isekai_life.skill.SkillNode;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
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
 * 客户端 FORGE 总线：断线时清缓存 + 鼠标侧键切影子形态。
 *
 * <p>不清缓存的话，从存档 A 退出、进存档 B，会看到 A 的暗红条在 B 里闪一下——典型的「看着像
 * 数据串了」的体感 bug。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientForgeEvents {

    private static final Logger LOGGER = LoggerFactory.getLogger("isekai_life/client");

    /** 侧键4 是否按着（物理状态轮询；组合键需要区分「按下 / 松开」）。 */
    private static boolean shadowHeld;

    /** 本次按住侧键4 期间是否已触发过瞬影杀（触发过，松开时就不再切换形态）。 */
    private static boolean comboConsumed;

    /** 左键按下的边沿是否已处理（避免按住左键每 tick 重复发瞬影杀）。 */
    private static boolean attackEdgeHandled;

    /** 右键按下的边沿是否已处理（侧键4 + 右键 的极限切割同样只认按下那一刻）。 */
    private static boolean useEdgeHandled;

    private ClientForgeEvents() {
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientBerserkerData.reset();
        ClientSkillTreeData.reset();
        ClientProfessionData.reset();
        // 极限切割的招架窗口是本地 tick：不清的话换存档后 1.5 秒内的右键会被旧的窗口吃掉
        ClientExtremeSlashWindow.reset();
    }

    /**
     * 鼠标侧键4：按下/松开的组合键状态机。
     *
     * <h2>为什么要延迟到「松开」才切换影子形态</h2>
     * 瞬影杀的触发方式是「侧键4 + 左键」。如果按下侧键的瞬间就发切换包，玩家本来想瞬影杀，
     * 却会先被踢出影子状态——那样每次施放都等于自破隐身。所以改成：
     * <ul>
     *   <li>按下侧键4：只登记，<b>不发包</b>（影子状态不动）；</li>
     *   <li>按住期间按左键：发瞬影杀包，并标记「这次按住已消费」，然后松开侧键4 时不再切换形态；</li>
     *   <li>没按左键就松开：才发一次影子形态切换。</li>
     * </ul>
     *
     * <p>用 {@link net.minecraft.client.KeyMapping#isDown()} 轮询物理状态（而不是 {@code consumeClick}
     * 的一次性队列），因为组合键需要知道「键还按着」；同时把点击队列清空，避免它继续累积。</p>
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

        // 清掉点击队列：切换改由「松开」时发送，否则按下就会离开影子状态。
        // 侧键4 绑了两个 KeyMapping（SHADOW_TOGGLE / BLOOD_BOILING），两个队列都要排空，
        // 否则没排空的那个会一直累积，切界面回来时一次性放出来。
        while (ClientKeys.SHADOW_TOGGLE.consumeClick()) {
            // no-op：由下面的按下/松开状态机决定
        }
        // V（暗影斗篷 / 血之狂宴）：归属交给 KeySlotRouter，事件层只负责发包。
        // 两个流派不会同时存在（血誓只能刻一个），V 对各自都是空着的。
        while (ClientKeys.SHADOW_CLOAK.consumeClick()) {
            Action action = KeySlotRouter.route(Slot.SLOT5_V, oath, learned);
            if (action == Action.BLOOD_FEAST) {
                LOGGER.debug("[client] 血之狂宴键位触发，发送施放请求");
                NetworkHandler.sendToServer(new BloodFeastPacket());
            } else if (action == Action.SHADOW_CLOAK) {
                LOGGER.debug("[client] 暗影斗篷键位触发，发送施放请求");
                NetworkHandler.sendToServer(new ShadowCloakPacket());
            } else {
                LOGGER.debug("[client] V 键不属于当前流派，放行");
            }
        }
        // 侧键5（死兆）：归属交给路由表——只有「刺客 + 已学死兆」才发标记请求。
        while (ClientKeys.DEATH_OMEN.consumeClick()) {
            if (KeySlotRouter.route(Slot.SLOT4_SIDE5, oath, learned) == Action.DEATH_OMEN) {
                LOGGER.debug("[client] 死兆键位触发，发送标记请求");
                NetworkHandler.sendToServer(new DeathOmenPacket());
            }
        }
        // 侧键4（血液沸腾）：狂战士专属。0.5.33 从 G 改过来——G 被整合包别的模组占了。
        // 与刺客的侧键4 同键：归属由路由表判（狂战士 → BLOOD_BOILING），刺客按侧键4 不会误放沸腾。
        // 路由只回答「归谁」；「能不能放」仍由 shouldCastBloodBoiling 做武器预判（含本地提示）。
        while (ClientKeys.BLOOD_BOILING.consumeClick()) {
            if (KeySlotRouter.route(Slot.SLOT1_SIDE4, oath, learned) == Action.BLOOD_BOILING
                    && shouldCastBloodBoiling()) {
                LOGGER.debug("[client] 血液沸腾键位触发，发送施放请求");
                NetworkHandler.sendToServer(new BloodBoilingPacket());
            }
        }

        if (minecraft.player == null || minecraft.screen != null) {
            shadowHeld = false;
            comboConsumed = false;
            attackEdgeHandled = false;
            useEdgeHandled = false;
            return;
        }

        // 0.5.33：血液沸腾也绑在侧键4 上，所以刺客这套「侧键4 状态机」只在侧键4 归刺客时跑。
        // P0-2 起归属不再由 `oath == ASSASSIN` 硬判，而是查 KeySlotRouter——
        // 剑士的 SLOT1_SIDE4 恒为 NONE（保护 TachiAddon 太刀纳刀），狂战士是 BLOOD_BOILING，
        // 只有刺客才是 SHADOW_TOGGLE。不限定的话，狂战士按下再松开侧键4 会多发一个
        // ToggleShadowPacket（服务端会静默拒绝，但客户端这层本来就不该发）；
        // 组合键的边沿标记也会被无谓地翻动。
        boolean side4Owned = KeySlotRouter.route(Slot.SLOT1_SIDE4, oath, learned)
                == Action.SHADOW_TOGGLE;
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
            // 松开且没组合过瞬影杀 → 这一次侧键就是「切换影子形态」
            if (!comboConsumed) {
                LOGGER.debug("[client] 侧键4 松开，发送影子形态切换请求");
                NetworkHandler.sendToServer(new ToggleShadowPacket());
            }
            shadowHeld = false;
            comboConsumed = false;
        }

        // 组合键：按住侧键4 期间按左键 → 瞬影杀。用「左键按下的边沿」触发一次，
        // 不用 InteractionKeyMappingTriggered 事件来判定（那个事件听不到时组合键就永远不响）。
        //
        // ⚠ 键位与 Epic Fight 原版的「双持匕首 + 侧键 + 左键 = 冲刺攻击」完全重合，
        //   所以这里要按状态分配归属（0.5.13）：隐身才发瞬影杀请求，非隐身什么都不发、
        //   把这次左键留给 EF 的冲刺攻击。无论归谁，这一次按住侧键都算「组合过」，
        //   松开时不再切换影子形态——否则每次冲刺攻击都会顺手开/关一次形态。
        if (shadowHeld && attackDown && !attackEdgeHandled && !comboConsumed) {
            attackEdgeHandled = true;
            comboConsumed = true;
            // 槽位归属先查路由表，再由 shouldInterceptBlinkCombo 补运行时条件（当前是否隐身）。
            // ⚠ comboConsumed 必须在路由判定之前置位：即使这次左键不归我们（没学 / 非隐身），
            //   这一次按住也只算「组合过」，松开侧键4 不再切换形态——这是 0.5.13 定下的手感。
            boolean blinkSlot = KeySlotRouter.route(Slot.SLOT2_SIDE4_LEFT, oath, learned)
                    == Action.BLINK_STRIKE;
            if (blinkSlot && shouldInterceptBlinkCombo()) {
                LOGGER.debug("[client] 侧键4 + 左键：瞬影杀");
                NetworkHandler.sendToServer(new BlinkStrikePacket());
            } else {
                LOGGER.debug("[client] 侧键4 + 左键：不是瞬影杀场景，放行给 Epic Fight 的冲刺攻击");
            }
        }
        if (!attackDown) {
            attackEdgeHandled = false;
        }

        // 组合键：按住侧键4 期间按右键 → 极限切割（显形限定）。
        // 右键本身的取消在 onInteractionKey 里做；这里只按「按下边沿」发一次请求，
        // 避免右键按住时原版的重复使用把请求刷成很多次。
        //
        // 与左键共用 comboConsumed：一次按住侧键只消费一次组合键，松开时不再切换影子形态。
        if (shadowHeld && useDown && !useEdgeHandled && !comboConsumed) {
            useEdgeHandled = true;
            comboConsumed = true;
            // 与左键同款：先查槽位归属（刺客 + 已学极限切割），再补运行时条件（显形）。
            if (KeySlotRouter.route(Slot.SLOT3_SIDE4_RIGHT, oath, learned) == Action.EXTREME_SLASH
                    && shouldInterceptExtremeCombo()) {
                LOGGER.debug("[client] 侧键4 + 右键：极限切割");
                NetworkHandler.sendToServer(new ExtremeSlashPacket());
            } else {
                LOGGER.debug("[client] 侧键4 + 右键：不是极限切割场景，放行普通交互");
            }
        }
        // 极限切割的招架输入（0.5.28）：服务端确认处决动画开始后，窗口内再按一次右键 = 招架。
        //
        // 为什么不用「格挡姿态」：处决动画是 EF 的 AttackAnimation，状态里 INACTION=true，
        // 玩家按不出格挡，完美格挡组的事件也就不会来（真机日志两次处决全 HALF、零招架信号）。
        // 所以这里直接读右键的物理边沿，把这次按键转成招架请求；0.4 / 0.7 秒的分档由服务端按游戏刻判。
        //
        // 条件里带 !shadowHeld：按住侧键4 的那一下已经在上面走「组合键」分支发过包了，
        // 这里只管「没按侧键、单纯再按右键」的招架输入。
        if (ClientExtremeSlashWindow.isOpen() && useDown && !useEdgeHandled && !shadowHeld) {
            useEdgeHandled = true;
            LOGGER.debug("[client] 极限切割窗口内右键：发送招架请求");
            NetworkHandler.sendToServer(new ExtremeSlashPacket());
        }
        if (!useDown) {
            useEdgeHandled = false;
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
     * <b>当前隐身</b>（隐身效果）。槽位归属本身在 {@link KeySlotRouter}（同样是纯函数），
     * 这里只补路由表看不到的运行时状态（隐身）。</p>
     *
     * <p>为什么用「隐身效果」当客户端判据：服务端的 {@code isStealthActive}
     * （常驻影子形态 / 暗影天性那一次 / 暗影斗篷）最终都是同一个 {@code applyInvisibility}，
     * 所以「身上有隐身效果」就是它的共同输出，不需要再开一条同步通道。</p>
     *
     * <p>⚠ 已知边界：别的来源给的隐身（例如隐身药水）也会让这里判成「该拦」，
     * 服务端随后会用真实的 {@code isStealthActive} 拒绝并静默，表现为那一次左键被吃掉。
     * 刺客喝隐身药水按组合键才会碰到，属于可接受范围。</p>
     */
    private static boolean shouldInterceptBlinkCombo() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        boolean assassin = ClientBerserkerData.getOath() == BloodOath.ASSASSIN;
        boolean learned = ClientSkillTreeData.has(SkillNode.BLINK_STRIKE);
        boolean invisible = minecraft.player.hasEffect(MobEffects.INVISIBILITY);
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
     * <p>非显形（身上有隐身效果）/ 没学 / 非刺客一律放行：右键仍然是开箱、喂食、交易。</p>
     */
    private static boolean shouldInterceptExtremeCombo() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null) {
            return false;
        }
        boolean assassin = ClientBerserkerData.getOath() == BloodOath.ASSASSIN;
        boolean learned = ClientSkillTreeData.has(SkillNode.EXTREME_SLASH);
        boolean invisible = minecraft.player.hasEffect(MobEffects.INVISIBILITY);
        return AssassinRules.extremeSlashComboAction(assassin, learned, invisible)
                == AssassinRules.ExtremeSlashComboAction.INTERCEPT;
    }

    /**
     * 读一个键位当前的物理状态。
     *
     * <p>为什么不直接用 {@code KeyMapping#isDown()}：鼠标键的 {@code isDown} 由原版输入层维护，
     * 只在特定路径下才会被置位；而 {@code GLFW.glfwGetMouseButton} 直接问窗口系统，
     * 组合键依赖它才稳（玩家把键位改到别的鼠标键时也照样有效）。键盘键仍走 {@code InputConstants}。</p>
     */
    private static boolean isHeld(net.minecraft.client.KeyMapping mapping) {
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
     * 左键：侧键4 按着、且<b>确实是瞬影杀场景</b>时，取消这次普通攻击。
     *
     * <p>只负责「取消」，不负责「触发瞬影杀」——触发在 {@link #onClientTick} 里按物理状态做一次边沿判断。
     * 这样即使这个事件被别的模组先取消/吞掉，技能也照样能放出来（只是会多砍一刀）。</p>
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
        // 槽位归属先过路由表（刺客 + 已学瞬影杀），再补运行时条件（隐身）。
        // 两道都过才取消攻击；任一不过都放行给 Epic Fight 的冲刺攻击。
        if (KeySlotRouter.route(Slot.SLOT2_SIDE4_LEFT, ClientBerserkerData.getOath(),
                ClientSkillTreeData.learned()) != Action.BLINK_STRIKE) {
            return;
        }
        if (!shouldInterceptBlinkCombo()) {
            return;   // 让 EF 的冲刺攻击正常走
        }
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    /**
     * 异世界手账：右键在客户端直接开界面，不等服务端发包。
     *
     * <h2>为什么绕开原版「使用物品」这条路</h2>
     * 装了 Epic Fight 之后，{@code Item#use} 可能根本不被调用：EF 在
     * {@code PlayerInteractEvent.RightClickItem} 上会取消物品使用（源码
     * {@code PlayerEvents#rightClickItemServerEvent}：动作中 {@code !canUseItem()} 直接取消，
     * 或者它自己的 {@code SERVER_ITEM_USE_EVENT} 被监听者取消）。一旦取消，服务端不会执行
     * {@code use}，也就不会发 {@code OpenOathScreenPacket}——表现就是「手账拿在手上，右键毫无反应」。
     *
     * <p>手账只是打开一个纯客户端界面、不参与战斗，所以这里在按键阶段直接接管：
     * 打开界面后取消这次交互，避免同一个右键再走一遍物品使用（那样会双开）。</p>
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
        // 极限切割的招架窗口内：这一下右键要留给招架（onClientTick 读物理边沿发请求），
        // 先取消它的「使用物品 / 交互」语义，免得同一个右键又去开箱子、喂宠物、放方块。
        // 放在组合键判断之前：按住侧键4 的情况上面已由组合键分支接管，这里兜住「只按右键」的招架输入。
        if (ClientExtremeSlashWindow.isOpen()) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        // 极限切割：侧键4 按住 + 右键。先把这次右键取消，避免同一下同时打开村民交易 /
        // 给宠物喂食 / 放方块；真正的施放请求在 onClientTick 里按「右键按下边沿」发一次。
        // 只有「刺客 + 学过极限切割 + 显形」才拦，其余一律放行（右键保持原版语义）。
        // 职业/已学由路由表判，显形由 shouldInterceptExtremeCombo 补——与 onClientTick 同一套判定。
        boolean extremeSlot = KeySlotRouter.route(Slot.SLOT3_SIDE4_RIGHT,
                ClientBerserkerData.getOath(), ClientSkillTreeData.learned()) == Action.EXTREME_SLASH;
        if (shadowHeld && extremeSlot && shouldInterceptExtremeCombo()) {
            event.setSwingHand(false);
            event.setCanceled(true);
            return;
        }
        boolean holdingLedger = minecraft.player.getMainHandItem().getItem() instanceof ItemIsekaiLedger
                || minecraft.player.getOffhandItem().getItem() instanceof ItemIsekaiLedger;
        if (!holdingLedger) {
            return;
        }
        minecraft.setScreen(new BloodOathScreen());
        event.setSwingHand(true);
        event.setCanceled(true);
        LOGGER.debug("[client] 手账：客户端直接打开血誓界面");
    }
}
