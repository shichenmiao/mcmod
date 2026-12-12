package com.example.isekai_life.compat;

import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.modifiers.ModifierId;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;

/**
 * 「淬火印记」在匠魂侧的<b>全部</b>实现（软依赖隔离点）。
 *
 * <h2>为什么这类必须独立存在</h2>
 * 它 import 了匠魂的类型。没装匠魂时，只要 JVM 加载这个类就会 {@code NoClassDefFoundError}。
 * 所以调用方（{@code ForgesmithHandler}）必须先过 {@code ProfessionModGate} 再进来，
 * 与 {@code ArsNouveauListener} / {@code PerfectBlockListener} 同一套写法。
 *
 * <h2>印记是什么、不是什么</h2>
 * 它是一个<b>数据包定义</b>的强化（{@code data/isekai_life/tinkering/modifiers/quenched.json}），
 * 本类只负责「往工具上加/读等级」，加成的具体数值在 json 里。
 * 好处：调数值不用重编译；坏处：json 写错不会报错、只会「没效果」——所以
 * {@code ForgesmithRulesChecks} 里钉了「印记等级上限」的纯逻辑断言，实际效果仍需进游戏看。
 *
 * <p><b>只加耐久上限与挖掘速度</b>，绝不碰 {@code attack_damage} / {@code attack_speed}：
 * 整合包里 EF 与匠魂武器的联动已经很密，副职业再给攻击力会顶掉血誓的价值。</p>
 */
public final class ForgesmithQuench {

    /** 印记的强化 id。与 datapack 文件名必须一致（{@code tinkering/modifiers/quenched.json}）。 */
    public static final ModifierId QUENCHED = new ModifierId("isekai_life", "quenched");

    /** 覆盖旧印记时一次移除的级数上限（远大于 4，够用且不会溢出）。 */
    private static final int REMOVE_ALL = 64;

    private ForgesmithQuench() {
    }

    /**
     * 这件物品是不是匠魂工具。
     *
     * <p>⚠ 必须先判 {@link IModifiable} 再调 {@code ToolStack.from}：后者内部会强转物品类型，
     * 直接对一把铁剑调用会 {@code ClassCastException}。</p>
     */
    public static boolean isTinkerTool(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof IModifiable;
    }

    /** 当前印记等级；没有印记返回 0。 */
    public static int markLevel(ItemStack stack) {
        if (!isTinkerTool(stack)) {
            return 0;
        }
        return ToolStack.from(stack).getModifiers().getLevel(QUENCHED);
    }

    /**
     * 能不能打（不写任何状态）。
     *
     * <p>调用方先用它判一次再扣材料，避免「扣了材料才发现工具坏了」的退款路径——
     * 退款只能退成铁锭，玩家若用精钢锭支付会亏。</p>
     */
    public static boolean canApply(ItemStack stack) {
        if (!isTinkerTool(stack)) {
            return false;
        }
        return !ToolStack.from(stack).isBroken();
    }

    /**
     * 打印记（覆盖旧的）。
     *
     * @param markLevel 1..{@link com.example.isekai_life.profession.ForgesmithRules#markLevelCap}
     * @return 是否真的写入了
     */
    public static boolean apply(ItemStack stack, int markLevel) {
        if (!isTinkerTool(stack) || markLevel <= 0) {
            return false;
        }
        ToolStack tool = ToolStack.from(stack);
        if (tool.isBroken()) {
            // 损坏的工具先修好再打：否则加完还是坏的，玩家以为没生效
            return false;
        }
        // 覆盖语义：先清空再按新等级写入。不做「叠加」——那会让反复打印记变成无限成长。
        tool.removeModifier(QUENCHED, REMOVE_ALL);
        tool.addModifier(QUENCHED, markLevel);
        // 写回 NBT。返回值和入参是同一个栈（匠魂内部 refreshTag），忽略返回值是安全的。
        tool.updateStack(stack);
        return true;
    }
}
