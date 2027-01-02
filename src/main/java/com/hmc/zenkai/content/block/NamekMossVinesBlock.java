package com.hmc.zenkai.content.block;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Punta del moho colgante de Namek. Es el patrón de las enredaderas llorosas del Nether (cabeza que crece hacia abajo y
 * cuerpo detrás) con dos cambios: se agarra también a las HOJAS (vanilla exige una cara firme y las hojas no tienen) y
 * deja de crecer sola a los pocos bloques, porque cuelga de copas altas y no debe llegar al suelo.
 */
public class NamekMossVinesBlock extends GrowingPlantHeadBlock {
    public static final MapCodec<NamekMossVinesBlock> CODEC = simpleCodec(NamekMossVinesBlock::new);
    protected static final VoxelShape SHAPE = Block.box(2.0, 4.0, 2.0, 14.0, 16.0, 14.0);
    /** Edad a partir de la cual deja de crecer con ticks aleatorios (el abono sí sigue funcionando). */
    public static final int MAX_NATURAL_AGE = 4;

    public NamekMossVinesBlock(Properties properties) {
        super(properties, Direction.DOWN, SHAPE, false, 0.1D);
    }

    @Override
    protected MapCodec<NamekMossVinesBlock> codec() {
        return CODEC;
    }

    @Override
    protected int getBlocksToGrowWhenBonemealed(RandomSource random) {
        return 1 + random.nextInt(2);
    }

    @Override
    protected Block getBodyBlock() {
        return ModBlocks.NAMEK_MOSS_VINES_PLANT.get();
    }

    @Override
    protected boolean canGrowInto(BlockState state) {
        return state.isAir();
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(AGE) < MAX_NATURAL_AGE;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return canHangFrom(level.getBlockState(pos.above()), level, pos.above(), this, getBodyBlock());
    }

    /** Vale colgar de otra pieza del moho, de unas hojas o de cualquier cara firme. */
    static boolean canHangFrom(BlockState above, LevelReader level, BlockPos abovePos, Block head, Block body) {
        return above.is(head) || above.is(body) || above.is(BlockTags.LEAVES) || above.isFaceSturdy(level, abovePos, Direction.DOWN);
    }

    @Override
    public void animateTick(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.Level level,
                            net.minecraft.core.BlockPos pos, net.minecraft.util.RandomSource random) {
        CaveAmbience.drip(level, pos, random);
    }
}
