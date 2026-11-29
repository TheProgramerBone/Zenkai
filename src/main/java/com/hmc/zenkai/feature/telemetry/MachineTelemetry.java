package com.hmc.zenkai.feature.telemetry;

import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.content.blockentity.MachineStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Locale;

/**
 * Rastreador de avisos de UNA máquina para la telemetría del scouter (P6.3). Cada máquina con dueño lleva uno (campo, sin
 * NBT) y llama a {@link #tick} al final de su tick de servidor; aquí se decide si su estado merece avisar al dueño.
 *
 * Las tres defensas contra el spam (fallo de P6.3: «spam de avisos»):
 * - Histéresis: un estado solo cuenta cuando se repite en {@link #HOLD_EVALS} lecturas seguidas (3 s). Una máquina que
 *   parpadea entre «trabajando» y «sin energía» porque el cable le da a tirones no avisa en cada tirón.
 * - Enfriamiento por tipo: el mismo aviso de la misma máquina no se repite antes de {@link #SAME_ALERT_COOLDOWN} (60 s).
 * - Tope por jugador: {@link TelemetryAlerts} deja pasar pocos avisos por ventana y resume el resto.
 *
 * «Trabajo terminado» NO sale de ver la máquina pasar a IDLE (cancelar un trabajo o quitar la entrada también lo hace):
 * la máquina avisa con {@link #completed} cuando de verdad termina uno, y el aviso solo sale si después se queda sin nada
 * que hacer {@link #DONE_HOLD_EVALS} lecturas (10 s) y el trabajo había llegado a contar como «trabajando» (un trabajo de
 * menos de 3 s lo hace alguien que está delante). Con una tolva que alimenta un Triturador, cada pieza termina pero la
 * siguiente entra enseguida: la lectura ve WORKING y el «terminado» pendiente se olvida.
 *
 * Tras cargar el chunk (o reiniciar) la primera lectura estable es la BASE y no avisa: un generador vacío desde hace una
 * semana no grita «sin combustible» cada vez que el dueño se acerca.
 */
public final class MachineTelemetry {

    /** Cada cuántos ticks se lee el estado (escalonado por posición para que mil máquinas no lean en el mismo tick). */
    public static final int EVAL_INTERVAL = 20;
    /** Lecturas iguales seguidas para dar un estado por bueno. */
    public static final int HOLD_EVALS = 3;
    /** Lecturas en IDLE tras terminar un trabajo antes de avisar «terminado». */
    public static final int DONE_HOLD_EVALS = 10;
    /** Ticks mínimos entre dos avisos del mismo tipo de la misma máquina. */
    public static final long SAME_ALERT_COOLDOWN = 1200;

    /** Qué se avisa. El orden viaja por red (MachineAlertPacket). */
    public enum Alert {
        NO_ENERGY, NO_FUEL, NO_FLUID, OUTPUT_FULL, DONE;

        private static final Alert[] VALUES = values();

        public String langKey() { return "telemetry.zenkai.alert." + name().toLowerCase(Locale.ROOT); }

        public static Alert byId(int id) { return id >= 0 && id < VALUES.length ? VALUES[id] : DONE; }

        @Nullable
        static Alert of(MachineStatus s) {
            return switch (s) {
                case NO_ENERGY -> NO_ENERGY;
                case NO_FUEL -> NO_FUEL;
                case NO_FLUID -> NO_FLUID;
                case OUTPUT_FULL -> OUTPUT_FULL;
                default -> null;
            };
        }
    }

    /** Estado dado por bueno; null = aún sin base (recién cargado). */
    @Nullable private MachineStatus stable;
    @Nullable private MachineStatus candidate;
    private int candidateEvals;
    /** Terminó un trabajo y aún no se sabe si viene otro. */
    private boolean pendingDone;
    private long completedAt;
    /** El trabajo en curso llegó a estar estable en WORKING (condición para avisar «terminado»). */
    private boolean workedLong;
    private final long[] lastAlertAt = new long[Alert.VALUES.length];

    public MachineTelemetry() { Arrays.fill(lastAlertAt, Long.MIN_VALUE / 2); }

    /** La máquina terminó un trabajo en este tick (sacó el resultado). */
    public void completed(long gameTime) {
        pendingDone = true;
        completedAt = gameTime;
    }

    /** Estado dado por bueno, o null sin base. Para la lectura y los gametests. */
    @Nullable public MachineStatus stable() { return stable; }

    /**
     * Un paso del rastreador con el estado leído ahora. Devuelve el aviso a mandar o null. Lógica pura (sin mundo) para
     * que los gametests la recorran con un reloj inventado.
     */
    @Nullable
    public Alert observe(MachineStatus s, long now) {
        // Otro trabajo arrancó después del que terminó: no era el último.
        if (s == MachineStatus.WORKING && pendingDone && now > completedAt) pendingDone = false;

        if (s == candidate) candidateEvals = Math.min(candidateEvals + 1, 1_000);
        else { candidate = s; candidateEvals = 1; }
        if (candidateEvals < HOLD_EVALS) return null;

        MachineStatus prev = stable;
        stable = s;
        if (prev == null) {   // base tras cargar: no avisa
            pendingDone = false;
            workedLong = s == MachineStatus.WORKING;
            return null;
        }
        if (s == MachineStatus.WORKING) workedLong = true;
        if (s != prev) {
            Alert a = Alert.of(s);
            return a == null ? null : fire(a, now);
        }
        if (s == MachineStatus.IDLE && pendingDone && candidateEvals >= DONE_HOLD_EVALS) {
            pendingDone = false;
            boolean was = workedLong;
            workedLong = false;
            return was ? fire(Alert.DONE, now) : null;
        }
        return null;
    }

    @Nullable
    private Alert fire(Alert a, long now) {
        if (now - lastAlertAt[a.ordinal()] < SAME_ALERT_COOLDOWN) return null;
        lastAlertAt[a.ordinal()] = now;
        return a;
    }

    /**
     * Lo que llama cada máquina al final de su tick de servidor. Barato fuera del tick de lectura (una resta y un módulo).
     */
    public static <T extends BlockEntity & LockableMachine> void tick(Level level, BlockPos pos, T machine) {
        if (!(level instanceof ServerLevel sl)) return;
        long now = level.getGameTime();
        if ((now + (pos.asLong() & 0xFFFF)) % EVAL_INTERVAL != 0) return;
        Alert a = machine.telemetry().observe(machine.telemetryStatus(), now);
        if (a != null) TelemetryAlerts.send(sl, pos, machine, a);
    }
}
