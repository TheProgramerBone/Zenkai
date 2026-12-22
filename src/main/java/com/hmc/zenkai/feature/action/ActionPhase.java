package com.hmc.zenkai.feature.action;

/**
 * Fase dentro de una acción. Qué fases son válidas depende del ActionType:
 *   BLOCK         → ACTIVE
 *   PHYSICAL      → ACTIVE (dash, barrage: duran ticks) | INSTANT (heavy blow, kiai)
 *   KI_TECHNIQUE  → CHARGING | OVERCHARGING | RELEASING | HOLDING (chorro sostenido)
 *   TRANSFORM     → STARTING | HOLDING
 */
public enum ActionPhase {
    NONE,
    ACTIVE,
    INSTANT,
    CHARGING,
    OVERCHARGING,   // técnica de ki por encima del 100%
    RELEASING,
    STARTING,
    HOLDING
}