package com.hmc.zenkai.gametest;

import com.hmc.zenkai.util.DevPaths;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.DimensionMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Mapas de dimensiones para diseñar relieve sin abrir el juego. Vive en el namespace de gametests {@code zenkai_maps}, que
 * solo activa {@code ./gradlew runDimensionMaps}: la batería normal no lo corre (NeoForge filtra por el namespace de la
 * PLANTILLA, de ahí su {@code data/zenkai_maps/structure/empty.nbt}). Opcional: {@code run/zenkai_maps.txt}
 * con líneas «dimensión seed píxeles bloques_por_píxel». Salida en {@code activo/mapas/} del banco ({@link DevPaths}).
 */
@GameTestHolder("zenkai_maps")
@PrefixGameTestTemplate(false)
public final class DimensionMapGameTests {
    private DimensionMapGameTests() {}

    @GameTest(templateNamespace = "zenkai_maps", template = "empty", timeoutTicks = 100_000)
    public static void renderDimensionMaps(GameTestHelper helper) throws IOException {
        Path game = FMLPaths.GAMEDIR.get().toAbsolutePath().normalize();
        Path config = game.resolve("zenkai_maps.txt");
        List<String> lines = Files.exists(config) ? Files.readAllLines(config) : List.of("namek 62890840 512 8");
        Path out = DevPaths.banco(game.getParent()).resolve("activo/mapas");
        for (String line : lines) {
            String[] parts = line.trim().split("\\s+");
            if (parts.length < 4) continue;
            var key = ResourceKey.create(Registries.LEVEL_STEM,
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, parts[0]));
            Zenkai.LOGGER.info("[DimensionMap] {}", DimensionMap.render(helper.getLevel().getServer(), key,
                    Long.parseLong(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]), out));
        }
        helper.succeed();
    }
}
