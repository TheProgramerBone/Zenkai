package com.hmc.zenkai.content.block;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BuddingAmethystBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

/**
 * Cristal germinal de Namek: la amatista germinal de vainilla con nuestros tres brotes y nuestro racimo. Crece al 75 % de la
 * velocidad de vainilla (decisión del usuario, 2026-12-16; a un tercio le pareció demasiado lento). Vainilla escribe sus
 * bloques a fuego en {@code randomTick}, de ahí que se reescriba entero.
 */
public class BuddingNamekCrystalBlock extends BuddingAmethystBlock {
    public static final MapCodec<BuddingAmethystBlock> CODEC = simpleCodec(BuddingNamekCrystalBlock::new);

    /** Intenta crecer en 3 de cada 20 ticks aleatorios: el 75 % del 1 de cada 5 de vainilla. */
    private static final int GROWTH_HITS = 3, GROWTH_OUT_OF = 20;

    public BuddingNamekCrystalBlock(Properties properties) {
        super(properties);
    }

    @Override
    public MapCodec<BuddingAmethystBlock> codec() {
        return CODEC;
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (random.nextInt(GROWTH_OUT_OF) >= GROWTH_HITS) return;
        Direction side = Direction.values()[random.nextInt(Direction.values().length)];
        BlockPos target = pos.relative(side);
        BlockState there = level.getBlockState(target);
        Block next = nextStage(there, side);
        if (next == null) return;
        level.setBlockAndUpdate(target, next.defaultBlockState()
                .setValue(AmethystClusterBlock.FACING, side)
                .setValue(AmethystClusterBlock.WATERLOGGED, there.getFluidState().getType() == Fluids.WATER));
    }

    private static Block nextStage(BlockState there, Direction side) {
        if (canClusterGrowAtState(there)) return ModBlocks.SMALL_NAMEK_CRYSTAL_BUD.get();
        if (grewFrom(there, ModBlocks.SMALL_NAMEK_CRYSTAL_BUD.get(), side)) return ModBlocks.MEDIUM_NAMEK_CRYSTAL_BUD.get();
        if (grewFrom(there, ModBlocks.MEDIUM_NAMEK_CRYSTAL_BUD.get(), side)) return ModBlocks.LARGE_NAMEK_CRYSTAL_BUD.get();
        if (grewFrom(there, ModBlocks.LARGE_NAMEK_CRYSTAL_BUD.get(), side)) return ModBlocks.NAMEK_CRYSTAL_CLUSTER.get();
        return null;
    }

    private static boolean grewFrom(BlockState there, Block stage, Direction side) {
        return there.is(stage) && there.getValue(AmethystClusterBlock.FACING) == side;
    }
}
