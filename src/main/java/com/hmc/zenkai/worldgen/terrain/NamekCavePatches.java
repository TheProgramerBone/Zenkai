package com.hmc.zenkai.worldgen.terrain;

import com.hmc.zenkai.worldgen.DimensionBiomeTables;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manchas de cueva de Namek por celdas (rework de la 1d, 2026-12-16). Un umbral sobre un ruido no puede prometer separación
 * entre manchas ni un solo tipo de cueva por mancha; esto sí: cada celda de la rejilla propone como mucho una mancha
 * (centro, radio y prioridad salidos de la seed), una propuesta se descarta si otra de más prioridad le queda a menos de
 * {@link Config#gap} bloques, y el tipo se decide UNA vez por mancha con lo que hay en la superficie.
 */
public final class NamekCavePatches {

    public enum Type { NEST, FLOODED, CRYSTAL }

    /**
     * @param cell   lado de la celda de la rejilla, en bloques
     * @param chance probabilidad de que una celda proponga mancha
     * @param minR   radio mínimo, en bloques, antes de deformar el borde
     * @param maxR   radio máximo, en bloques, antes de deformar el borde
     * @param gap    bloques de cueva normal garantizados entre dos manchas
     */
    public record Config(int cell, double chance, double minR, double maxR, double gap) {}

    /**
     * El reparto aprobado (2026-12-16, «equilibrada»): manchas de ~500 bloques, ~500 de cueva normal hasta la vecina y ~10,5 %
     * del subsuelo, medido en 5 seeds. Re-medir con {@code measureNamekCavePatches}.
     */
    public static final Config CONFIG = new Config(560, 1.0, 210, 310, 230);

    /** Cuánto puede salirse o meterse el borde, en fracción del radio. */
    private static final double WARP = 0.18;

    // Con los mismos cortes que la tabla de biomas de superficie.
    private static final double SPIRES = DimensionBiomeTables.SPIRES;
    private static final double LAND = DimensionBiomeTables.LAND_START;
    private static final double SWAMP_COAST = DimensionBiomeTables.SWAMP_COAST;
    private static final double SWAMP_HUMIDITY = DimensionBiomeTables.SWAMP_HUMIDITY;
    private static final double DEEP_SEA = -0.45;
    private static final double HILLS_EROSION = -0.26;

    private record Patch(double x, double z, double radius, long priority) {}

    private static final Patch NONE = new Patch(0, 0, 0, 0);

    private final Config config;
    private final NormalNoise noise;
    private final DensityFunction continents, erosion, temperature, humidity;
    private final Map<Long, Patch> proposals = new ConcurrentHashMap<>();
    private final Map<Long, Patch> accepted = new ConcurrentHashMap<>();
    private final Map<Long, Type> types = new ConcurrentHashMap<>();

    public NamekCavePatches(Config config, NormalNoise noise, DensityFunction continents, DensityFunction erosion,
                            DensityFunction temperature, DensityFunction humidity) {
        this.config = config;
        this.noise = noise;
        this.continents = continents;
        this.erosion = erosion;
        this.temperature = temperature;
        this.humidity = humidity;
    }

    /** Centro y tipo de una mancha. */
    public record Center(int x, int z, Type type) {}

    /** El tipo de la mancha que contiene la columna, o null si ahí la cueva es la normal. */
    public Type at(int x, int z) {
        Center c = centerAt(x, z);
        return c == null ? null : c.type;
    }

    /** La mancha que contiene la columna, o null. */
    public Center centerAt(int x, int z) {
        int cx = Math.floorDiv(x, config.cell), cz = Math.floorDiv(z, config.cell);
        int reach = (int) Math.ceil(config.maxR * (1 + WARP) / config.cell);
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                Patch p = patch(cx + dx, cz + dz);
                if (p == NONE) continue;
                double d = Math.hypot(x - p.x, z - p.z);
                if (d > p.radius * (1 + WARP)) continue;
                double wobble = Math.clamp(noise.getValue(x * 2.5, 977.0, z * 2.5) * 1.6, -1.0, 1.0);
                if (d < p.radius * (1 + WARP * wobble)) {
                    int ox = cx + dx, oz = cz + dz;
                    return new Center((int) p.x, (int) p.z, types.computeIfAbsent(key(ox, oz), k -> classify(p)));
                }
            }
        }
        return null;
    }

    private Patch patch(int cx, int cz) {
        return accepted.computeIfAbsent(key(cx, cz), k -> {
            Patch mine = proposal(cx, cz);
            if (mine == NONE) return NONE;
            int reach = (int) Math.ceil((2 * config.maxR * (1 + WARP) + config.gap) / config.cell);
            for (int dx = -reach; dx <= reach; dx++) {
                for (int dz = -reach; dz <= reach; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    Patch other = proposal(cx + dx, cz + dz);
                    if (other == NONE || other.priority < mine.priority) continue;
                    double min = (mine.radius + other.radius) * (1 + WARP) + config.gap;
                    if (Math.hypot(mine.x - other.x, mine.z - other.z) < min) return NONE;
                }
            }
            return mine;
        });
    }

    private Patch proposal(int cx, int cz) {
        return proposals.computeIfAbsent(key(cx, cz), k -> {
            // La seed del mundo entra por el ruido: sus bits en un punto propio de la celda son el dado.
            long h = mix(Double.doubleToLongBits(noise.getValue(cx * 311.7 + 0.37, 4099.0, cz * 269.3 + 0.61)) ^ k);
            if (unit(h) >= config.chance) return NONE;
            long a = mix(h + 1), b = mix(h + 2), c = mix(h + 3);
            return new Patch((cx + unit(a)) * config.cell, (cz + unit(b)) * config.cell,
                    config.minR + unit(c) * (config.maxR - config.minR), mix(h + 4));
        });
    }

    /** Voto de nueve puntos (centro y un anillo): que un islote en el centro no decida por la mancha entera. */
    private Type classify(Patch p) {
        int[] votes = new int[Type.values().length];
        votes[surfaceType(p.x, p.z).ordinal()]++;
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            votes[surfaceType(p.x + Math.cos(a) * p.radius * 0.6, p.z + Math.sin(a) * p.radius * 0.6).ordinal()]++;
        }
        Type best = surfaceType(p.x, p.z);
        for (Type t : Type.values()) {
            if (votes[t.ordinal()] > votes[best.ordinal()]) best = t;
        }
        return best;
    }

    private Type surfaceType(double x, double z) {
        var point = new DensityFunction.SinglePointContext((int) x, 0, (int) z);
        double land = continents.compute(point);
        if (land < DEEP_SEA) return Type.FLOODED;
        if (land >= LAND && erosion.compute(point) < HILLS_EROSION) return Type.CRYSTAL;
        if (temperature.compute(point) >= SPIRES) return Type.CRYSTAL;
        if (land < LAND) return Type.FLOODED;
        if (land < SWAMP_COAST && humidity.compute(point) >= SWAMP_HUMIDITY) return Type.FLOODED;
        return Type.NEST;
    }

    private static long key(int x, int z) {
        return (long) x << 32 ^ (z & 0xFFFFFFFFL);
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    private static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
