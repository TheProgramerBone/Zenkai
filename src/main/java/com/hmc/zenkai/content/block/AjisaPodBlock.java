package com.hmc.zenkai.content.block;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/** Vaina de ajisa: fruto que alumbra y cuelga de una raíz o de un techo firme. Su luz la fija {@code ModBlocks}. */
public class AjisaPodBlock extends Block {
    public static final MapCodec<AjisaPodBlock> CODEC = simpleCodec(AjisaPodBlock::new);
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 16, 14);

    public AjisaPodBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<AjisaPodBlock> codec() {
        return CODEC;
    }

    @Override
    protected boolean canSurvive(@NotNull BlockState state, LevelReader level, BlockPos pos) {
        BlockState above = level.getBlockState(pos.above());
        return above.is(ModBlocks.AJISA_ROOT.get()) || above.isFaceSturdy(level, pos.above(), Direction.DOWN);
    }

    @Override
    protected @NotNull BlockState updateShape(@NotNull BlockState state, @NotNull Direction side, @NotNull BlockState other,
                                              @NotNull LevelAccessor level, @NotNull BlockPos pos, @NotNull BlockPos next) {
        return side == Direction.UP && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    protected @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos,
                                           @NotNull CollisionContext context) {
        return SHAPE;
    }

    @Override
    public void animateTick(@NotNull BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(4) != 0) return;
        double x = pos.getX() + random.nextDouble() * 5 - 2, y = pos.getY() - random.nextDouble() * 3, z = pos.getZ() + random.nextDouble() * 5 - 2;
        BlockPos at = BlockPos.containing(x, y, z);
        if (level.getBlockState(at).isCollisionShapeFullBlock(level, at)) return;
        level.addParticle(ParticleTypes.SPORE_BLOSSOM_AIR, x, y, z, 0, 0, 0);
    }
}
