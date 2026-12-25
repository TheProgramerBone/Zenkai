package com.hmc.zenkai.content.entity.namek;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

/**
 * La campana de la plaza de una aldea namek: su punto de reunión (como en vainilla). La buscan los namekianos
 * (rutina) y los guerreros (patrulla); un único sitio para el radio y el recorrido.
 */
public final class VillageBell {
    private VillageBell() {}

    /** Radio de búsqueda desde el habitante: de un extremo de la aldea (jigsaw de hasta 64) a su plaza, con margen. */
    public static final int SEARCH_RADIUS = 80;

    /**
     * La campana más cercana a {@code origin}, o null. Se pregunta al índice de puntos de interés de vainilla (la campana es
     * el de reunión): recorrer a mano un cubo de este radio costaba cientos de miles de bloques.
     */
    public static @Nullable BlockPos find(Level level, BlockPos origin) {
        if (!(level instanceof ServerLevel server)) return null;
        return server.getPoiManager()
                .findClosest(type -> type.is(PoiTypes.MEETING), origin, SEARCH_RADIUS, PoiManager.Occupancy.ANY)
                .filter(pos -> isBell(level, pos))
                .orElse(null);
    }

    public static boolean isBell(Level level, BlockPos pos) {
        return level.getBlockState(pos).is(Blocks.BELL);
    }
}
