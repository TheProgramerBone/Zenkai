package com.hmc.zenkai.feature.combat.entity;

/**
 * Carácter del vuelo de combate de un NPC (P3.1 del plan de auditorías, 2026-11-26), de {@code moveset.air_combat} en su ficha
 * de {@code zenkai_entities}. Así un jefe y un Saibaman no pelean igual en el aire. Cualquier clave que falte toma el valor de
 * {@link #DEFAULT}:
 * <pre>
 * "air_combat": { "orbit_radius": 7, "aggression": 0.5, "combo_hits": 3, "ki_preference": 0.3, "speed": 1.0 }
 * </pre>
 * @param orbitRadius  bloques a los que rodea al objetivo entre embestidas
 * @param aggression   0..1: cuánto tarda en lanzarse a por él (0 = orbita mucho, 1 = casi sin pausa)
 * @param comboHits    golpes que encadena pegado antes de retirarse
 * @param kiPreference 0..1: orbita más lejos (a tiro de ki) cuanto más alto
 * @param speed        multiplicador de sus velocidades de vuelo de combate
 */
public record AirCombatParams(double orbitRadius, double aggression, int comboHits, double kiPreference, double speed) {
    public static final AirCombatParams DEFAULT = new AirCombatParams(7.0, 0.5, 3, 0.3, 1.0);

    /** Valores dentro de rango (un datapack con números raros no rompe la IA). */
    public AirCombatParams clamped() {
        return new AirCombatParams(Math.max(3.0, Math.min(20.0, orbitRadius)), Math.max(0.0, Math.min(1.0, aggression)),
                Math.max(1, Math.min(8, comboHits)), Math.max(0.0, Math.min(1.0, kiPreference)), Math.max(0.3, Math.min(3.0, speed)));
    }
}
