package com.hmc.zenkai.gametest;

import com.hmc.zenkai.util.DevPaths;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.DimensionBiomeTables;
import com.hmc.zenkai.worldgen.DimensionBiomeTables.Row;
import com.hmc.zenkai.worldgen.DimensionMap;
import com.hmc.zenkai.worldgen.terrain.NamekCavePatches;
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
 * {@code zenkai_maps}). Salida: {@code [NamekCandidates]} en el log y mapas en {@code activo/mapas/} del banco ({@link DevPaths}).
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
        Path out = DevPaths.banco(FMLPaths.GAMEDIR.get().toAbsolutePath().normalize().getParent()).resolve("activo/mapas");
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
     * El reparto de manchas de cueva visto en PLANTA: cuántas hay, de qué tamaño, a qué distancia unas de otras y si cada una
     * es de un solo tipo. Compara el reparto cargado («actual») con configs de {@code NamekCavePatches}, sin aplicar nada.
     * Salida: {@code [NamekCavePatches]} en el log y un PNG por candidato (semilla 62890840).
     */
    @GameTest(templateNamespace = "zenkai_maps", template = "empty", timeoutTicks = 100_000)
    public static void measureNamekCavePatches(GameTestHelper helper) throws IOException {
        var server = helper.getLevel().getServer();
        ResourceKey<LevelStem> key = ResourceKey.create(Registries.LEVEL_STEM,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek"));
        LevelStem stem = com.hmc.zenkai.worldgen.BiomeProbe.loadStem(server, key);
        NoiseBasedChunkGenerator gen = (NoiseBasedChunkGenerator) stem.generator();
        var type = stem.type().value();
        LevelHeightAccessor height = LevelHeightAccessor.create(type.minY(), type.height());
        Path out = DevPaths.banco(FMLPaths.GAMEDIR.get().toAbsolutePath().normalize().getParent()).resolve("activo/mapas");
        java.nio.file.Files.createDirectories(out);
        var noiseKey = ResourceKey.create(Registries.NOISE, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek/caves"));

        // «actual» es lo que responde el generador cargado y debe coincidir con la config aprobada; para probar otra, añadirla aquí.
        String[] names = {"actual", "E_equilibrada"};
        NamekCavePatches.Config[] configs = {null, NamekCavePatches.CONFIG};
        long[] seeds = {62890840L, 424242L, 1L, 777L, 20261216L};
        int n = 512, step = 16, half = n * step / 2;
        double[][] sums = new double[names.length][7];

        for (long seed : seeds) {
            RandomState random = RandomState.create(gen.generatorSettings().value(),
                    server.registryAccess().lookupOrThrow(Registries.NOISE), seed);
            int[] floor = new int[n * n];
            java.util.stream.IntStream.range(0, n * n).parallel().forEach(i ->
                    floor[i] = gen.getBaseHeight((i % n) * step - half, (i / n) * step - half,
                            Heightmap.Types.OCEAN_FLOOR_WG, height, random));
            for (int c = 0; c < names.length; c++) {
                NamekCavePatches patches = configs[c] == null ? null
                        : new NamekCavePatches(configs[c], random.getOrCreateNoise(noiseKey), random.router().continents(),
                                random.router().erosion(), random.router().temperature(), random.router().vegetation());
                // Tipo de cueva de cada columna: 0 = normal, 1 = nido, 2 = inundada, 3 = cristal.
                int[] kind = new int[n * n];
                java.util.stream.IntStream.range(0, n * n).parallel().forEach(i -> {
                    int x = (i % n) * step - half, z = (i / n) * step - half;
                    if (patches != null) {
                        var t = patches.at(x, z);
                        kind[i] = t == null ? 0 : t.ordinal() + 1;
                        return;
                    }
                    int y = Math.max(-56, floor[i] - 40);
                    String id = gen.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, random.sampler())
                            .unwrapKey().orElseThrow().location().getPath();
                    kind[i] = !id.endsWith("_cave") ? 0 : id.contains("nest") ? 1 : id.contains("flooded") ? 2 : 3;
                });
                double[] m = patchStats(kind, floor, n, step);
                for (int k = 0; k < m.length; k++) sums[c][k] += m[k] / seeds.length;
                Zenkai.LOGGER.info("[NamekCavePatches] seed {} {}: {}", seed, names[c], describe(m));
                if (seed == seeds[0]) drawPatches(kind, floor, n, out.resolve("cuevas_" + names[c] + ".png"));
            }
        }
        for (int c = 0; c < names.length; c++) {
            Zenkai.LOGGER.info("[NamekCavePatches] MEDIA {}: {}", names[c], describe(sums[c]));
        }
        helper.succeed();
    }

    private static String describe(double[] m) {
        return String.format(Locale.ROOT, "manchas %.0f | diámetro mediano %.0f p90 %.0f | a la vecina %.0f | mezcladas %.0f%% | subsuelo %.1f%% | manchas sueltas (<128) %.0f",
                m[0], m[1], m[2], m[3], m[4], m[5], m[6]);
    }

    /**
     * @return manchas, diámetro equivalente mediano y p90, mediana de la distancia de borde a borde a la mancha más cercana,
     * % de manchas con un segundo tipo en ≥ 10 % de su área, % del subsuelo en cueva de bioma y nº de motas menores de 128.
     */
    private static double[] patchStats(int[] kind, int[] floor, int n, int step) {
        int total = n * n;
        int[] label = new int[total];
        int[] queue = new int[total];
        List<int[]> areas = new ArrayList<>(); // por mancha: celdas de cada tipo, índice 1..3
        for (int start = 0; start < total; start++) {
            if (kind[start] == 0 || label[start] != 0) continue;
            int[] a = new int[4];
            areas.add(a);
            int id = areas.size(), head = 0, tail = 0;
            queue[tail++] = start;
            label[start] = id;
            while (head < tail) {
                int i = queue[head++];
                a[kind[i]]++;
                int x = i % n, z = i / n;
                int[] near = {x > 0 ? i - 1 : -1, x < n - 1 ? i + 1 : -1, z > 0 ? i - n : -1, z < n - 1 ? i + n : -1};
                for (int j : near) {
                    if (j >= 0 && kind[j] != 0 && label[j] == 0) {
                        label[j] = id;
                        queue[tail++] = j;
                    }
                }
            }
        }
        List<Double> diameters = new ArrayList<>();
        int mixed = 0, small = 0;
        for (int[] a : areas) {
            int cells = a[1] + a[2] + a[3];
            double d = 2 * Math.sqrt(cells * (double) step * step / Math.PI);
            if (d < 128) {
                small++;
                continue;
            }
            diameters.add(d);
            if (cells - Math.max(a[1], Math.max(a[2], a[3])) >= cells * 0.10) mixed++;
        }
        diameters.sort(null);

        // Distancia a la vecina: crecimiento simultáneo desde cada mancha; donde se tocan dos frentes está el hueco.
        int[] owner = new int[total];
        int[] dist = new int[total];
        int head = 0, tail = 0;
        for (int i = 0; i < total; i++) {
            if (label[i] == 0) continue;
            int[] a = areas.get(label[i] - 1);
            if (2 * Math.sqrt((a[1] + a[2] + a[3]) * (double) step * step / Math.PI) < 128) continue;
            owner[i] = label[i];
            queue[tail++] = i;
        }
        double[] gaps = new double[areas.size() + 1];
        java.util.Arrays.fill(gaps, Double.MAX_VALUE);
        while (head < tail) {
            int i = queue[head++];
            int x = i % n, z = i / n;
            int[] near = {x > 0 ? i - 1 : -1, x < n - 1 ? i + 1 : -1, z > 0 ? i - n : -1, z < n - 1 ? i + n : -1};
            for (int j : near) {
                if (j < 0) continue;
                if (owner[j] == 0) {
                    owner[j] = owner[i];
                    dist[j] = dist[i] + 1;
                    queue[tail++] = j;
                } else if (owner[j] != owner[i]) {
                    double g = (dist[i] + dist[j]) * (double) step;
                    gaps[owner[i]] = Math.min(gaps[owner[i]], g);
                    gaps[owner[j]] = Math.min(gaps[owner[j]], g);
                }
            }
        }
        List<Double> nearest = new ArrayList<>();
        for (double g : gaps) if (g != Double.MAX_VALUE) nearest.add(g);
        nearest.sort(null);

        long under = 0, cave = 0;
        for (int i = 0; i < total; i++) {
            int span = Math.max(0, floor[i] - 28 + 56);
            under += span;
            if (kind[i] != 0) cave += span;
        }
        int count = diameters.size();
        return new double[]{count,
                count == 0 ? 0 : diameters.get(count / 2), count == 0 ? 0 : diameters.get(count * 9 / 10),
                nearest.isEmpty() ? 0 : nearest.get(nearest.size() / 2),
                count == 0 ? 0 : 100.0 * mixed / count, 100.0 * cave / under, small};
    }

    private static void drawPatches(int[] kind, int[] floor, int n, Path file) throws IOException {
        int[] colors = {0, 0xF0A030, 0x2070E0, 0xD040C0};
        var img = new java.awt.image.BufferedImage(n, n, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < n * n; i++) {
            int rgb = kind[i] != 0 ? colors[kind[i]] : floor[i] < 63 ? 0x3A4A42 : 0x8C9088;
            if (kind[i] != 0 && floor[i] < 63) rgb = (rgb >> 1) & 0x7F7F7F;
            img.setRGB(i % n, i / n, rgb);
        }
        javax.imageio.ImageIO.write(img, "png", file.toFile());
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
