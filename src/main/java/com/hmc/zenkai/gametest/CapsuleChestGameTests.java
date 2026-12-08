package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.capsule.CapsuleChest;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Cápsula-baúl (0.7.2): ida y vuelta con el contenido intacto, el cofre doble entero (§3.8), una copia del ítem ya soltado sale vacía (anti-duplicado),
 * rechazos (sin inventario, con una cápsula dentro) y veto en el deseo de duplicar.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CapsuleChestGameTests {
    private CapsuleChestGameTests() {}

    private static final BlockPos CHEST = new BlockPos(1, 1, 1);
    private static final BlockPos PLACE = new BlockPos(3, 1, 1);

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void roundTripKeepsContentsAndCopiesComeOutEmpty(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        helper.setBlock(CHEST, Blocks.CHEST);
        ChestBlockEntity chest = helper.getBlockEntity(CHEST);
        chest.setItem(0, new ItemStack(Items.DIAMOND, 12));
        chest.setItem(5, new ItemStack(Items.IRON_INGOT, 30));

        ItemStack capsule = new ItemStack(ModItems.CAPSULE_CHEST.get());
        var out = CapsuleChest.capture(helper.getLevel(), helper.absolutePos(CHEST), sp, capsule);
        helper.assertTrue(out == CapsuleChest.Outcome.OK, "Guarda el cofre: " + out);
        helper.assertBlockPresent(Blocks.AIR, CHEST);
        helper.assertTrue(CapsuleChest.isFull(capsule), "La cápsula queda llena");
        helper.assertTrue(ServerConfig.isBanned(capsule), "Llena no se puede duplicar con el deseo");
        helper.assertFalse(ServerConfig.isBanned(new ItemStack(ModItems.CAPSULE_CHEST.get())), "Vacía sí");

        ItemStack copy = capsule.copy();   // un clon (creativo, otro mod): apunta al mismo archivo
        out = CapsuleChest.release(helper.getLevel(), helper.absolutePos(PLACE), Direction.NORTH, sp, capsule);
        helper.assertTrue(out == CapsuleChest.Outcome.OK, "Lo pone: " + out);
        ChestBlockEntity back = helper.getBlockEntity(PLACE);
        helper.assertTrue(back.getItem(0).is(Items.DIAMOND) && back.getItem(0).getCount() == 12
                && back.getItem(5).getCount() == 30, "Contenido intacto");
        helper.assertFalse(CapsuleChest.isFull(capsule), "Al soltarla queda vacía");

        out = CapsuleChest.release(helper.getLevel(), helper.absolutePos(CHEST), Direction.NORTH, sp, copy);
        helper.assertTrue(out == CapsuleChest.Outcome.MISSING, "La copia no duplica: " + out);
        helper.assertBlockPresent(Blocks.AIR, CHEST);
        helper.assertFalse(CapsuleChest.isFull(copy), "La copia queda vacía");
        helper.succeed();
    }

    /**
     * §3.8 (decisión 2026-12-08): un cofre doble se lleva ENTERO en un solo archivo; al soltarlo girado sale doble, cada
     * mitad con lo suyo; si el hueco de la pareja está ocupado no coloca nada y la cápsula sigue llena (ni se pierde ni se
     * duplica), y una copia del ítem ya soltado sale vacía.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void doubleChestTravelsWholeAndNeverDuplicates(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var left = Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, ChestType.LEFT);
        var right = left.setValue(ChestBlock.TYPE, ChestType.RIGHT);
        BlockPos a = new BlockPos(1, 1, 1), b = new BlockPos(2, 1, 1);   // LEFT mirando al norte se une hacia el este
        helper.setBlock(a, left);
        helper.setBlock(b, right);
        ((ChestBlockEntity) helper.getBlockEntity(a)).setItem(0, new ItemStack(Items.DIAMOND, 5));
        ((ChestBlockEntity) helper.getBlockEntity(b)).setItem(0, new ItemStack(Items.EMERALD, 7));

        ItemStack capsule = new ItemStack(ModItems.CAPSULE_CHEST.get());
        var out = CapsuleChest.capture(helper.getLevel(), helper.absolutePos(a), sp, capsule);
        helper.assertTrue(out == CapsuleChest.Outcome.OK, "Guarda el doble: " + out);
        helper.assertBlockPresent(Blocks.AIR, a);
        helper.assertBlockPresent(Blocks.AIR, b);

        // Mirando al sur, la mitad LEFT se une hacia el oeste: la pareja va a x-1.
        BlockPos at = new BlockPos(2, 1, 4), partner = new BlockPos(1, 1, 4);
        helper.setBlock(partner, Blocks.STONE);
        out = CapsuleChest.release(helper.getLevel(), helper.absolutePos(at), Direction.SOUTH, sp, capsule);
        helper.assertTrue(out == CapsuleChest.Outcome.BLOCKED, "Sin hueco para la pareja no coloca: " + out);
        helper.assertBlockPresent(Blocks.AIR, at);
        helper.assertTrue(CapsuleChest.isFull(capsule), "Y la cápsula sigue llena");

        helper.setBlock(partner, Blocks.AIR);
        ItemStack copy = capsule.copy();
        out = CapsuleChest.release(helper.getLevel(), helper.absolutePos(at), Direction.SOUTH, sp, capsule);
        helper.assertTrue(out == CapsuleChest.Outcome.OK, "Lo suelta girado: " + out);
        var sa = helper.getBlockState(at);
        var sb = helper.getBlockState(partner);
        helper.assertTrue(sa.is(Blocks.CHEST) && sa.getValue(ChestBlock.TYPE) == ChestType.LEFT
                && sb.is(Blocks.CHEST) && sb.getValue(ChestBlock.TYPE) == ChestType.RIGHT
                && sa.getValue(ChestBlock.FACING) == Direction.SOUTH && sb.getValue(ChestBlock.FACING) == Direction.SOUTH,
                "Sale como cofre doble mirando al sur: " + sa + " / " + sb);
        ChestBlockEntity ca = helper.getBlockEntity(at), cb = helper.getBlockEntity(partner);
        helper.assertTrue(ca.getItem(0).is(Items.DIAMOND) && ca.getItem(0).getCount() == 5
                && cb.getItem(0).is(Items.EMERALD) && cb.getItem(0).getCount() == 7, "Cada mitad con lo suyo");

        out = CapsuleChest.release(helper.getLevel(), helper.absolutePos(new BlockPos(4, 1, 1)), Direction.NORTH, sp, copy);
        helper.assertTrue(out == CapsuleChest.Outcome.MISSING, "La copia no duplica: " + out);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void rejectsNonContainersAndNestedCapsules(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        helper.setBlock(CHEST, Blocks.STONE);
        ItemStack capsule = new ItemStack(ModItems.CAPSULE_CHEST.get());
        helper.assertTrue(CapsuleChest.capture(helper.getLevel(), helper.absolutePos(CHEST), sp, capsule)
                == CapsuleChest.Outcome.NOT_CONTAINER, "Piedra: sin inventario");

        helper.setBlock(PLACE, Blocks.BARREL);
        net.minecraft.world.level.block.entity.BarrelBlockEntity barrel = helper.getBlockEntity(PLACE);
        barrel.setItem(0, new ItemStack(ModItems.CAPSULE_CHEST.get()));
        helper.assertTrue(CapsuleChest.capture(helper.getLevel(), helper.absolutePos(PLACE), sp, capsule)
                == CapsuleChest.Outcome.PROHIBITED, "Un barril con una cápsula dentro no entra");
        barrel.setItem(0, new ItemStack(ModItems.CAPSULE_IRON.get()));
        helper.assertTrue(CapsuleChest.capture(helper.getLevel(), helper.absolutePos(PLACE), sp, capsule)
                == CapsuleChest.Outcome.PROHIBITED, "Tampoco con una Hoi-Poi");
        helper.assertFalse(CapsuleChest.isFull(capsule), "La cápsula sigue vacía tras los rechazos");
        helper.succeed();
    }
}
