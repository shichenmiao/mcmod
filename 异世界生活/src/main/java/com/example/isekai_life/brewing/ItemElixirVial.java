package com.example.isekai_life.brewing;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 秘药水晶瓶：继承 {@link ItemBrewedPotion} 的饮用行为，但饮用更快、堆叠 1。
 *
 * <p>堆叠 1 与 Rarity 由注册时的 {@code Item.Properties} 给出；这里只覆写使用时长——
 * 原版药水要 32 tick，秘药压缩到 16 tick（0.8 秒）。</p>
 */
public class ItemElixirVial extends ItemBrewedPotion {

    /** 秘药饮用时长（tick）：比原版药水的 32 tick 快一倍。 */
    @Override public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,
            net.minecraft.world.entity.player.Player p, net.minecraft.world.InteractionHand hand) {
        if (net.minecraft.world.item.alchemy.PotionUtils.getMobEffects(p.getItemInHand(hand)).isEmpty())
            return net.minecraft.world.InteractionResultHolder.pass(p.getItemInHand(hand));
        return super.use(level,p,hand);
    }

    public static final int QUICK_DRINK_TICKS = 16;

    public ItemElixirVial(Properties properties) {
        super(properties);
    }

    /** 造一瓶秘药（沿用成装药水的效果 / 颜色 / 炼药人档案三件套）。 */
    public static ItemStack create(List<MobEffectInstance> effects, @Nullable BrewerStamp stamp) {
        return ItemBrewedPotion.create(BrewedPotionType.ELIXIR, effects, stamp);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return QUICK_DRINK_TICKS;
    }
}
