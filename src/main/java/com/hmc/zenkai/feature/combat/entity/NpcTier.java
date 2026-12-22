package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Tier de balance de una técnica de NPC (P3.3 del plan de auditorías, 2026-11-29; idea de {@code DBSagasEntity} de DragonMineZ). En
 * vez de números sueltos por NPC, cada entrada del kit dice cuánto pega RESPECTO A SUS STATS y, a cambio, cuánto tarda en volver:
 * a mayor daño, mayor enfriamiento. Así un jefe y un Saibaman con la misma técnica no se diferencian «por magia»: el jefe pega más
 * porque tiene más stats, y si su técnica es STRONG la usa MENOS veces.
 *
 * <p>Decisión del usuario: el tier MANDA en los kits del mod, pero un {@code cooldown} o {@code damage_mult} escrito a mano en el
 * JSON sigue ganando (los datapacks de addons no se rompen).
 *
 * <p>Enfriamiento derivado:
 * <ul>
 *   <li>Ki: ciclo de esa técnica en un JUGADOR (carga + lo que queda de enfriamiento, {@code KiCombatServer}) × factor del tier ×
 *       {@link #KI_PACE}. Con el ritmo ×3, el Saibaman queda en ~315 ticks su onda WEAK y ~240 su bola MEDIUM (antes 400 y 200).</li>
 *   <li>Físicas: enfriamiento de la técnica del jugador × factor del tier × {@link #PHYS_PACE} (las físicas ya tienen
 *       enfriamientos largos: 80-160 ticks).</li>
 * </ul>
 */
public enum NpcTier {
    WEAK(1.0, 1.0),
    MEDIUM(1.25, 1.5),
    STRONG(1.5, 2.0);

    /** Ritmo común de NPC para el ki: un NPC no ametralla como un jugador (que encadena cargas en cuanto puede). */
    public static final double KI_PACE = 3.0;
    /** Ritmo común de NPC para las físicas. */
    public static final double PHYS_PACE = 1.0;

    public final double damageMult;
    public final double cooldownFactor;

    NpcTier(double damageMult, double cooldownFactor) {
        this.damageMult = damageMult;
        this.cooldownFactor = cooldownFactor;
    }

    public int kiCooldown(KiTechniqueType type, int size) {
        // Con cargas (Blast) el NPC las suelta seguidas: espera lo que un jugador tardaría en recuperarlas.
        int charge = KiCombatServer.chargeTicksFor(type, size), cooldown = KiCombatServer.cooldownTicksFor(type, size);
        int cycle = charge + cooldown * type.charges();
        return Math.max(20, (int) Math.round(cycle * cooldownFactor * KI_PACE));
    }

    public int physicalCooldown(PhysicalTechnique type) {
        return Math.max(20, (int) Math.round(type.cooldownTicks() * cooldownFactor * PHYS_PACE));
    }

    public static @Nullable NpcTier byName(@Nullable String name) {
        if (name == null) return null;
        try { return valueOf(name.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ex) { return null; }
    }
}
