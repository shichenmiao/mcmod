package com.example.isekai_life.compat;

import net.minecraft.world.item.ItemStack;
import slimeknights.tconstruct.library.tools.item.IModifiable;
import slimeknights.tconstruct.library.tools.nbt.ToolStack;

/**
 * 匠魂军械匣（锻造师专属行囊）与匠魂工具耐久修复的软依赖桥接类。
 *
 * <p>仅在 {@code ProfessionModGate.isLoaded("tconstruct")} 为真时由调用方进入，
 * 缺装匠魂时本类不会被 JVM 加载。</p>
 */
public final class BackpackTinkerCompat {

    private BackpackTinkerCompat() {
    }

    public static boolean isDamagedTinkerTool(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !(stack.getItem() instanceof IModifiable)) {
            return false;
        }
        ToolStack tool = ToolStack.from(stack);
        return tool.getDamage() > 0;
    }

    public static boolean repairTinkerTool(ItemStack stack, int amount) {
        if (amount <= 0 || !isDamagedTinkerTool(stack)) {
            return false;
        }
        ToolStack tool = ToolStack.from(stack);
        int current = tool.getDamage();
        if (current <= 0) {
            return false;
        }
        tool.setDamage(Math.max(0, current - amount));
        return true;
    }
}
