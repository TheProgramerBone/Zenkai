package com.hmc.zenkai.client.fx;

/**
 * Opción de cliente «Calidad de efectos» (P4.12, 2026-11-27): gobierna en bloque los efectos de pantalla de Zenkai (bloom del
 * ki y del aura, aberración del estampido y los que lleguen con la Fase 4). Los interruptores propios de cada efecto siguen
 * valiendo: esto solo puede quitar, nunca encender lo que el jugador apagó.
 *
 * Los nombres se traducen con {@code config.zenkai.value.<nombre en minúsculas>}: renombrar una constante obliga a renombrar
 * su clave de lang.
 */
public enum EffectsQuality {
    /** Cada efecto a su resolución de siempre (bloom a media resolución). */
    FULL,
    /** Bloom a un cuarto de resolución: menos memoria y relleno, glow algo más suave. */
    MEDIUM,
    /** Sin bloom; los efectos breves de pantalla (aberración, onda) siguen. */
    LOW,
    /** Ningún efecto de pantalla propio. */
    OFF;

    public boolean bloom() { return this == FULL || this == MEDIUM; }

    /** Divisor de resolución de los targets de bloom respecto a la pantalla. */
    public int bloomDivisor() { return this == MEDIUM ? 4 : 2; }

    public boolean postFx() { return this != OFF; }
}
