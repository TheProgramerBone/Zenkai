package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * HABILIDAD CONTRA PODER (2026-12-26): lo que exige acertar pega más cuanto más te supere el rival. Daño × (su fuerza / la
 * tuya)^q. Entre iguales, o contra alguien más débil, no cambia nada; y como q es menor que 1, nunca quita más vida que la misma
 * acción contra un igual. Recortar solo la defensa del rival se simuló ({@code tools/pl_skill_sim.py}) y apenas se notaba.
 * <p>
 * Solo para jugadores: es el premio a leer la pelea, y un NPC no la lee. No se acumulan, cuenta la mejor.
 */
public final class SkillEdge {
    private SkillEdge() {}

    public static final double COUNTER = 0.50, PERFECT_COUNTER = 0.75, KIENZAN = 0.50, OPEN_GUARD = 0.35;
    /** Diferencia de fuerza a partir de la cual deja de crecer. */
    private static final double MAX_RATIO = 10.0;

    /** Multiplicador de este golpe. {@code counter} es lo que aporta un contraataque de parry (0 = no lo es). */
    public static double factor(DamageSource source, LivingEntity victim, double counter) {
        if (!(source.getEntity() instanceof ServerPlayer attacker) || attacker == victim) return 1.0;
        double q = counter;
        if (source.getDirectEntity() instanceof KiProjectileEntity ki && ki.techniqueType() == KiTechniqueType.DISK) q = Math.max(q, KIENZAN);
        if (GuardBreak.isBroken(victim) || (StunState.isStunned(victim) && !StunState.isHidden(victim))) q = Math.max(q, OPEN_GUARD);
        if (q <= 0.0) return 1.0;
        ZenkaiCombatStats mine = UnracedBaseline.combatStatsOf(attacker), theirs = UnracedBaseline.combatStatsOf(victim);
        if (mine == null || theirs == null) return 1.0;
        // La tuya, real: esconder el ki no debe inflar el premio. La suya, la que está usando.
        return factor(mine.getPowerLevel(), theirs.getApparentPowerLevel(), q);
    }

    public static double factor(double mine, double theirs, double q) {
        if (mine <= 0.0 || theirs <= mine) return 1.0;
        return Math.pow(Math.min(MAX_RATIO, theirs / mine), q);
    }
}
