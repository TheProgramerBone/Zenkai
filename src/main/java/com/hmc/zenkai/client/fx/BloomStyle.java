package com.hmc.zenkai.client.fx;

/**
 * Estilo del bloom del ki y del aura (P4.4, 2026-11-27).
 * <ul>
 *   <li>{@link #CLASSIC}: el aprobado, por defecto. Blur gaussiano de 9 muestras, dos iteraciones H+V.</li>
 *   <li>{@link #WIDE}: cadena de mips tipo dual-Kawase (glow ancho que cae suave, con filtro de Karis en la primera bajada
 *       para que una fuente pequeña muy brillante no parpadee) más una estela horizontal fina, el destello de lente del
 *       anime. A probar por el usuario; no sustituye al aprobado hasta que lo confirme.</li>
 * </ul>
 * Los nombres se traducen con {@code config.zenkai.value.<nombre en minúsculas>}.
 */
public enum BloomStyle {
    CLASSIC,
    WIDE
}
