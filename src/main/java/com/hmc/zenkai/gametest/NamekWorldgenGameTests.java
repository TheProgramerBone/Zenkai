package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModConfiguredFeatures;
import com.hmc.zenkai.registry.ModPlacedFeatures;
import com.hmc.zenkai.registry.ModTags;
import com.hmc.zenkai.worldgen.BiomeProbe;
import com.hmc.zenkai.worldgen.terrain.NamekCavePatches;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Relieve propio de Namek (2026-12-14). El servidor de gametests no carga la dimensión, así que se comprueba lo que
 * solo fallaría al entrar en juego: el orden de features de sus biomas y que las agujas se colocan.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekWorldgenGameTests {
    private NamekWorldgenGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFeatureOrderHasNoCycle(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        List<ResourceKey<Biome>> keys = List.of(ModBiomes.NAMEK_PLAINS, ModBiomes.NAMEK_FOREST, ModBiomes.NAMEK_HILLS,
                ModBiomes.NAMEK_SHORE, ModBiomes.NAMEK_OCEAN, ModBiomes.NAMEK_SPIRES, ModBiomes.NAMEK_SWAMP, ModBiomes.NAMEK_GIANT_FOREST,
                ModBiomes.NAMEK_FLOODED_CAVE, ModBiomes.NAMEK_NEST_CAVE,
                ModBiomes.NAMEK_ROOT_CAVE);
        List<Holder<Biome>> holders = keys.stream().<Holder<Biome>>map(biomes::getHolderOrThrow).toList();
        try {
            FeatureSorter.buildFeaturesPerStep(holders, h -> h.value().getGenerationSettings().features(), true);
        } catch (IllegalStateException e) {
            helper.fail("Ciclo de orden de features en Namek: " + e.getMessage());
            return;
        }
        helper.succeed();
    }

    /** Cada bioma de Namek lleva SU paleta (la tierra se busca por el color de hierba, que no puede repetirse entre paletas). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekBiomesCarryTheirPalette(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        var expected = java.util.Map.ofEntries(
                java.util.Map.entry(ModBiomes.NAMEK_FLOODED_CAVE, com.hmc.zenkai.worldgen.NamekPalette.FLOODED_CAVE),
                java.util.Map.entry(ModBiomes.NAMEK_NEST_CAVE, com.hmc.zenkai.worldgen.NamekPalette.NEST_CAVE),
                java.util.Map.entry(ModBiomes.NAMEK_ROOT_CAVE, com.hmc.zenkai.worldgen.NamekPalette.ROOT_CAVE),
                e(ModBiomes.NAMEK_PLAINS, com.hmc.zenkai.worldgen.NamekPalette.PLAINS),
                e(ModBiomes.NAMEK_FOREST, com.hmc.zenkai.worldgen.NamekPalette.FOREST),
                e(ModBiomes.NAMEK_GIANT_FOREST, com.hmc.zenkai.worldgen.NamekPalette.GIANT_FOREST),
                e(ModBiomes.NAMEK_HILLS, com.hmc.zenkai.worldgen.NamekPalette.HILLS),
                e(ModBiomes.NAMEK_SHORE, com.hmc.zenkai.worldgen.NamekPalette.SHORE),
                e(ModBiomes.NAMEK_SPIRES, com.hmc.zenkai.worldgen.NamekPalette.SPIRES),
                e(ModBiomes.NAMEK_SWAMP, com.hmc.zenkai.worldgen.NamekPalette.SWAMP));
        for (var e : expected.entrySet()) {
            Biome biome = biomes.getOrThrow(e.getKey());
            var colors = com.hmc.zenkai.worldgen.NamekPalette.of(biome);
            helper.assertTrue(colors == e.getValue(), "Paleta equivocada en " + e.getKey().location());
            helper.assertTrue(biome.getSpecialEffects().getFoliageColorOverride().orElse(-1) == e.getValue().foliage(),
                    "Follaje equivocado en " + e.getKey().location());
        }
        helper.succeed();
    }

    private static java.util.Map.Entry<ResourceKey<Biome>, com.hmc.zenkai.worldgen.NamekPalette.Colors> e(
            ResourceKey<Biome> key, com.hmc.zenkai.worldgen.NamekPalette.Colors colors) {
        return java.util.Map.entry(key, colors);
    }

    /**
     * Las manchas de cueva no pueden tocar la superficie: por encima de la profundidad de cueva sale el mismo bioma que
     * daría la tabla sin cuevas. Por debajo y dentro de una mancha sale la cueva del TIPO de esa mancha, sea cual sea el
     * bioma de arriba: es lo que garantiza que una mancha no se parta en dos cuevas. De paso comprueba el cableado entero
     * (codec, seed y filas), porque compara lo que responde el generador cargado con las manchas calculadas aparte.
     */
    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void namekCavesOnlyReplaceTheirOwnUnderground(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var stem = BiomeProbe.loadStem(server, ResourceKey.create(Registries.LEVEL_STEM,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek")));
        var gen = (NoiseBasedChunkGenerator) stem.generator();
        var random = net.minecraft.world.level.levelgen.RandomState.create(gen.generatorSettings().value(),
                server.registryAccess().lookupOrThrow(Registries.NOISE), 62890840L);
        var surface = com.hmc.zenkai.worldgen.DimensionMap.candidateList(com.hmc.zenkai.worldgen.DimensionBiomeTables.NAMEK_SURFACE);
        var router = random.router();
        var patches = new NamekCavePatches(NamekCavePatches.CONFIG,
                random.getOrCreateNoise(ResourceKey.create(Registries.NOISE,
                        ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek/caves"))),
                router.continents(), router.erosion(), router.temperature(), router.vegetation());
        double edge = com.hmc.zenkai.worldgen.DimensionBiomeTables.CAVE_DEPTH;
        var seen = java.util.EnumSet.noneOf(NamekCavePatches.Type.class);
        for (int x = -4096; x < 4096; x += 96) {
            for (int z = -4096; z < 4096; z += 96) {
                var type = patches.at(x, z);
                for (int y = -48; y < 160; y += 16) {
                    var t = random.sampler().sample(x >> 2, y >> 2, z >> 2);
                    double depth = net.minecraft.world.level.biome.Climate.unquantizeCoord(t.depth());
                    // En el borde exacto de dos filas el empate lo resuelve cualquiera.
                    if (Math.abs(depth - edge) < 0.002 || tiedSurface(t)) continue;
                    boolean inPatch = type != null && depth > edge
                            && com.hmc.zenkai.worldgen.DimensionBiomeTables.GENERATED_CAVES.contains(type);
                    String want = inPatch
                            ? com.hmc.zenkai.worldgen.DimensionBiomeTables.caveBiome(type).substring("zenkai:".length())
                            : surface.findValue(t);
                    // Bajo los bosques, fuera de las manchas, está la cueva de raíces.
                    if (!inPatch && depth > edge && (want.equals("namek_forest") || want.equals("namek_giant_forest"))) {
                        want = "namek_root_cave";
                    }
                    String got = gen.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, random.sampler())
                            .unwrapKey().orElseThrow().location().getPath();
                    if (!want.equals(got)) {
                        helper.fail("En " + x + "," + y + "," + z + " (prof. " + depth + ", mancha " + type + ") sale " + got + " y no " + want);
                        return;
                    }
                    if (inPatch) seen.add(type);
                }
            }
        }
        helper.assertTrue(seen.equals(com.hmc.zenkai.worldgen.DimensionBiomeTables.GENERATED_CAVES), "En 8 km salieron " + seen + " y deben generar " + com.hmc.zenkai.worldgen.DimensionBiomeTables.GENERATED_CAVES);
        helper.succeed();
    }

    /** Sobre el terreno real de Namek: casi cada nido tiene que encontrar una cueva a la que salir. */
    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void namekNestsConnectToCaves(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var stem = BiomeProbe.loadStem(server, ResourceKey.create(Registries.LEVEL_STEM,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek")));
        var gen = (NoiseBasedChunkGenerator) stem.generator();
        long seed = 62890840L;
        var random = net.minecraft.world.level.levelgen.RandomState.create(gen.generatorSettings().value(),
                server.registryAccess().lookupOrThrow(Registries.NOISE), seed);
        var router = random.router();
        var patches = new NamekCavePatches(NamekCavePatches.CONFIG,
                random.getOrCreateNoise(ResourceKey.create(Registries.NOISE,
                        ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek/caves"))),
                router.continents(), router.erosion(), router.temperature(), router.vegetation());
        var heights = net.minecraft.world.level.LevelHeightAccessor.create(gen.getMinY(), gen.getGenDepth());
        var centers = new java.util.LinkedHashSet<NamekCavePatches.Center>();
        for (int x = -6144; x < 6144 && centers.size() < 16; x += 192) {
            for (int z = -6144; z < 6144 && centers.size() < 16; z += 192) {
                var c = patches.centerAt(x, z);
                if (c != null && c.type() == NamekCavePatches.Type.NEST) centers.add(c);
            }
        }
        int connected = 0, exits = 0;
        long start = System.nanoTime();
        for (var c : centers) {
            var chamber = com.hmc.zenkai.worldgen.NamekNest.plan(gen, random, heights, seed, c.x(), c.z());
            int n = (int) chamber.galleries().stream().filter(com.hmc.zenkai.worldgen.NamekNest.Gallery::connected).count();
            exits += n;
            if (n > 0) connected++;
        }
        Zenkai.LOGGER.info("[nidos] {} de {} conectados a una cueva, {} salidas, {} ms por nido", connected, centers.size(), exits,
                (System.nanoTime() - start) / 1_000_000 / Math.max(1, centers.size()));
        helper.assertTrue(centers.size() >= 8, "Solo salieron " + centers.size() + " nidos para probar");
        helper.assertTrue(connected * 4 >= centers.size() * 3, "Solo " + connected + " de " + centers.size() + " nidos conectan con una cueva");
        helper.succeed();
    }

    /** ¿Dos biomas de superficie distintos quedan igual de cerca de este punto? Ahí cuál sale es arbitrario. */
    private static boolean tiedSurface(net.minecraft.world.level.biome.Climate.TargetPoint t) {
        long best = Long.MAX_VALUE;
        String winner = null;
        boolean tied = false;
        for (var row : com.hmc.zenkai.worldgen.DimensionBiomeTables.NAMEK_SURFACE) {
            long fitness = axis(row.temperature(), t.temperature()) + axis(row.humidity(), t.humidity())
                    + axis(row.continentalness(), t.continentalness()) + axis(row.erosion(), t.erosion());
            if (fitness < best) {
                best = fitness;
                winner = row.biome();
                tied = false;
            } else if (fitness == best && !row.biome().equals(winner)) {
                tied = true;
            }
        }
        return tied;
    }

    private static long axis(com.hmc.zenkai.worldgen.DimensionBiomeTables.Range range, long value) {
        long min = net.minecraft.world.level.biome.Climate.quantizeCoord((float) range.min());
        long max = net.minecraft.world.level.biome.Climate.quantizeCoord((float) range.max());
        long d = value > max ? value - max : Math.max(min - value, 0L);
        return d * d;
    }

    /**
     * Dentro de una mancha, las menas son las de arriba: las que cambian de un bioma a otro filtran por el bioma de la
     * superficie y no están en ningún bioma de cueva, y el resto del juego es el mismo en los tres (más el lapis de la inundada).
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekCaveBiomesDoNotDecideOres(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        var biomes = access.registryOrThrow(Registries.BIOME);
        var placed = access.registryOrThrow(Registries.PLACED_FEATURE);
        var variable = List.of(ModPlacedFeatures.NAMEK_COAL_UPPER, ModPlacedFeatures.NAMEK_IRON_UPPER, ModPlacedFeatures.SACRED_STONE,
                ModPlacedFeatures.ENERGY_CRYSTAL, ModPlacedFeatures.ENERGY_CRYSTAL_RARE, ModPlacedFeatures.NAMEK_CRYSTAL_OUTCROP);
        for (var key : variable) {
            var modifiers = placed.getOrThrow(key).placement();
            helper.assertTrue(modifiers.get(modifiers.size() - 1) instanceof com.hmc.zenkai.worldgen.SurfaceBiomeFilter,
                    key.location() + " no filtra por el bioma de superficie");
        }
        int step = net.minecraft.world.level.levelgen.GenerationStep.Decoration.UNDERGROUND_ORES.ordinal();
        var plain = ores(biomes.getOrThrow(ModBiomes.NAMEK_PLAINS), step);
        plain.removeAll(variable);
        for (var cave : List.of(ModBiomes.NAMEK_FLOODED_CAVE, ModBiomes.NAMEK_NEST_CAVE, ModBiomes.NAMEK_ROOT_CAVE)) {
            var got = ores(biomes.getOrThrow(cave), step);
            var expected = new java.util.ArrayList<>(plain);
            if (cave == ModBiomes.NAMEK_FLOODED_CAVE) expected.add(ModPlacedFeatures.NAMEK_CAVE_LAPIS);
            helper.assertTrue(got.equals(expected), "Menas de " + cave.location() + ": " + got + " y no " + expected);
        }
        helper.succeed();
    }

    private static List<ResourceKey<net.minecraft.world.level.levelgen.placement.PlacedFeature>> ores(Biome biome, int step) {
        var out = new java.util.ArrayList<ResourceKey<net.minecraft.world.level.levelgen.placement.PlacedFeature>>();
        biome.getGenerationSettings().features().get(step).forEach(h -> out.add(h.unwrapKey().orElseThrow()));
        return out;
    }

    /** El JSON de Namek apunta a sus ajustes propios, con la resolución de vanilla (la de antes lo alisaba). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekUsesVanillaResolution(GameTestHelper helper) {
        var stem = BiomeProbe.loadStem(helper.getLevel().getServer(), ResourceKey.create(Registries.LEVEL_STEM,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek")));
        var noise = ((NoiseBasedChunkGenerator) stem.generator()).generatorSettings().value().noiseSettings();
        helper.assertTrue(noise.getCellWidth() == 4 && noise.getCellHeight() == 8, "Celdas de ruido distintas de vanilla");
        helper.succeed();
    }

    /** El radar busca las estructuras de esta etiqueta: las de Namek faltaban y allí nunca encontraba nada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void radarTagHasBothSets(GameTestHelper helper) {
        var structures = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (String prefix : List.of("dragon_ball_", "namek_dragon_ball_")) {
            for (int i = 1; i <= 7; i++) {
                var key = ResourceKey.create(Registries.STRUCTURE,
                        ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, prefix + i));
                helper.assertTrue(structures.getHolderOrThrow(key).is(ModTags.Structures.DRAGON_BALLS),
                        key.location() + " no está en la etiqueta del radar");
            }
        }
        // Las aldeas con esfera en su pedestal también las ve el radar.
        for (int i = 1; i <= 7; i++) {
            var key = ResourceKey.create(Registries.STRUCTURE,
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_village_ball_" + i));
            helper.assertTrue(structures.getHolderOrThrow(key).is(ModTags.Structures.DRAGON_BALLS),
                    key.location() + " no está en la etiqueta del radar");
        }
        helper.succeed();
    }

    /**
     * La aldea sale con las piezas del catálogo: sobre un suelo plano ficticio el motor las encadena y cumple los cupos
     * (casas y huertos de hierba medicinal como mínimo; el pedestal, uno solo). Es la parte del motor; el terreno y los
     * cimientos se ven en juego.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekVillageGeneratesWithQuotas(GameTestHelper helper) {
        var mgr = helper.getLevel().getStructureManager();
        String p = "namek_village_";
        var catalog = com.hmc.zenkai.worldgen.piecegraph.PieceCatalog.scanSpecs(mgr, List.of(
                spec(p + "path", 8, 0, 14), spec(p + "path_t", 3, 0, 5), spec(p + "house_small", 6, 2, 8),
                spec(p + "house_large", 3, 0, 4), spec(p + "garden", 4, 2, 5), spec(p + "pedestal_3", 3, 1, 1)));
        var start = com.hmc.zenkai.worldgen.piecegraph.PieceTemplate.scan(mgr, rl(p + "plaza")).orElse(null);
        helper.assertTrue(start != null && start.sockets().size() == 4, "La plaza no tiene sus 4 conectores");
        helper.assertTrue(catalog.all().size() == 6, "Faltan piezas del catálogo (¿NBT sin generar?)");
        RandomSource random = RandomSource.create(77);
        boolean good = false;
        for (int i = 0; i < 20 && !good; i++) {
            var result = com.hmc.zenkai.worldgen.piecegraph.PieceGraphPlacer.generate(mgr, random, start,
                    BlockPos.ZERO, net.minecraft.world.level.block.Rotation.NONE, catalog,
                    new com.hmc.zenkai.worldgen.piecegraph.PieceGraphPlacer.Config(28, 7, 0.1f, 6));
            good = result.size() >= 8;
            for (var e : catalog.all()) {
                int n = com.hmc.zenkai.worldgen.piecegraph.PieceGraphPlacer.count(result, e.piece().nbt());
                helper.assertTrue(n <= e.max(), e.piece().nbt() + " pasó de su cupo: " + n);
                good &= n >= e.min();
            }
        }
        helper.assertTrue(good, "En 20 intentos ninguna aldea cumplió mínimos y cupos");
        helper.succeed();
    }

    /**
     * La aldea con el jigsaw de vainilla (pools en {@code worldgen/template_pool/village/namek}): genera piezas de verdad sobre
     * el generador del mundo de pruebas y suelta una lista con lo que salió, para ver la distribución sin abrir el juego.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekVillageJigsawGenerates(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).get(rl("namek_village"));
        helper.assertTrue(structure != null, "Falta la estructura namek_village");
        var gen = level.getChunkSource().getGenerator();
        int best = 0;
        for (int i = 0; i < 12; i++) {
            var start = structure.generate(level.registryAccess(), gen, gen.getBiomeSource(),
                    level.getChunkSource().randomState(), level.getStructureManager(), 1234L + i,
                    new net.minecraft.world.level.ChunkPos(300 + i * 40, 300), 0, level, b -> true);
            if (!start.isValid()) continue;
            var pieces = start.getPieces();
            best = Math.max(best, pieces.size());
            java.util.Map<String, Integer> count = new java.util.TreeMap<>();
            for (var piece : pieces) {
                String id = piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pe
                        ? String.valueOf(pe.getElement()) : piece.getClass().getSimpleName();
                count.merge(id.replace("Single[Left[zenkai:village/namek/", "").replace("], SimpleProcessorList[]]", ""), 1, Integer::sum);
            }
            int houses = 0, unique = 0;
            for (var e : count.entrySet()) {
                if (e.getKey().contains("house_small") || e.getKey().contains("house_large")) houses += e.getValue();
                if (e.getKey().contains("house_elder") || e.getKey().contains("hall") && !e.getKey().contains("green")) unique += e.getValue();
            }
            helper.assertTrue(houses == 6 && unique == 2, "Aldea incompleta: " + count);
            Zenkai.LOGGER.info("[AldeaJigsaw] intento {}: {} piezas {}", i, pieces.size(), count);
        }
        helper.assertTrue(best >= 6, "La aldea jigsaw no generó piezas suficientes (máximo " + best + ")");
        helper.succeed();
    }

    /**
     * La casa del Gurú sobre el generador REAL de Namek: encuentra sitio en las agujas y el pie (radio 11, enterrado 10) no
     * cuelga por ningún lado. Escribe la medida en el log con {@code [CasaGuru]}.
     */
    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void namekGuruHouseStandsOnGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var access = level.registryAccess();
        var stem = com.hmc.zenkai.worldgen.BiomeProbe.loadStem(level.getServer(), net.minecraft.resources.ResourceKey.create(
                Registries.LEVEL_STEM, rl("namek")));
        var gen = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) stem.generator();
        var height = net.minecraft.world.level.LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
        var structure = access.registryOrThrow(Registries.STRUCTURE).getOrThrow(
                net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, rl("namek_guru_house")));
        var floorType = net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG;
        var inBiomeCount = new java.util.concurrent.atomic.AtomicInteger();
        var placedCount = new java.util.concurrent.atomic.AtomicInteger();
        var hangingCount = new java.util.concurrent.atomic.AtomicInteger();
        // Cada celda es independiente y la generación ya corre en hilos en el juego: en serie, esta prueba sola tardaba un minuto.
        int side = 31;
        for (long seed : new long[]{1L, 20261222L}) {
            var random = net.minecraft.world.level.levelgen.RandomState.create(gen.generatorSettings().value(),
                    access.lookupOrThrow(Registries.NOISE), seed);
            java.util.stream.IntStream.range(0, side * side).parallel().forEach(cell -> {
                int cx = -300 + 20 * (cell / side), cz = -300 + 20 * (cell % side);
                int x = cx * 16 + 8, z = cz * 16 + 8;
                int y = gen.getBaseHeight(x, z, floorType, height, random);
                var biome = gen.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, random.sampler());
                if (!structure.biomes().contains(biome)) return;
                inBiomeCount.incrementAndGet();
                var start = structure.generate(access, gen, gen.getBiomeSource(), random, level.getStructureManager(), seed,
                        new net.minecraft.world.level.ChunkPos(cx, cz), 0, height, structure.biomes()::contains);
                if (!start.isValid()) return;
                placedCount.incrementAndGet();
                var box = start.getBoundingBox();
                int mx = box.getCenter().getX(), mz = box.getCenter().getZ();
                boolean gap = false;
                for (int a = 0; a < 16; a++) {
                    int px = mx + (int) Math.round(11 * Math.cos(a * Math.PI / 8)), pz = mz + (int) Math.round(11 * Math.sin(a * Math.PI / 8));
                    gap |= gen.getBaseHeight(px, pz, floorType, height, random) < box.minY();
                }
                if (gap) hangingCount.incrementAndGet();
            });
        }
        int inBiome = inBiomeCount.get(), placed = placedCount.get(), hanging = hangingCount.get();
        Zenkai.LOGGER.info("[CasaGuru] {} chunks de agujas, {} con sitio, {} con el pie colgando", inBiome, placed, hanging);
        helper.assertTrue(placed > 0, "La casa del Gurú no encuentra sitio en ninguno de " + inBiome + " chunks de agujas");
        helper.assertTrue(hanging == 0, hanging + " de " + placed + " casas del Gurú tienen el pie en el aire");
        helper.succeed();
    }

    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void namekShrineStandsOnGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var access = level.registryAccess();
        var stem = com.hmc.zenkai.worldgen.BiomeProbe.loadStem(level.getServer(), net.minecraft.resources.ResourceKey.create(
                Registries.LEVEL_STEM, rl("namek")));
        var gen = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) stem.generator();
        var height = net.minecraft.world.level.LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
        var structure = access.registryOrThrow(Registries.STRUCTURE).getOrThrow(
                net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, rl("namek_shrine")));
        var floorType = net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG;
        var inBiomeCount = new java.util.concurrent.atomic.AtomicInteger();
        var placedCount = new java.util.concurrent.atomic.AtomicInteger();
        var hangingCount = new java.util.concurrent.atomic.AtomicInteger();
        // Cada celda es independiente y la generación ya corre en hilos en el juego: en serie, esta prueba sola tardaba un minuto.
        int side = 31;
        for (long seed : new long[]{1L, 20261222L}) {
            var random = net.minecraft.world.level.levelgen.RandomState.create(gen.generatorSettings().value(),
                    access.lookupOrThrow(Registries.NOISE), seed);
            java.util.stream.IntStream.range(0, side * side).parallel().forEach(cell -> {
                int cx = -300 + 20 * (cell / side), cz = -300 + 20 * (cell % side);
                int x = cx * 16 + 8, z = cz * 16 + 8;
                int y = gen.getBaseHeight(x, z, floorType, height, random);
                var biome = gen.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, random.sampler());
                if (!structure.biomes().contains(biome)) return;
                inBiomeCount.incrementAndGet();
                var start = structure.generate(access, gen, gen.getBiomeSource(), random, level.getStructureManager(), seed,
                        new net.minecraft.world.level.ChunkPos(cx, cz), 0, height, structure.biomes()::contains);
                if (!start.isValid()) return;
                placedCount.incrementAndGet();
                var box = start.getBoundingBox();
                int mx = box.getCenter().getX(), mz = box.getCenter().getZ();
                boolean gap = false;
                for (int a = 0; a < 16; a++) {
                    int px = mx + (int) Math.round(7 * Math.cos(a * Math.PI / 8)), pz = mz + (int) Math.round(7 * Math.sin(a * Math.PI / 8));
                    gap |= gen.getBaseHeight(px, pz, floorType, height, random) < box.minY();
                }
                if (gap) hangingCount.incrementAndGet();
            });
        }
        int inBiome = inBiomeCount.get(), placed = placedCount.get(), hanging = hangingCount.get();
        Zenkai.LOGGER.info("[Santuario] {} chunks de colinas, {} con sitio, {} con el pie colgando", inBiome, placed, hanging);
        helper.assertTrue(placed > 0, "El santuario no encuentra sitio en ninguno de " + inBiome + " chunks de colinas");
        helper.assertTrue(hanging == 0, hanging + " de " + placed + " santuarios tienen el pie en el aire");
        helper.succeed();
    }

    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void namekHousesAndRuinsFindGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var access = level.registryAccess();
        var stem = com.hmc.zenkai.worldgen.BiomeProbe.loadStem(level.getServer(), net.minecraft.resources.ResourceKey.create(
                Registries.LEVEL_STEM, rl("namek")));
        var gen = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) stem.generator();
        var height = net.minecraft.world.level.LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
        var random = net.minecraft.world.level.levelgen.RandomState.create(gen.generatorSettings().value(),
                access.lookupOrThrow(Registries.NOISE), 20261230L);
        for (String name : new String[]{"namek_lone_house_small", "namek_lone_house_large", "namek_ruins_hamlet", "namek_ruins_hall"}) {
            var structure = access.registryOrThrow(Registries.STRUCTURE).getOrThrow(
                    net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, rl(name)));
            int placed = 0;
            for (int cell = 0; cell < 900 && placed < 1; cell++) {
                var chunk = new net.minecraft.world.level.ChunkPos(-300 + 20 * (cell / 30), -300 + 20 * (cell % 30));
                var start = structure.generate(access, gen, gen.getBiomeSource(), random, level.getStructureManager(), 20261230L,
                        chunk, 0, height, structure.biomes()::contains);
                if (start.isValid()) placed++;
            }
            helper.assertTrue(placed > 0, name + " no encuentra sitio");
        }
        helper.succeed();
    }

    private static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    private static com.hmc.zenkai.worldgen.piecegraph.PieceCatalog.Spec spec(String path, int w, int min, int max) {
        return new com.hmc.zenkai.worldgen.piecegraph.PieceCatalog.Spec(rl(path), w, min, max);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekSpirePlacesStone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // Lejos de la rejilla de tests (la aguja exige suelo llano alrededor) y con esos chunks cargados, porque sin
        // cargar el heightmap responde el fondo del mundo.
        BlockPos origin = helper.absolutePos(new BlockPos(1, 2, 1)).offset(2000, 0, 2000).atY(100);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.getChunk((origin.getX() >> 4) + dx, (origin.getZ() >> 4) + dz);
            }
        }
        var feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                .getOrThrow(ModConfiguredFeatures.NAMEK_SPIRE_KEY);
        helper.assertTrue(feature.place(level, level.getChunkSource().getGenerator(), RandomSource.create(1L), origin),
                "La aguja no se colocó");
        int stone = 0, top = 0;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-14, 0, -14), origin.offset(14, 60, 14))) {
            if (level.getBlockState(pos).is(ModBlocks.NAMEKIAN_STONE.get())) {
                stone++;
                top = Math.max(top, pos.getY() - origin.getY());
            }
        }
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-14, -6, -14), origin.offset(14, 60, 14))) {
            var state = level.getBlockState(pos);
            if (state.is(ModBlocks.NAMEKIAN_STONE.get()) || state.is(ModBlocks.NAMEKIAN_DIRT.get())
                    || state.is(ModBlocks.NAMEKIAN_GRASS_BLOCK.get())) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        helper.assertTrue(stone > 200 && top >= 12, "Aguja demasiado pequeña: " + stone + " bloques, " + top + " de alto");
        helper.succeed();
    }

    /** Un punto lejos de la rejilla de tests, con sus chunks cargados (sin cargar, el heightmap responde el fondo del mundo). */
    private static BlockPos farOrigin(GameTestHelper helper, int offset) {
        BlockPos origin = helper.absolutePos(new BlockPos(1, 2, 1)).offset(offset, 0, offset).atY(100);
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) helper.getLevel().getChunk((origin.getX() >> 4) + dx, (origin.getZ() >> 4) + dz);
        }
        return origin;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekCrystalOutcropGrowsOnACliff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = farOrigin(helper, 2600);
        // Un bloque de meseta: piedra namek de 9x9 y 24 de alto; alrededor, el suelo plano del mundo de pruebas.
        var stone = com.hmc.zenkai.registry.ModBlocks.NAMEKIAN_STONE.get().defaultBlockState();
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-4, -24, -4), origin.offset(4, 0, 4))) level.setBlock(p, stone, 2);
        var feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                .getOrThrow(ModConfiguredFeatures.NAMEK_CRYSTAL_OUTCROP_KEY);
        var generator = level.getChunkSource().getGenerator();
        boolean placed = false;
        for (int seed = 0; seed < 40 && !placed; seed++) {
            placed = feature.place(level, generator, net.minecraft.util.RandomSource.create(seed), origin.above());
        }
        helper.assertTrue(placed, "La feature no encontró la pared");
        int clusters = 0, budding = 0;
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-6, -24, -6), origin.offset(6, 2, 6))) {
            var state = level.getBlockState(p);
            if (state.is(com.hmc.zenkai.registry.ModBlocks.BUDDING_NAMEK_CRYSTAL.get())) budding++;
            if (!state.is(com.hmc.zenkai.registry.ModBlocks.NAMEK_CRYSTAL_CLUSTER.get())) continue;
            clusters++;
            var facing = state.getValue(net.minecraft.world.level.block.AmethystClusterBlock.FACING);
            helper.assertTrue(facing.getAxis().isHorizontal(), "Un racimo de pared no mira hacia fuera");
            helper.assertTrue(state.canSurvive(level, p), "Un racimo quedó sin soporte en " + p);
            helper.assertTrue(level.getBlockState(p.relative(facing.getOpposite())).is(com.hmc.zenkai.registry.ModBlocks.BUDDING_NAMEK_CRYSTAL.get()),
                    "Un racimo de pared no sale de un cristal germinal: " + p);
        }
        helper.assertTrue(budding >= 1 && budding <= 2, "Cristales germinales en el afloramiento: " + budding);
        helper.assertTrue(clusters == budding, "Racimos " + clusters + " para " + budding + " germinales");
        helper.succeed();
    }

    /** Algunas agujas llevan racimos de cristal y algunas una veta de oro, a la vista y sobre su cara exterior. */
    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void namekSpiresCarryCrystalsAndGold(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var feature = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE)
                .getOrThrow(ModConfiguredFeatures.NAMEK_SPIRE_KEY);
        var generator = level.getChunkSource().getGenerator();
        boolean crystal = false, gold = false;
        for (int i = 0; i < 80 && !(crystal && gold); i++) {
            BlockPos origin = farOrigin(helper, 4400 + i * 64);
            if (!feature.place(level, generator, net.minecraft.util.RandomSource.create(i), origin)) continue;
            for (BlockPos p : BlockPos.betweenClosed(origin.offset(-14, 0, -14), origin.offset(14, 200, 14))) {
                var state = level.getBlockState(p);
                if (state.is(com.hmc.zenkai.registry.ModBlocks.NAMEK_CRYSTAL_CLUSTER.get())) {
                    crystal = true;
                    helper.assertTrue(state.canSurvive(level, p), "Un racimo de aguja quedó sin soporte en " + p);
                    var facing = state.getValue(net.minecraft.world.level.block.AmethystClusterBlock.FACING);
                    helper.assertTrue(level.getBlockState(p.relative(facing.getOpposite())).is(com.hmc.zenkai.registry.ModBlocks.BUDDING_NAMEK_CRYSTAL.get()),
                            "Un racimo de aguja no sale de un cristal germinal: " + p);
                } else if (state.is(com.hmc.zenkai.registry.ModBlocks.NAMEKIAN_GOLD_ORE.get())) {
                    gold = true;
                }
            }
        }
        helper.assertTrue(crystal, "Ninguna aguja llevó racimos de cristal");
        helper.assertTrue(gold, "Ninguna aguja llevó veta de oro");
        helper.succeed();
    }

    /** El germinal pasa por los tres brotes hasta el racimo, no suelta nada y no cabe en una cápsula. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekBuddingCrystalRegrowsClusters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = farOrigin(helper, 10400);
        var blocks = List.of(com.hmc.zenkai.registry.ModBlocks.SMALL_NAMEK_CRYSTAL_BUD.get(),
                com.hmc.zenkai.registry.ModBlocks.MEDIUM_NAMEK_CRYSTAL_BUD.get(),
                com.hmc.zenkai.registry.ModBlocks.LARGE_NAMEK_CRYSTAL_BUD.get(),
                com.hmc.zenkai.registry.ModBlocks.NAMEK_CRYSTAL_CLUSTER.get());
        var budding = com.hmc.zenkai.registry.ModBlocks.BUDDING_NAMEK_CRYSTAL.get().defaultBlockState();
        level.setBlock(at, budding, 2);
        for (var side : net.minecraft.core.Direction.values()) {
            if (side != net.minecraft.core.Direction.UP) level.setBlock(at.relative(side), Blocks.STONE.defaultBlockState(), 2);
        }
        level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), 2);
        var random = net.minecraft.util.RandomSource.create(7);
        int stage = -1;
        for (int i = 0; i < 100_000 && stage < 3; i++) {
            budding.randomTick(level, at, random);
            int now = blocks.indexOf(level.getBlockState(at.above()).getBlock());
            if (now == stage) continue;
            helper.assertTrue(now == stage + 1, "El cristal saltó de la etapa " + stage + " a la " + now);
            stage = now;
        }
        helper.assertTrue(stage == 3, "El germinal no llegó a racimo, se quedó en la etapa " + stage);
        var pick = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
        for (int i = 0; i < 3; i++) {
            helper.assertTrue(net.minecraft.world.level.block.Block.getDrops(blocks.get(i).defaultBlockState(), level, at, null, null, pick).isEmpty(),
                    "Un brote sin terminar soltó algo");
        }
        helper.assertTrue(net.minecraft.world.level.block.Block.getDrops(budding, level, at, null, null, pick).isEmpty(), "El germinal soltó algo");
        helper.assertTrue(budding.is(ModTags.Blocks.CAPSULE_BLACKLIST_BLOCKS), "Una cápsula Hoi-Poi podría llevarse el germinal");
        helper.succeed();
    }

    private static com.hmc.zenkai.worldgen.structure.TemplateTiles.Tiles tiles(GameTestHelper helper, String name) {
        return com.hmc.zenkai.worldgen.structure.TemplateTiles.get(helper.getLevel().getStructureManager(),
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name)).orElseThrow();
    }

    private static int count(com.hmc.zenkai.worldgen.structure.TemplateTiles.Tiles tiles, net.minecraft.world.level.block.Block block) {
        var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings();
        int n = 0;
        for (var tile : tiles.tiles()) n += tile.template().filterBlocks(BlockPos.ZERO, settings, block).size();
        return n;
    }

    /** Las dos plantillas cargan con lo que tienen que llevar, y sus JSON de estructura y de set existen. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekLooseStructuresLoad(GameTestHelper helper) {
        var structures = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE);
        var sets = helper.getLevel().registryAccess().registryOrThrow(Registries.STRUCTURE_SET);
        for (String name : List.of("namek_ancient_ajisa", "namek_healing_spring", "namek_guru_house")) {
            var id = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name);
            helper.assertTrue(structures.containsKey(id), "Falta la estructura " + name);
            helper.assertTrue(sets.containsKey(id), "Falta el structure_set " + name);
        }
        var ajisa = tiles(helper, "namek_ancient_ajisa");
        helper.assertTrue(ajisa.size().getY() >= 55, "La ajisa ancestral mide " + ajisa.size());
        helper.assertTrue(count(ajisa, com.hmc.zenkai.registry.ModBlocks.AJISA_LEAVES.get()) > 5000, "La ajisa ancestral no tiene copas");
        helper.assertTrue(count(ajisa, com.hmc.zenkai.registry.ModBlocks.NAMEK_LAMP_MUSHROOM.get()) >= 4, "El hueco no tiene hongos");
        helper.assertTrue(count(ajisa, com.hmc.zenkai.registry.ModBlocks.NAMEK_BERRY_BUSH.get()) >= 8, "No hay arbustos de baya");
        var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings();
        for (var tile : ajisa.tiles()) {
            for (var info : tile.template().filterBlocks(BlockPos.ZERO, settings, com.hmc.zenkai.registry.ModBlocks.AJISA_LEAVES.get())) {
                if (!info.state().getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) {
                    helper.fail("La ajisa ancestral tiene hojas que se caerían");
                    return;
                }
            }
        }
        int water = count(tiles(helper, "namek_healing_spring"), com.hmc.zenkai.registry.ModBlocks.HEALING_WATER_BLOCK.get());
        helper.assertTrue(water >= 15 && water <= 25, "Fuentes de agua curativa en la poza: " + water);
        helper.succeed();
    }

    /** El aire blando solo quita árboles, el aire normal quita lo que haya y ninguno de los dos borra una esfera. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekTemplateProcessorsSpareTerrainAndDragonBalls(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = farOrigin(helper, 3800);
        var ball = com.hmc.zenkai.registry.ModBlocks.NAMEK_DRAGON_BALL_STONE.get();
        var stone = com.hmc.zenkai.registry.ModBlocks.NAMEKIAN_STONE.get();
        var tag = new net.minecraft.nbt.CompoundTag();
        // En una sección vacía el chunk descarta el cave_air (cuenta como «ya es aire»): la sección necesita un bloque.
        level.setBlock(at.above(), stone.defaultBlockState(), 2);
        var cases = List.of(
                new Object[]{Blocks.CAVE_AIR, com.hmc.zenkai.registry.ModBlocks.AJISA_LOG.get(), Blocks.CAVE_AIR},
                new Object[]{Blocks.CAVE_AIR, com.hmc.zenkai.registry.ModBlocks.AJISA_LEAVES.get(), Blocks.CAVE_AIR},
                new Object[]{Blocks.CAVE_AIR, stone, stone},
                new Object[]{Blocks.AIR, stone, Blocks.AIR},
                new Object[]{Blocks.AIR, ball, ball});
        for (Object[] c : cases) {
            var source = new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate();
            level.setBlock(at, ((net.minecraft.world.level.block.Block) c[0]).defaultBlockState(), 2);
            source.fillFromWorld(level, at, new net.minecraft.core.Vec3i(1, 1, 1), false, null);
            source.save(tag);
            var tiles = com.hmc.zenkai.worldgen.structure.TemplateTiles.split(source);
            var piece = new com.hmc.zenkai.worldgen.structure.TemplateTilePiece(level.getStructureManager(),
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "test"), tiles.tiles().get(0), at);
            level.setBlock(at, ((net.minecraft.world.level.block.Block) c[1]).defaultBlockState(), 2);
            piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(),
                    piece.getBoundingBox(), new net.minecraft.world.level.ChunkPos(at), at);
            var got = level.getBlockState(at).getBlock();
            helper.assertTrue(got == c[2], "Plantilla " + c[0] + " sobre " + c[1] + " dejó " + got + " y no " + c[2]);
        }
        helper.succeed();
    }

    /**
     * La nave de Freezer encuentra sitio en los generadores reales de Namek y de la Tierra. Con la huella de 132 y el agua
     * descartada no cabía en ninguno: medido el 2026-12-28, cabe en el 12 % (Namek) y el 24 % (Tierra) de los chunks válidos.
     */
    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 2400)
    public static void friezaShipFindsGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var access = level.registryAccess();
        String[][] cases = {{"namek", "namek_freezer_ship"}, {"minecraft:overworld", "freezer_ship"}};
        for (String[] c : cases) {
            var id = c[0].contains(":") ? net.minecraft.resources.ResourceLocation.parse(c[0]) : rl(c[0]);
            // El Overworld del servidor de pruebas es plano: el de verdad sale del preset normal.
            var stem = c[0].contains(":")
                    ? access.registryOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.NORMAL)
                            .createWorldDimensions().get(net.minecraft.world.level.dimension.LevelStem.OVERWORLD).orElseThrow()
                    : com.hmc.zenkai.worldgen.BiomeProbe.loadStem(level.getServer(),
                            net.minecraft.resources.ResourceKey.create(Registries.LEVEL_STEM, id));
            var gen = (net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator) stem.generator();
            var height = net.minecraft.world.level.LevelHeightAccessor.create(stem.type().value().minY(), stem.type().value().height());
            var structure = access.registryOrThrow(Registries.STRUCTURE).getOrThrow(
                    net.minecraft.resources.ResourceKey.create(Registries.STRUCTURE, rl(c[1])));
            var random = net.minecraft.world.level.levelgen.RandomState.create(gen.generatorSettings().value(),
                    access.lookupOrThrow(Registries.NOISE), 20261228L);
            // Basta con un sitio: medir los cientos de candidatos tardaba 44 s.
            boolean found = java.util.stream.IntStream.range(0, 24 * 24).parallel().anyMatch(cell -> {
                int cx = -960 + 80 * (cell / 24), cz = -960 + 80 * (cell % 24);
                return structure.generate(access, gen, gen.getBiomeSource(), random, level.getStructureManager(), 20261228L,
                        new net.minecraft.world.level.ChunkPos(cx, cz), 0, height, structure.biomes()::contains).isValid();
            });
            helper.assertTrue(found, c[1] + " no encuentra sitio");
        }
        helper.succeed();
    }
}
