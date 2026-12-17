package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModSurfaceRules;
import com.terraformersmc.biolith.api.biome.BiomePlacement;
import com.terraformersmc.biolith.api.biome.sub.BiomeParameterTargets;
import com.terraformersmc.biolith.api.biome.sub.Criterion;
import com.terraformersmc.biolith.api.biome.sub.CriterionBuilder;
import com.terraformersmc.biolith.api.surface.SurfaceGeneration;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;

import java.util.List;

/**
 * Colocación de {@code zenkai:rocky_wasteland} en el Overworld con Biolith (sustituye a la región de TerraBlender,
 * 2026-12-10; historia y cifras en {@code .claude/docs/mundo/worldgen.md}, «Rocky Wasteland (Biolith)»).
 *
 * <p><b>Por qué subbiomas y no {@code BiomePlacement.addOverworld}.</b> {@code addOverworld} mete un punto más en la lista de
 * vecino más cercano de vanilla (leído con javap en Biolith 3.0.12: {@code writeBiomeEntries} lo añade a la misma
 * {@code ParameterList}), o sea, el mismo modelo que hacía salir el bioma en el océano con TerraBlender, y además sin el
 * {@code weight} de región que lo acotaba. Los criterios de subbioma de Biolith, en cambio, son rangos DUROS
 * ({@code ValueCriterion.matches} = {@code InclusiveRange.isValueInRange} sobre el valor de ruido del sitio): no hay
 * distancias que un eje pueda compensar con otro.
 *
 * <p>Así la «zona propia por clima» se queda: es la misma caja de clima de la región vieja, aplicada sobre cualquier bioma
 * de TIERRA que vanilla ponga dentro de ella. Y el candado contra el agua es estructural: el bioma solo sustituye a los
 * padres de {@link #PARENTS}, y ahí no hay ningún océano, playa, río, costa pedregosa, pantano ni bioma de cueva. Donde
 * vanilla pone agua u orilla, Biolith ni siquiera consulta el criterio y queda el bioma vanilla.
 *
 * <p>Capas de defensa, de fuera adentro: (1) caja de clima, con continentalidad {@code >= 0.03} (inicio de MID_INLAND) como
 * umbral duro; (2) lista de padres solo de tierra; (3) {@link ModSurfaceRules} no pinta el bloque rocoso por debajo de Y 57.
 * La sonda {@code RockyWastelandProbeGameTests} mide las tres en las seeds de referencia.
 */
public final class RockyWastelandPlacement {
    private RockyWastelandPlacement() {}

    // ── Caja de clima (re-medida para Biolith el 2026-12-10, sonda RockyWastelandProbeGameTests) ─────────────────────
    // La caja de TerraBlender (WARM..HOT, humedad <= -0.1, EROSION_5, rareza HIGH_SLICE+PEAK) con umbrales duros da
    // 0 celdas en 6 km de la seed 62890840: su área de antes (723 celdas) venía de que el vecino más cercano dejaba ganar
    // puntos fuera de la caja, que es justo lo que la metía en el océano. Medido por eje en esa seed: temperatura >= 0.2
    // pasa el 19 %, EROSION_5 el 3,8 %, rareza alta el 27 %; los cinco a la vez, 0. Se conserva lo que define al bioma
    // (SECO y TIERRA ADENTRO) y se sueltan el calor (el bioma se ve cálido por el temperature 2.0 de su JSON, este eje
    // solo coloca) y la rareza. La erosión se queda fuera de las bandas 0-1 (cumbres: la terraza en escalón de 2026-09)
    // y de la 6 (pantanos y ríos). Resultado medido en la misma seed: 703 celdas (8,0 %), sobre todo plains y savanna.
    /** Temperatura desde NEUTRAL (sin fríos ni nevados). */
    public static final float TEMP_MIN = -0.15f;
    /** Humedad: banda ARID más el hueco seco antes de NEUTRAL (ronda 2 de 2026-09-04). */
    public static final float HUMIDITY_MAX = -0.1f;
    /** Continentalidad desde el inicio de MID_INLAND: umbral DURO, ya no una distancia. */
    public static final float CONTINENTALNESS_MIN = 0.03f;
    /** Erosión: bandas 2 a 5 de vanilla, sin cumbres (0-1) ni la banda de pantanos y ríos (6). */
    public static final float EROSION_MIN = -0.375f;
    public static final float EROSION_MAX = 0.55f;
    /**
     * Profundidad: span continuo para que el bioma baje hasta la mena de katchin (Y -64 a 32). Con TerraBlender el techo
     * era 0.85 por miedo a acercarse a FLOOR (1.0) con el vecino más cercano; con umbrales duros 0.85 dejaba Y -56 fuera
     * del bioma en el 100 % de las columnas, y 1.1 lo deja dentro en el 65-79 % (sonda, 5 seeds, 2026-12-10).
     * <p>El suelo del span llega hasta el techo del mundo (Y 319 es depth -2): vanilla elige la fauna que nace con el terreno
     * mirando el bioma ALLÍ ARRIBA, y con -0.15 el T-Rex del páramo no aparecía nunca.
     */
    public static final float DEPTH_MIN = -4.0f;
    public static final float DEPTH_MAX = 1.1f;

