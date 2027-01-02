package com.hmc.zenkai.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.hmc.zenkai.worldgen.terrain.NamekCavePatches;
import com.hmc.zenkai.worldgen.terrain.NamekCavePatchesFunction;

import java.util.List;

/**
 * Reparto de biomas de las dimensiones propias como TABLA legible (herramienta interna, 2026-12-10; ver
 * Guía: mundo/worldgen.md, «Herramientas de dimensiones»). El datagen ({@code datagen/DimensionBiomeTableProvider}) escribe con
 * ella {@code data/zenkai/dimension/namek.json} y {@code otherworld.json}; antes esos {@code parameters} se editaban a mano.
 *
 * <p>Cada fila es un bioma con su rango en cada eje de clima, en el orden de vanilla: temperatura, humedad,
 * continentalidad, erosión, profundidad, rareza y {@code offset}. La salida de esta tanda es IDÉNTICA a los JSON que
 * había (lo afirma {@code DimensionBiomeTableGameTests}): no cambia ningún mundo. Para rediseñar una dimensión se tocan
 * estas filas y se mide con la sonda; las trampas de {@code worldgen.md} (orden de features, {@code default_block}) no
 * dependen de esta tabla, que solo reparte biomas.
 *
 * <p>No es una API pública: si un addon necesitara añadir biomas a estas dimensiones, mirar antes si Biolith lo cubre.
 */
public final class DimensionBiomeTables {
    private DimensionBiomeTables() {}

    /** Rango [min, max] de un eje. */
    public record Range(double min, double max) {}

    public static Range r(double min, double max) {
        return new Range(min, max);
    }

    /** Rango completo de un eje: el bioma no depende de él. */
    public static final Range ANY = r(-1.0, 1.0);

    public record Row(String biome, Range temperature, Range humidity, Range continentalness,
                      Range erosion, Range depth, Range weirdness, double offset) {}

    /** Una dimensión: su id de archivo, su {@code dimension_type}, su {@code noise_settings} y sus filas. */
    public record Dimension(String name, String type, String settings, List<Row> rows) {}

    //                                bioma                     temperatura      humedad         continentalidad     erosión          prof.    rareza  offset
    /**
     * Temperatura a partir de la cual salen los campos de agujas (en Namek la temperatura no significa calor: es la mancha
     * que reserva esas zonas). Ocupan llanura y mar poco hondo; las mesetas y el mar abierto no cambian.
     */
    public static final double SPIRES = 0.29;
    private static final Range NO_SPIRES = r(-1.0, SPIRES);

    /**
     * Pantano y bosque de ajisas gigantes (2026-12-15, variante «x3» medida con {@code NamekCandidateGameTests}, seed 62890840:
     * pantano 5,8 %, bosque gigante 6,2 %, bosque 6,9 %, llanura 21,5 %). Las filas NO se solapan: con un empate de fitness el
     * árbol de vanilla elige una cualquiera, no la primera. El pantano es la franja baja de tierra (continentalidad hasta
     * {@link #SWAMP_COAST}) y húmeda; el bosque gigante, el bosque de la banda de temperatura {@link #GIANT_TEMP} (la
     * temperatura no significa calor en Namek: reserva zonas, como las agujas). Todo lo húmedo (≥ 0) es bosque.
     */
    public static final double SWAMP_COAST = 0.06;
    public static final double SWAMP_HUMIDITY = 0.10;
    private static final double GIANT_TEMP = -0.15;
    private static final Range WARM = r(GIANT_TEMP, SPIRES);
    private static final Range COOL = r(-1.0, GIANT_TEMP);
    /**
     * Banda de la orilla (2026-12-15, medida con NamekCandidateGameTests): con -0,19 a -0,11 salían 1037 parches y el 82 % del
     * área de orilla en motas de menos de 128×128 bloques; ensanchada, la orilla es una franja continua. {@link #LAND_START}
     * es donde acaba la orilla y empieza la tierra (todas las filas de tierra arrancan ahí).
     */
    private static final double SHORE_START = -0.22;
    public static final double LAND_START = -0.08;
    private static final Range COAST_BAND = r(LAND_START, SWAMP_COAST);
    private static final Range INLAND = r(SWAMP_COAST, 1.0);
    private static final Range DRY = r(-1.0, 0.0);
    private static final Range DAMP = r(0.0, 1.0);

