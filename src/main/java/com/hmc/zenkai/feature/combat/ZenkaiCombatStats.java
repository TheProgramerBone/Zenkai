package com.hmc.zenkai.feature.combat;

import net.minecraft.world.entity.LivingEntity;

/**
 * Contrato común de combate que implementan TANTO el jugador (PlayerStatsAttachment)
 * COMO las entidades (EntityStats). El pipeline de combate hablará solo con esta interfaz,
 * así no le importa si golpea/recibe un jugador o un mob.
 * Los stats "final" son los derivados lineales (atributo × multiplicadores). El Power Level
 * se calcula UNA sola vez, con la fórmula de {@link PowerLevel}, vía el default.
 * FASE 1: solo el modelo de datos. Nada de esto se engancha al combate todavía.
 */
public interface ZenkaiCombatStats {

    // ── Stats derivados (lineales) ───────────────────────────────────────────
    double computeMeleeFinal();    // STR
    double computeDefenseFinal();  // DEX
    double computeKiPowerFinal();  // WIL
    double computeKiPoolFinal();   // SPI
    double computeConFinal();      // CON (lineal, sin el offset del pool)
    /** SPI en escala de melee (Ki Fist). 0 en entidades: no tienen la habilidad. */
    default double computeSpiritMeleeFinal() { return 0.0; }

    /** ¿Participa del combate Zenkai? Jugador: raza elegida. Entidad: stats resueltos. */
    boolean isCombatActive();

    /**
     * Cuánto multiplica la forma el ataque (1 = sin forma). Los costes de estamina y de ki de un GOLPE se dividen entre esto
     * (decisión del usuario, 2026-12-25): el coste salía del ataque transformado y las barras no crecen con la forma, así que
     * un Majin pasaba de 18 golpes por barra a 3 en grado III, y en Blue quedaban 1 o 2.
     */
    default double formFactor() { return 1.0; }

    // ── Pool de vida real (body). La vida vanilla queda cosmética. ───────────
    int  getBody();
    int  getBodyMax();
    void addBody(int delta);

    // ── Stamina / Energía (ki) ───────────────────────────────────────────────
    int  getStamina();
    int  getStaminaMax();
    void consumeStamina(int amount);
    int  getEnergy();
    int  getEnergyMax();

    // ── Power Level: derivado, mismo cálculo para jugador y entidad ───────────

    /** PL REAL: lo que de verdad puedes hacer. Nunca lo toca la supresión. Progresión, TP,
     *  recompensas y compuertas de raza usan ESTE. */
    default long getPowerLevel() {
        return PowerLevel.compute(this);
    }

    /** Fuerza física (STR y CON): agarre, lanzamientos y pesas. Ver {@link PowerLevel#physical}. */
    default long getPhysicalPower() {
        return Math.round(PowerLevel.physical(computeMeleeFinal(), PowerLevel.playerBody(computeConFinal())));
    }

    /**
     * PL APARENTE: lo que otros LEEN de ti (scouter, sentir el ki, "el más fuerte en rango").
     * Por defecto es el real — las entidades no saben esconder su ki. Solo el jugador lo
     * sobrescribe, porque solo él tiene Ki Control.
     */
    default long getApparentPowerLevel() {
        return getPowerLevel();
    }

    /** PL VISIBLE real (ver {@link PowerLevel}): lo que se dibuja, nunca para decidir mecánicas. Jugador y NPC lo sobrescriben. */
    default long getShownPowerLevel() {
        return PowerLevel.shownFromStrength(getPowerLevel());
    }

    /** PL visible que leen los demás (con la supresión del jugador). */
    default long getShownApparentPowerLevel() {
        return getShownPowerLevel();
    }

    // ── Multiplicadores de coste por raza/estilo ──────────────────────────────
    // Viven aquí y no en PlayerStatsAttachment para que el pipeline de combate pueda
    // pedirlos sin saber si golpea un jugador o un mob: las entidades no tienen raza ni
    // estilo, así que se quedan en el neutro 1.0 y nadie necesita un instanceof.

    /** Multiplicador de coste de ki de esta entidad. 1.0 = neutro. */
    default double kiCostMult() { return 1.0; }

    /** Multiplicador de coste de estamina de esta entidad. 1.0 = neutro. */
    default double staminaCostMult() { return 1.0; }

    /** Gasta ki. Default no-op: las entidades todavía no llevan pool de ki propio, así que
    * el pipeline puede cobrar sin preguntar si golpea un jugador o un mob. */
    default void consumeEnergy(int amount) {}

    /**
     * Refleja el pool del mod en la vida vanilla conservando el RATIO.
     * Sin esto, las entidades con lógica propia sobre getHealth() (dragón, wither, warden)
     * mantenían la barra llena mientras su body bajaba en paralelo: sus fases y su muerte
     * leen la vida vanilla, no nuestro pool.
     * Va en la interfaz y no en EntityStats porque el pipeline de daño trabaja con este tipo,
     * y porque el jugador necesita lo mismo (ImmortalityEffect ya lo hacía a mano).
     * No baja de 1: matar es cosa del pipeline de daño, no de este espejo — si el body llega
     * a 0, applyToZenkaiVictim deja pasar el golpe letal de verdad.
     */
    default void mirrorToVanilla(LivingEntity le) {
        int max = getBodyMax();
        if (max <= 0) return;
        float target = le.getMaxHealth() * (getBody() / (float) max);
        le.setHealth(Math.max(1.0F, Math.min(le.getMaxHealth(), target)));
    }

    /** El MEJOR de STR/WIL/SPI, valorado en escala de MELEE (Black Flash). Default: el melee
     *  de siempre, que es lo correcto para entidades — no tienen build ni especialización. */
    default double computeBestMeleeFinal() { return computeMeleeFinal(); }
}