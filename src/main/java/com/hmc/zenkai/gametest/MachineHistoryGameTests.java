package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.menu.EnergyGeneratorMenu;
import com.hmc.zenkai.content.block.KiContainmentChamberBlock;
import com.hmc.zenkai.content.blockentity.EnergyGeneratorBlockEntity;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.telemetry.MachineHistory;
import com.hmc.zenkai.feature.telemetry.MachineHistoryPacket;
import com.hmc.zenkai.registry.ModBlocks;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Arrays;

/**
 * Gráfica histórica de las máquinas (P6.4): el anillo (orden, medias, que la muestra parcial no engañe), la escala
 * redondeada y la altura de las columnas, el packet, que la historia viva en el block entity (reabrir la pantalla no la
 * reinicia: el fallo del plan) y que la cámara de contención no cuente como producción el Ki que llega por tubería.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MachineHistoryGameTests {
    private MachineHistoryGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    private static void seconds(MachineHistory h, int channel, long perTick, int seconds) {
        for (int i = 0; i < seconds * MachineHistory.PERIOD; i++) {
            h.add(channel, perTick);
            h.tick();
        }
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ringKeepsOrderAndAverages(GameTestHelper h) {
        MachineHistory hist = new MachineHistory(MachineHistory.Mode.PER_TICK, MachineHistory.Mode.PER_SECOND);
        h.assertTrue(hist.version() == 0, "Sin segundos cerrados no hay versión");
        for (int i = 0; i < MachineHistory.PERIOD; i++) {
            hist.add(0, 8);
            hist.add(1, 5);
            hist.tick();
        }
        h.assertTrue(hist.latest(0) == 8, "PER_TICK: media por tick (8 FE/t), no la suma");
        h.assertTrue(hist.latest(1) == 100, "PER_SECOND: suma del segundo (5 × 20 = 100 mB/s)");
        h.assertTrue(hist.version() == 1, "Una muestra por segundo");
        hist.add(0, -50);
        seconds(hist, 0, 0, 1);
        h.assertTrue(hist.latest(0) == 0, "Lo negativo no cuenta: la gráfica no baja de 0");

        seconds(hist, 0, 3, 3);
        int[] s = hist.snapshot(0);
        h.assertTrue(s.length == MachineHistory.SAMPLES, "La copia tiene SAMPLES muestras");
        h.assertTrue(s[s.length - 1] == 3 && s[s.length - 4] == 0 && s[s.length - 5] == 8,
                "De la más vieja a la más nueva: …8, 0, 3, 3, 3 → " + Arrays.toString(Arrays.copyOfRange(s, 94, 100)));

        seconds(hist, 0, 7, MachineHistory.SAMPLES);
        int[] full = hist.snapshot(0);
        h.assertTrue(Arrays.stream(full).allMatch(v -> v == 7), "Tras SAMPLES segundos lo viejo ha salido del anillo");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void scaleRoundsUpAndBarsFit(GameTestHelper h) {
        h.assertTrue(MachineHistory.niceScale(0, 10) == 10, "Parada: el suelo, no «1 FE/t»");
        h.assertTrue(MachineHistory.niceScale(8, 10) == 10, "8 → 10");
        h.assertTrue(MachineHistory.niceScale(27, 10) == 50, "27 → 50");
        h.assertTrue(MachineHistory.niceScale(64, 10) == 100, "64 → 100");
        h.assertTrue(MachineHistory.niceScale(100, 10) == 100, "Un valor redondo es su propio tope");
        h.assertTrue(MachineHistory.niceScale(1200, 100) == 2000, "1 200 → 2 000");
        h.assertTrue(MachineHistory.niceScale(Integer.MAX_VALUE, 10) == Integer.MAX_VALUE, "Sin desbordar");

        h.assertTrue(MachineHistory.barHeight(8, 10, 29) == 23, "8 de 10 en 29 px = 23 px");
        h.assertTrue(MachineHistory.barHeight(10, 10, 29) == 29, "El tope llena la gráfica");
        h.assertTrue(MachineHistory.barHeight(1, 100_000, 24) == 1, "Un valor > 0 se ve (1 px)");
        h.assertTrue(MachineHistory.barHeight(0, 10, 24) == 0, "Cero no pinta");
        h.assertTrue(MachineHistory.barHeight(500, 10, 24) == 24, "Nunca se sale del panel");
        // La columna de la última muestra cuadra con la cifra de la cabecera: misma muestra, misma escala.
        int[] s = {0, 27, 27};
        int scale = MachineHistory.niceScale(Arrays.stream(s).max().orElse(0), 10);
        h.assertTrue(MachineHistory.barHeight(s[2], scale, 66) == Math.round(27 / 50.0 * 66), "27 de 50 en 66 px");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void packetRoundTripsAndRejectsGarbage(GameTestHelper h) {
        int[][] series = new int[2][MachineHistory.SAMPLES];
        series[0][99] = 40_000_000;   // más de lo que cabe en un short: por eso no va por ContainerData
        series[1][0] = 64;
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        MachineHistoryPacket.STREAM_CODEC.encode(buf, new MachineHistoryPacket(7, series));
        MachineHistoryPacket back = MachineHistoryPacket.STREAM_CODEC.decode(buf);
        h.assertTrue(back.containerId() == 7 && back.series().length == 2, "Vuelven el id y los canales");
        h.assertTrue(back.series()[0][99] == 40_000_000 && back.series()[1][0] == 64, "Vuelven las cifras de 32 bits");

        FriendlyByteBuf bad = new FriendlyByteBuf(Unpooled.buffer());
        bad.writeVarInt(1);
        bad.writeVarInt(1_000_000);
        boolean rejected = false;
        try { MachineHistoryPacket.STREAM_CODEC.decode(bad); } catch (IllegalArgumentException e) { rejected = true; }
        h.assertTrue(rejected, "Un packet con un millón de canales se rechaza sin reservar nada");
        h.succeed();
    }

    /** La historia es del block entity: abrir, cerrar y reabrir la pantalla no la reinicia ni la mueve. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void historySurvivesReopening(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.ENERGY_GENERATOR.get());
        EnergyGeneratorBlockEntity be = (EnergyGeneratorBlockEntity) h.getBlockEntity(POS);
        be.fuelHandler().setStackInSlot(0, new ItemStack(Items.COAL, 4));
        h.runAfterDelay(65, () -> {
            int[] before = be.history().snapshot(0);
            int version = be.history().version();
            h.assertTrue(before[before.length - 1] > 0, "El generador ardiendo deja muestras > 0: " + before[before.length - 1]);
            var player = FakePlayerFactory.getMinecraft(h.getLevel());
            EnergyGeneratorMenu first = new EnergyGeneratorMenu(1, player.getInventory(), be);
            first.broadcastChanges();
            first.removed(player);
            EnergyGeneratorMenu again = new EnergyGeneratorMenu(2, player.getInventory(), be);
            again.broadcastChanges();
            h.assertTrue(be.history().version() == version, "Abrir la pantalla no cierra ni añade muestras");
            h.assertTrue(Arrays.equals(before, be.history().snapshot(0)), "Al reabrir la gráfica es la misma");
            h.succeed();
        });
    }

    /** El Ki que entra por tubería no es producción de esta cámara: la gráfica de Ki se queda en 0. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void chamberIgnoresPipedKi(GameTestHelper h) {
        BlockState lower = ModBlocks.KI_CONTAINMENT_CHAMBER.get().defaultBlockState();
        h.setBlock(POS, lower);
        h.setBlock(POS.above(), lower.setValue(KiContainmentChamberBlock.HALF, DoubleBlockHalf.UPPER));
        KiContainmentChamberBlockEntity be = h.getBlockEntity(POS);
        for (int i = 0; i < 3; i++) {
            final int k = i;
            h.runAfterDelay(5 + k * 20L, () -> be.tank().fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), 500),
                    IFluidHandler.FluidAction.EXECUTE));
        }
        h.runAfterDelay(70, () -> {
            int[] ki = be.history().snapshot(KiContainmentChamberBlockEntity.HISTORY_KI);
            h.assertTrue(Arrays.stream(ki).allMatch(v -> v == 0), "El Ki por tubería no cuenta como producido");
            h.assertTrue(be.history().version() >= 3, "La cámara cierra una muestra por segundo aunque esté parada");
            h.succeed();
        });
    }
}
