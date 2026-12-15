package com.hmc.zenkai.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Deja PERSISTENTES las hojas que están demasiado lejos del tronco (2026-12-15). Las hojas de vanilla se caen solas si el
 * camino de hojas hasta un tronco mide 7 o más (distancia por caras, no en línea recta). Las copas de la ajisa grande
 * (bola de radio 5 a 4 bloques sobre la punta) y del árbol de pantano (15 de ancho) tienen bloques a 7-9 del tronco: salían
 * del mundo con {@code distance=7} y se caían con los ticks aleatorios, comiéndose la copa. Solo esas hojas pasan a
 * persistentes; las cercanas siguen decayendo al talar el tronco.
 */
public class FarLeavesDecorator extends TreeDecorator {
    public static final MapCodec<FarLeavesDecorator> CODEC = RecordCodecBuilder.mapCodec(i ->
            i.group(BlockState.CODEC.fieldOf("leaves").forGetter(d -> d.leaves)).apply(i, FarLeavesDecorator::new));

    private final BlockState leaves;

    public FarLeavesDecorator(BlockState leaves) {
        this.leaves = leaves;
    }

    @Override
    protected TreeDecoratorType<?> type() {
        return ModTreePlacers.FAR_LEAVES.get();
    }

    @Override
    public void place(Context context) {
        Map<BlockPos, Integer> dist = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        java.util.Set<BlockPos> leafSet = new java.util.HashSet<>(context.leaves());
        for (BlockPos log : context.logs()) {
            for (Direction d : Direction.values()) {
                BlockPos n = log.relative(d);
                if (leafSet.contains(n) && dist.putIfAbsent(n, 1) == null) queue.add(n);
            }
        }
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            int next = dist.get(p) + 1;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                if (leafSet.contains(n) && !dist.containsKey(n)) {
                    dist.put(n, next);
                    queue.add(n);
                }
            }
        }
        BlockState persistent = leaves.setValue(LeavesBlock.PERSISTENT, true);
        for (BlockPos leaf : leafSet) {
            if (dist.getOrDefault(leaf, 99) >= LeavesBlock.DECAY_DISTANCE) context.setBlock(leaf, persistent);
        }
    }
}
