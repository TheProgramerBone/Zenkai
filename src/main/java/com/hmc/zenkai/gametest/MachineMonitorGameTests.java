package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.KiContainmentChamberBlock;
import com.hmc.zenkai.content.blockentity.GravityChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.telemetry.MonitorLayout;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Monitores pintados en los bloques (P6.5): el % que nunca miente sobre vacío o lleno, las celdas del medidor, el
 * CENTRADO al texel de cada texto posible (regla del usuario: simetría y centrado) y que los datos viajen en el paquete
 * de bloque (la consola enseñaba un «×10» pintado; el tope de la mejora no llegaba al cliente sin menú).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MachineMonitorGameTests {
    private MachineMonitorGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void percentNeverLiesAboutEmptyOrFull(GameTestHelper h) {
        h.assertTrue(KiContainmentChamberBlockEntity.monitorPercent(0, 16_000) == 0, "Vacío = 0 %");
        h.assertTrue(KiContainmentChamberBlockEntity.monitorPercent(3, 16_000) == 1, "Con algo dentro, al menos 1 %");
        h.assertTrue(KiContainmentChamberBlockEntity.monitorPercent(8_000, 16_000) == 50, "Mitad = 50 %");
        h.assertTrue(KiContainmentChamberBlockEntity.monitorPercent(15_999, 16_000) == 99, "Casi lleno = 99 %, no 100");
        h.assertTrue(KiContainmentChamberBlockEntity.monitorPercent(16_000, 16_000) == 100, "Lleno = 100 %");
        h.assertTrue(KiContainmentChamberBlockEntity.monitorPercent(5, 0) == 0, "Sin capacidad no divide por cero");

        h.assertTrue(MonitorLayout.cells(0, 8) == 0 && MonitorLayout.cells(1, 8) == 1, "0 % apaga; 1 % enciende una celda");
        h.assertTrue(MonitorLayout.cells(99, 8) == 7 && MonitorLayout.cells(100, 8) == 8, "Solo lleno enciende todas");
        h.assertTrue(MonitorLayout.cells(50, 8) == 4, "50 % = la mitad");
        h.succeed();
    }

    /** Cada g posible (1..500) y cada % (0..100) queda centrado al texel: mismo margen a cada lado. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyReadingIsCentered(GameTestHelper h) {
        for (int g = 1; g <= 500; g++) {
            int start = MonitorLayout.consoleStart(g), w = MonitorLayout.consoleGroupWidth(g);
            int left = start - MonitorLayout.CONSOLE_IN_X0;
            int right = MonitorLayout.CONSOLE_IN_X0 + MonitorLayout.CONSOLE_IN_W - (start + w);
            h.assertTrue(left >= 0 && left == right, "Consola ×" + g + ": márgenes " + left + "/" + right);
        }
        for (int pct = 0; pct <= 100; pct++) {
            int start = MonitorLayout.chamberStart(pct), w = MonitorLayout.chamberTextWidth(pct);
            int left = start - MonitorLayout.CHAMBER_IN_X0;
            int right = MonitorLayout.CHAMBER_IN_X0 + MonitorLayout.CHAMBER_IN_W - (start + w);
            h.assertTrue(left >= 0 && left == right, "Cámara " + pct + " %: márgenes " + left + "/" + right);
        }
        h.assertTrue(MonitorLayout.consoleSphere(99) && !MonitorLayout.consoleSphere(100), "La esfera se omite desde ×100");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void consoleSendsUpgradeCapToClient(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.GRAVITY_CHAMBER.get());
        GravityChamberBlockEntity be = h.getBlockEntity(POS);
        be.upgradeHandler().setStackInSlot(0, new ItemStack(ModItems.GRAVITY_UPGRADE_IRON.get()));
        be.setTargetGravityForTests(40);
        CompoundTag tag = be.getUpdateTag(h.getLevel().registryAccess());
        h.assertTrue(tag.getInt("SyncMaxG") == 25, "El paquete de bloque lleva el tope de la mejora: " + tag.getInt("SyncMaxG"));
        h.assertTrue(tag.getInt("TargetG") == 40, "Y la g elegida");
        h.assertTrue(be.monitorEffectiveG() == 25, "La g efectiva queda en el tope (×40 elegida, mejora de ×25)");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chamberSendsPercentAndType(GameTestHelper h) {
        BlockState lower = ModBlocks.KI_CONTAINMENT_CHAMBER.get().defaultBlockState();
        h.setBlock(POS, lower);
        h.setBlock(POS.above(), lower.setValue(KiContainmentChamberBlock.HALF, DoubleBlockHalf.UPPER));
        KiContainmentChamberBlockEntity be = h.getBlockEntity(POS);
        int cap = be.tank().getCapacity();
        be.tank().fill(new FluidStack(KiEnergyType.SUPER.fluid().source().get(), cap / 4), IFluidHandler.FluidAction.EXECUTE);
        CompoundTag tag = be.getUpdateTag(h.getLevel().registryAccess());
        h.assertTrue(tag.getInt("MonPct") == 25, "El paquete lleva el % del tanque: " + tag.getInt("MonPct"));
        h.assertTrue(tag.getInt("MonType") == KiEnergyType.SUPER.ordinal(), "Y el tipo de Ki");
        h.succeed();
    }
}
