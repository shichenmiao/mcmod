package com.example.isekai_life.profession;

import com.example.isekai_life.compat.ForgesmithQuench;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.Tags;

/**
 * 锻造师的服务端逻辑：淬火印记。
 *
 * <h2>为什么单独一个类、而不是塞进 {@link ProfessionHandler}</h2>
 * 淬火要碰匠魂的 {@code ItemStack} NBT 与 {@code ToolStack}。虽然这里只调了
 * {@link ForgesmithQuench#isTinkerTool} 这几个<b>不 import 匠魂类型</b>的静态方法
 * （签名全是 {@code ItemStack}），但保险起见仍然把「匠魂是否在装」的判断放在最前面：
 * 一旦将来有人在这里加了匠魂类型，缺匠魂时的行为仍然是被挡住，而不是崩。
 *
 * <h2>成本：材料，不是熟练度</h2>
 * 决策明确「不消耗熟练度」，所以印记的唯一代价是<b>材料</b>（任意 {@code forge:ingots} 2 个）。
 * 这样熟练度仍然是纯进度条（与炼药师一致），而印记的成本随「打几次」线性增长——
 * 反复覆盖重打不会变成免费成长。
 *
 * <h2>等级钳制</h2>
 * 客户端可以发任意 {@code markLevel} 上来。这里先按职业等级算出上限
 * （{@link ForgesmithRules#markLevelCap}），再取 {@code min(请求值, 上限)}——
 * 取 min 而不是拒绝，是为了让「升级前点了按钮、升级后包才到」这种时序问题不报错。
 */
public final class ForgesmithHandler {

    /** 依赖的模组 id（与 {@link Profession#requiredMod()} 保持一致）。 */
    private static final String TINKERS_MOD = "tconstruct";

    private ForgesmithHandler() {
    }

    public static void handleQuench(ServerPlayer player, int requestedLevel) {
        ProfessionData.ensureDefaults(player);

        if (!ProfessionData.has(player, Profession.FORGESMITH)) {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.forgesmith.need_profession"), true);
            return;
        }
        if (!ProfessionModGate.isLoaded(TINKERS_MOD)) {
            // 正常情况下走不到这里（职业本身就是隐藏的），防的是整合包中途卸掉匠魂
            player.displayClientMessage(Component.translatable(
                    "isekai.message.forgesmith.need_tinkers"), true);
            return;
        }

        int cap = ForgesmithRules.markLevelCap(ProfessionData.level(player));
        int target = Math.max(1, Math.min(requestedLevel, cap));

        ItemStack held = player.getMainHandItem();
        if (!ForgesmithQuench.isTinkerTool(held)) {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.forgesmith.need_tool"), true);
            return;
        }
        // 先判「能不能打」再扣材料：退款只能退铁锭，用精钢锭支付的玩家会亏
        if (!ForgesmithQuench.canApply(held)) {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.forgesmith.quench_failed"), true);
            return;
        }

        if (!consumeIngots(player, ForgesmithRules.MARK_COST_INGOTS)) {
            player.displayClientMessage(Component.translatable(
                    "isekai.message.forgesmith.need_ingots", ForgesmithRules.MARK_COST_INGOTS), true);
            return;
        }

        if (!ForgesmithQuench.apply(held, target)) {
            // 打印失败（工具已损坏等）：把材料退回去，不能让玩家白亏
            refundIngots(player, ForgesmithRules.MARK_COST_INGOTS);
            player.displayClientMessage(Component.translatable(
                    "isekai.message.forgesmith.quench_failed"), true);
            return;
        }

        player.displayClientMessage(Component.translatable(
                "isekai.message.forgesmith.quenched", target), true);
    }

    /** 扣除任意锭 {@code amount} 个；不够时<b>一个都不扣</b>并返回 false。 */
    private static boolean consumeIngots(ServerPlayer player, int amount) {
        int have = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (isIngot(stack)) {
                have += stack.getCount();
            }
        }
        if (have < amount) {
            return false;
        }
        int remaining = amount;
        for (ItemStack stack : player.getInventory().items) {
            if (remaining <= 0) {
                break;
            }
            if (isIngot(stack)) {
                int take = Math.min(remaining, stack.getCount());
                stack.shrink(take);
                remaining -= take;
            }
        }
        return true;
    }

    /** 打印失败时退回等量的锭（退成铁锭；材料种类无法还原，按 forge:ingots 的通用值处理）。 */
    private static void refundIngots(ServerPlayer player, int amount) {
        ItemStack refund = new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, amount);
        if (!player.getInventory().add(refund)) {
            player.drop(refund, false);
        }
    }

    private static boolean isIngot(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.is(Tags.Items.INGOTS);
    }
}
