package com.example.isekai_life.brewing;

import com.example.isekai_life.registry.ModItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 油膏罐（刃油容器）：保存药效，并提供「副手油罐 → 主手武器涂抹」的入口。
 *
 * <p>药效沿用 {@code CustomPotionEffects} 标准 NBT，与 {@link ItemBrewedPotion} 同一套数据；
 * 这样「油膏」只是容器形态不同，炼药锅不必另建一套效果格式。</p>
 *
 * <p>涂抹入口为 {@link #applyOilToWeapon}：读取油膏罐效果后交给
 * {@link BladeOilHelper} 写入武器 NBT 并扣层数/次数，成功后消耗 1 罐油膏罐。</p>
 */
public class ItemOilJar extends Item {

    public ItemOilJar(Properties properties) {
        super(properties);
    }

    /** 造一罐带药效的刃油（CustomPotionEffects + CustomPotionColor）。 */
    public static ItemStack create(List<MobEffectInstance> effects) {
        ItemStack stack = new ItemStack(ModItems.OIL_JAR.get());
        PotionUtils.setCustomEffects(stack, effects);
        stack.getOrCreateTag().putInt(PotionUtils.TAG_CUSTOM_POTION_COLOR, PotionUtils.getColor(effects));
        return stack;
    }

    /**
     * 对武器涂抹刃油的服务端入口：读取油膏罐的 {@code CustomPotionEffects}，
     * 为空时退回默认毒药（100 tick Lv.1，便于测试），然后交给 {@link BladeOilHelper}。
     */
    public static boolean applyOilToWeapon(Player player, ItemStack oil, ItemStack weapon) {
        if (player == null || oil == null || weapon == null) {
            return false;
        }
        if (!(oil.getItem() instanceof ItemOilJar)) {
            return false;
        }
        if (weapon.isEmpty() || weapon.getItem() instanceof ItemOilJar) {
            return false;
        }
        List<MobEffectInstance> effects = PotionUtils.getCustomEffects(oil);
        if (effects.isEmpty()) {
            effects = List.of(new MobEffectInstance(MobEffects.POISON, 100, 0));
        }
        return BladeOilHelper.applyOil(player, weapon, effects);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack oil = player.getItemInHand(hand);
        // 副手拿油罐、主手拿武器时对主手武器尝试涂抹；
        // 主手拿油罐时退而看副手，保证两种握法都有调用入口。
        ItemStack target = hand == InteractionHand.OFF_HAND
                ? player.getMainHandItem()
                : player.getOffhandItem();
        if (target.isEmpty() || target.getItem() instanceof ItemOilJar) {
            return InteractionResultHolder.pass(oil);
        }
        if (level.isClientSide) {
            // 客户端只做成功预测（让手臂有动作），真正写入与消耗在服务端
            return BladeOilHelper.isWeapon(target)
                    ? InteractionResultHolder.success(oil)
                    : InteractionResultHolder.pass(oil);
        }
        if (applyOilToWeapon(player, oil, target)) {
            if (!player.isCreative()) {
                oil.shrink(1);
            }
            return InteractionResultHolder.success(oil);
        }
        return InteractionResultHolder.pass(oil);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        appendStoredEffects(stack, tooltip);
    }

    /** 把 {@code CustomPotionEffects} 里存的药效逐条写进 tooltip（油罐与炼金弹壳共用）。 */
    public static void appendStoredEffects(ItemStack stack, List<Component> tooltip) {
        List<MobEffectInstance> effects = PotionUtils.getCustomEffects(stack);
        if (effects.isEmpty()) {
            tooltip.add(Component.translatable("isekai.oil_jar.empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        for (MobEffectInstance effect : effects) {
            int level = effect.getAmplifier() + 1;
            int seconds = effect.getDuration() / 20;
            Component line = effect.getEffect().getDisplayName().copy()
                    .append(Component.literal(" " + level + (seconds > 0 ? " (" + seconds + "s)" : "")));
            tooltip.add(line.copy().withStyle(ChatFormatting.GRAY));
        }
    }
}
