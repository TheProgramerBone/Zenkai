package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModConfiguredFeatures;
import com.hmc.zenkai.registry.ModTags;
import com.hmc.zenkai.worldgen.BiomeProbe;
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
                ModBiomes.NAMEK_SHORE, ModBiomes.NAMEK_OCEAN, ModBiomes.NAMEK_SPIRES, ModBiomes.NAMEK_SWAMP, ModBiomes.NAMEK_GIANT_FOREST);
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
        var expected = java.util.Map.of(
                ModBiomes.NAMEK_PLAINS, com.hmc.zenkai.worldgen.NamekPalette.PLAINS,
                ModBiomes.NAMEK_FOREST, com.hmc.zenkai.worldgen.NamekPalette.FOREST,
                ModBiomes.NAMEK_GIANT_FOREST, com.hmc.zenkai.worldgen.NamekPalette.GIANT_FOREST,
                ModBiomes.NAMEK_HILLS, com.hmc.zenkai.worldgen.NamekPalette.HILLS,
                ModBiomes.NAMEK_SHORE, com.hmc.zenkai.worldgen.NamekPalette.SHORE,
                ModBiomes.NAMEK_SPIRES, com.hmc.zenkai.worldgen.NamekPalette.SPIRES,
                ModBiomes.NAMEK_SWAMP, com.hmc.zenkai.worldgen.NamekPalette.SWAMP);
        for (var e : expected.entrySet()) {
            Biome biome = biomes.getOrThrow(e.getKey());
            var colors = com.hmc.zenkai.worldgen.NamekPalette.of(biome);
            helper.assertTrue(colors == e.getValue(), "Paleta equivocada en " + e.getKey().location());
            helper.assertTrue(biome.getSpecialEffects().getFoliageColorOverride().orElse(-1) == e.getValue().foliage(),
                    "Follaje equivocado en " + e.getKey().location());
        }
        helper.succeed();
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
        helper.succeed();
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
}
