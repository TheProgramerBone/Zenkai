package com.hmc.zenkai.gametest;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.BiomeProbe;
import com.hmc.zenkai.worldgen.DimensionBiomeTables;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.Reader;

/**
 * Herramientas de dimensiones (2026-12-10): la tabla de datagen es lo que carga el servidor, y la sonda genérica corre en
 * Namek y Otherworld (escribe su reparto en el log con {@code [BiomeProbe]}, para comparar antes y después de un rediseño).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DimensionBiomeTableGameTests {
    private DimensionBiomeTableGameTests() {}

    /** El JSON que carga el servidor es exactamente el de la tabla (si alguien edita el generado a mano, falla). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dimensionJsonMatchesTable(GameTestHelper helper) {
        var rm = helper.getLevel().getServer().getResourceManager();
        for (DimensionBiomeTables.Dimension dim : DimensionBiomeTables.ALL) {
            ResourceLocation file = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "dimension/" + dim.name() + ".json");
            JsonElement loaded;
            try (Reader r = rm.getResourceOrThrow(file).openAsReader()) {
                loaded = JsonParser.parseReader(r);
            } catch (Exception e) {
                throw new RuntimeException("No se pudo leer " + file, e);
            }
            helper.assertTrue(loaded.equals(DimensionBiomeTables.toJson(dim)), "El JSON de " + file + " no coincide con la tabla");
        }
        helper.succeed();
    }

    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void probeCustomDimensions(GameTestHelper helper) {
        var access = helper.getLevel().getServer();
        long seed = 62890840L;
        String namek = BiomeProbe.probe(access, stem("namek"), seed, 2000, 64, true, 0);
        String other = BiomeProbe.probe(access, stem("otherworld"), seed, 2000, 64, true, 0);
        String hfil = BiomeProbe.probe(access, stem("otherworld"), seed, 2000, 64, false, 0);
        Zenkai.LOGGER.info("[BiomeProbe] {}", namek);
        Zenkai.LOGGER.info("[BiomeProbe] {}", other);
        Zenkai.LOGGER.info("[BiomeProbe] {}", hfil);
        helper.assertTrue(namek.contains("zenkai:namek_plains"), "La sonda no ve namek_plains");
        helper.succeed();
    }

    private static ResourceKey<net.minecraft.world.level.dimension.LevelStem> stem(String name) {
        return ResourceKey.create(Registries.LEVEL_STEM, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name));
    }
}
