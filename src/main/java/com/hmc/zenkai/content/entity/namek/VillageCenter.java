package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModPoiTypes;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;

/**
 * El centro de una aldea namek: la esfera de su altar, donde se reúnen a rezar los namekianos y alrededor de la que patrullan
 * los guerreros. Vale también una campana, la que llevaban las aldeas generadas antes del 2026-12-29.
 */
public final class VillageCenter {
    private VillageCenter() {}

    /** Radio de búsqueda desde el habitante: de un extremo de la aldea (jigsaw de hasta 64) a su plaza, con margen. */
    public static final int SEARCH_RADIUS = 80;

    /**
     * El centro más cercano a {@code origin}, o null. Se pregunta al índice de puntos de interés: recorrer a mano un cubo de
     * este radio costaba cientos de miles de bloques.
     */
    public static @Nullable BlockPos find(Level level, BlockPos origin) {
        if (!(level instanceof ServerLevel server)) return null;
        return server.getPoiManager()
                .findClosest(type -> type.is(PoiTypes.MEETING) || type.is(ModPoiTypes.NAMEK_DRAGON_BALL.getKey()),
                        pos -> stands(level, pos), origin, SEARCH_RADIUS, PoiManager.Occupancy.ANY)
                .orElse(null);
    }

    /**
     * ¿Sigue siendo el centro? El altar lo es aunque le falte la esfera: si se la llevan, la aldea no se dispersa. La piedra
     * pulida de debajo es lo que lo distingue de una esfera caída en su cráter o dejada en el suelo por un jugador.
     */
    public static boolean stands(Level level, BlockPos pos) {
        return !level.isLoaded(pos) || level.getBlockState(pos).is(Blocks.BELL)
                || level.getBlockState(pos.below()).is(ModBlocks.POLISHED_SACRED_STONE.get());
    }

    /** ¿Hay algo a lo que rezar? Un altar saqueado reúne a la aldea, pero nadie reza a un pilar vacío. */
    public static boolean isHallowed(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.is(Blocks.BELL) || state.is(ModTags.Blocks.DRAGON_BALLS_BLOCK);
    }
}
