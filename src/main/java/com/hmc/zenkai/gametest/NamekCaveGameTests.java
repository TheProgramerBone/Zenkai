package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.NamekCrackedStoneBlock;
import com.hmc.zenkai.content.block.NamekHangingCrystalBlock;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModFeatures;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.worldgen.NamekCaveKi;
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
    public static void hangingCrystalFallsWithoutSupport(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos roof = helper.absolutePos(new BlockPos(1, 8, 1));
        BlockState crystal = ModBlocks.NAMEK_HANGING_CRYSTAL.get().defaultBlockState();
        level.setBlock(roof, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(roof.below(), crystal, Block.UPDATE_ALL);
        level.setBlock(roof.below(2), crystal, Block.UPDATE_ALL);
        helper.assertTrue(!crystal.getValue(NamekHangingCrystalBlock.NATURAL), "Uno colocado no puede nacer natural: sería ki infinito");
        level.setBlock(roof, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        helper.runAfterDelay(8, () -> {
            helper.assertTrue(!level.getBlockState(roof.below()).is(crystal.getBlock()), "La base no se soltó");
            helper.assertTrue(!level.getBlockState(roof.below(2)).is(crystal.getBlock())
                    || roof.below(2).getY() < roof.getY() - 4, "La punta no se soltó");
            helper.succeed();
        });
    }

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

    /** Geoda, bolsa y poza, cada una en un bloque de piedra namek levantado en el aire. */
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
            helper.assertTrue(run(level, ModFeatures.NAMEK_CRYSTAL_GEODE.get(), center), "La geoda no se colocó");
            int budding = 0;
            for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                if (level.getBlockState(p).is(ModBlocks.BUDDING_NAMEK_CRYSTAL.get())) budding++;
            }
            helper.assertTrue(budding == 1, "La geoda trae " + budding + " germinales y debe traer 1");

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

    private static boolean run(ServerLevel level, Feature<NoneFeatureConfiguration> feature, BlockPos origin) {
        return feature.place(NoneFeatureConfiguration.INSTANCE, level, level.getChunkSource().getGenerator(), RandomSource.create(7L), origin);
    }

    private static void fill(ServerLevel level, BlockPos min, BlockPos max, BlockState state) {
        for (BlockPos p : BlockPos.betweenClosed(min, max)) {
            level.setBlock(p, state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }
}
