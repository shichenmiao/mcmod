package com.example.isekai_life.brewing;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 「成装魔药」——普通（可饮用）形态，同时是三种容器共用的工厂与 tooltip 工具。
 *
 * <h2>为什么继承 {@code PotionItem}</h2>
 * 喝药的全部行为（饮用时长、动画、把效果挂到玩家身上、还空瓶）原版已经写好了，
 * 而且它读的就是 {@code CustomPotionEffects} 这个标准标签。自己继承 {@code Item} 重写一遍，
 * 只会漏掉「瞬间治疗/伤害在饮用时立刻结算」这类边角。
 *
 * <h2>为什么不用「命名药水」（{@code Potion} 注册项）</h2>
 * 原版的每瓶药水都对应一个注册项，多效果组合是<b>组合爆炸</b>的：
 * 8 种效果 × 3 个等级 × 2 种时长就已经上百个注册项，再加组合根本不可能枚举。
 * 而 {@code CustomPotionEffects} 天生支持任意组合，NBT 里存多少条就有多少条效果——
 * 这也正是「多效果药水」这个设计能成立的前提。
 *
 * <h2>颜色</h2>
 * 写进 {@code CustomPotionColor}，客户端 {@code ItemColors} 只给第 0 层（液体）上色，
 * 玻璃瓶那一层不受影响。三种容器共用同一条染色注册。
 */
public class ItemBrewedPotion extends PotionItem {

    public ItemBrewedPotion(Properties properties) {
        super(properties);
    }

    /** 造一瓶成品。{@code effects} 由 {@code BrewingService#buildEffects} 算好，这里只负责写 NBT。 */
    public static ItemStack create(BrewedPotionType type, List<MobEffectInstance> effects,
                                   @Nullable BrewerStamp stamp) {
        ItemStack stack = new ItemStack(type.item());
        PotionUtils.setCustomEffects(stack, effects);
        stack.getOrCreateTag().putInt(PotionUtils.TAG_CUSTOM_POTION_COLOR, PotionUtils.getColor(effects));
        if (stamp != null) {
            stack.getOrCreateTag().put(BrewerStamp.TAG, stamp.save());
        }
        return stack;
    }

    /** 普通药水的便捷重载。 */
    public static ItemStack create(List<MobEffectInstance> effects, @Nullable BrewerStamp stamp) {
        return create(BrewedPotionType.NORMAL, effects, stamp);
    }

    /**
     * 三种容器共用的「炼药人」tooltip。
     *
     * <p>喷溅/滞留物品分别继承原版类，tooltip 逻辑只能放在这里共用，
     * 否则三份复制粘贴，改一处漏两处。</p>
     */
    public static void appendBrewerInfo(ItemStack stack, List<Component> tooltip) {
        BrewerStamp.read(stack).ifPresent(stamp -> {
            tooltip.add(Component.empty());
            tooltip.add(stamp.brewerLine().copy().withStyle(ChatFormatting.GOLD));
            tooltip.add(stamp.professionLine().copy().withStyle(ChatFormatting.AQUA));
            tooltip.add(stamp.batchLine());
        });
    }

    /**
     * ⚠ 必须覆写：{@code PotionItem} 的默认实现是
     * {@code getPotion(stack).getName(getDescriptionId() + ".effect.")}，
     * 而我们的药水<b>不</b>注册命名药水（Potion 是 EMPTY），于是名字会变成
     * {@code item.isekai_life.brewed_potion.effect.empty} 这一串未翻译的 key。
     * 多效果药水本来也没有单一名字，效果全部写在 tooltip 里。
     */
    @Override
    public String getDescriptionId(ItemStack stack) {
        return this.getDescriptionId();
    }

    /**
     * 效果列表由 {@code super} 画（原版会加「当应用时：」和每条效果的时长/等级），
     * 这里再补炼药人那一栏。
     */
    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        appendBrewerInfo(stack, tooltip);
    }
}
