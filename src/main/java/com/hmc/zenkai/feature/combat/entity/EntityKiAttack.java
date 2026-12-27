package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueAnimSet;
import com.hmc.zenkai.feature.technique.TechniquePosition;
import org.jetbrains.annotations.Nullable;

/**
 * Un ataque de ki que una entidad puede lanzar, tal cual viene del datapack. Referencia un
 * KiTechniqueType existente (wave, big_blast...), así que el mob dispara EXACTAMENTE las mismas
 * técnicas que los jugadores, con su estela, velocidad y comportamiento defensivo.
 *
 * El daño NO está aquí: sale de KiCombatServer.computeDamage con el WIL de la entidad (sus
 * stats del JSON), por damageMult. Un mob más fuerte pega más sin tocar el ataque.
 *
 * cooldown/range van POR entrada: dos ataques distintos tienen su propio ritmo y alcance.
 *
 * {@code animSet} (campo {@code anim_set} del JSON, 0 = el de serie del tipo) elige cuál de los clips de ki del JUGADOR
 * (ki_attack_1..9, copiados en zenkai_animations) reproduce el NPC; {@code position} (campo {@code position}, null = la de esa
 * animación) dice de dónde sale la técnica (2026-11-28, pedido del usuario: el Saibaman disparaba desde la cabeza).
 *
 * {@code chargeTicks} (campo {@code charge_ticks}, 0 = automático) fija cuánto carga el NPC antes de soltar; automático = lo
 * bastante para que se vea el clip de carga entero y un rato del bucle de mantener, y nunca menos que la carga mínima con la que
 * un jugador puede soltar esa técnica (ver {@code KiAttackGoal.windupFor}). Pensado para NPC de personaje (un Goku que carga el
 * Kamehameha como en el anime).
 *
 * {@code tier} y {@code role} (P3.3, 2026-11-29; ver {@link NpcTier} y {@link SkillRole}): con tier, un {@code cooldown} o
 * {@code damage_mult} que NO venga en el JSON sale del tier (crudos -1 y NaN = automático); escritos a mano, ganan.
 */
public record EntityKiAttack(KiTechniqueType type, int size, int rgb,
                             int cooldownTicks, double range, double damageMult,
                             int animSet, @Nullable TechniquePosition position, int chargeTicks,
                             @Nullable NpcTier tier, @Nullable SkillRole role) {

    /** Sin animación ni posición explícitas: las de serie del tipo. */
    public EntityKiAttack(KiTechniqueType type, int size, int rgb, int cooldownTicks, double range, double damageMult) {
        this(type, size, rgb, cooldownTicks, range, damageMult, 0, null, 0, null, null);
    }

    /** Enfriamiento real: el del JSON o, si no vino (-1), el que sale del tier (MEDIUM si tampoco hay tier). */
    @Override
    public int cooldownTicks() {
        if (cooldownTicks >= 0) return cooldownTicks;
        return (tier != null ? tier : NpcTier.MEDIUM).kiCooldown(type, size);
    }

    /** Multiplicador de daño real: el del JSON o, si no vino (NaN), el del tier. */
    @Override
    public double damageMult() {
        if (!Double.isNaN(damageMult)) return damageMult;
        return (tier != null ? tier : NpcTier.MEDIUM).damageMult;
    }

    /** Rol: el del JSON o el que sale de la técnica. */
    public SkillRole resolvedRole() { return role != null ? role : SkillRole.of(type); }

    /** Vacío si el tipo no existe (JSON con un nombre mal escrito): la entrada se descarta. */
    public boolean valid() { return type != null; }

    /** Set de animación que usa de verdad: el del JSON, si no el de firma del tipo, si no el de serie por tipo. */
    public int resolvedAnimSet() {
        if (animSet > 0) return TechniqueAnimSet.clamp(animSet);
        int sig = type.signatureAnimSet();
        if (sig > 0) return TechniqueAnimSet.clamp(sig);
        return defaultAnimSet(type);
    }

    /** De dónde sale: la del JSON, si no la de su animación. */
    public TechniquePosition resolvedPosition() {
        return position != null ? position : TechniqueAnimSet.positionOf(resolvedAnimSet());
    }

    /** Set de serie de un tipo sin firma: el gesto que mejor le va (Makankosappo a la frente, onda con las dos palmas, láser
     *  con un brazo quieto, Kienzan con el brazo en alto); el resto, brazo derecho al frente. */
    public static int defaultAnimSet(KiTechniqueType type) {
        return switch (type) {
            case SPIRAL, MAKANKOSAPPO -> 9;
            case WAVE -> 7;
            case LAZER -> 4;
            case DISK -> 6;
            default -> 1;
        };
    }
}
