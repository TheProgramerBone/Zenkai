package com.hmc.zenkai.feature.barrier;

import java.util.Locale;

/** Qué protege una cúpula dentro de ella. Cada una se activa por separado en «Ajustes» del generador. */
public enum Protection {
    /** Ninguna explosión (creeper, TNT, ghast, ki) rompe bloques dentro. */
    EXPLOSIONS,
    /** Los ajenos no pican, colocan, vacían cubos ni empujan bloques adentro con pistones. */
    BUILD,
    /** Los ajenos no usan bloques (cofres, puertas, máquinas) ni marcos, soportes o vagonetas. */
    USE,
    /** Los mobs hostiles no cambian bloques (endermen, pisoteo, puertas rotas, cráteres). */
    MOBS;

    /** De serie, las cuatro. */
    public static final int ALL = (1 << values().length) - 1;

    public int bit() { return 1 << ordinal(); }

    public String langKey() { return "screen.zenkai.barrier_generator.protect." + name().toLowerCase(Locale.ROOT); }
}
