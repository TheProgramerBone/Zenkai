package com.hmc.zenkai.content.entity.namek;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

/**
 * La campana de la plaza de una aldea namek: su punto de reunión (como en vainilla). La buscan los namekianos
 * (rutina) y los guerreros (patrulla); un único sitio para el radio y el recorrido.
 */
public final class VillageBell {
    private VillageBell() {}

    /** Radio horizontal y vertical en que se busca desde la posición del habitante. */
    public static final int SEARCH_RADIUS = 32, SEARCH_HEIGHT = 6;

    /** La campana más cercana a {@code origin}, o null. Recorre ~55 000 posiciones: no llamarlo cada tick. */
    public static @Nullable BlockPos find(Level level, BlockPos origin) {
        BlockPos found = null;
        double best = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-SEARCH_RADIUS, -SEARCH_HEIGHT, -SEARCH_RADIUS),
                origin.offset(SEARCH_RADIUS, SEARCH_HEIGHT, SEARCH_RADIUS))) {
            if (!level.getBlockState(pos).is(Blocks.BELL)) continue;
            double d = pos.distSqr(origin);
            if (d < best) { best = d; found = pos.immutable(); }
        }
        return found;
    }

    public static boolean isBell(Level level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.BELL);
    }
}
