package com.example.isekai_life.miner;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

/**
 * 矿工定向雷管：stacksTo(16)，提供服端触发接口占位。
 *
 * <p>爆破逻辑（定向破坏范围、伤害、消耗）由后续阶段的矿工 Handler 接入；
 * 当前只暴露 {@link #triggerBlast} 入口并接上右键调用点。</p>
 */
public class ItemDirectionalDynamite extends Item {

    public ItemDirectionalDynamite(Properties properties) {
        super(properties);
    }

    /**
     * 服务端触发入口：返回 true 表示本次定向爆破被接受。
     * 当前为占位实现，恒返回 false。
     */
    public static boolean triggerBlast(@Nullable ServerPlayer player, @Nullable ItemStack stack,
                                       @Nullable BlockPos target, @Nullable Direction direction) {
        if (player == null || stack == null || stack.isEmpty()) {
            return false;
        }
        if (!(stack.getItem() instanceof ItemDirectionalDynamite) || target == null || direction == null) {
            return false;
        }
        // 占位：定向爆破由阶段四的矿工 Handler 接入。
        return false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            Direction facing = serverPlayer.getDirection();
            triggerBlast(serverPlayer, stack, serverPlayer.blockPosition().relative(facing), facing);
        }
        return InteractionResultHolder.pass(stack);
    }
}
