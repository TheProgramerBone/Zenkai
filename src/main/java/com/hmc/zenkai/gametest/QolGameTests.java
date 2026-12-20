package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
import com.hmc.zenkai.feature.barrier.BarrierGuard;
import com.hmc.zenkai.feature.barrier.Protection;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.inventory.InventoryActions;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.longtransform.FirstTransformations;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Puertas dobles, antigrifeo de la barrera y «bajar de forma no es transformarse» (2026-12-20). */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class QolGameTests {
    private QolGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void doubleDoorsOpenTogether(GameTestHelper helper) {
        // Mirando al norte, la bisagra izquierda queda al oeste: su pareja (bisagra derecha) va al este.
        BlockPos left = new BlockPos(2, 1, 2), right = left.east();
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        for (BlockPos pos : new BlockPos[]{left, right}) {
            BlockState s = door.setValue(DoorBlock.HINGE, pos == left ? DoorHingeSide.LEFT : DoorHingeSide.RIGHT);
            helper.setBlock(pos.below(), Blocks.STONE);
            helper.setBlock(pos, s);
            helper.setBlock(pos.above(), s.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        }
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ZenkaiGameTestHelpers.gameType(sp, GameType.SURVIVAL);
        BlockPos abs = helper.absolutePos(left);
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(sp, InteractionHand.MAIN_HAND, abs,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.SOUTH, abs, false)));
        helper.assertTrue(helper.getBlockState(right).getValue(DoorBlock.OPEN), "La pareja se abre");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "zenkai_barrier_guard")
    public static void barrierGuardsAgainstOutsiders(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        helper.setBlock(at, ModBlocks.BARRIER_GENERATOR.get());
        BarrierGeneratorBlockEntity be = helper.getBlockEntity(at);
        be.fillEnergyForTests(100_000);
        be.items().setStackInSlot(BarrierGeneratorBlockEntity.SLOT_LENS, new ItemStack(ModItems.NAMEK_LENSES.get(KiEnergyType.BASE).get()));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ZenkaiGameTestHelpers.gameType(sp, GameType.SURVIVAL);
        be.machineLock().setOwnerForTests(UUID.randomUUID(), "otro");
        BarrierGeneratorBlockEntity.serverTick(helper.getLevel(), be.getBlockPos(), be.getBlockState(), be);
        BlockPos in = helper.absolutePos(new BlockPos(3, 1, 3));
        helper.assertTrue(BarrierGuard.denies(sp, in, Protection.BUILD), "Un ajeno no construye dentro");
        helper.assertTrue(BarrierGuard.blocksMobGrief(helper.getLevel(), in), "Los mobs tampoco");
        be.toggleProtection(Protection.BUILD);
        helper.assertTrue(!BarrierGuard.denies(sp, in, Protection.BUILD), "Desactivada, construye");
        helper.assertTrue(BarrierGuard.denies(sp, in, Protection.USE), "Las demás siguen");
        be.machineLock().setOwnerForTests(sp.getUUID(), "yo");
        helper.assertTrue(!BarrierGuard.denies(sp, in, Protection.USE), "El dueño puede todo");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void descendingIsNotTransforming(GameTestHelper helper) {
        helper.assertTrue(FirstTransformations.isReversion(FormIds.GOLDEN_FORM, FormIds.FINAL_FORM), "Golden -> final es bajar");
        helper.assertTrue(!FirstTransformations.isReversion(FormIds.FINAL_FORM, FormIds.GOLDEN_FORM), "Final -> Golden es subir");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void inventorySortAndWheel(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        SimpleContainer chest = new SimpleContainer(27);
        chest.setItem(3, new ItemStack(Items.STONE, 40));
        chest.setItem(5, new ItemStack(Items.APPLE, 2));
        chest.setItem(9, new ItemStack(Items.STONE, 40));
        chest.setItem(20, new ItemStack(Items.DIRT, 1));
        ChestMenu menu = ChestMenu.threeRows(1, sp.getInventory(), chest);
        List<Slot> box = menu.slots.subList(0, 27);
        InventoryActions.Clicker click = (slot, button, type) -> menu.clicked(slot, button, type, sp);
        InventoryActions.sort(menu, box, Comparator.comparing(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).getPath()), click);
        String got = box.stream().filter(Slot::hasItem)
                .map(s -> s.getItem().getCount() + " " + BuiltInRegistries.ITEM.getKey(s.getItem().getItem()).getPath())
                .collect(Collectors.joining(", "));
        helper.assertTrue(got.equals("2 apple, 1 dirt, 64 stone, 16 stone") && menu.getCarried().isEmpty(), "Orden: " + got);
        helper.assertTrue(box.get(3).hasItem() && !box.get(4).hasItem(), "Sin huecos");

        List<Slot> mine = menu.slots.subList(27, 54);
        helper.assertTrue(InventoryActions.moveOne(menu, box.get(0), mine, click), "La rueda saca uno");
        helper.assertTrue(box.get(0).getItem().getCount() == 1 && mine.get(0).getItem().getCount() == 1, "Uno y uno");
        helper.assertTrue(InventoryActions.pullOne(menu, box.get(0), mine, click), "Y lo trae de vuelta");
        helper.assertTrue(box.get(0).getItem().getCount() == 2 && !mine.get(0).hasItem(), "Devuelto");

        mine.get(0).set(new ItemStack(Items.STONE, 5));
        InventoryActions.moveMatching(menu, box, mine, click);
        helper.assertTrue(!box.get(2).hasItem() && !box.get(3).hasItem() && box.get(0).hasItem(), "Solo baja lo repetido");
        helper.succeed();
    }
}
