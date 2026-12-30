package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** El talado agachado: cae el árbol entero, y una columna de troncos sin hojas naturales no. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TreeFellingGameTests {
    private TreeFellingGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void crouchedAxeFellsTreeButNotBuildings(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_AXE));
        sp.setShiftKeyDown(true);
        BlockPos tree = new BlockPos(1, 2, 1), pillar = new BlockPos(6, 2, 6);
        for (int y = 0; y < 4; y++) {
            helper.setBlock(tree.above(y), Blocks.OAK_LOG);
            helper.setBlock(pillar.above(y), Blocks.OAK_LOG);
        }
        var leaves = Blocks.OAK_LEAVES.defaultBlockState();
        for (BlockPos side : new BlockPos[]{tree.above(3).east(), tree.above(3).west(), tree.above(3).north(), tree.above(4)}) {
            helper.setBlock(side, leaves);
        }
        // Hojas puestas a mano: no convierten la columna en árbol.
        for (BlockPos side : new BlockPos[]{pillar.above(3).east(), pillar.above(3).west(), pillar.above(3).north(), pillar.above(4)}) {
            helper.setBlock(side, leaves.setValue(LeavesBlock.PERSISTENT, true));
        }
        // Hoja lejana persistente de Namek (así las deja el generador): tiene que caer con la copa.
        BlockPos far = tree.above(5);
        helper.setBlock(far, ModBlocks.AJISA_LEAVES.get().defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
        sp.gameMode.destroyBlock(helper.absolutePos(tree));
        sp.gameMode.destroyBlock(helper.absolutePos(pillar));
        for (int y = 0; y < 4; y++) helper.assertBlockPresent(Blocks.AIR, tree.above(y));
        for (int y = 1; y < 4; y++) helper.assertBlockPresent(Blocks.OAK_LOG, pillar.above(y));
        helper.assertBlockPresent(Blocks.AIR, tree.above(3).east());
        helper.assertBlockPresent(Blocks.AIR, far);
        helper.assertBlockPresent(Blocks.OAK_LEAVES, pillar.above(4));
        helper.succeed();
    }
}
