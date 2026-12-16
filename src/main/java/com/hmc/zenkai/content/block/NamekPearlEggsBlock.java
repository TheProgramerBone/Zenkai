package com.hmc.zenkai.content.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/** Huevos-perla del nido de cangrejos (Z ep. 59-60): sobre cualquier suelo firme, con luz tenue. */
public class NamekPearlEggsBlock extends BushBlock {
    public static final MapCodec<NamekPearlEggsBlock> CODEC = simpleCodec(NamekPearlEggsBlock::new);
    private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 12.0, 15.0);

    public NamekPearlEggsBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<NamekPearlEggsBlock> codec() {
        return CODEC;
    }

    @Override
    protected @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return state.isFaceSturdy(level, pos, Direction.UP);
    }
}
