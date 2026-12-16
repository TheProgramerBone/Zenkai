package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.DimensionBiomeTables;
import com.hmc.zenkai.worldgen.DimensionBiomeTables.Row;
import com.hmc.zenkai.worldgen.DimensionMap;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.LevelHeightAccessor;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.hmc.zenkai.worldgen.DimensionBiomeTables.ANY;
import static com.hmc.zenkai.worldgen.DimensionBiomeTables.r;

/**
 * Mide repartos de biomas CANDIDATOS de Namek (pantano y bosque de ajisas gigantes) sin registrar los biomas: clasifica el
 * clima de cada punto con una tabla alternativa. Solo se lanza con {@code ./gradlew runDimensionMaps} (namespace
 * {@code zenkai_maps}). Salida: {@code [NamekCandidates]} en el log y mapas en {@code .claude/banco/activo/mapas/}.
 */
@GameTestHolder("zenkai_maps")
@PrefixGameTestTemplate(false)
public final class NamekCandidateGameTests {
    private NamekCandidateGameTests() {}

    private static final double SPIRES = 0.29;
    private static final DimensionBiomeTables.Range NO_SPIRES = r(-1.0, SPIRES);

    /**
     * Tabla de Namek con pantano y bosque gigante. El pantano: franja baja de tierra (islas, orillas) y húmeda. El bosque
     * gigante: tierra interior húmeda dentro de una banda de temperatura propia (la temperatura no significa calor en
     * Namek: reserva zonas, como las agujas). Las filas no se solapan.
     */
    private static List<Row> table(double swampHum, double swampContMax, double forestHum, double giantTempMin) {
        return table(swampHum, swampContMax, forestHum, giantTempMin, -0.22, -0.08);
    }

    /** {@code shoreLo}/{@code shoreHi}: banda de continentalidad de la orilla; {@code shoreHi} es también donde empieza la tierra. */
    private static List<Row> table(double swampHum, double swampContMax, double forestHum, double giantTempMin,
                                   double shoreLo, double shoreHi) {
        List<Row> t = new ArrayList<>();
        t.add(new Row("zenkai:namek_ocean", ANY, ANY, r(-1.2, -0.45), ANY, ANY, ANY, 0.0));
        t.add(new Row("zenkai:namek_ocean", NO_SPIRES, ANY, r(-0.45, shoreLo), ANY, ANY, ANY, 0.0));
        t.add(new Row("zenkai:namek_shore", NO_SPIRES, ANY, r(shoreLo, shoreHi), ANY, ANY, ANY, 0.0));
        t.add(new Row("zenkai:namek_hills", ANY, ANY, r(shoreHi, 1.0), r(-1.0, -0.26), ANY, ANY, 0.0));
        t.add(new Row("zenkai:namek_spires", r(SPIRES, 1.0), ANY, r(-0.45, shoreHi), ANY, ANY, ANY, 0.0));
        t.add(new Row("zenkai:namek_spires", r(SPIRES, 1.0), ANY, r(shoreHi, 1.0), r(-0.26, 1.0), ANY, ANY, 0.0));
        double c0 = shoreHi;
        // Franja baja: pantano si es húmeda; el resto, bosque o llanura por el umbral de humedad.
        t.add(row("namek_swamp", NO_SPIRES, r(swampHum, 1.0), r(c0, swampContMax)));
        if (swampHum > forestHum) t.add(row("namek_forest", NO_SPIRES, r(forestHum, swampHum), r(c0, swampContMax)));
        t.add(row("namek_plains", NO_SPIRES, r(-1.0, Math.min(forestHum, swampHum)), r(c0, swampContMax)));
        // Interior: todo lo húmedo es bosque; en la banda cálida, bosque gigante.
        var warm = r(giantTempMin, SPIRES);
        var cool = r(-1.0, giantTempMin);
        var inland = r(swampContMax, 1.0);
        t.add(row("namek_giant_forest", warm, r(forestHum, 1.0), inland));
        t.add(row("namek_plains", warm, r(-1.0, forestHum), inland));
        t.add(row("namek_forest", cool, r(forestHum, 1.0), inland));
        t.add(row("namek_plains", cool, r(-1.0, forestHum), inland));
        return t;
    }

