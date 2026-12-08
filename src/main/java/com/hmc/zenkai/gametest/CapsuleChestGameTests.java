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
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Cápsula-baúl (0.7.2): ida y vuelta con el contenido intacto, una copia del ítem ya soltado sale vacía (anti-duplicado),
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
