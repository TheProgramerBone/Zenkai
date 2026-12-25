package com.hmc.zenkai.gametest;

import com.hmc.zenkai.util.DevPaths;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModConfiguredFeatures;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.featuresize.TwoLayersFeatureSize;
import net.minecraft.world.level.levelgen.feature.foliageplacers.DarkOakFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.foliageplacers.MegaJungleFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.foliageplacers.RandomSpreadFoliagePlacer;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.feature.trunkplacers.DarkOakTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.MegaJungleTrunkPlacer;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Capturas de los árboles de Namek SIN abrir el juego (herramienta interna, 2026-12-15): coloca cada árbol 3 veces sobre una
 * plataforma y dibuja su proyección frontal (tronco marrón, hojas por profundidad) en
 * {@code activo/maqueta-namek-1b/arboles_real.png} del banco, con alto, ancho y nº de hojas en el log. Solo lo lanza
 * {@code ./gradlew runDimensionMaps} (namespace {@code zenkai_maps}).
 */
@GameTestHolder("zenkai_maps")
@PrefixGameTestTemplate(false)
public final class NamekTreeShotsGameTests {
    private NamekTreeShotsGameTests() {}

    private static final int SCALE = 6, CELL = 44, HEIGHT = 52;

    /** Árbol de pantano candidato, con bloques de ajisa de relleno (solo importa la forma). */
    private static ConfiguredFeature<?, ?> swamp(net.minecraft.world.level.levelgen.feature.trunkplacers.TrunkPlacer t,
                                                 net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer f) {
        return new ConfiguredFeature<>(Feature.TREE, new TreeConfiguration.TreeConfigurationBuilder(
                BlockStateProvider.simple(ModBlocks.AJISA_LOG.get()), t,
                BlockStateProvider.simple(ModBlocks.AJISA_LEAVES.get()), f,
                new TwoLayersFeatureSize(1, 0, 2)).ignoreVines().build());
    }

    @GameTest(templateNamespace = "zenkai_maps", template = "empty", timeoutTicks = 20_000)
    public static void shootNamekTrees(GameTestHelper helper) throws IOException {
        var level = helper.getLevel();
        var gen = level.getChunkSource().getGenerator();
        var cf = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE);
        Map<String, ConfiguredFeature<?, ?>> trees = new LinkedHashMap<>();
        for (String id : List.of("ajisa_small", "ajisa_tree", "ajisa_large", "ajisa_mix_forest", "ajisa_mix_giant", "mire_tree")) {
            trees.put(id, cf.getOrThrow(ResourceKey.create(Registries.CONFIGURED_FEATURE,
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, id))));
        }

        Path out = DevPaths.banco(FMLPaths.GAMEDIR.get().toAbsolutePath().normalize().getParent())
                .resolve("activo/maqueta-namek-1b");
        Files.createDirectories(out);
        int base = helper.absolutePos(BlockPos.ZERO).getY() + 5;
        int ox = helper.absolutePos(BlockPos.ZERO).getX() + 200, oz = helper.absolutePos(BlockPos.ZERO).getZ();
        BufferedImage sheet = new BufferedImage(3 * CELL * SCALE, trees.size() * HEIGHT * SCALE, BufferedImage.TYPE_INT_RGB);
        int row = 0;
        for (var e : trees.entrySet()) {
            int rowZ = oz + row * 60;
            // plataforma + aire limpio
            for (int x = -2; x < 3 * CELL + 2; x++)
                for (int z = -22; z <= 22; z++) {
                    level.setBlock(new BlockPos(ox + x, base, rowZ + z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    for (int y = 1; y < HEIGHT; y++) level.setBlock(new BlockPos(ox + x, base + y, rowZ + z), Blocks.AIR.defaultBlockState(), 2);
                }
            List<String> stats = new ArrayList<>();
            for (int k = 0; k < 3; k++) {
                BlockPos at = new BlockPos(ox + k * CELL + CELL / 2, base + 1, rowZ);
                boolean ok = e.getValue().place(level, gen, RandomSource.create(1000 + k * 77L), at);
                int minY = 99, maxY = -1, minX = 999, maxX = -999, leaves = 0, doomed = 0;
                for (int x = 0; x < CELL; x++) for (int z = -22; z <= 22; z++) for (int y = 1; y < HEIGHT; y++) {
                    BlockState st = level.getBlockState(new BlockPos(ox + k * CELL + x, base + y, rowZ + z));
                    if (st.isAir()) continue;
                    maxY = Math.max(maxY, y); minY = Math.min(minY, y); minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    if ((st.is(ModBlocks.AJISA_LEAVES.get()) || st.is(ModBlocks.MIRE_LEAVES.get()))) {
                        leaves++;
                        // hojas que se caerían solas: a 7 o más del tronco y sin ser persistentes (FarLeavesDecorator)
                        if (st.getValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE) >= 7
                                && !st.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) doomed++;
                    }
                }
                stats.add(ok ? String.format(Locale.ROOT, "alto %d ancho %d hojas %d (se caerían %d)", maxY, maxX - minX + 1, leaves, doomed) : "NO SE COLOCÓ");
            }
            Zenkai.LOGGER.info("[TreeShots] {}: {}", e.getKey(), stats);
            for (int x = 0; x < 3 * CELL; x++) for (int y = 1; y < HEIGHT; y++) {
                int rgb = 0x9FD8A0 - 0x000000; rgb = 0xA8DCB0;
                for (int z = -22; z <= 22; z++) {
                    BlockState st = level.getBlockState(new BlockPos(ox + x, base + y, rowZ + z));
                    if (st.isAir()) continue;
                    double shade = 1.0 - (z + 22) / 90.0;
                    int c = (st.is(ModBlocks.AJISA_LEAVES.get()) || st.is(ModBlocks.MIRE_LEAVES.get())) ? (e.getKey().startsWith("mire") ? 0x2E7D5A : 0x2A7EBC) : 0x6B4F3A;
                    rgb = ((int) (((c >> 16) & 255) * shade) << 16) | ((int) (((c >> 8) & 255) * shade) << 8) | (int) ((c & 255) * shade);
                    break;
                }
                for (int dx = 0; dx < SCALE; dx++) for (int dy = 0; dy < SCALE; dy++)
                    sheet.setRGB(x * SCALE + dx, (row * HEIGHT + (HEIGHT - 1 - y)) * SCALE + dy, rgb);
            }
            row++;
        }
        ImageIO.write(sheet, "png", out.resolve("arboles_real.png").toFile());
        helper.succeed();
    }
}
