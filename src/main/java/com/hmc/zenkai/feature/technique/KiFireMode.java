package com.hmc.zenkai.feature.technique;

import java.util.Locale;

/**
 * Cómo se dispara una técnica de ki ({@code fire_mode} de su datapack).
 * Los intervalos son fijos: el ritmo que ajusta el balance es el de las recargas ({@code charges}, {@code cooldown_ticks}).
 */
public enum KiFireMode {
    /** Se sostiene la tecla para cargar y sale al soltarla. */
    CHARGE,
    /** Un toque, un tiro, sin carga; mantener la tecla los encadena mientras queden cargas (Blast). */
    TAP,
    /** Mantener la tecla dispara sin parar, alternando las manos, hasta soltar o quedarse sin ki (Ráfaga). */
    STREAM;

    /** Entre dos toques encadenados: el del cliente, y el mínimo que acepta el servidor (menor, para que el jitter no rechace). */
    public static final int TAP_TICKS = 5, TAP_MIN_TICKS = 3;
    /** Entre dos bolas del chorro. */
    public static final int STREAM_TICKS = 3;
    /** Bolas que suelta un NPC de una vez con una técnica de chorro. */
    public static final int NPC_STREAM_SHOTS = 10;

    public static KiFireMode byName(String s) {
        if (s != null) for (KiFireMode m : values()) if (m.name().equalsIgnoreCase(s.trim())) return m;
        return CHARGE;
    }

    public String id() { return name().toLowerCase(Locale.ROOT); }
}
