package com.hmc.zenkai.worldgen.terrain;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.CubicSpline;
import net.minecraft.util.ToFloatFunction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseRouter;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.List;

/**
 * Piezas comunes para el relieve de una dimensión propia (2026-12-14; ver {@code .claude/docs/mundo/worldgen.md},
 * «Herramientas de dimensiones»). La dimensión describe su forma como una ALTURA en bloques por columna y esta clase la
 * convierte en un {@code noise_settings} completo: resolución de vanilla, cuevas de ruido de vanilla, acuíferos y la
 * superficie preliminar. Receta de referencia: {@link NamekTerrain}.
 */
public final class TerrainKit {

    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;
    /** Densidad por bloque de distancia a la superficie. Fija dónde empiezan las cuevas de queso (unos 16 bloques abajo). */
    private static final double SLOPE = 0.1;

    private final HolderGetter<DensityFunction> functions;
    private final HolderGetter<NormalNoise.NoiseParameters> noises;

    public TerrainKit(HolderGetter<DensityFunction> functions, HolderGetter<NormalNoise.NoiseParameters> noises) {
        this.functions = functions;
        this.noises = noises;
    }

    /** Función de densidad ya registrada (propia o de vanilla). */
    public DensityFunction function(ResourceKey<DensityFunction> key) {
        return new DensityFunctions.HolderHolder(functions.getOrThrow(key));
    }

    private DensityFunction vanilla(String path) {
        return function(ResourceKey.create(Registries.DENSITY_FUNCTION, ResourceLocation.withDefaultNamespace(path)));
    }

    /** Ruido horizontal con la distorsión de dominio de vanilla, cacheado por columna. */
    public DensityFunction noise2d(ResourceKey<NormalNoise.NoiseParameters> key) {
        return DensityFunctions.flatCache(DensityFunctions.shiftedNoise2d(
                vanilla("shift_x"), vanilla("shift_z"), 1.0, noises.getOrThrow(key)));
    }

    public DensityFunction noise3d(ResourceKey<NormalNoise.NoiseParameters> key, double xzScale, double yScale) {
        return DensityFunctions.noise(noises.getOrThrow(key), xzScale, yScale);
    }

    /**
     * Curva por puntos {@code entrada, salida, entrada, salida...}. Entre dos puntos pasa suave y en cada uno queda plana,
     * así que dos puntos juntos en la entrada con salidas muy distintas dan un acantilado y dos con la misma salida, una
     * meseta.
     *
     * @param input función YA registrada (la coordenada de un spline va por referencia)
     */
    public DensityFunction curve(ResourceKey<DensityFunction> input, double... points) {
        var coordinate = new DensityFunctions.Spline.Coordinate(functions.getOrThrow(input));
        CubicSpline.Builder<DensityFunctions.Spline.Point, DensityFunctions.Spline.Coordinate> builder =
                CubicSpline.builder(coordinate, ToFloatFunction.IDENTITY);
        for (int i = 0; i < points.length; i += 2) {
            builder.addPoint((float) points[i], (float) points[i + 1]);
        }
        return DensityFunctions.spline(builder.build());
    }

    /** La Y del bloque como función. */
    private static DensityFunction y() {
        return DensityFunctions.yClampedGradient(MIN_Y, MIN_Y + HEIGHT, MIN_Y, MIN_Y + HEIGHT);
    }

    /** {@code (altura - y) / divisor}: cero en la superficie, positivo hacia abajo. */
    public static DensityFunction depth(DensityFunction height, double divisor) {
        return DensityFunctions.mul(DensityFunctions.constant(1.0 / divisor),
                DensityFunctions.add(height, DensityFunctions.mul(DensityFunctions.constant(-1.0), y())));
    }

