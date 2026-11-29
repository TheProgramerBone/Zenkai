package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.feature.telemetry.MachineTelemetry;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Block entity de máquina con dueño y candado (P6.2). Lo implementan las máquinas con pantalla: las cuatro de
 * KiMachineBlockEntity (Fabricadora, Estación de imbuido, Infusora, Triturador), el generador de FE, el banco de scouter,
 * la cámara de contención y la consola de la cámara de gravedad. Tanques, cables y puertos NO: son automatización.
 * Reglas y NBT: {@link MachineLock}; validación al abrir y el packet del botón: feature/machinelock/.
 *
 * Desde P6.3 también es la fuente de la telemetría del scouter: el estado, el avance y las líneas propias que enseña la
 * lectura al mirar la máquina, y el rastreador de avisos al dueño ({@link MachineTelemetry}). La energía y el fluido NO
 * van aquí: la lectura los saca de las capabilities normales, igual que una tubería de otro mod.
 */
public interface LockableMachine {
    MachineLock machineLock();

    /** Rastreador de avisos de esta máquina (un campo por block entity; sin NBT a propósito). */
    MachineTelemetry telemetry();

    /** Estado actual en el vocabulario común. Servidor; se lee cada segundo, así que debe ser barato. */
    default MachineStatus telemetryStatus() { return MachineStatus.IDLE; }

    /** Avance del trabajo en curso (0..1), o negativo si la máquina no tiene trabajo con avance. */
    default float telemetryProgress() { return -1f; }

    /** Líneas propias de la lectura (producción del generador, ×G de la cámara…). Ya formateadas con ZenkaiNumbers. */
    default void telemetryExtras(List<Component> out) { }
}
