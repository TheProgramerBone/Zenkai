package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Geoda de la cueva de cristal: una sala redonda dentro de la piedra namek, con colgantes en el techo y UN solo cristal
 * germinal en el suelo. Uno a propósito (decisión del usuario, 2026-12-16): el germinal produce la moneda de Namek y una
 * geoda forrada como la de amatista sería una granja.
 */
public class NamekCrystalGeodeFeature extends Feature<NoneFeatureConfiguration> {
    public NamekCrystalGeodeFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        BlockPos center = ctx.origin();
        RandomSource random = ctx.random();
        var stone = ModBlocks.NAMEKIAN_STONE.get();
        int radius = 4 + random.nextInt(2);
        int ry = radius - 1;
        // Solo en roca: si ya toca una cueva o agua, se lee como un mordisco y no como una geoda.
        for (Direction d : Direction.values()) {
            int reach = d.getAxis().isVertical() ? ry + 1 : radius + 1;
            if (!level.getBlockState(center.relative(d, reach)).is(stone)) return false;
        }
        if (!level.getBlockState(center).is(stone)) return false;

        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -ry, -radius), center.offset(radius, ry, radius))) {
            double dx = (p.getX() - center.getX()) / (double) radius;
            double dy = (p.getY() - center.getY()) / (double) ry;
            double dz = (p.getZ() - center.getZ()) / (double) radius;
            // Solo se vacía la piedra: las menas que hubiera se quedan asomando en la pared.
            if (dx * dx + dy * dy + dz * dz < 1.0 && level.getBlockState(p).is(stone)) {
                level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        for (int i = 0; i < 24; i++) {
            BlockPos p = center.offset(random.nextInt(radius * 2 - 1) - radius + 1, 0, random.nextInt(radius * 2 - 1) - radius + 1);
            if (!level.isEmptyBlock(p)) continue;
            int up = 0;
            while (up < ry + 1 && level.isEmptyBlock(p.above(up + 1))) up++;
            NamekHangingCrystalFeature.hang(level, p.above(up), random);
        }

        BlockPos floor = center;
        while (level.isEmptyBlock(floor) && floor.getY() > center.getY() - ry - 2) floor = floor.below();
        if (level.getBlockState(floor).is(stone) && level.isEmptyBlock(floor.above())) {
            NamekCrystalOutcropFeature.placeBudding(level, floor, Direction.UP);
        }
        return true;
    }
}
