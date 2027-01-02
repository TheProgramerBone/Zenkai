package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.NamekCrackedStoneBlock;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModFeatures;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.worldgen.NamekCaveKi;
import com.hmc.zenkai.worldgen.NamekNest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Bloques y features de las cuevas de Namek (1d). */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekCaveGameTests {
    private NamekCaveGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void crackedStoneYieldsToKi(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 30, 1));
        BlockState placed = ModBlocks.NAMEK_CRACKED_STONE.get().defaultBlockState();
        BlockState natural = placed.setValue(NamekCrackedStoneBlock.NATURAL, true);
        var rule = level.getGameRules().getRule(ModGameRules.ENABLE_KI_GRIEFING);
        boolean before = rule.get();
        rule.set(false, level.getServer());
        try {
            level.setBlock(at, placed, Block.UPDATE_CLIENTS);
            NamekCaveKi.onImpact(level, Vec3.atCenterOf(at), 1.0, null);
            helper.assertTrue(level.getBlockState(at).is(placed.getBlock()), "La colocada cayó con el grifeo apagado");
            level.setBlock(at, natural, Block.UPDATE_CLIENTS);
            level.setBlock(at.above(), natural, Block.UPDATE_CLIENTS);
            NamekCaveKi.onImpact(level, Vec3.atCenterOf(at), 1.0, null);
            helper.assertTrue(level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir(), "El tapón natural no cayó entero");
            rule.set(true, level.getServer());
            level.setBlock(at, placed, Block.UPDATE_CLIENTS);
            NamekCaveKi.onImpact(level, Vec3.atCenterOf(at), 1.0, null);
            helper.assertTrue(level.getBlockState(at).isAir(), "La colocada no cayó con el grifeo encendido");
        } finally {
            rule.set(before, level.getServer());
        }
        helper.succeed();
    }

    /** Bolsa y poza, cada una en un bloque de piedra namek levantado en el aire. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekCaveFeaturesPlaceWhatWasDecided(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(1, 100, 1));
        BlockState stone = ModBlocks.NAMEKIAN_STONE.get().defaultBlockState();
        int r = 9;
        BlockPos min = center.offset(-r, -r, -r);
        BlockPos max = center.offset(r, r, r);
        try {
            fill(level, min, max, stone);
            // Un pasillo de cueva a la izquierda, con suelo, y roca de sobra a la derecha.
            fill(level, center.offset(-6, 0, -6), center.offset(-3, 2, 6), Blocks.CAVE_AIR.defaultBlockState());
            helper.assertTrue(run(level, ModFeatures.NAMEK_CAVE_POCKET.get(), center.offset(-4, 0, 0)), "La bolsa no se colocó");
            int plugs = 0;
            ChestBlockEntity chest = null;
            for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                if (level.getBlockState(p).is(ModBlocks.NAMEK_CRACKED_STONE.get())) {
                    helper.assertTrue(level.getBlockState(p).getValue(NamekCrackedStoneBlock.NATURAL), "Tapón sin marca natural");
                    plugs++;
                }
                if (level.getBlockEntity(p) instanceof ChestBlockEntity found) chest = found;
            }
            helper.assertTrue(plugs == 2, "El tapón tiene " + plugs + " bloques y deben ser 2");
            helper.assertTrue(chest != null && chest.getLootTable() != null, "La bolsa no tiene cofre con tabla");
            helper.assertTrue(level.getServer().reloadableRegistries().getLootTable(chest.getLootTable())
                    != net.minecraft.world.level.storage.loot.LootTable.EMPTY, "La tabla de la bolsa no carga");

            level.setBlock(chest.getBlockPos(), stone, Block.UPDATE_CLIENTS);
            fill(level, min, max, stone);
            fill(level, center.offset(-4, 0, -4), center.offset(4, 3, 4), Blocks.CAVE_AIR.defaultBlockState());
            helper.assertTrue(run(level, ModFeatures.NAMEK_HEALING_POOL.get(), center), "La poza no se colocó");
            helper.assertTrue(level.getBlockState(center.below()).is(ModBlocks.HEALING_WATER_BLOCK.get()), "La poza no es de agua curativa");
        } finally {
            fill(level, min, max, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /**
     * Cada plantilla propia: sus bloques existen (uno mal escrito se carga como aire, sin aviso) y cada cofre con
     * botín apunta a una tabla que carga.
     */
    @HeavyTest
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void structureBlocksAndLootTablesExist(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var files = server.getResourceManager().listResources("structure",
                id -> id.getNamespace().equals(Zenkai.MOD_ID) && id.getPath().endsWith(".nbt"));
        java.util.List<String> errors = new java.util.ArrayList<>();
        int tables = 0;
        for (var entry : files.entrySet()) {
            try (var in = entry.getValue().open()) {
                var tag = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                for (var t : tag.getList("palette", 10)) {
                    String name = ((net.minecraft.nbt.CompoundTag) t).getString("Name");
                    if (!net.minecraft.core.registries.BuiltInRegistries.BLOCK
                            .containsKey(net.minecraft.resources.ResourceLocation.parse(name))
                            && (name.startsWith("zenkai:") || name.startsWith("minecraft:"))) {
                        errors.add(entry.getKey() + ": bloque " + name);
                    }
                }
                for (var t : tag.getList("blocks", 10)) {
                    String table = ((net.minecraft.nbt.CompoundTag) t).getCompound("nbt").getString("LootTable");
                    if (table.isEmpty()) continue;
                    tables++;
                    var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                            net.minecraft.resources.ResourceLocation.parse(table));
                    if (server.reloadableRegistries().getLootTable(key)
                            == net.minecraft.world.level.storage.loot.LootTable.EMPTY) {
                        errors.add(entry.getKey() + ": tabla " + table);
                    }
                }
            } catch (java.io.IOException e) {
                errors.add(entry.getKey() + ": " + e);
            }
        }
        helper.assertTrue(errors.isEmpty(), String.join("; ", errors));
        helper.assertTrue(tables > 0, "Ninguna plantilla tiene cofres con botín");
        helper.succeed();
    }

    /** El nido en un macizo de piedra namek levantado en el aire: cámara, cáscara (que tapa las menas) y huevos apoyados. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void namekNestChamberIsBuiltAsDesigned(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(1, 1, 1));
        int cx = base.getX(), cz = base.getZ(), floor = 230;
        var chamber = new NamekNest.Chamber(cx, floor, cz, 4242L);
        int r = 30;
        BlockPos min = new BlockPos(cx - r, floor - 12, cz - r);
        BlockPos max = new BlockPos(cx + r - 1, floor + 28, cz + r - 1);
        BlockPos ore = new BlockPos(cx + 20, floor + 4, cz);
        try {
            fill(level, min, max, ModBlocks.NAMEKIAN_STONE.get().defaultBlockState());
            level.setBlock(ore, Blocks.IRON_ORE.defaultBlockState(), Block.UPDATE_CLIENTS);
            // Una cueva de ruido que cruza por debajo del montón: el suelo de la cámara tiene que salir entero igual.
            fill(level, new BlockPos(cx - 20, floor - 6, cz - 4), new BlockPos(cx + 20, floor + 1, cz + 4), Blocks.AIR.defaultBlockState());
            NamekNest.apply(level, chamber, min.getX(), min.getZ(), max.getX(), max.getZ(), false);
            helper.assertTrue(level.getBlockState(new BlockPos(cx, floor + 9, cz)).isAir(), "La cámara no está hueca");
            int holes = 0;
            for (int dx = -13; dx <= 13; dx++) {
                for (int dz = -13; dz <= 13; dz++) {
                    if (dx * dx + dz * dz > 169) continue;
                    for (int y = floor - 3; y <= floor; y++) {
                        if (level.getBlockState(new BlockPos(cx + dx, y, cz + dz)).isAir()) holes++;
                    }
                }
            }
            helper.assertTrue(holes == 0, "El suelo del nido tiene " + holes + " huecos");
            helper.assertTrue(!level.getBlockState(ore).is(Blocks.IRON_ORE), "La cáscara dejó una mena a la vista");
            int eggs = 0, nacre = 0, rib = 0, shell = 0, sand = 0;
            for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                BlockState state = level.getBlockState(p);
                if (state.is(ModBlocks.NAMEK_PEARL_EGGS.get())) {
                    eggs++;
                    helper.assertTrue(state.canSurvive(level, p), "Huevo sin apoyo en " + p);
                    helper.assertTrue(p.distSqr(new BlockPos(cx, p.getY(), cz)) < 64, "Huevo fuera del montón en " + p);
                }
                if (state.is(ModBlocks.NAMEK_NACRE.get())) nacre++;
                if (state.is(ModBlocks.NAMEK_NACRE_RIB.get())) rib++;
                if (state.is(ModBlocks.NAMEK_SHELL_STONE.get())) shell++;
                if (state.is(ModBlocks.NAMEKIAN_SAND.get())) sand++;
            }
            helper.assertTrue(eggs >= 9 && eggs <= 11, "Hay " + eggs + " huevos y el montón es de unos 11");
            helper.assertTrue(nacre > 800 && rib > 100, "Poco nácar: " + nacre + " y " + rib + " de costilla");
            helper.assertTrue(shell > 40 && sand > 300, "Poco suelo: " + shell + " de conchas y " + sand + " de arena");
            helper.assertTrue(canWalkOut(level, new BlockPos(cx, floor + 6, cz - 12), min, max), "No se puede salir de la cámara: las galerías están tapiadas");
            String dump = System.getenv("ZENKAI_NEST_DUMP");
            if (dump != null) {
                var out = new StringBuilder();
                for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                    BlockState state = level.getBlockState(p);
                    if (state.isAir()) continue;
                    out.append(p.getX() - min.getX()).append(' ').append(p.getY() - min.getY()).append(' ').append(p.getZ() - min.getZ())
                            .append(' ').append(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()).append('\n');
                }
                try {
                    java.nio.file.Files.writeString(java.nio.file.Path.of(dump), out);
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            }
        } finally {
            fill(level, min, max, Blocks.AIR.defaultBlockState());
        }
        helper.succeed();
    }

    /** ¿Hay un camino de aire de dos bloques de alto desde {@code start} hasta un costado de la caja? */
    private static boolean canWalkOut(ServerLevel level, BlockPos start, BlockPos min, BlockPos max) {
        var seen = new java.util.HashSet<BlockPos>();
        var queue = new java.util.ArrayDeque<BlockPos>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            if (p.getX() == min.getX() || p.getX() == max.getX() || p.getZ() == min.getZ() || p.getZ() == max.getZ()) return true;
            for (var d : net.minecraft.core.Direction.values()) {
                BlockPos n = p.relative(d);
                if (n.getY() <= min.getY() || n.getY() >= max.getY() || seen.contains(n)) continue;
                if (!level.getBlockState(n).isAir() || !level.getBlockState(n.above()).isAir()) continue;
                seen.add(n);
                queue.add(n);
            }
        }
        return false;
    }

    private static boolean run(ServerLevel level, Feature<NoneFeatureConfiguration> feature, BlockPos origin) {
        return feature.place(NoneFeatureConfiguration.INSTANCE, level, level.getChunkSource().getGenerator(), RandomSource.create(7L), origin);
    }

    private static void fill(ServerLevel level, BlockPos min, BlockPos max, BlockState state) {
        for (BlockPos p : BlockPos.betweenClosed(min, max)) {
            level.setBlock(p, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    /** Un acuífero pegado a la gruta no se cuela por la bóveda: se talla dentro de agua y nada mojado queda junto al aire. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void namekGrottoKeepsAquifersOut(GameTestHelper helper) {
        net.minecraft.server.level.ServerLevel level = helper.getLevel();
        net.minecraft.core.BlockPos base = helper.absolutePos(net.minecraft.core.BlockPos.ZERO);
        int x0 = base.getX() & ~15, z0 = base.getZ() & ~15, water = 232;
        var min = new net.minecraft.core.BlockPos(x0, water + 1, z0);
        var max = new net.minecraft.core.BlockPos(x0 + 15, water + 20, z0 + 15);
        int air = 0;
        try {
            for (long seed = 1; seed <= 4; seed++) {
                for (var p : net.minecraft.core.BlockPos.betweenClosed(min, max)) {
                    level.setBlock(p, net.minecraft.world.level.block.Blocks.WATER.defaultBlockState(), 2);
                }
                // El borde de la gruta central cruza el chunk.
                var layout = com.hmc.zenkai.worldgen.NamekGrotto.layout(seed, x0 - 10, z0 + 8, water);
                com.hmc.zenkai.worldgen.NamekGrotto.apply(level, layout, x0, z0, x0 + 15, z0 + 15);
                for (var p : net.minecraft.core.BlockPos.betweenClosed(min.offset(1, 0, 1), max.offset(-1, -1, -1))) {
                    if (!level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.CAVE_AIR)) continue;
                    air++;
                    for (var d : net.minecraft.core.Direction.values()) {
                        if (d == net.minecraft.core.Direction.DOWN) continue;
                        helper.assertTrue(level.getFluidState(p.relative(d)).isEmpty(), "Entra agua en la gruta por " + p.relative(d) + ", semilla " + seed);
                    }
                }
            }
        } finally {
            for (var p : net.minecraft.core.BlockPos.betweenClosed(min.below(12), max)) {
                level.setBlock(p, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            }
        }
        helper.assertTrue(air > 500, "Casi no se talló: " + air);
        helper.succeed();
    }
}
