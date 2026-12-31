package com.hmc.zenkai.feature.capsuleship;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** Dónde puede despegar y dónde se posa la nave comunitaria: ocupa unos 9x9 bloques. */
public final class CapsuleShipTravel {
    private CapsuleShipTravel() {}

    private static final int RADIUS = 4;
    private static final int SEARCH = 640;
    private static final int STEP = 16;
    private static final int MAX_SLOPE = 2;

    /** Cualquier bloque por encima de la altura de la nave dentro de su planta. */
    public static boolean hasRoof(ServerLevel level, Vec3 at) {
        for (int dx = -RADIUS; dx <= RADIUS; dx += 2) {
            for (int dz = -RADIUS; dz <= RADIUS; dz += 2) {
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING,
                        (int) Math.floor(at.x) + dx, (int) Math.floor(at.z) + dz);
                if (top > at.y + 10) return true;
            }
        }
        return false;
    }

    /**
     * El claro llano y seco más cercano a la misma x/z. Primero se pregunta al ruido (sin generar chunks) y el hallado se
     * comprueba sobre el terreno real; se posa sobre lo más alto de su planta, así que nunca se incrusta en una obra.
     */
    public static BlockPos findLanding(ServerLevel level, BlockPos from) {
        var source = level.getChunkSource();
        var generator = source.getGenerator();
        BlockPos fallback = null;
        int tried = 0;
        for (int radius = 0; radius <= SEARCH && tried < 6; radius += STEP) {
            int samples = radius == 0 ? 1 : Math.max(8, radius / 8);
            for (int i = 0; i < samples && tried < 6; i++) {
                double angle = Math.PI * 2 * i / samples;
                int x = from.getX() + (int) Math.round(Math.cos(angle) * radius);
                int z = from.getZ() + (int) Math.round(Math.sin(angle) * radius);
                int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
                boolean dry = true;
                for (int dx = -RADIUS; dx <= RADIUS && dry; dx += RADIUS) {
                    for (int dz = -RADIUS; dz <= RADIUS && dry; dz += RADIUS) {
                        int ground = generator.getBaseHeight(x + dx, z + dz, Heightmap.Types.OCEAN_FLOOR_WG,
                                level, source.randomState());
                        int surface = generator.getBaseHeight(x + dx, z + dz, Heightmap.Types.WORLD_SURFACE_WG,
                                level, source.randomState());
                        dry = surface == ground && ground > level.getMinBuildHeight() + 1;
                        low = Math.min(low, ground);
                        high = Math.max(high, ground);
                    }
                }
                if (!dry || high - low > MAX_SLOPE) continue;
                tried++;
                int[] real = footprint(level, x, z);
                BlockPos here = new BlockPos(x, real[1], z);
                if (real[1] - real[0] <= MAX_SLOPE + 1) return here;
                if (fallback == null) fallback = here;
            }
        }
        if (fallback != null) return fallback;
        return new BlockPos(from.getX(), footprint(level, from.getX(), from.getZ())[1], from.getZ());
    }

    /** {mínima, máxima} altura real de la planta; genera los chunks antes de leerlos. */
    private static int[] footprint(ServerLevel level, int x, int z) {
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                level.getChunkAt(new BlockPos(x + dx, 0, z + dz));
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz);
                low = Math.min(low, y);
                high = Math.max(high, y);
            }
        }
        // Columna sin terreno (no pasa en Tierra ni Namek): a la altura del mar antes que en el vacío.
        if (high <= level.getMinBuildHeight() + 1) return new int[]{level.getSeaLevel(), level.getSeaLevel()};
        return new int[]{low, high};
    }
}
