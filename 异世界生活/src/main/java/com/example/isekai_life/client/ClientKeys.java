package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/**
 * 刺客「影子形态」的键位：鼠标侧键。
 *
 * <h2>为什么从「潜行自动隐身」改成侧键</h2>
 * 潜行同时承担潜行、移速加成和隐身三件事，会和整合包里别的东西打架：
 * 蹲着走位时无意中进入隐身、蹲着右键任何实体都被当成处决、潜行姿态又把处决动画的姿态带歪。
 * 拆成「侧键开关」之后，隐身和处决都变成明确动作。
 *
 * <h2>键位选择</h2>
 * {@link GLFW#GLFW_MOUSE_BUTTON_4}（鼠标拇指侧键，通常靠近掌心那一颗）：原版不占它，
 * 玩家在「按键设置」里也能改。
 *
 * <p>⚠ 别以为「Epic Fight 没占侧键」：<b>双持匕首时任意侧键 + 左键 = 冲刺攻击</b>，
 * 与本模组的「侧键4 + 左键」直接撞车。归属按状态分配——
 * 非隐身放行给冲刺攻击，隐身才走瞬影杀（0.5.13，见
 * {@code ClientForgeEvents#shouldInterceptBlinkCombo} 与 {@code AssassinRules.blinkComboAction}）。</p>
 *
 * <h2>P0-2：本类只管「物理键位」，不管「归谁」</h2>
 * <p>5 个槽位（侧键4 单击 / 侧键4 + 左键 / 侧键4 + 右键 / 侧键5 / V）的动作归属
 * 全部收敛到 {@link com.example.isekai_life.skill.KeySlotRouter}——那是纯函数表，
 * 能被 {@code selfCheck} 逐条钉住，事件层只负责「读物理输入 + 查表 + 发包」。</p>
 *
 * <p><b>无 G 键</b>：狂战士的「血液沸腾」原本绑 G 键，0.5.33 因 G 被整合包别的模组占用而改到侧键4。
 * P0-2 复查确认本类与 {@code ClientForgeEvents} 都<b>不再出现 G 键的键码常量</b>
 * （{@code P0FoundationChecks} 里有源码扫描哨兵，谁再绑回去会立刻红）。</p>
 *
 * <p>{@link #SHADOW_TOGGLE} 与 {@link #BLOOD_BOILING} 绑在同一个物理键是<b>刻意</b>的：
 * 两个流派互斥（血誓只能刻一个），同键不会同时想要两种动作；分流由路由表按血誓做。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientKeys {

    /** 键位分类（lang 里要有 key.categories.isekai_life）。 */
    public static final String CATEGORY = "key.categories.isekai_life";

    /** 切换影子形态（默认鼠标第 4 键 = 拇指侧键）。 */
    public static final KeyMapping SHADOW_TOGGLE = new KeyMapping(
            "key.isekai_life.shadow_toggle",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_4,
            CATEGORY);

    /**
     * 暗影斗篷（默认 V）。
     *
     * <p>0.5.8 起 V 从「瞬影杀备用键」改成暗影斗篷的入口：瞬影杀是进攻技能，绑在
     * 「侧键4 + 左键」上更顺手；V 留给脱身/清状态这类需要独立按键的动作。
     * 不选 R 是因为 Epic Fight 默认用 R 切换战斗模式。</p>
     */
    public static final KeyMapping SHADOW_CLOAK = new KeyMapping(
            "key.isekai_life.shadow_cloak",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            CATEGORY);

    /**
     * 死兆（默认鼠标第 5 键 = 拇指侧键里的另一颗）。
     *
     * <p>为什么不用中键：原版「选取方块」默认就绑在 {@code GLFW_MOUSE_BUTTON_3}（中键），
     * 抢中键会让玩家建东西时误标记。第 5 键在原版与 Epic Fight 里都没有默认绑定。</p>
     */
    public static final KeyMapping DEATH_OMEN = new KeyMapping(
            "key.isekai_life.death_omen",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_5,
            CATEGORY);

    /**
     * 血液沸腾（默认鼠标第 4 键 = 拇指侧键）。
     *
     * <p><b>0.5.33 从 G 改到侧键4</b>：G 在整合包里已经被别的模组占着，按下会同时触发两件事
     * （用户实测报的冲突）。侧键4 是狂战士这边空着的。</p>
     *
     * <p>与刺客的「影子形态切换」同键，但两者<b>按职业分流</b>：刺客的影子切换状态机只在
     * {@code BloodOath.ASSASSIN} 下运行（见 {@code ClientForgeEvents#onClientTick}），
     * 狂战士按侧键4 只走这里的沸腾分支，不会顺手切换影子形态。</p>
     *
     * <p>为什么不与血之狂宴共用 V：两个都是狂战士的主动技能，共用键会出现
     * 「按一次施放哪个」的歧义（狂宴是 10 秒领域、沸腾是 30 秒增益，性质不同，不该混）。</p>
     */
    public static final KeyMapping BLOOD_BOILING = new KeyMapping(
            "key.isekai_life.blood_boiling",
            InputConstants.Type.MOUSE,
            GLFW.GLFW_MOUSE_BUTTON_4,
            CATEGORY);

    /**
     * 打开兽栏（P3-1，默认 B）。
     *
     * <p>只在「游侠 + 已学野兽契约」时响应（见 {@code ClientForgeEvents#onClientTick}）；
     * 其它职业按下去什么都不发生，点击队列照样排空，避免切职业后一按就弹界面。</p>
     *
     * <p>键位选择：B 在整合包里没被占用（G 早被别的模组占走，见 {@link #BLOOD_BOILING} 的注释）；
     * B 与「背包」的 E 相邻但不冲突，游侠按起来顺手，玩家也能在按键设置里改。</p>
     *
     * <p>⚠ 本类<b>不出现任何 G 键常量</b>：{@code P0FoundationChecks} 有源码扫描哨兵，
     * 谁再把动作绑回 G 键会立刻红。</p>
     */
    public static final KeyMapping OPEN_BEAST_STABLE = new KeyMapping(
            "key.isekai_life.beast_stable",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_B,
            CATEGORY);

    private ClientKeys() {
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(SHADOW_TOGGLE);
        event.register(SHADOW_CLOAK);
        event.register(DEATH_OMEN);
        event.register(BLOOD_BOILING);
        event.register(OPEN_BEAST_STABLE);
    }
}
