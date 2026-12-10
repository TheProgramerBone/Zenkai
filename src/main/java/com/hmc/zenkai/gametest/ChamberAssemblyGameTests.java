package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.ChamberBlock;
import com.hmc.zenkai.client.gui.menu.RecoveryTankMenu;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
import com.hmc.zenkai.feature.chamber.ChamberFormation;
import com.hmc.zenkai.feature.chamber.ChamberPiece;
import com.hmc.zenkai.feature.chamber.LegacyChamberItems;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Cámaras multibloque (0.7.2): lo que {@link ChamberFormationGameTests} y {@link ChamberOccupantsGameTests} no cubren y
 * que la lista de «qué probar en juego» pide a mano: el ARMADO POR CLIC (nada se forma solo al colocar, solo con clic;
 * las piezas de mundos viejos sí se forman solas), ampliar una cámara armada sin perder ki, que al romper una pieza el
 * resto quede suelto (no se rehaga solo) y la migración de ítems viejos en chunk, shulkers y cofres llenos.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChamberAssemblyGameTests {
    private ChamberAssemblyGameTests() {}

    private static final BlockPos O = new BlockPos(2, 1, 2);

    private static KiContainmentChamberBlockEntity put(GameTestHelper h, BlockPos rel, boolean manual) {
        h.setBlock(rel, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        KiContainmentChamberBlockEntity be = h.getBlockEntity(rel);
        be.setChamberManual(manual);
        return be;
    }

    private static FluidStack ki(int mb) {
        return new FluidStack(KiEnergyType.BASE.fluid().source().get(), mb);
    }

    /** Lo que hace el tick de cada pieza en servidor, sin esperar a los ticks del mundo. */
    private static boolean tickPiece(KiContainmentChamberBlockEntity be) {
        ChamberFormation.retrySoon(be);
        return ChamberFormation.tick(be);
    }

    // ── Armado por clic ──────────────────────────────────────────────────────

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void placedPiecesWaitForTheClick(GameTestHelper h) {
        KiContainmentChamberBlockEntity low = put(h, O, true), up = put(h, O.above(), true);
        h.assertTrue(!tickPiece(low) && !tickPiece(up), "Dos piezas colocadas a mano NO se forman solas");
        h.assertTrue(low.chamberGroup() == null && !ChamberBlock.isFormed(h.getBlockState(O)), "Siguen sueltas");
        h.assertTrue(ChamberFormation.assemble(low), "El clic derecho las arma");
        h.assertTrue(up.chamberLeader() == low && ChamberBlock.isFormed(h.getBlockState(O.above())), "Y la de arriba entra");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void oldWorldPiecesFormByThemselves(GameTestHelper h) {
        KiContainmentChamberBlockEntity low = put(h, O, false), up = put(h, O.above(), false);
        h.assertTrue(tickPiece(low), "Una pieza sin la marca de «manual» (mundo anterior) se forma sola en su tick");
        h.assertTrue(up.chamberLeader() == low, "Con su pareja");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void formedPieceRebuildsItselfAfterAReload(GameTestHelper h) {
        KiContainmentChamberBlockEntity low = put(h, O, true), up = put(h, O.above(), true);
        ChamberFormation.assemble(low);
        low.tank().fill(ki(900), IFluidHandler.FluidAction.EXECUTE);
        // Descarga del chunk y nueva carga: la cámara se deshace, el estado de bloque (uniones) se queda.
        ChamberFormation.pieceUnloaded(low);
        ChamberFormation.pieceUnloaded(up);
        h.assertTrue(low.chamberGroup() == null, "Descargada: sin cámara");
        h.assertTrue(tickPiece(low) && up.chamberLeader() == low, "Al volver, las armadas se rehacen solas (el estado lo recuerda)");
        h.assertTrue(low.tank().getFluidAmount() == 900, "Sin perder ki: " + low.tank().getFluidAmount());
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void newPieceNextToAFormedChamberJoinsOnClick(GameTestHelper h) {
        KiContainmentChamberBlockEntity low = put(h, O, true);
        put(h, O.above(), true);
        ChamberFormation.assemble(low);
        low.tank().fill(ki(3000), IFluidHandler.FluidAction.EXECUTE);
        int cap2 = low.tank().getCapacity();
        KiContainmentChamberBlockEntity extra = put(h, O.above(2), true);
        h.assertTrue(!tickPiece(extra) && extra.chamberGroup() == null, "La nueva queda suelta hasta el clic");
        h.assertTrue(ChamberFormation.assemble(extra), "Clic en la nueva");
        KiContainmentChamberBlockEntity lead = h.getBlockEntity(O);
        h.assertTrue(lead.isChamberLeader() && lead.chamberGroup().height() == 3, "Ahora es una 1x1x3");
        h.assertTrue(lead.tank().getFluidAmount() == 3000, "El ki se conserva: " + lead.tank().getFluidAmount());
        h.assertTrue(cap2 == ServerConfig.kiChamberTankCapacity()
                && lead.tank().getCapacity() == ServerConfig.kiChamberTankCapacity() * 3 / 2,
                "La capacidad crece 1,5 veces: " + cap2 + " → " + lead.tank().getCapacity());
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void restOfABrokenChamberStaysLoose(GameTestHelper h) {
        KiContainmentChamberBlockEntity low = put(h, O, true);
        put(h, O.above(), true);
        put(h, O.above(2), true);
        ChamberFormation.assemble(low);
        h.setBlock(O.above(2), Blocks.AIR);
        KiContainmentChamberBlockEntity a = h.getBlockEntity(O), b = h.getBlockEntity(O.above());
        h.assertTrue(a.chamberGroup() == null && b.chamberGroup() == null, "Sin la pieza, la estructura se desarma");
        h.assertTrue(!ChamberBlock.isFormed(h.getBlockState(O)) && !ChamberBlock.isFormed(h.getBlockState(O.above())),
                "Sin uniones en el estado de bloque");
        h.assertTrue(!tickPiece(a) && !tickPiece(b), "Y no se rehace sola: hay que armarla otra vez con clic");
        h.assertTrue(ChamberFormation.assemble(a) && b.chamberLeader() == a, "Con el clic vuelve a ser una 1x1x2");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void breakingAPieceKeepsTheTotalKiAfterReassembly(GameTestHelper h) {
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) put(h, O.offset(x, y, z), true);
        KiContainmentChamberBlockEntity low = h.getBlockEntity(O);
        ChamberFormation.assemble(low);
        low.tank().fill(ki(8000), IFluidHandler.FluidAction.EXECUTE);
        KiContainmentChamberBlockEntity broken = h.getBlockEntity(O.offset(1, 1, 1));
        h.setBlock(O.offset(1, 1, 1), Blocks.AIR);
        int carried = broken.tank().getFluidAmount();
        // El jugador la vuelve a colocar con lo que llevaba su ítem y arma otra vez.
        KiContainmentChamberBlockEntity again = put(h, O.offset(1, 1, 1), true);
        again.tank().fill(ki(carried), IFluidHandler.FluidAction.EXECUTE);
        ChamberFormation.assemble(again);
        KiContainmentChamberBlockEntity lead = h.getBlockEntity(O);
        h.assertTrue(lead.isChamberLeader() && lead.chamberGroup().size() == 8, "De nuevo una 2x2x2");
        h.assertTrue(lead.tank().getFluidAmount() == 8000, "El total es el mismo: " + lead.tank().getFluidAmount());
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void fifthPieceStaysLooseAndFormsLaterWithAPartner(GameTestHelper h) {
        KiContainmentChamberBlockEntity low = put(h, O, true);
        for (int y = 1; y < 5; y++) put(h, O.above(y), true);
        ChamberFormation.assemble(low);
        KiContainmentChamberBlockEntity top = h.getBlockEntity(O.above(4));
        h.assertTrue(top.chamberGroup() == null, "La quinta sobra");
        put(h, O.above(5), true);
        h.assertTrue(ChamberFormation.assemble(top), "Con una sexta encima y clic en la sobrante");
        h.assertTrue(top.chamberLeader() == top && top.chamberGroup().height() == 2, "forman otra 1x1x2");
        h.succeed();
    }

    // ── Migración de ítems viejos ────────────────────────────────────────────

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chunkIsMigratedOnlyOnce(GameTestHelper h) {
        BlockPos chestPos = new BlockPos(6, 1, 6);
        h.setBlock(chestPos, Blocks.CHEST);
        ChestBlockEntity chest = h.getBlockEntity(chestPos);
        chest.setItem(0, new ItemStack(ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 3));
        LevelChunk chunk = h.getLevel().getChunkAt(h.absolutePos(chestPos));
        chunk.setData(ZenkaiDataAttachments.CHUNK_CHAMBERS_MIGRATED.get(), false);
        // El valor devuelto solo cuenta lo que NO cupo en su propio stack: lo que se dobla en el sitio no suma.
        LegacyChamberItems.migrateChunk(h.getLevel(), chunk);
        h.assertTrue(chest.getItem(0).getCount() == 6, "Cofre del chunk: 3 → 6 (hay " + chest.getItem(0).getCount() + ")");
        h.assertTrue(chunk.getData(ZenkaiDataAttachments.CHUNK_CHAMBERS_MIGRATED.get()), "El chunk queda marcado");
        LegacyChamberItems.migrateChunk(h.getLevel(), chunk);
        h.assertTrue(chest.getItem(0).getCount() == 6, "Segunda carga del chunk: no se vuelve a doblar");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void fullChestDropsTheExtraPiecesOnTop(GameTestHelper h) {
        BlockPos chestPos = new BlockPos(6, 1, 6);
        h.setBlock(chestPos, Blocks.CHEST);
        ChestBlockEntity chest = h.getBlockEntity(chestPos);
        // 27 ranuras: la primera con 64 cámaras (ya al tope) y el resto llenas de piedra → no cabe ni una pieza más.
        chest.setItem(0, new ItemStack(ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 64));
        for (int i = 1; i < chest.getContainerSize(); i++) chest.setItem(i, new ItemStack(Blocks.STONE, 64));
        LegacyChamberItems.migrateContainer(h.getLevel(), h.absolutePos(chestPos), chest);
        int dropped = 0;
        for (ItemEntity e : h.getLevel().getEntitiesOfClass(ItemEntity.class,
                new net.minecraft.world.phys.AABB(h.absolutePos(chestPos)).inflate(2))) {
            if (e.getItem().is(ModBlocks.KI_CONTAINMENT_CHAMBER.get().asItem())) dropped += e.getItem().getCount();
        }
        h.assertTrue(chest.getItem(0).getCount() == 64, "El stack se queda al tope");
        h.assertTrue(dropped == 64, "Las 64 piezas que no caben caen encima del cofre: " + dropped);
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void shulkerInTheInventoryIsConvertedInside(GameTestHelper h) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        sp.setData(ZenkaiDataAttachments.CHAMBERS_MIGRATED.get(), false);
        sp.getInventory().clearContent();
        ItemStack shulker = new ItemStack(Items.SHULKER_BOX);
        shulker.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                List.of(new ItemStack(ModBlocks.RECOVERY_TANK.get(), 3), new ItemStack(Blocks.STONE, 7))));
        sp.getInventory().setItem(0, shulker);
        LegacyChamberItems.migratePlayer(sp);
        List<ItemStack> inside = sp.getInventory().getItem(0).get(DataComponents.CONTAINER).stream().toList();
        int tanks = 0, stone = 0;
        for (ItemStack s : inside) {
            if (s.is(ModBlocks.RECOVERY_TANK.get().asItem())) tanks += s.getCount();
            if (s.is(Blocks.STONE.asItem())) stone += s.getCount();
        }
        h.assertTrue(tanks == 6, "Tanques dentro de la shulker: 3 → 6 (hay " + tanks + ")");
        h.assertTrue(stone == 7, "Lo demás no se toca");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void overflowOfAFullInventoryFallsNearThePlayer(GameTestHelper h) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        sp.setData(ZenkaiDataAttachments.CHAMBERS_MIGRATED.get(), false);
        sp.getInventory().clearContent();
        for (int i = 0; i < sp.getInventory().items.size(); i++) sp.getInventory().items.set(i, new ItemStack(Blocks.STONE, 64));
        sp.getInventory().items.set(0, new ItemStack(ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 64));
        int added = LegacyChamberItems.migratePlayer(sp);
        h.assertTrue(added == 64, "Se cuentan las 64 piezas extra: " + added);
        h.assertTrue(sp.getInventory().getItem(0).getCount() == 64, "Sin ranuras libres el stack queda al tope (nada se pierde en silencio)");
        h.succeed();
    }

    // ── Pantalla del tanque con varios pacientes ─────────────────────────────

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tankScreenListsEveryPatient(GameTestHelper h) {
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            h.setBlock(O.offset(x, y, z), ModBlocks.RECOVERY_TANK.get());
        }
        RecoveryTankBlockEntity be = h.getBlockEntity(O);
        ChamberFormation.build(be);
        RecoveryTankBlockEntity.serverTick(h.getLevel(), h.absolutePos(O), h.getBlockState(O), be);
        be.fillEnergyForTests(100_000);
        be.tank().fill(new FluidStack(com.hmc.zenkai.registry.ModFluids.HEALING_WATER.get(), 4000), IFluidHandler.FluidAction.EXECUTE);
        be.toggleDoor();
        ServerPlayer[] ps = new ServerPlayer[3];
        for (int i = 0; i < 3; i++) {
            ps[i] = ZenkaiGameTestHelpers.raceChosenPlayer(h);
            var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(ps[i]);
            att.setBody(1);
            att.addStamina(-att.getStaminaMax());
            h.assertTrue(be.admit(ps[i]), "Entra el paciente " + i);
        }
        RecoveryTankMenu menu = new RecoveryTankMenu(0, ps[0].getInventory(), be);
        // Lo que viaja al cliente (ContainerData) y lo que lee la pantalla de él.
        h.assertTrue(menu.patientCount() == 3, "La pantalla sabe que hay 3: " + menu.patientCount());
        for (int i = 0; i < 3; i++) {
            h.assertTrue(menu.patientEntityId(i) == ps[i].getId(), "Fila " + i + ": el paciente " + i + " (en orden de entrada)");
            h.assertTrue(menu.patientBody(i) >= 0 && menu.patientStamina(i) >= 0, "Fila " + i + " con su cuerpo y su resistencia");
        }
        h.assertTrue(menu.patientEntityId(3) == -1, "Más allá del último, nada");
        h.succeed();
    }
}
