package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType;

import java.util.HashSet;
import java.util.Set;

/**
 * Raíces zancudas al pie del árbol de pantano. En vez del {@code MangroveRootPlacer} de vanilla (que levanta el tronco
 * varios bloques sobre el suelo y exige un tronco de manglar) se ponen a mano: junto a cada tronco de la base, hacia los
 * lados, una raíz en el suelo y, a veces, una segunda más lejos y una más por debajo si hay agua o aire. Con agua se pone
 * con {@code waterlogged}.
 */
public class MireRootsDecorator extends TreeDecorator {
    public static final MapCodec<MireRootsDecorator> CODEC = MapCodec.unit(MireRootsDecorator::new);

    @Override
    protected TreeDecoratorType<?> type() {
        return ModTreePlacers.MIRE_ROOTS.get();
    }

    @Override
    public void place(Context context) {
        if (context.logs().isEmpty()) return;
        int baseY = Integer.MAX_VALUE;
        for (BlockPos p : context.logs()) baseY = Math.min(baseY, p.getY());
        Set<BlockPos> logs = new HashSet<>(context.logs());
        for (BlockPos log : context.logs()) {
            if (log.getY() != baseY) continue;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos near = log.relative(d);
                if (logs.contains(near) || context.random().nextFloat() > 0.55f) continue;
                if (!put(context, near)) continue;
                BlockPos far = near.relative(d);
                if (!logs.contains(far) && context.random().nextFloat() < 0.4f) put(context, far);
                if (context.random().nextFloat() < 0.6f) put(context, near.below());
            }
        }
    }

    private static boolean put(Context context, BlockPos pos) {
        boolean[] water = {false};
        boolean ok = context.level().isStateAtPosition(pos, s -> {
            water[0] = s.getFluidState().is(FluidTags.WATER);
            return s.isAir() || water[0] || s.is(BlockTags.REPLACEABLE_BY_TREES);
        });
        if (!ok) return false;
        BlockState roots = ModBlocks.MIRE_ROOTS.get().defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, water[0]);
        context.setBlock(pos, roots);
        return true;
    }
}
