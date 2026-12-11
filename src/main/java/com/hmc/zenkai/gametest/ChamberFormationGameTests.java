package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.ChamberBlock;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
import com.hmc.zenkai.feature.chamber.ChamberFormation;
import com.hmc.zenkai.feature.chamber.ChamberGroup;
import com.hmc.zenkai.feature.chamber.ChamberPiece;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Cámaras multibloque (0.7.2, pieza 1 del plan: formación). Prismas de base 1x1..3x3 y alto 2..4, la pieza suelta inerte,
 * capacidad por pieza, regla de las partes (romper y guardar), mejoras que pasan a la pieza siguiente, dueños distintos
 * que no se unen y el tanque de recuperación con la misma base.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChamberFormationGameTests {
    private ChamberFormationGameTests() {}

    private static final BlockPos O = new BlockPos(2, 1, 2);

    /** Prisma de piezas de {@code block} con esquina mínima en O, formado al momento. Devuelve el block entity de O. */
    private static <T> T prism(GameTestHelper h, Block block, int w, int height) {
        for (int y = 0; y < height; y++) for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) h.setBlock(O.offset(x, y, z), block);
        ChamberFormation.build((ChamberPiece) h.getBlockEntity(O));
        @SuppressWarnings("unchecked") T be = (T) h.getBlockEntity(O);
        return be;
    }

    private static ChamberPiece piece(GameTestHelper h, BlockPos rel) {
        return (ChamberPiece) h.getBlockEntity(rel);
    }

    /** Fluido total de las piezas de una zona: el del guía si está formada, el propio si está suelta. */
    private static int totalKi(GameTestHelper h, int w, int height) {
        int sum = 0;
        for (int y = 0; y < height; y++) for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) {
            // level.getBlockEntity y no h.getBlockEntity: este lanza si no hay nada (la pieza rota).
            if (!(h.getLevel().getBlockEntity(h.absolutePos(O.offset(x, y, z))) instanceof KiContainmentChamberBlockEntity be)) continue;
            if (be.isChamberLeader() || be.chamberGroup() == null) sum += be.tank().getFluidAmount();
        }
        return sum;
    }

    private static FluidStack ki(int mb) {
        return new FluidStack(KiEnergyType.BASE.fluid().source().get(), mb);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void twoStackedFormTheClassicChamber(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 1, 2);
        h.assertTrue(be.isChamberLeader(), "La de abajo es el guía");
        h.assertTrue(piece(h, O.above()).chamberLeader() == be, "La de arriba delega en ella");
        h.assertTrue(h.getBlockState(O).getValue(ChamberBlock.UP) && h.getBlockState(O.above()).getValue(ChamberBlock.DOWN),
                "Las uniones quedan en el estado de bloque");
        h.assertTrue(ChamberBlock.controllerPos(h.getLevel(), h.absolutePos(O.above())).equals(h.absolutePos(O)),
                "El guía se encuentra desde cualquier pieza leyendo estados");
        h.assertTrue(be.tank().getCapacity() == ServerConfig.kiChamberTankCapacity(),
                "La 1x1x2 tiene la capacidad de siempre: " + be.tank().getCapacity());
        h.assertTrue(h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(O.above()), null) == be.fluidHandler(),
                "La pieza de arriba da el tanque del guía");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void lonePieceIsInert(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 1, 1);
        h.assertTrue(be.chamberGroup() == null && !ChamberBlock.isFormed(h.getBlockState(O)), "Una pieza sola no forma cámara");
        h.assertTrue(h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(O), null) == null,
                "Ni da capabilities");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void squarePrismAddsCapacityPerPiece(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 2, 3);
        ChamberGroup g = be.chamberGroup();
        h.assertTrue(g != null && g.width() == 2 && g.height() == 3 && g.size() == 12, "Una cámara 2x2x3");
        h.assertTrue(be.tank().getCapacity() == ServerConfig.kiChamberTankCapacity() * 6,
                "12 piezas = 6 veces la 1x1x2: " + be.tank().getCapacity());
        h.assertTrue(ChamberBlock.sizeAt(h.getLevel(), h.absolutePos(O))[0] == 2
                && ChamberBlock.sizeAt(h.getLevel(), h.absolutePos(O))[1] == 3, "El cliente lee 2x3 de los estados");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tooTallColumnLeavesAnInertPiece(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 1, 5);
        h.assertTrue(be.chamberGroup() != null && be.chamberGroup().height() == ChamberFormation.MAX_HEIGHT, "Abajo, una de 4");
        h.assertTrue(piece(h, O.above(4)).chamberGroup() == null, "La quinta queda suelta");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    /**
     * Romper una pieza junta el contenido ENTERO en una sola pieza de las que quedan (el guía; decisión del usuario
     * 2026-12-10): la rota sale vacía y las demás también, así sus ítems apilan. Antes la rota se llevaba 1/8 y cada
     * superviviente su parte.
     */
    public static void brokenPieceLeavesContentInOnePiece(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 2, 2);
        be.tank().fill(ki(8001), IFluidHandler.FluidAction.EXECUTE);
        KiContainmentChamberBlockEntity top = h.getBlockEntity(O.offset(1, 1, 1));
        h.setBlock(O.offset(1, 1, 1), Blocks.AIR);
        h.assertTrue(top.tank().getFluidAmount() == 0, "La pieza rota sale vacía: " + top.tank().getFluidAmount());
        h.assertTrue(be.tank().getFluidAmount() == 8001, "El guía se queda con el ki entero: " + be.tank().getFluidAmount());
        h.assertTrue(totalKi(h, 2, 2) == 8001, "Nada se pierde ni se duplica: " + totalKi(h, 2, 2));
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void piecesSaveTheirShare(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 1, 2);
        be.tank().fill(ki(1001), IFluidHandler.FluidAction.EXECUTE);
        var reg = h.getLevel().registryAccess();
        CompoundTag low = be.saveCustomOnly(reg), up = h.getBlockEntity(O.above()).saveCustomOnly(reg);
        int a = new net.neoforged.neoforge.fluids.capability.templates.FluidTank(Integer.MAX_VALUE)
                .readFromNBT(reg, low.getCompound("Tank")).getFluidAmount();
        int b = new net.neoforged.neoforge.fluids.capability.templates.FluidTank(Integer.MAX_VALUE)
                .readFromNBT(reg, up.getCompound("Tank")).getFluidAmount();
        h.assertTrue(a == 501 && b == 500, "Cada pieza guarda su parte: " + a + " + " + b);
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void upgradesPassToTheNextPieceWhenTheLeaderBreaks(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 1, 3);
        be.upgradeHandler().setStackInSlot(KiContainmentChamberBlockEntity.SLOT_STORAGE,
                new ItemStack(ModItems.MACHINE_STORAGE_UPGRADE.get(), 2));
        h.setBlock(O, Blocks.AIR);
        KiContainmentChamberBlockEntity next = h.getBlockEntity(O.above());
        h.assertTrue(next.upgradeHandler().getStackInSlot(KiContainmentChamberBlockEntity.SLOT_STORAGE).getCount() == 2,
                "Las mejoras siguen en la cámara que queda");
        ChamberFormation.build(next);
        h.assertTrue(next.isChamberLeader(), "Y las dos de arriba vuelven a ser una 1x1x2");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void differentOwnersDoNotJoin(GameTestHelper h) {
        Block block = ModBlocks.KI_CONTAINMENT_CHAMBER.get();
        h.setBlock(O, block);
        h.setBlock(O.above(), block);
        ((KiContainmentChamberBlockEntity) h.getBlockEntity(O)).machineLock().setOwnerForTests(UUID.randomUUID(), "yo");
        ((KiContainmentChamberBlockEntity) h.getBlockEntity(O.above())).machineLock().setOwnerForTests(UUID.randomUUID(), "otro");
        ChamberFormation.build(piece(h, O));
        h.assertTrue(piece(h, O).chamberGroup() == null && piece(h, O.above()).chamberGroup() == null,
                "Una pieza de otro dueño no abre la cámara de nadie");
        h.succeed();
    }

    /** Migración: la mitad de arriba de una cámara de antes de la 0.7.2 no tenía block entity ni dueño. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void unownedPieceJoinsAndAdoptsTheOwner(GameTestHelper h) {
        Block block = ModBlocks.KI_CONTAINMENT_CHAMBER.get();
        h.setBlock(O, block);
        h.setBlock(O.above(), block);
        UUID me = UUID.randomUUID();
        ((KiContainmentChamberBlockEntity) h.getBlockEntity(O)).machineLock().setOwnerForTests(me, "yo");
        ChamberFormation.build(piece(h, O));
        KiContainmentChamberBlockEntity top = h.getBlockEntity(O.above());
        h.assertTrue(top.chamberLeader() == h.getBlockEntity(O), "La pieza sin dueño entra en la cámara");
        h.assertTrue(me.equals(top.machineLock().owner()), "Y toma el dueño de la cámara");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void differentKiTypesDoNotJoin(GameTestHelper h) {
        Block block = ModBlocks.KI_CONTAINMENT_CHAMBER.get();
        h.setBlock(O, block);
        h.setBlock(O.above(), block);
        ((KiContainmentChamberBlockEntity) h.getBlockEntity(O)).tank().fill(ki(100), IFluidHandler.FluidAction.EXECUTE);
        ((KiContainmentChamberBlockEntity) h.getBlockEntity(O.above())).tank().fill(
                new FluidStack(KiEnergyType.SUPER.fluid().source().get(), 100), IFluidHandler.FluidAction.EXECUTE);
        ChamberFormation.build(piece(h, O));
        h.assertTrue(piece(h, O).chamberGroup() == null, "Ki Base y Ki Súper no van en la misma cámara");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void recoveryTankUsesTheSameBase(GameTestHelper h) {
        RecoveryTankBlockEntity be = prism(h, ModBlocks.RECOVERY_TANK.get(), 3, 2);
        h.assertTrue(be.isChamberLeader() && be.chamberGroup().size() == 18, "Un tanque de 3x3x2");
        RecoveryTankBlockEntity.serverTick(h.getLevel(), h.absolutePos(O), h.getBlockState(O), be);
        h.assertTrue(be.tank().getCapacity() == ServerConfig.recoveryTankTankCapacity() * 9,
                "18 piezas = 9 veces el tanque de 1x1x2: " + be.tank().getCapacity());
        h.succeed();
    }
}
