package com.hmc.zenkai.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Sonda genérica de biomas de una dimensión con generador de ruido (herramienta interna, 2026-12-10; ver
 * {@code .claude/docs/mundo/worldgen.md}, «Herramientas de dimensiones»): muestrea un cuadrado de una seed fija SIN generar chunks y devuelve
 * por bioma el % de área y la Y media del suelo. Para rediseñar Namek, Otherworld o el HFIL: tocar
 * {@link DimensionBiomeTables}, correr la sonda antes y después y comparar.
 *
 * <p>Lee el generador del {@code LevelStem} del registro, así que mide lo que cargaría un mundo nuevo con esa seed. En el
 * Overworld NO incluye a Biolith (Biolith solo actúa en el mundo cargado): para rocky_wasteland está
 * {@code RockyWastelandProbeGameTests}.
 */
public final class BiomeProbe {
    private BiomeProbe() {}

    /**
     * @param surface true = bioma en el suelo de cada columna (como lo ve el jugador); false = a la Y fija {@code y}
     *                (para los biomas por profundidad, como el HFIL bajo el Otherworld)
     */
    /**
     * El {@code LevelStem} de la dimensión: del registro si el mundo la tiene, si no decodificado de su JSON de datapack
     * (el mundo de los gametests no registra las dimensiones de datapack).
     */
    public static LevelStem loadStem(net.minecraft.server.MinecraftServer server, ResourceKey<LevelStem> dimension) {
        RegistryAccess access = server.registryAccess();
        var registered = access.registryOrThrow(Registries.LEVEL_STEM).getOptional(dimension);
        if (registered.isPresent()) return registered.get();
        var file = dimension.location().withPath(p -> "dimension/" + p + ".json");
        try (java.io.Reader r = server.getResourceManager().getResourceOrThrow(file).openAsReader()) {
            return LevelStem.CODEC.parse(net.minecraft.resources.RegistryOps.create(com.mojang.serialization.JsonOps.INSTANCE, access),
                    com.google.gson.JsonParser.parseReader(r)).getOrThrow();
        } catch (java.io.IOException e) {
            throw new RuntimeException("No se pudo leer " + file, e);
        }
    }

    public static String probe(net.minecraft.server.MinecraftServer server, ResourceKey<LevelStem> dimension, long seed,
                               int halfSize, int step, boolean surface, int y) {
        RegistryAccess access = server.registryAccess();
        LevelStem stem = loadStem(server, dimension);
        if (!(stem.generator() instanceof NoiseBasedChunkGenerator gen)) {
            return dimension.location() + ": no es un generador de ruido";
        }
        DimensionType type = stem.type().value();
        LevelHeightAccessor height = LevelHeightAccessor.create(type.minY(), type.height());
        RandomState random = RandomState.create(gen.generatorSettings().value(),
                access.lookupOrThrow(Registries.NOISE), seed);
        Map<String, int[]> counts = new TreeMap<>();
        Map<String, long[]> floors = new TreeMap<>();
        int total = 0;
        for (int x = -halfSize; x <= halfSize; x += step) {
            for (int z = -halfSize; z <= halfSize; z += step) {
                int floor = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, height, random);
                int sy = surface ? floor : y;
                Holder<Biome> b = gen.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(sy),
                        QuartPos.fromBlock(z), random.sampler());
                String key = b.unwrapKey().map(k -> k.location().toString()).orElse("?");
                counts.computeIfAbsent(key, k -> new int[1])[0]++;
                floors.computeIfAbsent(key, k -> new long[1])[0] += floor;
                total++;
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(Locale.ROOT, "%s seed %d, %d km cada %d bloques, %s: %d celdas",
                dimension.location(), seed, halfSize * 2 / 1000, step, surface ? "suelo" : "Y " + y, total));
        for (var e : counts.entrySet()) {
            int n = e.getValue()[0];
            sb.append(String.format(Locale.ROOT, "%n  %-28s %6.1f%%  suelo medio Y %d", e.getKey(), 100.0 * n / total,
                    floors.get(e.getKey())[0] / n));
        }
        return sb.toString();
    }
}
