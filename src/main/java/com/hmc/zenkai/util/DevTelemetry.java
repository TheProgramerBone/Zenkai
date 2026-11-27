package com.hmc.zenkai.util;

import com.hmc.zenkai.Zenkai;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Telemetría de desarrollo en el log (2026-11-26): líneas por tick con prefijo fijo para que el agente pruebe un sistema en un
 * {@code runClient} real y lea los datos de {@code run/logs/latest.log} sin que el usuario tenga que jugar ni describir lo que ve.
 *
 * Canales (apagados siempre; los enciende la operación {@code telemetry} del puente de desarrollo, client/dev/DevBridge, o la
 * propiedad de JVM {@code -Dzenkai.telemetry=flight,npc_air}):
 *  - {@code flight}: motor de vuelo del jugador local (client/fly/FlightMotor), una línea {@code [ZFLY]} por tick volando, y el
 *    techo de velocidad del servidor (FlightSystem) cuando cambia.
 *  - {@code npc_air}: cerebro de vuelo de combate de los NPC (AirCombatBrain): cambios de fase y una línea {@code [ZNPC]} cada
 *    10 ticks mientras conduce, y los despegues y aterrizajes de los voladores de combate.
 * Nunca en producción: con el juego empaquetado los canales no se pueden encender y cada consulta es una lectura de campo.
 * Estático y compartido por el cliente y el servidor integrado (mismo proceso), por eso los campos son volatile.
 */
public final class DevTelemetry {
    private DevTelemetry() {}

    public static volatile boolean flight;
    public static volatile boolean npcAir;

    static {
        String prop = System.getProperty("zenkai.telemetry", "");
        if (!FMLEnvironment.production && !prop.isBlank()) {
            for (String s : prop.split(",")) set(s.trim(), true);
        }
    }

    /** Enciende o apaga un canal por nombre; false si el nombre no existe o es producción. */
    public static boolean set(String channel, boolean on) {
        if (FMLEnvironment.production) return false;
        switch (channel) {
            case "flight" -> flight = on;
            case "npc_air" -> npcAir = on;
            default -> { return false; }
        }
        Zenkai.LOGGER.info("[ZTEL] canal {} {}", channel, on ? "ENCENDIDO" : "apagado");
        return true;
    }

    public static void log(String tag, String fmt, Object... args) {
        Zenkai.LOGGER.info("[" + tag + "] " + fmt, args);
    }
}
