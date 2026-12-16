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


public class ItemDirectionalDynamite extends Item {

    public ItemDirectionalDynamite(Properties properties) {
        super(properties);
    }

    public static boolean triggerBlast(@Nullable ServerPlayer player, @Nullable ItemStack stack,
                                       @Nullable BlockPos target, @Nullable Direction direction) {
        if (player == null || stack == null || stack.isEmpty()) {
            return false;
        }
        if (!(stack.getItem() instanceof ItemDirectionalDynamite) || target == null || direction == null) {
            return false;
        }
        return com.example.isekai_life.entity.DirectionalDynamiteEntity.launch(player,stack,target,direction);
    }

    @Override public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext c) {
        if (c.getPlayer() instanceof ServerPlayer p)
            triggerBlast(p,c.getItemInHand(),c.getClickedPos(),c.getClickedFace());
        return net.minecraft.world.InteractionResult.sidedSuccess(c.getLevel().isClientSide);
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level,Player player,InteractionHand hand) {
        var stack=player.getItemInHand(hand);
        if (player instanceof ServerPlayer p) com.example.isekai_life.entity.DirectionalDynamiteEntity.launch(p,stack,null,null);
        return InteractionResultHolder.sidedSuccess(stack,level.isClientSide);
    }
}
