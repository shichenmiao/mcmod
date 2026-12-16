package com.example.isekai_life.brewing;

import com.example.isekai_life.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;


public class ItemAlchemyFlask extends Item {

    public ItemAlchemyFlask(Properties properties) {
        super(properties);
    }

    /** 造一发带药效的炼金弹壳。 */
    public static ItemStack create(List<MobEffectInstance> effects) {
        ItemStack stack = new ItemStack(ModItems.ALCHEMY_FLASK.get());
        PotionUtils.setCustomEffects(stack, effects);
        stack.getOrCreateTag().putInt(PotionUtils.TAG_CUSTOM_POTION_COLOR, PotionUtils.getColor(effects));
        return stack;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (PotionUtils.getMobEffects(stack).isEmpty()) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) com.example.isekai_life.entity.ThrownAlchemyFlask.launch(player,stack);
        player.getCooldowns().addCooldown(this, 20);
        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip,
                                TooltipFlag flag) {
        super.appendHoverText(stack, level, tooltip, flag);
        ItemOilJar.appendStoredEffects(stack, tooltip);
    }
}
