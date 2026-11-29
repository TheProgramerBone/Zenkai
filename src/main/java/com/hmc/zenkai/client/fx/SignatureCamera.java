package com.hmc.zenkai.client.fx;

/**
 * Opción de cliente «Cámara de técnicas firma» (P4.3, 2026-11-29; valores decididos por el usuario). Los nombres se traducen
 * con {@code config.zenkai.value.<nombre en minúsculas>}: OFF reutiliza «Apagada», que concuerda con «cámara».
 */
public enum SignatureCamera {
    /** Solo si NO está EN COMBATE (InCombatState: dio o recibió daño hace poco). NO es el modo combate de la X, que pone el fijado. */
    AUTOMATIC,
    /** Siempre que se cargue una técnica firma. */
    ALWAYS,
    /** La primera vez que se lanza cada técnica firma (se recuerda entre partidas, en este cliente). */
    FIRST_TIME,
    /** Nunca. */
    OFF
}
