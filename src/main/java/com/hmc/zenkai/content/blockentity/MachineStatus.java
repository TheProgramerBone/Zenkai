package com.hmc.zenkai.content.blockentity;

import java.util.Locale;

/**
 * Estado de una máquina tal como lo cuenta la telemetría del scouter (P6.3): lo que enseña la lectura al mirarla y lo que
 * decide los avisos al dueño. Cada máquina traduce SU estado interno a este vocabulario común (KiInfuserBlockEntity.State,
 * PauseReason del banco, status() de la cámara de gravedad…), así la lectura y los avisos no saben de máquinas concretas.
 *
 * Solo cuatro estados avisan ({@link #alerts}): los que paran una máquina que el jugador quiere en marcha y que se
 * arreglan yendo a ella. PAUSED (el jugador la paró) y BLOCKED (falta algo de configuración: tolerancia, mejora, sala
 * abierta) no avisan porque los causa el propio jugador estando delante.
 */
public enum MachineStatus {
    /** Sin trabajo: nada que procesar. */
    IDLE,
    /** Trabajando. */
    WORKING,
    /** En espera con el trabajo hecho: el generador con el búfer lleno. */
    STANDBY,
    /** Parada a propósito por el jugador (botón de pausa de la Fabricadora, cámara de gravedad apagada…). */
    PAUSED,
    /** Parada por configuración: sin tolerancia al tipo de Ki, sin mejora, la sala de gravedad abierta… */
    BLOCKED,
    /** Le falta FE para seguir. */
    NO_ENERGY,
    /** El generador se quedó sin combustible con el búfer sin llenar. */
    NO_FUEL,
    /** Le falta fluido de Ki para la receta. */
    NO_FLUID,
    /** La salida está llena: el trabajo espera a que alguien la vacíe. */
    OUTPUT_FULL,
    /** El refinador sin lente, o con una que no llega a lo que se le pide. */
    NO_LENS,
    /** El refinador sin la siembra del tipo al que quiere subir. */
    NO_SEED,
    /** El refinador sin cristal que haga de catalizador. */
    NO_CATALYST;

    private static final MachineStatus[] VALUES = values();

    /** ¿Este estado manda un aviso de telemetría al dueño cuando la máquina entra en él? */
    public boolean alerts() {
        return this == NO_ENERGY || this == NO_FUEL || this == NO_FLUID || this == OUTPUT_FULL;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    /** Texto corto de la lectura: telemetry.zenkai.status.<estado>. */
    public String langKey() { return "telemetry.zenkai.status." + id(); }

    public static MachineStatus byId(int id) { return id >= 0 && id < VALUES.length ? VALUES[id] : IDLE; }
}
