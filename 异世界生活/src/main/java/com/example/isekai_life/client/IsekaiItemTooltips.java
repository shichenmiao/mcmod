package com.example.isekai_life.client;

import com.example.isekai_life.IsekaiLife;
import net.minecraft.ChatFormatting;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * 全模组物品与饰品的通用说明。
 *
 * <p>只读取 {@code tooltip.isekai_life.<path>} 与 {@code tooltip.isekai_life.<path>.usage}，
 * 并用 {@link I18n#exists(String)} 先判存在，语言键缺失时不会把原始 key 暴露给玩家。</p>
 *
 * <p>只订阅 FORGE 总线的客户端 tooltip 事件：类本身以 {@link Dist#CLIENT} 加载，
 * 避免引用客户端 I18n 在专用服务端触发类加载错误。</p>
 */
@Mod.EventBusSubscriber(modid = IsekaiLife.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class IsekaiItemTooltips {

    private IsekaiItemTooltips() {
    }

    @SubscribeEvent
    public static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty()) {
            return;
        }
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null || !IsekaiLife.MOD_ID.equals(id.getNamespace())) {
            return;
        }
        String base = "tooltip.isekai_life." + id.getPath();
        if (I18n.exists(base)) {
            event.getToolTip().add(Component.translatable(base).withStyle(ChatFormatting.GRAY));
        }
        if (I18n.exists(base + ".usage")) {
            event.getToolTip().add(Component.translatable(base + ".usage").withStyle(ChatFormatting.GOLD));
        }
    }
}
