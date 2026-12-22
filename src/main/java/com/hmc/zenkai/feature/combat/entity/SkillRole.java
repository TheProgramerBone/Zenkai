package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Para qué sirve una técnica de NPC (P3.3, 2026-11-29; roles de {@code SagasCombatBrain} de DragonMineZ). La IA elige por rol según
 * la situación ({@code NpcCombatBrain}): romper guardia si bloqueas, castigar si cargas o te transformas, mantener distancia a poca
 * vida.
 *
 * <p>Campo opcional {@code role} del kit; sin él sale de la técnica ({@link #of(KiTechniqueType)}, {@link #of(PhysicalTechnique)}),
 * con los mismos criterios que usaba la IA antes (varios proyectiles o mucha área para la guardia), así que un kit sin roles se
 * comporta como siempre.
 */
public enum SkillRole {
    /** Llega casi al instante (láser, Death Beam). Castiga. */
    HITSCAN,
    /** Proyectil que viaja a ritmo normal (ondas). */
    RANGED_TRAVEL,
    /** Rápido de cargar y de llegar (bola, espiral; embestida). Castiga. */
    PROJECTILE_FAST,
    /** Supera la guardia: varios impactos o rompe guardia (ráfaga, golpe pesado, kiai, barrage). */
    GUARD_BREAK,
    /** Controla espacio a distancia (disco). */
    ZONING,
    /** Defensa (barrera). */
    DEFENSIVE,
    /** Área grande (bola enorme, explosión). También vale contra la guardia. */
    AOE_BURST;

    /** ¿Sirve para cortar a un rival que carga o se transforma? */
    public boolean punishes() { return this == HITSCAN || this == PROJECTILE_FAST; }

    /** ¿Sirve contra un rival que bloquea? */
    public boolean breaksGuard() { return this == GUARD_BREAK || this == AOE_BURST; }

    /** ¿Sirve para pelear desde lejos a poca vida? */
    public boolean keepsDistance() { return this == DEFENSIVE || this == ZONING || this == RANGED_TRAVEL || this == HITSCAN; }

    public static SkillRole of(KiTechniqueType t) {
        if (t.defensive()) return DEFENSIVE;
        if (t == KiTechniqueType.EXPLOSION || t.aoeFactor() >= 0.85) return AOE_BURST;
        if (t.count() > 1 || t.fireMode() == com.hmc.zenkai.feature.technique.KiFireMode.STREAM) return GUARD_BREAK;
        if (t.speed() >= 2.5) return HITSCAN;
        if (t == KiTechniqueType.DISK) return ZONING;
        if (t.chargeTicks() <= 30 && t.speed() >= 1.0) return PROJECTILE_FAST;
        return RANGED_TRAVEL;
    }

    public static SkillRole of(PhysicalTechnique t) {
        return switch (t) {
            case DASH_PUNCH -> PROJECTILE_FAST;
            case HEAVY_BLOW, BARRAGE, KIAI -> GUARD_BREAK;
            default -> GUARD_BREAK;
        };
    }

    public static @Nullable SkillRole byName(@Nullable String name) {
        if (name == null) return null;
        try { return valueOf(name.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ex) { return null; }
    }
}
