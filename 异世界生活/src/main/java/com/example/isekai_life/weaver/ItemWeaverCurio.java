package com.example.isekai_life.weaver;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 编织工 Curios 饰品基类：披风与箭袋共用。
 *
 * <p>stacksTo(1) / durability(384) / Rarity.RARE 由注册时的 {@code Item.Properties} 给出；
 * 槽位类型不写死在类里，而是由 {@code data/curios/tags/items/*.json} 的物品标签声明，
 * 因此不需要在编译期依赖 Curios 的接口。</p>
 */
public class ItemWeaverCurio extends Item {

    /** 编织工饰品的种类；{@link #id()} 与物品注册名一致。 */
    public enum Kind {
        SHADOW_CLOAK("shadow_cloak", "isekai.weaver_curio.kind.shadow_cloak"),
        ASTRAL_CLOAK("astral_cloak", "isekai.weaver_curio.kind.astral_cloak"),
        HEAVY_BATTLE_CLOAK("heavy_battle_cloak", "isekai.weaver_curio.kind.heavy_battle_cloak"),
        GALE_QUIVER("gale_quiver", "isekai.weaver_curio.kind.gale_quiver");

        private final String id;
        private final String nameKey;

        Kind(String id, String nameKey) {
            this.id = id;
            this.nameKey = nameKey;
        }

        public String id() {
            return this.id;
        }

        public String nameKey() {
            return this.nameKey;
        }
    }

    private final Kind kind;

    public ItemWeaverCurio(Kind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    public Kind kind() {
        return this.kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        tooltip.add(Component.translatable("isekai.weaver_curio.kind",
                        Component.translatable(this.kind.nameKey()))
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        WeaverStamp.appendTooltip(stack, tooltip);
    }
}
