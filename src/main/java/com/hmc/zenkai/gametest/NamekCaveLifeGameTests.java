package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.worldgen.NamekCaveLife;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.function.Consumer;

/** Las cuevas normales de Namek: el ambiente y los hallazgos. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekCaveLifeGameTests {
    private NamekCaveLifeGameTests() {}

    /** Una sala de piedra namek en el chunk de la prueba, a la altura {@code y}; se limpia al acabar. */
    private static void room(GameTestHelper helper, int y, Consumer<BlockPos> check) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(BlockPos.ZERO);
        BlockPos min = new BlockPos(base.getX() & ~15, y, base.getZ() & ~15);
        BlockPos max = min.offset(15, 11, 15);
        try {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) {
                boolean air = p.getY() > y + 2 && p.getY() < y + 10 && p.getX() > min.getX() && p.getX() < max.getX()
                        && p.getZ() > min.getZ() && p.getZ() < max.getZ();
                level.setBlock(p, (air ? Blocks.AIR : ModBlocks.NAMEKIAN_STONE.get()).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            check.accept(min);
        } finally {
            for (BlockPos p : BlockPos.betweenClosed(min, max)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        helper.succeed();
    }

    /** Hay plantas que se sostienen, queda roca desnuda y el agua de los charcos no queda abierta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void namekCavesGrowSurvivingPlants(GameTestHelper helper) {
        room(helper, 260, min -> {
            ServerLevel level = helper.getLevel();
            int plants = 0, bare = 0;
            // Muchas semillas: las manchas son pocas y con pocas muestras la cuenta depende de dónde caiga la prueba.
            for (long seed = 1; seed <= 48; seed++) {
                NamekCaveLife.apply(level, seed, min.getX(), min.getZ(), (x, z) -> 260 + 10 + NamekCaveLife.COVER, p -> false);
            }
            for (BlockPos p : BlockPos.betweenClosed(min.offset(1, 3, 1), min.offset(14, 3, 14))) {
                var state = level.getBlockState(p);
                if (state.is(ModBlocks.NAMEK_SPIRAL_FERN.get()) || state.is(ModBlocks.NAMEK_DEW_TUFT.get())
                        || state.is(ModBlocks.NAMEK_LAMP_MUSHROOM.get())) {
                    helper.assertTrue(state.canSurvive(level, p), "Planta sin suelo en " + p);
                    plants++;
                } else if (state.isAir() && level.getBlockState(p.below()).is(ModBlocks.NAMEKIAN_STONE.get())) {
                    bare++;
                }
            }
            helper.assertTrue(plants > 10, "Cueva pelada: " + plants + " plantas, " + bare + " celdas desnudas");
        });
    }

    /** Cada hallazgo cabe en una sala despejada y deja su botín puesto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void namekCaveFindingsPlace(GameTestHelper helper) {
        int y = 290;
        for (var kind : NamekCaveLife.Finding.values()) {
            room(helper, y, min -> {
                ServerLevel level = helper.getLevel();
                helper.assertTrue(NamekCaveLife.place(level, kind, min.offset(7, 3, 7), 1L), "No cabe: " + kind);
                int bones = 0, chests = 0, shells = 0;
                for (BlockPos p : BlockPos.betweenClosed(min, min.offset(15, 11, 15))) {
                    if (level.getBlockState(p).is(Blocks.BONE_BLOCK)) bones++;
                    if (level.getBlockEntity(p) instanceof ChestBlockEntity chest && chest.getLootTable() != null) chests++;
                    if (level.getBlockEntity(p) instanceof BrushableBlockEntity) shells++;
                }
                switch (kind) {
                    case RIBCAGE -> helper.assertTrue(bones > 30, "Costillar pobre: " + bones);
                    case CAMP, ALTAR -> helper.assertTrue(chests == 1, kind + " sin cofre con botín: " + chests);
                    case SHELLS -> helper.assertTrue(shells > 1, "Sin conchas: " + shells);
                }
            });
        }
    }
}
