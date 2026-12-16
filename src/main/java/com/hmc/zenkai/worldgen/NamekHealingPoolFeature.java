package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Poza pequeña de agua curativa en el suelo de la cueva inundada. El origen es la celda de aire sobre el suelo; solo se
 * excavan celdas con roca debajo y roca en los cuatro lados (o más poza), así que el agua nunca se derrama.
 */
public class NamekHealingPoolFeature extends Feature<NoneFeatureConfiguration> {
    private static final int MIN_CELLS = 4;

    public NamekHealingPoolFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        BlockPos floor = ctx.origin().below();
        int radius = 2;
        List<BlockPos> cells = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                if (dx * dx + dz * dz > radius * radius + ctx.random().nextInt(2)) continue;
                BlockPos p = floor.offset(dx, 0, dz);
                if (rock(level, p) && rock(level, p.below()) && level.isEmptyBlock(p.above())) cells.add(p);
            }
        }
        // Quitar una celda puede dejar a otra sin pared: se repite hasta que no cambie.
        boolean changed = true;
        while (changed) {
            changed = cells.removeIf(p -> {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos n = p.relative(d);
                    if (!cells.contains(n) && !rock(level, n)) return true;
                }
                return false;
            });
        }
        if (cells.size() < MIN_CELLS) return false;
        BlockState water = ModBlocks.HEALING_WATER_BLOCK.get().defaultBlockState();
        for (BlockPos p : cells) level.setBlock(p, water, Block.UPDATE_CLIENTS);
        return true;
    }

    private static boolean rock(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, pos) && !state.hasBlockEntity();
    }
}
