package com.hm.tachiaddon.compat;

import com.hm.tachiaddon.Tachiaddon;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * 创造栏 tooltip 兜底。
 *
 * <p><b>崩溃链路</b>（Forge 47.x + 原版 1.20.1）：</p>
 * <ol>
 *   <li>玩家在创造物品栏里按住 Shift —— Shift 正是 Epic Fight 的「查看武器固有技说明」键；</li>
 *   <li>Epic Fight 的 {@code ItemTooltipEvent} 处理器把整个 tooltip 清空，再塞入技能说明；</li>
 *   <li>若技能说明是空列表，tooltip 就变成 0 行；</li>
 *   <li>原版 {@code CreativeModeInventoryScreen.getTooltipFromContainerItem} 会往
 *       {@code list.add(1, 标签页名)} 插入索引 1，列表长度为 0 时直接
 *       {@code IndexOutOfBoundsException: Index: 1, Size: 0} 崩在渲染线程。</li>
 * </ol>
 *
 * <p>修法分两层：技能那边补上非空 tooltip；这里再用最低优先级兜底——只要最终 tooltip 为空，
 * 就补一行物品名，保证原版那段 {@code add(1, ...)} 永远有元素可插。这样即使别的模组的技能
 * 也返回空说明，创造栏也不会再崩。</p>
 */
@Mod.EventBusSubscriber(modid = Tachiaddon.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class TooltipGuard {

    private TooltipGuard() {
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onItemTooltip(ItemTooltipEvent event) {
        if (event.getToolTip().isEmpty()) {
            event.getToolTip().add(event.getItemStack().getHoverName());
        }
    }
}