    /** Reparto de la SUPERFICIE de Namek, sin cuevas. La tabla real es {@link #NAMEK}, que le añade las manchas de cueva. */
    public static final List<Row> NAMEK_SURFACE = List.of(
            new Row("zenkai:namek_ocean",  ANY,               ANY,          r(-1.2, -0.45),  ANY,             ANY,     ANY,    0.0),
            new Row("zenkai:namek_ocean",  NO_SPIRES,         ANY,          r(-0.45, SHORE_START), ANY,        ANY,     ANY,    0.0),
            new Row("zenkai:namek_shore",  NO_SPIRES,         ANY,          r(SHORE_START, LAND_START), ANY,   ANY,     ANY,    0.0),
            new Row("zenkai:namek_hills",  ANY,               ANY,          r(LAND_START, 1.0), r(-1.0, -0.26),  ANY,     ANY,    0.0),
            new Row("zenkai:namek_spires", r(SPIRES, 1.0),    ANY,          r(-0.45, LAND_START), ANY,        ANY,     ANY,    0.0),
            new Row("zenkai:namek_spires", r(SPIRES, 1.0),    ANY,          r(LAND_START, 1.0),   r(-0.26, 1.0),   ANY,     ANY,    0.0),
            // Franja baja: pantano (≥ 0,10), bosque (0 a 0,10) o llanura.
            new Row("zenkai:namek_swamp",  NO_SPIRES,         r(SWAMP_HUMIDITY, 1.0), COAST_BAND, r(-0.26, 1.0), ANY, ANY,   0.0),
            new Row("zenkai:namek_forest", NO_SPIRES,         r(0.0, SWAMP_HUMIDITY), COAST_BAND, r(-0.26, 1.0), ANY, ANY,   0.0),
            new Row("zenkai:namek_plains", NO_SPIRES,         DRY,          COAST_BAND,      r(-0.26, 1.0),   ANY,     ANY,    0.0),
            // Interior: banda cálida = bosque gigante; banda fría = bosque normal.
            new Row("zenkai:namek_giant_forest", WARM,        DAMP,         INLAND,          r(-0.26, 1.0),   ANY,     ANY,    0.0),
            new Row("zenkai:namek_plains", WARM,              DRY,          INLAND,          r(-0.26, 1.0),   ANY,     ANY,    0.0),
            new Row("zenkai:namek_forest", COOL,              DAMP,         INLAND,          r(-0.26, 1.0),   ANY,     ANY,    0.0),
            new Row("zenkai:namek_plains", COOL,              DRY,          INLAND,          r(-0.26, 1.0),   ANY,     ANY,    0.0));

    /** Desde esta profundidad (≈ 25 bloques bajo el suelo de la columna) puede haber bioma de cueva. */
    public static final double CAVE_DEPTH = 0.2;

    /**
     * Tipos de mancha que generan. La de cristal está RETIRADA (el usuario la retomará): sus manchas siguen calculándose,
     * para no mover las de los demás tipos, pero por dentro son cueva normal. Su bioma, geoda y colgante se borraron el
     * 2026-12-17 (están en la historia de git); al rehacerla: registrar el bioma, añadir {@code CRYSTAL} aquí y runData.
     */
    public static final java.util.Set<NamekCavePatches.Type> GENERATED_CAVES =
            java.util.Set.of(NamekCavePatches.Type.NEST, NamekCavePatches.Type.FLOODED);

    public static final Dimension NAMEK = new Dimension("namek", "zenkai:namek_type", "zenkai:namek_noise",
            withCaves(NAMEK_SURFACE));

    private static final String ROOT_CAVE = "zenkai:namek_root_cave";

    /** El bioma de cueva de cada tipo de mancha. */
    public static String caveBiome(NamekCavePatches.Type type) {
        return switch (type) {
            case NEST -> "zenkai:namek_nest_cave";
            case FLOODED -> "zenkai:namek_flooded_cave";
            case CRYSTAL -> "zenkai:namek_crystal_cave";
        };
    }

