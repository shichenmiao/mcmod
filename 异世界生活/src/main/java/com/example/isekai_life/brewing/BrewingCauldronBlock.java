package com.example.isekai_life.brewing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.List;

/**
 * 炼药锅方块本体。逻辑很少：<b>真正的交互在 {@link BrewingService}</b>，
 * 这里只负责「状态、形状、音效、粒子、破坏时吐内容」。
 *
 * <h2>为什么不用原版炼药锅（{@code LayeredCauldronBlock}）</h2>
 * 原版炼药锅<b>没有 BlockEntity</b>，状态只有 {@code level=1..3} 三层，且语义被写死成
 * 「水位 / 粉雪 / 岩浆」。我们要存的是「投了哪几种药力剂、药效剂、增强剂 + 这一锅是谁的」，
 * 三档 blockstate 装不下。
 *
 * <p>硬用 Mixin 给原版方块挂 BlockEntity 也不可取：那等于和所有改炼药锅的模组抢同一个方块
 * （整合包里这类冲突最难排查），而且原版 {@code CauldronInteraction} 的右键分发会先吃掉事件。
 * 所以方块仍然是独立的，但<b>模型与贴图直接继承原版</b>（{@code minecraft:block/cauldron} 与
 * {@code minecraft:block/water_cauldron_full}），玩家看到的与一根原版炼药锅完全一致。</p>
 *
 * <h2>水为什么是一个 blockstate 属性</h2>
 * 「有没有水」要影响交互与渲染，做成属性之后：加水/起锅/倒掉都只是一次 {@code setBlock}，
 * 客户端必然跟着同步，不会出现「服务端说没水、客户端还在画水面」。
 * 水面本身不在模型里（模型是原版 cauldron），而是由客户端渲染器按 BE 里的颜色现画。
 */
public class BrewingCauldronBlock extends BaseEntityBlock {

    /**
     * 有没有水。
     *
     * <p>模型只有一份（原版 cauldron），水面由 {@code BrewingCauldronRenderer} 每帧现画——
     * 这样颜色才能跟着锅里的药水走。这个属性仍然是「有没有水」的唯一真相：交互、粒子、
     * 渲染器都读它。</p>
     */
    public static final BooleanProperty WATER = BooleanProperty.create("water");

    /**
     * 碰撞箱取原版炼药锅的满方块（{@code AbstractCauldronBlock} 也是 16³）。
     *
     * <p>模型换成原版 cauldron 之后锅壁占满 0..16 / 3..16，碰撞箱如果还是旧的 12×14，
     * 玩家会看到自己的脚陷进锅沿里。碰撞与外形不一致是双人联机里最容易穿帮的一类 bug。</p>
     */
    private static final VoxelShape SHAPE = Block.box(0.0D, 0.0D, 0.0D, 16.0D, 16.0D, 16.0D);

    public BrewingCauldronBlock() {
        super(BlockBehaviour.Properties.of()
                .mapColor(MapColor.METAL)
                .strength(2.0F)
                .sound(SoundType.METAL)
                // 开口箱体不是完整方块，不加这个会在相邻方块面上剔出黑洞
                .noOcclusion());
        this.registerDefaultState(this.stateDefinition.any().setValue(WATER, Boolean.FALSE));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WATER);
    }

    /** 放置时不带水；玩家得自己拿水桶来灌（这一步是「炼药前先备水」的仪式感，也是一条教学）。 */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return this.defaultBlockState().setValue(WATER, Boolean.FALSE);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        // BaseEntityBlock 默认是 INVISIBLE（给箱子那种自己画的服务端方块用），
        // 漏了这行会得到一个「能站上去但看不见」的方块——真机上极难和模型写错区分。
        return RenderShape.MODEL;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                 InteractionHand hand, BlockHitResult hit) {
        return BrewingService.interact(state, level, pos, player, hand);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
                                        CollisionContext context) {
        return SHAPE;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new BrewingCauldronBlockEntity(pos, state);
    }

    /**
     * 只有「有水 + 下方是热源」才冒泡。纯粹是给玩家看的反馈：
     * 站在锅边一眼就能判断「这锅现在到底能不能投料」，不用右键试一次。
     */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(WATER) || !CauldronHeat.isHeat(level, pos.below())) {
            return;
        }
        double x = pos.getX() + 0.5D;
        // 原版水锅的水面在 y=15/16（0.94），粒子要比它略高一点才像从水面冒出来
        double y = pos.getY() + 0.97D;
        double z = pos.getZ() + 0.5D;
        if (random.nextInt(6) == 0) {
            level.addParticle(ParticleTypes.BUBBLE_POP,
                    x + (random.nextDouble() - 0.5D) * 0.45D,
                    y,
                    z + (random.nextDouble() - 0.5D) * 0.45D,
                    0.0D, 0.02D, 0.0D);
        }
        if (random.nextInt(10) == 0) {
            level.addParticle(ParticleTypes.SMOKE, x, y + 0.12D, z, 0.0D, 0.01D, 0.0D);
        }
    }

    /**
     * 破坏时把没炼完的材料吐出来。
     *
     * <p>用 {@code playerWillDestroy} 而不是战利品表：战利品表拿不到 BlockEntity 内容，
     * 而这里需要逐条还原材料。创造模式不吐（和原版容器一致）。</p>
     *
     * <p>⚠ 爆炸不会走这个方法，锅里的材料会随之消失——这是有意的：爆炸毁掉容器里的东西
     * 是原版行为，特意保住反而让「苦力怕炸炼药房」变得没有代价。</p>
     */
    @Override
    public void playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && !player.isCreative() && !player.isSpectator()) {
            BlockEntity entity = level.getBlockEntity(pos);
            if (entity instanceof BrewingCauldronBlockEntity cauldron) {
                List<net.minecraft.world.item.ItemStack> drops = cauldron.contentsAsStacks();
                for (net.minecraft.world.item.ItemStack stack : drops) {
                    if (!stack.isEmpty()) {
                        Block.popResource(level, pos, stack);
                    }
                }
                cauldron.clearContents();
            }
        }
        super.playerWillDestroy(level, pos, state, player);
    }
}
