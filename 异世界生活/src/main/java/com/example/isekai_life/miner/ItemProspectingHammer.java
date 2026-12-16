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


public class ItemProspectingHammer extends Item {

    public static final int MAX_DURABILITY = 250;

    public ItemProspectingHammer(Properties properties) {
        super(properties);
    }

    public static boolean triggerProspect(@Nullable ServerPlayer player, @Nullable ItemStack hammer,
                                          @Nullable BlockPos target, @Nullable Direction face) {
        if (player == null || hammer == null || hammer.isEmpty()) {
            return false;
        }
        if (!(hammer.getItem() instanceof ItemProspectingHammer) || target == null || face == null) {
            return false;
        }
        return com.example.isekai_life.profession.MinerProspectingService.pulse(player,hammer,target);
    }

    @Override public net.minecraft.world.InteractionResult useOn(net.minecraft.world.item.context.UseOnContext c) {
        if (c.getPlayer() instanceof ServerPlayer p)
            triggerProspect(p,c.getItemInHand(),c.getClickedPos(),c.getClickedFace());
        return net.minecraft.world.InteractionResult.sidedSuccess(c.getLevel().isClientSide);
    }
}
