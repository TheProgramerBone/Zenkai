package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Afloramiento de cristal de Namek en la pared de una meseta: busca cerca del origen un desnivel de acantilado y convierte 1-2
 * piedras de su cara en cristal germinal, cada una con su racimo ya crecido mirando hacia fuera. Nunca hay un racimo sobre piedra
 * normal: el germinal es lo único de lo que salen (decisión del usuario, 2026-12-16). La búsqueda va dentro de la feature porque ningún
 * modificador de colocación de vanilla sabe encontrar una pared.
 */
public class NamekCrystalOutcropFeature extends Feature<NoneFeatureConfiguration> {

    /** Desnivel mínimo entre la columna y la que está a {@link #DROP_DISTANCE} bloques para considerarlo pared. */
    private static final int MIN_DROP = 8;
    private static final int DROP_DISTANCE = 3;
    /** Columnas que se prueban alrededor del origen (todas dentro de los chunks en los que se puede escribir). */
    private static final int COLUMN_TRIES = 24;
    private static final int SEARCH_RADIUS = 7;
    static final int MAX_BUDDING = 2;

    public NamekCrystalOutcropFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        BlockPos origin = ctx.origin();
        RandomSource random = ctx.random();

        for (int attempt = 0; attempt < COLUMN_TRIES; attempt++) {
            int x = origin.getX() + random.nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS;
            int z = origin.getZ() + random.nextInt(SEARCH_RADIUS * 2 + 1) - SEARCH_RADIUS;
            int top = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
            Direction out = Direction.Plane.HORIZONTAL.getRandomDirection(random);
            int bottom = level.getHeight(Heightmap.Types.OCEAN_FLOOR,
                    x + out.getStepX() * DROP_DISTANCE, z + out.getStepZ() * DROP_DISTANCE);
            if (top - bottom < MIN_DROP) continue;

            int y = bottom + 2 + random.nextInt(top - bottom - 3);
            if (placeGroup(level, random, new BlockPos(x, y, z), out) > 0) return true;
        }
        return false;
    }

    private static int placeGroup(WorldGenLevel level, RandomSource random, BlockPos start, Direction out) {
        int wanted = 1 + random.nextInt(MAX_BUDDING);
        Direction side = out.getClockWise();
        int placed = 0;
        for (int i = 0; i < wanted * 12 && placed < wanted; i++) {
            BlockPos from = i == 0 ? start
                    : start.above(random.nextInt(5) - 2).relative(side, random.nextInt(5) - 2);
            BlockPos stone = findFace(level, from, out);
            if (stone == null) continue;
            placeBudding(level, stone, out);
            placed++;
        }
        return placed;
    }

    /** Cambia {@code stone} por cristal germinal y le pone delante su racimo ya crecido. */
    static void placeBudding(WorldGenLevel level, BlockPos stone, Direction out) {
        level.setBlock(stone, ModBlocks.BUDDING_NAMEK_CRYSTAL.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(stone.relative(out), ModBlocks.NAMEK_CRYSTAL_CLUSTER.get().defaultBlockState()
                .setValue(AmethystClusterBlock.FACING, out), Block.UPDATE_CLIENTS);
    }

    /** Desde {@code from}, avanza hacia {@code out} hasta la primera cara de piedra namek con aire delante. */
    static BlockPos findFace(WorldGenLevel level, BlockPos from, Direction out) {
        BlockPos pos = from;
        for (int step = 0; step <= DROP_DISTANCE + 1; step++) {
            BlockPos front = pos.relative(out);
            if (level.getBlockState(pos).is(ModBlocks.NAMEKIAN_STONE.get()) && level.isEmptyBlock(front)) return pos;
            pos = front;
        }
        return null;
    }
}
