package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.NamekCrackedStoneBlock;
import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.storage.loot.LootTable;

/**
 * Bolsa con premio: desde una celda de aire de cueva con suelo, busca una pared de piedra namek, excava una cámara de
 * 3x3x3 detrás con un cofre al fondo y deja como única entrada un tapón de dos bloques de roca agrietada. Si la cámara
 * no queda rodeada de roca por cualquier lado, no se coloca: una bolsa abierta no es una bolsa.
 */
public class NamekCavePocketFeature extends Feature<NoneFeatureConfiguration> {
    public static final ResourceKey<LootTable> LOOT = ResourceKey.create(Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "chests/namek_cave_pocket"));
    /** Celdas de aire que puede haber entre el origen y la pared. Con la cámara detrás, todo cabe en los chunks vecinos. */
    private static final int REACH = 6;

    public NamekCavePocketFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        WorldGenLevel level = ctx.level();
        BlockPos origin = ctx.origin();
        Direction first = Direction.Plane.HORIZONTAL.getRandomDirection(ctx.random());
        Direction dir = first;
        do {
            BlockPos wall = origin;
            int steps = 0;
            while (steps < REACH && level.isEmptyBlock(wall)) {
                wall = wall.relative(dir);
                steps++;
            }
            if (steps > 0 && fits(level, wall, dir)) {
                build(ctx, wall, dir);
                return true;
            }
            dir = dir.getClockWise();
        } while (dir != first);
        return false;
    }

    private static boolean fits(WorldGenLevel level, BlockPos wall, Direction dir) {
        Direction side = dir.getClockWise();
        if (!level.getBlockState(wall).is(ModBlocks.NAMEKIAN_STONE.get())
                || !level.getBlockState(wall.above()).is(ModBlocks.NAMEKIAN_STONE.get())
                || !level.isEmptyBlock(wall.relative(dir.getOpposite()).above())) return false;
        // Cámara (1..3 hacia dentro, -1..1 de lado, 0..2 de alto) con un bloque de roca alrededor por cada lado.
        for (int depth = 1; depth <= 4; depth++) {
            for (int lateral = -2; lateral <= 2; lateral++) {
                for (int up = -1; up <= 3; up++) {
                    BlockPos p = wall.relative(dir, depth).relative(side, lateral).above(up);
                    if (!rock(level, p)) return false;
                }
            }
        }
        return true;
    }

    private static void build(FeaturePlaceContext<NoneFeatureConfiguration> ctx, BlockPos wall, Direction dir) {
        WorldGenLevel level = ctx.level();
        Direction side = dir.getClockWise();
        for (int depth = 1; depth <= 3; depth++) {
            for (int lateral = -1; lateral <= 1; lateral++) {
                for (int up = 0; up <= 2; up++) {
                    level.setBlock(wall.relative(dir, depth).relative(side, lateral).above(up),
                            Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        BlockState plug = ModBlocks.NAMEK_CRACKED_STONE.get().defaultBlockState().setValue(NamekCrackedStoneBlock.NATURAL, true);
        level.setBlock(wall, plug, Block.UPDATE_CLIENTS);
        level.setBlock(wall.above(), plug, Block.UPDATE_CLIENTS);
        BlockPos chest = wall.relative(dir, 3);
        level.setBlock(chest, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, dir.getOpposite()), Block.UPDATE_CLIENTS);
        RandomizableContainer.setBlockEntityLootTable(level, ctx.random(), chest, LOOT);
    }

    private static boolean rock(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.isCollisionShapeFullBlock(level, pos) && !state.hasBlockEntity();
    }
}
