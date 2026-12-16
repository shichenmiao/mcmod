package com.example.isekai_life.weaving;

import com.example.isekai_life.registry.ModBlockEntities;
import com.example.isekai_life.inventory.SourceLoomMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.network.NetworkHooks;

public class SourceLoomBlock extends BaseEntityBlock {
    public SourceLoomBlock() { super(Properties.copy(Blocks.LOOM)); }
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new SourceLoomBlockEntity(pos,state); }
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level l,BlockState s,BlockEntityType<T> t) {
        return l.isClientSide?null:createTickerHelper(t,ModBlockEntities.LOOM.get(),(w,pos,state,be)->be.advance());
    }
    public InteractionResult use(BlockState s,Level l,BlockPos pos,Player p,InteractionHand hand,BlockHitResult hit) {
        if (p instanceof ServerPlayer sp) NetworkHooks.openScreen(sp,new SimpleMenuProvider(
            (id,inv,user)->new SourceLoomMenu(id,inv,pos),getName()),pos);
        return InteractionResult.sidedSuccess(l.isClientSide);
    }
    public void onRemove(BlockState s,Level l,BlockPos pos,BlockState next,boolean moving) {
        if (!next.is(this) && l.getBlockEntity(pos) instanceof SourceLoomBlockEntity be)
            Containers.dropContents(l,pos,be.items);
        super.onRemove(s,l,pos,next,moving);
    }
}