    /**
     * Parte cada fila de superficie en filas que no se solapan: fuera de cualquier mancha, dentro y arriba (el bioma de
     * superficie) y dentro y abajo (una fila por tipo de mancha). Qué mancha es cada columna llega por el eje de rareza
     * ({@link NamekCavePatchesFunction}), así que el tipo no depende del bioma de arriba. Profundidad y rareza pasan a [-2, 2]
     * en TODAS las filas: el eje de profundidad llega a ~1,5 bajo una meseta y con [-1, 1] las filas enteras pagarían distancia.
     */
    public static List<Row> withCaves(List<Row> surface) {
        Range full = r(-2.0, 2.0);
        var types = NamekCavePatches.Type.values();
        double patch = NamekCavePatchesFunction.band(types[0]);
        List<Row> out = new java.util.ArrayList<>();
        for (Row s : surface) {
            // Fuera de las manchas, lo hondo de los bosques es la cueva de raíces: las raíces de arriba, sin reparto aparte.
            boolean forest = s.biome().equals("zenkai:namek_forest") || s.biome().equals("zenkai:namek_giant_forest");
            if (forest) {
                out.add(at(s, s.biome(), r(-2.0, CAVE_DEPTH), r(-2.0, patch)));
                out.add(at(s, ROOT_CAVE, r(CAVE_DEPTH, 2.0), r(-2.0, patch)));
            } else {
                out.add(at(s, s.biome(), full, r(-2.0, patch)));
            }
            out.add(at(s, s.biome(), r(-2.0, CAVE_DEPTH), r(patch, 2.0)));
            for (int i = 0; i < types.length; i++) {
                double max = i + 1 < types.length ? NamekCavePatchesFunction.band(types[i + 1]) : 2.0;
                String below = GENERATED_CAVES.contains(types[i]) ? caveBiome(types[i]) : forest ? ROOT_CAVE : s.biome();
                out.add(at(s, below, r(CAVE_DEPTH, 2.0), r(NamekCavePatchesFunction.band(types[i]), max)));
            }
        }
        return List.copyOf(out);
    }

    private static Row at(Row s, String biome, Range depth, Range weirdness) {
        return new Row(biome, s.temperature(), s.humidity(), s.continentalness(), s.erosion(), depth, weirdness, s.offset());
    }

    /** Otherworld: la superficie (depth < -0.5) es un solo bioma; el HFIL de abajo se reparte por temperatura y humedad. */
    public static final Dimension OTHERWORLD = new Dimension("otherworld", "zenkai:otherworld_type", "zenkai:otherworld_noise", List.of(
            new Row("zenkai:otherworld",         ANY,             ANY,            ANY, ANY, r(-1.0, -0.5), ANY, 0.0),
            new Row("zenkai:hfil_frozen_lake",   r(-1.0, -0.55),  ANY,            ANY, ANY, r(-0.5, 1.0),  ANY, 0.0),
            new Row("zenkai:hfil_needle_wastes", r(-0.55, -0.15), ANY,            ANY, ANY, r(-0.5, 1.0),  ANY, 0.0),
            new Row("zenkai:hfil_blood_shore",   r(-0.15, 0.4),   r(-0.35, 1.0),  ANY, ANY, r(-0.5, 1.0),  ANY, 0.0),
            new Row("zenkai:hfil_janemba_rift",  r(-0.15, 0.4),   r(-1.0, -0.35), ANY, ANY, r(-0.5, 1.0),  ANY, 0.0),
            new Row("zenkai:hfil_cinder_dunes",  r(0.4, 1.0),     ANY,            ANY, ANY, r(-0.5, 1.0),  ANY, 0.0)));

    public static final List<Dimension> ALL = List.of(NAMEK, OTHERWORLD);

    /** El JSON entero de la dimensión ({@code data/zenkai/dimension/<name>.json}). */
    public static JsonObject toJson(Dimension dim) {
        JsonArray biomes = new JsonArray();
        for (Row row : dim.rows()) {
            JsonObject params = new JsonObject();
            params.add("temperature", range(row.temperature()));
            params.add("humidity", range(row.humidity()));
            params.add("continentalness", range(row.continentalness()));
            params.add("erosion", range(row.erosion()));
            params.add("depth", range(row.depth()));
            params.add("weirdness", range(row.weirdness()));
            params.addProperty("offset", row.offset());
            JsonObject entry = new JsonObject();
            entry.addProperty("biome", row.biome());
            entry.add("parameters", params);
            biomes.add(entry);
        }
        JsonObject source = new JsonObject();
        source.addProperty("type", "minecraft:multi_noise");
        source.add("biomes", biomes);
        JsonObject generator = new JsonObject();
        generator.addProperty("type", "minecraft:noise");
        generator.addProperty("settings", dim.settings());
        generator.add("biome_source", source);
        JsonObject root = new JsonObject();
        root.addProperty("type", dim.type());
        root.add("generator", generator);
        return root;
    }

    private static JsonArray range(Range r) {
        JsonArray a = new JsonArray();
        a.add(r.min());
        a.add(r.max());
        return a;
    }
}
