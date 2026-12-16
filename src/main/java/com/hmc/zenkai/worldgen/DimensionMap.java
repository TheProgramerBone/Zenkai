package com.hmc.zenkai.worldgen;

import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.IntStream;

/**
 * Mapas PNG de una dimensión con generador de ruido, SIN generar chunks (herramienta interna, 2026-12-14; se lanza con
 * {@code ./gradlew runDimensionMaps}). Dibuja el relieve sombreado y coloreado por bioma, y un corte vertical a lo largo
 * de z=0. Es el ruido puro: no salen reglas de superficie, carvers ni features (árboles, agujas).
 */
public final class DimensionMap {
    private DimensionMap() {}

    /** @return resumen en texto (área y altura por bioma, cuánto mar) */
    public static String render(MinecraftServer server, ResourceKey<LevelStem> dimension, long seed, int pixels, int step,
                                Path outDir) throws IOException {
        return render(server, dimension, seed, pixels, step, outDir, null, "");
    }

    /**
     * @param rows  tabla de biomas CANDIDATA (null = la que carga la dimensión): permite medir un reparto nuevo sin
     *              registrar sus biomas ni correr {@code runData}; elige la fila más cercana igual que vanilla
     * @param label sufijo del nombre de los PNG
     */
    public static String render(MinecraftServer server, ResourceKey<LevelStem> dimension, long seed, int pixels, int step,
                                Path outDir, java.util.List<DimensionBiomeTables.Row> rows, String label) throws IOException {
        return render(server, dimension, seed, pixels, step, outDir, rows, label, Map.of());
    }

