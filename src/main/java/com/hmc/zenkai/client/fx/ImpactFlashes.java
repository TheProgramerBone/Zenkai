package com.hmc.zenkai.client.fx;

/**
 * Opción de cliente «Destellos de impacto» (P4.7 del plan de auditorías, 2026-11-27): cómo se ve el fotograma de impacto (pantalla
 * en blanco y negro de alto contraste durante 2-3 ticks con un HEAVY_BLOW al máximo, el fin de un choque de haces o el
 * primer golpe de un haz enorme; el remate y el Black Flash NO lo lanzan, decisión del usuario). Una sola opción por decisión del usuario: la paleta invertida (idea de
 * accesibilidad de DragonMineZ) es un valor más, no un sí/no aparte.
 *
 * Los nombres se traducen con {@code config.zenkai.value.<nombre en minúsculas>}: renombrar una constante obliga a renombrar
 * su clave de lang. Por eso NO se llaman FULL/OFF: esas claves ya existen en femenino («Completa», «Apagada», de la calidad de
 * efectos) y «Destellos: Apagada» no concuerda.
 */
public enum ImpactFlashes {
    /** Blanco y negro puro de alto contraste. */
    INTENSE,
    /** Mezcla con la escena, sin negro absoluto: para quien lo encuentre agresivo. */
    SOFT,
    /** Paleta negativa (lo claro pasa a oscuro): accesibilidad. */
    INVERTED,
    /** Sin fotograma de impacto. */
    NONE;

    /** Valor del uniform {@code Mode} del shader {@code fx_impact_frame}. */
    public int shaderMode() {
        return switch (this) {
            case SOFT -> 1;
            case INVERTED -> 2;
            default -> 0;
        };
    }
}
