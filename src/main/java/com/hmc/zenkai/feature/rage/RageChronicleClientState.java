package com.hmc.zenkai.feature.rage;

import java.util.List;

/**
 * Lo último que el servidor mandó de la crónica del jugador local. Solo un contenedor: SIN imports de cliente, para poder
 * llamarlo desde el handler del packet (código común) sin cargar clases de cliente en un servidor dedicado.
 * {@code loaded} distingue «aún no ha llegado la respuesta» de «llegó y está vacía» (la pantalla muestra «cargando»
 * en el primer caso y el mensaje de vacío en el segundo).
 */
public final class RageChronicleClientState {
    private RageChronicleClientState() {}

    private static volatile List<RageChronicle.Entry> entries = List.of();
    private static volatile boolean loaded;

    private static volatile long allyUntil, minorUntil;

    /** Tick del mundo en que acaba el enfriamiento de aliados (0 = libre). */
    public static long allyUntil() { return allyUntil; }

    /** Lo mismo para el de hechos menores (mascotas y aliados derribados). */
    public static long minorUntil() { return minorUntil; }

    public static void onSync(List<RageChronicle.Entry> list, long ally, long minor) {
        allyUntil = ally;
        minorUntil = minor;
        entries = List.copyOf(list);
        loaded = true;
    }

    public static List<RageChronicle.Entry> entries() { return entries; }

    public static boolean loaded() { return loaded; }

    /** Al abrir la pestaña y al salir del mundo: que no se vea la crónica del mundo anterior mientras llega la nueva. */
    public static void reset() {
        entries = List.of();
        allyUntil = 0L;
        minorUntil = 0L;
        loaded = false;
    }
}
