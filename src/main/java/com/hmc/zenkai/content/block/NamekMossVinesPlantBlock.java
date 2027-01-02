package com.hmc.zenkai.content.block;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GrowingPlantBodyBlock;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Cuerpo del moho colgante de Namek (lo que queda detrás de la punta). Ver {@link NamekMossVinesBlock}. */
public class NamekMossVinesPlantBlock extends GrowingPlantBodyBlock {
    public static final MapCodec<NamekMossVinesPlantBlock> CODEC = simpleCodec(NamekMossVinesPlantBlock::new);
    protected static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 16.0, 14.0);

    public NamekMossVinesPlantBlock(Properties properties) {
        super(properties, Direction.DOWN, SHAPE, false);
    }

    @Override
    protected MapCodec<NamekMossVinesPlantBlock> codec() {
        return CODEC;
    }

    @Override
    protected GrowingPlantHeadBlock getHeadBlock() {
        return (GrowingPlantHeadBlock) ModBlocks.NAMEK_MOSS_VINES.get();
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return NamekMossVinesBlock.canHangFrom(level.getBlockState(pos.above()), level, pos.above(),
                getHeadBlock(), this);
    }

    @Override
    public void animateTick(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.Level level,
                            net.minecraft.core.BlockPos pos, net.minecraft.util.RandomSource random) {
        CaveAmbience.drip(level, pos, random);
    }
}
