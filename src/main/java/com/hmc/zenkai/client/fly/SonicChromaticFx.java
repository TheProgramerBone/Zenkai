package com.hmc.zenkai.client.fly;

import com.hmc.zenkai.client.fx.PostFx;
import com.hmc.zenkai.config.ClientConfig;

/**
 * Aberración cromática al romper la barrera del sonido (P2.8 del plan de auditorías, 2026-11-26): una separación radial
 * de color de menos de 1 s, solo para quien vuela.
 *
 * Desde el 2026-11-27 (P4.12) la pasada vive en {@link PostFx}, el gestor único de efectos de pantalla (copia de la escena,
 * vuelta al framebuffer de Iris, reloj que se para en pausa, cola que se vacía al cambiar de dimensión). Aquí solo queda el
 * disparador y su interruptor propio ({@code flight_fx.chromatic}), que se suma a {@code fx.quality}.
 */
public final class SonicChromaticFx {
    private SonicChromaticFx() {}

    private static final double DURATION_S = 0.8;

    /** Lanza el efecto (estampido del jugador local). */
    public static void trigger() {
        if (ClientConfig.flightFxChromatic()) PostFx.chromatic(1f, DURATION_S);
    }
}