    /**
     * Biomas de TIERRA que rocky_wasteland puede sustituir. Lista blanca a propósito: cualquier bioma que falte aquí
     * (océanos, playas, ríos, costa pedregosa, pantanos, champiñones, cuevas, nevados) nunca se toca. Los húmedos
     * ya los excluye la caja; están por si se ensancha la caja en el futuro sin tocar esta lista.
     */
    public static final List<ResourceKey<Biome>> PARENTS = List.of(
            Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.MEADOW,
            Biomes.FOREST, Biomes.FLOWER_FOREST, Biomes.BIRCH_FOREST, Biomes.OLD_GROWTH_BIRCH_FOREST, Biomes.DARK_FOREST,
            Biomes.CHERRY_GROVE, Biomes.TAIGA, Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA,
            Biomes.SAVANNA, Biomes.SAVANNA_PLATEAU, Biomes.WINDSWEPT_SAVANNA,
            Biomes.DESERT, Biomes.BADLANDS, Biomes.ERODED_BADLANDS, Biomes.WOODED_BADLANDS,
            Biomes.JUNGLE, Biomes.SPARSE_JUNGLE, Biomes.BAMBOO_JUNGLE,
            Biomes.WINDSWEPT_HILLS, Biomes.WINDSWEPT_GRAVELLY_HILLS, Biomes.WINDSWEPT_FOREST,
            Biomes.STONY_PEAKS
    );

    /** Criterio de Biolith equivalente a {@link #inClimateBox}. */
    private static Criterion climateCriterion() {
        return CriterionBuilder.allOf(
                CriterionBuilder.valueMin(BiomeParameterTargets.TEMPERATURE, TEMP_MIN),
                CriterionBuilder.valueMax(BiomeParameterTargets.HUMIDITY, HUMIDITY_MAX),
                CriterionBuilder.valueMin(BiomeParameterTargets.CONTINENTALNESS, CONTINENTALNESS_MIN),
                CriterionBuilder.value(BiomeParameterTargets.EROSION, EROSION_MIN, EROSION_MAX),
                CriterionBuilder.value(BiomeParameterTargets.DEPTH, DEPTH_MIN, DEPTH_MAX));
    }

    /**
     * Copia en Java plano del criterio de Biolith, para la sonda: la sonda no puede pedirle a Biolith el bioma de una
     * seed que no es la del mundo cargado, así que replica esta misma regla sobre la elección de vanilla. Si se cambia
     * {@link #climateCriterion}, cambiar esto igual (los dos leen las mismas constantes).
     */
    public static boolean inClimateBox(Climate.TargetPoint p) {
        float t = Climate.unquantizeCoord(p.temperature());
        float h = Climate.unquantizeCoord(p.humidity());
        float c = Climate.unquantizeCoord(p.continentalness());
        float e = Climate.unquantizeCoord(p.erosion());
        float d = Climate.unquantizeCoord(p.depth());
        return t >= TEMP_MIN && h <= HUMIDITY_MAX && c >= CONTINENTALNESS_MIN
                && e >= EROSION_MIN && e <= EROSION_MAX && d >= DEPTH_MIN && d <= DEPTH_MAX;
    }

    /**
     * Registra el bioma y sus reglas de superficie en Biolith. Va en el setup COMÚN (dentro de {@code enqueueWork}): el
     * bug de 2026-09-04 fue registrar el worldgen en el de cliente, y en un servidor dedicado no aparecía nunca.
     */
    public static void register() {
        Criterion criterion = climateCriterion();
        for (ResourceKey<Biome> parent : PARENTS) {
            BiomePlacement.addSubOverworld(parent, ModBiomes.ROCKY_WASTELAND, criterion);
        }
        SurfaceGeneration.addOverworldSurfaceRules(
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "rules/overworld"),
                ModSurfaceRules.makeRules());
    }
}
