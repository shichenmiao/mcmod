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

/**
 * 炼金弹壳（投弹容器）：药效存在 {@code CustomPotionEffects} NBT 里，右键掷出。
 *
 * <p>投掷物直接复用原版 {@link ThrownPotion}——它命中时按物品的
 * {@code CustomPotionEffects} 结算，因此不需要额外注册实体；消耗与冷却沿用原版口径。</p>
 */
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
        if (!level.isClientSide) {
            ItemStack projectileStack = stack.copy();
            projectileStack.setCount(1);
            ThrownPotion thrown = new ThrownPotion(level, player);
            thrown.setItem(projectileStack);
            thrown.setPos(player.getX(), player.getEyeY() - 0.1D, player.getZ());
            thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), -20.0F, 0.75F, 1.0F);
            level.addFreshEntity(thrown);
        }
        // 传 null 而不是 player：ServerLevel 的 playSound 会跳过传入的玩家，投掷者自己也要听到
        level.playSound((Player) null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.SPLASH_POTION_THROW, SoundSource.PLAYERS, 0.5F,
                0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));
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
