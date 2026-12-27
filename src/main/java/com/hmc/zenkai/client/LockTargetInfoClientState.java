package com.hmc.zenkai.client;

import com.hmc.zenkai.feature.sense.LockTargetInfoPacket;

/** Última DEF conocida del objetivo fijado (la manda {@code LockTargetInfoSync}). Solo vale si su id es el del lock actual. */
public final class LockTargetInfoClientState {
    private LockTargetInfoClientState() {}

    private static int id = -1;
    private static double defense;
    private static boolean blocking;
    private static double formDivisor = 1.0;
    private static boolean playerRules;
    private static com.hmc.zenkai.feature.combat.KiResistance resistance = com.hmc.zenkai.feature.combat.KiResistance.NONE;

    public static void accept(LockTargetInfoPacket pkt) {
        id = pkt.targetId();
        defense = pkt.defense();
        blocking = pkt.blocking();
        formDivisor = pkt.formDivisor();
        playerRules = pkt.playerRules();
        resistance = pkt.resistance();
    }

    /** ¿Hay lectura de ESTE objetivo? (ids distintos = lectura vieja de otro fijado). */
    public static boolean has(int targetId) { return targetId >= 0 && targetId == id; }
    public static double defense() { return defense; }
    public static boolean blocking() { return blocking; }
    public static double formDivisor() { return formDivisor; }
    /** El objetivo cuenta como jugador (lo decide el servidor: también el muñeco espejo). */
    public static boolean playerRules() { return playerRules; }
    public static com.hmc.zenkai.feature.combat.KiResistance resistance() { return resistance; }
    public static void clear() { id = -1; }
}
