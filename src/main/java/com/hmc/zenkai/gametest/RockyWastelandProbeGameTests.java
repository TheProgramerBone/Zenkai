package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.RockyWastelandPlacement;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.QuartPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.TreeMap;

/**
 * Sonda mínima de {@code rocky_wasteland} (migración a Biolith, 2026-12-10). Muestrea un cuadrado de {@link #HALF_SIZE}×2
 * bloques de lado cada {@link #STEP} bloques en las seeds de referencia y en 3 fijas «al azar», y escribe en el log
 * ({@code [RockyProbe]}) área, padres sustituidos, celdas con el suelo bajo el agua y cobertura de la mena de katchin.
 *
 * <p>No puede pedirle el bioma a Biolith (Biolith solo actúa en el Overworld del mundo cargado, y el de los gametests es
 * plano): reconstruye la elección de vanilla para cada seed y le aplica la MISMA regla que registra
 * {@link RockyWastelandPlacement} ({@code PARENTS} + {@code inClimateBox}). Lo que afirma: ningún padre es un bioma de agua u
 * orilla (el candado 2), y el bioma existe en las seeds de referencia. La versión genérica por dimensión es la pieza 4
 * pendiente de {@code .claude/pendiente/prompt-biolith-y-dimensiones.md}.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RockyWastelandProbeGameTests {
    private RockyWastelandProbeGameTests() {}

    private static final long[] REFERENCE_SEEDS = {62890840L, 7818626915293203912L};
    private static final long[] RANDOM_SEEDS = {1L, 424242L, -9876543210L};
    /** Medio lado del cuadrado: 3 km a cada lado del origen = 6 km de lado, como la sonda de la era TerraBlender. */
    private static final int HALF_SIZE = 3000;
    private static final int STEP = 64;
    private static final int SEA_LEVEL = 63;
    /** Alturas de la mena KATCHIN_ORE_ROCKY (Y -64 a 32) donde se comprueba que el bioma sigue abajo. */
    private static final int[] ORE_YS = {32, 0, -24, -56};

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void rockyWastelandNeverOnWater(GameTestHelper helper) {
        RegistryAccess access = helper.getLevel().registryAccess();
        var biomes = access.lookupOrThrow(Registries.BIOME);
        for (ResourceKey<Biome> parent : RockyWastelandPlacement.PARENTS) {
            Holder<Biome> h = biomes.getOrThrow(parent);
            boolean water = h.is(BiomeTags.IS_OCEAN) || h.is(BiomeTags.IS_DEEP_OCEAN) || h.is(BiomeTags.IS_BEACH)
                    || h.is(BiomeTags.IS_RIVER) || parent.equals(Biomes.STONY_SHORE);
            helper.assertFalse(water, "Padre de agua u orilla en PARENTS: " + parent.location());
        }
        for (long seed : REFERENCE_SEEDS) {
            Stats s = probe(helper, seed);
            helper.assertTrue(s.rocky > 0, "rocky_wasteland no sale en la seed de referencia " + seed);
            helper.assertTrue(s.belowCoastC == 0, "Celdas bajo MID_INLAND en la seed " + seed + ": " + s.belowCoastC);
        }
        for (long seed : RANDOM_SEEDS) {
            Stats s = probe(helper, seed);
            helper.assertTrue(s.belowCoastC == 0, "Celdas bajo MID_INLAND en la seed " + seed + ": " + s.belowCoastC);
        }
        helper.succeed();
    }

    private static final class Stats {
        int total, rocky, belowCoastC, floorBelowSea, floorBelow57, oreOk;
        final int[] oreHits = new int[ORE_YS.length];
        final Map<String, Integer> parents = new TreeMap<>();
        long floorSum;
        final int[] axis = new int[4];
        int boxNoDepth;
        final Map<String, Integer> originals = new TreeMap<>();
    }

    private static Stats probe(GameTestHelper helper, long seed) {
        RegistryAccess access = helper.getLevel().registryAccess();
        Holder<NoiseGeneratorSettings> settings = access.lookupOrThrow(Registries.NOISE_SETTINGS)
                .getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        HolderGetter<NormalNoise.NoiseParameters> noises = access.lookupOrThrow(Registries.NOISE);
        RandomState random = RandomState.create(settings.value(), noises, seed);
        Climate.Sampler sampler = random.sampler();
        // Lista de vanilla leída directamente del preset: así no pasa por el mixin de Biolith (es la «elección original»
        // que Biolith ve antes de aplicar los subbiomas).
        Climate.ParameterList<Holder<Biome>> vanilla = access.lookupOrThrow(Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST)
                .getOrThrow(MultiNoiseBiomeSourceParameterLists.OVERWORLD).value().parameters();
        // La altura del terreno no depende del bioma desde la 1.18: un FixedBiomeSource basta para getBaseHeight.
        NoiseBasedChunkGenerator gen = new NoiseBasedChunkGenerator(
                new FixedBiomeSource(access.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS)), settings);

        Stats s = new Stats();
        for (int x = -HALF_SIZE; x <= HALF_SIZE; x += STEP) {
            for (int z = -HALF_SIZE; z <= HALF_SIZE; z += STEP) {
                s.total++;
                // Filtro barato a nivel del mar antes de calcular la altura real de la columna.
                Climate.TargetPoint sea = sampler.sample(QuartPos.fromBlock(x), QuartPos.fromBlock(SEA_LEVEL), QuartPos.fromBlock(z));
                axisStats(sea, s);
                if (!roughlyInBox(sea)) continue;
                s.boxNoDepth++;
                int floor = gen.getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, helper.getLevel(), random);
                int surfaceY = Math.max(floor, SEA_LEVEL - 1);
                if (!isRocky(sampler, vanilla, x, surfaceY, z, s)) continue;
                s.rocky++;
                s.floorSum += floor;
                if (Climate.unquantizeCoord(sea.continentalness()) < RockyWastelandPlacement.CONTINENTALNESS_MIN) s.belowCoastC++;
                if (floor < SEA_LEVEL) s.floorBelowSea++;
                if (floor < 57) s.floorBelow57++;
                boolean all = true;
                for (int i = 0; i < ORE_YS.length; i++) {
                    if (isRocky(sampler, vanilla, x, ORE_YS[i], z, null)) s.oreHits[i]++;
                    else all = false;
                }
                if (all) s.oreOk++;
            }
        }
        StringBuilder ore = new StringBuilder();
        for (int i = 0; i < ORE_YS.length; i++) {
            ore.append(" Y").append(ORE_YS[i]).append('=').append(pct(s.oreHits[i], s.rocky));
        }
        Zenkai.LOGGER.info("[RockyProbe] seed {}: {} de {} celdas ({}), cada {} bloques en {} km; suelo medio Y {}; "
                        + "C<MID_INLAND {}; suelo bajo el mar {} ({}); bajo Y57 {}; mena:{} (columna entera {})",
                seed, s.rocky, s.total, pct(s.rocky, s.total), STEP, HALF_SIZE * 2 / 1000,
                s.rocky == 0 ? "-" : s.floorSum / s.rocky, s.belowCoastC, s.floorBelowSea, pct(s.floorBelowSea, s.rocky),
                s.floorBelow57, ore, pct(s.oreOk, s.rocky));
        Zenkai.LOGGER.info("[RockyProbe] seed {}: padres sustituidos {}", seed, s.parents);
        Zenkai.LOGGER.info("[RockyProbe] seed {}: pasa cada eje (T,H,C,E) {} ; caja sin depth {} ; originales en la caja {}",
                seed, java.util.Arrays.toString(s.axis), s.boxNoDepth, s.originals);
        return s;
    }

    private static void axisStats(Climate.TargetPoint p, Stats s) {
        float e = Climate.unquantizeCoord(p.erosion());
        if (Climate.unquantizeCoord(p.temperature()) >= RockyWastelandPlacement.TEMP_MIN) s.axis[0]++;
        if (Climate.unquantizeCoord(p.humidity()) <= RockyWastelandPlacement.HUMIDITY_MAX) s.axis[1]++;
        if (Climate.unquantizeCoord(p.continentalness()) >= RockyWastelandPlacement.CONTINENTALNESS_MIN) s.axis[2]++;
        if (e >= RockyWastelandPlacement.EROSION_MIN && e <= RockyWastelandPlacement.EROSION_MAX) s.axis[3]++;
    }

    /** Caja de clima sin el eje de profundidad (filtro previo a calcular la altura). */
    private static boolean roughlyInBox(Climate.TargetPoint p) {
        Climate.TargetPoint flat = new Climate.TargetPoint(p.temperature(), p.humidity(), p.continentalness(),
                p.erosion(), Climate.quantizeCoord(0f), p.weirdness());
        return RockyWastelandPlacement.inClimateBox(flat);
    }

    private static boolean isRocky(Climate.Sampler sampler, Climate.ParameterList<Holder<Biome>> vanilla,
                                   int x, int y, int z, Stats record) {
        Climate.TargetPoint p = sampler.sample(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z));
        if (!RockyWastelandPlacement.inClimateBox(p)) return false;
        Holder<Biome> original = vanilla.findValue(p);
        ResourceKey<Biome> key = original.unwrapKey().orElse(null);
        if (record != null && key != null) record.originals.merge(key.location().getPath(), 1, Integer::sum);
        if (key == null || !RockyWastelandPlacement.PARENTS.contains(key)) return false;
        if (record != null) record.parents.merge(key.location().getPath(), 1, Integer::sum);
        return true;
    }

    private static String pct(int n, int of) {
        return of == 0 ? "-" : String.format(java.util.Locale.ROOT, "%.1f%%", 100.0 * n / of);
    }
}
