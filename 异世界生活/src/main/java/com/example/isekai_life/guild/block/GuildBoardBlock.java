package com.example.isekai_life.guild.block;

import net.minecraft.core.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.*;

public class GuildBoardBlock extends HorizontalDirectionalBlock {
    public static final BooleanProperty RIGHT=BooleanProperty.create("right");
    public static final BooleanProperty TOP=BooleanProperty.create("top");
    public GuildBoardBlock(){
        super(Properties.of().strength(2.5f).sound(SoundType.WOOD).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(FACING,Direction.NORTH).setValue(RIGHT,false).setValue(TOP,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){
        b.add(FACING,RIGHT,TOP);
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter level,BlockPos pos,CollisionContext ctx){
        return switch(state.getValue(FACING)){
            case EAST -> box(0,0,0,3,16,16);
            case WEST -> box(13,0,0,16,16,16);
            case SOUTH -> box(0,0,0,16,16,3);
            default -> box(0,0,13,16,16,16);
        };
    }
    @Override public BlockState rotate(BlockState state,Rotation r){
        return state.setValue(FACING,r.rotate(state.getValue(FACING)));
    }
    @Override public BlockState mirror(BlockState state,Mirror m){
        return m==Mirror.NONE?state:rotate(state,m.getRotation(state.getValue(FACING))).cycle(RIGHT);
    }
    private static BlockPos part(BlockPos origin,Direction face,int i){
        return origin.relative(face.getCounterClockWise(),i%2).above(i/2);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx){
        Direction face=ctx.getClickedFace();
        if(!face.getAxis().isHorizontal())return null;
        var level=ctx.getLevel();
        for(int i=0;i<4;i++){
            var pos=part(ctx.getClickedPos(),face,i);
            var wall=pos.relative(face.getOpposite());
            if(!level.isInWorldBounds(pos)||!level.getWorldBorder().isWithinBounds(pos)
                ||!level.getBlockState(pos).canBeReplaced(ctx)||!level.getBlockState(wall).isFaceSturdy(level,wall,face))return null;
        }
        return defaultBlockState().setValue(FACING,face);
    }
    @Override public void setPlacedBy(Level l,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack){
        if(!l.isClientSide)for(int i=1;i<4;i++)
            l.setBlock(part(pos,state.getValue(FACING),i),state.setValue(RIGHT,i%2==1).setValue(TOP,i>=2),3);
    }
    @Override public void onRemove(BlockState old,Level l,BlockPos pos,BlockState next,boolean moving){
        super.onRemove(old,l,pos,next,moving);
        if(l.isClientSide||next.is(this))return;
        Direction face=old.getValue(FACING);
        var origin=pos.relative(face.getClockWise(),old.getValue(RIGHT)?1:0).below(old.getValue(TOP)?1:0);
        for(int i=0;i<4;i++){
            var other=part(origin,face,i);
            if(!other.equals(pos)&&l.getBlockState(other)==old.setValue(RIGHT,i%2==1).setValue(TOP,i>=2))l.removeBlock(other,false);
        }
    }
}