    /** Humedad y temperatura de Namek con otro octavo inicial (las amplitudes son las de {@code NamekTerrain}). */
    private static java.util.Map<ResourceKey<net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters>,
            net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters> noises(int humidityOctave, int temperatureOctave) {
        return java.util.Map.of(
                ResourceKey.create(Registries.NOISE, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek/humidity")),
                new net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters(humidityOctave, 1.0, 0.5),
                ResourceKey.create(Registries.NOISE, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek/temperature")),
                new net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters(temperatureOctave, 1.0, 0.5));
    }

    private static Row row(String biome, DimensionBiomeTables.Range temp, DimensionBiomeTables.Range hum,
                            DimensionBiomeTables.Range cont) {
        return new Row("zenkai:" + biome, temp, hum, cont, r(-0.26, 1.0), ANY, ANY, 0.0);
    }

    @GameTest(templateNamespace = "zenkai_maps", template = "empty", timeoutTicks = 100_000)
    public static void measureNamekCandidates(GameTestHelper helper) throws IOException {
        var server = helper.getLevel().getServer();
        long seed = 62890840L;
        ResourceKey<LevelStem> key = ResourceKey.create(Registries.LEVEL_STEM,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek"));
        Path out = FMLPaths.GAMEDIR.get().toAbsolutePath().normalize().getParent().resolve(".claude/banco/activo/mapas");
        // «real» = la tabla cargada (control: debe dar lo mismo que «x3»); el resto, candidatos a medir.
        // Octavo inicial de cada ruido de clima: -8 = onda de unos 256 bloques, -10 = unos 1024.
        List<Row> base = table(0.10, 0.06, 0.00, -0.15);
        Object[][] variants = {
                {"x3", base, noises(-8, -9)},
                {"n1_hum9", base, noises(-9, -9)},
                {"n2_hum10", base, noises(-10, -9)},
                {"n3_hum10_temp10", base, noises(-10, -10)},
                {"n4_hum11_temp11", base, noises(-11, -11)},
        };
        for (Object[] v : variants) {
            @SuppressWarnings("unchecked") List<Row> rows = (List<Row>) v[1];
            @SuppressWarnings("unchecked") var noises = (java.util.Map<ResourceKey<net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters>,
                    net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters>) v[2];
            Zenkai.LOGGER.info("[NamekCandidates] {} -> {}", v[0],
                    DimensionMap.render(server, key, seed, 512, 8, out, rows, "_" + v[0], noises));
        }
        helper.succeed();
    }

    /**
     * Qué parte del SUBSUELO (desde la profundidad de cueva hasta Y -56) ocupa cada bioma de cueva, para varios umbrales de
     * mancha. Es con lo que se elige {@link DimensionBiomeTables#CAVE_PATCH}. Salida: {@code [NamekCaves]}.
     */
    @GameTest(templateNamespace = "zenkai_maps", template = "empty", timeoutTicks = 100_000)
    public static void measureNamekCaves(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        ResourceKey<LevelStem> key = ResourceKey.create(Registries.LEVEL_STEM,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek"));
        LevelStem stem = com.hmc.zenkai.worldgen.BiomeProbe.loadStem(server, key);
        NoiseBasedChunkGenerator gen = (NoiseBasedChunkGenerator) stem.generator();
        var type = stem.type().value();
        LevelHeightAccessor height = LevelHeightAccessor.create(type.minY(), type.height());
        double[] patches = {0.10, 0.15, 0.20, 0.25, 0.30};
        for (long seed : new long[]{62890840L, 424242L, 1L}) {
            RandomState random = RandomState.create(gen.generatorSettings().value(),
                    server.registryAccess().lookupOrThrow(Registries.NOISE), seed);
            var lists = new ArrayList<net.minecraft.world.level.biome.Climate.ParameterList<String>>();
            var counts = new ArrayList<java.util.Map<String, Integer>>();
            for (double p : patches) {
                lists.add(DimensionMap.candidateList(DimensionBiomeTables.withCaves(DimensionBiomeTables.NAMEK_SURFACE, p)));
                counts.add(new java.util.TreeMap<>());
            }
            int total = 0;
            for (int x = -3072; x < 3072; x += 24) {
                for (int z = -3072; z < 3072; z += 24) {
                    int floor = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, random);
                    for (int y = floor - 28; y >= -56; y -= 16) {
                        var t = random.sampler().sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
                        total++;
                        for (int i = 0; i < patches.length; i++) counts.get(i).merge(lists.get(i).findValue(t), 1, Integer::sum);
                    }
                }
            }
            for (int i = 0; i < patches.length; i++) {
                StringBuilder sb = new StringBuilder();
                int caves = 0;
                for (var e : counts.get(i).entrySet()) {
                    if (!e.getKey().endsWith("_cave")) continue;
                    caves += e.getValue();
                    sb.append(String.format(Locale.ROOT, "  %s %.1f%%", e.getKey(), 100.0 * e.getValue() / total));
                }
                Zenkai.LOGGER.info("[NamekCaves] seed {} umbral {}: total {}% |{}", seed, f(patches[i]),
                        String.format(Locale.ROOT, "%.1f", 100.0 * caves / total), sb);
            }
        }
        helper.succeed();
    }

    /** Percentiles de humedad, temperatura, continentalidad y erosión sobre tierra, para calibrar los umbrales. */
    private static void climateStats(net.minecraft.server.MinecraftServer server, ResourceKey<LevelStem> key, long seed) {
        LevelStem stem = com.hmc.zenkai.worldgen.BiomeProbe.loadStem(server, key);
        NoiseBasedChunkGenerator gen = (NoiseBasedChunkGenerator) stem.generator();
        var type = stem.type().value();
        LevelHeightAccessor height = LevelHeightAccessor.create(type.minY(), type.height());
        RandomState random = RandomState.create(gen.generatorSettings().value(),
                server.registryAccess().lookupOrThrow(Registries.NOISE), seed);
        List<double[]> land = new ArrayList<>();
        for (int x = -2000; x <= 2000; x += 32) {
            for (int z = -2000; z <= 2000; z += 32) {
                int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, random);
                var t = random.sampler().sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
                double cont = Climate(t.continentalness());
                if (cont < -0.11) continue;
                land.add(new double[]{Climate(t.humidity()), Climate(t.temperature()), cont, Climate(t.erosion())});
            }
        }
        String[] names = {"humedad", "temperatura", "continentalidad", "erosión"};
        for (int i = 0; i < 4; i++) {
            final int a = i;
            double[] v = land.stream().mapToDouble(d -> d[a]).sorted().toArray();
            Zenkai.LOGGER.info("[NamekCandidates] tierra, {} ({} puntos): p5={} p25={} p50={} p75={} p95={}", names[i], v.length,
                    f(v[v.length / 20]), f(v[v.length / 4]), f(v[v.length / 2]), f(v[v.length * 3 / 4]), f(v[v.length * 19 / 20]));
        }
    }

    private static double Climate(long q) {
        return net.minecraft.world.level.biome.Climate.unquantizeCoord(q);
    }

    private static String f(double v) {
        return String.format(Locale.ROOT, "%.2f", v);
    }
}