    /**
     * @param noiseOverrides ruidos que SUSTITUYEN a los registrados solo en esta medición (p. ej. la humedad con otra escala):
     *                       permite probar el tamaño de las manchas de clima sin tocar {@code NamekTerrain} ni regenerar datos
     */
    public static String render(MinecraftServer server, ResourceKey<LevelStem> dimension, long seed, int pixels, int step,
                                Path outDir, java.util.List<DimensionBiomeTables.Row> rows, String label,
                                Map<ResourceKey<net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters>,
                                        net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters> noiseOverrides) throws IOException {
        LevelStem stem = BiomeProbe.loadStem(server, dimension);
        if (!(stem.generator() instanceof NoiseBasedChunkGenerator gen)) {
            return dimension.location() + ": no es un generador de ruido";
        }
        DimensionType type = stem.type().value();
        LevelHeightAccessor height = LevelHeightAccessor.create(type.minY(), type.height());
        var noiseLookup = server.registryAccess().lookupOrThrow(Registries.NOISE);
        RandomState random = RandomState.create(gen.generatorSettings().value(),
                noiseOverrides.isEmpty() ? noiseLookup : overriding(noiseLookup, noiseOverrides), seed);
        int sea = gen.getSeaLevel();
        int half = pixels * step / 2;

        net.minecraft.world.level.biome.Climate.ParameterList<String> candidate = rows == null ? null : candidateList(rows);
        int[] floor = new int[pixels * pixels];
        String[] biome = new String[pixels * pixels];
        IntStream.range(0, pixels).parallel().forEach(pz -> {
            for (int px = 0; px < pixels; px++) {
                int x = px * step - half, z = pz * step - half;
                int y = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, random);
                floor[pz * pixels + px] = y;
                biome[pz * pixels + px] = candidate != null
                        ? candidate.findValue(random.sampler().sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z)))
                        : gen.getBiomeSource()
                        .getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), random.sampler())
                        .unwrapKey().map(k -> k.location().getPath()).orElse("?");
            }
        });

        BufferedImage map = new BufferedImage(pixels, pixels, BufferedImage.TYPE_INT_RGB);
        for (int pz = 0; pz < pixels; pz++) {
            for (int px = 0; px < pixels; px++) {
                int i = pz * pixels + px;
                int y = floor[i];
                int rgb;
                if (y < sea) {
                    rgb = shade(0x2E9C6B, 1.0 - Math.min(0.65, (sea - y) / 45.0));
                } else {
                    // Sombreado por pendiente (luz del noroeste) y algo más claro cuanto más alto.
                    int west = floor[px > 0 ? i - 1 : i];
                    int north = floor[pz > 0 ? i - pixels : i];
                    double slope = ((y - west) + (y - north)) / (double) step;
                    double light = 0.8 + Math.clamp(slope * 0.5, -0.45, 0.45) + (y - sea) / 250.0;
                    rgb = shade(color(biome[i]), light);
                }
                map.setRGB(px, pz, rgb);
            }
        }

        int width = pixels * 2;
        int top = type.minY() + type.height();
        BufferedImage cut = new BufferedImage(width, type.height(), BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, width).parallel().forEach(px -> {
            NoiseColumn column = gen.getBaseColumn(px * 2 - width, 0, height, random);
            for (int y = type.minY(); y < top; y++) {
                BlockState state = column.getBlock(y);
                int rgb = !state.getFluidState().isEmpty() ? 0x2E9C6B : state.isAir() ? (y < sea ? 0x101010 : 0x9FD8A0) : 0x7A6A58;
                cut.setRGB(px, top - 1 - y, rgb);
            }
        });

        Files.createDirectories(outDir);
        String name = dimension.location().getPath() + "_" + seed + "_x" + step + label;
        ImageIO.write(map, "png", outDir.resolve(name + "_mapa.png").toFile());
        ImageIO.write(cut, "png", outDir.resolve(name + "_corte.png").toFile());

        Map<String, int[]> counts = new TreeMap<>();
        Map<String, long[]> sums = new TreeMap<>();
        for (int i = 0; i < floor.length; i++) {
            counts.computeIfAbsent(biome[i], k -> new int[1])[0]++;
            sums.computeIfAbsent(biome[i], k -> new long[1])[0] += floor[i];
        }
        int[] sorted = floor.clone();
        Arrays.sort(sorted);
        long water = Arrays.stream(floor).filter(y -> y < sea).count();
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT,
                "%s seed %d, %d bloques de lado: mar %.1f%%, suelo p1=%d p25=%d p50=%d p75=%d p95=%d max=%d",
                dimension.location(), seed, pixels * step, 100.0 * water / floor.length,
                sorted[floor.length / 100], sorted[floor.length / 4], sorted[floor.length / 2],
                sorted[floor.length * 3 / 4], sorted[floor.length * 95 / 100], sorted[floor.length - 1]));
        counts.forEach((key, n) -> out.append(String.format(Locale.ROOT, "%n  %-24s %6.1f%%  suelo medio Y %d",
                key, 100.0 * n[0] / floor.length, sums.get(key)[0] / n[0])));
        out.append(patchReport(biome, pixels, step));
        out.append(OreBandReport.report(biome, floor, sea));
        out.append(slopeReport(gen, height, random, biome, floor, pixels, step, half, sea));
        return out.toString();
    }

    /**
     * Pendiente bajo los árboles (2026-12-15): por bioma, qué % de los puntos de tierra (se muestrea 1 de cada 8 celdas) tiene a 3
     * bloques —el radio de una copa de ajisa— un desnivel de 4 o más en alguna de las 4 direcciones. Ahí un tronco queda pegado a
     * un risco y su copa se entierra en la pared: es lo que se ve como «árbol metido en el terreno». Mide el terreno, no los
     * árboles (el servidor de gametests no genera la dimensión): da el RIESGO, no los casos reales.
     */
    private static String slopeReport(NoiseBasedChunkGenerator gen, LevelHeightAccessor height, RandomState random, String[] biome,
                                      int[] floor, int pixels, int step, int half, int sea) {
        Map<String, int[]> stats = new TreeMap<>(); // [muestras, empinadas, muy empinadas (desnivel ≥ 8)]
        int[][] dirs = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}};
        for (int i = 0; i < floor.length; i += 8) {
            int y = floor[i];
            if (y < sea) continue;
            int x = (i % pixels) * step - half, z = (i / pixels) * step - half;
            int worst = 0;
            for (int[] d : dirs) {
                int yn = gen.getBaseHeight(x + d[0], z + d[1], Heightmap.Types.OCEAN_FLOOR_WG, height, random);
                worst = Math.max(worst, Math.abs(yn - y));
            }
            int[] st = stats.computeIfAbsent(biome[i], k -> new int[3]);
            st[0]++;
            if (worst >= 4) st[1]++;
            if (worst >= 8) st[2]++;
        }
        StringBuilder sb = new StringBuilder(String.format(Locale.ROOT,
                "%n  PENDIENTE de la tierra (desnivel a 3 bloques en alguna de las 4 direcciones)"));
        stats.forEach((id, st) -> sb.append(String.format(Locale.ROOT, "%n  %-24s muestras %6d   >=4: %5.1f%%   >=8: %5.1f%%",
                id, st[0], 100.0 * st[1] / st[0], 100.0 * st[2] / st[0])));
        return sb.toString();
    }

    /** Parche «pequeño» = menos de 128×128 bloques de área: lo que en el juego se ve como una mancha suelta. */
    private static final long SMALL_PATCH_AREA = 128L * 128L;

    /**
     * Fragmentación por id de bioma (2026-12-15): agrupa las celdas vecinas (4 direcciones) del mismo bioma en parches y,
     * por bioma, da cuántos hay, el diámetro equivalente mediano (lado del cuadrado de igual área, en bloques), el mayor,
     * y qué % del área del bioma está en parches pequeños. Mide el reparto real y no el color del PNG, que lleva el
     * sombreado del relieve y parte cada bioma en miles de motas. El mar cuenta como cualquier otro bioma.
     */
    static String patchReport(String[] biome, int pixels, int step) {
        int n = pixels * pixels;
        boolean[] seen = new boolean[n];
        int[] stack = new int[n];
        Map<String, java.util.List<Long>> areas = new TreeMap<>();
        for (int start = 0; start < n; start++) {
            if (seen[start]) continue;
            String id = biome[start];
            int sp = 0, cells = 0;
            stack[sp++] = start;
            seen[start] = true;
            while (sp > 0) {
                int i = stack[--sp];
                cells++;
                int x = i % pixels, z = i / pixels;
                if (x > 0 && !seen[i - 1] && biome[i - 1].equals(id)) { seen[i - 1] = true; stack[sp++] = i - 1; }
                if (x < pixels - 1 && !seen[i + 1] && biome[i + 1].equals(id)) { seen[i + 1] = true; stack[sp++] = i + 1; }
                if (z > 0 && !seen[i - pixels] && biome[i - pixels].equals(id)) { seen[i - pixels] = true; stack[sp++] = i - pixels; }
                if (z < pixels - 1 && !seen[i + pixels] && biome[i + pixels].equals(id)) { seen[i + pixels] = true; stack[sp++] = i + pixels; }
            }
            areas.computeIfAbsent(id, k -> new java.util.ArrayList<>()).add((long) cells * step * step);
        }
        StringBuilder sb = new StringBuilder(String.format(Locale.ROOT,
                "%n  PARCHES por bioma (pequeño = área < %d×%d bloques; celdas de %d bloques)", 128, 128, step));
        areas.forEach((id, list) -> {
            java.util.Collections.sort(list);
            long total = 0, small = 0;
            for (long a : list) { total += a; if (a < SMALL_PATCH_AREA) small += a; }
            long smallCount = list.stream().filter(a -> a < SMALL_PATCH_AREA).count();
            sb.append(String.format(Locale.ROOT, "%n  %-24s parches %5d (pequeños %5d)  mediana %4d  mayor %5d bloques de lado eq.  %5.1f%% del área en pequeños",
                    id, list.size(), smallCount, (int) Math.sqrt(list.get(list.size() / 2)),
                    (int) Math.sqrt(list.get(list.size() - 1)), 100.0 * small / total));
        });
        return sb.toString();
    }

    /**
     * El registro de ruidos con algunos sustituidos (solo para medir): una copia del registro real donde los ruidos de
     * {@code over} llevan el valor nuevo. Un {@code Holder.Reference} suelto no se puede construir fuera de un registro.
     */
    private static net.minecraft.core.HolderGetter<net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters> overriding(
            net.minecraft.core.HolderLookup.RegistryLookup<net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters> base,
            Map<ResourceKey<net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters>,
                    net.minecraft.world.level.levelgen.synth.NormalNoise.NoiseParameters> over) {
        var copy = new net.minecraft.core.MappedRegistry<>(Registries.NOISE, com.mojang.serialization.Lifecycle.stable());
        base.listElements().forEach(ref -> copy.register(ref.key(), over.getOrDefault(ref.key(), ref.value()),
                net.minecraft.core.RegistrationInfo.BUILT_IN));
        over.forEach((key, value) -> {
            if (copy.getOptional(key).isEmpty()) copy.register(key, value, net.minecraft.core.RegistrationInfo.BUILT_IN);
        });
        copy.freeze();
        return copy.asLookup();
    }

    /** Una tabla de filas como la lista de parámetros que usa el generador; el valor es el PATH del bioma. */
    public static net.minecraft.world.level.biome.Climate.ParameterList<String> candidateList(java.util.List<DimensionBiomeTables.Row> rows) {
        var list = new java.util.ArrayList<com.mojang.datafixers.util.Pair<net.minecraft.world.level.biome.Climate.ParameterPoint, String>>();
        for (DimensionBiomeTables.Row r : rows) {
            list.add(com.mojang.datafixers.util.Pair.of(net.minecraft.world.level.biome.Climate.parameters(
                    span(r.temperature()), span(r.humidity()), span(r.continentalness()), span(r.erosion()),
                    span(r.depth()), span(r.weirdness()), (float) r.offset()), r.biome().substring(r.biome().indexOf(':') + 1)));
        }
        return new net.minecraft.world.level.biome.Climate.ParameterList<>(list);
    }

    private static net.minecraft.world.level.biome.Climate.Parameter span(DimensionBiomeTables.Range r) {
        return net.minecraft.world.level.biome.Climate.Parameter.span((float) r.min(), (float) r.max());
    }

    private static int color(String biome) {
        if (biome.endsWith("giant_forest")) return 0x0E2F4A;
        if (biome.endsWith("swamp")) return 0x7A8A3A;
        if (biome.endsWith("spires")) return 0xB06A40;
        if (biome.endsWith("plains")) return 0x3F7FA8;
        if (biome.endsWith("forest")) return 0x24507A;
        if (biome.endsWith("hills")) return 0x8A9AB0;
        if (biome.endsWith("shore")) return 0xD8CFA0;
        if (biome.endsWith("ocean")) return 0x5A8A70;
        // Bioma sin color asignado: uno estable sacado de su nombre.
        return 0x404040 | (biome.hashCode() & 0xBFBFBF);
    }

    private static int shade(int rgb, double factor) {
        int r = (int) Math.clamp(((rgb >> 16) & 0xFF) * factor, 0, 255);
        int g = (int) Math.clamp(((rgb >> 8) & 0xFF) * factor, 0, 255);
        int b = (int) Math.clamp((rgb & 0xFF) * factor, 0, 255);
        return r << 16 | g << 8 | b;
    }
}
