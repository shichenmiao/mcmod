package com.hm.tachiaddon.gameasset;

import com.hm.tachiaddon.Tachiaddon;
import com.hm.tachiaddon.compat.TachiInputHandler;
import com.p1nero.invincible.api.skill.ComboNode;
import com.p1nero.invincible.conditions.JumpCondition;
import com.p1nero.invincible.conditions.SprintingCondition;
import com.p1nero.invincible.skill.ComboBasicAttack;
import net.corruptdog.cdm.gameasset.CorruptAnimations;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLLoadCompleteEvent;
import yesman.epicfight.api.forgeevent.SkillBuildEvent;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.skill.Skill;

import java.util.List;

/**
 * 武器固有技：无坚不摧（Invincible）连招树。
 *
 * <p>整棵树只负责「哪一次输入 → 播哪段动画」，伤害与判定都写在动画资源里
 * （连招树内部就是 {@code playAnimationSynchronized}）。按键沿用 Epic Fight 的原生习惯：</p>
 *
 * <pre>
 * 左键 短按            → 普攻连招 auto1 → auto2 → auto3 → auto4 → auto1 …
 *                         冲刺中左键 → 冲刺斩；空中左键 → 空中斩（与 S_TACHI 原生连招一致）
 * 左键 按住(≥0.15 秒)   → 原版固有技 LETHAL_SLICING（走 Epic Fight 原生长按通道）
 * 侧键(KEY_4)          → 纳刀待机（SHEATH_IDLE，循环）；纳刀状态再按一次 → 收回站姿
 * 纳刀下左键           → 拔刀斩（BATTOJUTSU，前冲 4 格，位移由动画 Root 轨迹驱动）
 * </pre>
 *
 * <p><b>为什么普攻必须自己绑</b>：{@code ComboBasicAttack} 会在 {@code onSkillCastEvent} 里取消
 * {@code BASIC_ATTACK} 类别的技能施放（它假定攻击全部由连招树接管）。树里没有 KEY_1 时，
 * 战斗模式（Epic Fight 模式）下左键毫无反应——这就是「史诗战斗模式下攻击动画丢失」的根因。</p>
 *
 * <p><b>为什么长按固有技不走 KEY_1 的条件节点</b>：本整合包装了 Nightfall，它的
 * {@code MixinInputManager} 覆写了无坚不摧的输入层，并在发包前做
 * {@code if (!requiresCharge && pressedTime > 20) pressedTime = 1}。
 * 也就是说「按住不放」的时长会被改写成 1，任何基于 PressedTimeCondition 的长按判定永远不成立。
 * 所以长按改走 Epic Fight 自己的 {@code sendCastRequest} 通道（见 {@link TachiComboAttack#gatherArguments}），
 * 用 {@code KEY_3_4} 这个输入层不会发送的占位类型把请求精确路由到固有技节点。</p>
 *
 * <p><b>为什么 resetTime 要设成 MAX</b>：{@code ComboBasicAttack.updateContainer} 会在
 * {@code tickSinceLastAction > resetTime} 时把 {@code currentLogicNode} 重置回 root。
 * 默认值只有几十 tick，于是纳刀站一会儿再点左键，服务端节点已经回到 root，
 * {@code root.getNext(KEY_1)} 为空 → 拔刀斩永远放不出来。设成 MAX 后纳刀状态可以一直保持。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class TachiComboSkill {
    public static Skill TACHI_COMBO;

    /** 左键：普攻四连 */
    private static ComboNode auto1;
    private static ComboNode auto2;
    private static ComboNode auto3;
    private static ComboNode auto4;
    /** 左键：冲刺斩 / 空中斩 */
    private static ComboNode dash;
    private static ComboNode air;
    /** 左键入口：按优先级在普攻 / 冲刺斩 / 空中斩里选一个 */
    private static ComboNode key1Gate;
    /** 侧键：纳刀待机 / 收回站姿 */
    private static ComboNode sheathed;
    private static ComboNode standUp;
    /** 纳刀下左键：拔刀斩 */
    private static ComboNode batto;
    /** 长按左键：原版固有技 */
    private static ComboNode lethal;

    private TachiComboSkill() {
    }

    @SubscribeEvent
    public static void onSkillBuild(SkillBuildEvent event) {
        SkillBuildEvent.ModRegistryWorker worker = event.createRegistryWorker(Tachiaddon.MOD_ID);

        // 只建空壳：此处动画 accessor 可能还没 build（Epic Fight 的动画注册跑在并行工作队列里），
        // 真正的 setAnimationProvider 统一放到 FMLLoadCompleteEvent。
        auto1 = ComboNode.create().setPriority(1);
        auto2 = ComboNode.create().setPriority(1);
        auto3 = ComboNode.create().setPriority(1);
        auto4 = ComboNode.create().setPriority(1);

        dash = ComboNode.create().setPriority(2).addCondition(new SprintingCondition());
        air = ComboNode.create().setPriority(3).addCondition(new JumpCondition());

        auto1.key1(auto2);
        auto2.key1(auto3);
        auto3.key1(auto4);
        auto4.key1(auto1);   // 第四段之后回到第一段，避免连招"卡死"
        dash.key1(auto1);
        air.key1(auto1);

        key1Gate = ComboNode.create()
                .addConditionNode(auto1)
                .addConditionNode(dash)
                .addConditionNode(air);

        sheathed = ComboNode.create();
        standUp = ComboNode.create();
        batto = ComboNode.create();
        lethal = ComboNode.create();

        sheathed.key1(batto);    // 纳刀状态下左键 → 拔刀斩
        batto.key1(auto1);       // 拔刀斩之后接回普攻
        standUp.key1(auto1);
        lethal.key1(auto1);      // 放完固有技继续接普攻

        ComboNode root = ComboNode.create();
        root.key1(key1Gate);

        // 纳刀 / 固有技必须能从**任意**当前节点触发。
        // ⚠ 不能用 addChildToSubtree：它遍历到目标节点自身就 `this == child` 直接 return，
        //    **不会进入目标节点的子树** —— batto（在 sheathed 子树里）与 lethal（构建时还不可达）
        //    因此漏掉了纳刀边，再叠加父类的「子类型回退」，就变成"按侧键先打一刀"。
        //    实测日志：press type=KEY_1_2 last=77 direct=null fallbackKEY1=68。
        ComboNode[] everyNode = {root, key1Gate, auto1, auto2, auto3, auto4, dash, air, batto, lethal, standUp};
        for (ComboNode node : everyNode) {
            node.addChild(TachiInputHandler.SHEATH_CHANNEL, sheathed);       // 任意状态 → 纳刀
            node.addChild(TachiComboAttack.LONG_PRESS_CHANNEL, lethal);      // 任意状态长按 → 固有技
        }

        // 纳刀 ↔ 站起：sheathed 自己要单独连（它不在上面的列表里，加进去会变成自环）
        sheathed.addChild(TachiInputHandler.SHEATH_CHANNEL, standUp);
        sheathed.addChild(TachiComboAttack.LONG_PRESS_CHANNEL, lethal);

        TACHI_COMBO = worker.build("tachi_combo", TachiComboAttack::new,
                ComboBasicAttack.createComboBasicAttack()
                        .setCombo(root)
                        .setShouldDrawGui(false)
                        // 见类注释：不关掉闲置重置，纳刀状态会被清回 root，拔刀斩就再也接不上
                        .setResetTime(Integer.MAX_VALUE)
                        // 按住 Shift 看武器说明时，Epic Fight 会用这段文本替换整个 tooltip。
                        // 返回空列表会让原版创造栏 getTooltipFromContainerItem 在 index 1 处越界崩溃。
                        .addToolTipOnItem(List.of("skill.tachiaddon.tachi_combo.tooltip")));

        Tachiaddon.LOGGER.info("[tachiaddon] combo skill built: {}", TACHI_COMBO);
    }

    /** 所有注册与数据包 reload 都已结束，此时再绑定动画最安全 */
    @SubscribeEvent
    public static void onLoadComplete(FMLLoadCompleteEvent event) {
        bindAnimations();
    }

    private static void bindAnimations() {
        if (auto1 == null || sheathed == null) {
            Tachiaddon.LOGGER.warn("[tachiaddon] combo nodes not created yet, skip binding");
            return;
        }

        // 普攻四连 + 冲刺/空中，全部照抄 cdmoveset S_TACHI 的 combo 动画
        auto1.setAnimationProvider(CorruptAnimations.LONGSWORD_OLD_AUTO1);
        auto2.setAnimationProvider(CorruptAnimations.LONGSWORD_OLD_AUTO2);
        auto3.setAnimationProvider(CorruptAnimations.LONGSWORD_OLD_AUTO3);
        auto4.setAnimationProvider(CorruptAnimations.LONGSWORD_OLD_AUTO4);
        dash.setAnimationProvider(CorruptAnimations.LONGSWORD_OLD_DASH);
        air.setAnimationProvider(CorruptAnimations.LONGSWORD_OLD_AIRSLASH);

        // 原版固有技（三段：start → once → twice，后续由 LethalSlicingChain 接）
        lethal.setAnimationProvider(CorruptAnimations.LETHAL_SLICING_START);

        // 本模组自己的三支动画（AddonAnimations 在 AnimationRegistryEvent 里已经赋过值）
        // 纳刀节点先播**一次性收刀动作**（0.5s），播完由 SheathChain 接上循环的纳刀待机；
        // 之前这里直接挂 SHEATH_IDLE，等于"按下侧键瞬间就变成纳刀站姿"，中间缺了收刀这一段。
        if (AddonAnimations.SHEATH != null) {
            sheathed.setAnimationProvider(AddonAnimations.SHEATH);
        }
        if (AddonAnimations.BATTOJUTSU != null) {
            batto.setAnimationProvider(AddonAnimations.BATTOJUTSU);
        }
        standUp.setAnimationProvider(Animations.BIPED_IDLE);

        Tachiaddon.LOGGER.info("[tachiaddon] combo animations bound: auto1={}, lethal={}, sheath={}, sheathIdle={},"
                        + " batto={}",
                auto1.getAnimationAccessor() != null,
                lethal.getAnimationAccessor() != null,
                AddonAnimations.SHEATH != null,
                AddonAnimations.SHEATH_IDLE != null,
                AddonAnimations.BATTOJUTSU != null);
    }

    /**
     * 玩家当前是否处于「纳刀待机」逻辑节点。
     *
     * <p><b>必须按 id 比较，不能用 {@code ==}</b>：服务端的 currentNode 和本类的 {@code sheathed}
     * 是同一个对象，但客户端是从 {@code SPSkillExecutionFeedback} 里的 NBT 反序列化出来的
     * （{@code ComboNode#equals} 本身也是按 id 比），用引用比较会在客户端随机返回 false
     * ——表现为"锁有时生效有时不生效"。</p>
     */
    public static boolean isSheathed(net.minecraft.world.entity.player.Player player) {
        if (sheathed == null || player == null) {
            return false;
        }
        com.p1nero.invincible.api.skill.ComboNode current =
                com.p1nero.invincible.capability.InvinciblePlayerCapabilityProvider.get(player).getCurrentLogicNode();
        return current != null && current.getId() == sheathed.getId();
    }
}