    /**
     * Ajustes completos de una dimensión.
     *
     * @param weirdness   eje de rareza del clima; no toca la forma (cero si la dimensión no lo usa)
     * @param height      altura del suelo en bloques, por columna
     * @param jitter      desplazamiento 3D de la superficie en bloques (voladizos); puede ser cero
     * @param preliminary altura aproximada para la superficie preliminar: la regla de superficie solo pinta por encima de
     *                    ella menos unos 8 bloques. Debe quedar POR DEBAJO del suelo real en el borde de un acantilado (no
     *                    incluir ahí las mesetas) o el pie sale en piedra pelada
     */
    public NoiseGeneratorSettings build(DensityFunction height, DensityFunction jitter, DensityFunction preliminary,
                                        DensityFunction continents, DensityFunction erosion, DensityFunction temperature,
                                        DensityFunction humidity, DensityFunction weirdness, BlockState stone, BlockState fluid,
                                        SurfaceRules.RuleSource surface, int seaLevel) {
        DensityFunction terrain = depth(DensityFunctions.add(height, jitter), 1.0 / SLOPE);
        NoiseRouter router = new NoiseRouter(
                noise3d(Noises.AQUIFER_BARRIER, 1.0, 0.5),
                noise3d(Noises.AQUIFER_FLUID_LEVEL_FLOODEDNESS, 1.0, 0.67),
                noise3d(Noises.AQUIFER_FLUID_LEVEL_SPREAD, 1.0, 0.7142857142857143),
                noise3d(Noises.AQUIFER_LAVA, 1.0, 1.0),
                temperature,
                humidity,
                continents,
                erosion,
                depth(height, 128.0),
                weirdness,
                slide(depth(preliminary, 1.0 / SLOPE)),
                finalDensity(terrain),
                DensityFunctions.zero(),
                DensityFunctions.zero(),
                DensityFunctions.zero());
        return new NoiseGeneratorSettings(NoiseSettings.create(MIN_Y, HEIGHT, 1, 2), stone, fluid, router, surface,
                List.of(), seaLevel, false, true, false, false);
    }

    /** Cierre del mundo por abajo (suelo macizo) y por arriba (aire), como vanilla. */
    private static DensityFunction slide(DensityFunction density) {
        DensityFunction top = DensityFunctions.lerp(
                DensityFunctions.yClampedGradient(MIN_Y + HEIGHT - 16, MIN_Y + HEIGHT, 1.0, 0.0), -0.078125, density);
        return DensityFunctions.lerp(
                DensityFunctions.yClampedGradient(MIN_Y, MIN_Y + 24, 0.0, 1.0), 0.1171875, top);
    }

    /** La composición de cuevas del Overworld de vanilla, con {@code terrain} en lugar de sloped_cheese. */
    private DensityFunction finalDensity(DensityFunction terrain) {
        DensityFunction entrances = vanilla("overworld/caves/entrances");
        DensityFunction nearSurface = DensityFunctions.min(terrain,
                DensityFunctions.mul(DensityFunctions.constant(5.0), entrances));

        DensityFunction layer = DensityFunctions.mul(DensityFunctions.constant(4.0),
                noise3d(Noises.CAVE_LAYER, 1.0, 8.0).square());
        DensityFunction cheese = DensityFunctions.add(
                DensityFunctions.add(DensityFunctions.constant(0.27), noise3d(Noises.CAVE_CHEESE, 1.0, 2.0 / 3.0))
                        .clamp(-1.0, 1.0),
                DensityFunctions.add(DensityFunctions.constant(1.5),
                        DensityFunctions.mul(DensityFunctions.constant(-0.64), terrain)).clamp(0.0, 0.5));
        DensityFunction caves = DensityFunctions.min(
                DensityFunctions.min(DensityFunctions.add(layer, cheese), entrances),
                DensityFunctions.add(vanilla("overworld/caves/spaghetti_2d"),
                        vanilla("overworld/caves/spaghetti_roughness_function")));
        DensityFunction pillars = vanilla("overworld/caves/pillars");
        DensityFunction deep = DensityFunctions.max(caves,
                DensityFunctions.rangeChoice(pillars, -1_000_000.0, 0.03,
                        DensityFunctions.constant(-1_000_000.0), pillars));

        DensityFunction shaped = DensityFunctions.rangeChoice(terrain, -1_000_000.0, 1.5625, nearSurface, deep);
        DensityFunction squeezed = DensityFunctions.mul(DensityFunctions.constant(0.64),
                DensityFunctions.interpolated(DensityFunctions.blendDensity(slide(shaped)))).squeeze();
        return DensityFunctions.min(squeezed, vanilla("overworld/caves/noodle"));
    }
}
