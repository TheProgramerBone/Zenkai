package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.ScouterBenchBlockEntity;
import com.hmc.zenkai.feature.sense.ScouterTintCost;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Banco de scouter (2026-11-29): el tinte RGB pide cada tinte en proporción a su canal y se cobra de los tres huecos del
 * banco; cada hueco solo acepta su tinte.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScouterBenchGameTests {
    private ScouterBenchGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tintCostFollowsEachChannel(GameTestHelper h) {
        ScouterTintCost cost = ScouterTintCost.DEFAULT;   // 4 tintes por canal a 255, sin mínimo
        ScouterTintCost.Quote red = cost.quote(0xFF0000);
        h.assertTrue(red.red() == 4 && red.green() == 0 && red.blue() == 0, "Rojo puro: solo 4 rojos");
        ScouterTintCost.Quote white = cost.quote(0xFFFFFF);
        h.assertTrue(white.red() == 4 && white.green() == 4 && white.blue() == 4, "Blanco: 4 de cada");
        ScouterTintCost.Quote black = cost.quote(0x000000);
        h.assertTrue(black.red() + black.green() + black.blue() == 0, "Negro: ningún tinte");
        ScouterTintCost.Quote dim = cost.quote(0x000010);
        h.assertTrue(dim.blue() == 1 && dim.red() == 0, "Un canal encendido, por poco que sea, pide 1");
        ScouterTintCost.Quote mid = cost.quote(0x80FF40);
        h.assertTrue(mid.red() == 2 && mid.green() == 4 && mid.blue() == 1, "Mezcla: 2 / 4 / 1 (" + mid + ")");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tintIsPaidFromTheDyeSlots(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.SCOUTER_BENCH.get());
        ScouterBenchBlockEntity be = (ScouterBenchBlockEntity) h.getBlockEntity(POS);
        h.assertTrue(be.canPlaceItem(ScouterBenchBlockEntity.SLOT_DYE_RED, new ItemStack(Items.RED_DYE)), "Rojo en su hueco");
        h.assertTrue(!be.canPlaceItem(ScouterBenchBlockEntity.SLOT_DYE_RED, new ItemStack(Items.BLUE_DYE)), "Azul no va en el rojo");
        h.assertTrue(!be.canPlaceItem(ScouterBenchBlockEntity.SLOT_DYE_GREEN, new ItemStack(Items.LIME_DYE)), "Lima no es verde");

        ScouterTintCost.Quote q = ScouterTintCost.DEFAULT.quote(0xFF00FF);   // magenta: 4 rojos y 4 azules
        be.setItem(ScouterBenchBlockEntity.SLOT_DYE_RED, new ItemStack(Items.RED_DYE, 5));
        be.setItem(ScouterBenchBlockEntity.SLOT_DYE_BLUE, new ItemStack(Items.BLUE_DYE, 3));
        h.assertTrue(!q.canAfford(be), "Con 3 azules no llega");
        be.setItem(ScouterBenchBlockEntity.SLOT_DYE_BLUE, new ItemStack(Items.BLUE_DYE, 4));
        h.assertTrue(q.canAfford(be), "Con 4 azules sí (el verde no hace falta)");
        q.consume(be);
        h.assertTrue(be.getItem(ScouterBenchBlockEntity.SLOT_DYE_RED).getCount() == 1
                && be.getItem(ScouterBenchBlockEntity.SLOT_DYE_BLUE).isEmpty(), "Cobra 4 y 4 de los huecos");
        h.succeed();
    }
}
