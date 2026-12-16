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
 * 勘探锤：stacksTo(1)、durability(250)，提供服务端触发接口。
 *
 * <p>真正的矿脉勘探（探测反馈、耐久消耗、冷却）留给后续阶段的矿工 Handler；
 * 这里只提供 {@link #triggerProspect} 这个稳定的服务端入口与右键调用点。</p>
 */
public class ItemProspectingHammer extends Item {

    /** 与注册时 {@code Item.Properties#durability(250)} 对齐的常量。 */
    public static final int MAX_DURABILITY = 250;

    public ItemProspectingHammer(Properties properties) {
        super(properties);
    }

    /**
     * 服务端触发入口：返回 true 表示本次触发被接受（后续阶段据此消耗耐久/进入冷却）。
     * 当前为占位实现，恒返回 false。
     */
    public static boolean triggerProspect(@Nullable ServerPlayer player, @Nullable ItemStack hammer,
                                          @Nullable BlockPos target, @Nullable Direction face) {
        if (player == null || hammer == null || hammer.isEmpty()) {
            return false;
        }
        if (!(hammer.getItem() instanceof ItemProspectingHammer) || target == null || face == null) {
            return false;
        }
        // 占位：真正的矿脉勘探由阶段四的矿工 Handler 接入。
        return false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            triggerProspect(serverPlayer, stack, serverPlayer.blockPosition().below(), Direction.UP);
        }
        return InteractionResultHolder.pass(stack);
    }
}
