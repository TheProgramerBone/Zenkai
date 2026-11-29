package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.CrusherBlockEntity;
import com.hmc.zenkai.content.blockentity.MachineLock;
import com.hmc.zenkai.content.blockentity.MachineStatus;
import com.hmc.zenkai.feature.telemetry.MachineReadoutPacket;
import com.hmc.zenkai.feature.telemetry.MachineReadouts;
import com.hmc.zenkai.feature.telemetry.MachineTelemetry;
import com.hmc.zenkai.feature.telemetry.MachineTelemetry.Alert;
import com.hmc.zenkai.feature.telemetry.TelemetryAlerts;
import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Telemetría del scouter (P6.3): el rastreador de avisos con su histéresis, la base sin aviso, el «terminado» solo cuando
 * se acaba la cola, el enfriamiento, el tope por jugador, la lectura que respeta el candado y el estado real de una máquina.
 * El reparto al dueño con el scouter puesto necesita un jugador de verdad: checklist del plan.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TelemetryGameTests {
    private TelemetryGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000b001");
    private static final UUID STRANGER = UUID.fromString("00000000-0000-0000-0000-00000000b002");

    /** Reloj de pruebas: cada lectura, un segundo después de la anterior. */
    private static final class Clock {
        long t = 1_000;
        long next() { return t += MachineTelemetry.EVAL_INTERVAL; }
    }

    private static Alert feed(MachineTelemetry tr, Clock c, MachineStatus s, int times) {
        Alert last = null;
        for (int i = 0; i < times; i++) {
            Alert a = tr.observe(s, c.next());
            if (a != null) last = a;
        }
        return last;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void alertWaitsForHoldAndRespectsCooldown(GameTestHelper h) {
        MachineTelemetry tr = new MachineTelemetry();
        Clock c = new Clock();
        h.assertTrue(feed(tr, c, MachineStatus.WORKING, 3) == null, "La base (WORKING) no avisa");
        h.assertTrue(tr.observe(MachineStatus.NO_ENERGY, c.next()) == null, "1 lectura sin energía: aún no");
        h.assertTrue(tr.observe(MachineStatus.WORKING, c.next()) == null, "Un tirón del cable no avisa");
        h.assertTrue(feed(tr, c, MachineStatus.NO_ENERGY, 2) == null, "2 lecturas seguidas: aún no");
        h.assertTrue(tr.observe(MachineStatus.NO_ENERGY, c.next()) == Alert.NO_ENERGY, "A la 3.ª seguida, avisa");
        feed(tr, c, MachineStatus.WORKING, 3);
        h.assertTrue(feed(tr, c, MachineStatus.NO_ENERGY, 3) == null, "El mismo aviso no se repite antes de 60 s");
        c.t += MachineTelemetry.SAME_ALERT_COOLDOWN;
        feed(tr, c, MachineStatus.WORKING, 3);
        h.assertTrue(feed(tr, c, MachineStatus.NO_ENERGY, 3) == Alert.NO_ENERGY, "Pasado el enfriamiento, vuelve a avisar");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void baselineAfterLoadDoesNotAlert(GameTestHelper h) {
        MachineTelemetry tr = new MachineTelemetry();
        Clock c = new Clock();
        h.assertTrue(feed(tr, c, MachineStatus.NO_FUEL, 20) == null, "Un generador vacío al cargar no grita «sin combustible»");
        h.assertTrue(tr.stable() == MachineStatus.NO_FUEL, "Pero queda como base");
        feed(tr, c, MachineStatus.WORKING, 3);
        h.assertTrue(feed(tr, c, MachineStatus.NO_FUEL, 3) == Alert.NO_FUEL, "Tras arder y apagarse, sí avisa");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void doneOnlyWhenTheQueueRunsOut(GameTestHelper h) {
        MachineTelemetry tr = new MachineTelemetry();
        Clock c = new Clock();
        feed(tr, c, MachineStatus.WORKING, 3);
        // Una pieza termina y la siguiente entra: la lectura ve WORKING y el «terminado» se olvida.
        tr.completed(c.t);
        h.assertTrue(feed(tr, c, MachineStatus.WORKING, 5) == null, "Pieza intermedia: sin aviso");
        h.assertTrue(feed(tr, c, MachineStatus.IDLE, 12) == null, "Sin trabajo pero sin terminar nada (lo quitaron): sin aviso");
        feed(tr, c, MachineStatus.WORKING, 3);
        tr.completed(c.t);
        h.assertTrue(feed(tr, c, MachineStatus.IDLE, MachineTelemetry.DONE_HOLD_EVALS - 1) == null, "Espera 10 s en IDLE");
        h.assertTrue(tr.observe(MachineStatus.IDLE, c.next()) == Alert.DONE, "Cola vacía 10 s: «trabajo terminado»");
        h.assertTrue(feed(tr, c, MachineStatus.IDLE, 20) == null, "Una sola vez");

        // Trabajo de menos de 3 s: no llegó a contar como «trabajando», lo hizo alguien que estaba delante.
        MachineTelemetry quick = new MachineTelemetry();
        Clock c2 = new Clock();
        feed(quick, c2, MachineStatus.IDLE, 3);
        feed(quick, c2, MachineStatus.WORKING, 2);
        quick.completed(c2.t);
        h.assertTrue(feed(quick, c2, MachineStatus.IDLE, 15) == null, "Trabajo corto: sin aviso");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void playerCapSummarizesTheRest(GameTestHelper h) {
        TelemetryAlerts.Bucket b = new TelemetryAlerts.Bucket();
        for (int i = 0; i < TelemetryAlerts.MAX_PER_WINDOW; i++) h.assertTrue(b.take(i) == 0, "Los primeros pasan");
        h.assertTrue(b.take(10) == -1 && b.take(11) == -1, "Pasado el tope, se callan");
        h.assertTrue(b.take(TelemetryAlerts.WINDOW_TICKS + 5) == 2, "El siguiente que sale lleva «+2»");
        h.assertTrue(b.take(TelemetryAlerts.WINDOW_TICKS + 6) == 0, "Y el contador vuelve a 0");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void readoutRespectsTheLock(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.CRUSHER.get());
        CrusherBlockEntity be = (CrusherBlockEntity) h.getBlockEntity(POS);
        be.fillEnergyForTests(1234);
        be.machineLock().setOwnerForTests(OWNER, "Dueno");
        be.machineLock().setMode(MachineLock.Mode.OWNER);
        BlockPos abs = h.absolutePos(POS);

        var owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(OWNER, "Dueno"));
        MachineReadoutPacket mine = MachineReadouts.build(owner, h.getLevel(), abs);
        h.assertTrue(mine != null && !mine.locked(), "El dueño lee su máquina");
        h.assertTrue(mine.hasEnergy() && mine.energy() == 1234, "Con la FE real del búfer (" + (mine == null ? "-" : mine.energy()) + ")");
        h.assertTrue(!mine.fluids().isEmpty(), "Y el tanque de Ki (vacío)");
        h.assertTrue(mine.status() >= 0 && "Dueno".equals(mine.ownerName()), "Con estado y dueño");

        var stranger = FakePlayerFactory.get(h.getLevel(), new GameProfile(STRANGER, "Ajeno"));
        if (MachineLock.bypass(stranger)) { h.succeed(); return; }   // servidor de pruebas con OP: nada que medir
        MachineReadoutPacket theirs = MachineReadouts.build(stranger, h.getLevel(), abs);
        h.assertTrue(theirs != null && theirs.locked(), "Un ajeno con «solo yo» ve que está cerrada");
        h.assertTrue(!theirs.hasEnergy() && theirs.fluids().isEmpty() && theirs.status() < 0, "Y nada de su contenido");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void readoutIgnoresVanillaBlocks(GameTestHelper h) {
        h.setBlock(POS, net.minecraft.world.level.block.Blocks.FURNACE);
        var p = FakePlayerFactory.get(h.getLevel(), new GameProfile(OWNER, "Dueno"));
        h.assertTrue(MachineReadouts.build(p, h.getLevel(), h.absolutePos(POS)) == null, "Un horno no es de Zenkai: sin lectura");
        h.succeed();
    }

    /** El Triturador cuenta su estado de verdad: con mena y sin FE, «sin energía»; con FE, «trabajando». */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 60)
    public static void crusherReportsItsRealState(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.CRUSHER.get());
        CrusherBlockEntity be = (CrusherBlockEntity) h.getBlockEntity(POS);
        h.runAfterDelay(2, () -> h.assertTrue(be.telemetryStatus() == MachineStatus.IDLE, "Vacío: sin trabajo"));
        h.runAfterDelay(3, () -> be.items().setStackInSlot(CrusherBlockEntity.SLOT_INPUT,
                new ItemStack(ModBlocks.KATCHIN_ORE.get(), 4)));
        h.runAfterDelay(6, () -> h.assertTrue(be.telemetryStatus() == MachineStatus.NO_ENERGY,
                "Con mena y sin FE: sin energía (" + be.telemetryStatus() + ")"));
        h.runAfterDelay(7, () -> be.fillEnergyForTests(50_000));
        h.runAfterDelay(10, () -> {
            h.assertTrue(be.telemetryStatus() == MachineStatus.WORKING, "Con FE: trabajando (" + be.telemetryStatus() + ")");
            h.assertTrue(be.telemetryProgress() > 0f, "Con avance");
            h.succeed();
        });
    }
}
